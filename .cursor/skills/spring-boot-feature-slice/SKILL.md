---
name: spring-boot-feature-slice
description: Recipes for building vertical slices in this Java 21 / Spring Boot 3.5 project - bean registration by type, typed configuration properties, scheduled workers, startup validation, REST controllers and Thymeleaf views. Use when adding or wiring Spring components, configuration, schedulers, controllers, or when deciding where a new class belongs.
---

# Recetas Spring Boot (Java 21, Boot 3.5.x)

## Registro por tipo, no por `if`

El patrón central del proyecto: Spring inyecta todas las implementaciones y un
registry las indexa. Agregar una notificación o un canal nunca toca un `switch`.

```java
@Component
public class EmailContentRegistry {

    private final Map<NotificationCode, EmailContentRenderer> byCode;

    // Spring inyecta todos los renderers; si hay dos para el mismo código, fallamos acá
    public EmailContentRegistry(List<EmailContentRenderer> renderers) {
        this.byCode = renderers.stream().collect(toMap(
                EmailContentRenderer::notificationCode,
                identity(),
                (a, b) -> { throw new DuplicateRendererException(a.notificationCode()); }));
    }

    public Optional<EmailContentRenderer> find(NotificationCode code) {
        return Optional.ofNullable(byCode.get(code));
    }
}
```

## Validación al arrancar

Fail fast con un listener, no con un chequeo perezoso en el primer envío:

```java
@Component
class CatalogStartupValidator implements ApplicationListener<ApplicationReadyEvent> { ... }
```

Si una notificación ruteada a un canal no tiene renderer, lanzá excepción: la app
no debe levantar. Es la respuesta directa al dolor de los typos del enunciado.

## Configuración tipada

Nunca `@Value` disperso. Un `record` con `@ConfigurationProperties` y validación:

```java
@ConfigurationProperties("notifications")
@Validated
public record NotificationProperties(
        @NotNull Map<Channel, Boolean> enabledChannels,
        @Positive int dailyQuotaPerRecipient,
        @NotNull Worker worker) {

    public record Worker(@Positive int batchSize, @Positive Duration pollInterval, @Positive int maxAttempts) {}
}
```

Habilitado con `@EnableConfigurationProperties` en una clase de configuración, no
con `@Component` sobre el record.

## Worker

`@Scheduled(fixedDelayString = "${notifications.worker.poll-interval}")` y
`@EnableScheduling`. Cada instancia EC2 corre su propio scheduler: la coordinación
la da `FOR UPDATE SKIP LOCKED` en la query, no un lock de aplicación.

El método `@Scheduled` **no** lleva `@Transactional`: abre una transacción por lote
dentro, para que un fallo de SendGrid no revierta el lote entero.

## Gateways intercambiables

Viven en `infrastructure/outbound/email` e implementan el puerto `EmailGateway` de
`domain/port`.

```java
@Component
@ConditionalOnProperty(name = "notifications.email.provider", havingValue = "sendgrid")
class SendGridEmailGateway implements EmailGateway { ... }

@Component
@ConditionalOnProperty(name = "notifications.email.provider", havingValue = "log", matchIfMissing = true)
class LogEmailGateway implements EmailGateway { ... }
```

Por defecto `log`, para que la demo levante sin API key ni red.

Para el adapter real usá `RestClient` (el cliente sincrónico de Spring 6) con
timeouts explícitos; no agregues el SDK de SendGrid solo para un POST.

## Web

- REST en `infrastructure/inbound/api` devolviendo `record` como DTO, nunca entidades JPA.
- Errores con `@RestControllerAdvice` y `ProblemDetail` (RFC 7807), que ya viene en Boot 3.
- Vista de historial en `infrastructure/inbound/ui` con `@Controller` + Thymeleaf, paginada con `Pageable`.
- El controller llama al caso de uso en `application`. No contiene la regla de envío.
