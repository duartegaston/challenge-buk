package cl.buk.notifications.domain.catalog;

import java.util.UUID;

public record RecipientId(UUID value) {

    private static final String REQUIRED = "recipient id is required";

    public RecipientId {
        if (value == null) {
            throw new IllegalArgumentException(REQUIRED);
        }
    }

    public static RecipientId of(UUID value) {
        return new RecipientId(value);
    }
}
