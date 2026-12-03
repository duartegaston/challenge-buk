package cl.buk.notifications.domain.delivery;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.channel.Channel;

import java.time.Instant;
import java.util.UUID;

/**
 * Filtros de la bitácora. La empresa es obligatoria: una consulta sin ella
 * mezcla destinatarios de distintos clientes. {@code requestedTo} no incluye
 * ese instante.
 */
public record DeliveryFilter(
        UUID companyId,
        RecipientId recipientId,
        NotificationCode notificationCode,
        Channel channel,
        DeliveryStatus status,
        Instant requestedFrom,
        Instant requestedTo,
        int page,
        int size) {

    public static final int MAX_PAGE_SIZE = 100;

    private static final String COMPANY = "a delivery search needs a company";
    private static final String PAGE = "page must be zero or greater";
    private static final String SIZE = "page size must be between 1 and " + MAX_PAGE_SIZE;
    private static final String RANGE = "the end of the range is before the start";

    public DeliveryFilter {
        if (companyId == null) {
            throw new IllegalArgumentException(COMPANY);
        }
        if (page < 0) {
            throw new IllegalArgumentException(PAGE);
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException(SIZE);
        }
        if (requestedFrom != null && requestedTo != null && requestedTo.isBefore(requestedFrom)) {
            throw new IllegalArgumentException(RANGE);
        }
    }
}
