package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.domain.catalog.NotificationDefinition;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.ChannelRenderer;
import cl.buk.notifications.domain.channel.MissingChannelRendererException;
import cl.buk.notifications.domain.policy.RoutingPolicy;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Si una notificación ruteada no tiene renderer, no arrancamos.
 * El typo del nombre se ve en el deploy, no cuando el correo ya no salió.
 */
@Component
class CatalogStartupValidator implements ApplicationListener<ApplicationReadyEvent> {

    private final List<NotificationDefinition> definitions;
    private final List<ChannelRenderer> renderers;
    private final RoutingPolicy routing;

    CatalogStartupValidator(
            List<NotificationDefinition> definitions,
            List<ChannelRenderer> renderers,
            RoutingPolicy routing) {
        this.definitions = definitions;
        this.renderers = renderers;
        this.routing = routing;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        for (NotificationDefinition definition : definitions) {
            for (Channel channel : routing.channelsFor(definition.category(), definition.urgency())) {
                boolean supported = renderers.stream()
                        .anyMatch(renderer -> renderer.channel() == channel && renderer.supports(definition.code()));
                if (!supported) {
                    throw new MissingChannelRendererException(definition.code(), channel);
                }
            }
        }
    }
}
