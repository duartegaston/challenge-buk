package cl.buk.notifications.domain.port;

import cl.buk.notifications.domain.catalog.RecipientId;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Cupo diario de un destinatario. Reservar e incrementar es una sola
 * operación: dos envíos concurrentes no pueden leer el mismo total y pasar.
 */
public interface QuotaCounter {

    int reserve(UUID companyId, RecipientId recipientId, LocalDate usageDate);

    /**
     * Devuelve una reserva que no se va a enviar. Tiene que correr en la misma
     * transacción que {@link #reserve}: si esa transacción revierte, el cupo también.
     */
    void release(UUID companyId, RecipientId recipientId, LocalDate usageDate);
}
