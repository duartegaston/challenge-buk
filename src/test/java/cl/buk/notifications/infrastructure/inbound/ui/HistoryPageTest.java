package cl.buk.notifications.infrastructure.inbound.ui;

import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class HistoryPageTest extends PostgresIntegrationTest {

    private static final String BIRTHDAY = "/api/v1/notifications/birthday";
    private static final String HISTORY = "/history";
    private static final String CELEBRATION = "2026-12-02";
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final String LUCIA_EMAIL = "lucia.herrera@example.com";
    private static final String BIRTHDAY_CODE = "employee.birthday";
    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID COMPANY_MEXICO = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID CAMILA_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID IGNACIO_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");
    private static final UUID LUCIA_ID = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");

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
    @DisplayName("el historial de una empresa no muestra filas de otra y aplica los filtros")
    void showsOnlyTheSelectedCompanyAndAppliesTheFilters() throws Exception {
        register(CAMILA_ID);
        register(IGNACIO_ID);
        register(LUCIA_ID);

        mvc.perform(get(HISTORY).param("companyId", COMPANY_CHILE.toString()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString(CAMILA_EMAIL)))
                .andExpect(content().string(containsString(IGNACIO_ID.toString())))
                .andExpect(content().string(not(containsString(LUCIA_EMAIL))));

        mvc.perform(get(HISTORY).param("companyId", COMPANY_MEXICO.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(LUCIA_EMAIL)))
                .andExpect(content().string(not(containsString(CAMILA_EMAIL))));

        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("recipientId", CAMILA_ID.toString())
                        .param("code", BIRTHDAY_CODE)
                        .param("channel", "EMAIL")
                        .param("status", "PENDING"))
                .andExpect(content().string(containsString(CAMILA_EMAIL)))
                .andExpect(content().string(not(containsString(IGNACIO_ID.toString()))));

        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("status", "SUPPRESSED"))
                .andExpect(content().string(containsString("missing_email")))
                .andExpect(content().string(containsString(IGNACIO_ID.toString())))
                .andExpect(content().string(not(containsString(CAMILA_EMAIL))));

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("from", "2020-01-01")
                        .param("to", "2020-01-02"))
                .andExpect(content().string(not(containsString(CAMILA_EMAIL))))
                .andExpect(content().string(not(containsString(IGNACIO_ID.toString()))));

        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString()))
                .andExpect(content().string(containsString(CAMILA_EMAIL)))
                .andExpect(content().string(containsString(IGNACIO_ID.toString())));

        jdbc.update(
                "UPDATE notification_delivery SET status = 'DISCARDED', last_error = ? WHERE recipient_id = ?",
                "invalid mailbox",
                CAMILA_ID);
        mvc.perform(get(HISTORY)
                        .param("companyId", COMPANY_CHILE.toString())
                        .param("status", "DISCARDED"))
                .andExpect(content().string(containsString("invalid mailbox")))
                .andExpect(content().string(containsString(CAMILA_EMAIL)))
                .andExpect(content().string(not(containsString(IGNACIO_ID.toString()))));
    }

    @Test
    @DisplayName("sin empresa no se lista ninguna notificación")
    void doesNotListDeliveriesWhenNoCompanyIsSelected() throws Exception {
        register(CAMILA_ID);
        register(LUCIA_ID);

        mvc.perform(get(HISTORY))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Buk Demo Chile")))
                .andExpect(content().string(containsString("Buk Demo Mexico")))
                .andExpect(content().string(not(containsString(CAMILA_EMAIL))))
                .andExpect(content().string(not(containsString(LUCIA_EMAIL))));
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
