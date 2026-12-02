package cl.buk.notifications.domain.channel.email;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;

/**
 * Contenido de correo de una notificación. Una implementación por código:
 * el registry las indexa y el arranque falla si falta la del canal ruteado.
 */
public interface EmailContentRenderer {

    NotificationCode notificationCode();

    EmailContent render(NotificationPayload payload, Recipient recipient);
}
