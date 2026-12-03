package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.application.drain.DrainPendingDeliveries;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada instancia corre su propio poll. La coordinación entre instancias
 * la da el lock de la base, no un lock de la aplicación.
 */
@Component
@ConditionalOnProperty(name = "notifications.worker.enabled", havingValue = "true", matchIfMissing = true)
class DeliveryWorker {

    private final DrainPendingDeliveries drain;

    DeliveryWorker(DrainPendingDeliveries drain) {
        this.drain = drain;
    }

    @Scheduled(fixedDelayString = "${notifications.worker.poll-interval}")
    void poll() {
        drain.drainOnce();
    }
}
