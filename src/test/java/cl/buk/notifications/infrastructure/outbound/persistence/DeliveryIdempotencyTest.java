package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeliveryIdempotencyTest extends PostgresIntegrationTest {

    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CAMILA_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final NotificationCode BIRTHDAY = NotificationCode.of("employee.birthday");
    private static final Instant REQUESTED_AT = Instant.parse("2026-12-02T15:00:00Z");
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String IDEMPOTENCY_KEY = "employee.birthday:" + CAMILA_ID + ":2026-12-02:EMAIL";
    private static final String DELIVERY_COUNT = "SELECT count(*) FROM notification_delivery";

    @Autowired
    private DeliveryRepository deliveries;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    @BeforeEach
    void cleanDeliveries() {
        jdbc.update("DELETE FROM notification_delivery");
    }

    @Test
    @DisplayName("dos altas con la misma clave dejan una sola fila y la segunda avisa que ya estaba")
    void keepsASingleRowWhenTheSameDeliveryIsRegisteredTwice() {
        NewDelivery delivery = pending(COMPANY_CHILE, IDEMPOTENCY_KEY);

        assertThat(deliveries.register(delivery)).isInstanceOf(DeliveryOutcome.Created.class);
        assertThat(deliveries.register(delivery)).isEqualTo(DeliveryOutcome.alreadyRegistered());
        assertThat(count()).isEqualTo(1);
    }

    @Test
    @DisplayName("el duplicado no revierte la transacción del caller: la primera fila sigue commiteada")
    void keepsTheFirstDeliveryWhenTheDuplicateHappensInsideTheCallerTransaction() {
        NewDelivery delivery = pending(COMPANY_CHILE, IDEMPOTENCY_KEY);

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThat(deliveries.register(delivery)).isInstanceOf(DeliveryOutcome.Created.class);
            assertThat(deliveries.register(delivery)).isEqualTo(DeliveryOutcome.alreadyRegistered());
        });

        assertThat(count()).isEqualTo(1);
    }

    @Test
    @DisplayName("una violación de clave foránea sigue siendo un error: no toda falla de integridad es un duplicado")
    void doesNotTreatAForeignKeyViolationAsAnIdempotentReplay() {
        NewDelivery unknownCompany = pending(UUID.randomUUID(), "employee.birthday:" + CAMILA_ID + ":other");

        assertThatThrownBy(() -> deliveries.register(unknownCompany))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count()).isZero();
    }

    private int count() {
        Integer rows = jdbc.queryForObject(DELIVERY_COUNT, Integer.class);
        return rows == null ? 0 : rows;
    }

    private static NewDelivery pending(UUID companyId, String idempotencyKey) {
        return new NewDelivery(
                companyId,
                BIRTHDAY,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                RecipientId.of(CAMILA_ID),
                "camila.rojas@example.com",
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                idempotencyKey,
                PAYLOAD,
                null,
                REQUESTED_AT,
                REQUESTED_AT);
    }
}
