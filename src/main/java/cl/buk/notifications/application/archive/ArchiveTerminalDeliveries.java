package cl.buk.notifications.application.archive;

import cl.buk.notifications.domain.port.DeliveryRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Saca del outbox las filas que ya no son trabajo. La cola tiene que quedar
 * chica; el historial sigue leyendo lo movido.
 */
public class ArchiveTerminalDeliveries {

    private static final String RETENTION = "archive retention must be positive";
    private static final String BATCH_SIZE = "archive batch size must be positive";

    private final DeliveryRepository deliveries;
    private final Clock clock;
    private final Duration retention;
    private final int batchSize;

    public ArchiveTerminalDeliveries(
            DeliveryRepository deliveries, Clock clock, Duration retention, int batchSize) {
        if (retention == null || retention.isZero() || retention.isNegative()) {
            throw new IllegalArgumentException(RETENTION);
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException(BATCH_SIZE);
        }
        this.deliveries = deliveries;
        this.clock = clock;
        this.retention = retention;
        this.batchSize = batchSize;
    }

    public int archiveOnce() {
        Instant cutoff = clock.instant().minus(retention);
        return deliveries.archiveTerminal(cutoff, batchSize);
    }
}
