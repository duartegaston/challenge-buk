# SPEC - Central de Notificaciones (Challenge Buk)

Contexto técnico completo del challenge. Es la fuente de verdad del proyecto: toda
decisión vive acá con sus alternativas y su costo. El documento de entrega
(`docs/solucion.md`, máximo 5 páginas) se escribe a partir de este archivo.

---

## 1. El problema

Más de 25 equipos de Buk notifican a los usuarios por su cuenta. De ahí salen cuatro
dolores que conviene no mezclar, porque cada uno tiene un mecanismo distinto que lo
resuelve:

| Dolor del enunciado | Qué está roto hoy | Mecanismo que lo resuelve |
|---|---|---|
| Llegan correos idénticos repetidos | Un retry, un doble click o dos caminos de código disparan el mismo envío | Idempotencia por clave única |
| Llegan muchas notificaciones el mismo día | Nadie controla cuántas recibe una persona ni con qué prioridad | Política anti-spam (cupo diario) |
| Una notificación se va por todos los canales | El filtro de canal vive en el caller y es opcional | El caller no elige canal: lo decide el routing |
| Web notifica y la API no | El disparo está en el controller, no en el dominio | Un único `send()` invocado desde el servicio de dominio |
| Horas buscando un nombre mal escrito | La misma notificación está partida en varios archivos | Una definición por notificación + validación al arrancar |
| "¿A quién le avisaron y cuándo?" sin respuesta | No hay registro de envíos | Bitácora de auditoría desde el primer insert |

## 2. Alcance acordado

**Dentro:**

- Parte 1.1: API de definición de una notificación (`BirthNotification`).
- Parte 1.2: API que usa esa definición, arma el correo y lo envía vía SendGrid.
- Parte 2: filtro anti-spam (cupo diario por destinatario con bypass para críticas)
  e interfaz simple de historial con filtros.
- Un solo canal implementado (email), con la extensión a canales nuevos resuelta por
  diseño y sin tocar las definiciones.

**Fuera, a propósito:**

- Preferencias de contacto y opt-out por usuario.
- Plantillas editables por el equipo de producto.
- Agrupación/digest de notificaciones no urgentes (fase final opcional, documentada).
- Multi-tenant explícito, i18n de contenidos, deploy automático.

## 3. Supuestos

1. **Monolito.** Los equipos invocan la API en proceso; no hay llamada HTTP entre
   el equipo y la central.
2. **Varias instancias.** La app corre en un cluster EC2, así que hay más de un
   proceso ejecutando el worker al mismo tiempo. Todo el diseño de concurrencia sale
   de este supuesto.
3. **Los datos del empleado ya existen** en otro módulo del monolito. La central los
   consume por un puerto y guarda un snapshot del email usado.
4. **Volumen.** Hasta 500.000 invocaciones por hora: ~139/s de promedio, con picos
   mayores cuando un batch (cumpleaños del día, nómina) dispara en bloque.
5. **El "día" del cupo** se calcula en la zona horaria de la empresa
   (`America/Santiago` por configuración), no en UTC: si no, el corte del cupo
   caería en medio de la tarde chilena.
6. **SendGrid puede fallar o limitar.** No controlamos su latencia ni su rate limit.
7. Una sola empresa/instalación para la PoC; el modelo no impide agregar `company_id`.

## 4. Arquitectura

Hexagonal pragmática, un solo módulo Maven, organizada por feature.

```mermaid
flowchart TB
    subgraph Monolito["Monolito Buk (una instancia EC2)"]
        direction TB
        Teams["Módulos de los equipos<br/>(nómina, encuestas, beneficios)"]
        subgraph Hub["Central de notificaciones"]
            Catalog["catalog<br/>definiciones (1.1)<br/>dominio puro"]
            Dispatch["dispatch<br/>NotificationHub + políticas (1.2)"]
            Channel["channel<br/>renderers de contenido"]
            Worker["worker<br/>drena el outbox"]
        end
        Web["web<br/>REST + UI historial"]
    end

    DB[("PostgreSQL<br/>notification_delivery<br/>notification_daily_counter")]
    SG["SendGrid"]

    Teams -->|"send(recipientId, payload)"| Dispatch
    Dispatch --> Catalog
    Dispatch -->|"insert PENDING<br/>(transacción del caller)"| DB
    Worker -->|"SELECT ... FOR UPDATE SKIP LOCKED"| DB
    Worker --> Channel
    Worker -->|"EmailGateway"| SG
    Web --> DB
```

