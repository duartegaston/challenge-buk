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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeliveryTest {

    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final RecipientId CAMILA = RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final NotificationCode BIRTHDAY = NotificationCode.of("employee.birthday");
    private static final Instant REQUESTED_AT = Instant.parse("2026-12-02T15:00:00Z");
    private static final Instant SENT_AT = Instant.parse("2026-12-02T15:00:01Z");
    private static final Instant NEXT_ATTEMPT = Instant.parse("2026-12-02T15:01:00Z");
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String PROVIDER_MESSAGE_ID = "sg-1";
    private static final String PROVIDER_DOWN = "provider down";
    private static final String FAILED_REQUIRED =
            "a failed delivery needs a retryable failure, an error and a next attempt";

    @Test
    @DisplayName("un envío aceptado guarda el id del proveedor y suma el intento")
    void keepsTheProviderMessageIdAndCountsTheAttemptWhenItIsSent() {
        Delivery sent = pending().sent(PROVIDER_MESSAGE_ID, SENT_AT);

        assertThat(sent.status()).isEqualTo(DeliveryStatus.SENT);
        assertThat(sent.providerMessageId()).isEqualTo(PROVIDER_MESSAGE_ID);
        assertThat(sent.sentAt()).isEqualTo(SENT_AT);
        assertThat(sent.attempts()).isEqualTo(1);
        assertThat(sent.nextAttemptAt()).isNull();
    }

    @Test
    @DisplayName("sin id del proveedor no hay nada que auditar de ese envío")
    void rejectsASentDeliveryWithoutTheProviderMessageId() {
        Delivery pending = pending();

        assertThatThrownBy(() -> pending.sent(" ", SENT_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a sent delivery needs the provider message id and the time");
    }

    @Test
    @DisplayName("un fallo reintentable necesita cuándo se reintenta: sin fecha, el worker no lo vuelve a tomar")
    void rejectsAFailedDeliveryWithoutANextAttempt() {
        Delivery pending = pending();

        assertThatThrownBy(() -> pending.failed(FailureKind.TRANSIENT, PROVIDER_DOWN, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(FAILED_REQUIRED);
    }

    @Test
    @DisplayName("un error permanente no es un FAILED: se descarta")
    void rejectsAPermanentFailureAsRetryable() {
        Delivery pending = pending();

        assertThatThrownBy(() -> pending.failed(FailureKind.PERMANENT, PROVIDER_DOWN, NEXT_ATTEMPT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(FAILED_REQUIRED);
    }

    @Test
    @DisplayName("un descarte sin motivo deja la bitácora sin explicación")
    void rejectsADiscardedDeliveryWithoutAnError() {
        Delivery pending = pending();

        assertThatThrownBy(() -> pending.discarded(FailureKind.PERMANENT, " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a discarded delivery needs a failure kind and an error");
    }

    @Test
    @DisplayName("un descarte suma el intento y se queda sin próximo")
    void countsTheAttemptAndClearsTheRetryWhenItIsDiscarded() {
        Delivery discarded = pending()
                .failed(FailureKind.TRANSIENT, PROVIDER_DOWN, NEXT_ATTEMPT)
                .discarded(FailureKind.TRANSIENT, PROVIDER_DOWN);

        assertThat(discarded.status()).isEqualTo(DeliveryStatus.DISCARDED);
        assertThat(discarded.attempts()).isEqualTo(2);
        assertThat(discarded.lastError()).isEqualTo(PROVIDER_DOWN);
        assertThat(discarded.nextAttemptAt()).isNull();
        assertThat(discarded.sentAt()).isNull();
    }

    private static Delivery pending() {
        return new Delivery(
                DeliveryId.of(UUID.randomUUID()),
                COMPANY_CHILE,
                BIRTHDAY,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                CAMILA,
                "camila.rojas@example.com",
                Channel.EMAIL,
                DeliveryStatus.PENDING,
                "employee.birthday:" + CAMILA.value() + ":2026-12-02:EMAIL",
                PAYLOAD,
                0,
                null,
                null,
                null,
                null,
                REQUESTED_AT,
                REQUESTED_AT,
                null);
    }
}
