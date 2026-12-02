package cl.buk.notifications.domain.catalog;

/**
 * Qué hace único a un envío. La definición elige el discriminador de negocio;
 * la base solo exige que la clave no se repita.
 */
public record DeduplicationKey(NotificationCode code, RecipientId recipient, String discriminator) {

    private static final String SEPARATOR = ":";
    private static final String MISSING_CODE_OR_RECIPIENT =
            "deduplication key needs a notification code and a recipient";
    private static final String MISSING_DISCRIMINATOR =
            "deduplication key needs a business discriminator";

    public DeduplicationKey {
        if (code == null || recipient == null) {
            throw new IllegalArgumentException(MISSING_CODE_OR_RECIPIENT);
        }
        if (discriminator == null || discriminator.isBlank()) {
            throw new IllegalArgumentException(MISSING_DISCRIMINATOR);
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
        return code.value() + SEPARATOR + recipient.value() + SEPARATOR + discriminator;
    }
}
