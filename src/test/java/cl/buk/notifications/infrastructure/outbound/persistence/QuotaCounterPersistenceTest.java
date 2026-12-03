package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.port.QuotaCounter;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class QuotaCounterPersistenceTest extends PostgresIntegrationTest {

    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID COMPANY_MEXICO = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final RecipientId CAMILA_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final RecipientId LUCIA_ID =
            RecipientId.of(UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001"));
    private static final LocalDate USAGE_DATE = LocalDate.of(2026, 12, 2);

    @Autowired
    private QuotaCounter quota;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanCounters() {
        jdbc.update("DELETE FROM notification_daily_counter");
    }

    @Test
    @DisplayName("dos reservas del mismo día suman de a uno y devolver una deja el cupo como estaba")
    void reservesAtomicallyAndReleasesTheUnusedSlot() {
        assertThat(quota.reserve(COMPANY_CHILE, CAMILA_ID, USAGE_DATE)).isEqualTo(1);
        assertThat(quota.reserve(COMPANY_CHILE, CAMILA_ID, USAGE_DATE)).isEqualTo(2);

        quota.release(COMPANY_CHILE, CAMILA_ID, USAGE_DATE);

        assertThat(storedCount(COMPANY_CHILE, CAMILA_ID)).isEqualTo(1);
    }

    @Test
    @DisplayName("el cupo de una empresa no se mezcla con el de otra")
    void keepsEachCompanyOnItsOwnCounter() {
        quota.reserve(COMPANY_CHILE, CAMILA_ID, USAGE_DATE);
        quota.reserve(COMPANY_MEXICO, LUCIA_ID, USAGE_DATE);

        assertThat(storedCount(COMPANY_CHILE, CAMILA_ID)).isEqualTo(1);
        assertThat(storedCount(COMPANY_MEXICO, LUCIA_ID)).isEqualTo(1);
    }

    @Test
    @DisplayName("dos reservas concurrentes no leen el mismo total")
    void concurrentReservesSeeDistinctTotals() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(() -> quota.reserve(COMPANY_CHILE, CAMILA_ID, USAGE_DATE));
            Future<Integer> second = pool.submit(() -> quota.reserve(COMPANY_CHILE, CAMILA_ID, USAGE_DATE));

            assertThat(List.of(value(first), value(second))).containsExactlyInAnyOrder(1, 2);
        } finally {
            pool.shutdown();
        }
        assertThat(storedCount(COMPANY_CHILE, CAMILA_ID)).isEqualTo(2);
    }

    private int storedCount(UUID companyId, RecipientId recipientId) {
        return jdbc.queryForObject(
                """
                SELECT sent_count FROM notification_daily_counter
                WHERE company_id = ? AND recipient_id = ? AND usage_date = ?
                """,
                Integer.class,
                companyId,
                recipientId.value(),
                USAGE_DATE);
    }

    private static int value(Future<Integer> result) throws ExecutionException, InterruptedException {
        return result.get();
    }
}
