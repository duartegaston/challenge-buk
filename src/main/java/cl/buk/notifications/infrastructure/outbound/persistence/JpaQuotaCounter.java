package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.port.QuotaCounter;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

@Repository
class JpaQuotaCounter implements QuotaCounter {

    // RETURNING devuelve el total ya incrementado. El conflicto es la fila del
    // día: dos reservas concurrentes se serializan en esa fila y ninguna lee
    // un total viejo.
    private static final String RESERVE = """
            INSERT INTO notification_daily_counter (company_id, recipient_id, usage_date, sent_count)
            VALUES (:companyId, :recipientId, :usageDate, 1)
            ON CONFLICT (company_id, recipient_id, usage_date)
            DO UPDATE SET sent_count = notification_daily_counter.sent_count + 1
            RETURNING sent_count
            """;

    private static final String RELEASE = """
            UPDATE notification_daily_counter
            SET sent_count = sent_count - 1
            WHERE company_id = :companyId
              AND recipient_id = :recipientId
              AND usage_date = :usageDate
            """;

    private static final String RELEASE_MISSED = "quota release did not match a reserved day";

    private final EntityManager entityManager;

    JpaQuotaCounter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public int reserve(UUID companyId, RecipientId recipientId, LocalDate usageDate) {
        Object reserved = entityManager.createNativeQuery(RESERVE)
                .setParameter("companyId", companyId)
                .setParameter("recipientId", recipientId.value())
                .setParameter("usageDate", usageDate)
                .getSingleResult();
        return ((Number) reserved).intValue();
    }

    @Override
    @Transactional
    public void release(UUID companyId, RecipientId recipientId, LocalDate usageDate) {
        int updated = entityManager.createNativeQuery(RELEASE)
                .setParameter("companyId", companyId)
                .setParameter("recipientId", recipientId.value())
                .setParameter("usageDate", usageDate)
                .executeUpdate();
        if (updated != 1) {
            throw new IllegalStateException(RELEASE_MISSED);
        }
    }
}
