package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.application.archive.ArchiveTerminalDeliveries;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada instancia puede correr el archivado. El lote es chico y las filas
 * se toman con SKIP LOCKED, así dos instancias no mueven la misma fila.
 */
@Component
@ConditionalOnProperty(name = "notifications.archive.enabled", havingValue = "true", matchIfMissing = true)
class DeliveryArchiveJob {

    private final ArchiveTerminalDeliveries archive;

    DeliveryArchiveJob(ArchiveTerminalDeliveries archive) {
        this.archive = archive;
    }

    @Scheduled(fixedDelayString = "${notifications.archive.poll-interval}")
    void poll() {
        archive.archiveOnce();
    }
}
