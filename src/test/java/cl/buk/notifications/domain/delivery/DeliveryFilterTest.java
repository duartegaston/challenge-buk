package cl.buk.notifications.domain.delivery;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeliveryFilterTest {

    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-03T00:00:00Z");
    private static final int FIRST_PAGE = 0;
    private static final int PAGE_SIZE = 20;

    @Test
    @DisplayName("una consulta sin empresa mezclaría destinatarios de distintos clientes")
    void rejectsASearchWithoutACompany() {
        assertThatThrownBy(() -> filter(null, FIRST_PAGE, PAGE_SIZE, FROM, TO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a delivery search needs a company");
    }

    @Test
    @DisplayName("la página no puede ser negativa")
    void rejectsANegativePage() {
        assertThatThrownBy(() -> filter(COMPANY_CHILE, -1, PAGE_SIZE, FROM, TO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("page must be zero or greater");
    }

    @Test
    @DisplayName("el tamaño de página tiene un techo: una consulta sin límite baja la bitácora completa")
    void rejectsAPageSizeOutsideTheAllowedRange() {
        assertThat(DeliveryFilter.MAX_PAGE_SIZE).isEqualTo(100);
        String message = "page size must be between 1 and " + DeliveryFilter.MAX_PAGE_SIZE;

        assertThatThrownBy(() -> filter(COMPANY_CHILE, FIRST_PAGE, 0, FROM, TO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
        assertThatThrownBy(() -> filter(COMPANY_CHILE, FIRST_PAGE, DeliveryFilter.MAX_PAGE_SIZE + 1, FROM, TO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    @Test
    @DisplayName("un rango al revés no devolvería nada y esconde el error de quien consulta")
    void rejectsARangeThatEndsBeforeItStarts() {
        assertThatThrownBy(() -> filter(COMPANY_CHILE, FIRST_PAGE, PAGE_SIZE, TO, FROM))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("the end of the range is before the start");
    }

    @Test
    @DisplayName("los filtros opcionales pueden quedar vacíos")
    void acceptsASearchScopedOnlyByCompany() {
        DeliveryFilter filter = filter(COMPANY_CHILE, FIRST_PAGE, PAGE_SIZE, null, null);

        assertThat(filter.companyId()).isEqualTo(COMPANY_CHILE);
        assertThat(filter.recipientId()).isNull();
        assertThat(filter.notificationCode()).isNull();
        assertThat(filter.channel()).isNull();
        assertThat(filter.status()).isNull();
    }

    private static DeliveryFilter filter(UUID companyId, int page, int size, Instant from, Instant to) {
        return new DeliveryFilter(companyId, null, null, null, null, from, to, page, size);
    }
}
