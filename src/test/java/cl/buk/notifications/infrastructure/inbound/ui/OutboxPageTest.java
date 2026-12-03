package cl.buk.notifications.infrastructure.inbound.ui;

import cl.buk.notifications.application.drain.DrainPendingDeliveries;
import cl.buk.notifications.infrastructure.outbound.email.FakeEmailGateway;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class OutboxPageTest extends PostgresIntegrationTest {

    private static final String BIRTHDAY = "/api/v1/notifications/birthday";
    private static final String OUTBOX = "/outbox";
    private static final String FAILURES = "/outbox/failures";
    private static final String CELEBRATION = "2026-12-02";
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final String MATIAS_EMAIL = "matias.fuentes@example.com";
    private static final String SUBJECT = "Feliz cumpleaños";
    private static final String PROVIDER_DOWN = "provider down";
    private static final UUID CAMILA_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID MATIAS_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DrainPendingDeliveries drain;

    @Autowired
    private FakeEmailGateway gateway;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM notification_delivery");
        jdbc.update("DELETE FROM notification_daily_counter");
        gateway.clear();
    }

    @Test
    @DisplayName("la bandeja muestra el correo que salió y el fallo inyectado se consume en el siguiente envío")
    void showsTheRenderedEmailAndConsumesAnInjectedFailure() throws Exception {
        register(CAMILA_ID);
        drain.drainOnce();

        mvc.perform(get(OUTBOX))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString(CAMILA_EMAIL)))
                .andExpect(content().string(containsString(SUBJECT)))
                .andExpect(content().string(containsString("Camila Rojas")));

        mvc.perform(post(FAILURES).param("kind", "TRANSIENT"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(OUTBOX));

        mvc.perform(get(OUTBOX))
                .andExpect(content().string(containsString(PROVIDER_DOWN)));

        register(MATIAS_ID);
        drain.drainOnce();

        mvc.perform(get(OUTBOX))
                .andExpect(content().string(containsString(CAMILA_EMAIL)))
                .andExpect(content().string(not(containsString(MATIAS_EMAIL))))
                .andExpect(content().string(not(containsString(PROVIDER_DOWN))));

        String status = jdbc.queryForObject(
                "SELECT status FROM notification_delivery WHERE recipient_id = ?",
                String.class,
                MATIAS_ID);
        assertThat(status).isEqualTo("FAILED");
    }

    private void register(UUID recipientId) throws Exception {
        mvc.perform(post(BIRTHDAY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(birthday(recipientId)))
                .andExpect(status().isCreated());
    }

    private static String birthday(UUID recipientId) {
        return "{\"recipientId\":\"" + recipientId + "\",\"celebrationDate\":\"" + CELEBRATION + "\"}";
    }
}
