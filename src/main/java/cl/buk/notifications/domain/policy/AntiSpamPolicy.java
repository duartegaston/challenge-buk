package cl.buk.notifications.domain.policy;

import cl.buk.notifications.domain.catalog.Urgency;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Limita cuántas notificaciones normales recibe una persona por día.
 * La urgencia la declara la definición: {@link Urgency#CRITICAL} no entra en el cupo.
 */
public final class AntiSpamPolicy {

    public static final String DAILY_QUOTA = "daily_quota";

    private static final String QUOTA = "daily quota must be at least 1";
    private static final String USAGE_DATE = "the quota day needs an instant and a time zone";

    private final int dailyQuotaPerRecipient;

    public AntiSpamPolicy(int dailyQuotaPerRecipient) {
        if (dailyQuotaPerRecipient < 1) {
            throw new IllegalArgumentException(QUOTA);
        }
        this.dailyQuotaPerRecipient = dailyQuotaPerRecipient;
    }

    public boolean appliesTo(Urgency urgency) {
        return urgency != Urgency.CRITICAL;
    }

    /**
     * {@code sentCount} es el total después de reservar. El envío que empata
     * con el cupo todavía entra; el siguiente ya no.
     */
    public boolean exceeded(int sentCount) {
        return sentCount > dailyQuotaPerRecipient;
    }

    /**
     * El día del cupo se corta en la zona de la empresa. En UTC, Chile
     * cambiaría de día a las 21:00 y una persona podría gastar dos cupos
     * en la misma jornada.
     */
    public LocalDate usageDate(Instant instant, ZoneId timeZone) {
        if (instant == null || timeZone == null) {
            throw new IllegalArgumentException(USAGE_DATE);
        }
        return instant.atZone(timeZone).toLocalDate();
    }
}
