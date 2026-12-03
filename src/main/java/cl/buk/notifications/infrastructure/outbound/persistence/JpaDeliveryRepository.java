package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.DeliveryView;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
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
            SELECT
                :id, :companyId, :notificationCode, :category, :urgency, :recipientId,
                :recipientEmail, :channel, :status, :idempotencyKey, CAST(:payload AS jsonb), 0,
                :suppressionReason, :requestedAt, :nextAttemptAt
            WHERE NOT EXISTS (
                SELECT 1 FROM notification_delivery_archive
                WHERE idempotency_key = :idempotencyKey)
            ON CONFLICT (idempotency_key) DO NOTHING
            """;

    private static final String ARCHIVE_TERMINAL = """
            WITH candidates AS (
                SELECT id
                FROM notification_delivery
                WHERE status IN ('SENT', 'DISCARDED', 'SUPPRESSED')
                  AND requested_at < :cutoff
                ORDER BY requested_at, id
                LIMIT :batchSize
                FOR UPDATE SKIP LOCKED
            ),
            moved AS (
                DELETE FROM notification_delivery AS delivery
                USING candidates
                WHERE delivery.id = candidates.id
                RETURNING delivery.id, delivery.company_id, delivery.notification_code,
                          delivery.recipient_id, delivery.recipient_email, delivery.channel,
                          delivery.status, delivery.suppression_reason, delivery.last_error,
                          delivery.idempotency_key, delivery.requested_at, delivery.sent_at
            )
            INSERT INTO notification_delivery_archive (
                id, company_id, notification_code, recipient_id, recipient_email,
                channel, status, suppression_reason, last_error, idempotency_key,
                requested_at, sent_at)
            SELECT id, company_id, notification_code, recipient_id, recipient_email,
                   channel, status, suppression_reason, last_error, idempotency_key,
                   requested_at, sent_at
            FROM moved
            """;

    private static final String HISTORY_COLUMNS = """
            id, company_id, notification_code, recipient_id, recipient_email,
            channel, status, suppression_reason, requested_at, sent_at, last_error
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
        String union = historyUnion(filter);
        long total = ((Number) bind(entityManager.createNativeQuery("SELECT count(*) FROM (" + union + ") history"), filter)
                .getSingleResult()).longValue();
        List<DeliveryView> items = total == 0
                ? List.of()
                : rows(bind(entityManager.createNativeQuery(
                        "SELECT * FROM (" + union + ") history ORDER BY requested_at DESC, id DESC LIMIT :limit OFFSET :offset"),
                filter)
                .setParameter("limit", filter.size())
                .setParameter("offset", (long) filter.page() * filter.size()));
        return new DeliveryPage(items, total, filter.page(), filter.size());
    }

    @Override
    @Transactional
    public int archiveTerminal(Instant cutoff, int batchSize) {
        return entityManager.createNativeQuery(ARCHIVE_TERMINAL)
                .setParameter("cutoff", cutoff)
                .setParameter("batchSize", batchSize)
                .executeUpdate();
    }

    /**
     * La misma consulta sobre las dos tablas. El predicado va en cada rama
     * para que Postgres use el índice de auditoría de cada una.
     */
    private static String historyUnion(DeliveryFilter filter) {
        String where = historyWhere(filter);
        return "SELECT " + HISTORY_COLUMNS + " FROM notification_delivery" + where
                + " UNION ALL SELECT " + HISTORY_COLUMNS + " FROM notification_delivery_archive" + where;
    }

    private static String historyWhere(DeliveryFilter filter) {
        StringBuilder where = new StringBuilder(" WHERE company_id = :companyId");
        if (filter.recipientId() != null) {
            where.append(" AND recipient_id = :recipientId");
        }
        if (filter.notificationCode() != null) {
            where.append(" AND notification_code = :notificationCode");
        }
        if (filter.channel() != null) {
            where.append(" AND channel = :channel");
        }
        if (filter.status() != null) {
            where.append(" AND status = :status");
        }
        if (filter.requestedFrom() != null) {
            where.append(" AND requested_at >= :requestedFrom");
        }
        if (filter.requestedTo() != null) {
            where.append(" AND requested_at < :requestedTo");
        }
        return where.toString();
    }

    private static Query bind(Query query, DeliveryFilter filter) {
        query.setParameter("companyId", filter.companyId());
        if (filter.recipientId() != null) {
            query.setParameter("recipientId", filter.recipientId().value());
        }
        if (filter.notificationCode() != null) {
            query.setParameter("notificationCode", filter.notificationCode().value());
        }
        if (filter.channel() != null) {
            query.setParameter("channel", filter.channel().name());
        }
        if (filter.status() != null) {
            query.setParameter("status", filter.status().name());
        }
        if (filter.requestedFrom() != null) {
            query.setParameter("requestedFrom", filter.requestedFrom());
        }
        if (filter.requestedTo() != null) {
            query.setParameter("requestedTo", filter.requestedTo());
        }
        return query;
    }

    @SuppressWarnings("unchecked")
    private static List<DeliveryView> rows(Query query) {
        List<Object[]> rows = query.getResultList();
        return rows.stream().map(JpaDeliveryRepository::toView).toList();
    }

    private static DeliveryView toView(Object[] row) {
        return new DeliveryView(
                uuid(row[0]),
                uuid(row[1]),
                (String) row[2],
                uuid(row[3]),
                (String) row[4],
                Channel.valueOf((String) row[5]),
                DeliveryStatus.valueOf((String) row[6]),
                (String) row[7],
                instant(row[8]),
                instant(row[9]),
                (String) row[10]);
    }

    private static UUID uuid(Object value) {
        if (value instanceof UUID id) {
            return id;
        }
        return UUID.fromString(value.toString());
    }

    private static Instant instant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof OffsetDateTime time) {
            return time.toInstant();
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        throw new IllegalStateException("unexpected timestamp " + value.getClass().getName());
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
