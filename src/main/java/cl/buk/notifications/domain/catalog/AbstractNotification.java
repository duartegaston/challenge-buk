package cl.buk.notifications.domain.catalog;

public abstract class AbstractNotification<P extends NotificationPayload> implements NotificationDefinition {

    @Override
    public abstract Class<P> payloadType();

    public abstract DeduplicationKey deduplicationKey(RecipientId recipient, P payload);

    /**
     * El caller tipado no puede equivocar el payload; este chequeo cubre el borde
     * donde el payload llega como {@link NotificationPayload}.
     */
    public final P requirePayload(NotificationPayload payload) {
        if (!payloadType().isInstance(payload)) {
            throw new InvalidNotificationPayloadException(code(), payloadType(), payload);
        }
        return payloadType().cast(payload);
    }
}
