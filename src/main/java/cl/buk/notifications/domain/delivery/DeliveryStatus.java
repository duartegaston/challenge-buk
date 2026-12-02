package cl.buk.notifications.domain.delivery;

/**
 * Estado de una fila del outbox. {@link #PENDING} está en la cola.
 * {@link #FAILED} espera reintento. {@link #SENT}, {@link #DISCARDED} y
 * {@link #SUPPRESSED} son terminales.
 */
public enum DeliveryStatus {
    PENDING,
    SENT,
    FAILED,
    DISCARDED,
    SUPPRESSED
}
