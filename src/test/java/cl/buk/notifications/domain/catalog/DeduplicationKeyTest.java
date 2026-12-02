package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeduplicationKeyTest {

    private final NotificationCode code = NotificationCode.of("employee.birthday");
    private final RecipientId recipient = RecipientId.of(UUID.fromString("22222222-2222-2222-2222-222222222222"));

    @Test
    @DisplayName("la misma notificación, persona y discriminador producen la misma clave")
    void isStableForTheSameNotificationRecipientAndDiscriminator() {
        DeduplicationKey first = DeduplicationKey.of(code, recipient, "2026-12-01");
        DeduplicationKey second = DeduplicationKey.of(code, recipient, "2026-12-01");

        assertThat(first).isEqualTo(second);
        assertThat(first.value()).isEqualTo(second.value());
        assertThat(first.value()).contains("employee.birthday", recipient.value().toString(), "2026-12-01");
    }

    @Test
    @DisplayName("otro código, otra persona u otro discriminador es otro envío")
    void changesWhenAnyPartChanges() {
        DeduplicationKey key = DeduplicationKey.of(code, recipient, "2026-12-01");

        assertThat(key).isNotEqualTo(DeduplicationKey.of(NotificationCode.of("employee.anniversary"), recipient, "2026-12-01"));
        assertThat(key).isNotEqualTo(DeduplicationKey.of(code, RecipientId.of(UUID.randomUUID()), "2026-12-01"));
        assertThat(key).isNotEqualTo(DeduplicationKey.of(code, recipient, "2026-12-02"));
    }

    @Test
    @DisplayName("sin discriminador la clave no puede garantizar un solo envío")
    void rejectsABlankDiscriminator() {
        assertThatThrownBy(() -> DeduplicationKey.of(code, recipient, "  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DeduplicationKey.of(null, recipient, "2026-12-01"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DeduplicationKey.of(code, null, "2026-12-01"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
