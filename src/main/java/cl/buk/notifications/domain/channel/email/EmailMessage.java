package cl.buk.notifications.domain.channel.email;

/**
 * Correo listo para el proveedor: destinatario, asunto y cuerpo ya renderizados.
 */
public record EmailMessage(String to, String subject, String body) {

    private static final String REQUIRED = "email message needs a recipient, a subject and a body";

    public EmailMessage {
        if (to == null || to.isBlank() || subject == null || subject.isBlank() || body == null || body.isBlank()) {
            throw new IllegalArgumentException(REQUIRED);
        }
    }
}
