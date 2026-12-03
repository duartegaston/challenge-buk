package cl.buk.notifications.application.archive;

import cl.buk.notifications.application.history.SearchDeliveryHistory;
import cl.buk.notifications.domain.catalog.NotificationCategory;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.Urgency;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import cl.buk.notifications.domain.delivery.DeliveryView;
import cl.buk.notifications.domain.delivery.NewDelivery;
import cl.buk.notifications.domain.port.DeliveryRepository;
import cl.buk.notifications.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ArchiveTerminalDeliveriesPersistenceTest extends PostgresIntegrationTest {

    private static final Instant OLD = Instant.parse("2020-01-01T00:00:00Z");
    private static final String PAYLOAD = "{\"celebrationDate\":\"2026-12-02\"}";
    private static final String QUOTA = "daily_quota";
    private static final String INVALID_MAILBOX = "invalid mailbox";
    private static final UUID COMPANY_CHILE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID COMPANY_MEXICO = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final RecipientId CAMILA_ID =
            RecipientId.of(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
    private static final RecipientId LUCIA_ID =
            RecipientId.of(UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001"));
    private static final String CAMILA_EMAIL = "camila.rojas@example.com";
    private static final String LUCIA_EMAIL = "lucia.herrera@example.com";
    private static final int PAGE_SIZE = 20;

    @Autowired
    private ArchiveTerminalDeliveries archive;

    @Autowired
    private DeliveryRepository deliveries;

    @Autowired
    private SearchDeliveryHistory history;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM notification_delivery_archive");
        jdbc.update("DELETE FROM notification_delivery");
    }

    @Test
    @DisplayName("las terminales viejas pasan al archivo y el historial las sigue mostrando, solo de esa empresa")
    void movesOldTerminalDeliveriesAndKeepsThemVisibleInThatCompanysHistory() {
        UUID sent = register(COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.SENT, OLD, "sent-old", null);
        UUID discarded = register(
                COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.DISCARDED, OLD, "discarded-old", null);
        UUID suppressed = register(
                COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.SUPPRESSED, OLD, "suppressed-old", QUOTA);
        UUID pending = register(
                COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.PENDING, OLD, "pending-old", null);
        UUID failed = register(
                COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.FAILED, OLD, "failed-old", null);
        UUID recent = register(
                COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.SENT, Instant.now(), "sent-recent", null);
        UUID mexico = register(
                COMPANY_MEXICO, LUCIA_ID, LUCIA_EMAIL, DeliveryStatus.SENT, OLD, "sent-mexico", null);
        jdbc.update("UPDATE notification_delivery SET last_error = ? WHERE id = ?", INVALID_MAILBOX, discarded);

        assertThat(archive.archiveOnce()).isEqualTo(4);

        assertThat(liveIds()).containsExactlyInAnyOrder(pending, failed, recent);

        DeliveryPage chile = history.search(filter(COMPANY_CHILE, null));
        assertThat(chile.items()).extracting(DeliveryView::id)
                .containsExactlyInAnyOrder(sent, discarded, suppressed, pending, failed, recent);
        assertThat(chile.items()).extracting(DeliveryView::recipientEmail).doesNotContain(LUCIA_EMAIL);
        assertThat(row(chile, suppressed).suppressionReason()).isEqualTo(QUOTA);
        assertThat(row(chile, discarded).lastError()).isEqualTo(INVALID_MAILBOX);

        DeliveryPage mexicoHistory = history.search(filter(COMPANY_MEXICO, null));
        assertThat(mexicoHistory.items()).extracting(DeliveryView::id).containsExactly(mexico);
        assertThat(mexicoHistory.items()).extracting(DeliveryView::recipientEmail).containsExactly(LUCIA_EMAIL);
    }

    @Test
    @DisplayName("un lote chico no mueve más filas que su tamaño")
    void movesAtMostTheRequestedBatch() {
        register(COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.SENT, OLD, "batch-1", null);
        register(COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.SENT, OLD, "batch-2", null);

        assertThat(deliveries.archiveTerminal(Instant.now(), 1)).isEqualTo(1);
        assertThat(count("notification_delivery")).isEqualTo(1);
        assertThat(count("notification_delivery_archive")).isEqualTo(1);
    }

    @Test
    @DisplayName("reenviar un evento ya archivado no crea otra fila")
    void treatsAReplayOfAnArchivedDeliveryAsAlreadyRegistered() {
        NewDelivery original = delivery(
                COMPANY_CHILE, CAMILA_ID, CAMILA_EMAIL, DeliveryStatus.SENT, OLD, "replay-old", null);
        assertThat(deliveries.register(original)).isInstanceOf(DeliveryOutcome.Created.class);

        assertThat(archive.archiveOnce()).isEqualTo(1);

        assertThat(deliveries.register(original)).isInstanceOf(DeliveryOutcome.AlreadyRegistered.class);
        assertThat(count("notification_delivery")).isZero();
        assertThat(history.search(filter(COMPANY_CHILE, null)).total()).isEqualTo(1);
    }

    private UUID register(
            UUID companyId,
            RecipientId recipientId,
            String email,
            DeliveryStatus status,
            Instant requestedAt,
            String key,
            String suppressionReason) {
        DeliveryOutcome outcome = deliveries.register(
                delivery(companyId, recipientId, email, status, requestedAt, key, suppressionReason));
        assertThat(outcome).isInstanceOf(DeliveryOutcome.Created.class);
        return ((DeliveryOutcome.Created) outcome).delivery().id().value();
    }

    private static NewDelivery delivery(
            UUID companyId,
            RecipientId recipientId,
            String email,
            DeliveryStatus status,
            Instant requestedAt,
            String key,
            String suppressionReason) {
        return new NewDelivery(
                companyId,
                BirthNotification.CODE,
                NotificationCategory.CELEBRATION,
                Urgency.NORMAL,
                recipientId,
                email,
                Channel.EMAIL,
                status,
                key,
                PAYLOAD,
                suppressionReason,
                requestedAt,
                status == DeliveryStatus.PENDING || status == DeliveryStatus.FAILED ? requestedAt : null);
    }

    private DeliveryFilter filter(UUID companyId, DeliveryStatus status) {
        return new DeliveryFilter(companyId, null, null, null, status, null, null, 0, PAGE_SIZE);
    }

    private static DeliveryView row(DeliveryPage page, UUID id) {
        return page.items().stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
    }

    private java.util.List<UUID> liveIds() {
        return jdbc.queryForList("SELECT id FROM notification_delivery", UUID.class);
    }

    private int count(String table) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }
}
