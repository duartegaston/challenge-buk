package cl.buk.notifications.domain.delivery;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;

import java.time.Instant;
import java.util.UUID;

/**
 * Alta de una fila del outbox. El id lo asigna la persistencia.
 * Una fila {@link DeliveryStatus#PENDING} sin fecha de próximo intento
 * no la tomaría nunca el worker, porque la consulta filtra por esa fecha.
 */
public record NewDelivery(
        UUID companyId,
        NotificationCode notificationCode,
        NotificationCategory category,
        Urgency urgency,
        RecipientId recipientId,
        String recipientEmail,
        Channel channel,
        DeliveryStatus status,
        String idempotencyKey,
        String payload,
        String suppressionReason,
        Instant requestedAt,
        Instant nextAttemptAt) {

    private static final String REQUIRED = "delivery is missing a required field";
    private static final String KEY_REQUIRED = "idempotency key is required";
    private static final String PAYLOAD_REQUIRED = "delivery payload is required";
    private static final String PENDING_NEEDS_ATTEMPT =
            "a pending delivery needs a next attempt time";

    public NewDelivery {
        if (companyId == null || notificationCode == null || category == null || urgency == null
                || recipientId == null || channel == null || status == null || requestedAt == null) {
            throw new IllegalArgumentException(REQUIRED);
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException(KEY_REQUIRED);
        }
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException(PAYLOAD_REQUIRED);
        }
        if (status == DeliveryStatus.PENDING && nextAttemptAt == null) {
            throw new IllegalArgumentException(PENDING_NEEDS_ATTEMPT);
        }
    }
}
