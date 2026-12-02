package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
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
        @NotNull @Valid Worker worker,
        @NotNull @Valid Retry retry,
        @NotNull @Valid CircuitBreaker circuitBreaker) {

    public record Worker(@Positive int batchSize, @NotNull Duration pollInterval, @Positive int maxAttempts) {

        private static final String POLL_INTERVAL = "worker poll interval must be positive";

        public Worker {
            if (pollInterval == null || pollInterval.isZero() || pollInterval.isNegative()) {
                throw new IllegalArgumentException(POLL_INTERVAL);
            }
        }
    }

    public record Retry(
            @NotNull Duration initialDelay,
            @NotNull Duration maxDelay,
            @DecimalMin("0.0") @DecimalMax("1.0") double jitter) {

        private static final String INITIAL_DELAY = "retry initial delay must be positive";
        private static final String MAX_DELAY = "retry max delay must cover the initial delay";

        public Retry {
            if (initialDelay == null || initialDelay.isZero() || initialDelay.isNegative()) {
                throw new IllegalArgumentException(INITIAL_DELAY);
            }
            if (maxDelay == null || maxDelay.compareTo(initialDelay) < 0) {
                throw new IllegalArgumentException(MAX_DELAY);
            }
        }
    }

    public record CircuitBreaker(@Positive int failureThreshold, @NotNull Duration cooldown) {

        private static final String COOLDOWN = "circuit breaker cooldown must be positive";

        public CircuitBreaker {
            if (cooldown == null || cooldown.isZero() || cooldown.isNegative()) {
                throw new IllegalArgumentException(COOLDOWN);
            }
        }
    }
}
