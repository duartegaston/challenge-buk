package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
class JpaDeliveryRepository implements DeliveryRepository {

    private final DeliveryJpaRepository deliveries;

    JpaDeliveryRepository(DeliveryJpaRepository deliveries) {
        this.deliveries = deliveries;
    }

    @Override
    @Transactional
    public Delivery register(NewDelivery delivery) {
        DeliveryEntity saved = deliveries.saveAndFlush(DeliveryEntity.from(UUID.randomUUID(), delivery));
        return toDomain(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Delivery> findById(DeliveryId id) {
        return deliveries.findById(id.value()).map(this::toDomain);
    }

    private Delivery toDomain(DeliveryEntity entity) {
        return new Delivery(
                DeliveryId.of(entity.getId()),
                entity.getCompanyId(),
                NotificationCode.of(entity.getNotificationCode()),
                entity.getCategory(),
                entity.getUrgency(),
                RecipientId.of(entity.getRecipientId()),
                entity.getRecipientEmail(),
                entity.getChannel(),
                entity.getStatus(),
                entity.getIdempotencyKey(),
                entity.getPayload(),
                entity.getAttempts(),
                entity.getLastError(),
                entity.getFailureKind(),
                entity.getProviderMessageId(),
                entity.getSuppressionReason(),
                entity.getRequestedAt(),
                entity.getNextAttemptAt(),
                entity.getSentAt());
    }
}
