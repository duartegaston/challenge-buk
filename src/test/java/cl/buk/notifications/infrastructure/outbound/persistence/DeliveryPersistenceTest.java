package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeliveryPersistenceTest extends PostgresIntegrationTest {

    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CAMILA_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID IGNACIO_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final NotificationCode BIRTHDAY = NotificationCode.of("employee.birthday");
    private static final Instant REQUESTED_AT = Instant.parse("2026-12-02T15:00:00Z");
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String IDEMPOTENCY_KEY = "employee.birthday:" + CAMILA_ID + ":2026-12-02:EMAIL";

    private static final String[] DELIVERY_INDEXES = {
            "ux_delivery_idempotency",
            "ix_delivery_pending",
            "ix_delivery_audit",
            "ix_delivery_archivable"
    };

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private DeliveryRepository deliveries;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDeliveries() {
        jdbc.update("DELETE FROM notification_delivery");
    }

    @Test
    @DisplayName("el esquema deja los cuatro índices que usan el worker, la idempotencia, la auditoría y el archivado")
    void createsTheDeliveryIndexes() {
        assertThat(jdbc.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 'notification_delivery'", String.class))
                .contains(DELIVERY_INDEXES);
    }

    @Test
    @DisplayName("un alta pendiente se lee de vuelta con los mismos datos de dominio")
    void persistsAPendingDeliveryAndReadsItBack() throws Exception {
        Delivery saved = registered(deliveries.register(pending(CAMILA_ID, CAMILA_EMAIL, IDEMPOTENCY_KEY)));

        Delivery loaded = deliveries.findById(saved.id()).orElseThrow();

        // jsonb no conserva los espacios del texto original: vuelve el mismo documento
        assertThat(loaded)
                .usingRecursiveComparison()
                .ignoringFields("payload")
                .isEqualTo(new Delivery(
                        saved.id(),
                        COMPANY_CHILE,
                        BIRTHDAY,
                        NotificationCategory.CELEBRATION,
                        Urgency.NORMAL,
                        RecipientId.of(CAMILA_ID),
                        CAMILA_EMAIL,
                        Channel.EMAIL,
                        DeliveryStatus.PENDING,
                        IDEMPOTENCY_KEY,
                        PAYLOAD,
                        0,
                        null,
                        null,
                        null,
                        null,
                        REQUESTED_AT,
                        REQUESTED_AT,
                        null));
        assertThat(JSON.readTree(loaded.payload())).isEqualTo(JSON.readTree(PAYLOAD));
    }

    @Test
    @DisplayName("un destinatario sin email queda registrado: la ausencia es un dato, no un error de esquema")
    void persistsADeliveryWithoutRecipientEmail() {
        Delivery saved = registered(deliveries.register(pending(
                IGNACIO_ID, null, "employee.birthday:" + IGNACIO_ID + ":2026-12-02:EMAIL")));

        assertThat(deliveries.findById(saved.id()).orElseThrow().recipientEmail()).isNull();
    }

    private static Delivery registered(DeliveryOutcome outcome) {
        assertThat(outcome).isInstanceOf(DeliveryOutcome.Created.class);
        return ((DeliveryOutcome.Created) outcome).delivery();
    }

    private static NewDelivery pending(UUID recipientId, String email, String idempotencyKey) {
        return new NewDelivery(
                COMPANY_CHILE,
                BIRTHDAY,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                RecipientId.of(recipientId),
                email,
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                idempotencyKey,
                PAYLOAD,
                null,
                REQUESTED_AT,
                REQUESTED_AT);
    }
}
