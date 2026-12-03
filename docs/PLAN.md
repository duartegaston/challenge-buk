# Plan de desarrollo

Orden de trabajo en commits chicos. **Una rama y una pull request por fase**, con los
commits atómicos adentro: así cada PR se revisa de una sentada y cada commit sigue
siendo entendible por separado.

Cada commit compila y pasa `./mvnw -q verify`. El contexto, el modelo de datos y las
decisiones están en [SPEC.md](SPEC.md).

| Fase | Rama | Qué entrega |
|---|---|---|
| 0 | `main` | Rules, skills y spec (ya está) |
| 1 | `feature/scaffolding` | El proyecto levanta contra Postgres en Docker |
| 2 | `feature/catalog` | Parte 1.1: definición de notificaciones |
| 3 | `feature/outbox` | Esquema, idempotencia y toma de trabajo concurrente |
| 4 | `feature/dispatch` | Parte 1.2 completa: se arma y se encola el correo |
| 5 | `feature/worker` | El correo sale, con reintentos y breaker |
| 6 | `feature/antispam` | Parte 2: cupo diario y API de auditoría |
| 7 | `feature/history-ui` | Parte 2: interfaz de historial y bandeja de salida |
| 8 | `feature/docs` | Documento de la Plantilla Técnica (5 páginas), diagramas y cierre de cobertura |
| 9 | `feature/digest` | Opcional, solo si sobra tiempo |

---

## Fase 1 - Scaffolding

| # | Commit | Qué entra |
|---|---|---|
| 1 | `chore: scaffold spring boot project with maven wrapper` | `pom.xml` (Boot 3.5.16: web, data-jpa, validation, thymeleaf, flyway, postgresql, actuator; test: junit5, assertj, mockito, testcontainers), `./mvnw`, clase de arranque, `application.yml`, JaCoCo con umbral |
| 2 | `chore: add docker compose with postgres` | `docker-compose.yml`, perfiles `local` y `test`, `README` con los tres comandos para levantar todo |
| 3 | `feat(persistence): add baseline schema with companies and employees` | `V1__baseline.sql` (`company` con `time_zone`, `employee` con `company_id`) y seed de demo |

Al terminar: `docker compose up` + `./mvnw spring-boot:run` y `/actuator/health` responde.

## Fase 2 - Catálogo (parte 1.1)

Dominio puro, sin Spring ni JPA, en `domain/catalog`. Es la capa que no se toca cuando aparece un canal nuevo. El resto del corte (`application`, `domain/port`, `infrastructure/inbound`, `infrastructure/outbound`) está en [SPEC.md](SPEC.md) y se va llenando desde la fase 3.

| # | Commit | Qué entra |
|---|---|---|
| 4 | `feat(catalog): add notification definition contract and value objects` | `NotificationDefinition`, `AbstractNotification`, `NotificationPayload`, `NotificationCode`, `NotificationCategory`, `Urgency`, `DeduplicationKey`, `RecipientId` + tests de invariantes y de validación del tipo de payload |
| 5 | `feat(catalog): add birthday notification definition` | `BirthNotification`, `BirthdayPayload` + tests: clave de deduplicación estable por día, payload inválido rechazado |
| 6 | `test(catalog): forbid framework dependencies in the domain` | Test de arquitectura que falla si `domain` importa Spring, JPA, `application` o `infrastructure`, y si `domain/catalog` importa `domain/channel` |

## Fase 3 - Outbox

| # | Commit | Qué entra |
|---|---|---|
| 7 | `feat(persistence): add notification delivery schema and jpa adapter` | `V2__notification_delivery.sql` con los cuatro índices, `DeliveryEntity`, puerto `DeliveryRepository` y su adapter, mapeo a dominio + test de integración con Testcontainers |
| 8 | `feat(persistence): enforce idempotency on duplicate deliveries` | Traducción de `DataIntegrityViolationException` a `alreadyRegistered` + test: dos altas con la misma clave dejan una sola fila |
| 9 | `feat(persistence): lock pending deliveries with skip locked` | Query nativa `FOR UPDATE SKIP LOCKED` + test de concurrencia con dos hilos sobre el mismo lote |

## Fase 4 - Despacho (parte 1.2)

| # | Commit | Qué entra |
|---|---|---|
| 10 | `feat(channel): add channel contract and email content registry` | `Channel`, `ChannelRenderer`, `RenderedMessage`, `EmailRenderer`, `EmailContentRenderer`, registry indexado por código + test de renderer duplicado |
| 11 | `feat(channel): add birthday email content` | Plantilla Thymeleaf del correo y `BirthdayEmailContent` + test del asunto y del cuerpo renderizado |
| 12 | `feat(config): route channels by category and validate the catalog at startup` | `RoutingPolicy`, `NotificationProperties`, validador de arranque + test: canal ruteado sin renderer impide arrancar |
| 13 | `feat(dispatch): add send notification use case writing to the outbox` | `SendNotification`, `DeliveryPlan`, `DispatchResult`, puerto `RecipientResolver` y su adapter + tests: un delivery por canal ruteado, destinatario sin email queda registrado, doble `send()` idempotente |
| 14 | `feat(email): add email gateway port with a fake adapter` | Puerto `EmailGateway`, `FakeEmailGateway` que guarda los envíos e inyecta fallos, `EmailMessage`, `GatewayResult` |

Al terminar: la parte 1 está completa y demostrable por test.

## Fase 5 - Worker y resiliencia

