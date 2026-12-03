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
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.FailureKind;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.policy.DeliveryCircuitBreaker;
import cl.buk.notifications.domain.policy.FailureClassifier;
import cl.buk.notifications.domain.policy.RetryPolicy;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.infrastructure.outbound.email.FakeEmailGateway;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DrainPendingDeliveriesTest {

    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");
    private static final UUID COMPANY = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final RecipientId CAMILA_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final String CAMILA_NAME = "Camila Rojas";
    private static final String SUBJECT = "Feliz cumpleaños";
    private static final String BODY = "Hola Camila";
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String PROVIDER_DOWN = "provider down";
    private static final String INVALID_MAILBOX = "invalid mailbox";
    private static final String SLOW_DOWN = "slow down";
    private static final Duration INITIAL_DELAY = Duration.ofMinutes(1);
    private static final Duration MAX_DELAY = Duration.ofMinutes(5);
    private static final Duration RETRY_AFTER = Duration.ofSeconds(30);
    private static final int MAX_ATTEMPTS = 5;
    private static final int TWO_ATTEMPTS = 2;
    private static final int BAD_REQUEST = 400;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int ONE = 1;
    private static final int TEN = 10;

    private final BirthNotification birthday = new BirthNotification();
    private final InMemoryDeliveryRepository deliveries = new InMemoryDeliveryRepository();
    private final FakeEmailGateway gateway = new FakeEmailGateway();
    private final AdjustableClock clock = new AdjustableClock(NOW);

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
            assertThat(delivery.failureKind()).isEqualTo(FailureKind.TRANSIENT);
            assertThat(delivery.nextAttemptAt()).isEqualTo(NOW.plus(INITIAL_DELAY));
            assertThat(delivery.sentAt()).isNull();
        });
        assertThat(gateway.sentMessages()).isEmpty();

        clock.advance(INITIAL_DELAY);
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

    @Test
    @DisplayName("un error permanente queda DISCARDED y no se reintenta")
    void discardsAPermanentProviderFailureWithoutRetrying() {
        Delivery pending = register("permanent");
        gateway.failNext(INVALID_MAILBOX, BAD_REQUEST, null);
        DrainPendingDeliveries drain = drain(TEN);

        List<String> warnings = warningsFrom(() -> {
            drain.drainOnce();
            clock.advance(MAX_DELAY);
            drain.drainOnce();
        });

        assertThat(deliveries.findById(pending.id()).orElseThrow()).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.DISCARDED);
            assertThat(delivery.failureKind()).isEqualTo(FailureKind.PERMANENT);
            assertThat(delivery.attempts()).isEqualTo(ONE);
            assertThat(delivery.lastError()).isEqualTo(INVALID_MAILBOX);
            assertThat(delivery.nextAttemptAt()).isNull();
        });
        assertThat(gateway.sentMessages()).isEmpty();
        assertThat(warnings).containsExactly(
                "delivery " + pending.id().value() + " was not sent (PERMANENT): " + INVALID_MAILBOX);
    }

    @Test
    @DisplayName("un rate limit espera el Retry-After del proveedor")
    void waitsForTheProviderRetryAfterWhenRateLimited() {
        Delivery pending = register("limited");
        gateway.failNext(SLOW_DOWN, TOO_MANY_REQUESTS, RETRY_AFTER);

        drain(TEN).drainOnce();

        assertThat(deliveries.findById(pending.id()).orElseThrow()).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(delivery.failureKind()).isEqualTo(FailureKind.RATE_LIMITED);
            assertThat(delivery.nextAttemptAt()).isEqualTo(NOW.plus(RETRY_AFTER));
        });
    }

    @Test
    @DisplayName("agotados los intentos, el fallo transitorio se descarta")
    void discardsATransientFailureOnceAttemptsAreExhausted() {
        Delivery pending = register("exhausted");
        DrainPendingDeliveries drain = drain(TEN, TWO_ATTEMPTS);
        gateway.failNext(PROVIDER_DOWN);

        drain.drainOnce();
        clock.advance(INITIAL_DELAY);
        gateway.failNext(PROVIDER_DOWN);
        drain.drainOnce();

        assertThat(deliveries.findById(pending.id()).orElseThrow()).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.DISCARDED);
            assertThat(delivery.failureKind()).isEqualTo(FailureKind.TRANSIENT);
            assertThat(delivery.attempts()).isEqualTo(TWO_ATTEMPTS);
        });
        assertThat(gateway.sentMessages()).isEmpty();
    }

    @Test
    @DisplayName("una fila que no se puede renderizar se descarta sin llamar al proveedor")
    void discardsADeliveryThatCannotBeRendered() {
        Delivery pending = register("unknown", NotificationCode.of("employee.unknown"));

        drain(TEN).drainOnce();

        assertThat(deliveries.findById(pending.id()).orElseThrow()).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.DISCARDED);
            assertThat(delivery.failureKind()).isEqualTo(FailureKind.PERMANENT);
        });
        assertThat(gateway.sentMessages()).isEmpty();
    }

    @Test
    @DisplayName("con el circuito abierto el worker no consume intentos")
    void doesNotConsumeAttemptsWhileTheCircuitIsOpen() {
        Delivery first = register("first");
        Delivery second = register("second");
        DrainPendingDeliveries drain = drain(TEN, MAX_ATTEMPTS, new DeliveryCircuitBreaker(ONE, Duration.ofMinutes(5)));
        gateway.failNext(PROVIDER_DOWN);

        assertThat(drain.drainOnce()).isEqualTo(ONE);
        assertThat(deliveries.findById(first.id()).orElseThrow().attempts()).isEqualTo(ONE);
        assertThat(deliveries.findById(second.id()).orElseThrow()).satisfies(delivery -> {
            assertThat(delivery.status()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(delivery.attempts()).isZero();
        });

        assertThat(drain.drainOnce()).isZero();
        assertThat(deliveries.findById(first.id()).orElseThrow().attempts()).isEqualTo(ONE);
        assertThat(deliveries.findById(second.id()).orElseThrow().attempts()).isZero();
        assertThat(gateway.sentMessages()).isEmpty();
    }

    @Test
    @DisplayName("un error permanente no abre el circuito")
    void doesNotOpenTheCircuitOnAPermanentFailure() {
        Delivery first = register("bad-address");
        Delivery second = register("another-bad-address");
        DrainPendingDeliveries drain = drain(TEN, MAX_ATTEMPTS, new DeliveryCircuitBreaker(ONE, Duration.ofMinutes(5)));
        gateway.failNext(INVALID_MAILBOX, BAD_REQUEST, null);
        gateway.failNext(INVALID_MAILBOX, BAD_REQUEST, null);

        assertThat(drain.drainOnce()).isEqualTo(2);
        assertThat(deliveries.findById(first.id()).orElseThrow().status()).isEqualTo(DeliveryStatus.DISCARDED);
        assertThat(deliveries.findById(second.id()).orElseThrow().status()).isEqualTo(DeliveryStatus.DISCARDED);
    }

    private static List<String> warningsFrom(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(DrainPendingDeliveries.class);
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

    private DrainPendingDeliveries drain(int batchSize) {
        return drain(batchSize, MAX_ATTEMPTS);
    }

    private DrainPendingDeliveries drain(int batchSize, int maxAttempts) {
        return drain(batchSize, maxAttempts, new DeliveryCircuitBreaker(100, Duration.ofMinutes(1)));
    }

    private DrainPendingDeliveries drain(int batchSize, int maxAttempts, DeliveryCircuitBreaker breaker) {
        return new DrainPendingDeliveries(
                deliveries,
                id -> Optional.of(new Recipient(id, COMPANY, CAMILA_NAME, CAMILA_EMAIL, ZoneId.of("America/Santiago"))),
                List.of(birthday),
                List.of(new FixedEmailRenderer()),
                gateway,
                new FailureClassifier(),
                new RetryPolicy(INITIAL_DELAY, MAX_DELAY, 0, maxAttempts, new Random(1)),
                breaker,
                json(),
                clock,
                batchSize);
    }

    private Delivery register(String key) {
        return register(key, BirthNotification.CODE);
    }

    private Delivery register(String key, NotificationCode code) {
        DeliveryOutcome outcome = deliveries.register(new NewDelivery(
                COMPANY,
                code,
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

    private static final class AdjustableClock extends Clock {

        private Instant instant;

        private AdjustableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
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
        public DeliveryPage search(DeliveryFilter filter) {
            throw new UnsupportedOperationException("this test does not search history");
        }

        @Override
        public int archiveTerminal(Instant cutoff, int batchSize) {
            return 0;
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
