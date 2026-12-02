package cl.buk.notifications.domain.policy;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RoutingPolicyTest {

    private static final Map<NotificationCategory, Map<Urgency, List<Channel>>> CELEBRATIONS_BY_EMAIL =
            Map.of(NotificationCategory.CELEBRATION, Map.of(Urgency.NORMAL, List.of(Channel.EMAIL, Channel.EMAIL)));

    @Test
    @DisplayName("una celebración normal sale por email cuando el canal está habilitado")
    void routesAnEnabledChannelForTheCategoryAndUrgency() {
        RoutingPolicy routing = new RoutingPolicy(CELEBRATIONS_BY_EMAIL, Set.of(Channel.EMAIL));

        assertThat(routing.channelsFor(NotificationCategory.CELEBRATION, Urgency.NORMAL))
                .containsExactly(Channel.EMAIL);
    }

    @Test
    @DisplayName("apagar el email lo saca de la ruta, aunque la categoría lo nombre")
    void dropsAChannelThatIsTurnedOff() {
        RoutingPolicy routing = new RoutingPolicy(CELEBRATIONS_BY_EMAIL, Set.of());

        assertThat(routing.channelsFor(NotificationCategory.CELEBRATION, Urgency.NORMAL)).isEmpty();
    }

    @Test
    @DisplayName("una categoría sin ruta no elige canal")
    void routesNothingWhenTheCategoryHasNoRoute() {
        RoutingPolicy routing = new RoutingPolicy(Map.of(), Set.of(Channel.EMAIL));

        assertThat(routing.channelsFor(NotificationCategory.CELEBRATION, Urgency.CRITICAL)).isEmpty();
    }
}
