package cl.buk.notifications.domain.catalog;

/**
 * Contrato de una definición: describe qué pasó, sin saber de canales ni proveedores.
 * El canal lo decide el routing, no quien dispara la notificación.
 */
public interface NotificationDefinition {

    NotificationCode code();

    NotificationCategory category();

    Urgency urgency();

    Class<? extends NotificationPayload> payloadType();
}
