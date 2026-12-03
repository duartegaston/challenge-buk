package cl.buk.notifications.application.drain;

/**
 * La fila no se puede convertir en un correo. Reintentar no la arregla:
 * falta el destinatario, la definición o el contenido del canal.
 */
public final class DeliveryNotRenderableException extends RuntimeException {

    public DeliveryNotRenderableException(String message) {
        super(message);
    }
}