Qué mirar en el diagrama: `send()` nunca toca SendGrid. La única conexión entre la
transacción de negocio y el proveedor externo es una fila en Postgres. Esa fila es
cola, idempotencia y auditoría a la vez.

### Paquetes

```
cl.buk.notifications
├─ catalog/                      definición de notificaciones (1.1), sin Spring ni JPA
│   ├─ NotificationDefinition, AbstractNotification, NotificationPayload
│   ├─ NotificationCode, NotificationCategory, Urgency, DeduplicationKey
│   └─ birthday/ BirthNotification, BirthdayPayload
├─ dispatch/                     caso de uso y políticas (1.2)
│   ├─ NotificationHub, DeliveryPlan, DispatchResult
│   ├─ policy/ RoutingPolicy, AntiSpamPolicy, RetryPolicy
│   └─ port/ DeliveryRepository, RecipientResolver, QuotaCounter
├─ channel/                      contrato de canal y contenido
│   ├─ Channel, ChannelRenderer, RenderedMessage
│   └─ email/ EmailRenderer, EmailContentRenderer, content/BirthdayEmailContent
├─ worker/                       DeliveryWorker
├─ infrastructure/               adapters
│   ├─ persistence/ entidades JPA + adapters de puertos
│   ├─ email/ LogEmailGateway, SendGridEmailGateway
│   └─ config/ properties y validación de arranque
└─ web/                          api/ (REST) y ui/ (Thymeleaf)
```

Regla de dependencia: `catalog` no conoce a nadie; `dispatch` conoce `catalog`,
`channel` y sus puertos; `infrastructure` y `web` miran hacia adentro.

## 5. Las dos APIs

### 5.1 Definición

Describe qué pasó. No sabe de canales, proveedores ni plantillas.

```java
public final class BirthNotification extends AbstractNotification<BirthdayPayload> {

    @Override public NotificationCode code() { return NotificationCode.of("employee.birthday"); }
    @Override public NotificationCategory category() { return NotificationCategory.CELEBRATION; }
    @Override public Urgency urgency() { return Urgency.NORMAL; }
    @Override public Class<BirthdayPayload> payloadType() { return BirthdayPayload.class; }

    // Un cumpleaños se notifica una vez por persona y por día, aunque el batch corra dos veces
    @Override public DeduplicationKey deduplicationKey(RecipientId recipient, BirthdayPayload payload) {
        return DeduplicationKey.of(code(), recipient, payload.celebrationDate().toString());
    }
}
```

### 5.2 Envío

```java
DispatchResult result = birthNotification.send(recipientId, new BirthdayPayload(date));
```

El método no recibe canal. Ese es el punto: si el caller pudiera elegirlo, vuelve el
bug de "se fue por todos los canales porque olvidé el filtro".

Secuencia:

```mermaid
sequenceDiagram
    participant T as Módulo del equipo
    participant H as NotificationHub
    participant P as Políticas
    participant DB as PostgreSQL
    participant W as DeliveryWorker
    participant SG as SendGrid

    T->>H: send(recipientId, payload)
    H->>H: valida tipo de payload
    H->>DB: resuelve destinatario (RecipientResolver)
    H->>P: routing(categoría, urgencia) ∩ habilitados ∩ con renderer
    H->>P: cupo diario (bypass si CRITICAL)
    alt cupo disponible
        H->>DB: INSERT delivery PENDING (idempotency_key único)
    else cupo agotado
        H->>DB: INSERT delivery SUPPRESSED + motivo
    end
    H-->>T: DispatchResult (no espera a SendGrid)

    loop cada poll interval, en cada instancia
        W->>DB: SELECT ... FOR UPDATE SKIP LOCKED
        W->>W: renderiza contenido del canal
        W->>SG: envía
        alt ok
            W->>DB: SENT + provider_message_id
        else error
            W->>DB: FAILED + attempts + next_attempt_at (backoff)
        end
    end
```

