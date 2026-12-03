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

    private static final String SENT_REQUIRED =
            "a sent delivery needs the provider message id and the time";
    private static final String FAILED_REQUIRED =
            "a failed delivery needs a retryable failure, an error and a next attempt";
    private static final String DISCARDED_REQUIRED = "a discarded delivery needs a failure kind and an error";

    public Delivery sent(String providerMessageId, Instant sentAt) {
        if (providerMessageId == null || providerMessageId.isBlank() || sentAt == null) {
            throw new IllegalArgumentException(SENT_REQUIRED);
        }
        return withOutcome(DeliveryStatus.SENT, attempts + 1, null, null, providerMessageId, null, sentAt);
    }

    public Delivery failed(FailureKind failureKind, String error, Instant nextAttemptAt) {
        if (failureKind == null || failureKind == FailureKind.PERMANENT
                || error == null || error.isBlank() || nextAttemptAt == null) {
            throw new IllegalArgumentException(FAILED_REQUIRED);
        }
        return withOutcome(DeliveryStatus.FAILED, attempts + 1, error, failureKind, null, nextAttemptAt, null);
    }

    public Delivery discarded(FailureKind failureKind, String error) {
        if (failureKind == null || error == null || error.isBlank()) {
            throw new IllegalArgumentException(DISCARDED_REQUIRED);
        }
        return withOutcome(DeliveryStatus.DISCARDED, attempts + 1, error, failureKind, null, null, null);
    }

    private Delivery withOutcome(
            DeliveryStatus status,
            int attempts,
            String lastError,
            FailureKind failureKind,
            String providerMessageId,
            Instant nextAttemptAt,
            Instant sentAt) {
        return new Delivery(
                id,
                companyId,
                notificationCode,
                category,
                urgency,
                recipientId,
                recipientEmail,
                channel,
                status,
                idempotencyKey,
                payload,
                attempts,
                lastError,
                failureKind,
                providerMessageId,
                suppressionReason,
                requestedAt,
                nextAttemptAt,
                sentAt);
    }
}
