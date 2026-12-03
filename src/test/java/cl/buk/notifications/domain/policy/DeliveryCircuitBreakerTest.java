package cl.buk.notifications.domain.policy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeliveryCircuitBreakerTest {

    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");
    private static final Duration COOLDOWN = Duration.ofMinutes(1);
    private static final int THRESHOLD = 2;

    private final DeliveryCircuitBreaker breaker = new DeliveryCircuitBreaker(THRESHOLD, COOLDOWN);

    @Test
    @DisplayName("sigue cerrado por debajo del umbral")
    void staysClosedBelowTheThreshold() {
        breaker.recordFailure(NOW);

        assertThat(breaker.isOpen(NOW)).isFalse();
    }

    @Test
    @DisplayName("abre al llegar al umbral y sigue abierto durante el cooldown")
    void opensWhenTheThresholdIsReached() {
        breaker.recordFailure(NOW);
        breaker.recordFailure(NOW);

        assertThat(breaker.isOpen(NOW)).isTrue();
        assertThat(breaker.isOpen(NOW.plus(COOLDOWN).minusSeconds(1))).isTrue();
        assertThat(breaker.isOpen(NOW.plus(COOLDOWN))).isFalse();
    }

    @Test
    @DisplayName("pasado el cooldown, un solo fallo lo vuelve a abrir")
    void opensAgainOnTheFirstFailureAfterTheCooldown() {
        breaker.recordFailure(NOW);
        breaker.recordFailure(NOW);
        Instant later = NOW.plus(COOLDOWN);

        breaker.recordFailure(later);

        assertThat(breaker.isOpen(later)).isTrue();
    }

    @Test
    @DisplayName("un envío exitoso vuelve a contar los fallos desde cero")
    void resetsTheConsecutiveCountAfterASuccess() {
        breaker.recordFailure(NOW);

        breaker.recordSuccess();
        breaker.recordFailure(NOW);

        assertThat(breaker.isOpen(NOW)).isFalse();
    }

    @Test
    @DisplayName("un umbral o un cooldown vacíos dejarían el circuito sin efecto")
    void rejectsAnImpossibleConfiguration() {
        assertThatThrownBy(() -> new DeliveryCircuitBreaker(0, COOLDOWN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("circuit breaker threshold must be positive");
        assertThatThrownBy(() -> new DeliveryCircuitBreaker(THRESHOLD, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("circuit breaker cooldown must be positive");
    }
}
