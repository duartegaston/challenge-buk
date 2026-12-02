package cl.buk.notifications.domain.catalog;

/**
 * El payload no coincide con el tipo que declara la definición.
 * Se rechaza antes de armar la clave de deduplicación.
 */
public final class InvalidNotificationPayloadException extends RuntimeException {

    public InvalidNotificationPayloadException(
            NotificationCode code, Class<?> expected, NotificationPayload actual) {
        super("notification " + code.value()
                + " expects " + expected.getSimpleName()
                + " but received " + (actual == null ? "nothing" : actual.getClass().getSimpleName()));
    }

    public InvalidNotificationPayloadException(String message) {
        super(message);
    }
}
