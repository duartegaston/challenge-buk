package cl.buk.notifications.infrastructure.inbound.api;

import cl.buk.notifications.domain.delivery.DeliveryFilter;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class NotificationApiTest extends PostgresIntegrationTest {

    private static final String BIRTHDAY = "/api/v1/notifications/birthday";
    private static final String HISTORY = "/api/v1/notifications";
    private static final String PROBLEM = "application/problem+json";
    private static final String CELEBRATION = "2026-12-02";
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final String LUCIA_EMAIL = "lucia.herrera@example.com";
    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID COMPANY_MEXICO = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID CAMILA_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID IGNACIO_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");
    private static final UUID LUCIA_ID = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");
    private static final UUID UNKNOWN_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000099");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanHistory() {
        jdbc.update("DELETE FROM notification_delivery_archive");
        jdbc.update("DELETE FROM notification_delivery");
        jdbc.update("DELETE FROM notification_daily_counter");
    }

    @Test
    @DisplayName("el cumpleaños queda registrado y un segundo envío no crea otra fila")
    void registersABirthdayAndTreatsTheRetryAsAlreadyRegistered() throws Exception {
        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content(birthday(CAMILA_ID)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.outcomes[0].outcome").value("created"))
                .andExpect(jsonPath("$.outcomes[0].channel").value("EMAIL"))
                .andExpect(jsonPath("$.outcomes[0].status").value("PENDING"))
                .andExpect(jsonPath("$.outcomes[0].id").isNotEmpty());

        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content(birthday(CAMILA_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcomes[0].outcome").value("already_registered"))
                .andExpect(jsonPath("$.outcomes[0].id").doesNotExist());

        mvc.perform(get(HISTORY).param("companyId", COMPANY_CHILE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].notificationCode").value("employee.birthday"))
                .andExpect(jsonPath("$.items[0].recipientEmail").value(CAMILA_EMAIL))
                .andExpect(jsonPath("$.items[0].companyId").value(COMPANY_CHILE.toString()));
    }

    @Test
    @DisplayName("un destinatario desconocido o un cuerpo inválido responden ProblemDetail")
    void reportsUnknownRecipientsAndInvalidBodiesAsProblems() throws Exception {
        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content(birthday(UNKNOWN_ID)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.title").value("Recipient not found"))
                .andExpect(jsonPath("$.detail").value(containsString(UNKNOWN_ID.toString())));

        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.title").value("Invalid request"));
    }

    @Test
    @DisplayName("el historial de una empresa no devuelve filas de otra")
    void doesNotReturnDeliveriesFromAnotherCompany() throws Exception {
        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content(birthday(CAMILA_ID)))
                .andExpect(status().isCreated());
        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content(birthday(LUCIA_ID)))
                .andExpect(status().isCreated());

        mvc.perform(get(HISTORY).param("companyId", COMPANY_CHILE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].recipientEmail").value(CAMILA_EMAIL))
                .andExpect(jsonPath("$.items[0].companyId").value(COMPANY_CHILE.toString()));

        mvc.perform(get(HISTORY).param("companyId", COMPANY_MEXICO.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].recipientEmail").value(LUCIA_EMAIL))
                .andExpect(jsonPath("$.items[0].companyId").value(COMPANY_MEXICO.toString()));
    }

    @Test
    @DisplayName("el historial filtra por destinatario, estado y rango de fechas")
    void filtersHistoryByRecipientStatusAndDateRange() throws Exception {
        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content(birthday(CAMILA_ID)))
                .andExpect(status().isCreated());
        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content(birthday(IGNACIO_ID)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.outcomes[0].status").value("SUPPRESSED"))
                .andExpect(jsonPath("$.outcomes[0].suppressionReason").value("missing_email"));

        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("recipientId", CAMILA_ID.toString()))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].status").value("PENDING"));

        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("status", "SUPPRESSED"))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].recipientId").value(IGNACIO_ID.toString()))
                .andExpect(jsonPath("$.items[0].suppressionReason").value("missing_email"));

        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("from", "2020-01-01T00:00:00Z")
                        .param("to", "2020-01-02T00:00:00Z"))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    @DisplayName("sin empresa o con una página inválida la consulta se rechaza")
    void rejectsAHistoryQueryWithoutACompanyOrWithAnInvalidPage() throws Exception {
        mvc.perform(get(HISTORY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.title").value("Invalid request"));

        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("size", String.valueOf(DeliveryFilter.MAX_PAGE_SIZE + 1)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.detail").value(containsString("page size")));
    }

    @Test
    @DisplayName("un envío descartado muestra el error del proveedor")
    void showsWhyADiscardedDeliveryWasNotSent() throws Exception {
        mvc.perform(post(BIRTHDAY).contentType(MediaType.APPLICATION_JSON).content(birthday(CAMILA_ID)))
                .andExpect(status().isCreated());
        jdbc.update(
                "UPDATE notification_delivery SET status = 'DISCARDED', last_error = ? WHERE recipient_id = ?",
                "invalid mailbox",
                CAMILA_ID);

        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("status", "DISCARDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("DISCARDED"))
                .andExpect(jsonPath("$.items[0].lastError").value("invalid mailbox"))
                .andExpect(jsonPath("$.items[0].suppressionReason").value(nullValue()));
    }

    private static String birthday(UUID recipientId) {
        return "{\"recipientId\":\"" + recipientId + "\",\"celebrationDate\":\"" + CELEBRATION + "\"}";
    }
}
