-- El outbox y la bitacora envejecen al reves: la cola tiene que quedar casi vacia
-- y el historial crece. Este archivo guarda las terminales viejas con lo justo
-- para responder quien fue notificado y por que no. No copia el payload.
-- La clave de idempotencia si se copia: si no, un reenvio del mismo evento
-- despues del corte volveria a salir.

CREATE TABLE notification_delivery_archive
(
    id                 uuid         PRIMARY KEY,
    company_id         uuid         NOT NULL REFERENCES company (id),
    notification_code  varchar(120) NOT NULL,
    recipient_id       uuid         NOT NULL REFERENCES employee (id),
    recipient_email    varchar(320),
    channel            varchar(20)  NOT NULL,
    status             varchar(20)  NOT NULL,
    suppression_reason varchar(400),
    idempotency_key    varchar(400) NOT NULL,
    requested_at       timestamptz  NOT NULL,
    sent_at            timestamptz
);

-- Misma garantia que en la tabla viva, para los eventos que ya salieron de la cola.
CREATE UNIQUE INDEX ux_delivery_archive_idempotency
    ON notification_delivery_archive (idempotency_key);

-- El historial entra por empresa, igual que en notification_delivery.
CREATE INDEX ix_delivery_archive_audit
    ON notification_delivery_archive (company_id, recipient_id, requested_at DESC);
