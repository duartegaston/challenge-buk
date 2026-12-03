package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.NotificationsApplication;
import cl.buk.notifications.application.archive.ArchiveTerminalDeliveries;
import cl.buk.notifications.application.drain.DrainPendingDeliveries;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

class DeliveryWorkerStartupTest extends PostgresIntegrationTest {

    @Test
    @DisplayName("con el worker prendido la aplicación arranca y agenda el drenado")
    void startsWhenTheWorkerIsEnabled() {
        SpringApplication application = new SpringApplication(NotificationsApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);

        try (ConfigurableApplicationContext context = application.run(
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--notifications.worker.enabled=true",
                "--notifications.worker.poll-interval=1s")) {
            assertThat(context.getBean(DrainPendingDeliveries.class)).isNotNull();
            assertThat(context.getBean(DeliveryWorker.class)).isNotNull();
            assertThat(context.getBean(ArchiveTerminalDeliveries.class)).isNotNull();
            assertThat(context.getBean(DeliveryArchiveJob.class)).isNotNull();
        }
    }
}
