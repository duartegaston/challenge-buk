package cl.buk.notifications.infrastructure.inbound.ui;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Lista de empresas para que la pantalla elija el alcance antes de consultar
 * la bitácora. No es una lectura de notificaciones: sin empresa elegida, el
 * historial no se consulta.
 */
@Component
class CompanyLookup {

    private final JdbcTemplate jdbc;

    CompanyLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<CompanyOption> list() {
        return jdbc.query(
                "SELECT id, name FROM company ORDER BY name",
                (rs, row) -> new CompanyOption(rs.getObject("id", UUID.class), rs.getString("name")));
    }

    record CompanyOption(UUID id, String name) {
    }
}
