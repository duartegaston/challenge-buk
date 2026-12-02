package cl.buk.notifications.domain.delivery;

/**
 * Cómo se clasificó el último error del proveedor. Decide si la fila
 * se reintenta, espera el rate limit o se descarta.
 */
public enum FailureKind {
    TRANSIENT,
    PERMANENT,
    RATE_LIMITED
}
