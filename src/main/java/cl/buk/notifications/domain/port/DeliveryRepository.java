package cl.buk.notifications.domain.port;

import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryId;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.NewDelivery;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Puerto del outbox. La misma fila es la cola, la idempotencia y la auditoría,
 * así que no hay un repositorio de escritura y otro de lectura.
 */
public interface DeliveryRepository {

    DeliveryOutcome register(NewDelivery delivery);

    Optional<Delivery> findById(DeliveryId id);

    /**
     * Toma filas {@code PENDING} o {@code FAILED} con el intento vencido y las
     * bloquea hasta que termine la transacción del caller. {@code FAILED} sigue
     * en la cola: es el reintento. Dos instancias no pueden llevarse la misma fila.
     */
    List<Delivery> lockPending(Instant now, int batchSize);

    /**
     * Persiste el resultado de un intento. Corre en la misma transacción que
     * tomó la fila: el lock se suelta al hacer commit.
     */
    void update(Delivery delivery);

    /**
     * Bitácora de una empresa. El filtro siempre trae {@code companyId}:
     * sin eso la consulta devolvería filas de otro cliente. Incluye lo que
     * ya se movió al archivo: la pregunta es quién fue notificado, no en qué
     * tabla quedó la fila.
     */
    DeliveryPage search(DeliveryFilter filter);

    /**
     * Mueve al archivo hasta {@code batchSize} filas terminales pedidas
     * antes de {@code cutoff}. {@code PENDING} y {@code FAILED} se quedan:
     * siguen siendo la cola. Devuelve cuántas filas movió.
     */
    int archiveTerminal(Instant cutoff, int batchSize);
}
