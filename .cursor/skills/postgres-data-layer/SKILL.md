---
name: postgres-data-layer
description: PostgreSQL and JPA recipes for this project - Flyway migrations, outbox polling with FOR UPDATE SKIP LOCKED, idempotency via unique index, atomic daily counters with upsert, JSONB payloads, projections to avoid N+1, and index design for high insert volume. Use when writing migrations, repositories, queries, or reasoning about concurrency and query performance.
---

# Capa de datos (PostgreSQL + JPA)

## Idempotencia

La clave se arma en el dominio y la base la hace cumplir:

```sql
-- Un solo envío por (notificación, destinatario, clave de negocio, canal).
-- Evita el correo duplicado por retry, doble click o reproceso del worker.
CREATE UNIQUE INDEX ux_delivery_idempotency ON notification_delivery (idempotency_key);
```

En el adapter, el duplicado **no es un error**: se traduce a "ya estaba registrado".

```java
try {
    repository.saveAndFlush(entity);
    return DeliveryOutcome.created(entity.getId());
} catch (DataIntegrityViolationException e) {
    // Otra ejecución ya registró este envío; la operación es idempotente
    return DeliveryOutcome.alreadyRegistered();
}
```

## Toma de trabajo por el worker

```java
@Query(value = """
        SELECT * FROM notification_delivery
        WHERE status IN ('PENDING', 'FAILED') AND next_attempt_at <= :now
        ORDER BY next_attempt_at
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
List<DeliveryEntity> lockPendingBatch(Instant now, int batchSize);
```

Tiene que ejecutarse dentro de una transacción. Sin `SKIP LOCKED`, varias instancias
EC2 bloquean la misma fila y el throughput cae a una instancia; peor aún, con
`NOWAIT` o sin lock se duplica el envío.

Índice que la sostiene:

```sql
-- Índice parcial: la cola es PENDING y FAILED (reintento). El histórico no entra.
CREATE INDEX ix_delivery_due ON notification_delivery (next_attempt_at)
    WHERE status IN ('PENDING', 'FAILED');
```

## Cupo diario atómico

Un `COUNT(*)` por envío tiene carrera: dos requests concurrentes leen el mismo valor
y las dos pasan. Contador con upsert, atómico y O(1):

```sql
INSERT INTO notification_daily_counter (company_id, recipient_id, usage_date, sent_count)
VALUES (:companyId, :recipientId, :usageDate, 1)
ON CONFLICT (company_id, recipient_id, usage_date)
DO UPDATE SET sent_count = notification_daily_counter.sent_count + 1
RETURNING sent_count;
```

`usage_date` lo calcula el dominio como `LocalDate` en la zona de la empresa, nunca
con `current_date` de Postgres, que usa la zona del servidor.

Si el valor devuelto supera el cupo, la notificación se marca `SUPPRESSED` y la
transacción revierte el incremento del contador para no "gastar" cupo con algo
que no se envió.

## Consultas de listado

Proyección a `record`, nunca entidad con relaciones perezosas que después se tocan
en la vista. Y siempre con `company_id` en el `WHERE`:

```java
@Query("""
        SELECT new cl.buk.notifications.application.history.DeliveryRow(d.id, d.notificationCode, d.recipientEmail,
                                                          d.channel, d.status, d.requestedAt, d.sentAt)
        FROM DeliveryEntity d
        WHERE d.companyId = :companyId AND (:code IS NULL OR d.notificationCode = :code)
        """)
Page<DeliveryRow> search(UUID companyId, String code, Pageable pageable);
```

## Archivado

El outbox y la bitácora tienen ciclos de vida opuestos: el outbox querés que esté
casi vacío, la bitácora crece sin parar. Un job mueve las filas terminales viejas a
`notification_delivery_archive` en lotes acotados:

```sql
WITH moved AS (
    DELETE FROM notification_delivery
    WHERE id IN (SELECT id FROM notification_delivery
                 WHERE status IN ('SENT','DISCARDED','SUPPRESSED') AND requested_at < :cutoff
                 LIMIT :batch)
    RETURNING *
)
INSERT INTO notification_delivery_archive SELECT ... FROM moved;
```

Hacerlo en lotes y no de una: un `DELETE` de millones de filas toma locks largos y
genera un WAL enorme.

## Payload

`JSONB` con conversión explícita. Guardá solo lo necesario para reconstruir el mensaje;
no metas el perfil completo del empleado. Menos datos personales en la bitácora es
menos superficie si alguien accede indebidamente.

## Volumen

500.000 inserts/hora son ~139/s y millones de filas por día.

- Índices: idempotencia (único), `PENDING` (parcial), `(recipient_id, requested_at DESC)`
  para la auditoría.
- No agregues índices "por si acaso": cada uno encarece el insert, que es la operación
  caliente acá.
- Retención y particionado por fecha: documentados como evolución, no implementados.
