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
import cl.buk.notifications.domain.policy.AntiSpamPolicy;
import cl.buk.notifications.domain.policy.RoutingPolicy;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.domain.port.QuotaCounter;
import cl.buk.notifications.domain.port.RecipientResolver;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Registra la intención de envío. No llama al proveedor: la fila queda en la
 * misma transacción que el caller, y si esa operación revierte, el outbox también.
 */
@Service
public class SendNotification {

    private static final Logger log = LoggerFactory.getLogger(SendNotification.class);

    private static final String MISSING_EMAIL = "missing_email";
    private static final String KEY_SEPARATOR = ":";
    private static final String PAYLOAD_NOT_STORABLE = "notification payload could not be stored";

    private final RecipientResolver recipients;
    private final RoutingPolicy routing;
    private final AntiSpamPolicy antiSpam;
    private final QuotaCounter quota;
    private final DeliveryRepository deliveries;
    private final ObjectMapper json;
    private final Clock clock;

    public SendNotification(
            RecipientResolver recipients,
            RoutingPolicy routing,
            AntiSpamPolicy antiSpam,
            QuotaCounter quota,
            DeliveryRepository deliveries,
            ObjectMapper json,
            Clock clock) {
        this.recipients = recipients;
        this.routing = routing;
        this.antiSpam = antiSpam;
        this.quota = quota;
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
        LocalDate usageDate = antiSpam.usageDate(requestedAt, recipient.timeZone());
        DeduplicationKey deduplication = definition.deduplicationKey(recipient.id(), typed);
        boolean suppressedByQuota = reserveQuota(definition, plan, usageDate);

        List<DeliveryOutcome> outcomes = new ArrayList<>();
        boolean admitted = false;
        for (Channel channel : plan.channels()) {
            DeliveryOutcome outcome = deliveries.register(
                    newDelivery(definition, plan, channel, deduplication, payloadJson, requestedAt, suppressedByQuota));
            admitted = admitted || admitted(outcome);
            logSuppressed(recipient, outcome);
            outcomes.add(outcome);
        }
        // Un reintento idempotente no crea fila nueva: la reserva de ese intento se devuelve.
        if (!suppressedByQuota && !admitted && heldQuota(definition, plan)) {
            quota.release(recipient.companyId(), recipient.id(), usageDate);
        }
        return new DispatchResult(outcomes);
    }

    private <P extends NotificationPayload> boolean reserveQuota(
            AbstractNotification<P> definition, DeliveryPlan plan, LocalDate usageDate) {
        if (!heldQuota(definition, plan)) {
            return false;
        }
        Recipient recipient = plan.recipient();
        int sent = quota.reserve(recipient.companyId(), recipient.id(), usageDate);
        if (!antiSpam.exceeded(sent)) {
            return false;
        }
        // La fila SUPPRESSED tiene que commitear: revertir la transacción borraría
        // el motivo. El incremento se deshace en la misma transacción.
        quota.release(recipient.companyId(), recipient.id(), usageDate);
        return true;
    }

    private boolean heldQuota(AbstractNotification<?> definition, DeliveryPlan plan) {
        return antiSpam.appliesTo(definition.urgency()) && plan.hasDeliverableChannel();
    }

    private static void logSuppressed(Recipient recipient, DeliveryOutcome outcome) {
        if (outcome instanceof DeliveryOutcome.Created created
                && created.delivery().status() == DeliveryStatus.SUPPRESSED) {
            log.warn(
                    "delivery suppressed for recipient {}: {}",
                    recipient.id().value(),
                    created.delivery().suppressionReason());
        }
    }

    private static boolean admitted(DeliveryOutcome outcome) {
        return outcome instanceof DeliveryOutcome.Created created
                && created.delivery().status() == DeliveryStatus.PENDING;
    }

    private NewDelivery newDelivery(
            AbstractNotification<?> definition,
            DeliveryPlan plan,
            Channel channel,
            DeduplicationKey deduplication,
            String payloadJson,
            Instant requestedAt,
            boolean suppressedByQuota) {
        Recipient recipient = plan.recipient();
        boolean deliverable = plan.canDeliver(channel) && !suppressedByQuota;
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
                reason(plan, channel, suppressedByQuota),
                requestedAt,
                deliverable ? requestedAt : null);
    }

    private static String reason(DeliveryPlan plan, Channel channel, boolean suppressedByQuota) {
        if (!plan.canDeliver(channel)) {
            return MISSING_EMAIL;
        }
        if (suppressedByQuota) {
            return AntiSpamPolicy.DAILY_QUOTA;
        }
        return null;
    }

    private String write(NotificationPayload payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(PAYLOAD_NOT_STORABLE, exception);
        }
    }
}
