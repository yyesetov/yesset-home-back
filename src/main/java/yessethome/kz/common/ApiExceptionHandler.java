package yessethome.kz.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

/** Every error leaves as problem+json with a Russian {@code detail}; no stack traces or SQL. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    public static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Problem> api(ApiException e) {
        var builder = ResponseEntity.status(e.status()).contentType(PROBLEM_JSON);
        e.headers().forEach((k, v) -> builder.header(k, v));
        return builder.body(Problem.of(e.status(), e.code(), e.getMessage(), e.errors()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Problem> unreadable(HttpMessageNotReadableException e) {
        return respond(422, "validation_failed", "Неверный формат запроса. Проверьте поля.");
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<Problem> badParam(Exception e) {
        return respond(422, "validation_failed", "Неверные параметры запроса.");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Problem> mediaType(HttpMediaTypeNotSupportedException e) {
        return respond(415, "unsupported_media_type", "Неподдерживаемый тип содержимого, нужен JSON.");
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<Problem> notAcceptable(HttpMediaTypeNotAcceptableException e) {
        return respond(406, null, "Сервер отвечает только JSON.");
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<Problem> noRoute(Exception e) {
        return respond(404, "not_found", "Не найдено.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Problem> method(HttpRequestMethodNotSupportedException e) {
        var r = respond(405, null, "Метод не поддерживается.");
        var allowed = e.getSupportedHttpMethods();
        if (allowed == null) return r;
        HttpHeaders h = new HttpHeaders();
        h.putAll(r.getHeaders());
        h.setAllow(allowed);
        return new ResponseEntity<>(r.getBody(), h, HttpStatus.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Problem> internal(Exception e) {
        log.error("Unhandled error", e);
        return respond(500, "internal", "Внутренняя ошибка. Повторите позже.");
    }

    public static ResponseEntity<Problem> respond(int status, String code, String detail) {
        return respond(status, code, detail, null);
    }

    public static ResponseEntity<Problem> respond(int status, String code, String detail, List<Problem.FieldError> errors) {
        return ResponseEntity.status(status).contentType(PROBLEM_JSON).body(Problem.of(status, code, detail, errors));
    }
}
