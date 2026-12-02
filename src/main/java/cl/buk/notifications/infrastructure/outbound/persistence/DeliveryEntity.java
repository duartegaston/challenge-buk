package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.FailureKind;
import cl.buk.notifications.domain.delivery.NewDelivery;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_delivery")
class DeliveryEntity {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "notification_code", nullable = false, length = 120)
    private String notificationCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Urgency urgency;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    @Column(name = "recipient_email", length = 320)
    private String recipientEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Channel channel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeliveryStatus status;

    @Column(name = "idempotency_key", nullable = false, length = 400)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String payload;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error")
    private String lastError;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_kind", length = 20)
    private FailureKind failureKind;

    @Column(name = "provider_message_id", length = 160)
    private String providerMessageId;

    @Column(name = "suppression_reason", length = 400)
    private String suppressionReason;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    protected DeliveryEntity() {
    }

    UUID getId() {
        return id;
    }

    UUID getCompanyId() {
        return companyId;
    }

    String getNotificationCode() {
        return notificationCode;
    }

    NotificationCategory getCategory() {
        return category;
    }

    Urgency getUrgency() {
        return urgency;
    }

    UUID getRecipientId() {
        return recipientId;
    }

    String getRecipientEmail() {
        return recipientEmail;
    }

    Channel getChannel() {
        return channel;
    }

    DeliveryStatus getStatus() {
        return status;
    }

    String getIdempotencyKey() {
        return idempotencyKey;
    }

    String getPayload() {
        return payload;
    }

    int getAttempts() {
        return attempts;
    }

    String getLastError() {
        return lastError;
    }

    FailureKind getFailureKind() {
        return failureKind;
    }

    String getProviderMessageId() {
        return providerMessageId;
    }

    String getSuppressionReason() {
        return suppressionReason;
    }

    Instant getRequestedAt() {
        return requestedAt;
    }

    Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    Instant getSentAt() {
        return sentAt;
    }

    static DeliveryEntity from(UUID id, NewDelivery delivery) {
        DeliveryEntity entity = new DeliveryEntity();
        entity.id = id;
        entity.companyId = delivery.companyId();
        entity.notificationCode = delivery.notificationCode().value();
        entity.category = delivery.category();
        entity.urgency = delivery.urgency();
        entity.recipientId = delivery.recipientId().value();
        entity.recipientEmail = delivery.recipientEmail();
        entity.channel = delivery.channel();
        entity.status = delivery.status();
        entity.idempotencyKey = delivery.idempotencyKey();
        entity.payload = delivery.payload();
        entity.attempts = 0;
        entity.suppressionReason = delivery.suppressionReason();
        entity.requestedAt = delivery.requestedAt();
        entity.nextAttemptAt = delivery.nextAttemptAt();
        return entity;
    }
}
