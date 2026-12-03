package cl.buk.notifications.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base de los tests que necesitan Postgres real: SKIP LOCKED, indices unicos y
 * upserts atomicos no se pueden verificar contra una base en memoria.
 * El worker queda apagado: un poll se llevaría filas que otro test dejó pendientes.
 * El archivado también: los tests de drenado dejan terminales con fecha vieja
 * y el job se las llevaría antes de la aserción.
 */
@SpringBootTest(properties = {
        "notifications.worker.enabled=false",
        "notifications.archive.enabled=false"
})
public abstract class PostgresIntegrationTest {

    // Un solo contenedor para toda la JVM. @Container lo frenaba al cerrar la
    // primera clase y la siguiente reutilizaba el contexto de Spring contra un
    // puerto que ya no escuchaba.
    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }
}
