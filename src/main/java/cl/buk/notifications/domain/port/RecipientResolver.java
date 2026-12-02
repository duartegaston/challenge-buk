package cl.buk.notifications.domain.port;

import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;

import java.util.Optional;

/**
 * Resuelve a la persona que hay que notificar. El id es el del empleado:
 * la empresa sale de esa fila, no de un argumento aparte.
 */
public interface RecipientResolver {

    Optional<Recipient> find(RecipientId id);
}
