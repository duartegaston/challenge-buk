package cl.buk.notifications.domain.catalog.birthday;

import cl.buk.notifications.domain.catalog.InvalidNotificationPayloadException;
import cl.buk.notifications.domain.catalog.NotificationPayload;

import java.time.LocalDate;

public record BirthdayPayload(LocalDate celebrationDate) implements NotificationPayload {

    public BirthdayPayload {
        if (celebrationDate == null) {
            throw new InvalidNotificationPayloadException("a birthday notification needs the celebration date");
        }
    }
}
