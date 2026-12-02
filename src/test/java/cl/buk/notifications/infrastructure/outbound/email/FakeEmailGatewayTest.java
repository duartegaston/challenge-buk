package cl.buk.notifications.infrastructure.outbound.email;

import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.channel.email.GatewayResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FakeEmailGatewayTest {

    private static final EmailMessage BIRTHDAY =
            new EmailMessage("camila.rojas@example.com", "Feliz cumpleaños", "Hola Camila");
    private static final String PROVIDER_DOWN = "provider down";

    private final FakeEmailGateway gateway = new FakeEmailGateway();

    @Test
    @DisplayName("guarda cada correo aceptado y le asigna un id del proveedor falso")
    void keepsEveryAcceptedMessage() {
        GatewayResult first = gateway.send(BIRTHDAY);
        GatewayResult second = gateway.send(BIRTHDAY);

        assertThat(first).isEqualTo(GatewayResult.success("fake-1"));
        assertThat(second).isEqualTo(GatewayResult.success("fake-2"));
        assertThat(gateway.sentMessages()).containsExactly(BIRTHDAY, BIRTHDAY);
    }

    @Test
    @DisplayName("un fallo inyectado no deja el correo entre los enviados")
    void returnsTheInjectedFailureWithoutKeepingTheMessage() {
        gateway.failNext(PROVIDER_DOWN);

        assertThat(gateway.send(BIRTHDAY)).isEqualTo(GatewayResult.failure(PROVIDER_DOWN));
        assertThat(gateway.sentMessages()).isEmpty();
    }

    @Test
    @DisplayName("después del fallo inyectado el siguiente correo sale")
    void acceptsTheFollowingMessageAfterTheInjectedFailure() {
        gateway.failNext(PROVIDER_DOWN);

        gateway.send(BIRTHDAY);

        assertThat(gateway.send(BIRTHDAY)).isEqualTo(GatewayResult.success("fake-1"));
        assertThat(gateway.sentMessages()).containsExactly(BIRTHDAY);
    }
}
