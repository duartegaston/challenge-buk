package cl.buk.notifications.domain.delivery;

import java.util.List;

public record DeliveryPage(List<DeliveryView> items, long total, int page, int size) {

    private static final String REQUIRED = "a delivery page needs its items";
    private static final String PAGE = "page must be zero or greater";
    private static final String SIZE = "page size must be positive";
    private static final String TOTAL = "total cannot be negative";

    public DeliveryPage {
        if (items == null) {
            throw new IllegalArgumentException(REQUIRED);
        }
        if (page < 0) {
            throw new IllegalArgumentException(PAGE);
        }
        if (size < 1) {
            throw new IllegalArgumentException(SIZE);
        }
        if (total < 0) {
            throw new IllegalArgumentException(TOTAL);
        }
        items = List.copyOf(items);
    }
}
