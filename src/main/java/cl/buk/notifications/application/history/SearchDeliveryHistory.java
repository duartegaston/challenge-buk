package cl.buk.notifications.application.history;

import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.port.DeliveryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lee la bitácora. La fila que el worker usa como cola es la misma que
 * responde quién fue notificado y por qué no.
 */
@Service
public class SearchDeliveryHistory {

    private final DeliveryRepository deliveries;

    public SearchDeliveryHistory(DeliveryRepository deliveries) {
        this.deliveries = deliveries;
    }

    @Transactional(readOnly = true)
    public DeliveryPage search(DeliveryFilter filter) {
        return deliveries.search(filter);
    }
}
