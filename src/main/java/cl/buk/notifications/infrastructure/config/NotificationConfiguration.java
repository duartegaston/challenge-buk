package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.email.EmailContentRegistry;
import cl.buk.notifications.domain.channel.email.EmailContentRenderer;
import cl.buk.notifications.domain.channel.email.EmailRenderer;
import cl.buk.notifications.domain.policy.RoutingPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
@EnableConfigurationProperties(NotificationProperties.class)
class NotificationConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    BirthNotification birthNotification() {
        return new BirthNotification();
    }

    @Bean
    EmailContentRegistry emailContentRegistry(List<EmailContentRenderer> renderers) {
        return new EmailContentRegistry(renderers);
    }

    @Bean
    EmailRenderer emailRenderer(EmailContentRegistry contents) {
        return new EmailRenderer(contents);
    }

    @Bean
    RoutingPolicy routingPolicy(NotificationProperties properties) {
        Set<Channel> enabled = properties.enabledChannels().entrySet().stream()
                .filter(entry -> Boolean.TRUE.equals(entry.getValue()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
        return new RoutingPolicy(properties.routes(), enabled);
    }
}
