package cl.buk.notifications.domain.catalog.birthday;

import cl.buk.notifications.domain.catalog.AbstractNotification;
import cl.buk.notifications.domain.catalog.DeduplicationKey;
import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;

public final class BirthNotification extends AbstractNotification<BirthdayPayload> {

    public static final NotificationCode CODE = NotificationCode.of("employee.birthday");

    @Override
    public NotificationCode code() {
        return CODE;
    }

    @Override
    public NotificationCategory category() {
        return NotificationCategory.CELEBRATION;
    }

    @Override
    public Urgency urgency() {
        return Urgency.NORMAL;
    }

    @Override
    public Class<BirthdayPayload> payloadType() {
        return BirthdayPayload.class;
    }

    // Un cumpleaños se notifica una vez por persona y por día, aunque el batch corra dos veces
    @Override
    public DeduplicationKey deduplicationKey(RecipientId recipient, BirthdayPayload payload) {
        return DeduplicationKey.of(code(), recipient, payload.celebrationDate().toString());
    }
}
