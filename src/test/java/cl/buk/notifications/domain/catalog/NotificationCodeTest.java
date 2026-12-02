package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationCodeTest {

    @Test
    @DisplayName("el código identifica la notificación y se compara por valor")
    void identifiesTheNotificationByItsCode() {
        NotificationCode code = NotificationCode.of("employee.birthday");

        assertThat(code.value()).isEqualTo("employee.birthday");
        assertThat(code).isEqualTo(NotificationCode.of("employee.birthday"));
        assertThat(code).isNotEqualTo(NotificationCode.of("employee.anniversary"));
    }

    @Test
    @DisplayName("un código vacío o con otro formato no es una notificación")
    void rejectsCodesThatAreNotDottedLowercase() {
        assertThatThrownBy(() -> NotificationCode.of(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationCode.of("  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationCode.of("Birthday"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationCode.of("employee"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationCode.of("employee.Birthday"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
