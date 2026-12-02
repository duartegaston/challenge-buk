package cl.buk.notifications.domain.channel.email;

import cl.buk.notifications.domain.catalog.NotificationCode;

/**
 * Dos contenidos para el mismo código: uno de los dos es un error de registro
 * y hay que verlo al armar el registry, no en el primer envío.
 */
public final class DuplicateEmailContentException extends RuntimeException {

    public DuplicateEmailContentException(NotificationCode code) {
        super("two email content renderers are registered for " + code.value());
    }
}
