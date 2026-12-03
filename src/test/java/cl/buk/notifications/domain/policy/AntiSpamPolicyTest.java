package cl.buk.notifications.domain.policy;

import cl.buk.notifications.domain.catalog.Urgency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AntiSpamPolicyTest {

    private static final int QUOTA = 1;
    private static final ZoneId SANTIAGO = ZoneId.of("America/Santiago");
    private static final LocalDate LOCAL_DAY = LocalDate.of(2026, 12, 1);

    private final AntiSpamPolicy policy = new AntiSpamPolicy(QUOTA);

    @Test
    @DisplayName("el envío que completa el cupo entra y el siguiente no")
    void admitsTheSendThatFillsTheQuotaAndRejectsTheNext() {
        assertThat(policy.exceeded(QUOTA)).isFalse();
        assertThat(policy.exceeded(QUOTA + 1)).isTrue();
    }

    @Test
    @DisplayName("una notificación crítica no entra en el cupo")
    void doesNotApplyTheQuotaToCriticalNotifications() {
        assertThat(policy.appliesTo(Urgency.NORMAL)).isTrue();
        assertThat(policy.appliesTo(Urgency.CRITICAL)).isFalse();
    }

    @Test
    @DisplayName("el día cambia a la medianoche de la empresa, no a la de UTC")
    void cutsTheQuotaDayAtLocalMidnight() {
        Instant localMidnight = LOCAL_DAY.plusDays(1).atStartOfDay(SANTIAGO).toInstant();
        Instant stillYesterday = localMidnight.minusSeconds(1);

        assertThat(stillYesterday.atZone(ZoneOffset.UTC).toLocalDate()).isAfter(LOCAL_DAY);
        assertThat(policy.usageDate(stillYesterday, SANTIAGO)).isEqualTo(LOCAL_DAY);
        assertThat(policy.usageDate(localMidnight, SANTIAGO)).isEqualTo(LOCAL_DAY.plusDays(1));
    }

    @Test
    @DisplayName("un cupo menor a uno no es una política")
    void rejectsAQuotaBelowOne() {
        assertThatThrownBy(() -> new AntiSpamPolicy(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 1");
    }
}
