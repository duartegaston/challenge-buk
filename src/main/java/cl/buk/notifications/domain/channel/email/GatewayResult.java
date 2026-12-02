package cl.buk.notifications.domain.channel.email;

import java.time.Duration;

/**
 * Respuesta del proveedor de correo. El worker clasifica el fallo y decide si reintenta.
 * Un status {@code 0} no vino del proveedor: es red, timeout o un fallo inyectado sin código.
 */
public sealed interface GatewayResult {

    int UNCLASSIFIED = 0;

    record Success(String providerMessageId) implements GatewayResult {
    }

    record Failure(String error, int statusCode, Duration retryAfter) implements GatewayResult {
    }

    static GatewayResult success(String providerMessageId) {
        if (providerMessageId == null || providerMessageId.isBlank()) {
            throw new IllegalArgumentException("provider message id is required");
        }
        return new Success(providerMessageId);
    }

    static Failure failure(String error) {
        return failure(error, UNCLASSIFIED, null);
    }

    static Failure failure(String error, int statusCode, Duration retryAfter) {
        if (error == null || error.isBlank()) {
            throw new IllegalArgumentException("gateway failure needs an error");
        }
        if (statusCode < 0) {
            throw new IllegalArgumentException("gateway status cannot be negative");
        }
        if (retryAfter != null && (retryAfter.isZero() || retryAfter.isNegative())) {
            throw new IllegalArgumentException("retry after must be positive");
        }
        return new Failure(error, statusCode, retryAfter);
    }
}
