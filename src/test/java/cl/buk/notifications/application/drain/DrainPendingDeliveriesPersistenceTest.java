package cl.buk.notifications.application.drain;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.FailureKind;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.infrastructure.outbound.email.FakeEmailGateway;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class DrainPendingDeliveriesPersistenceTest extends PostgresIntegrationTest {

    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CAMILA_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final Instant DUE = Instant.parse("2020-01-01T00:00:00Z");
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String PROVIDER_DOWN = "provider down";
    private static final int CONCURRENT_BATCH = 6;
    private static final long WAIT_SECONDS = 10;

    @Autowired
    private DrainPendingDeliveries drain;

    @Autowired
    private DeliveryRepository deliveries;

    @Autowired
    private FakeEmailGateway gateway;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDeliveries() {
        jdbc.update("DELETE FROM notification_delivery");
    }

    @AfterEach
    void clearInjectedFailures() {
        gateway.clearInjectedFailures();
    }

    @Test
    @DisplayName("el lote se commitea como SENT y el correo queda en el gateway falso")
    void commitsASentDeliveryAndKeepsTheRenderedEmail() {
        Delivery pending = register("sent-once");
        int alreadySent = gateway.sentMessages().size();

        drain.drainOnce();

        Delivery sent = deliveries.findById(pending.id()).orElseThrow();
        assertThat(sent.status()).isEqualTo(DeliveryStatus.SENT);
        assertThat(sent.providerMessageId()).startsWith("fake-");
        assertThat(sent.sentAt()).isNotNull();
        assertThat(gateway.sentMessages()).hasSize(alreadySent + 1);
        EmailMessage email = gateway.sentMessages().getLast();
        assertThat(email.to()).isEqualTo(CAMILA_EMAIL);
        assertThat(email.subject()).isEqualTo("Feliz cumpleaños");
        assertThat(email.body()).contains("Camila Rojas");
    }

    @Test
    @DisplayName("un fallo queda FAILED y el drenado siguiente, ya commiteado, lo envía")
    void retriesAFailedDeliveryOnTheNextCommittedDrain() {
        Delivery pending = register("retry-once");
        gateway.failNext(PROVIDER_DOWN);

        drain.drainOnce();

        Delivery failed = deliveries.findById(pending.id()).orElseThrow();
        assertThat(failed.status()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(failed.failureKind()).isEqualTo(FailureKind.TRANSIENT);
        assertThat(failed.attempts()).isEqualTo(1);
        assertThat(failed.lastError()).isEqualTo(PROVIDER_DOWN);

        jdbc.update(
                "UPDATE notification_delivery SET next_attempt_at = ? WHERE id = ?",
                Timestamp.from(DUE),
                pending.id().value());
        drain.drainOnce();

        assertThat(deliveries.findById(pending.id()).orElseThrow().status()).isEqualTo(DeliveryStatus.SENT);
    }

    @Test
    @DisplayName("dos workers sobre el mismo lote entregan cada fila una sola vez")
    void twoConcurrentWorkersDeliverEachRowOnce() throws Exception {
        for (int index = 0; index < CONCURRENT_BATCH; index++) {
            register("concurrent-" + index);
        }
        int alreadySent = gateway.sentMessages().size();

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(() -> drainAfter(start));
            Future<Integer> second = pool.submit(() -> drainAfter(start));
            start.countDown();

            int attempted = first.get(WAIT_SECONDS, TimeUnit.SECONDS) + second.get(WAIT_SECONDS, TimeUnit.SECONDS);

            assertThat(attempted).isEqualTo(CONCURRENT_BATCH);
        } finally {
            pool.shutdownNow();
        }

        assertThat(gateway.sentMessages()).hasSize(alreadySent + CONCURRENT_BATCH);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM notification_delivery WHERE status = 'SENT'", Integer.class))
                .isEqualTo(CONCURRENT_BATCH);
    }

    private int drainAfter(CountDownLatch start) throws InterruptedException {
        if (!start.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
            throw new IllegalStateException("the workers did not start");
        }
        return drain.drainOnce();
    }

    private Delivery register(String key) {
        DeliveryOutcome outcome = deliveries.register(new NewDelivery(
                COMPANY_CHILE,
                BirthNotification.CODE,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                RecipientId.of(CAMILA_ID),
                CAMILA_EMAIL,
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                key,
                PAYLOAD,
                null,
                DUE,
                DUE));
        assertThat(outcome).isInstanceOf(DeliveryOutcome.Created.class);
        return ((DeliveryOutcome.Created) outcome).delivery();
    }
}
