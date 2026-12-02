package cl.buk.notifications.catalog.birthday;

import cl.buk.notifications.catalog.InvalidNotificationPayloadException;
import cl.buk.notifications.catalog.NotificationPayload;

import java.time.LocalDate;

public record BirthdayPayload(LocalDate celebrationDate) implements NotificationPayload {

    public BirthdayPayload {
        if (celebrationDate == null) {
            throw new InvalidNotificationPayloadException("a birthday notification needs the celebration date");
        }
    }
}
