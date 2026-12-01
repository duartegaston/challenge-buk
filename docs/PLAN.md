# Plan de desarrollo

Orden de trabajo en commits chicos, uno por capa o capacidad. Cada commit compila,
pasa `./mvnw -q verify` y se puede revisar sin leer los siguientes.

El contexto, el modelo de datos y las decisiones están en [SPEC.md](SPEC.md).

---

## Fase 0 - Base del repo

| # | Commit | Qué entra |
|---|---|---|
| 1 | `chore: add project rules, skills and technical spec` | `.cursor/rules/*`, `.cursor/skills/*`, `docs/SPEC.md`, `docs/PLAN.md`, `.gitignore` |
| 2 | `chore: scaffold spring boot project with maven wrapper` | `pom.xml` (Boot 3.5.16, web, data-jpa, validation, thymeleaf, flyway, postgresql, actuator; test: junit5, assertj, mockito), `./mvnw`, clase de arranque, `application.yml`, JaCoCo con umbral |
| 3 | `chore: set up local postgres and flyway baseline` | Postgres por Homebrew, bases `notifications` y `notifications_test`, perfil `test`, migración `V1__baseline.sql` con tabla `employee` y seed, `README` con cómo levantar |

Al terminar la fase: `./mvnw spring-boot:run` levanta y `/actuator/health` responde.

## Fase 1 - Catálogo (parte 1.1)

Dominio puro, sin Spring ni JPA. Es la capa que el enunciado pide poder extender sin
tocarla cuando aparezca un canal nuevo.

| # | Commit | Qué entra |
|---|---|---|
| 4 | `feat(catalog): add notification definition contract and value objects` | `NotificationDefinition`, `AbstractNotification`, `NotificationPayload`, `NotificationCode`, `NotificationCategory`, `Urgency`, `DeduplicationKey`, `RecipientId` + tests de invariantes y validación de tipo de payload |
| 5 | `feat(catalog): add birthday notification definition` | `BirthNotification`, `BirthdayPayload` + tests: clave de deduplicación estable por día, payload inválido rechazado |

Test que define la fase: un test de arquitectura que falla si `catalog` importa
Spring, JPA o `channel`.

## Fase 2 - Persistencia y outbox

| # | Commit | Qué entra |
|---|---|---|
| 6 | `feat(persistence): add notification delivery schema and jpa adapter` | `V2__notification_delivery.sql` con índices, `DeliveryEntity`, `DeliveryRepository` (puerto) y su adapter, mapeo a objetos de dominio + test de integración de alta y lectura |
| 7 | `feat(persistence): enforce idempotency on duplicate deliveries` | Traducción de `DataIntegrityViolationException` a `alreadyRegistered` + test: dos altas con la misma clave dejan una sola fila |
| 8 | `feat(persistence): lock pending deliveries with skip locked` | Query nativa `FOR UPDATE SKIP LOCKED` + test de concurrencia con dos hilos sobre el mismo lote |

## Fase 3 - Despacho (parte 1.2)

| # | Commit | Qué entra |
|---|---|---|
| 9 | `feat(channel): add channel contract and email content registry` | `Channel`, `ChannelRenderer`, `RenderedMessage`, `EmailRenderer`, `EmailContentRenderer`, registry indexado por código + test de renderer duplicado |
| 10 | `feat(channel): add birthday email content` | `BirthdayEmailContent` con asunto y cuerpo + test del contenido renderizado |
| 11 | `feat(config): validate notification catalog at startup` | `RoutingPolicy` por (categoría, urgencia), `NotificationProperties`, validador de arranque + test: canal ruteado sin renderer impide arrancar |
| 12 | `feat(dispatch): add notification hub writing to the outbox` | `NotificationHub`, `DeliveryPlan`, `DispatchResult`, puerto `RecipientResolver` y su adapter sobre `employee` + tests: un solo delivery por canal ruteado, destinatario sin email no genera delivery de email, doble `send()` idempotente |
| 13 | `feat(email): add email gateway port with log adapter` | Puerto `EmailGateway`, `LogEmailGateway` por defecto, `EmailMessage`, `GatewayResult` |

