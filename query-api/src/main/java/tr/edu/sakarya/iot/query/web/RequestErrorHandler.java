package tr.edu.sakarya.iot.query.web;

import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Girdi hatalarının (400) Türkçe ve hangi alanın yanlış olduğunu söyleyen açıklaması. Gönderilen değer yanıtta geri
 * yazılmaz. Öteki standart hatalar üst sınıfın davranışıyla (RFC 9457 problem+json) döner.
 */
@RestControllerAdvice
public class RequestErrorHandler extends ResponseEntityExceptionHandler {

    static final String BAD_BODY = "Geçersiz istek gövdesi: alanları denetleyin";
    static final String UNREADABLE_BODY = "İstek gövdesi okunamadı: geçerli bir JSON olmalı";

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String parameter = ex.getParameterValidationResults().stream()
                .map(result -> result.getMethodParameter().getParameterName())
                .findFirst().orElse(null);
        return respond(ex, message(parameter), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        String parameter = ex instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName() : null;
        return respond(ex, message(parameter), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(ex, BAD_BODY, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(ex, UNREADABLE_BODY, headers, status, request);
    }

    private ResponseEntity<Object> respond(Exception ex, String detail, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        return handleExceptionInternal(ex, ProblemDetail.forStatusAndDetail(status, detail), headers, status, request);
    }

    static String message(String parameter) {
        return switch (parameter == null ? "" : parameter) {
            case "deviceId", "id" -> "Geçersiz cihaz kimliği";
            case "status" -> "Geçersiz durum değeri (AKTIF ya da TEMIZLENDI olmalı)";
            case "cause" -> "Geçersiz neden değeri";
            case "sensorType" -> "Geçersiz sensör tipi (TEMPERATURE, HUMIDITY ya da VIBRATION olmalı)";
            case "page" -> "Geçersiz sayfa numarası (0 ya da daha büyük bir tam sayı olmalı)";
            case "size" -> "Geçersiz sayfa boyutu (1 ile " + Limits.MAX_PAGE_SIZE + " arasında olmalı)";
            case "limit" -> "Geçersiz kayıt sayısı (1 ile " + Limits.MAX_LAST + " arasında olmalı)";
            case "from", "to" -> "Geçersiz zaman (ISO-8601 olmalı, ör. 2000-01-01T00:00:00Z)";
            default -> "Geçersiz istek parametresi";
        };
    }
}
