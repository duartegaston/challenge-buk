package cl.buk.notifications.infrastructure.config;

import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationDefinition;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Urgency;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Solo entra con el perfil del test que prueba el arranque.
 * Una celebración ruteada a email sin contenido de correo.
 */
@Configuration
@Profile("missing-renderer")
class MissingRendererConfiguration {

    static final NotificationCode CODE = NotificationCode.of("survey.reminder");

    @Bean
    NotificationDefinition surveyReminder() {
        return new NotificationDefinition() {
            @Override
            public NotificationCode code() {
                return CODE;
            }

            @Override
            public NotificationCategory category() {
                return NotificationCategory.CELEBRATION;
            }

            @Override
            public Urgency urgency() {
                return Urgency.NORMAL;
            }

            @Override
            public Class<? extends NotificationPayload> payloadType() {
                return EmptyPayload.class;
            }
        };
    }

    private record EmptyPayload() implements NotificationPayload {
    }
}
