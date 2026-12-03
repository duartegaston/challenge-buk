package cl.buk.notifications.domain.policy;

import java.time.Duration;
import java.time.Instant;

/**
 * Pausa el drenado cuando el proveedor falla seguido. Pasado el cooldown, el
 * próximo intento es de prueba: si vuelve a fallar, el circuito se abre de
 * nuevo sin esperar otro lote de fallos.
 */
public final class DeliveryCircuitBreaker {

    private static final String THRESHOLD = "circuit breaker threshold must be positive";
    private static final String COOLDOWN = "circuit breaker cooldown must be positive";

    private final int failureThreshold;
    private final Duration cooldown;
    private int consecutiveFailures;
    private Instant openUntil;

    public DeliveryCircuitBreaker(int failureThreshold, Duration cooldown) {
        if (failureThreshold < 1) {
            throw new IllegalArgumentException(THRESHOLD);
        }
        if (cooldown == null || cooldown.isZero() || cooldown.isNegative()) {
            throw new IllegalArgumentException(COOLDOWN);
        }
        this.failureThreshold = failureThreshold;
        this.cooldown = cooldown;
    }

    public synchronized boolean isOpen(Instant now) {
        return openUntil != null && now.isBefore(openUntil);
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        openUntil = null;
    }

    public synchronized void recordFailure(Instant now) {
        consecutiveFailures++;
        if (consecutiveFailures >= failureThreshold) {
            openUntil = now.plus(cooldown);
            consecutiveFailures = failureThreshold;
        }
    }
}
