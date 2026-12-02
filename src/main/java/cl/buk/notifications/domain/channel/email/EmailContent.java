package cl.buk.notifications.domain.channel.email;

/**
 * Asunto y cuerpo de un correo, antes de hablar con el proveedor.
 */
public record EmailContent(String subject, String body) {

    private static final String REQUIRED = "email content needs a subject and a body";

    public EmailContent {
        if (subject == null || subject.isBlank() || body == null || body.isBlank()) {
            throw new IllegalArgumentException(REQUIRED);
        }
    }
}
