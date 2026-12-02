package cl.buk.notifications.domain.catalog;

import java.util.regex.Pattern;

/**
 * Identificador estable de una notificación, en minúsculas y con al menos dos segmentos
 * ({@code employee.birthday}). El formato evita el typo que hoy se descubre en producción.
 */
public record NotificationCode(String value) {

    private static final Pattern CODE = Pattern.compile("[a-z][a-z0-9]*(\\.[a-z][a-z0-9]*)+");
    private static final String INVALID_CODE =
            "notification code must be dotted lowercase, for example employee.birthday";

    public NotificationCode {
        if (value == null || !CODE.matcher(value).matches()) {
            throw new IllegalArgumentException(INVALID_CODE);
        }
    }

    public static NotificationCode of(String value) {
        return new NotificationCode(value);
    }
}
