package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;
import java.util.Map;

@Validated
@ConfigurationProperties(prefix = "notifications")
public record NotificationProperties(
        @NotNull Map<Channel, Boolean> enabledChannels,
        @NotEmpty Map<NotificationCategory, Map<Urgency, List<Channel>>> routes) {
}