Al terminar la fase: la parte 1 está completa y demostrable por test.

## Fase 4 - Worker y SendGrid

| # | Commit | Qué entra |
|---|---|---|
| 14 | `feat(worker): drain pending deliveries with retry backoff` | `DeliveryWorker`, `RetryPolicy` con backoff exponencial, transacción por lote, `@EnableScheduling` + tests: éxito marca `SENT`, fallo marca `FAILED` y reintenta, reintentos agotados marcan `DISCARDED` |
| 15 | `feat(email): add sendgrid gateway adapter behind a property` | `SendGridEmailGateway` con `RestClient`, timeouts, mapeo de errores, activado por `notifications.email.provider=sendgrid` + test con servidor stub |

## Fase 5 - API REST y anti-spam (parte 2)

| # | Commit | Qué entra |
|---|---|---|
| 16 | `feat(api): expose dispatch and audit endpoints` | `POST /api/v1/notifications/birthday` para la demo, `GET /api/v1/notifications` con filtros y paginación, DTOs como `record`, manejo de errores con `ProblemDetail` + tests de controller |
| 17 | `feat(antispam): add daily quota policy with critical bypass` | `V3__notification_daily_counter.sql`, puerto `QuotaCounter` con upsert atómico, `AntiSpamPolicy`, estado `SUPPRESSED` con motivo + tests: cupo agotado suprime, `CRITICAL` pasa igual, cupo no se consume si se suprime |

## Fase 6 - Historial y entrega

| # | Commit | Qué entra |
|---|---|---|
| 18 | `feat(ui): add delivery history page with filters` | Controller Thymeleaf, vista con filtros por destinatario, código, canal, estado y rango de fechas, paginación por proyección (sin N+1) |
| 19 | `test: cover edge cases and raise coverage threshold` | Repaso de los casos borde de `.cursor/rules/testing-tdd.mdc` y umbral de JaCoCo activo |
| 20 | `docs: add architecture, sequence and data model diagrams` | Diagramas Mermaid finales en `docs/solucion.md` y anexo |
| 21 | `docs: add solution document and demo script` | `docs/solucion.md` (5 páginas) y guion de demo con los comandos a correr en vivo |

## Fase 7 - Opcional, solo si sobra tiempo

| # | Commit | Qué entra |
|---|---|---|
| 22 | `feat(antispam): group non-urgent notifications into a daily digest` | Retención de notificaciones `NORMAL` que exceden el cupo y job que las agrupa en un único correo resumen |

---

## Cómo trabajamos cada commit

1. Leer la fila de la tabla y confirmar el alcance.
2. Escribir primero el test que describe la regla (`.cursor/skills/tdd-java`).
3. Implementar lo mínimo que lo haga pasar.
4. `./mvnw -q verify`.
5. Commit con el mensaje exacto de la tabla, a nombre de Gaston Duarte y sin ninguna
   referencia a herramientas de IA.
6. Si en el camino aparece una decisión nueva, agregarla a la tabla de `SPEC.md`
   con sus alternativas y su costo, en el mismo commit.

## Preguntas que la demo tiene que poder responder en vivo

Son las extensiones más probables que pidan en la reunión. Si el diseño está bien,
cada una es un cambio chico y acotado:

- "Agregá una notificación nueva" → una definición y un content renderer.
- "Agregá Slack" → un renderer, un gateway y una línea de routing. Ninguna definición
  se toca.
- "Apagá el email" → una property; el routing deja de incluir el canal y queda
  auditado por qué no se envió.
- "Bajá el cupo a 1 por día" → una property, con test que lo demuestra.
- "¿Quién fue notificado ayer?" → la UI de historial o el endpoint de auditoría.
