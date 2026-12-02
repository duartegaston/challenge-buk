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
    private static final String SPRING = "org.springframework";
    private static final String JAKARTA_PERSISTENCE = "jakarta.persistence";
    private static final String JAVAX_PERSISTENCE = "javax.persistence";
    private static final String HIBERNATE = "org.hibernate";
    private static final String APPLICATION = "cl.buk.notifications.application";
    private static final String INFRASTRUCTURE = "cl.buk.notifications.infrastructure";
    private static final String CHANNEL = "cl.buk.notifications.domain.channel";
    private static final String JAVA_SOURCE = ".java";

    private static final List<String> DOMAIN_FORBIDDEN = List.of(
            SPRING, JAKARTA_PERSISTENCE, JAVAX_PERSISTENCE, HIBERNATE, APPLICATION, INFRASTRUCTURE);

    private static final List<String> CATALOG_FORBIDDEN = List.of(CHANNEL);

    private static final Path DOMAIN = Path.of("src/main/java/cl/buk/notifications/domain");

    @Test
    @DisplayName("un import de Spring, JPA, application, infrastructure o channel es una dependencia prohibida")
    void flagsFrameworkAndOuterLayerImports() {
        assertThat(violations(importOf(SPRING, "stereotype.Component"), DOMAIN_FORBIDDEN)).contains(SPRING);
        assertThat(violations(importOf(JAKARTA_PERSISTENCE, "Entity"), DOMAIN_FORBIDDEN)).contains(JAKARTA_PERSISTENCE);
        assertThat(violations(importOf(JAVAX_PERSISTENCE, "Id"), DOMAIN_FORBIDDEN)).contains(JAVAX_PERSISTENCE);
        assertThat(violations(importOf(HIBERNATE, "annotations.Type"), DOMAIN_FORBIDDEN)).contains(HIBERNATE);
        assertThat(violations(importOf(APPLICATION, "send.SendNotification"), DOMAIN_FORBIDDEN)).contains(APPLICATION);
        assertThat(violations(importOf(INFRASTRUCTURE, "outbound.persistence.DeliveryEntity"), DOMAIN_FORBIDDEN))
                .contains(INFRASTRUCTURE);
        assertThat(violations(importOf(CHANNEL, "Channel"), CATALOG_FORBIDDEN)).contains(CHANNEL);
    }

    @Test
    @DisplayName("mencionar la regla en un comentario no cuenta como dependencia")
    void ignoresForbiddenNamesInsideComments() {
        String source = """
                // %s no entra en este paquete
                /* %s tampoco */
                record Example() {}
                """.formatted(SPRING, JAKARTA_PERSISTENCE);

        assertThat(violations(source, DOMAIN_FORBIDDEN)).isEmpty();
        assertThat(violations(source, CATALOG_FORBIDDEN)).isEmpty();
    }

    @Test
    @DisplayName("domain no depende de Spring, JPA, application ni infrastructure, y catalog no depende del canal")
    void domainDoesNotDependOnFrameworksOrOuterLayers() throws IOException {
        Path catalog = DOMAIN.resolve("catalog");
        assertThat(DOMAIN).isDirectory();
        assertThat(catalog).isDirectory();

        List<String> offenders = new ArrayList<>();
        try (var files = Files.walk(DOMAIN)) {
            for (Path file : files.filter(path -> path.toString().endsWith(JAVA_SOURCE)).toList()) {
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

    private static String importOf(String packageName, String typeName) {
        return "import " + packageName + "." + typeName + ";";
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
