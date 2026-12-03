package cl.buk.notifications.infrastructure.inbound.ui;

import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.delivery.FailureKind;
import cl.buk.notifications.infrastructure.outbound.email.FakeEmailGateway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Bandeja del proveedor falso. Sirve para la demo: ver el correo que salió
 * e inyectar el próximo fallo sin API key ni red. Si el proveedor activo es
 * SendGrid, esta pantalla no tiene correos locales que mostrar.
 */
@Controller
class OutboxController {

    private static final String PROVIDER_DOWN = "provider down";
    private static final String INVALID_MAILBOX = "invalid mailbox";
    private static final String SLOW_DOWN = "slow down";
    private static final int SERVER_ERROR = 503;
    private static final int BAD_REQUEST = 400;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final Duration RETRY_AFTER = Duration.ofSeconds(30);

    private final ObjectProvider<FakeEmailGateway> gateways;

    OutboxController(ObjectProvider<FakeEmailGateway> gateways) {
        this.gateways = gateways;
    }

    @GetMapping("/outbox")
    String outbox(Model model) {
        FakeEmailGateway gateway = gateways.getIfAvailable();
        model.addAttribute("available", gateway != null);
        model.addAttribute("messages", newestFirst(gateway));
        model.addAttribute("queued", gateway == null ? List.of() : gateway.queuedFailures());
        return "outbox";
    }

    @PostMapping("/outbox/failures")
    String inject(@RequestParam FailureKind kind) {
        FakeEmailGateway gateway = gateways.getIfAvailable();
        if (gateway != null) {
            inject(gateway, kind);
        }
        return "redirect:/outbox";
    }

    private static void inject(FakeEmailGateway gateway, FailureKind kind) {
        switch (kind) {
            case TRANSIENT -> gateway.failNext(PROVIDER_DOWN, SERVER_ERROR, null);
            case PERMANENT -> gateway.failNext(INVALID_MAILBOX, BAD_REQUEST, null);
            case RATE_LIMITED -> gateway.failNext(SLOW_DOWN, TOO_MANY_REQUESTS, RETRY_AFTER);
        }
    }

    private static List<EmailMessage> newestFirst(FakeEmailGateway gateway) {
        if (gateway == null) {
            return List.of();
        }
        List<EmailMessage> sent = new ArrayList<>(gateway.sentMessages());
        Collections.reverse(sent);
        return sent;
    }
}
