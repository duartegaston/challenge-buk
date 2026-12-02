package cl.buk.notifications.domain.catalog;

import java.time.ZoneId;
import java.util.UUID;

/**
 * Destinatario ya resuelto. El email es un snapshot: puede no tener,
 * y en ese caso igual queda registrado por qué no se lo pudo notificar.
 */
public record Recipient(RecipientId id, UUID companyId, String fullName, String email, ZoneId timeZone) {

    private static final String REQUIRED = "recipient needs an id, a company, a name and a time zone";

    public Recipient {
        if (id == null || companyId == null || fullName == null || fullName.isBlank() || timeZone == null) {
            throw new IllegalArgumentException(REQUIRED);
        }
        if (email != null && email.isBlank()) {
            email = null;
        }
    }

    public boolean canReceiveEmail() {
        return email != null;
    }
}
