---
name: notification-hub-domain
description: Domain knowledge of the Buk notification hub challenge - ubiquitous language, invariants, and the exact steps to add a new notification or a new delivery channel. Use when adding, modifying, or reviewing notification definitions, channel renderers, routing policies, delivery flow, anti-spam rules, or the audit trail of this project.
---

# Dominio: central de notificaciones

## Lenguaje del dominio

| Término | Qué es |
|---|---|
| **Definition** | Describe *qué pasó* (código, categoría, urgencia, payload tipado). Parte 1.1. No sabe de canales. |
| **Payload** | Datos de negocio del evento, tipados por definición (`record BirthdayPayload`). |
| **Recipient** | Destinatario resuelto por el puerto `RecipientResolver` (id, nombre, email). |
| **Channel** | Medio de entrega. Hoy solo `EMAIL`. |
| **Renderer** | Convierte definición + payload + recipient en contenido de un canal. |
| **Gateway** | Puerto hacia el proveedor externo (`EmailGateway` → SendGrid). |
| **Routing policy** | Mapea (categoría, urgencia) → canales. Es acá donde se prende o apaga un canal. |
| **Delivery** | Fila de `notification_delivery`: es a la vez cola, idempotencia y auditoría. |
| **Urgency** | `CRITICAL` saltea el cupo anti-spam; `NORMAL` lo respeta. |
| **Company** | Tenant. Aporta la zona horaria con la que se calcula el día del cupo. |
| **Failure kind** | Clasificación del error del proveedor: `PERMANENT` (no se reintenta), `TRANSIENT` (backoff), `RATE_LIMITED` (respeta `Retry-After`). |

## Invariantes

1. Una definición **no** elige canal. Si el caller pudiera elegirlo, vuelve el bug
   original de "se fue por todos los canales porque olvidé el filtro".
2. `send()` no envía: inserta la intención en el outbox dentro de la transacción del
   caller y retorna. El envío real lo hace el worker.
3. Un correo por clave de idempotencia. La garantía es el índice único, no el lock.
4. Toda decisión queda registrada, incluso cuando no se envía (`SUPPRESSED`), porque
   el cliente pregunta tanto "por qué le llegó" como "por qué no le llegó".
5. Canal ruteado sin renderer = la aplicación no arranca.
6. Los instantes se guardan en UTC; el día del cupo se calcula en la zona de la
   empresa. Son dos cosas distintas y se confunden seguido.
7. Toda lectura va filtrada por `company_id`.

## Agregar una notificación nueva

Un solo archivo de definición más su contenido de email:

1. `domain/catalog/<feature>/XNotification.java` extendiendo `AbstractNotification<XPayload>`:
   código, categoría, urgencia, tipo de payload y clave de deduplicación.
2. `domain/catalog/<feature>/XPayload.java` como `record` con sus invariantes validadas.
3. `infrastructure/outbound/email/content/XEmailContent.java` implementando
   `EmailContentRenderer` para ese código. El contrato del renderer vive en
   `domain/channel`; la plantilla Thymeleaf es un adapter.
4. Test de la definición y test del renderer.

Si falta el paso 3 la app no levanta, con un mensaje que dice qué código y qué canal.

## Agregar un canal nuevo (ej. Slack)

**Sin tocar ninguna definición existente.** Eso es el requisito 2 del enunciado:

1. Nuevo valor en `Channel` (`domain/channel`).
2. El contrato del renderer en `domain/channel` y un content renderer por notificación
   en `infrastructure/outbound/slack`.
3. `infrastructure/outbound/slack/SlackGateway` implementando el puerto del canal.
4. Rutear el canal en la configuración de `RoutingPolicy` para las categorías que
   correspondan. `RoutingPolicy` vive en `domain/policy`.

## Flujo completo

```
Equipo → birthNotification.send(recipientId, payload)
  → SendNotification: valida payload, resuelve recipient
  → RoutingPolicy: canales = routing(categoría, urgencia) ∩ habilitados ∩ con renderer
  → AntiSpamPolicy: cupo diario en la zona de la empresa, bypass si CRITICAL
  → insert notification_delivery (PENDING, idempotency_key único)  [misma transacción]
  → commit y retorno
DrainPendingDeliveries (cada instancia EC2)
  → si el circuito está abierto, no hace nada hasta que pase el cooldown
  → SELECT ... FOR UPDATE SKIP LOCKED
  → Renderer → EmailGateway (fake por defecto, SendGrid por property)
  → SENT | FAILED (TRANSIENT/RATE_LIMITED, con backoff) | DISCARDED (PERMANENT)
ArchiveTerminalDeliveries (job)
  → mueve en lotes las filas terminales viejas a notification_delivery_archive
```

El detalle de tablas, decisiones y alternativas descartadas está en `docs/SPEC.md`.
