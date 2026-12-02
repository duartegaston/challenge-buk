package cl.buk.notifications.application.send;

import cl.buk.notifications.domain.delivery.DeliveryOutcome;

import java.util.List;

/**
 * Lo que quedó registrado. No incluye el resultado del proveedor:
 * el envío real lo hace el worker después del commit.
 */
public record DispatchResult(List<DeliveryOutcome> outcomes) {

    private static final String REQUIRED = "a dispatch result needs its outcomes";

    public DispatchResult {
        if (outcomes == null) {
            throw new IllegalArgumentException(REQUIRED);
        }
        outcomes = List.copyOf(outcomes);
    }
}
