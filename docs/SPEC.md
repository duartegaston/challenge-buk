# SPEC - Central de Notificaciones (Challenge Buk)

Contexto técnico completo del challenge. Es la fuente de verdad del proyecto: toda
decisión vive acá con sus alternativas y su costo. La entrega escrita es el
[Google Doc](https://docs.google.com/document/d/1nOd0RgSpoGKO0WstkzGj1uwPphFZFAERUOvVBVIKDjc/edit)
(máximo 5 páginas, Plantilla Técnica 2.0). `docs/solucion.md` y `docs/demo.md`
se escriben en local y están en `.gitignore`.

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

## 2. Alcance

### Dentro

- **Parte 1.1**: API de definición de una notificación (`BirthNotification`).
- **Parte 1.2**: API que usa esa definición, arma el correo y lo entrega.
- **Parte 2**: filtro anti-spam (cupo diario por destinatario con bypass para
  críticas) e interfaz de historial con filtros.
- Un solo canal implementado (email), con la extensión a canales nuevos resuelta por
  diseño y sin tocar las definiciones.
- Multi-tenant: `company_id` en el modelo y scoping en todas las consultas.
- Resiliencia del envío: clasificación de errores, backoff con jitter y circuit
  breaker propio.
- Gateway de email falso con inyección de fallos y bandeja de salida visible, más el
  adapter real de SendGrid detrás de una property.
- Job de archivado para que el outbox no cargue con el histórico.

### Fuera, con su justificación

| Qué dejamos afuera | Por qué |
|---|---|
| Opt-out y preferencias de contacto | Muchas comunicaciones laborales son obligatorias (liquidación de sueldo, cambios de contrato): el opt-out es una decisión legal y por país, no técnica. Además el canal lo decide la política central: si lo eligiera el usuario, volvemos al problema del enunciado de "apagué email y no me llegó lo crítico". |
| Plantillas editables por producto | El diseño está especificado en D-04. Implementarlo mueve el texto a la base pero traslada los errores de variables de la compilación al runtime, que es justo el dolor que vinimos a resolver. |
| Agrupación / digest | El cupo ya resuelve el spam del enunciado. El digest es un segundo mecanismo: queda como fase final opcional. |
| Internacionalización de contenidos | Sería `locale` en el destinatario y bundles por idioma. Es trabajo mecánico que no cambia ninguna decisión de arquitectura. |
| Cache de lecturas (Caffeine) | No hay evidencia de que el cuello sea la resolución del destinatario; el cuello esperado es el insert y el proveedor externo. Para el caso que duele (batch de cumpleaños) la solución correcta es resolver los destinatarios en una query, no cachear N lecturas. Cachear el email además introduce el bug de enviar a una dirección vieja. |
| Redis para cupo y deduplicación | Ver D-12: para deduplicación es incorrecto, para cupo es innecesario a este volumen. |
| Deploy automático y pipeline | Excluido explícitamente por el enunciado. |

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
5. **Tiempo.** Todo se almacena en UTC con `timestamptz`. El "día" del cupo, en
   cambio, se calcula en la zona horaria de la empresa: si cortáramos en UTC, en
   Chile el cupo se reiniciaría a las 21:00 locales y una persona podría recibir dos
   cupos completos en la misma jornada. En México serían las 18:00.
6. **Multi-tenant.** Buk es un SaaS con muchas empresas. El cupo y la auditoría se
   calculan y consultan siempre con `company_id` en el alcance. Los límites por
   empresa quedan como evolución: hoy el cupo es una property global.
7. **`send()` notifica a un destinatario.** El envío masivo se resuelve iterando, y
   el envío en lote con una sola resolución de destinatarios queda documentado como
   evolución. Es una de las preguntas abiertas de la sección 10.
8. **SendGrid puede fallar o limitar.** No controlamos su latencia ni su rate limit,
   y no deduplica: si le mandamos dos veces el mismo mail, lo envía dos veces.

## 4. Arquitectura

Hexagonal en un solo módulo Maven, con las tres capas a la vista: `domain`,
`application` e `infrastructure`.

```mermaid
flowchart TB
    Teams["Módulos consumidores<br/>(nómina, beneficios, …)<br/>llaman send en proceso"]

    subgraph Hub["Central de notificaciones"]
        direction TB

        Inbound["Entrada<br/>REST + UI Thymeleaf"]

        subgraph Sync["1. Alta — síncrona en la TX del caller"]
            direction LR
            Send["SendNotification"]
            Catalog["Catalog<br/>definición + payload tipado"]
            RouteQuota["Al encolar:<br/>routing + anti-spam"]
            Send --> Catalog
            Send --> RouteQuota
        end

        subgraph Async["2. Entrega — asíncrona por worker"]
            direction LR
            Drain["DrainPendingDeliveries"]
            RetryBreaker["Al enviar:<br/>reintentos + circuit breaker"]
            Channel["Channel<br/>render del mensaje"]
            Drain --> RetryBreaker
            Drain --> Channel
        end

        subgraph Side["3. Lectura y limpieza — consulta / job"]
            direction LR
            History["SearchDeliveryHistory"]
            Archive["ArchiveTerminalDeliveries"]
        end
    end

    DB[("PostgreSQL<br/>outbox · cupo · archivo")]
    SG["EmailGateway<br/>SendGrid o fake"]

    Teams -->|"send(recipientId, payload)"| Send
    Inbound -->|"POST /api/v1/notifications/…"| Send
    Inbound --> History

    RouteQuota -->|"insert PENDING o SUPPRESSED"| DB
    Drain -->|"FOR UPDATE SKIP LOCKED"| DB
    Channel --> SG
    Drain -->|"actualiza estado"| DB
    History -->|"lee delivery + archive"| DB
    Archive -->|"mueve terminales viejas"| DB
```

Qué mirar en el diagrama: el camino principal baja en dos tiempos. Primero
`SendNotification` decide y deja una fila en Postgres dentro de la transacción del
caller; después `DrainPendingDeliveries` toma esa fila y habla con el proveedor.
Historial y archivado son laterales. Los módulos consumidores quedan afuera; la
entrada REST/UI es parte de la central. Las dos entradas al alta —módulo del equipo
y API— pasan por el mismo `SendNotification`: ahí se resuelve el dolor de "la web
notifica y la API no".

### Infraestructura

```mermaid
flowchart LR
    Browser["Navegador<br/>/history · /outbox"]
    Teams["Módulos del monolito<br/>send en proceso"]

    subgraph Cluster["Cluster EC2"]
        A["Instancia 1<br/>web + drain + archive"]
        B["Instancia 2<br/>web + drain + archive"]
        N["Instancia N<br/>…"]
    end

    DB[("PostgreSQL<br/>outbox · cupo · archivo")]
    SG["SendGrid"]

    Browser --> Cluster
    Teams -.->|"mismo proceso"| A
    Teams -.->|"mismo proceso"| B
    Teams -.->|"mismo proceso"| N
    A --> DB
    B --> DB
    N --> DB
    A --> SG
    B --> SG
    N --> SG
```

Qué mirar: no hay proceso worker aparte ni broker. Cada instancia atiende pedidos
HTTP, drena la cola y archiva. Los módulos del monolito llaman `send` en el mismo
proceso, no por el balanceador. Lo único que impide que dos instancias se lleven la
misma fila es `FOR UPDATE SKIP LOCKED`. El techo de salida del cluster es
`instancias × batch-size / poll-interval`.

### Paquetes

```
cl.buk.notifications
├─ domain/                          sin Spring ni JPA
│  ├─ catalog/                      definiciones (1.1)
│  │  ├─ NotificationDefinition, AbstractNotification, NotificationPayload
│  │  ├─ NotificationCode, NotificationCategory, Urgency, DeduplicationKey
│  │  └─ birthday/ BirthNotification, BirthdayPayload
│  ├─ channel/                      contrato de canal, sin proveedor
│  │  ├─ Channel, ChannelRenderer, RenderedMessage
│  │  └─ email/ EmailContentRenderer
│  ├─ policy/                       RoutingPolicy, AntiSpamPolicy, RetryPolicy,
│  │                                FailureClassifier, DeliveryCircuitBreaker
│  └─ port/                         DeliveryRepository, RecipientResolver,
│                                   QuotaCounter, EmailGateway
├─ application/                     un paquete por caso de uso
│  ├─ send/                         SendNotification, DeliveryPlan, DispatchResult
│  ├─ drain/                        DrainPendingDeliveries
│  ├─ history/                      SearchDeliveryHistory
│  └─ archive/                      ArchiveTerminalDeliveries
└─ infrastructure/
   ├─ inbound/
   │  ├─ api/                       REST
   │  └─ ui/                        Thymeleaf: historial y bandeja
   ├─ outbound/
   │  ├─ persistence/               entidades JPA y adapters de los puertos
   │  └─ email/                     FakeEmailGateway, SendGridEmailGateway,
   │                                contenido Thymeleaf (BirthdayEmailContent)
   └─ config/                       properties y validación de arranque
```

Los cuatro casos de uso siguen teniendo nombre propio: `SendNotification`,
`DrainPendingDeliveries`, `SearchDeliveryHistory`, `ArchiveTerminalDeliveries`.
Cada uno vive en `application/<caso>`. El puerto que usa está en `domain/port` y el
adapter que lo implementa, en `infrastructure/outbound`.

Regla de dependencia: `domain` no importa Spring, JPA, `application` ni
`infrastructure`. `domain/catalog` tampoco importa `domain/channel`: agregar un canal
no toca la definición. `application` importa `domain` y no importa `infrastructure`.
`infrastructure` mira hacia adentro.

### Qué no copiamos de un hexagonal por agregado

El corte se parece al de `application` / `domain` / `infrastructure/inbound` /
`infrastructure/outbound`, con una carpeta por caso de uso. Dos piezas de ese modelo
no entran, porque este sistema es un pipeline y no un CRUD:

- No hay un repositorio de command y otro de query. La misma fila de
  `notification_delivery` es la cola, la idempotencia y la auditoría. Partirla en dos
  puertos duplica el modelo de una sola escritura.
- La infraestructura no vive adentro de cada caso de uso. `send`, `drain` y `history`
  comparten la tabla, así que hay un solo `infrastructure/outbound/persistence`.

El render del correo usa Thymeleaf, que es Spring. El contrato (`EmailContentRenderer`)
vive en `domain/channel` y el contenido (`BirthdayEmailContent`) en
`infrastructure/outbound/email`. El dominio describe el mensaje; el motor de plantillas
es un adapter.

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

```mermaid
sequenceDiagram
    participant T as Módulo del equipo
    participant S as SendNotification
    participant P as Políticas
    participant DB as PostgreSQL
    participant W as DrainPendingDeliveries
    participant SG as EmailGateway

    T->>S: send(recipientId, payload)
    S->>S: valida tipo de payload
    S->>DB: resuelve destinatario (RecipientResolver)
    S->>P: routing(categoría, urgencia) ∩ habilitados
    S->>P: cupo diario en la zona de la empresa (bypass si CRITICAL)
    alt cupo disponible y destinatario con email
        S->>DB: INSERT delivery PENDING (idempotency_key único)
    else cupo agotado
        S->>DB: INSERT delivery SUPPRESSED + daily_quota
    else destinatario sin email
        S->>DB: INSERT delivery SUPPRESSED + missing_email
    end
    opt la clave ya existía (reintento idempotente)
        S->>DB: devuelve la reserva de cupo de este intento
    end
    S-->>T: DispatchResult (no espera al proveedor)

    loop cada poll interval, en cada instancia
        W->>W: ¿circuito abierto? entonces no drena
        W->>DB: SELECT ... FOR UPDATE SKIP LOCKED
        W->>W: renderiza contenido del canal
        alt no se puede renderizar
            W->>DB: DISCARDED + motivo (sin llamar al proveedor)
        else
            W->>SG: envía
            alt ok
                W->>DB: SENT + provider_message_id
            else error transitorio o 429
                W->>DB: FAILED + attempts + next_attempt_at (backoff + jitter)
            else error permanente
                W->>DB: DISCARDED + motivo (no reintenta)
            end
        end
    end
```

Qué mirar: el `send()` termina en la primera mitad, contra la base. Todo lo que
puede fallar por culpa del proveedor pasa en la segunda, en otra transacción y en
otro momento, y cada rama deja escrito en la fila por qué terminó así. El envío
ocurre con la fila bloqueada: ese lock es lo que impide que otra instancia la tome.

## 6. Modelo de datos

```mermaid
erDiagram
    COMPANY {
        uuid id PK
        varchar name
        varchar time_zone "zona del corte diario del cupo"
    }
    EMPLOYEE {
        uuid id PK
        uuid company_id FK
        varchar full_name
        varchar email
        date birth_date
        boolean active
    }
    NOTIFICATION_DELIVERY {
        uuid id PK
        uuid company_id FK
        varchar notification_code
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
        varchar failure_kind "TRANSIENT PERMANENT RATE_LIMITED"
        varchar provider_message_id
        varchar suppression_reason
        timestamptz requested_at
        timestamptz next_attempt_at
        timestamptz sent_at
    }
    NOTIFICATION_DELIVERY_ARCHIVE {
        uuid id PK
        uuid company_id FK
        varchar notification_code
        uuid recipient_id FK
        varchar recipient_email
        varchar channel
        varchar status
        varchar suppression_reason
        text last_error "por que el proveedor rechazo el envio"
        varchar idempotency_key "UNIQUE: el reenvio sigue siendo uno solo"
        timestamptz requested_at
        timestamptz sent_at
    }
    NOTIFICATION_DAILY_COUNTER {
        uuid company_id PK
        uuid recipient_id PK
        date usage_date PK
        int sent_count
    }
    COMPANY ||--o{ EMPLOYEE : emplea
    COMPANY ||--o{ NOTIFICATION_DELIVERY : agrupa
    EMPLOYEE ||--o{ NOTIFICATION_DELIVERY : recibe
    EMPLOYEE ||--o{ NOTIFICATION_DAILY_COUNTER : acumula
    NOTIFICATION_DELIVERY ||--o| NOTIFICATION_DELIVERY_ARCHIVE : "se archiva en"
```

Qué mirar: `notification_delivery` es una sola fila haciendo tres trabajos —cola,
idempotencia y auditoría— y por eso no hay tabla de eventos aparte. El archivo se
lleva lo que hace falta para responder *a quién le avisaron y por qué no*, incluida
la clave de idempotencia, pero no el payload: un correo archivado ya no se
reconstruye.

Índices:

| Índice | Para qué |
|---|---|
| `ux_delivery_idempotency` (único) sobre `idempotency_key` | Garantiza un solo envío por evento |
| `ix_delivery_due` parcial sobre `next_attempt_at WHERE status IN ('PENDING','FAILED')` | Consulta del worker sin recorrer la tabla histórica. `FAILED` sigue en la cola hasta que vence el reintento |
| `ix_delivery_audit` sobre `(company_id, recipient_id, requested_at DESC)` | Auditoría y UI de historial, siempre con la empresa en el alcance |
| `ix_delivery_archivable` parcial sobre `requested_at WHERE status IN ('SENT','DISCARDED','SUPPRESSED')` | Job de archivado |
| `ux_delivery_archive_idempotency` (único) sobre `notification_delivery_archive.idempotency_key` | Un reenvío posterior al corte sigue encontrando el evento |
| `ix_delivery_archive_audit` sobre `notification_delivery_archive (company_id, recipient_id, requested_at DESC)` | La misma consulta de historial, del lado archivado |

Estados: `PENDING` (en cola) → `SENT` | `FAILED` (reintentable) → `DISCARDED`
(error permanente o reintentos agotados). `SUPPRESSED` es terminal y lo escribe el
anti-spam: queda registrado para poder responder *por qué no* le llegó.

## 7. Decisiones

Las que un revisor necesita ver desarrolladas están en el Google Doc.
El catálogo completo:

| # | Decisión | Alternativas descartadas | Costo aceptado |
|---|---|---|---|
| D-01 | Java 21 + Spring Boot 3.5.16 | Rails (stack real de Buk, pero no es donde puedo iterar en vivo); Boot 4.2.0 (más nuevo, cambios de ruptura sin beneficio acá) | No uso el stack exacto de Buk; lo compenso explicando el equivalente en Rails |
| D-02 | Maven con wrapper | Gradle (más rápido, DSL flexible); Maven sin wrapper | Build más verboso; a cambio, cualquiera levanta el repo sin instalar nada |
| D-03 | Hexagonal en un módulo, con capas `domain`, `application` e `infrastructure` (inbound/outbound) | Package-by-feature, con el caso de uso y el puerto en el mismo paquete (menos saltos, pero el borde no se lee al abrir el árbol); MVC controller-service-repository (el dominio termina al lado de JPA y el disparo vuelve a vivir junto al controller, que es el bug del enunciado); hexagonal multi-módulo (el compilador fuerza el borde, sobredimensionado para una PoC) | La regla de dependencia se sostiene por el test que lee el fuente y por la revisión, no por el build. Para seguir un envío hay que saltar de `application/send` a `domain/port` y a `infrastructure/outbound` |
| D-04 | Definición en código; contenido en plantillas Thymeleaf versionadas en el repo | Enum central con payload `Map` (menos archivos, pierde tipos); plantillas en base de datos editables por producto (sin deploy para cambiar un texto, pero los errores de variables pasan de compilación a runtime, que es el dolor original del enunciado) | Cambiar un texto requiere deploy, aunque no requiere tocar código |
| D-05 | Definiciones como beans inyectados; facade estático opcional para el call-site literal del enunciado | Estático puro con service locator (igual al enunciado, pero esconde dependencias y complica los tests) | El call-site es `birthNotification.send(...)`, no `BirthNotification.send(...)` |
| D-06 | Outbox transaccional + worker con polling | Envío síncrono en el request (más simple, pero acopla la transacción de negocio a la latencia y a las caídas de SendGrid); `@Async` en memoria (sin durabilidad: si cae la instancia se pierde el envío) | Latencia de entrega del orden del intervalo de poll, y un componente más que monitorear |
| D-07 | Idempotencia por índice único, con clave derivada de la definición | Dedup en memoria o cache (no sobrevive al reinicio ni cubre varias instancias); dedup por hash del payload (frágil ante campos irrelevantes) | La definición tiene que decidir qué hace único al evento |
| D-08 | Cupo diario con contador atómico en Postgres (`ON CONFLICT ... RETURNING`), con el día calculado en la zona de la empresa | `COUNT(*)` sobre la bitácora (cero tablas nuevas, pero dos envíos concurrentes pueden pasarse del cupo); contador en Redis (ver D-12) | Una escritura más por envío y contención por fila del mismo destinatario |
| D-09 | Routing por (categoría, urgencia) definido en configuración | Canal elegido por el caller (es el bug actual); canal declarado en cada definición (agregar un canal obligaría a tocar todas las definiciones, contra el requisito 2) | Para casos muy particulares el routing por categoría puede quedar grueso |
| D-10 | Registry de renderers + validación al arrancar | Chequeo perezoso en el primer envío (el error aparece en producción); convención por nombre de archivo (es exactamente el typo que duele hoy) | Un renderer faltante tira la app abajo al desplegar; es intencional |
| D-11 | Puerto `EmailGateway` con fake por defecto (registra envíos e inyecta fallos) y SendGrid real por property | Solo el adapter real (la demo depende de API key y red); un adapter que solo loguea (no permite probar reintentos ni mostrar el mail); SMTP local tipo Mailpit (otro servicio y otro transporte distinto al de SendGrid) | Hay que recordar que por defecto no sale un correo real |
| D-12 | Solo Postgres como almacén de estado | Kafka/SQS (lo natural a otra escala, pero el enunciado da monolito y Postgres, y 139/s no lo justifica); **Redis para dedup**: `SETNX` reserva la clave antes del insert, así que si la transacción revierte queda marcado como enviado algo que nunca se envió, y perder una notificación es peor que duplicarla; además un failover sin persistencia pierde claves. **Redis para cupo**: es defendible porque el cupo es política y tolera aproximación, pero el incremento no participa de la transacción, así que una reversión consume cupo en silencio y hace falta compensación más un job de reconciliación | A escalas mucho mayores el outbox en la base se vuelve el cuello de botella |
| D-13 | Una tabla operativa + job de archivado a `notification_delivery_archive`, y el historial consulta las dos. La clave de idempotencia se copia al archivo y el alta la consulta: si no, un reenvío posterior al corte volvería a salir. El archivo no guarda el payload | Una sola tabla para siempre (más simple, pero la tabla que el worker consulta cada poll es la misma que acumula un año de histórico); dos tablas desde el principio con doble escritura (cada una óptima, pero hay que garantizar consistencia en el camino crítico) | Un job más que operar, las consultas de historial unen dos tablas, y un correo archivado ya no se puede reconstruir desde el payload |
| D-14 | UI server-side con Thymeleaf | SPA (mejor UX, mucho más trabajo para "una interfaz simple"); solo JSON (no cumple el pedido de interfaz) | UI deliberadamente austera |
| D-15 | Docker Compose para Postgres y Testcontainers para los tests de integración | Postgres local por Homebrew (menos instalación, pero el repo no se levanta igual en otra máquina); H2 en modo Postgres (cero infraestructura, pero no soporta `SKIP LOCKED`, que es el corazón del diseño) | Levantar la demo depende de que Docker esté corriendo |
| D-16 | Registrar también lo que no se envía (`SUPPRESSED`) | Registrar solo envíos efectivos | Más filas, a cambio de poder responder por qué *no* llegó |
| D-17 | Payload mínimo en JSONB | Guardar el perfil completo del empleado | Si hace falta reconstruir el mail viejo, puede faltar contexto |
| D-18 | Digest como fase final opcional | Implementarlo junto con el cupo | El cupo descarta lo que excede en lugar de agruparlo |
| D-19 | Clasificación de errores del proveedor: permanente (`DISCARDED` sin reintento), transitorio (backoff con jitter), rate limit (respeta `Retry-After`) | Reintentar todo por igual (gasta cupo del proveedor en emails inválidos y oculta el problema real); no reintentar nada | Hay que mantener el mapeo de errores de cada proveedor |
| D-20 | Circuit breaker propio: N fallos consecutivos abren el circuito y el worker pausa el drenado un cooldown | Resilience4j (más completo, con métricas y rate limiter, pero una dependencia para ~30 líneas); sin breaker (una caída de 10 minutos de SendGrid agota `maxAttempts` de todas las filas y las manda a `DISCARDED`) | Nuestro breaker no tiene half-open sofisticado ni métricas listas |
| D-21 | `company_id` en el modelo y en todas las consultas desde el día uno | Dejarlo para después (una columna y una migración más tarde, pero el scoping olvidado es una fuga de datos entre empresas) | Algo más de ruido en el modelo de una PoC de una sola empresa |
| D-22 | Un paquete por caso de uso dentro de `application` (`send`, `drain`, `history`, `archive`), con la clase nombrada por lo que hace | Un `NotificationApplicationService` con varios métodos (menos clases, y el sistema deja de contarse en cuatro nombres); casos de uso sueltos junto a su puerto, sin capa `application` (menos carpetas, ya descartado en D-03) | Cuatro clases con un solo método público, y el puerto en otro paquete |
| D-23 | El outbox se escribe en la transacción del caller: si no se puede registrar la notificación, la operación de negocio falla | Registrar en una transacción aparte (la operación de negocio sobrevive, pero se pierde la notificación en silencio, que es el bug que vinimos a arreglar) | Un problema de la central puede voltear un alta de empleado |
| D-24 | Sin cache de lecturas; para lotes, resolución de destinatarios en una sola query | Caffeine sobre `RecipientResolver` (ahorra lecturas, pero puede enviar a un email viejo durante el TTL y todavía no hay evidencia de que sea el cuello) | Una lectura por envío |
| D-25 | La regla "domain no depende de frameworks ni de las capas de afuera, y catalog no depende del canal" se chequea leyendo el fuente, sin librería nueva | ArchUnit (es el chequeo estándar y ve bytecode, pero suma una dependencia de test para una sola regla); módulos Maven separados (el compilador lo impide, ya descartado en D-03 por sobredimensionar la PoC) | El test lee texto: un nombre prohibido dentro de un string también falla, y no ve código generado |
| D-26 | El duplicado se resuelve con `INSERT ... ON CONFLICT (idempotency_key) DO NOTHING` y el puerto devuelve `alreadyRegistered` | Atrapar `DataIntegrityViolationException` (refleja el índice, pero Spring no ofrece savepoints sobre Hibernate y la excepción deja la transacción del caller en rollback-only: un reintento idempotente revertiría el alta de negocio de D-23); transacción `REQUIRES_NEW` para el insert (aísla el fallo, pero la fila queda commiteada aunque el caller revierta, que es lo que D-23 rechaza) | El conflicto no aparece como excepción: se lee en las filas afectadas. El índice único sigue siendo la garantía |
| D-27 | El envío corre dentro de la transacción que tomó la fila. El timeout del cliente acota cuánto dura ese lock | Marcar la fila "en proceso" y enviar afuera (el lock es corto, pero si el proceso muere en el medio queda una fila colgada que hay que recuperar, y una recuperación ingenua la manda dos veces); enviar sin lock (dos workers pueden tomar la misma fila) | Un proveedor lento retiene el lock de esas filas hasta el timeout |
| D-28 | Si la reserva supera el cupo, se deshace con un `UPDATE` en la misma transacción y se inserta la fila `SUPPRESSED` | Revertir toda la transacción (también se pierde la fila que explica por qué no salió); un savepoint (Spring no los ofrece sobre Hibernate, ver D-26) | El contador sube y baja en el mismo envío rechazado, y dos envíos concurrentes se encolan en esa fila |

## 8. Riesgos

| Riesgo | Mitigación en la PoC | Qué haría en producción |
|---|---|---|
| El worker procesa dos veces (*at least once*) | El envío corre con la fila bloqueada, así otra instancia no la toma. La clave única evita un segundo alta. Si el proceso muere entre la aceptación del proveedor y el commit, la fila sigue pendiente y puede salir de nuevo | Métrica de duplicados y alerta |
| Varias instancias toman la misma fila | `FOR UPDATE SKIP LOCKED` + test de concurrencia | Igual, más métrica de lock contention |
| Caída larga de SendGrid agota los reintentos | Circuit breaker que pausa el drenado y clasificación de errores | Resilience4j con métricas y alertas |
| Rate limit del proveedor a 139 mails/s | El worker es el único punto de salida: el techo es `batchSize / pollInterval` | Rate limiter explícito y cola por prioridad |
| La tabla crece millones de filas por día | Índice parcial para la ruta caliente y job de archivado | Particionado por mes y retención por política |
| Datos personales en la bitácora | Solo email, código y payload mínimo | Cifrado en reposo, enmascarado en la UI y retención |
| Fuga de datos entre empresas | `company_id` obligatorio en toda consulta de lectura | Row Level Security en Postgres |
| Un equipo llama a `send()` desde el controller y no desde el dominio | Documentado: el lugar correcto es el servicio que comparten web y API | Lint de arquitectura y code review |
| El cupo descarta algo que el usuario necesitaba | `Urgency.CRITICAL` saltea el cupo y todo descarte queda auditado | Digest en lugar de descarte |
| Un equipo marca todo como crítico y evade el anti-spam | La urgencia la declara la definición, que pasa por code review | Dueño único de la política y revisión de producto |

## 9. Entorno local

- Java 21, Maven vía `./mvnw`.
- `docker compose up` levanta PostgreSQL. La app corre en el host.
- Tests de integración con Testcontainers: levantan su propio Postgres y no dependen
  de la base de desarrollo.
- DBeaver contra `localhost:5432` para mostrar la bitácora en vivo durante la demo.
- Perfil por defecto: gateway de email falso, así la app levanta sin credenciales y
  los correos se ven en la bandeja de salida de la UI.

## 10. Preguntas abiertas para producto

No bloquean el desarrollo (están resueltas por los supuestos de la sección 3), pero
son las que haría antes de llevar esto a producción:

1. ¿`send()` se invoca por destinatario o por lote? Un batch de cumpleaños son miles
   de destinatarios y cambia la API y el volumen.
2. ¿El cupo es por persona, por empresa y configurable, o global de la plataforma?
3. ¿Quién es dueño de la política de urgencia y de los cupos? Si cada equipo declara
   sus notificaciones como críticas, el anti-spam se evade en seis meses.
4. ¿Cuál es el umbral de spam aceptable por categoría? El enunciado no da números.
5. ¿Hay comunicaciones de las que el usuario puede darse de baja, y cuáles son
   obligatorias por ley en cada país?
6. ¿Quién consulta la auditoría —soporte de Buk, RRHH del cliente, el empleado— y con
   qué retención legal?
