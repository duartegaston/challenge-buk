package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PendingDeliveryLockTest extends PostgresIntegrationTest {

    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CAMILA_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final NotificationCode BIRTHDAY = NotificationCode.of("employee.birthday");
    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final int PENDING_BATCH = 4;
    private static final int WORKER_BATCH = 2;
    private static final long WAIT_SECONDS = 5;

    @Autowired
    private DeliveryRepository deliveries;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    @BeforeEach
    void cleanDeliveries() {
        jdbc.update("DELETE FROM notification_delivery");
    }

    @Test
    @DisplayName("dos workers sobre el mismo lote se reparten las filas y ninguno toma una ya bloqueada")
    void twoWorkersLockDisjointRowsFromTheSameBatch() throws Exception {
        for (int index = 0; index < PENDING_BATCH; index++) {
            register("key-" + index, DeliveryStatus.PENDING, NOW);
        }

        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch selected = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> claim(started, selected, release));
            var second = pool.submit(() -> claim(started, selected, release));
            started.countDown();
            try {
                assertThat(selected.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
            }

            List<UUID> left = first.get(WAIT_SECONDS, TimeUnit.SECONDS);
            List<UUID> right = second.get(WAIT_SECONDS, TimeUnit.SECONDS);
            Set<UUID> claimed = new HashSet<>();
            claimed.addAll(left);
            claimed.addAll(right);
            assertThat(left).isNotEmpty();
            assertThat(right).isNotEmpty();
            assertThat(left.size() + right.size()).isEqualTo(claimed.size());
            assertThat(claimed).hasSize(PENDING_BATCH);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("el worker no toma filas futuras ni las que ya no están pendientes, y respeta el orden y el tamaño del lote")
    void locksOnlyDuePendingDeliveriesInAttemptOrder() {
        Delivery later = register("later", DeliveryStatus.PENDING, NOW.plusSeconds(60));
        Delivery earlier = register("earlier", DeliveryStatus.PENDING, NOW.minusSeconds(60));
        register("future", DeliveryStatus.PENDING, NOW.plusSeconds(3600));
        register("sent", DeliveryStatus.SENT, NOW.minusSeconds(120));

        List<Delivery> locked = new TransactionTemplate(transactions)
                .execute(status -> deliveries.lockPending(NOW, 1));

        assertThat(locked).extracting(delivery -> delivery.id()).containsExactly(earlier.id());
        assertThat(locked).extracting(delivery -> delivery.id()).doesNotContain(later.id());
    }

    @Test
    @DisplayName("una fila FAILED con el reintento vencido vuelve a la cola")
    void locksAFailedDeliveryWhoseRetryIsDue() {
        Delivery due = register("retry-due", DeliveryStatus.FAILED, NOW.minusSeconds(5));
        Delivery waiting = register("retry-waiting", DeliveryStatus.FAILED, NOW.plusSeconds(60));

        List<Delivery> locked = new TransactionTemplate(transactions)
                .execute(status -> deliveries.lockPending(NOW, 10));

        assertThat(locked).extracting(delivery -> delivery.id()).containsExactly(due.id());
        assertThat(locked).extracting(delivery -> delivery.id()).doesNotContain(waiting.id());
    }

    @Test
    @DisplayName("sin transacción no hay lock que sostener")
    void refusesToLockOutsideATransaction() {
        assertThatThrownBy(() -> deliveries.lockPending(NOW, 1))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private List<UUID> claim(CountDownLatch started, CountDownLatch selected, CountDownLatch release) {
        List<UUID> ids = new TransactionTemplate(transactions).execute(status -> {
            await(started);
            List<Delivery> locked = deliveries.lockPending(NOW, WORKER_BATCH);
            selected.countDown();
            await(selected);
            await(release);
            return locked.stream().map(delivery -> delivery.id().value()).toList();
        });
        return ids == null ? List.of() : ids;
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("workers did not meet");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for the other worker", exception);
        }
    }

    private Delivery register(String key, DeliveryStatus status, Instant nextAttemptAt) {
        var outcome = deliveries.register(new NewDelivery(
                COMPANY_CHILE,
                BIRTHDAY,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                RecipientId.of(CAMILA_ID),
                CAMILA_EMAIL,
                Channel.EMAIL,
                status,
                key,
                PAYLOAD,
                null,
                NOW,
                nextAttemptAt));
        assertThat(outcome).isInstanceOf(DeliveryOutcome.Created.class);
        return ((DeliveryOutcome.Created) outcome).delivery();
    }
}
