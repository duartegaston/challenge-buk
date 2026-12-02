package cl.buk.notifications.domain.delivery;

import java.util.UUID;

public record DeliveryId(UUID value) {

    private static final String REQUIRED = "delivery id is required";

    public DeliveryId {
        if (value == null) {
            throw new IllegalArgumentException(REQUIRED);
        }
    }

    public static DeliveryId of(UUID value) {
        return new DeliveryId(value);
    }
}
