package cl.buk.notifications.domain.channel.email;

import cl.buk.notifications.domain.catalog.NotificationCode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Índice de contenidos de correo por código de notificación.
 * Quien arma la lista pasa todos los renderers; si hay dos para el mismo código, fallamos acá.
 */
public final class EmailContentRegistry {

    private final Map<NotificationCode, EmailContentRenderer> byCode;

    public EmailContentRegistry(List<EmailContentRenderer> renderers) {
        Map<NotificationCode, EmailContentRenderer> indexed = new HashMap<>();
        for (EmailContentRenderer renderer : renderers) {
            EmailContentRenderer previous = indexed.putIfAbsent(renderer.notificationCode(), renderer);
            if (previous != null) {
                throw new DuplicateEmailContentException(renderer.notificationCode());
            }
        }
        this.byCode = Map.copyOf(indexed);
    }

    public Optional<EmailContentRenderer> find(NotificationCode code) {
        return Optional.ofNullable(byCode.get(code));
    }
}
