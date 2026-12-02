package cl.buk.notifications.domain.catalog;

import java.util.UUID;

public record RecipientId(UUID value) {

    public RecipientId {
        if (value == null) {
            throw new IllegalArgumentException("recipient id is required");
        }
    }

    public static RecipientId of(UUID value) {
        return new RecipientId(value);
    }
}
