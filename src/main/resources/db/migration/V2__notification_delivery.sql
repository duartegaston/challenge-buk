-- Outbox y bitacora en la misma fila: la cola, la idempotencia y la auditoria
-- viven juntas porque son la misma escritura. El historico se mueve despues
-- a notification_delivery_archive para que esta tabla no acumule el pasado.

CREATE TABLE notification_delivery
(
    id                  uuid         PRIMARY KEY,
    company_id          uuid         NOT NULL REFERENCES company (id),
    notification_code   varchar(120) NOT NULL,
    category            varchar(40)  NOT NULL,
    urgency             varchar(20)  NOT NULL,
    recipient_id        uuid         NOT NULL REFERENCES employee (id),
    -- Snapshot del envio: si el empleado cambia el email despues, la bitacora
    -- sigue diciendo a que direccion se intento notificar. Nullable porque
    -- un empleado sin email igual deja una fila que explica por que no salio.
    recipient_email     varchar(320),
    channel             varchar(20)  NOT NULL,
    status              varchar(20)  NOT NULL,
    idempotency_key     varchar(400) NOT NULL,
    payload             jsonb        NOT NULL,
    attempts            int          NOT NULL DEFAULT 0,
    last_error          text,
    failure_kind        varchar(20),
    provider_message_id varchar(160),
    suppression_reason  varchar(400),
    requested_at        timestamptz  NOT NULL,
    next_attempt_at     timestamptz,
    sent_at             timestamptz
);

-- Un solo envio por evento. La garantia es este indice, no el lock del worker:
-- el worker es at least once y puede tomar la misma fila dos veces.
CREATE UNIQUE INDEX ux_delivery_idempotency ON notification_delivery (idempotency_key);

-- La cola es PENDING y FAILED (reintento con next_attempt_at a futuro).
-- El worker la toma cuando vence. Las terminales quedan fuera: son el historico.
CREATE INDEX ix_delivery_due ON notification_delivery (next_attempt_at)
    WHERE status IN ('PENDING', 'FAILED');

-- Historial y auditoria. company_id va primero: toda lectura entra por la empresa.
CREATE INDEX ix_delivery_audit ON notification_delivery (company_id, recipient_id, requested_at DESC);

-- El job de archivado busca terminales viejas sin pasar por la cola.
CREATE INDEX ix_delivery_archivable ON notification_delivery (requested_at)
    WHERE status IN ('SENT', 'DISCARDED', 'SUPPRESSED');
