---
name: tdd-java
description: TDD workflow and test recipes for this project - JUnit 5 with AssertJ, fixed Clock for deterministic time, fake gateways instead of mocks, concurrency tests for SKIP LOCKED, integration tests against local Postgres without Docker, and JaCoCo thresholds. Use when writing, fixing, or reviewing tests.
---

# TDD en este proyecto

## Ciclo

1. Escribí el test que describe la regla y verificá que **falla por la razón correcta**.
2. Implementá lo mínimo.
3. Refactorizá con el test en verde.

Si no sabés qué test escribir, está mal entendido el requisito: volvé al enunciado.

## Tiempo determinista

El cupo diario y el backoff dependen del reloj. El dominio recibe un `Clock`:

```java
private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
```

Nunca `Instant.now()` dentro de un test de dominio: hace el test frágil y obliga
a tolerancias.

## Fakes antes que mocks

Para puertos con comportamiento (gateway, repositorio en memoria) un fake es más
legible y detecta más que un mock:

```java
final class InMemoryEmailGateway implements EmailGateway {
    private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();
    private boolean failNext;

    @Override public GatewayResult send(EmailMessage m) {
        if (failNext) { failNext = false; return GatewayResult.failure("provider down"); }
        sent.add(m);
        return GatewayResult.success("msg-" + sent.size());
    }
}
```

Mockito queda para verificar interacciones puntuales ("no se llamó al gateway").

## Test de concurrencia del worker

Es el test que prueba la decisión de diseño más importante, así que tiene que existir:

```java
// Dos workers simultáneos sobre el mismo lote: cada delivery se entrega una sola vez
var latch = new CountDownLatch(1);
var pool = Executors.newFixedThreadPool(2);
List<Future<Integer>> results = pool.invokeAll(List.of(
        () -> { latch.await(); return worker.drainOnce(); },
        () -> { latch.await(); return worker.drainOnce(); }));
latch.countDown();
assertThat(results.stream().mapToInt(this::get).sum()).isEqualTo(pendingCount);
assertThat(gateway.sentMessages()).hasSize(pendingCount);
```

Requiere Postgres real: `SKIP LOCKED` no existe en H2.

## Integración con Testcontainers

Un contenedor por clase base reutilizado por todos los tests de integración, con
Flyway corriendo las mismas migraciones que producción:

```java
@SpringBootTest
@Testcontainers
abstract class PostgresIntegrationTest {

    // Estático y compartido: levantar un contenedor por test multiplica el tiempo del build
    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
}
```

`@ServiceConnection` (Boot 3.1+) configura el datasource solo; no hace falta
`@DynamicPropertySource`.

## Cobertura

JaCoCo con umbral de línea del 80% sobre `catalog`, `dispatch`, `channel` y `worker`,
atado a `verify`. El porcentaje es un piso, no el objetivo: el objetivo es que los
casos borde de `.cursor/rules/testing-tdd.mdc` estén cubiertos.