## 6. Modelo de datos

```mermaid
erDiagram
    EMPLOYEE {
        uuid id PK
        varchar full_name
        varchar email
        date birth_date
        boolean active
    }
    NOTIFICATION_DELIVERY {
        uuid id PK
        varchar notification_code "índice con recipient"
        varchar category
        varchar urgency
        uuid recipient_id FK
        varchar recipient_email "snapshot del envío"
        varchar channel
        varchar status "PENDING SENT FAILED DISCARDED SUPPRESSED"
        varchar idempotency_key "UNIQUE"
        jsonb payload
        int attempts
        text last_error
        varchar provider_message_id
        varchar suppression_reason
        timestamptz requested_at
        timestamptz next_attempt_at "índice parcial PENDING"
        timestamptz sent_at
    }
    NOTIFICATION_DAILY_COUNTER {
        uuid recipient_id PK
        date usage_date PK
        int sent_count
    }
    EMPLOYEE ||--o{ NOTIFICATION_DELIVERY : recibe
    EMPLOYEE ||--o{ NOTIFICATION_DAILY_COUNTER : acumula
```

Índices:

| Índice | Para qué |
|---|---|
| `ux_delivery_idempotency` (único) sobre `idempotency_key` | Garantiza un solo envío por evento |
| `ix_delivery_pending` parcial sobre `next_attempt_at WHERE status='PENDING'` | Consulta del worker sin recorrer la tabla histórica |
| `ix_delivery_recipient` sobre `(recipient_id, requested_at DESC)` | Auditoría y UI de historial |

Estados: `PENDING` (en cola) → `SENT` | `FAILED` (reintentable) → `DISCARDED`
(agotó reintentos o no hay dato de contacto). `SUPPRESSED` es terminal y lo escribe
el anti-spam: queda registrado para poder responder *por qué no* le llegó.

## 7. Decisiones

Formato completo (contexto, alternativas, costo) en `docs/solucion.md`. Resumen:

