package cl.buk.notifications.application.send;

import cl.buk.notifications.domain.catalog.RecipientId;

public final class RecipientNotFoundException extends RuntimeException {

    public RecipientNotFoundException(RecipientId id) {
        super("recipient " + id.value() + " was not found");
    }
}
