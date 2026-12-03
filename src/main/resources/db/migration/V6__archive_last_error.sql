-- El historial tiene que seguir diciendo por que un envio se descarto
-- despues de que la fila salio de la cola. suppression_reason cubre lo que
-- no se intento; last_error cubre el rechazo del proveedor.

ALTER TABLE notification_delivery_archive
    ADD COLUMN last_error text;
