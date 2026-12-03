package cl.buk.notifications.application.drain;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationDefinition;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.ChannelRenderer;
import cl.buk.notifications.domain.channel.RenderedMessage;
import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.channel.email.GatewayResult;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.FailureKind;
import cl.buk.notifications.domain.policy.DeliveryCircuitBreaker;
import cl.buk.notifications.domain.policy.FailureClassifier;
import cl.buk.notifications.domain.policy.RetryPolicy;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.domain.port.EmailGateway;
import cl.buk.notifications.domain.port.RecipientResolver;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Saca un lote del outbox y lo entrega. La transacción del lote es el lock:
 * el proveedor se llama con la fila tomada. Un fallo se guarda como
 * {@code FAILED} y no se relanza, para no revertir el resto del lote.
 */
public class DrainPendingDeliveries {

    private static final Logger log = LoggerFactory.getLogger(DrainPendingDeliveries.class);

    private static final String BATCH_SIZE = "batch size must be positive";
    private static final String DUPLICATE_DEFINITION = "duplicate notification definition ";
    private static final String DUPLICATE_RENDERER = "duplicate renderer for ";
    private static final String MISSING_EMAIL = "missing_email";
    private static final String PAYLOAD_UNREADABLE = "notification payload could not be read";
    private static final String DELIVERY_FAILED = "delivery failed";

    private final DeliveryRepository deliveries;
    private final RecipientResolver recipients;
    private final Map<NotificationCode, NotificationDefinition> definitions;
    private final Map<Channel, ChannelRenderer> renderers;
    private final EmailGateway gateway;
    private final FailureClassifier failures;
    private final RetryPolicy retries;
    private final DeliveryCircuitBreaker breaker;
    private final ObjectMapper json;
    private final Clock clock;
    private final int batchSize;

    public DrainPendingDeliveries(
            DeliveryRepository deliveries,
            RecipientResolver recipients,
            List<NotificationDefinition> definitions,
            List<ChannelRenderer> renderers,
            EmailGateway gateway,
            FailureClassifier failures,
            RetryPolicy retries,
            DeliveryCircuitBreaker breaker,
            ObjectMapper json,
            Clock clock,
            int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException(BATCH_SIZE);
        }
        this.deliveries = deliveries;
        this.recipients = recipients;
        this.definitions = indexDefinitions(definitions);
        this.renderers = indexRenderers(renderers);
        this.gateway = gateway;
        this.failures = failures;
        this.retries = retries;
        this.breaker = breaker;
        this.json = json;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    @Transactional
    public int drainOnce() {
        Instant now = clock.instant();
        if (breaker.isOpen(now)) {
            return 0;
        }
        List<Delivery> batch = deliveries.lockPending(now, batchSize);
        int attempted = 0;
        for (Delivery delivery : batch) {
            if (breaker.isOpen(now)) {
                break;
            }
            attempt(delivery, now);
            attempted++;
        }
        return attempted;
    }

    private void attempt(Delivery delivery, Instant now) {
        try {
            EmailMessage message = render(delivery);
            switch (gateway.send(message)) {
                case GatewayResult.Success success -> {
                    breaker.recordSuccess();
                    deliveries.update(delivery.sent(success.providerMessageId(), now));
                }
                case GatewayResult.Failure failure -> recordFailure(delivery, failure, now);
            }
        } catch (DeliveryNotRenderableException exception) {
            log.warn("delivery {} was discarded: {}", delivery.id().value(), exception.getMessage());
            deliveries.update(delivery.discarded(FailureKind.PERMANENT, errorOf(exception)));
        } catch (RuntimeException exception) {
            recordFailure(delivery, GatewayResult.failure(errorOf(exception)), now);
        }
    }

    private void recordFailure(Delivery delivery, GatewayResult.Failure failure, Instant now) {
        FailureKind kind = failures.classify(failure);
        int attempts = delivery.attempts() + 1;
        Optional<Instant> next = retries.nextAttempt(now, attempts, kind, failure.retryAfter());
        Delivery updated = next
                .map(when -> delivery.failed(kind, failure.error(), when))
                .orElseGet(() -> delivery.discarded(kind, failure.error()));
        if (kind != FailureKind.PERMANENT) {
            breaker.recordFailure(now);
        }
        log.warn("delivery {} was not sent ({}): {}", delivery.id().value(), kind, failure.error());
        deliveries.update(updated);
    }

    private EmailMessage render(Delivery delivery) {
        if (delivery.channel() != Channel.EMAIL) {
            throw new DeliveryNotRenderableException("unsupported channel " + delivery.channel());
        }
        if (delivery.recipientEmail() == null) {
            throw new DeliveryNotRenderableException(MISSING_EMAIL);
        }
        NotificationDefinition definition = definitions.get(delivery.notificationCode());
        if (definition == null) {
            throw new DeliveryNotRenderableException("unknown notification " + delivery.notificationCode().value());
        }
        ChannelRenderer renderer = renderers.get(delivery.channel());
        if (renderer == null || !renderer.supports(definition.code())) {
            throw new DeliveryNotRenderableException("no email renderer for " + definition.code().value());
        }
        Recipient recipient = recipients.find(delivery.recipientId())
                .orElseThrow(() -> new DeliveryNotRenderableException("recipient not found"));
        RenderedMessage rendered = renderer.render(definition, read(definition, delivery.payload()), recipient);
        return new EmailMessage(delivery.recipientEmail(), rendered.subject(), rendered.body());
    }

    private NotificationPayload read(NotificationDefinition definition, String payload) {
        try {
            return json.readValue(payload, definition.payloadType());
        } catch (JsonProcessingException exception) {
            throw new DeliveryNotRenderableException(PAYLOAD_UNREADABLE);
        }
    }

    private static String errorOf(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? DELIVERY_FAILED : message;
    }

    private static Map<NotificationCode, NotificationDefinition> indexDefinitions(
            List<NotificationDefinition> definitions) {
        Map<NotificationCode, NotificationDefinition> byCode = new HashMap<>();
        for (NotificationDefinition definition : definitions) {
            if (byCode.putIfAbsent(definition.code(), definition) != null) {
                throw new IllegalStateException(DUPLICATE_DEFINITION + definition.code().value());
            }
        }
        return Map.copyOf(byCode);
    }

    private static Map<Channel, ChannelRenderer> indexRenderers(List<ChannelRenderer> renderers) {
        Map<Channel, ChannelRenderer> byChannel = new HashMap<>();
        for (ChannelRenderer renderer : renderers) {
            if (byChannel.putIfAbsent(renderer.channel(), renderer) != null) {
                throw new IllegalStateException(DUPLICATE_RENDERER + renderer.channel());
            }
        }
        return Map.copyOf(byChannel);
    }
}
