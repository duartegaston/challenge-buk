package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@Validated
@ConfigurationProperties(prefix = "notifications")
public record NotificationProperties(
        @NotNull Map<Channel, Boolean> enabledChannels,
        @NotEmpty Map<NotificationCategory, Map<Urgency, List<Channel>>> routes,
        @NotNull @Valid Worker worker) {

    public record Worker(@Positive int batchSize, @NotNull Duration pollInterval) {

        private static final String POLL_INTERVAL = "worker poll interval must be positive";

        public Worker {
            if (pollInterval == null || pollInterval.isZero() || pollInterval.isNegative()) {
                throw new IllegalArgumentException(POLL_INTERVAL);
            }
        }
    }
}
