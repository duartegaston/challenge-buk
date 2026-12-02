# Central de Notificaciones

Mini central de notificaciones para el caso técnico de Buk: los equipos declaran
*qué pasó* y la central decide por qué canal avisar, controla el spam, entrega el
mensaje y deja un registro auditable de todo, incluso de lo que decidió no enviar.

- Contexto, decisiones y modelo de datos: [`docs/SPEC.md`](docs/SPEC.md)
- Plan de trabajo por fases: [`docs/PLAN.md`](docs/PLAN.md)

## Requisitos

- Java 21
- Docker (para PostgreSQL y para los tests de integración)

Con Docker Desktop no hace falta nada más.

Con Colima hay que levantar la VM una vez por sesión (`colima start`) y, para que
Testcontainers encuentre el daemon, dejar dos valores en la configuración de la
máquina: `docker.host=unix://$HOME/.colima/default/docker.sock` en
`~/.testcontainers.properties` y `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`
como variable de entorno. Queda fuera del repositorio a propósito: es configuración
de una máquina, no del proyecto.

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
