# Central de Notificaciones

Mini central de notificaciones para el caso técnico de Buk: los equipos declaran
*qué pasó* y la central decide por qué canal avisar, controla el spam, entrega el
mensaje y deja un registro auditable de todo, incluso de lo que decidió no enviar.

- Contexto, decisiones y modelo de datos: [`docs/SPEC.md`](docs/SPEC.md)
- Plan de trabajo por fases: [`docs/PLAN.md`](docs/PLAN.md)

## Arquitectura

El camino principal baja en dos tiempos: primero `SendNotification` decide y deja
una fila en Postgres dentro de la transacción del caller; después
`DrainPendingDeliveries` toma esa fila y habla con el proveedor. Historial y
archivado son laterales. Los módulos consumidores quedan afuera; la entrada REST/UI
es parte de la central.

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

## Infraestructura

No hay proceso worker aparte ni broker. Cada instancia atiende pedidos HTTP, drena
la cola y archiva. Los módulos del monolito llaman `send` en el mismo proceso, no
por el balanceador. Lo único compartido es Postgres. El techo de salida es
`instancias × batch-size / poll-interval`.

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

La secuencia del envío y el modelo de datos están en [`docs/SPEC.md`](docs/SPEC.md).

## Requisitos

- Java 21
- Docker (para PostgreSQL y para los tests de integración)

## Cómo levantarlo

```bash
docker compose up -d                       # PostgreSQL en localhost:5432
./mvnw spring-boot:run                     # la aplicación en localhost:8080
curl -s localhost:8080/actuator/health     # {"status":"UP"}
```

Para ver el SQL que se ejecuta durante una demo:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

El historial de envíos está en <http://localhost:8080/history>. Hay que elegir una
empresa: la consulta no lista notificaciones de otro cliente. La bandeja del
proveedor falso, con el botón para inyectar el fallo del próximo envío, está en
<http://localhost:8080/outbox>.

## Tests

```bash
./mvnw verify
```

Los tests de integración levantan su propio PostgreSQL con Testcontainers, así que no
dependen de la base de desarrollo ni de su contenido. El reporte de cobertura queda en
`target/site/jacoco/index.html`.

## Base de datos

| Dato | Valor |
|---|---|
| Host | `localhost:5432` |
| Base | `notifications` |
| Usuario | `notifications` |
| Contraseña | `notifications` |

Las credenciales son de desarrollo y están versionadas a propósito: el repo tiene que
poder levantarse sin configuración previa. La API key real de SendGrid nunca va al
repositorio, se pasa por variable de entorno.

El esquema lo administra Flyway (`src/main/resources/db/migration`); Hibernate solo
valida que coincida y nunca lo modifica.
