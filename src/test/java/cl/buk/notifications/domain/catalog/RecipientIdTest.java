package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecipientIdTest {

    @Test
    @DisplayName("el destinatario se identifica por su id")
    void identifiesTheRecipientByItsId() {
        UUID id = UUID.fromString("22222222-2222-2222-2222-222222222222");

        assertThat(RecipientId.of(id).value()).isEqualTo(id);
        assertThat(RecipientId.of(id)).isEqualTo(new RecipientId(id));
    }

    @Test
    @DisplayName("no hay destinatario sin id")
    void rejectsAMissingRecipient() {
        assertThatThrownBy(() -> RecipientId.of(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
