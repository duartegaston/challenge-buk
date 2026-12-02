package cl.buk.notifications.application.send;

import cl.buk.notifications.domain.catalog.AbstractNotification;
import cl.buk.notifications.domain.catalog.DeduplicationKey;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.policy.RoutingPolicy;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.domain.port.RecipientResolver;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Registra la intención de envío. No llama al proveedor: la fila queda en la
 * misma transacción que el caller, y si esa operación revierte, el outbox también.
 */
@Service
public class SendNotification {

    private static final String MISSING_EMAIL = "missing_email";
    private static final String KEY_SEPARATOR = ":";
    private static final String PAYLOAD_NOT_STORABLE = "notification payload could not be stored";

    private final RecipientResolver recipients;
    private final RoutingPolicy routing;
    private final DeliveryRepository deliveries;
    private final ObjectMapper json;
    private final Clock clock;

    public SendNotification(
            RecipientResolver recipients,
            RoutingPolicy routing,
            DeliveryRepository deliveries,
            ObjectMapper json,
            Clock clock) {
        this.recipients = recipients;
        this.routing = routing;
        this.deliveries = deliveries;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public <P extends NotificationPayload> DispatchResult send(
            AbstractNotification<P> definition,
            RecipientId recipientId,
            P payload) {
        P typed = definition.requirePayload(payload);
        Recipient recipient = recipients.find(recipientId)
                .orElseThrow(() -> new RecipientNotFoundException(recipientId));
        DeliveryPlan plan = new DeliveryPlan(
                recipient, routing.channelsFor(definition.category(), definition.urgency()));
        String payloadJson = write(typed);
        Instant requestedAt = clock.instant();
        DeduplicationKey deduplication = definition.deduplicationKey(recipient.id(), typed);

        List<DeliveryOutcome> outcomes = new ArrayList<>();
        for (Channel channel : plan.channels()) {
            outcomes.add(deliveries.register(
                    newDelivery(definition, plan, channel, deduplication, payloadJson, requestedAt)));
        }
        return new DispatchResult(outcomes);
    }

    private NewDelivery newDelivery(
            AbstractNotification<?> definition,
            DeliveryPlan plan,
            Channel channel,
            DeduplicationKey deduplication,
            String payloadJson,
            Instant requestedAt) {
        Recipient recipient = plan.recipient();
        // Sin email no hay correo que enviar, pero la fila queda para poder explicar por qué no salió.
        boolean deliverable = plan.canDeliver(channel);
        return new NewDelivery(
                recipient.companyId(),
                definition.code(),
                definition.category(),
                definition.urgency(),
                recipient.id(),
                recipient.email(),
                channel,
                deliverable ? DeliveryStatus.PENDING : DeliveryStatus.SUPPRESSED,
                deduplication.value() + KEY_SEPARATOR + channel.name(),
                payloadJson,
                deliverable ? null : MISSING_EMAIL,
                requestedAt,
                deliverable ? requestedAt : null);
    }

    private String write(NotificationPayload payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(PAYLOAD_NOT_STORABLE, exception);
        }
    }
}
