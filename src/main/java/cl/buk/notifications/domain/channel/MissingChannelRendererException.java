package cl.buk.notifications.domain.channel;

import cl.buk.notifications.domain.catalog.NotificationCode;

/**
 * Hay un canal ruteado y no hay quién arme el mensaje.
 * En el arranque esto tira la aplicación abajo; en un envío, evita un correo vacío.
 */
public final class MissingChannelRendererException extends RuntimeException {

    public MissingChannelRendererException(NotificationCode code, Channel channel) {
        super("notification " + code.value() + " is routed to " + channel + " but no renderer is registered");
    }
}
