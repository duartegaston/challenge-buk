package cl.buk.notifications.infrastructure.inbound.api;

import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.DeliveryView;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

record HistoryResponse(List<HistoryItem> items, long total, int page, int size) {

    static HistoryResponse from(DeliveryPage page) {
        return new HistoryResponse(
                page.items().stream().map(HistoryItem::from).toList(),
                page.total(),
                page.page(),
                page.size());
    }

    record HistoryItem(
            UUID id,
            UUID companyId,
            String notificationCode,
            UUID recipientId,
            String recipientEmail,
            String channel,
            String status,
            String suppressionReason,
            Instant requestedAt,
            Instant sentAt,
            String lastError) {

        static HistoryItem from(DeliveryView view) {
            return new HistoryItem(
                    view.id(),
                    view.companyId(),
                    view.notificationCode(),
                    view.recipientId(),
                    view.recipientEmail(),
                    view.channel().name(),
                    view.status().name(),
                    view.suppressionReason(),
                    view.requestedAt(),
                    view.sentAt(),
                    view.lastError());
        }
    }
}
