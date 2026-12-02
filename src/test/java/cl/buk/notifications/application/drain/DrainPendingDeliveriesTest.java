package cl.buk.notifications.application.drain;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationDefinition;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.ChannelRenderer;
import cl.buk.notifications.domain.channel.RenderedMessage;
import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.infrastructure.outbound.email.FakeEmailGateway;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DrainPendingDeliveriesTest {

    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID COMPANY = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final RecipientId CAMILA_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final String CAMILA_NAME = "Camila Rojas";
    private static final String SUBJECT = "Feliz cumpleaños";
    private static final String BODY = "Hola Camila";
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String PROVIDER_DOWN = "provider down";
    private static final int ONE = 1;
    private static final int TEN = 10;

    private final BirthNotification birthday = new BirthNotification();
    private final InMemoryDeliveryRepository deliveries = new InMemoryDeliveryRepository();
    private final FakeEmailGateway gateway = new FakeEmailGateway();

    @Test
    @DisplayName("un envío aceptado queda SENT con el id del proveedor")
    void marksTheDeliverySentWhenTheGatewayAcceptsIt() {
        Delivery pending = register("accepted");

        int drained = drain(TEN).drainOnce();

        assertThat(drained).isEqualTo(ONE);
        assertThat(deliveries.findById(pending.id()).orElseThrow()).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.SENT);
            assertThat(delivery.providerMessageId()).isEqualTo("fake-1");
            assertThat(delivery.sentAt()).isEqualTo(NOW);
            assertThat(delivery.attempts()).isEqualTo(ONE);
            assertThat(delivery.nextAttemptAt()).isNull();
            assertThat(delivery.lastError()).isNull();
        });
        assertThat(gateway.sentMessages()).containsExactly(new EmailMessage(CAMILA_EMAIL, SUBJECT, BODY));
    }

    @Test
    @DisplayName("un fallo queda FAILED y el drenado siguiente lo envía")
    void marksTheDeliveryFailedAndSendsItOnTheNextDrain() {
        Delivery pending = register("retry");
        gateway.failNext(PROVIDER_DOWN);
        DrainPendingDeliveries drain = drain(TEN);

        drain.drainOnce();

        assertThat(deliveries.findById(pending.id()).orElseThrow()).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(delivery.attempts()).isEqualTo(ONE);
            assertThat(delivery.lastError()).isEqualTo(PROVIDER_DOWN);
            assertThat(delivery.nextAttemptAt()).isEqualTo(NOW);
            assertThat(delivery.sentAt()).isNull();
        });
        assertThat(gateway.sentMessages()).isEmpty();

        drain.drainOnce();

        assertThat(deliveries.findById(pending.id()).orElseThrow().status()).isEqualTo(DeliveryStatus.SENT);
        assertThat(gateway.sentMessages()).containsExactly(new EmailMessage(CAMILA_EMAIL, SUBJECT, BODY));
    }

    @Test
    @DisplayName("un drenado no se lleva más filas que el tamaño del lote")
    void drainsAtMostTheBatchSize() {
        register("first");
        register("second");

        int drained = drain(ONE).drainOnce();

        assertThat(drained).isEqualTo(ONE);
        assertThat(deliveries.all())
                .filteredOn(delivery -> delivery.status() == DeliveryStatus.PENDING)
                .hasSize(ONE);
        assertThat(gateway.sentMessages()).hasSize(ONE);
    }

    private DrainPendingDeliveries drain(int batchSize) {
        return new DrainPendingDeliveries(
                deliveries,
                id -> Optional.of(new Recipient(id, COMPANY, CAMILA_NAME, CAMILA_EMAIL, ZoneId.of("America/Santiago"))),
                List.of(birthday),
                List.of(new FixedEmailRenderer()),
                gateway,
                json(),
                CLOCK,
                batchSize);
    }

    private Delivery register(String key) {
        DeliveryOutcome outcome = deliveries.register(new NewDelivery(
                COMPANY,
                BirthNotification.CODE,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                CAMILA_ID,
                CAMILA_EMAIL,
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                key,
                PAYLOAD,
                null,
                NOW,
                NOW));
        assertThat(outcome).isInstanceOf(DeliveryOutcome.Created.class);
        return ((DeliveryOutcome.Created) outcome).delivery();
    }

    private static ObjectMapper json() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private static final class FixedEmailRenderer implements ChannelRenderer {

        @Override
        public Channel channel() {
            return Channel.EMAIL;
        }

        @Override
        public boolean supports(NotificationCode code) {
            return BirthNotification.CODE.equals(code);
        }

        @Override
        public RenderedMessage render(NotificationDefinition definition, NotificationPayload payload, Recipient recipient) {
            return new RenderedMessage(Channel.EMAIL, SUBJECT, BODY);
        }
    }

    private static final class InMemoryDeliveryRepository implements DeliveryRepository {

        private final Map<UUID, Delivery> byId = new LinkedHashMap<>();

        @Override
        public DeliveryOutcome register(NewDelivery delivery) {
            boolean duplicate = byId.values().stream()
                    .anyMatch(existing -> existing.idempotencyKey().equals(delivery.idempotencyKey()));
            if (duplicate) {
                return DeliveryOutcome.alreadyRegistered();
            }
            Delivery created = new Delivery(
                    DeliveryId.of(UUID.randomUUID()),
                    delivery.companyId(),
                    delivery.notificationCode(),
                    delivery.category(),
                    delivery.urgency(),
                    delivery.recipientId(),
                    delivery.recipientEmail(),
                    delivery.channel(),
                    delivery.status(),
                    delivery.idempotencyKey(),
                    delivery.payload(),
                    0,
                    null,
                    null,
                    null,
                    delivery.suppressionReason(),
                    delivery.requestedAt(),
                    delivery.nextAttemptAt(),
                    null);
            byId.put(created.id().value(), created);
            return DeliveryOutcome.created(created);
        }

        @Override
        public Optional<Delivery> findById(DeliveryId id) {
            return Optional.ofNullable(byId.get(id.value()));
        }

        @Override
        public List<Delivery> lockPending(Instant now, int batchSize) {
            return byId.values().stream()
                    .filter(delivery -> delivery.status() == DeliveryStatus.PENDING
                            || delivery.status() == DeliveryStatus.FAILED)
                    .filter(delivery -> delivery.nextAttemptAt() != null && !delivery.nextAttemptAt().isAfter(now))
                    .sorted(Comparator.comparing(Delivery::nextAttemptAt))
                    .limit(batchSize)
                    .toList();
        }

        @Override
        public void update(Delivery delivery) {
            if (!byId.containsKey(delivery.id().value())) {
                throw new IllegalArgumentException("unknown delivery " + delivery.id().value());
            }
            byId.put(delivery.id().value(), delivery);
        }

        private List<Delivery> all() {
            return List.copyOf(byId.values());
        }
    }
}
