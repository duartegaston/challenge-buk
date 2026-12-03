package cl.buk.notifications.domain.policy;

import cl.buk.notifications.domain.channel.email.GatewayResult;
import cl.buk.notifications.domain.delivery.FailureKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FailureClassifierTest {

    private static final String ERROR = "provider rejected the message";

    private final FailureClassifier classifier = new FailureClassifier();

    @Test
    @DisplayName("un 4xx de datos es permanente y no se reintenta")
    void classifiesAClientErrorAsPermanent() {
        assertThat(classify(400)).isEqualTo(FailureKind.PERMANENT);
        assertThat(classify(401)).isEqualTo(FailureKind.PERMANENT);
        assertThat(classify(422)).isEqualTo(FailureKind.PERMANENT);
    }

    @Test
    @DisplayName("un timeout, un 5xx o un corte de red es transitorio")
    void classifiesTimeoutsServerErrorsAndNetworkCutsAsTransient() {
        assertThat(classify(GatewayResult.UNCLASSIFIED)).isEqualTo(FailureKind.TRANSIENT);
        assertThat(classify(408)).isEqualTo(FailureKind.TRANSIENT);
        assertThat(classify(500)).isEqualTo(FailureKind.TRANSIENT);
        assertThat(classify(503)).isEqualTo(FailureKind.TRANSIENT);
    }

    @Test
    @DisplayName("un 429 es rate limit, distinto de un rechazo permanente")
    void classifiesTooManyRequestsAsRateLimited() {
        assertThat(classify(429)).isEqualTo(FailureKind.RATE_LIMITED);
    }

    private FailureKind classify(int status) {
        return classifier.classify(GatewayResult.failure(ERROR, status, null));
    }
}
