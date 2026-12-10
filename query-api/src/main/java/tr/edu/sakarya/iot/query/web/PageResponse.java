package tr.edu.sakarya.iot.query.web;

import java.util.List;

/** Sayfalı yanıt (2. rapor, Tablo 4.6): items, page, size, totalItems. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems) {
}
