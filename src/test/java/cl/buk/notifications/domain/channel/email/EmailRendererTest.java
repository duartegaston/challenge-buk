package cl.buk.notifications.domain.channel.email;

import cl.buk.notifications.domain.catalog.AbstractNotification;
import cl.buk.notifications.domain.catalog.DeduplicationKey;
import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.channel.MissingChannelRendererException;
import cl.buk.notifications.domain.channel.RenderedMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailRendererTest {

    private static final NotificationCode BIRTHDAY = NotificationCode.of("employee.birthday");
    private static final String SUBJECT = "Feliz cumpleaños";
    private static final String BODY = "Hola Camila";

    private final Recipient camila = new Recipient(
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001")),
            UUID.fromString("11111111-1111-1111-1111-111111111111"),
            "Camila Rojas",
            "camila.rojas@example.com",
            ZoneId.of("America/Santiago"));

    @Test
    @DisplayName("el correo sale por el renderer de contenido registrado para ese código")
    void rendersTheEmailFromTheContentRegisteredForTheCode() {
        EmailRenderer emails = new EmailRenderer(new EmailContentRegistry(List.of(birthdayContent())));

        RenderedMessage message = emails.render(new Birthday(), new EmptyPayload(), camila);

        assertThat(emails.channel()).isEqualTo(Channel.EMAIL);
        assertThat(emails.supports(BIRTHDAY)).isTrue();
        assertThat(message).isEqualTo(new RenderedMessage(Channel.EMAIL, SUBJECT, BODY));
    }

    @Test
    @DisplayName("sin contenido para el código no hay correo que renderizar")
    void rejectsANotificationWithoutEmailContent() {
        EmailRenderer emails = new EmailRenderer(new EmailContentRegistry(List.of()));

        assertThat(emails.supports(BIRTHDAY)).isFalse();
        assertThatThrownBy(() -> emails.render(new Birthday(), new EmptyPayload(), camila))
                .isInstanceOf(MissingChannelRendererException.class)
                .hasMessageContaining(BIRTHDAY.value())
                .hasMessageContaining(Channel.EMAIL.name());
    }

    private static EmailContentRenderer birthdayContent() {
        return new EmailContentRenderer() {
            @Override
            public NotificationCode notificationCode() {
                return BIRTHDAY;
            }

            @Override
            public EmailContent render(NotificationPayload payload, Recipient recipient) {
                return new EmailContent(SUBJECT, BODY);
            }
        };
    }

    private static final class Birthday extends AbstractNotification<EmptyPayload> {

        @Override
        public NotificationCode code() {
            return BIRTHDAY;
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
        public Class<EmptyPayload> payloadType() {
            return EmptyPayload.class;
        }

        @Override
        public DeduplicationKey deduplicationKey(RecipientId recipient, EmptyPayload payload) {
            return DeduplicationKey.of(code(), recipient, "day");
        }
    }

    private record EmptyPayload() implements NotificationPayload {
    }
}
