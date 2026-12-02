package cl.buk.notifications.domain.channel;

/**
 * Contenido listo para entregar por un canal. El proveedor todavía no entra.
 */
public record RenderedMessage(Channel channel, String subject, String body) {

    private static final String REQUIRED = "rendered message needs a channel, a subject and a body";

    public RenderedMessage {
        if (channel == null || subject == null || subject.isBlank() || body == null || body.isBlank()) {
            throw new IllegalArgumentException(REQUIRED);
        }
    }
}
