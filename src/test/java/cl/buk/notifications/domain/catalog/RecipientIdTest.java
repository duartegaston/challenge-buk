package cl.buk.notifications.domain.catalog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecipientIdTest {

    private static final UUID ANA = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    @DisplayName("el destinatario se identifica por su id")
    void identifiesTheRecipientByItsId() {
        assertThat(RecipientId.of(ANA).value()).isEqualTo(ANA);
        assertThat(RecipientId.of(ANA)).isEqualTo(new RecipientId(ANA));
    }

    @Test
    @DisplayName("no hay destinatario sin id")
    void rejectsAMissingRecipient() {
        assertThatThrownBy(() -> RecipientId.of(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
