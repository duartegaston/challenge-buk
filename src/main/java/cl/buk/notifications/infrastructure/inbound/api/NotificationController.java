package cl.buk.notifications.infrastructure.inbound.api;

import cl.buk.notifications.application.history.SearchDeliveryHistory;
import cl.buk.notifications.application.send.DispatchResult;
import cl.buk.notifications.application.send.SendNotification;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.catalog.birthday.BirthNotification;
import cl.buk.notifications.domain.catalog.birthday.BirthdayPayload;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final SendNotification send;
    private final BirthNotification birthday;
    private final SearchDeliveryHistory history;

    NotificationController(SendNotification send, BirthNotification birthday, SearchDeliveryHistory history) {
        this.send = send;
        this.birthday = birthday;
        this.history = history;
    }

    @PostMapping("/birthday")
    ResponseEntity<DispatchResponse> birthday(@Valid @RequestBody BirthdayRequest request) {
        DispatchResult result = send.send(
                birthday,
                RecipientId.of(request.recipientId()),
                new BirthdayPayload(request.celebrationDate()));
        HttpStatus status = result.outcomes().stream().anyMatch(DispatchResponse::created)
                ? HttpStatus.CREATED
                : HttpStatus.OK;
        return ResponseEntity.status(status).body(DispatchResponse.from(result));
    }

    @GetMapping
    HistoryResponse list(
            @RequestParam UUID companyId,
            @RequestParam(required = false) UUID recipientId,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) Channel channel,
            @RequestParam(required = false) DeliveryStatus status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "" + DEFAULT_PAGE) int page,
            @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        DeliveryPage found = history.search(new DeliveryFilter(
                companyId,
                recipientId == null ? null : RecipientId.of(recipientId),
                code(code),
                channel,
                status,
                from,
                to,
                page,
                size));
        return HistoryResponse.from(found);
    }

    private static NotificationCode code(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return NotificationCode.of(value);
    }

    record BirthdayRequest(@NotNull UUID recipientId, @NotNull LocalDate celebrationDate) {
    }
}
