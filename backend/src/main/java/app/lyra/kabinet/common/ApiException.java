package app.lyra.kabinet.common;

import org.springframework.http.HttpStatus;

/** An error carrying an HTTP status; the response body is always {"detail": "..."} (see GlobalExceptionHandler). */
public class ApiException extends RuntimeException {
    private final HttpStatus status;

    public ApiException(HttpStatus status, String detail) {
        super(detail);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    public static ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, what + " not found");
    }

    /**
     * A decimal a person typed. `new BigDecimal(String.valueOf(v))` on a free-form PATCH body turned an
     * ordinary slip — a comma, a currency sign, an empty string — into a 500 with a stack trace, next to
     * fields that answer 422 for the same mistake.
     */
    public static java.math.BigDecimal decimal(Object v, String field) {
        try {
            return new java.math.BigDecimal(String.valueOf(v).strip().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw unprocessable(field + ": a_number_is_expected");
        }
    }

    /** A date a person typed, or that arrived in a query string. */
    public static java.time.LocalDate date(String v, String field) {
        try {
            return java.time.LocalDate.parse(v);
        } catch (java.time.format.DateTimeParseException e) {
            throw unprocessable(field + ": invalid_value");
        }
    }

    public static ApiException unprocessable(String detail) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }
}
