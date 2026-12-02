package cl.buk.notifications.domain.policy;

import cl.buk.notifications.domain.delivery.FailureKind;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Random;

/**
 * Calcula cuándo reintentar. El jitter es simétrico: el factor va de
 * {@code 1 - ratio} a {@code 1 + ratio}, así un random de 0.5 deja el
 * backoff exacto y el test puede fijar el reloj.
 */
public final class RetryPolicy {

    private static final String INITIAL_DELAY = "retry initial delay must be positive";
    private static final String MAX_DELAY = "retry max delay must cover the initial delay";
    private static final String JITTER = "retry jitter must be between 0 and 1";
    private static final String MAX_ATTEMPTS = "max attempts must be positive";
    private static final String RANDOM = "retry needs a random source";
    private static final int MAX_SHIFT = 20;

    private final Duration initialDelay;
    private final Duration maxDelay;
    private final double jitterRatio;
    private final int maxAttempts;
    private final Random random;

    public RetryPolicy(
            Duration initialDelay,
            Duration maxDelay,
            double jitterRatio,
            int maxAttempts,
            Random random) {
        if (initialDelay == null || initialDelay.isZero() || initialDelay.isNegative()) {
            throw new IllegalArgumentException(INITIAL_DELAY);
        }
        if (maxDelay == null || maxDelay.compareTo(initialDelay) < 0) {
            throw new IllegalArgumentException(MAX_DELAY);
        }
        if (jitterRatio < 0 || jitterRatio > 1) {
            throw new IllegalArgumentException(JITTER);
        }
        if (maxAttempts < 1) {
            throw new IllegalArgumentException(MAX_ATTEMPTS);
        }
        if (random == null) {
            throw new IllegalArgumentException(RANDOM);
        }
        this.initialDelay = initialDelay;
        this.maxDelay = maxDelay;
        this.jitterRatio = jitterRatio;
        this.maxAttempts = maxAttempts;
        this.random = random;
    }

    public Optional<Instant> nextAttempt(Instant now, int attempts, FailureKind kind, Duration retryAfter) {
        if (kind == FailureKind.PERMANENT || attempts >= maxAttempts) {
            return Optional.empty();
        }
        if (kind == FailureKind.RATE_LIMITED && retryAfter != null) {
            return Optional.of(now.plus(retryAfter));
        }
        long base = exponential(attempts);
        double factor = 1 - jitterRatio + random.nextDouble() * 2 * jitterRatio;
        long delay = Math.max(0, Math.round(base * factor));
        return Optional.of(now.plusMillis(delay));
    }

    private long exponential(int attempts) {
        int shift = Math.min(Math.max(attempts - 1, 0), MAX_SHIFT);
        long grown = initialDelay.toMillis() * (1L << shift);
        if (grown < 0) {
            return maxDelay.toMillis();
        }
        return Math.min(maxDelay.toMillis(), grown);
    }
}
