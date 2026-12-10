package tr.edu.sakarya.iot.query.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Veritabanına ulaşılamıyorsa 500 değil <b>503</b>: sorun istekte ya da kodda değil, bağımlı bir servis şu an yok.
 * Bağlantı kurulamaması ({@code CannotGetJdbcConnectionException}) ve işlem sırasında kopması bu türlerdendir; SQL ya da
 * veri hataları kapsam dışıdır (onlar gerçekten sunucu hatasıdır). İstemciye iç ayrıntı verilmez.
 */
@RestControllerAdvice
public class DatabaseUnavailableHandler {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseUnavailableHandler.class);
    static final String DETAIL = "Veritabanına ulaşılamıyor; biraz sonra yeniden deneyin";

    @ExceptionHandler({DataAccessResourceFailureException.class, TransientDataAccessResourceException.class})
    public ProblemDetail unavailable(Exception e) {
        LOG.warn("Veritabanına ulaşılamadı (503): {}", e.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, DETAIL);
    }
}
