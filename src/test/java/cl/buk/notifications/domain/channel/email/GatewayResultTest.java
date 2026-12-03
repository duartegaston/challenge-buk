package cl.buk.notifications.domain.channel.email;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayResultTest {

    private static final String PROVIDER_MESSAGE_ID = "sg-1";
    private static final String PROVIDER_DOWN = "provider down";
    private static final Duration RETRY_AFTER = Duration.ofSeconds(30);
    private static final int TOO_MANY_REQUESTS = 429;

    @Test
    @DisplayName("un envío aceptado sin id del proveedor no se puede rastrear")
    void rejectsASuccessWithoutTheProviderMessageId() {
        assertThatThrownBy(() -> GatewayResult.success(" "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("provider message id is required");
    }

    @Test
    @DisplayName("un fallo sin texto no explica nada en la bitácora")
    void rejectsAFailureWithoutAnError() {
        assertThatThrownBy(() -> GatewayResult.failure(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("gateway failure needs an error");
    }

    @Test
    @DisplayName("un fallo que no vino del proveedor queda sin clasificar y sin Retry-After")
    void describesANetworkFailureAsUnclassified() {
        GatewayResult.Failure failure = GatewayResult.failure(PROVIDER_DOWN);

        assertThat(failure.statusCode()).isEqualTo(GatewayResult.UNCLASSIFIED);
        assertThat(failure.retryAfter()).isNull();
    }

    @Test
    @DisplayName("el status del proveedor no puede ser negativo")
    void rejectsANegativeStatus() {
        assertThatThrownBy(() -> GatewayResult.failure(PROVIDER_DOWN, -1, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("gateway status cannot be negative");
    }

    @Test
    @DisplayName("un Retry-After de cero haría reintentar en el mismo instante")
    void rejectsARetryAfterThatIsNotPositive() {
        assertThatThrownBy(() -> GatewayResult.failure(PROVIDER_DOWN, TOO_MANY_REQUESTS, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("retry after must be positive");
    }

    @Test
    @DisplayName("un rate limit conserva el status y la espera que pidió el proveedor")
    void keepsTheStatusAndTheRetryAfterOfARateLimit() {
        GatewayResult.Failure failure = GatewayResult.failure(PROVIDER_DOWN, TOO_MANY_REQUESTS, RETRY_AFTER);

        assertThat(failure.statusCode()).isEqualTo(TOO_MANY_REQUESTS);
        assertThat(failure.retryAfter()).isEqualTo(RETRY_AFTER);
    }
}
