package cl.buk.notifications.domain.channel.email;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailContentRegistryTest {

    private static final NotificationCode BIRTHDAY = NotificationCode.of("employee.birthday");
    private static final NotificationCode ANNIVERSARY = NotificationCode.of("employee.anniversary");

    @Test
    @DisplayName("dos renderers para el mismo código no pueden convivir: el segundo se descubriría tarde")
    void rejectsTwoRenderersForTheSameNotificationCode() {
        EmailContentRenderer first = renderer(BIRTHDAY, "primero");
        EmailContentRenderer second = renderer(BIRTHDAY, "segundo");

        assertThatThrownBy(() -> new EmailContentRegistry(List.of(first, second)))
                .isInstanceOf(DuplicateEmailContentException.class)
                .hasMessageContaining(BIRTHDAY.value());
    }

    @Test
    @DisplayName("el registry devuelve el renderer del código y nada para uno que no tiene")
    void findsTheRendererIndexedByNotificationCode() {
        EmailContentRegistry registry = new EmailContentRegistry(List.of(renderer(BIRTHDAY, "cumpleaños")));

        assertThat(registry.find(BIRTHDAY)).hasValueSatisfying(found ->
                assertThat(found.notificationCode()).isEqualTo(BIRTHDAY));
        assertThat(registry.find(ANNIVERSARY)).isEmpty();
    }

    private static EmailContentRenderer renderer(NotificationCode code, String subject) {
        return new EmailContentRenderer() {
            @Override
            public NotificationCode notificationCode() {
                return code;
            }

            @Override
            public EmailContent render(NotificationPayload payload, Recipient recipient) {
                return new EmailContent(subject, "cuerpo");
            }
        };
    }
}
