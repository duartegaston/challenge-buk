package cl.buk.notifications.application.archive;

import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArchiveTerminalDeliveriesTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");
    private static final Duration RETENTION = Duration.ofDays(30);
    private static final int BATCH_SIZE = 25;

    @Test
    @DisplayName("el corte es ahora menos la retención, y el lote es el configurado")
    void archivesDeliveriesOlderThanTheRetentionWindowInOneBatch() {
        RecordingRepository repository = new RecordingRepository();
        ArchiveTerminalDeliveries archive = new ArchiveTerminalDeliveries(
                repository, Clock.fixed(NOW, ZoneOffset.UTC), RETENTION, BATCH_SIZE);

        assertThat(archive.archiveOnce()).isZero();
        assertThat(repository.cutoff).isEqualTo(NOW.minus(RETENTION));
        assertThat(repository.batchSize).isEqualTo(BATCH_SIZE);
    }

    @Test
    @DisplayName("sin retención ni lote el archivado se llevaría la cola entera")
    void rejectsAnImpossibleConfiguration() {
        RecordingRepository repository = new RecordingRepository();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        assertThatThrownBy(() -> new ArchiveTerminalDeliveries(repository, clock, Duration.ZERO, BATCH_SIZE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("archive retention must be positive");
        assertThatThrownBy(() -> new ArchiveTerminalDeliveries(repository, clock, RETENTION, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("archive batch size must be positive");
    }

    private static final class RecordingRepository implements DeliveryRepository {

        private Instant cutoff;
        private int batchSize;

        @Override
        public int archiveTerminal(Instant cutoff, int batchSize) {
            this.cutoff = cutoff;
            this.batchSize = batchSize;
            return 0;
        }

        @Override
        public DeliveryOutcome register(NewDelivery delivery) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Delivery> findById(DeliveryId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Delivery> lockPending(Instant now, int batchSize) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void update(Delivery delivery) {
            throw new UnsupportedOperationException();
        }

        @Override
        public DeliveryPage search(DeliveryFilter filter) {
            throw new UnsupportedOperationException();
        }
    }
}
