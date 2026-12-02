package cl.buk.notifications.domain.catalog.birthday;

import cl.buk.notifications.domain.catalog.InvalidNotificationPayloadException;
import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BirthNotificationTest {

    private static final LocalDate CELEBRATION = LocalDate.parse("2026-12-01");

    private final BirthNotification notification = new BirthNotification();
    private final RecipientId ana = RecipientId.of(UUID.fromString("22222222-2222-2222-2222-222222222222"));
    private final RecipientId leo = RecipientId.of(UUID.fromString("33333333-3333-3333-3333-333333333333"));

    @Test
    @DisplayName("un cumpleaños es una celebración normal, identificada por su código")
    void describesABirthdayAsANormalCelebration() {
        assertThat(notification.code()).isEqualTo(NotificationCode.of("employee.birthday"));
        assertThat(notification.category()).isEqualTo(NotificationCategory.CELEBRATION);
        assertThat(notification.urgency()).isEqualTo(Urgency.NORMAL);
        assertThat(notification.payloadType()).isEqualTo(BirthdayPayload.class);
    }

    @Test
    @DisplayName("la misma persona y el mismo día producen siempre la misma clave")
    void keepsAStableDeduplicationKeyForTheSamePersonAndDay() {
        BirthdayPayload payload = new BirthdayPayload(CELEBRATION);

        assertThat(notification.deduplicationKey(ana, payload))
                .isEqualTo(notification.deduplicationKey(ana, new BirthdayPayload(CELEBRATION)));
    }

    @Test
    @DisplayName("otro día u otra persona es otro cumpleaños")
    void changesTheDeduplicationKeyWhenTheDayOrThePersonChanges() {
        var onTheDay = notification.deduplicationKey(ana, new BirthdayPayload(CELEBRATION));

        assertThat(onTheDay).isNotEqualTo(
                notification.deduplicationKey(ana, new BirthdayPayload(CELEBRATION.plusDays(1))));
        assertThat(onTheDay).isNotEqualTo(
                notification.deduplicationKey(leo, new BirthdayPayload(CELEBRATION)));
    }

    @Test
    @DisplayName("sin fecha de celebración el payload no alcanza para deduplicar")
    void rejectsAPayloadWithoutACelebrationDate() {
        assertThatThrownBy(() -> new BirthdayPayload(null))
                .isInstanceOf(InvalidNotificationPayloadException.class);
    }

    @Test
    @DisplayName("un payload de otra notificación no se acepta como cumpleaños")
    void rejectsAPayloadOfAnotherNotification() {
        assertThatThrownBy(() -> notification.requirePayload(new OtherPayload()))
                .isInstanceOf(InvalidNotificationPayloadException.class)
                .hasMessageContaining("employee.birthday");
    }

    private record OtherPayload() implements NotificationPayload {
    }
}
