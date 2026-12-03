package cl.buk.notifications.infrastructure.inbound.api;

import cl.buk.notifications.application.send.RecipientNotFoundException;
import cl.buk.notifications.domain.catalog.InvalidNotificationPayloadException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
class ApiExceptionHandler {

    private static final String INVALID_REQUEST = "Invalid request";
    private static final String RECIPIENT_NOT_FOUND = "Recipient not found";
    private static final String INVALID_PAYLOAD = "Invalid notification";

    @ExceptionHandler(RecipientNotFoundException.class)
    ProblemDetail recipientNotFound(RecipientNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, RECIPIENT_NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(InvalidNotificationPayloadException.class)
    ProblemDetail invalidPayload(InvalidNotificationPayloadException exception) {
        return problem(HttpStatus.BAD_REQUEST, INVALID_PAYLOAD, exception.getMessage());
    }

    @ExceptionHandler({
            MethodArgumentNotValidException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class,
            IllegalArgumentException.class
    })
    ProblemDetail invalidRequest(Exception exception) {
        String detail = exception instanceof MethodArgumentNotValidException invalid
                ? fieldErrors(invalid)
                : exception.getMessage();
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, detail);
    }

    private static String fieldErrors(MethodArgumentNotValidException exception) {
        return exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .reduce((left, right) -> left + "; " + right)
                .orElse(exception.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
