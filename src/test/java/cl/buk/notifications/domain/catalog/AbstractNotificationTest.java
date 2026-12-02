package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AbstractNotificationTest {

    private static final NotificationCode SAMPLE_CODE = NotificationCode.of("sample.event");
    private static final String EVENT_ID = "evt-1";
    private static final RecipientId RECIPIENT = RecipientId.of(UUID.fromString("22222222-2222-2222-2222-222222222222"));

    private final SampleNotification notification = new SampleNotification();

    @Test
    @DisplayName("la definición describe qué pasó, sin elegir canal")
    void exposesCodeCategoryUrgencyAndPayloadType() {
        assertThat(notification.code()).isEqualTo(SAMPLE_CODE);
        assertThat(notification.category()).isEqualTo(NotificationCategory.CELEBRATION);
        assertThat(notification.urgency()).isEqualTo(Urgency.NORMAL);
        assertThat(notification.payloadType()).isEqualTo(SamplePayload.class);
    }

    @Test
    @DisplayName("un payload del tipo declarado se acepta y arma la clave de deduplicación")
    void acceptsAPayloadOfTheDeclaredType() {
        SamplePayload payload = new SamplePayload(EVENT_ID);

        assertThat(notification.requirePayload(payload)).isEqualTo(payload);
        assertThat(notification.deduplicationKey(RECIPIENT, payload).value())
                .contains(SAMPLE_CODE.value(), EVENT_ID);
    }

    @Test
    @DisplayName("un payload de otro tipo o ausente se rechaza antes de deduplicar")
    void rejectsAPayloadOfTheWrongType() {
        assertThatThrownBy(() -> notification.requirePayload(new OtherPayload(EVENT_ID)))
                .isInstanceOf(InvalidNotificationPayloadException.class)
                .hasMessageContaining(SAMPLE_CODE.value())
                .hasMessageContaining(SamplePayload.class.getSimpleName());
        assertThatThrownBy(() -> notification.requirePayload(null))
                .isInstanceOf(InvalidNotificationPayloadException.class);
    }

    private record SamplePayload(String eventId) implements NotificationPayload {
    }

    private record OtherPayload(String eventId) implements NotificationPayload {
    }

    private static final class SampleNotification extends AbstractNotification<SamplePayload> {

        @Override
        public NotificationCode code() {
            return SAMPLE_CODE;
        }

        @Override
        public NotificationCategory category() {
            return NotificationCategory.CELEBRATION;
        }

        @Override
        public Urgency urgency() {
            return Urgency.NORMAL;
        }

        @Override
        public Class<SamplePayload> payloadType() {
            return SamplePayload.class;
        }

        @Override
        public DeduplicationKey deduplicationKey(RecipientId recipient, SamplePayload payload) {
            return DeduplicationKey.of(code(), recipient, payload.eventId());
        }
    }
}
