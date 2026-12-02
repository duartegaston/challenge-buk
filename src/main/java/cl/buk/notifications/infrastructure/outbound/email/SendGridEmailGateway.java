package cl.buk.notifications.infrastructure.outbound.email;

import cl.buk.notifications.domain.channel.email.EmailMessage;
import cl.buk.notifications.domain.channel.email.GatewayResult;
import cl.buk.notifications.domain.port.EmailGateway;
import cl.buk.notifications.infrastructure.config.NotificationProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

/**
 * Adapter de SendGrid con {@link RestClient}. Un POST no justifica el SDK.
 * El timeout también acota el lock del outbox: el worker llama al proveedor
 * con la fila tomada.
 */
@Component
@ConditionalOnProperty(name = "notifications.email.provider", havingValue = "sendgrid")
public class SendGridEmailGateway implements EmailGateway {

    private static final Logger log = LoggerFactory.getLogger(SendGridEmailGateway.class);

    private static final String MAIL_SEND = "/v3/mail/send";
    private static final String MESSAGE_ID = "X-Message-Id";
    private static final String HTML = "text/html";
    private static final String ACCEPTED_WITHOUT_ID = "sendgrid-accepted";
    private static final String API_KEY_REQUIRED = "sendgrid api key is required";
    private static final String FROM_REQUIRED = "sendgrid from address is required";
    private static final String UNREACHABLE = "sendgrid unreachable";
    private static final int ERROR_BODY_LIMIT = 500;

    private final RestClient client;
    private final ObjectMapper json;
    private final String from;

    @Autowired
    public SendGridEmailGateway(NotificationProperties properties, ObjectMapper json) {
        NotificationProperties.SendGrid sendgrid = properties.email().sendgrid();
        this.client = client(
                sendgrid.baseUrl(), sendgrid.apiKey(), sendgrid.connectTimeout(), sendgrid.readTimeout());
        this.json = json;
        this.from = requireFrom(properties.email().from());
    }

    SendGridEmailGateway(
            String baseUrl,
            String apiKey,
            String from,
            Duration connectTimeout,
            Duration readTimeout,
            ObjectMapper json) {
        this.client = client(baseUrl, apiKey, connectTimeout, readTimeout);
        this.json = json;
        this.from = requireFrom(from);
    }

    @Override
    public GatewayResult send(EmailMessage message) {
        try {
            ResponseEntity<Void> response = client.post()
                    .uri(MAIL_SEND)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload(message))
                    .retrieve()
                    .toBodilessEntity();
            return accepted(response.getHeaders());
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            log.warn("sendgrid rejected the message status={}", status);
            return GatewayResult.failure(
                    errorText(exception.getResponseBodyAsString(), status),
                    status,
                    retryAfter(exception.getResponseHeaders()));
        } catch (ResourceAccessException exception) {
            log.warn("sendgrid could not be reached");
            String detail = exception.getMessage();
            return GatewayResult.failure(
                    detail == null || detail.isBlank() ? UNREACHABLE : detail,
                    GatewayResult.UNCLASSIFIED,
                    null);
        }
    }

    private String payload(EmailMessage message) {
        ObjectNode body = json.createObjectNode();
        body.putArray("personalizations").addObject().putArray("to").addObject().put("email", message.to());
        body.putObject("from").put("email", from);
        body.put("subject", message.subject());
        body.putArray("content").addObject().put("type", HTML).put("value", message.body());
        return body.toString();
    }

    private static GatewayResult accepted(HttpHeaders headers) {
        // Sin X-Message-Id igual quedó aceptado. Reintentar ese 202 duplicaría el correo.
        String messageId = headers.getFirst(MESSAGE_ID);
        if (messageId == null || messageId.isBlank()) {
            return GatewayResult.success(ACCEPTED_WITHOUT_ID);
        }
        return GatewayResult.success(messageId);
    }

    private static RestClient client(String baseUrl, String apiKey, Duration connectTimeout, Duration readTimeout) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException(API_KEY_REQUIRED);
        }
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(connectTimeout);
        requests.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requests)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .build();
    }

    private static String requireFrom(String from) {
        if (from == null || from.isBlank()) {
            throw new IllegalArgumentException(FROM_REQUIRED);
        }
        return from;
    }

    private static String errorText(String body, int status) {
        if (body == null || body.isBlank()) {
            return "sendgrid status " + status;
        }
        String trimmed = body.strip();
        return trimmed.length() <= ERROR_BODY_LIMIT ? trimmed : trimmed.substring(0, ERROR_BODY_LIMIT);
    }

    private static Duration retryAfter(HttpHeaders headers) {
        // SendGrid manda segundos. Una fecha HTTP cae al backoff del worker.
        String value = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            long seconds = Long.parseLong(value.strip());
            return seconds > 0 ? Duration.ofSeconds(seconds) : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