| # | Decisión | Alternativas descartadas | Costo aceptado |
|---|---|---|---|
| D-01 | Java 21 + Spring Boot 3.5.16 | Rails (stack real de Buk, pero no es donde puedo iterar en vivo); Boot 4.2.0 (más nuevo, cambios de ruptura sin beneficio acá) | No uso el stack exacto de Buk; lo compenso explicando el equivalente en Rails |
| D-02 | Maven con wrapper | Gradle (más rápido, DSL flexible); Maven sin wrapper | Build más verboso; a cambio, cualquiera levanta el repo sin instalar nada |
| D-03 | Hexagonal pragmática, un módulo, package-by-feature | Capas MVC clásicas (más simple, pero el dominio termina dependiendo de JPA); hexagonal multi-módulo (bordes forzados por el compilador, sobredimensionado para una PoC) | La regla de dependencia se sostiene por disciplina y revisión, no por el build |
| D-04 | Una clase por notificación con payload tipado + registro por Spring | Enum central con payload `Map` (menos archivos, pierde tipos); definiciones en YAML o base (editables sin deploy, pierden chequeo en compilación) | Cambiar un texto requiere deploy |
| D-05 | Definiciones como beans inyectados; facade estático opcional para el call-site literal del enunciado | Estático puro con service locator (igual al enunciado, pero esconde dependencias y complica los tests) | El call-site es `birthNotification.send(...)`, no `BirthNotification.send(...)` |
| D-06 | Outbox transaccional + worker con polling | Envío síncrono en el request (más simple, pero acopla la transacción de negocio a la latencia y a las caídas de SendGrid); `@Async` en memoria (sin durabilidad: si cae la instancia se pierde el envío) | Latencia de entrega del orden del intervalo de poll, y un componente más que monitorear |
| D-07 | Idempotencia por índice único, con clave derivada de la definición | Dedup en memoria o cache (no sobrevive al reinicio ni cubre varias instancias); dedup por hash del payload (frágil ante campos irrelevantes) | La definición tiene que decidir qué hace único al evento |
| D-08 | Cupo diario con contador atómico (`ON CONFLICT ... RETURNING`) | `COUNT(*)` sobre la bitácora (cero tablas nuevas, pero dos envíos concurrentes pueden pasarse del cupo); contador en Redis (O(1), pero agrega infraestructura y un problema de consistencia) | Una escritura más por envío y contención por fila del mismo destinatario |
| D-09 | Routing por (categoría, urgencia) definido en configuración | Canal elegido por el caller (es el bug actual); canal declarado en cada definición (agregar un canal obligaría a tocar todas las definiciones, contra el requisito 2) | Para casos muy particulares el routing por categoría puede quedar grueso |
| D-10 | Registry de renderers + validación al arrancar | Chequeo perezoso en el primer envío (el error aparece en producción); convención por nombre de archivo (es exactamente el typo que duele hoy) | Un renderer faltante tira la app abajo al desplegar; es intencional |
| D-11 | Puerto `EmailGateway` con adapter de log por defecto y SendGrid real por property | Solo el adapter real (la demo depende de API key y red); SMTP local tipo Mailpit (otra pieza para instalar) | Hay que recordar que por defecto no sale un correo real |
| D-12 | Solo Postgres como infraestructura | Kafka/SQS (lo natural a otra escala, pero el enunciado da monolito y Postgres, y 139/s no lo justifica); Redis para cupos y dedup | A escalas mucho mayores el outbox en la base se vuelve el cuello de botella |
| D-13 | Una sola tabla como cola y bitácora | Cola separada de la auditoría (cada una con su forma óptima, pero hay que mantener dos escrituras consistentes) | La tabla caliente y la tabla histórica son la misma: crece rápido y necesita retención |
| D-14 | UI server-side con Thymeleaf | SPA (mejor UX, mucho más trabajo para "una interfaz simple"); solo JSON (no cumple el pedido de interfaz) | UI deliberadamente austera |
| D-15 | Postgres local vía Homebrew para app y tests | Docker + Testcontainers (lo correcto en CI, pero no hay Docker en la máquina de la demo); H2 en modo Postgres (cero instalación, pero no soporta `SKIP LOCKED`, que es el corazón del diseño) | Los tests dependen del Postgres local; en CI se migrarían a Testcontainers |
| D-16 | Registrar también lo que no se envía (`SUPPRESSED`) | Registrar solo envíos efectivos | Más filas, a cambio de poder responder por qué *no* llegó |
| D-17 | Payload mínimo en JSONB | Guardar el perfil completo del empleado | Si hace falta reconstruir el mail viejo, puede faltar contexto |
| D-18 | Digest como fase final opcional | Implementarlo junto con el cupo | El cupo descarta lo que excede en lugar de agruparlo |

## 8. Riesgos

| Riesgo | Mitigación en la PoC | Qué haría en producción |
|---|---|---|
| El worker procesa dos veces (*at least once*) | Índice único de idempotencia y transición de estado condicional | Métrica de duplicados y alerta |
| Varias instancias toman la misma fila | `FOR UPDATE SKIP LOCKED` + test de concurrencia | Igual, más métrica de lock contention |
| Rate limit de SendGrid a 139 mails/s | El worker es el único punto de salida: ahí se limita con el tamaño de lote | Rate limiter explícito, cola de prioridad y circuit breaker |
| La tabla crece millones de filas por día | Índice parcial para la ruta caliente | Retención y particionado por fecha |
| Datos personales en la bitácora | Solo email, código y payload mínimo | Cifrado en reposo, enmascarado en la UI y política de retención |
| Un equipo llama a `send()` desde el controller y no desde el dominio | Documentado: el lugar correcto es el servicio que comparten web y API | Lint de arquitectura y code review |
| El cupo descarta algo que el usuario necesitaba | `Urgency.CRITICAL` saltea el cupo y todo descarte queda auditado | Digest en lugar de descarte |

## 9. Entorno local

- Java 21 (ya instalado), Maven vía `./mvnw`.
- PostgreSQL por Homebrew: bases `notifications` y `notifications_test`.
- Sin Docker en la máquina. `docker-compose.yml` queda en el repo como alternativa
  documentada, no como camino principal.
- Perfil por defecto: gateway de email en modo `log`, para que la app levante sin
  credenciales.
