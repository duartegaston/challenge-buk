package cl.buk.notifications.domain.channel;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationDefinition;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;

/**
 * Convierte una definición en el contenido de un canal.
 * No elige el canal: el routing ya lo hizo.
 */
public interface ChannelRenderer {

    Channel channel();

    boolean supports(NotificationCode code);

    RenderedMessage render(NotificationDefinition definition, NotificationPayload payload, Recipient recipient);
}
