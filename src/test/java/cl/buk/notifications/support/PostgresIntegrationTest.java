package cl.buk.notifications.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Base de los tests que necesitan Postgres real: SKIP LOCKED, indices unicos y
 * upserts atomicos no se pueden verificar contra una base en memoria.
 */
@Testcontainers
@SpringBootTest
public abstract class PostgresIntegrationTest {

    // Estatico y compartido por todas las subclases: un contenedor por test
    // multiplicaria el tiempo del build sin aportar aislamiento real
    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
}
