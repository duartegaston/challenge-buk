package cl.buk.notifications.infrastructure.outbound.email;

import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.channel.email.GatewayResult;
import cl.buk.notifications.domain.port.EmailGateway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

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
    private final Queue<String> upcomingFailures = new ConcurrentLinkedQueue<>();

    public void clearInjectedFailures() {
        upcomingFailures.clear();
    }

    public void failNext(String error) {
        if (error == null || error.isBlank()) {
            throw new IllegalArgumentException(FAILURE_REQUIRED);
        }
        upcomingFailures.add(error);
    }

    public List<EmailMessage> sentMessages() {
        return List.copyOf(sent);
    }

    @Override
    public GatewayResult send(EmailMessage message) {
        String error = upcomingFailures.poll();
        if (error != null) {
            return GatewayResult.failure(error);
        }
        sent.add(message);
        return GatewayResult.success(MESSAGE_ID_PREFIX + sent.size());
    }
}
