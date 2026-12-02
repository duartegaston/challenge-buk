-- Un error transitorio deja la fila en FAILED con next_attempt_at a futuro.
-- El worker la vuelve a tomar cuando vence, así que el índice de la cola tiene
-- que cubrir PENDING y FAILED. Las terminales siguen fuera: son el histórico.

DROP INDEX ix_delivery_pending;

CREATE INDEX ix_delivery_due ON notification_delivery (next_attempt_at)
    WHERE status IN ('PENDING', 'FAILED');
