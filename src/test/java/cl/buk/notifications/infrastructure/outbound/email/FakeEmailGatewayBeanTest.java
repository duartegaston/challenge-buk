package cl.buk.notifications.infrastructure.outbound.email;

import cl.buk.notifications.domain.port.EmailGateway;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class FakeEmailGatewayBeanTest extends PostgresIntegrationTest {

    @Autowired
    private EmailGateway gateway;

    @Test
    @DisplayName("sin configurar otro proveedor, el gateway que arranca es el falso")
    void registersTheFakeGatewayByDefault() {
        assertThat(gateway).isInstanceOf(FakeEmailGateway.class);
    }
}
