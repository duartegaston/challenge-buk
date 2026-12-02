package cl.buk.notifications.infrastructure.outbound.persistence;

import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.port.RecipientResolver;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JpaRecipientResolverTest extends PostgresIntegrationTest {

    private static final UUID CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID MEXICO = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final RecipientId CAMILA = RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final RecipientId IGNACIO = RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003"));
    private static final RecipientId LUCIA = RecipientId.of(UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001"));

    @Autowired
    private RecipientResolver recipients;

    @Test
    @DisplayName("resuelve a la persona con el email y la zona de su empresa")
    void resolvesTheEmployeeWithTheCompanyTimeZone() {
        Recipient camila = recipients.find(CAMILA).orElseThrow();

        assertThat(camila.fullName()).isEqualTo("Camila Rojas");
        assertThat(camila.email()).isEqualTo("camila.rojas@example.com");
        assertThat(camila.companyId()).isEqualTo(CHILE);
        assertThat(camila.timeZone()).isEqualTo(ZoneId.of("America/Santiago"));
        assertThat(camila.canReceiveEmail()).isTrue();
    }

    @Test
    @DisplayName("un empleado sin email se resuelve igual, para poder registrar por qué no sale")
    void resolvesAnEmployeeWithoutEmail() {
        Recipient ignacio = recipients.find(IGNACIO).orElseThrow();

        assertThat(ignacio.email()).isNull();
        assertThat(ignacio.canReceiveEmail()).isFalse();
        assertThat(ignacio.companyId()).isEqualTo(CHILE);
    }

    @Test
    @DisplayName("la persona de otra empresa vuelve con la empresa y la zona de esa fila")
    void keepsTheEmployeeInsideTheirOwnCompany() {
        Recipient lucia = recipients.find(LUCIA).orElseThrow();

        assertThat(lucia.companyId()).isEqualTo(MEXICO);
        assertThat(lucia.timeZone()).isEqualTo(ZoneId.of("America/Mexico_City"));
    }

    @Test
    @DisplayName("un id que no existe no devuelve destinatario")
    void returnsEmptyWhenTheEmployeeDoesNotExist() {
        assertThat(recipients.find(RecipientId.of(UUID.randomUUID()))).isEmpty();
    }
}
