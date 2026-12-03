package cl.buk.notifications.infrastructure.outbound.email;

import cl.buk.notifications.NotificationsApplication;
import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.channel.email.GatewayResult;
import cl.buk.notifications.domain.delivery.FailureKind;
import cl.buk.notifications.domain.policy.FailureClassifier;
import cl.buk.notifications.domain.port.EmailGateway;
import cl.buk.notifications.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpHeaders;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SendGridEmailGatewayTest extends PostgresIntegrationTest {

    private static final String API_KEY = "test-key";
    private static final String FROM = "notificaciones@buk.cl";
    private static final EmailMessage BIRTHDAY =
            new EmailMessage("camila.rojas@example.com", "Feliz cumpleaños", "Hola Camila");
    private static final Duration CONNECT_TIMEOUT = Duration.ofMillis(200);
    private static final Duration READ_TIMEOUT = Duration.ofMillis(200);
    private static final int RETRY_AFTER_SECONDS = 2;

    private final FailureClassifier failures = new FailureClassifier();
    private final ObjectMapper json = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("un 202 devuelve el id de SendGrid y manda el correo ya renderizado")
    void returnsTheProviderMessageIdWhenSendGridAcceptsTheMail() throws IOException {
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        server = server(exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("X-Message-Id", "sg-1");
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
        });

        GatewayResult result = gateway().send(BIRTHDAY);

        assertThat(result).isEqualTo(GatewayResult.success("sg-1"));
        assertThat(authorization.get()).isEqualTo("Bearer " + API_KEY);
        assertThat(body.get()).contains("camila.rojas@example.com", "Feliz cumpleaños", FROM);
    }

    @Test
    @DisplayName("un 400 es un fallo permanente")
    void mapsABadRequestToAPermanentFailure() throws IOException {
        server = server(exchange -> respond(exchange, 400, "{\"errors\":[{\"message\":\"invalid mailbox\"}]}", null));

        GatewayResult.Failure failure = (GatewayResult.Failure) gateway().send(BIRTHDAY);

        assertThat(failure.statusCode()).isEqualTo(400);
        assertThat(failure.error()).contains("invalid mailbox");
        assertThat(failures.classify(failure)).isEqualTo(FailureKind.PERMANENT);
    }

    @Test
    @DisplayName("un 429 conserva el Retry-After y se clasifica como rate limit")
    void mapsTooManyRequestsToARateLimitWithRetryAfter() throws IOException {
        server = server(exchange -> respond(exchange, 429, "too many", String.valueOf(RETRY_AFTER_SECONDS)));

        GatewayResult.Failure failure = (GatewayResult.Failure) gateway().send(BIRTHDAY);

        assertThat(failure.statusCode()).isEqualTo(429);
        assertThat(failure.retryAfter()).isEqualTo(Duration.ofSeconds(RETRY_AFTER_SECONDS));
        assertThat(failures.classify(failure)).isEqualTo(FailureKind.RATE_LIMITED);
    }

    @Test
    @DisplayName("un 503 es transitorio")
    void mapsAServerErrorToATransientFailure() throws IOException {
        server = server(exchange -> respond(exchange, 503, "unavailable", null));

        GatewayResult.Failure failure = (GatewayResult.Failure) gateway().send(BIRTHDAY);

        assertThat(failure.statusCode()).isEqualTo(503);
        assertThat(failures.classify(failure)).isEqualTo(FailureKind.TRANSIENT);
    }

    @Test
    @DisplayName("un timeout de lectura es un fallo transitorio sin status")
    void mapsATimeoutToAnUnclassifiedTransientFailure() throws IOException {
        server = server(exchange -> {
            exchange.getRequestBody().readAllBytes();
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
        });

        GatewayResult.Failure failure = (GatewayResult.Failure) gateway().send(BIRTHDAY);

        assertThat(failure.statusCode()).isEqualTo(GatewayResult.UNCLASSIFIED);
        assertThat(failures.classify(failure)).isEqualTo(FailureKind.TRANSIENT);
    }

    @Test
    @DisplayName("con el provider en sendgrid arranca ese adapter y no el falso")
    void registersTheSendGridGatewayWhenThePropertySaysSo() {
        SpringApplication application = new SpringApplication(NotificationsApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);

        try (ConfigurableApplicationContext context = application.run(
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--notifications.worker.enabled=false",
                "--notifications.email.provider=sendgrid",
                "--notifications.email.sendgrid.api-key=" + API_KEY)) {
            assertThat(context.getBean(EmailGateway.class)).isInstanceOf(SendGridEmailGateway.class);
        }
    }

    private SendGridEmailGateway gateway() {
        return new SendGridEmailGateway(
                "http://localhost:" + server.getAddress().getPort(),
                API_KEY,
                FROM,
                CONNECT_TIMEOUT,
                READ_TIMEOUT,
                json);
    }

    private static HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        HttpServer created = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        created.createContext("/v3/mail/send", handler);
        created.start();
        return created;
    }

    private static void respond(
            com.sun.net.httpserver.HttpExchange exchange,
            int status,
            String body,
            String retryAfter) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getRequestBody().readAllBytes();
        if (retryAfter != null) {
            exchange.getResponseHeaders().add(HttpHeaders.RETRY_AFTER, retryAfter);
        }
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
        exchange.close();
    }
}
