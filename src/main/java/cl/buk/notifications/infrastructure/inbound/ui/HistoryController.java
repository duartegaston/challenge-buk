package cl.buk.notifications.infrastructure.inbound.ui;

import cl.buk.notifications.application.history.SearchDeliveryHistory;
import cl.buk.notifications.domain.catalog.NotificationCode;
import cl.buk.notifications.domain.catalog.RecipientId;
import cl.buk.notifications.domain.channel.Channel;
import cl.buk.notifications.domain.delivery.DeliveryFilter;
import cl.buk.notifications.domain.delivery.DeliveryPage;
import cl.buk.notifications.domain.delivery.DeliveryStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

@Controller
class HistoryController {

    private static final int PAGE_SIZE = 20;
    private static final String INVALID_COMPANY = "La empresa no es un identificador válido.";
    private static final String INVALID_RECIPIENT = "El destinatario no es un identificador válido.";
    private static final String INVALID_RANGE = "La fecha hasta es anterior a la fecha desde.";

    private final SearchDeliveryHistory history;
    private final CompanyLookup companies;

    HistoryController(SearchDeliveryHistory history, CompanyLookup companies) {
        this.history = history;
        this.companies = companies;
    }

    @GetMapping("/history")
    String history(
            @RequestParam(required = false) String companyId,
            @RequestParam(required = false) String recipientId,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) Channel channel,
            @RequestParam(required = false) DeliveryStatus status,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            Model model) {
        String company = blankToNull(companyId);
        String recipient = blankToNull(recipientId);
        String notificationCode = blankToNull(code);
        int currentPage = Math.max(page, 0);

        model.addAttribute("companies", companies.list());
        model.addAttribute("channels", Channel.values());
        model.addAttribute("statuses", DeliveryStatus.values());
        model.addAttribute("companyId", company);
        model.addAttribute("recipientId", recipient);
        model.addAttribute("code", notificationCode);
        model.addAttribute("channel", channel);
        model.addAttribute("status", status);
        model.addAttribute("from", from);
        model.addAttribute("to", to);

        UUID companyUuid = parseUuid(company);
        if (company != null && companyUuid == null) {
            model.addAttribute("error", INVALID_COMPANY);
            return "history";
        }
        UUID recipientUuid = parseUuid(recipient);
        if (recipient != null && recipientUuid == null) {
            model.addAttribute("error", INVALID_RECIPIENT);
            return "history";
        }
        if (from != null && to != null && to.isBefore(from)) {
            model.addAttribute("error", INVALID_RANGE);
            return "history";
        }
        if (companyUuid == null) {
            return "history";
        }

        DeliveryPage deliveries = history.search(new DeliveryFilter(
                companyUuid,
                recipientUuid == null ? null : RecipientId.of(recipientUuid),
                notificationCode == null ? null : NotificationCode.of(notificationCode),
                channel,
                status,
                startOfDay(from),
                startOfNextDay(to),
                currentPage,
                PAGE_SIZE));
        model.addAttribute("deliveries", deliveries);
        model.addAttribute("pages", pages(deliveries));
        return "history";
    }

    private static int pages(DeliveryPage deliveries) {
        return (int) Math.ceil(deliveries.total() / (double) deliveries.size());
    }

    private static Instant startOfDay(LocalDate date) {
        if (date == null) {
            return null;
        }
        return date.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static Instant startOfNextDay(LocalDate date) {
        if (date == null) {
            return null;
        }
        return date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static UUID parseUuid(String value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
