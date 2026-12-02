package cl.buk.notifications.domain.port;

import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.channel.email.GatewayResult;

/**
 * Puerto hacia el proveedor de correo. El adapter de demo no sale a la red.
 */
public interface EmailGateway {

    GatewayResult send(EmailMessage message);
}
