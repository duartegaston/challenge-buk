package cl.buk.notifications.application.send;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.catalog.birthday.BirthdayPayload;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.policy.RoutingPolicy;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.domain.port.RecipientResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SendNotificationTest {

    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LocalDate CELEBRATION = LocalDate.parse("2026-12-02");
    private static final UUID COMPANY = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final RecipientId CAMILA_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final RecipientId IGNACIO_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003"));
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";

    private final BirthNotification birthday = new BirthNotification();
    private final InMemoryDeliveryRepository deliveries = new InMemoryDeliveryRepository();
    private final Map<RecipientId, Recipient> people = new LinkedHashMap<>();

    private SendNotification sendNotification;

    @BeforeEach
    void setUp() {
        people.put(CAMILA_ID, person(CAMILA_ID, "Camila Rojas", CAMILA_EMAIL));
        people.put(IGNACIO_ID, person(IGNACIO_ID, "Ignacio Soto", null));
        sendNotification = sender(new RoutingPolicy(
                Map.of(NotificationCategory.CELEBRATION, Map.of(Urgency.NORMAL, List.of(Channel.EMAIL))),
                Set.of(Channel.EMAIL)));
    }

    @Test
    @DisplayName("registra un delivery pendiente por cada canal ruteado")
    void registersOnePendingDeliveryForEachRoutedChannel() {
        DispatchResult result = sendNotification.send(birthday, CAMILA_ID, new BirthdayPayload(CELEBRATION));

        assertThat(result.outcomes()).hasSize(1);
        assertThat(result.outcomes().getFirst()).isInstanceOf(DeliveryOutcome.Created.class);
        assertThat(deliveries.all()).singleElement().satisfies(delivery -> {
            assertThat(delivery.channel()).isEqualTo(Channel.EMAIL);
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(delivery.companyId()).isEqualTo(COMPANY);
            assertThat(delivery.recipientId()).isEqualTo(CAMILA_ID);
            assertThat(delivery.recipientEmail()).isEqualTo(CAMILA_EMAIL);
            assertThat(delivery.notificationCode()).isEqualTo(BirthNotification.CODE);
            assertThat(delivery.payload()).isEqualTo(PAYLOAD);
            assertThat(delivery.idempotencyKey()).isEqualTo(birthdayKey(CAMILA_ID));
            assertThat(delivery.requestedAt()).isEqualTo(NOW);
            assertThat(delivery.nextAttemptAt()).isEqualTo(NOW);
            assertThat(delivery.suppressionReason()).isNull();
        });
    }

    @Test
    @DisplayName("sin email el correo no queda pendiente, pero sí registrado con el motivo")
    void registersASuppressedDeliveryWhenTheRecipientHasNoEmail() {
        DispatchResult result = sendNotification.send(birthday, IGNACIO_ID, new BirthdayPayload(CELEBRATION));

        assertThat(result.outcomes()).singleElement().isInstanceOf(DeliveryOutcome.Created.class);
        assertThat(deliveries.all()).singleElement().satisfies(delivery -> {
            assertThat(delivery.channel()).isEqualTo(Channel.EMAIL);
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.SUPPRESSED);
            assertThat(delivery.recipientEmail()).isNull();
            assertThat(delivery.suppressionReason()).isEqualTo("missing_email");
            assertThat(delivery.nextAttemptAt()).isNull();
            assertThat(delivery.idempotencyKey()).isEqualTo(birthdayKey(IGNACIO_ID));
        });
    }

    @Test
    @DisplayName("enviar dos veces la misma notificación deja una sola fila")
    void doesNotRegisterASecondDeliveryWhenTheSameNotificationIsSentTwice() {
        BirthdayPayload payload = new BirthdayPayload(CELEBRATION);

        DispatchResult first = sendNotification.send(birthday, CAMILA_ID, payload);
        DispatchResult second = sendNotification.send(birthday, CAMILA_ID, payload);

        assertThat(first.outcomes()).singleElement().isInstanceOf(DeliveryOutcome.Created.class);
        assertThat(second.outcomes()).singleElement().isEqualTo(DeliveryOutcome.alreadyRegistered());
        assertThat(deliveries.all()).hasSize(1);
    }

    @Test
    @DisplayName("con el canal apagado no se registra nada")
    void registersNothingWhenNoChannelIsEnabled() {
        SendNotification silenced = sender(new RoutingPolicy(Map.of(), Set.of()));

        DispatchResult result = silenced.send(birthday, CAMILA_ID, new BirthdayPayload(CELEBRATION));

        assertThat(result.outcomes()).isEmpty();
        assertThat(deliveries.all()).isEmpty();
    }

    @Test
    @DisplayName("un destinatario que no existe no deja una fila")
    void rejectsAnUnknownRecipient() {
        RecipientId unknown = RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000099"));

        assertThatThrownBy(() -> sendNotification.send(birthday, unknown, new BirthdayPayload(CELEBRATION)))
                .isInstanceOf(RecipientNotFoundException.class)
                .hasMessageContaining(unknown.value().toString());
        assertThat(deliveries.all()).isEmpty();
    }

    private SendNotification sender(RoutingPolicy routing) {
        return new SendNotification(new InMemoryRecipientResolver(people), routing, deliveries, json(), CLOCK);
    }

    private static Recipient person(RecipientId id, String name, String email) {
        return new Recipient(id, COMPANY, name, email, ZoneId.of("America/Santiago"));
    }

    private static String birthdayKey(RecipientId recipient) {
        return BirthNotification.CODE.value() + ":" + recipient.value() + ":" + CELEBRATION + ":" + Channel.EMAIL;
    }

    private static ObjectMapper json() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private static final class InMemoryRecipientResolver implements RecipientResolver {

        private final Map<RecipientId, Recipient> people;

        private InMemoryRecipientResolver(Map<RecipientId, Recipient> people) {
            this.people = people;
        }

        @Override
        public Optional<Recipient> find(RecipientId id) {
            return Optional.ofNullable(people.get(id));
        }
    }

    private static final class InMemoryDeliveryRepository implements DeliveryRepository {

        private final Map<String, Delivery> byKey = new LinkedHashMap<>();

        @Override
        public DeliveryOutcome register(NewDelivery delivery) {
            Delivery existing = byKey.get(delivery.idempotencyKey());
            if (existing != null) {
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
            byKey.put(delivery.idempotencyKey(), created);
            return DeliveryOutcome.created(created);
        }

        @Override
        public Optional<Delivery> findById(DeliveryId id) {
            return byKey.values().stream().filter(delivery -> delivery.id().equals(id)).findFirst();
        }

        @Override
        public List<Delivery> lockPending(Instant now, int batchSize) {
            return List.of();
        }

        @Override
        public void update(Delivery delivery) {
            String key = byKey.entrySet().stream()
                    .filter(entry -> entry.getValue().id().equals(delivery.id()))
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("unknown delivery " + delivery.id().value()));
            byKey.put(key, delivery);
        }

        private List<Delivery> all() {
            return List.copyOf(byKey.values());
        }
    }
}
