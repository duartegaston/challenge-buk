package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecipientTest {

    private static final RecipientId CAMILA = RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String CAMILA_NAME = "Camila Rojas";
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final ZoneId SANTIAGO = ZoneId.of("America/Santiago");
    private static final String REQUIRED = "recipient needs an id, a company, a name and a time zone";

    @Test
    @DisplayName("sin empresa no se puede calcular el día del cupo ni acotar la bitácora")
    void rejectsARecipientWithoutACompany() {
        assertThatThrownBy(() -> new Recipient(CAMILA, null, CAMILA_NAME, CAMILA_EMAIL, SANTIAGO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(REQUIRED);
    }

    @Test
    @DisplayName("sin zona horaria el corte del día quedaría en UTC")
    void rejectsARecipientWithoutATimeZone() {
        assertThatThrownBy(() -> new Recipient(CAMILA, COMPANY_CHILE, CAMILA_NAME, CAMILA_EMAIL, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(REQUIRED);
    }

    @Test
    @DisplayName("un email en blanco es no tener email")
    void treatsABlankEmailAsNoEmail() {
        Recipient recipient = new Recipient(CAMILA, COMPANY_CHILE, CAMILA_NAME, " ", SANTIAGO);

        assertThat(recipient.email()).isNull();
        assertThat(recipient.canReceiveEmail()).isFalse();
    }

    @Test
    @DisplayName("con email, el destinatario puede recibir correo")
    void canReceiveEmailWhenItHasOne() {
        Recipient recipient = new Recipient(CAMILA, COMPANY_CHILE, CAMILA_NAME, CAMILA_EMAIL, SANTIAGO);

        assertThat(recipient.canReceiveEmail()).isTrue();
    }
}
