package cl.buk.notifications.domain.delivery;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeliveryPageTest {

    private static final int FIRST_PAGE = 0;
    private static final int PAGE_SIZE = 20;

    @Test
    @DisplayName("una página sin filas es una lista vacía, nunca un nulo")
    void rejectsAPageWithoutItems() {
        assertThatThrownBy(() -> new DeliveryPage(null, 0, FIRST_PAGE, PAGE_SIZE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a delivery page needs its items");
    }

    @Test
    @DisplayName("la paginación que devuelve la bitácora tiene que ser coherente")
    void rejectsAnImpossiblePagination() {
        assertThatThrownBy(() -> new DeliveryPage(List.of(), 0, -1, PAGE_SIZE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("page must be zero or greater");
        assertThatThrownBy(() -> new DeliveryPage(List.of(), 0, FIRST_PAGE, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("page size must be positive");
        assertThatThrownBy(() -> new DeliveryPage(List.of(), -1, FIRST_PAGE, PAGE_SIZE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("total cannot be negative");
    }

    @Test
    @DisplayName("la página copia sus filas: quien la construyó no la puede cambiar después")
    void copiesTheItemsItWasBuiltWith() {
        List<DeliveryView> items = new ArrayList<>();
        DeliveryPage page = new DeliveryPage(items, 0, FIRST_PAGE, PAGE_SIZE);

        items.add(null);

        assertThat(page.items()).isEmpty();
    }
}
