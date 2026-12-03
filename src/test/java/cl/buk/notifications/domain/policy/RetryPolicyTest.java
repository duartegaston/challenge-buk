package cl.buk.notifications.domain.policy;

import cl.buk.notifications.domain.delivery.FailureKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RetryPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");
    private static final Duration INITIAL = Duration.ofSeconds(10);
    private static final Duration MAX = Duration.ofSeconds(30);
    private static final Duration RETRY_AFTER = Duration.ofSeconds(45);
    private static final double NO_JITTER = 0;
    private static final double JITTER = 0.2;
    private static final int FIVE_ATTEMPTS = 5;
    private static final int TWO_ATTEMPTS = 2;

    @Test
    @DisplayName("el primer fallo transitorio espera el delay inicial")
    void waitsTheInitialDelayOnTheFirstTransientFailure() {
        assertThat(next(NO_JITTER, FIVE_ATTEMPTS, fixed(0.5), 1, FailureKind.TRANSIENT, null))
                .isEqualTo(NOW.plus(INITIAL));
    }

    @Test
    @DisplayName("el intento siguiente duplica la espera")
    void doublesTheDelayOnTheNextAttempt() {
        assertThat(next(NO_JITTER, FIVE_ATTEMPTS, fixed(0.5), 2, FailureKind.TRANSIENT, null))
                .isEqualTo(NOW.plus(INITIAL.multipliedBy(2)));
    }

    @Test
    @DisplayName("la espera no pasa del máximo")
    void capsTheDelayAtTheMax() {
        assertThat(next(NO_JITTER, FIVE_ATTEMPTS, fixed(0.5), 3, FailureKind.TRANSIENT, null))
                .isEqualTo(NOW.plus(MAX));
    }

    @Test
    @DisplayName("el jitter mueve la espera entre 1 - ratio y 1 + ratio")
    void appliesSymmetricJitterAroundTheBackoff() {
        assertThat(next(JITTER, FIVE_ATTEMPTS, fixed(0), 1, FailureKind.TRANSIENT, null))
                .isEqualTo(NOW.plusMillis(8_000));
        assertThat(next(JITTER, FIVE_ATTEMPTS, fixed(1), 1, FailureKind.TRANSIENT, null))
                .isEqualTo(NOW.plusMillis(12_000));
    }

    @Test
    @DisplayName("un error permanente no tiene próximo intento")
    void doesNotRetryAPermanentFailure() {
        assertThat(policy(NO_JITTER, FIVE_ATTEMPTS, fixed(0.5))
                .nextAttempt(NOW, 1, FailureKind.PERMANENT, null)).isEmpty();
    }

    @Test
    @DisplayName("agotados los intentos, tampoco")
    void doesNotRetryOnceAttemptsAreExhausted() {
        assertThat(policy(NO_JITTER, TWO_ATTEMPTS, fixed(0.5))
                .nextAttempt(NOW, TWO_ATTEMPTS, FailureKind.TRANSIENT, null)).isEmpty();
    }

    @Test
    @DisplayName("un rate limit respeta el Retry-After en lugar del backoff")
    void honorsRetryAfterWhenTheProviderIsRateLimiting() {
        assertThat(next(NO_JITTER, FIVE_ATTEMPTS, fixed(0.5), 1, FailureKind.RATE_LIMITED, RETRY_AFTER))
                .isEqualTo(NOW.plus(RETRY_AFTER));
    }

    @Test
    @DisplayName("una configuración de reintentos imposible no arranca")
    void rejectsAnImpossibleConfiguration() {
        Random random = fixed(0.5);

        assertThatThrownBy(() -> new RetryPolicy(Duration.ZERO, MAX, NO_JITTER, FIVE_ATTEMPTS, random))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("retry initial delay must be positive");
        assertThatThrownBy(() -> new RetryPolicy(MAX, INITIAL, NO_JITTER, FIVE_ATTEMPTS, random))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("retry max delay must cover the initial delay");
        assertThatThrownBy(() -> new RetryPolicy(INITIAL, MAX, 1.5, FIVE_ATTEMPTS, random))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("retry jitter must be between 0 and 1");
        assertThatThrownBy(() -> new RetryPolicy(INITIAL, MAX, NO_JITTER, 0, random))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("max attempts must be positive");
        assertThatThrownBy(() -> new RetryPolicy(INITIAL, MAX, NO_JITTER, FIVE_ATTEMPTS, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("retry needs a random source");
    }

    private static Instant next(
            double jitter,
            int maxAttempts,
            Random random,
            int attempts,
            FailureKind kind,
            Duration retryAfter) {
        return policy(jitter, maxAttempts, random).nextAttempt(NOW, attempts, kind, retryAfter).orElseThrow();
    }

    private static RetryPolicy policy(double jitter, int maxAttempts, Random random) {
        return new RetryPolicy(INITIAL, MAX, jitter, maxAttempts, random);
    }

    private static Random fixed(double value) {
        return new Random() {
            @Override
            public double nextDouble() {
                return value;
            }
        };
    }
}
