package cl.buk.notifications.infrastructure.outbound.email;

import cl.buk.notifications.domain.catalog.Recipient;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.catalog.birthday.BirthdayPayload;
import cl.buk.notifications.domain.channel.email.EmailContent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BirthdayEmailContentTest {

    private static final LocalDate CELEBRATION = LocalDate.parse("2026-12-02");
    private static final String CAMILA = "Camila Rojas";

    private final BirthdayEmailContent content = new BirthdayEmailContent(templates());

    @Test
    @DisplayName("el correo de cumpleaños lleva el asunto y el cuerpo con el nombre y el día")
    void rendersTheBirthdaySubjectAndBody() {
        EmailContent email = content.render(new BirthdayPayload(CELEBRATION), camila());

        assertThat(content.notificationCode()).isEqualTo(BirthNotification.CODE);
        assertThat(email.subject()).isEqualTo("Feliz cumpleaños");
        assertThat(email.body()).contains(CAMILA, CELEBRATION.toString());
    }

    private static Recipient camila() {
        return new Recipient(
                RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001")),
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                CAMILA,
                "camila.rojas@example.com",
                ZoneId.of("America/Santiago"));
    }

    private static SpringTemplateEngine templates() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }
}
