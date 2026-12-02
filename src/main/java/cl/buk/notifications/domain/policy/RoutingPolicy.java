package cl.buk.notifications.domain.policy;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decide por qué canales sale una notificación a partir de su categoría y su urgencia.
 * Un canal apagado en la configuración deja de salir, aunque la ruta lo nombre.
 */
public final class RoutingPolicy {

    private static final String REQUIRED = "routing needs its routes and the enabled channels";

    private final Map<Route, List<Channel>> routes;
    private final Set<Channel> enabledChannels;

    public RoutingPolicy(
            Map<NotificationCategory, Map<Urgency, List<Channel>>> routes,
            Set<Channel> enabledChannels) {
        if (routes == null || enabledChannels == null) {
            throw new IllegalArgumentException(REQUIRED);
        }
        Map<Route, List<Channel>> indexed = new HashMap<>();
        routes.forEach((category, byUrgency) -> byUrgency.forEach((urgency, channels) ->
                indexed.put(new Route(category, urgency), List.copyOf(channels))));
        this.routes = Map.copyOf(indexed);
        this.enabledChannels = Set.copyOf(enabledChannels);
    }

    public List<Channel> channelsFor(NotificationCategory category, Urgency urgency) {
        return routes.getOrDefault(new Route(category, urgency), List.of()).stream()
                .filter(enabledChannels::contains)
                .distinct()
                .toList();
    }

    private record Route(NotificationCategory category, Urgency urgency) {
    }
}
