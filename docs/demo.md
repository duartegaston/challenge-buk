# Guion de demo

La aplicación corre en el host y Postgres en Docker. El proveedor de correo es el
falso: no hace falta API key. Cada envío puede tardar hasta un ciclo del worker; para
la reunión lo bajo a 2 segundos.

```bash
docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local \
  -Dspring-boot.run.arguments="--notifications.worker.poll-interval=2s"
```

En otra terminal:

```bash
curl -s localhost:8080/actuator/health
```

Tiene que responder `{"status":"UP"}`. El perfil `local` deja el SQL en el log.

Datos de la semilla:

| Quién | Id |
|---|---|
| Buk Demo Chile | `11111111-1111-1111-1111-111111111111` |
| Buk Demo México | `22222222-2222-2222-2222-222222222222` |
| Camila Rojas (Chile, con email) | `aaaaaaaa-0000-0000-0000-000000000001` |
| Matías Fuentes (Chile, con email) | `aaaaaaaa-0000-0000-0000-000000000002` |
| Ignacio Soto (Chile, sin email) | `aaaaaaaa-0000-0000-0000-000000000003` |
| Lucía Herrera (México, con email) | `bbbbbbbb-0000-0000-0000-000000000001` |

## El mismo cumpleaños no sale dos veces

```bash
curl -s -D - -X POST localhost:8080/api/v1/notifications/birthday \
  -H 'Content-Type: application/json' \
  -d '{"recipientId":"aaaaaaaa-0000-0000-0000-000000000001","celebrationDate":"2026-12-02"}'

curl -s -D - -X POST localhost:8080/api/v1/notifications/birthday \
  -H 'Content-Type: application/json' \
  -d '{"recipientId":"aaaaaaaa-0000-0000-0000-000000000001","celebrationDate":"2026-12-02"}'
```

El primero responde `201` con `"outcome":"created"` y `"status":"PENDING"`. El
segundo responde `200` con `"outcome":"already_registered"`. En
<http://localhost:8080/outbox> aparece un solo correo, el de Camila.

## Sin email queda el motivo, y no se llama al proveedor

```bash
curl -s -X POST localhost:8080/api/v1/notifications/birthday \
  -H 'Content-Type: application/json' \
  -d '{"recipientId":"aaaaaaaa-0000-0000-0000-000000000003","celebrationDate":"2026-12-02"}'
```

La respuesta trae `"status":"SUPPRESSED"` y `"suppressionReason":"missing_email"`.
Esa fila no aparece en la bandeja. En el historial de Chile sí, con el motivo:

<http://localhost:8080/history?companyId=11111111-1111-1111-1111-111111111111>

## La otra empresa no se mezcla

```bash
curl -s -X POST localhost:8080/api/v1/notifications/birthday \
  -H 'Content-Type: application/json' \
  -d '{"recipientId":"bbbbbbbb-0000-0000-0000-000000000001","celebrationDate":"2026-12-02"}'

curl -s "localhost:8080/api/v1/notifications?companyId=11111111-1111-1111-1111-111111111111"
curl -s "localhost:8080/api/v1/notifications?companyId=22222222-2222-2222-2222-222222222222"
```

Lucía está solo en la segunda respuesta. En la pantalla, cambiar la empresa en el
selector deja de mostrar a Camila.

## El proveedor se cae

Los ensayos de fallo los hago con Matías
(`aaaaaaaa-0000-0000-0000-000000000002`), que todavía no usó el cupo de hoy. Cada
fecha distinta es un hecho nuevo. En <http://localhost:8080/outbox>, encolar el fallo
y después disparar el envío.

| Botón | Qué mostrar |
|---|---|
| Transitorio | La fila pasa a `FAILED`, `attempts` sube y el siguiente ciclo la manda. |
| Permanente | La fila pasa a `DISCARDED` con el error, y no se reintenta. |
| Límite de tasa | Igual que el transitorio, esperando el `Retry-After` (30 segundos en el falso). |

