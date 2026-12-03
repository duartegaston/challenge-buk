package cl.buk.notifications.infrastructure.outbound.email;

import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.channel.email.GatewayResult;
import cl.buk.notifications.domain.port.EmailGateway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Proveedor de demo. Guarda los correos que aceptó e inyecta fallos para
 * mostrar reintentos sin API key ni red. Por defecto no sale ningún correo real.
 */
@Component
@ConditionalOnProperty(name = "notifications.email.provider", havingValue = "fake", matchIfMissing = true)
public class FakeEmailGateway implements EmailGateway {

    private static final String FAILURE_REQUIRED = "injected failure needs an error";
    private static final String MESSAGE_ID_PREFIX = "fake-";

    private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();
    private final Queue<InjectedFailure> upcomingFailures = new ConcurrentLinkedQueue<>();

    public void clearInjectedFailures() {
        upcomingFailures.clear();
    }

    public void clear() {
        sent.clear();
        upcomingFailures.clear();
    }

    public List<String> queuedFailures() {
        return upcomingFailures.stream().map(InjectedFailure::error).toList();
    }

    public void failNext(String error) {
        failNext(error, GatewayResult.UNCLASSIFIED, null);
    }

    public void failNext(String error, int statusCode, Duration retryAfter) {
        if (error == null || error.isBlank()) {
            throw new IllegalArgumentException(FAILURE_REQUIRED);
        }
        upcomingFailures.add(new InjectedFailure(error, statusCode, retryAfter));
    }

    public List<EmailMessage> sentMessages() {
        return List.copyOf(sent);
    }

    @Override
    public GatewayResult send(EmailMessage message) {
        InjectedFailure failure = upcomingFailures.poll();
        if (failure != null) {
            return GatewayResult.failure(failure.error(), failure.statusCode(), failure.retryAfter());
        }
        sent.add(message);
        return GatewayResult.success(MESSAGE_ID_PREFIX + sent.size());
    }

    private record InjectedFailure(String error, int statusCode, Duration retryAfter) {
    }
}
