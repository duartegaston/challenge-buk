package cl.buk.notifications.domain.channel.email;

/**
 * Respuesta del proveedor de correo. El worker decide después si reintenta.
 */
public sealed interface GatewayResult {

    record Success(String providerMessageId) implements GatewayResult {
    }

    record Failure(String error) implements GatewayResult {
    }

    static GatewayResult success(String providerMessageId) {
        if (providerMessageId == null || providerMessageId.isBlank()) {
            throw new IllegalArgumentException("provider message id is required");
        }
        return new Success(providerMessageId);
    }

    static GatewayResult failure(String error) {
        if (error == null || error.isBlank()) {
            throw new IllegalArgumentException("gateway failure needs an error");
        }
        return new Failure(error);
    }
}