| # | Commit | Qué entra |
|---|---|---|
| 15 | `feat(worker): add drain pending deliveries use case` | `DrainPendingDeliveries`, transacción por lote, `@EnableScheduling` + tests: éxito marca `SENT`, fallo marca `FAILED` y reintenta |
| 16 | `feat(worker): classify provider failures and back off with jitter` | `FailureClassifier` (permanente / transitorio / rate limit), `RetryPolicy` con backoff exponencial y jitter, `DISCARDED` sin reintento para errores permanentes + tests de cada tipo |
| 17 | `feat(worker): pause delivery after consecutive provider failures` | `DeliveryCircuitBreaker` con umbral y cooldown + test: el circuito abierto no consume intentos |
| 18 | `feat(email): add sendgrid gateway adapter behind a property` | `SendGridEmailGateway` con `RestClient`, timeouts y mapeo de errores a la clasificación + test con servidor stub |

## Fase 6 - Anti-spam y auditoría (parte 2)

| # | Commit | Qué entra |
|---|---|---|
| 19 | `feat(antispam): add daily quota policy with critical bypass` | `V4__notification_daily_counter.sql`, puerto `QuotaCounter` con upsert atómico, `AntiSpamPolicy`, día calculado en la zona de la empresa, estado `SUPPRESSED` con motivo + tests: cupo agotado suprime, `CRITICAL` pasa igual, el cupo no se consume si se suprime, el corte respeta la zona |
| 20 | `feat(api): expose dispatch and audit endpoints` | `POST /api/v1/notifications/birthday` para la demo, `SearchDeliveryHistory` y `GET /api/v1/notifications` con filtros y paginación por proyección, `ProblemDetail` para errores + tests de controller |

## Fase 7 - Historial y archivado (parte 2)

| # | Commit | Qué entra |
|---|---|---|
| 21 | `feat(ui): add delivery history page with filters` | Controller Thymeleaf y vista con filtros por destinatario, código, canal, estado y rango de fechas, siempre con `company_id` en el alcance |
| 22 | `feat(ui): add fake provider outbox page` | Bandeja de salida que muestra los correos renderizados que salieron por el gateway falso, con un botón para inyectar fallos en la demo |
| 23 | `feat(persistence): archive terminal deliveries` | `V5__notification_delivery_archive.sql`, `ArchiveTerminalDeliveries` como job programado y lectura de historial sobre las dos tablas + tests |

## Fase 8 - Entrega

| # | Commit | Qué entra |
|---|---|---|
| 24 | `test: cover edge cases and enforce coverage threshold` | Repaso de los casos borde de `.cursor/rules/testing-tdd.mdc` y umbral de JaCoCo activo |
| 25 | `docs: add architecture, sequence and data model diagrams` | Diagramas Mermaid finales |
| 26 | `docs: add solution document and demo script` | `docs/solucion.md` según la Plantilla Técnica (5 páginas) y guion de demo con los comandos exactos |

## Documento de entrega

La entrega escrita es la [Plantilla Técnica 2.0](https://docs.google.com/document/d/1nOd0RgSpoGKO0WstkzGj1uwPphFZFAERUOvVBVIKDjc/edit): 1 página de requisitos, 3 de solución (descripción, arquitectura, infraestructura, limitaciones y la tabla requisito → cómo se satisface) y 1 de riesgos. El índice de la plantilla numera riesgos otra vez como "2"; en el documento va como sección 3.

- `docs/solucion.md` y `docs/demo.md` se escriben en local y están en `.gitignore`. No se suben.
- La copia de entrega es el Google Doc de arriba, en la raíz de Drive. Se llena a partir de ese markdown. Los diagramas van como imagen, porque Docs no renderiza Mermaid.
- Al cierre, Gaston exporta ese Doc a PDF. El PDF no se versiona en el repo.

## Fase 9 - Opcional

| # | Commit | Qué entra |
|---|---|---|
| 27 | `feat(antispam): group non-urgent notifications into a daily digest` | Retención de las `NORMAL` que exceden el cupo y job que las agrupa en un único correo resumen |

---

## Cómo trabajamos cada fase

1. Rama desde `main` con el nombre de la tabla de fases.
2. Por cada commit: escribir primero el test que describe la regla
   (`.cursor/skills/tdd-java`), implementar lo mínimo, `./mvnw -q verify`, commitear
   con el mensaje exacto de la tabla.
3. Al cerrar la fase, abrir la PR con una descripción en castellano que explique qué
   resuelve y qué decisiones nuevas aparecieron.
4. Gaston revisa y mergea a `main`.
5. Si en el camino aparece una decisión nueva, se agrega a la tabla de `SPEC.md` con
   sus alternativas y su costo, en la misma PR.

Autoría: todos los commits y PRs a nombre de Gaston Duarte, sin ninguna referencia a
herramientas de IA, ni en los mensajes de commit ni en las descripciones de las PRs.

## Preguntas que la demo tiene que poder responder en vivo

Son las extensiones más probables que pidan en la reunión. Si el diseño está bien,
cada una es un cambio chico y acotado:

- "Agregá una notificación nueva" → una definición, una plantilla y un content renderer.
- "Agregá Slack" → un renderer, un gateway y una línea de routing. Ninguna definición
  se toca.
- "Apagá el email" → una property; el routing deja de incluir el canal y queda
  auditado por qué no se envió.
- "Bajá el cupo a 1 por día" → una property, con test que lo demuestra.
- "SendGrid se cayó, ¿qué pasa?" → inyectar fallos desde la bandeja de salida y
  mostrar los reintentos, el circuito abierto y que nada se perdió.
- "¿Quién fue notificado ayer?" → la UI de historial o el endpoint de auditoría.
