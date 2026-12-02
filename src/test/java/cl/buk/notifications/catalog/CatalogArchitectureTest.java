package cl.buk.notifications.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CatalogArchitectureTest {

    // catalog no conoce frameworks ni a las features que lo usan: un canal nuevo no toca la definición
    private static final List<String> FORBIDDEN = List.of(
            "org.springframework",
            "jakarta.persistence",
            "javax.persistence",
            "org.hibernate",
            "cl.buk.notifications.channel",
            "cl.buk.notifications.dispatch");

    @Test
    @DisplayName("un import de Spring, JPA, channel o dispatch es una dependencia prohibida")
    void flagsFrameworkAndNeighboringFeatureImports() {
        assertThat(violations("import org.springframework.stereotype.Component;"))
                .contains("org.springframework");
        assertThat(violations("import jakarta.persistence.Entity;"))
                .contains("jakarta.persistence");
        assertThat(violations("import javax.persistence.Id;"))
                .contains("javax.persistence");
        assertThat(violations("import org.hibernate.annotations.Type;"))
                .contains("org.hibernate");
        assertThat(violations("import cl.buk.notifications.channel.Channel;"))
                .contains("cl.buk.notifications.channel");
        assertThat(violations("import cl.buk.notifications.dispatch.SendNotification;"))
                .contains("cl.buk.notifications.dispatch");
    }

    @Test
    @DisplayName("mencionar la regla en un comentario no cuenta como dependencia")
    void ignoresForbiddenNamesInsideComments() {
        String source = """
                // org.springframework no entra en este paquete
                /* jakarta.persistence tampoco */
                record Example() {}
                """;

        assertThat(violations(source)).isEmpty();
    }

    @Test
    @DisplayName("el paquete catalog no depende de Spring, JPA, channel ni dispatch")
    void catalogDoesNotDependOnFrameworksOrOtherFeatures() throws IOException {
        Path root = Path.of("src/main/java/cl/buk/notifications/catalog");
        assertThat(root).isDirectory();

        List<String> offenders = new ArrayList<>();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                List<String> found = violations(Files.readString(file));
                if (!found.isEmpty()) {
                    offenders.add(file + " -> " + found);
                }
            }
        }

        assertThat(offenders).isEmpty();
    }

    private static List<String> violations(String source) {
        String code = stripComments(source);
        return FORBIDDEN.stream().filter(code::contains).toList();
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
