package cl.buk.notifications.infrastructure.persistence;

import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BaselineSchemaTest extends PostgresIntegrationTest {

    private static final UUID DEMO_COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String CHILE_TIME_ZONE = "America/Santiago";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("la empresa de demo trae la zona horaria con la que se corta el cupo diario")
    void seedsCompaniesWithTheirOwnTimeZone() {
        String zone = jdbc.queryForObject(
                "SELECT time_zone FROM company WHERE id = ?", String.class, DEMO_COMPANY_CHILE);

        assertThat(zone).isEqualTo(CHILE_TIME_ZONE);
    }

    @Test
    @DisplayName("los empleados quedan siempre asociados a una empresa")
    void seedsEmployeesScopedToACompany() {
        Integer employees = jdbc.queryForObject(
                "SELECT count(*) FROM employee WHERE company_id = ?", Integer.class, DEMO_COMPANY_CHILE);

        assertThat(employees).isEqualTo(3);
    }

    @Test
    @DisplayName("se puede cargar un empleado sin email: la central tiene que poder registrar ese caso")
    void allowsEmployeesWithoutEmail() {
        Integer withoutEmail = jdbc.queryForObject(
                "SELECT count(*) FROM employee WHERE email IS NULL", Integer.class);

        assertThat(withoutEmail).isEqualTo(1);
    }
}
