package cl.buk.notifications.domain.delivery;

/**
 * Resultado de registrar una fila. El duplicado no es un error: la clave
 * única ya dejó una sola fila, y el caller sigue su transacción.
 */
public sealed interface DeliveryOutcome {

    record Created(Delivery delivery) implements DeliveryOutcome {
    }

    record AlreadyRegistered() implements DeliveryOutcome {
    }

    static DeliveryOutcome created(Delivery delivery) {
        return new Created(delivery);
    }

    static DeliveryOutcome alreadyRegistered() {
        return new AlreadyRegistered();
    }
}
