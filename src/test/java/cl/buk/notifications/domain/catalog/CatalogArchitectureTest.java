package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CatalogArchitectureTest {

    // domain no conoce frameworks ni a las capas de afuera. catalog tampoco conoce el canal:
    // agregar un canal no toca la definición.
    private static final List<String> DOMAIN_FORBIDDEN = List.of(
            "org.springframework",
            "jakarta.persistence",
            "javax.persistence",
            "org.hibernate",
            "cl.buk.notifications.application",
            "cl.buk.notifications.infrastructure");

    private static final List<String> CATALOG_FORBIDDEN = List.of(
            "cl.buk.notifications.domain.channel");

    @Test
    @DisplayName("un import de Spring, JPA, application, infrastructure o channel es una dependencia prohibida")
    void flagsFrameworkAndOuterLayerImports() {
        assertThat(violations("import org.springframework.stereotype.Component;", DOMAIN_FORBIDDEN))
                .contains("org.springframework");
        assertThat(violations("import jakarta.persistence.Entity;", DOMAIN_FORBIDDEN))
                .contains("jakarta.persistence");
        assertThat(violations("import javax.persistence.Id;", DOMAIN_FORBIDDEN))
                .contains("javax.persistence");
        assertThat(violations("import org.hibernate.annotations.Type;", DOMAIN_FORBIDDEN))
                .contains("org.hibernate");
        assertThat(violations("import cl.buk.notifications.application.send.SendNotification;", DOMAIN_FORBIDDEN))
                .contains("cl.buk.notifications.application");
        assertThat(violations("import cl.buk.notifications.infrastructure.outbound.persistence.DeliveryEntity;", DOMAIN_FORBIDDEN))
                .contains("cl.buk.notifications.infrastructure");
        assertThat(violations("import cl.buk.notifications.domain.channel.Channel;", CATALOG_FORBIDDEN))
                .contains("cl.buk.notifications.domain.channel");
    }

    @Test
    @DisplayName("mencionar la regla en un comentario no cuenta como dependencia")
    void ignoresForbiddenNamesInsideComments() {
        String source = """
                // org.springframework no entra en este paquete
                /* jakarta.persistence tampoco */
                record Example() {}
                """;

        assertThat(violations(source, DOMAIN_FORBIDDEN)).isEmpty();
        assertThat(violations(source, CATALOG_FORBIDDEN)).isEmpty();
    }

    @Test
    @DisplayName("domain no depende de Spring, JPA, application ni infrastructure, y catalog no depende del canal")
    void domainDoesNotDependOnFrameworksOrOuterLayers() throws IOException {
        Path domain = Path.of("src/main/java/cl/buk/notifications/domain");
        Path catalog = domain.resolve("catalog");
        assertThat(domain).isDirectory();
        assertThat(catalog).isDirectory();

        List<String> offenders = new ArrayList<>();
        try (var files = Files.walk(domain)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                List<String> found = new ArrayList<>(violations(source, DOMAIN_FORBIDDEN));
                if (file.startsWith(catalog)) {
                    found.addAll(violations(source, CATALOG_FORBIDDEN));
                }
                if (!found.isEmpty()) {
                    offenders.add(file + " -> " + found);
                }
            }
        }

        assertThat(offenders).isEmpty();
    }

    private static List<String> violations(String source, List<String> forbidden) {
        String code = stripComments(source);
        return forbidden.stream().filter(code::contains).toList();
    }

    private static String stripComments(String source) {
        StringBuilder code = new StringBuilder(source.length());
        int index = 0;
        while (index < source.length()) {
            if (source.startsWith("//", index)) {
                int end = source.indexOf('\n', index);
                index = end < 0 ? source.length() : end;
                continue;
            }
            if (source.startsWith("/*", index)) {
                int end = source.indexOf("*/", index + 2);
                index = end < 0 ? source.length() : end + 2;
                continue;
            }
            code.append(source.charAt(index));
            index++;
        }
        return code.toString();
    }
}
