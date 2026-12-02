package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationCodeTest {

    private static final String BIRTHDAY = "employee.birthday";
    private static final String ANNIVERSARY = "employee.anniversary";
    private static final String BLANK = "  ";
    private static final String NOT_DOTTED = "Birthday";
    private static final String SINGLE_SEGMENT = "employee";
    private static final String UPPERCASE_SEGMENT = "employee.Birthday";

    @Test
    @DisplayName("el código identifica la notificación y se compara por valor")
    void identifiesTheNotificationByItsCode() {
        NotificationCode code = NotificationCode.of(BIRTHDAY);

        assertThat(code.value()).isEqualTo(BIRTHDAY);
        assertThat(code).isEqualTo(NotificationCode.of(BIRTHDAY));
        assertThat(code).isNotEqualTo(NotificationCode.of(ANNIVERSARY));
    }

    @Test
    @DisplayName("un código vacío o con otro formato no es una notificación")
    void rejectsCodesThatAreNotDottedLowercase() {
        assertThatThrownBy(() -> NotificationCode.of(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationCode.of(BLANK))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationCode.of(NOT_DOTTED))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationCode.of(SINGLE_SEGMENT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotificationCode.of(UPPERCASE_SEGMENT))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
