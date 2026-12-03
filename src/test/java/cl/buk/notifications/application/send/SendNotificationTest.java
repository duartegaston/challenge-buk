package cl.buk.notifications.application.send;

import cl.buk.notifications.domain.catalog.AbstractNotification;
import cl.buk.notifications.domain.catalog.DeduplicationKey;
import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.catalog.birthday.BirthdayPayload;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.policy.AntiSpamPolicy;
import cl.buk.notifications.domain.policy.RoutingPolicy;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.domain.port.QuotaCounter;
import cl.buk.notifications.domain.port.RecipientResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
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
    private static final LocalDate NEXT_CELEBRATION = LocalDate.parse("2026-12-03");
    private static final int HIGH_QUOTA = 100;
    private static final int ONE_PER_DAY = 1;
    private static final UUID COMPANY = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final RecipientId CAMILA_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final RecipientId MATIAS_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002"));
    private static final RecipientId IGNACIO_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003"));
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final ZoneId SANTIAGO = ZoneId.of("America/Santiago");

    private final BirthNotification birthday = new BirthNotification();
    private final InMemoryDeliveryRepository deliveries = new InMemoryDeliveryRepository();
    private final Map<RecipientId, Recipient> people = new LinkedHashMap<>();

    private InMemoryQuotaCounter quota;
    private SendNotification sendNotification;

    @BeforeEach
    void setUp() {
        people.put(CAMILA_ID, person(CAMILA_ID, "Camila Rojas", CAMILA_EMAIL));
        people.put(MATIAS_ID, person(MATIAS_ID, "Matias Fuentes", "matias.fuentes@example.com"));
        people.put(IGNACIO_ID, person(IGNACIO_ID, "Ignacio Soto", null));
        quota = new InMemoryQuotaCounter();
        sendNotification = sender(normalRouting(), CLOCK, quota, HIGH_QUOTA);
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
        DispatchResult[] results = new DispatchResult[2];
        List<String> warnings = warningsFrom(() -> {
            results[0] = sendNotification.send(birthday, IGNACIO_ID, new BirthdayPayload(CELEBRATION));
            results[1] = sendNotification.send(birthday, IGNACIO_ID, new BirthdayPayload(CELEBRATION));
        });

        assertThat(results[0].outcomes()).singleElement().isInstanceOf(DeliveryOutcome.Created.class);
        assertThat(results[1].outcomes()).singleElement().isEqualTo(DeliveryOutcome.alreadyRegistered());
        assertThat(deliveries.all()).singleElement().satisfies(delivery -> {
            assertThat(delivery.channel()).isEqualTo(Channel.EMAIL);
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.SUPPRESSED);
            assertThat(delivery.recipientEmail()).isNull();
            assertThat(delivery.suppressionReason()).isEqualTo("missing_email");
            assertThat(delivery.nextAttemptAt()).isNull();
            assertThat(delivery.idempotencyKey()).isEqualTo(birthdayKey(IGNACIO_ID));
        });
        assertThat(quota.count(COMPANY, IGNACIO_ID)).isZero();
        assertThat(warnings).containsExactly(
                "delivery suppressed for recipient " + IGNACIO_ID.value() + ": missing_email");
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
        assertThat(quota.count(COMPANY, CAMILA_ID)).isEqualTo(1);
    }

    @Test
    @DisplayName("con el canal apagado no se registra nada")
    void registersNothingWhenNoChannelIsEnabled() {
        SendNotification silenced = sender(new RoutingPolicy(Map.of(), Set.of()), CLOCK, quota, HIGH_QUOTA);

        DispatchResult result = silenced.send(birthday, CAMILA_ID, new BirthdayPayload(CELEBRATION));

        assertThat(result.outcomes()).isEmpty();
        assertThat(deliveries.all()).isEmpty();
        assertThat(quota.count(COMPANY, CAMILA_ID)).isZero();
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

    @Test
    @DisplayName("con el cupo agotado la notificación normal queda suprimida y el cupo no se consume")
    void suppressesANormalNotificationWhenTheDailyQuotaIsExhausted() {
        InMemoryQuotaCounter limited = new InMemoryQuotaCounter();
        SendNotification sender = sender(normalRouting(), CLOCK, limited, ONE_PER_DAY);

        DispatchResult[] blocked = new DispatchResult[1];
        List<String> warnings = warningsFrom(() -> {
            sender.send(birthday, CAMILA_ID, new BirthdayPayload(CELEBRATION));
            blocked[0] = sender.send(birthday, CAMILA_ID, new BirthdayPayload(NEXT_CELEBRATION));
        });

        assertThat(blocked[0].outcomes()).singleElement().isInstanceOf(DeliveryOutcome.Created.class);
        assertThat(warnings).containsExactly(
                "delivery suppressed for recipient " + CAMILA_ID.value() + ": " + AntiSpamPolicy.DAILY_QUOTA);
        assertThat(deliveries.byKeyContaining(NEXT_CELEBRATION.toString())).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.SUPPRESSED);
            assertThat(delivery.suppressionReason()).isEqualTo(AntiSpamPolicy.DAILY_QUOTA);
            assertThat(delivery.nextAttemptAt()).isNull();
        });
        assertThat(limited.count(COMPANY, CAMILA_ID)).isEqualTo(ONE_PER_DAY);
    }

    @Test
    @DisplayName("una notificación crítica sale igual con el cupo agotado y no lo consume")
    void allowsCriticalNotificationsEvenWhenTheDailyQuotaIsExhausted() {
        InMemoryQuotaCounter limited = new InMemoryQuotaCounter();
        SendNotification sender = sender(celebrationRouting(), CLOCK, limited, ONE_PER_DAY);
        CriticalCelebration critical = new CriticalCelebration();

        sender.send(birthday, CAMILA_ID, new BirthdayPayload(CELEBRATION));
        DispatchResult admitted = sender.send(critical, CAMILA_ID, new BirthdayPayload(CELEBRATION));

        assertThat(admitted.outcomes()).singleElement().isInstanceOf(DeliveryOutcome.Created.class);
        assertThat(deliveries.byKeyContaining(CriticalCelebration.CODE.value())).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(delivery.urgency()).isEqualTo(Urgency.CRITICAL);
            assertThat(delivery.suppressionReason()).isNull();
        });
        assertThat(limited.count(COMPANY, CAMILA_ID)).isEqualTo(ONE_PER_DAY);
    }

    @Test
    @DisplayName("el cupo cambia de día a la medianoche de la empresa, no a la de UTC")
    void countsTheQuotaOnTheCompanyLocalDay() {
        LocalDate localDay = LocalDate.of(2026, 12, 1);
        Instant localMidnight = localDay.plusDays(1).atStartOfDay(SANTIAGO).toInstant();
        InMemoryQuotaCounter counter = new InMemoryQuotaCounter();

        sender(normalRouting(), Clock.fixed(localMidnight.minusSeconds(1), ZoneOffset.UTC), counter, HIGH_QUOTA)
                .send(birthday, CAMILA_ID, new BirthdayPayload(CELEBRATION));
        sender(normalRouting(), Clock.fixed(localMidnight, ZoneOffset.UTC), counter, HIGH_QUOTA)
                .send(birthday, MATIAS_ID, new BirthdayPayload(CELEBRATION));

        assertThat(localMidnight.minusSeconds(1).atZone(ZoneOffset.UTC).toLocalDate()).isAfter(localDay);
        assertThat(counter.usageDates(COMPANY, CAMILA_ID)).containsExactly(localDay);
        assertThat(counter.usageDates(COMPANY, MATIAS_ID)).containsExactly(localDay.plusDays(1));
    }

    private SendNotification sender(RoutingPolicy routing, Clock clock, QuotaCounter counter, int dailyQuota) {
        return new SendNotification(
                new InMemoryRecipientResolver(people),
                routing,
                new AntiSpamPolicy(dailyQuota),
                counter,
                deliveries,
                json(),
                clock);
    }

    private static List<String> warningsFrom(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(SendNotification.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            action.run();
        } finally {
            logger.detachAppender(appender);
        }
        return appender.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    private static RoutingPolicy normalRouting() {
        return new RoutingPolicy(
                Map.of(NotificationCategory.CELEBRATION, Map.of(Urgency.NORMAL, List.of(Channel.EMAIL))),
                Set.of(Channel.EMAIL));
    }

    private static RoutingPolicy celebrationRouting() {
        return new RoutingPolicy(
                Map.of(NotificationCategory.CELEBRATION, Map.of(
                        Urgency.NORMAL, List.of(Channel.EMAIL),
                        Urgency.CRITICAL, List.of(Channel.EMAIL))),
                Set.of(Channel.EMAIL));
    }

    private static Recipient person(RecipientId id, String name, String email) {
        return new Recipient(id, COMPANY, name, email, SANTIAGO);
    }

    private static String birthdayKey(RecipientId recipient) {
        return BirthNotification.CODE.value() + ":" + recipient.value() + ":" + CELEBRATION + ":" + Channel.EMAIL;
    }

    private static ObjectMapper json() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private static final class CriticalCelebration extends AbstractNotification<BirthdayPayload> {

        private static final NotificationCode CODE = NotificationCode.of("celebration.critical");

        @Override
        public NotificationCode code() {
            return CODE;
        }

        @Override
        public NotificationCategory category() {
            return NotificationCategory.CELEBRATION;
        }

        @Override
        public Urgency urgency() {
            return Urgency.CRITICAL;
        }

        @Override
        public Class<BirthdayPayload> payloadType() {
            return BirthdayPayload.class;
        }

        @Override
        public DeduplicationKey deduplicationKey(RecipientId recipient, BirthdayPayload payload) {
            return DeduplicationKey.of(code(), recipient, payload.celebrationDate().toString());
        }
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

    private static final class InMemoryQuotaCounter implements QuotaCounter {

        private final Map<QuotaKey, Integer> counts = new LinkedHashMap<>();
        private final Map<QuotaKey, List<LocalDate>> dates = new LinkedHashMap<>();

        @Override
        public int reserve(UUID companyId, RecipientId recipientId, LocalDate usageDate) {
            QuotaKey key = new QuotaKey(companyId, recipientId);
            dates.computeIfAbsent(key, ignored -> new ArrayList<>()).add(usageDate);
            return counts.merge(key, 1, Integer::sum);
        }

        @Override
        public void release(UUID companyId, RecipientId recipientId, LocalDate usageDate) {
            counts.merge(new QuotaKey(companyId, recipientId), -1, Integer::sum);
        }

        private int count(UUID companyId, RecipientId recipientId) {
            return counts.getOrDefault(new QuotaKey(companyId, recipientId), 0);
        }

        private List<LocalDate> usageDates(UUID companyId, RecipientId recipientId) {
            return List.copyOf(dates.getOrDefault(new QuotaKey(companyId, recipientId), List.of()));
        }

        private record QuotaKey(UUID companyId, RecipientId recipientId) {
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
        public DeliveryPage search(DeliveryFilter filter) {
            throw new UnsupportedOperationException("this test does not search history");
        }

        @Override
        public int archiveTerminal(Instant cutoff, int batchSize) {
            return 0;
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

        private Delivery byKeyContaining(String fragment) {
            return all().stream()
                    .filter(delivery -> delivery.idempotencyKey().contains(fragment))
                    .findFirst()
                    .orElseThrow();
        }
    }
}
