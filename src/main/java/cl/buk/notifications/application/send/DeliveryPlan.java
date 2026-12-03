package cl.buk.notifications.application.send;

import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.channel.Channel;

import java.util.List;

/**
 * Canales por los que va a salir esta notificación, ya filtrados por la ruta
 * y por los que están habilitados. El correo se suprime si la persona no tiene email.
 */
public record DeliveryPlan(Recipient recipient, List<Channel> channels) {

    private static final String REQUIRED = "a delivery plan needs a recipient and its channels";

    public DeliveryPlan {
        if (recipient == null || channels == null) {
            throw new IllegalArgumentException(REQUIRED);
        }
        channels = List.copyOf(channels);
    }

    public boolean canDeliver(Channel channel) {
        return channel != Channel.EMAIL || recipient.canReceiveEmail();
    }

    public boolean hasDeliverableChannel() {
        return channels.stream().anyMatch(this::canDeliver);
    }
}
