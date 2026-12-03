-- Cupo diario por destinatario. Un COUNT sobre la bitacora tiene carrera:
-- dos envios concurrentes leen el mismo total y los dos pasan. El upsert
-- incrementa en una sola escritura. usage_date lo calcula la aplicacion en
-- la zona de la empresa; current_date de Postgres usa la zona del servidor.

CREATE TABLE notification_daily_counter
(
    company_id   uuid NOT NULL REFERENCES company (id),
    recipient_id uuid NOT NULL REFERENCES employee (id),
    usage_date   date NOT NULL,
    sent_count   int  NOT NULL,
    PRIMARY KEY (company_id, recipient_id, usage_date),
    CONSTRAINT ck_daily_counter_count CHECK (sent_count >= 0)
);
