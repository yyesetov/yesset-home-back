package yessethome.kz.common;

import java.util.List;
import java.util.Map;

/** An error the client is allowed to see. Rendered as RFC 9457 problem+json by {@link ApiExceptionHandler}. */
public class ApiException extends RuntimeException {

    private final int status;
    private final String code;
    private final List<Problem.FieldError> errors;
    private final Map<String, String> headers;

    public ApiException(int status, String code, String detail) {
        this(status, code, detail, null, Map.of());
    }

    public ApiException(int status, String code, String detail, List<Problem.FieldError> errors, Map<String, String> headers) {
        super(detail, null, false, false);
        this.status = status;
        this.code = code;
        this.errors = errors;
        this.headers = headers;
    }

    public int status() { return status; }
    public String code() { return code; }
    public List<Problem.FieldError> errors() { return errors; }
    public Map<String, String> headers() { return headers; }

    public static ApiException validation(String detail) {
        return new ApiException(422, "validation_failed", detail);
    }

    public static ApiException validation(String field, String detail) {
        return new ApiException(422, "validation_failed", detail, List.of(new Problem.FieldError(field, detail)), Map.of());
    }

    public static ApiException field(String code, String field, String detail) {
        return new ApiException(422, code, detail, List.of(new Problem.FieldError(field, detail)), Map.of());
    }

    public static ApiException unauthorized() {
        return new ApiException(401, "unauthorized", "Войдите в систему.");
    }

    public static ApiException forbidden() {
        return new ApiException(403, "forbidden", "Недостаточно прав для этого действия.");
    }

    /** {@code what} is the Russian noun, e.g. "Товар" → «Товар не найден.». */
    public static ApiException notFound(String what) {
        return new ApiException(404, "not_found", what + " не найден.");
    }

    public static ApiException notFoundFem(String what) {
        return new ApiException(404, "not_found", what + " не найдена.");
    }

    public static ApiException conflict(String detail) {
        return new ApiException(409, "conflict", detail);
    }
}
