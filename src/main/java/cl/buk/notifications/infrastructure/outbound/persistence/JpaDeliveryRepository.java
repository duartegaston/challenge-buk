package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.DeliveryView;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class JpaDeliveryRepository implements DeliveryRepository {

    // ON CONFLICT y no un catch: Spring no soporta savepoints sobre Hibernate,
    // y atrapar la violación deja la transacción del caller en rollback-only.
    // El índice único sigue siendo quien garantiza una sola fila.
    private static final String INSERT_DELIVERY = """
            INSERT INTO notification_delivery (
                id, company_id, notification_code, category, urgency, recipient_id,
                recipient_email, channel, status, idempotency_key, payload, attempts,
                suppression_reason, requested_at, next_attempt_at)
            VALUES (
                :id, :companyId, :notificationCode, :category, :urgency, :recipientId,
                :recipientEmail, :channel, :status, :idempotencyKey, CAST(:payload AS jsonb), 0,
                :suppressionReason, :requestedAt, :nextAttemptAt)
            ON CONFLICT (idempotency_key) DO NOTHING
            """;

    private final DeliveryJpaRepository deliveries;
    private final EntityManager entityManager;

    JpaDeliveryRepository(DeliveryJpaRepository deliveries, EntityManager entityManager) {
        this.deliveries = deliveries;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public DeliveryOutcome register(NewDelivery delivery) {
        UUID id = UUID.randomUUID();
        int inserted = entityManager.createNativeQuery(INSERT_DELIVERY)
                .setParameter("id", id)
                .setParameter("companyId", delivery.companyId())
                .setParameter("notificationCode", delivery.notificationCode().value())
                .setParameter("category", delivery.category().name())
                .setParameter("urgency", delivery.urgency().name())
                .setParameter("recipientId", delivery.recipientId().value())
                .setParameter("recipientEmail", delivery.recipientEmail())
                .setParameter("channel", delivery.channel().name())
                .setParameter("status", delivery.status().name())
                .setParameter("idempotencyKey", delivery.idempotencyKey())
                .setParameter("payload", delivery.payload())
                .setParameter("suppressionReason", delivery.suppressionReason())
                .setParameter("requestedAt", delivery.requestedAt())
                .setParameter("nextAttemptAt", delivery.nextAttemptAt())
                .executeUpdate();
        if (inserted == 0) {
            return DeliveryOutcome.alreadyRegistered();
        }
        return DeliveryOutcome.created(fromNew(id, delivery));
    }

    private static Delivery fromNew(UUID id, NewDelivery delivery) {
        return new Delivery(
                DeliveryId.of(id),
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
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Delivery> findById(DeliveryId id) {
        return deliveries.findById(id.value()).map(this::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Delivery> lockPending(Instant now, int batchSize) {
        return deliveries.lockPendingBatch(now, batchSize).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DeliveryPage search(DeliveryFilter filter) {
        var page = deliveries.findAll(matching(filter), PageRequest.of(filter.page(), filter.size()));
        return new DeliveryPage(
                page.getContent().stream().map(JpaDeliveryRepository::toView).toList(),
                page.getTotalElements(),
                filter.page(),
                filter.size());
    }

    /**
     * La página y el conteo salen de la misma fila, sin relaciones.
     * El {@code ORDER BY} no va en el conteo: Postgres no lo necesita y
     * Hibernate arma esa consulta con otro tipo de resultado.
     */
    private static Specification<DeliveryEntity> matching(DeliveryFilter filter) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("companyId"), filter.companyId()));
            if (filter.recipientId() != null) {
                predicates.add(builder.equal(root.get("recipientId"), filter.recipientId().value()));
            }
            if (filter.notificationCode() != null) {
                predicates.add(builder.equal(root.get("notificationCode"), filter.notificationCode().value()));
            }
            if (filter.channel() != null) {
                predicates.add(builder.equal(root.get("channel"), filter.channel()));
            }
            if (filter.status() != null) {
                predicates.add(builder.equal(root.get("status"), filter.status()));
            }
            if (filter.requestedFrom() != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("requestedAt"), filter.requestedFrom()));
            }
            if (filter.requestedTo() != null) {
                predicates.add(builder.lessThan(root.get("requestedAt"), filter.requestedTo()));
            }
            if (query.getResultType() != Long.class && query.getResultType() != long.class) {
                query.orderBy(builder.desc(root.get("requestedAt")), builder.desc(root.get("id")));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static DeliveryView toView(DeliveryEntity entity) {
        return new DeliveryView(
                entity.getId(),
                entity.getCompanyId(),
                entity.getNotificationCode(),
                entity.getRecipientId(),
                entity.getRecipientEmail(),
                entity.getChannel(),
                entity.getStatus(),
                entity.getSuppressionReason(),
                entity.getRequestedAt(),
                entity.getSentAt());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(Delivery delivery) {
        DeliveryEntity entity = deliveries.findById(delivery.id().value())
                .orElseThrow(() -> new IllegalArgumentException("unknown delivery " + delivery.id().value()));
        entity.applyOutcome(delivery);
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
