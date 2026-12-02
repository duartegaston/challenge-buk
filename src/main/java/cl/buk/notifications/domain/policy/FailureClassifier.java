package cl.buk.notifications.domain.policy;

import cl.buk.notifications.domain.channel.email.GatewayResult;
import cl.buk.notifications.domain.delivery.FailureKind;

/**
 * Traduce el status del proveedor a una decisión de reintento.
 * Un 4xx de datos (mail inválido, auth) no se reintenta: volver a mandarlo
 * gasta cupo y esconde el problema. 429 y los 5xx sí.
 */
public final class FailureClassifier {

    private static final int REQUEST_TIMEOUT = 408;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVER_ERROR = 500;

    public FailureKind classify(GatewayResult.Failure failure) {
        int status = failure.statusCode();
        if (status == TOO_MANY_REQUESTS) {
            return FailureKind.RATE_LIMITED;
        }
        if (status >= 400 && status < SERVER_ERROR && status != REQUEST_TIMEOUT) {
            return FailureKind.PERMANENT;
        }
        return FailureKind.TRANSIENT;
    }
}
