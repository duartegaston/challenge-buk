package cl.buk.notifications.infrastructure.inbound.api;

import cl.buk.notifications.application.send.DispatchResult;
import cl.buk.notifications.domain.delivery.Delivery;
import cl.buk.notifications.domain.delivery.DeliveryOutcome;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.UUID;

record DispatchResponse(List<OutcomeResponse> outcomes) {

    static DispatchResponse from(DispatchResult result) {
        return new DispatchResponse(result.outcomes().stream().map(OutcomeResponse::from).toList());
    }

    static boolean created(DeliveryOutcome outcome) {
        return outcome instanceof DeliveryOutcome.Created;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record OutcomeResponse(String outcome, UUID id, String channel, String status, String suppressionReason) {

        private static final String CREATED = "created";
        private static final String ALREADY_REGISTERED = "already_registered";

        static OutcomeResponse from(DeliveryOutcome result) {
            if (result instanceof DeliveryOutcome.Created created) {
                Delivery delivery = created.delivery();
                return new OutcomeResponse(
                        CREATED,
                        delivery.id().value(),
                        delivery.channel().name(),
                        delivery.status().name(),
                        delivery.suppressionReason());
            }
            return new OutcomeResponse(ALREADY_REGISTERED, null, null, null, null);
        }
    }
}
