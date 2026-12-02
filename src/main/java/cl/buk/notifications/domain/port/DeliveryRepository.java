package cl.buk.notifications.domain.port;

import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.NewDelivery;

import java.util.Optional;

/**
 * Puerto del outbox. La misma fila es la cola, la idempotencia y la auditoría,
 * así que no hay un repositorio de escritura y otro de lectura.
 */
public interface DeliveryRepository {

    DeliveryOutcome register(NewDelivery delivery);

    Optional<Delivery> findById(DeliveryId id);
}
