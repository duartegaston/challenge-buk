package cl.buk.notifications.domain.delivery;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;

import java.time.Instant;
import java.util.UUID;

/**
 * Fila persistida del outbox, ya traducida fuera de JPA.
 */
public record Delivery(
        DeliveryId id,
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
        int attempts,
        String lastError,
        FailureKind failureKind,
        String providerMessageId,
        String suppressionReason,
        Instant requestedAt,
        Instant nextAttemptAt,
        Instant sentAt) {
}
