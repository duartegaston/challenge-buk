package cl.buk.notifications.domain.catalog;

/**
 * La urgencia la declara la definición, no el caller.
 * {@link #CRITICAL} saltea el cupo diario; {@link #NORMAL} lo respeta.
 */
public enum Urgency {
    CRITICAL,
    NORMAL
}
