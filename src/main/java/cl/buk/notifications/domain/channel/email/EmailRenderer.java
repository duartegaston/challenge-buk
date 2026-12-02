package cl.buk.notifications.domain.channel.email;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationDefinition;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.ChannelRenderer;
import cl.buk.notifications.domain.channel.MissingChannelRendererException;
import cl.buk.notifications.domain.channel.RenderedMessage;

/**
 * Canal de correo. No conoce plantillas: le pide el contenido al registry
 * y arma el mensaje que después toma el gateway.
 */
public final class EmailRenderer implements ChannelRenderer {

    private final EmailContentRegistry contents;

    public EmailRenderer(EmailContentRegistry contents) {
        this.contents = contents;
    }

    @Override
    public Channel channel() {
        return Channel.EMAIL;
    }

    @Override
    public boolean supports(NotificationCode code) {
        return contents.find(code).isPresent();
    }

    @Override
    public RenderedMessage render(NotificationDefinition definition, NotificationPayload payload, Recipient recipient) {
        EmailContentRenderer content = contents.find(definition.code())
                .orElseThrow(() -> new MissingChannelRendererException(definition.code(), Channel.EMAIL));
        EmailContent email = content.render(payload, recipient);
        return new RenderedMessage(Channel.EMAIL, email.subject(), email.body());
    }
}
