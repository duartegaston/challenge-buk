package cl.buk.notifications.infrastructure.outbound.email;

import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.NotificationPayload;
import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.catalog.birthday.BirthdayPayload;
import cl.buk.notifications.domain.channel.email.EmailContent;
import cl.buk.notifications.domain.channel.email.EmailContentRenderer;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import java.util.Locale;

/**
 * Correo de cumpleaños. El texto vive en la plantilla; acá solo se elige
 * cuál y con qué datos, para que cambiar el copy no toque la definición.
 */
@Component
class BirthdayEmailContent implements EmailContentRenderer {

    private static final String SUBJECT = "Feliz cumpleaños";
    private static final String TEMPLATE = "email/birthday";

    private final ITemplateEngine templates;

    BirthdayEmailContent(ITemplateEngine templates) {
        this.templates = templates;
    }

    @Override
    public NotificationCode notificationCode() {
        return BirthNotification.CODE;
    }

    @Override
    public EmailContent render(NotificationPayload payload, Recipient recipient) {
        BirthdayPayload birthday = new BirthNotification().requirePayload(payload);
        Context context = new Context(Locale.forLanguageTag("es"));
        context.setVariable("name", recipient.fullName());
        context.setVariable("celebrationDate", birthday.celebrationDate());
        return new EmailContent(SUBJECT, templates.process(TEMPLATE, context));
    }
}
