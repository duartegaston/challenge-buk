# Central de Notificaciones

Mini central de notificaciones para el caso técnico de Buk: los equipos declaran
*qué pasó* y la central decide por qué canal avisar, controla el spam, entrega el
mensaje y deja un registro auditable de todo, incluso de lo que decidió no enviar.

- Contexto, decisiones y modelo de datos: [`docs/SPEC.md`](docs/SPEC.md)
- Plan de trabajo por fases: [`docs/PLAN.md`](docs/PLAN.md)

## Arquitectura

El llamado nunca toca al proveedor. Entre la transacción de negocio y SendGrid
solo hay una fila en Postgres. La web y el módulo del equipo entran por el mismo
punto.

```mermaid
flowchart TB
    subgraph Monolito["Monolito Buk (una instancia EC2 de N)"]
        direction TB
        Teams["Módulos de los equipos<br/>(nómina, encuestas, beneficios)"]
        Web["infrastructure/inbound<br/>REST + UI Thymeleaf"]
        subgraph Hub["Central de notificaciones"]
            Dispatch["application/send<br/>SendNotification"]
            Catalog["domain/catalog<br/>definiciones (1.1)"]
            Policy["domain/policy<br/>routing · anti-spam<br/>reintentos · breaker"]
            Worker["application/drain<br/>DrainPendingDeliveries"]
            Channel["domain/channel<br/>contrato de canal"]
            History["application/history<br/>SearchDeliveryHistory"]
            Archive["application/archive<br/>ArchiveTerminalDeliveries"]
        end
    end

    DB[("PostgreSQL<br/>notification_delivery<br/>notification_daily_counter<br/>notification_delivery_archive")]
    SG["Proveedor de correo<br/>(SendGrid o el fake de la demo)"]

    Teams -->|"send(recipientId, payload)"| Dispatch
    Web -->|"POST /api/v1/notifications/birthday"| Dispatch
    Dispatch --> Catalog
    Dispatch --> Policy
    Dispatch -->|"insert PENDING o SUPPRESSED<br/>(transacción del caller)"| DB
    Worker -->|"SELECT ... FOR UPDATE SKIP LOCKED"| DB
    Worker --> Policy
    Worker --> Channel
    Worker -->|"EmailGateway"| SG
    Web --> History
    History -->|"delivery + archive"| DB
    Archive -->|"mueve terminales viejas"| DB
```

## Infraestructura

No hay un proceso worker aparte ni un broker. Cada instancia hace de web y de
worker. Lo único compartido es Postgres, y el techo de salida es
`instancias × batch-size / poll-interval`.

```mermaid
flowchart LR
    Browser["Navegador<br/>/history · /outbox"]
    Caller["Clientes de la API<br/>(módulos del monolito)"]

    subgraph Cluster["Cluster EC2 detrás del balanceador"]
        direction TB
        A["Instancia 1<br/>web + worker + archivado"]
        B["Instancia 2<br/>web + worker + archivado"]
        N["Instancia N<br/>..."]
    end

    DB[("PostgreSQL<br/>outbox · cupo · archivo")]
    SG["SendGrid<br/>HTTPS saliente"]

    Browser --> Cluster
    Caller --> Cluster
    A -->|"JDBC"| DB
    B -->|"JDBC"| DB
    N -->|"JDBC"| DB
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
