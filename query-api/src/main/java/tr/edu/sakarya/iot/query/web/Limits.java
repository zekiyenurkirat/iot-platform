package tr.edu.sakarya.iot.query.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Sayfa boyutu sınırları (aşılırsa 400; ADR-0008) ve zaman yardımcıları. */
public final class Limits {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    public static final int DEFAULT_LAST = 50;
    public static final int MAX_LAST = 200;

    private Limits() {
    }

    /** {@code from} verilip {@code to}'dan sonraysa 400. */
    public static void checkRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from, to'dan sonra olamaz");
        }
    }

    /** PgJDBC Instant'ı desteklemez; timestamptz için UTC OffsetDateTime kullanılır. */
    public static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
