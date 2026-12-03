package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.application.archive.ArchiveTerminalDeliveries;
import cl.buk.notifications.application.drain.DrainPendingDeliveries;
import cl.buk.notifications.domain.catalog.NotificationDefinition;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.ChannelRenderer;
import cl.buk.notifications.domain.channel.email.EmailContentRegistry;
import cl.buk.notifications.domain.channel.email.EmailContentRenderer;
import cl.buk.notifications.domain.channel.email.EmailRenderer;
import cl.buk.notifications.domain.policy.AntiSpamPolicy;
import cl.buk.notifications.domain.policy.DeliveryCircuitBreaker;
import cl.buk.notifications.domain.policy.FailureClassifier;
import cl.buk.notifications.domain.policy.RetryPolicy;
import cl.buk.notifications.domain.policy.RoutingPolicy;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.domain.port.EmailGateway;
import cl.buk.notifications.domain.port.RecipientResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
@EnableScheduling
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
    AntiSpamPolicy antiSpamPolicy(NotificationProperties properties) {
        return new AntiSpamPolicy(properties.dailyQuotaPerRecipient());
    }

    @Bean
    RoutingPolicy routingPolicy(NotificationProperties properties) {
        Set<Channel> enabled = properties.enabledChannels().entrySet().stream()
                .filter(entry -> Boolean.TRUE.equals(entry.getValue()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
        return new RoutingPolicy(properties.routes(), enabled);
    }

    @Bean
    FailureClassifier failureClassifier() {
        return new FailureClassifier();
    }

    @Bean
    RetryPolicy retryPolicy(NotificationProperties properties) {
        NotificationProperties.Retry retry = properties.retry();
        return new RetryPolicy(
                retry.initialDelay(),
                retry.maxDelay(),
                retry.jitter(),
                properties.worker().maxAttempts(),
                new Random());
    }

    @Bean
    DeliveryCircuitBreaker deliveryCircuitBreaker(NotificationProperties properties) {
        NotificationProperties.CircuitBreaker breaker = properties.circuitBreaker();
        return new DeliveryCircuitBreaker(breaker.failureThreshold(), breaker.cooldown());
    }

    @Bean
    DrainPendingDeliveries drainPendingDeliveries(
            DeliveryRepository deliveries,
            RecipientResolver recipients,
            List<NotificationDefinition> definitions,
            List<ChannelRenderer> renderers,
            EmailGateway gateway,
            FailureClassifier failures,
            RetryPolicy retries,
            DeliveryCircuitBreaker breaker,
            ObjectMapper json,
            Clock clock,
            NotificationProperties properties) {
        return new DrainPendingDeliveries(
                deliveries,
                recipients,
                definitions,
                renderers,
                gateway,
                failures,
                retries,
                breaker,
                json,
                clock,
                properties.worker().batchSize());
    }

    @Bean
    ArchiveTerminalDeliveries archiveTerminalDeliveries(
            DeliveryRepository deliveries, Clock clock, NotificationProperties properties) {
        NotificationProperties.Archive archive = properties.archive();
        return new ArchiveTerminalDeliveries(deliveries, clock, archive.retention(), archive.batchSize());
    }
}