El mismo encolado, una vez por envío:

```bash
curl -s -o /dev/null -w '%{http_code}\n' -X POST localhost:8080/outbox/failures \
  -d 'kind=TRANSIENT'
```

`kind` también acepta `PERMANENT` y `RATE_LIMITED`.

Cinco fallos transitorios seguidos abren el circuito (`failure-threshold: 5`,
cooldown de 30 segundos). Para verlo sin esperar cinco reintentos de la misma fila,
bajo el umbral a 2 y arranco de una base vacía, porque el cupo sobrevive al reinicio
del proceso:

```bash
docker compose down -v && docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local \
  -Dspring-boot.run.arguments="--notifications.worker.poll-interval=2s --notifications.circuit-breaker.failure-threshold=2"
```

Encolo dos fallos y mando tres cumpleaños de Matías, con fechas distintas, antes de
que el worker tome el lote:

```bash
curl -s -o /dev/null -X POST localhost:8080/outbox/failures -d 'kind=TRANSIENT'
curl -s -o /dev/null -X POST localhost:8080/outbox/failures -d 'kind=TRANSIENT'

for day in 2026-03-01 2026-03-02 2026-03-03; do
  curl -s -X POST localhost:8080/api/v1/notifications/birthday \
    -H 'Content-Type: application/json' \
    -d "{\"recipientId\":\"aaaaaaaa-0000-0000-0000-000000000002\",\"celebrationDate\":\"$day\"}"
  echo
done
```

Los dos primeros quedan `FAILED` con un intento. El tercero sigue `PENDING`, con
cero intentos, mientras dura el cooldown. A los 30 segundos el worker retoma y, como
ya no hay fallos encolados, los manda. Los tres POST tienen que entrar en el mismo
ciclo: con el sondeo a 2 segundos, pegar el bloque de una vez.

## Bajar el cupo a uno

El cupo es por persona y por día local de la empresa, y queda en la base: reiniciar
la aplicación no lo pone en cero. El valor de producción es 3
(`notifications.daily-quota-per-recipient`). Esta escena usa a Matías en una base
vacía, para no heredar los envíos anteriores.

```bash
docker compose down -v && docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local \
  -Dspring-boot.run.arguments="--notifications.worker.poll-interval=2s --notifications.daily-quota-per-recipient=1"
```

```bash
curl -s -X POST localhost:8080/api/v1/notifications/birthday \
  -H 'Content-Type: application/json' \
  -d '{"recipientId":"aaaaaaaa-0000-0000-0000-000000000002","celebrationDate":"2026-07-15"}'

curl -s -X POST localhost:8080/api/v1/notifications/birthday \
  -H 'Content-Type: application/json' \
  -d '{"recipientId":"aaaaaaaa-0000-0000-0000-000000000002","celebrationDate":"2026-07-16"}'
```

El segundo queda `SUPPRESSED` con `"suppressionReason":"daily_quota"`. Hace falta
otra fecha: el mismo día de celebración es el caso de idempotencia, no el de cupo.
El bypass de una notificación crítica no está en esta API de demo, porque el
cumpleaños es normal. El test que lo fija es
`allowsCriticalNotificationsEvenWhenTheDailyQuotaIsExhausted`.

## Apagar el email

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local \
  -Dspring-boot.run.arguments="--notifications.enabled-channels.EMAIL=false"
```

Un cumpleaños con una fecha nueva responde `200` y `"outcomes":[]`. No hay fila
nueva: no había canal por el cual registrar el intento.

## Si piden extenderlo en vivo

- Una notificación nueva es una definición y el contenido de su correo. Si falta el
  contenido, la aplicación no arranca.
- Slack sería otro canal, su renderer y una línea en `notifications.routes`. Las
  definiciones no se tocan.
- SendGrid real: `notifications.email.provider=sendgrid` y la variable
  `SENDGRID_API_KEY`. La bandeja local deja de tener correos, porque ya no los guarda
  el proceso.
