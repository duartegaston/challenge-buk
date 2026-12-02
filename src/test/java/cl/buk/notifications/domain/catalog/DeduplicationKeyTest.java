package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeduplicationKeyTest {

    private static final NotificationCode BIRTHDAY = NotificationCode.of("employee.birthday");
    private static final NotificationCode ANNIVERSARY = NotificationCode.of("employee.anniversary");
    private static final RecipientId RECIPIENT = RecipientId.of(UUID.fromString("22222222-2222-2222-2222-222222222222"));
    private static final String CELEBRATION_DAY = "2026-12-01";
    private static final String NEXT_DAY = "2026-12-02";
    private static final String BLANK_DISCRIMINATOR = "  ";

    @Test
    @DisplayName("la misma notificación, persona y discriminador producen la misma clave")
    void isStableForTheSameNotificationRecipientAndDiscriminator() {
        DeduplicationKey first = DeduplicationKey.of(BIRTHDAY, RECIPIENT, CELEBRATION_DAY);
        DeduplicationKey second = DeduplicationKey.of(BIRTHDAY, RECIPIENT, CELEBRATION_DAY);

        assertThat(first).isEqualTo(second);
        assertThat(first.value()).isEqualTo(second.value());
        assertThat(first.value()).contains(BIRTHDAY.value(), RECIPIENT.value().toString(), CELEBRATION_DAY);
    }

    @Test
    @DisplayName("otro código, otra persona u otro discriminador es otro envío")
    void changesWhenAnyPartChanges() {
        DeduplicationKey key = DeduplicationKey.of(BIRTHDAY, RECIPIENT, CELEBRATION_DAY);

        assertThat(key).isNotEqualTo(DeduplicationKey.of(ANNIVERSARY, RECIPIENT, CELEBRATION_DAY));
        assertThat(key).isNotEqualTo(DeduplicationKey.of(BIRTHDAY, RecipientId.of(UUID.randomUUID()), CELEBRATION_DAY));
        assertThat(key).isNotEqualTo(DeduplicationKey.of(BIRTHDAY, RECIPIENT, NEXT_DAY));
    }

    @Test
    @DisplayName("sin discriminador la clave no puede garantizar un solo envío")
    void rejectsABlankDiscriminator() {
        assertThatThrownBy(() -> DeduplicationKey.of(BIRTHDAY, RECIPIENT, BLANK_DISCRIMINATOR))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DeduplicationKey.of(null, RECIPIENT, CELEBRATION_DAY))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DeduplicationKey.of(BIRTHDAY, null, CELEBRATION_DAY))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
