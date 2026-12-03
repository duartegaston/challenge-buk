package cl.buk.notifications.domain.delivery;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NewDeliveryTest {

    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final RecipientId CAMILA = RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final NotificationCode BIRTHDAY = NotificationCode.of("employee.birthday");
    private static final Instant REQUESTED_AT = Instant.parse("2026-12-02T15:00:00Z");
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String IDEMPOTENCY_KEY = "employee.birthday:" + CAMILA.value() + ":2026-12-02:EMAIL";

    @Test
    @DisplayName("una fila pendiente sin próximo intento no entra a la cola: el worker filtra por esa fecha")
    void rejectsAPendingDeliveryWithoutANextAttempt() {
        assertThatThrownBy(() -> pending(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a pending delivery needs a next attempt time");
    }

    @Test
    @DisplayName("sin clave de idempotencia la base no puede garantizar un solo envío")
    void rejectsABlankIdempotencyKey() {
        assertThatThrownBy(() -> new NewDelivery(
                COMPANY_CHILE,
                BIRTHDAY,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                CAMILA,
                "camila.rojas@example.com",
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                " ",
                PAYLOAD,
                null,
                REQUESTED_AT,
                REQUESTED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("idempotency key is required");
    }

    @Test
    @DisplayName("sin empresa la fila quedaría fuera del alcance de cualquier consulta")
    void rejectsADeliveryWithoutACompany() {
        assertThatThrownBy(() -> new NewDelivery(
                null,
                BIRTHDAY,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                CAMILA,
                "camila.rojas@example.com",
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                IDEMPOTENCY_KEY,
                PAYLOAD,
                null,
                REQUESTED_AT,
                REQUESTED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("delivery is missing a required field");
    }

    @Test
    @DisplayName("sin payload el worker no puede renderizar el mensaje")
    void rejectsADeliveryWithoutAPayload() {
        assertThatThrownBy(() -> new NewDelivery(
                COMPANY_CHILE,
                BIRTHDAY,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                CAMILA,
                "camila.rojas@example.com",
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                IDEMPOTENCY_KEY,
                " ",
                null,
                REQUESTED_AT,
                REQUESTED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("delivery payload is required");
    }

    private static NewDelivery pending(Instant nextAttemptAt) {
        return new NewDelivery(
                COMPANY_CHILE,
                BIRTHDAY,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                CAMILA,
                "camila.rojas@example.com",
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                IDEMPOTENCY_KEY,
                PAYLOAD,
                null,
                REQUESTED_AT,
                nextAttemptAt);
    }
}
