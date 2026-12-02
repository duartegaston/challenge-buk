package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.NotificationsApplication;
import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationDefinition;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.MissingChannelRendererException;
import cl.buk.notifications.domain.policy.RoutingPolicy;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogStartupValidatorTest extends PostgresIntegrationTest {

    @Autowired
    private RoutingPolicy routing;

    @Autowired
    private List<NotificationDefinition> definitions;

    @Test
    @DisplayName("la aplicación arranca cuando cada canal ruteado tiene renderer")
    void startsWhenEveryRoutedChannelHasARenderer() {
        assertThat(definitions).anyMatch(definition -> definition.code().equals(BirthNotification.CODE));
        assertThat(routing.channelsFor(NotificationCategory.CELEBRATION, Urgency.NORMAL))
                .containsExactly(Channel.EMAIL);
    }

    @Test
    @DisplayName("un canal ruteado sin renderer impide arrancar y dice qué código y qué canal faltan")
    void doesNotStartWhenARoutedChannelHasNoRenderer() {
        SpringApplication application = new SpringApplication(NotificationsApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        application.setAdditionalProfiles("missing-renderer");

        assertThatThrownBy(() -> application.run(
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword()))
                .isInstanceOf(MissingChannelRendererException.class)
                .hasMessageContaining(MissingRendererConfiguration.CODE.value())
                .hasMessageContaining(Channel.EMAIL.name());
    }
}
