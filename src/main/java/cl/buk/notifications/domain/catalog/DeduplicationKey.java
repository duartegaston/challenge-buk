package cl.buk.notifications.domain.catalog;

/**
 * Qué hace único a un envío. La definición elige el discriminador de negocio;
 * la base solo exige que la clave no se repita.
 */
public record DeduplicationKey(NotificationCode code, RecipientId recipient, String discriminator) {

    public DeduplicationKey {
        if (code == null || recipient == null) {
            throw new IllegalArgumentException("deduplication key needs a notification code and a recipient");
        }
        if (discriminator == null || discriminator.isBlank()) {
            throw new IllegalArgumentException("deduplication key needs a business discriminator");
        }
    }

    public static DeduplicationKey of(NotificationCode code, RecipientId recipient, String discriminator) {
        return new DeduplicationKey(code, recipient, discriminator);
    }

    /**
     * Forma estable que viaja al índice único. No es un hash: se puede leer
     * qué notificación, persona y evento produjo la clave.
     */
    public String value() {
        return code.value() + ":" + recipient.value() + ":" + discriminator;
    }
}
