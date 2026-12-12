package tr.edu.sakarya.iot.query.alarmevent;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.query.web.PageResponse;

/**
 * Alarm olayları sorgu anında hesaplanır; ayrı tablo yoktur (ADR-0015). "Eşik dışı okuma", alarm kaydı olan okumadır:
 * işlendiği andaki eşikle karar verilmiştir ve eşik sonradan değişse de geçmiş değişmez.
 *
 * <p>Hesap alarm satırlarından yürür: her alarmlı okuma için, o cihazın ölçüm sırasındaki SONRAKİ okumasına indeksle
 * bir kez bakılır ({@code idx_readings_device_measured}). Önceki alarmlı okumanın "sonrakisi" bu okuma değilse arada
 * eşik içi bir okuma vardır ve yeni bir olay başlar. Maliyet okuma sayısıyla değil alarm sayısıyla büyür.
 *
 * <p>Hesaba yalnızca <b>en son {@code maxAlarms} alarm kaydı</b> girer (varsayılan 5000): sınırsız hesap yük testi
 * boyutunda dakikaya yaklaşıyordu (ADR-0015). Daha eski olaylar görünmez; sınıra denk gelen olayın başlangıcı ve ölçüm
 * sayısı eksik olabilir.
 */
@Repository
public class AlarmEventRepository {

    private final JdbcClient jdbc;

    private final int maxAlarms;

    public AlarmEventRepository(JdbcClient jdbc, @Value("${app.alarm-events.max-alarms:5000}") int maxAlarms) {
        if (maxAlarms < 1) {
            throw new IllegalStateException("app.alarm-events.max-alarms en az 1 olmalı");
        }
        this.jdbc = jdbc;
        this.maxAlarms = maxAlarms;
    }

    /** En son başlayan olay önce. {@code deviceId} ve {@code status} boşsa o filtre uygulanmaz. */
    public PageResponse<AlarmEvent> find(String deviceId, AlarmEventStatus status, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        String device = "";
        if (deviceId != null) {
            device = " WHERE r.device_id = :id";
            params.put("id", deviceId);
        }
        String state = "";
        if (status != null) {
            state = status == AlarmEventStatus.AKTIF ? " WHERE e.ended_at IS NULL" : " WHERE e.ended_at IS NOT NULL";
        }
        params.put("limit", size);
        params.put("offset", (long) page * size);

        // Sayım ve sayfa tek ifadededir: aynı anlık görüntüyü görürler. Sayfa boş olsa da toplam satırı döner.
        String sql = "WITH alarm_reading AS ("
                + " SELECT r.device_id, r.id, r.measured_at, r.value, n.id AS next_id, n.measured_at AS next_at"
                // Sınır SQL'e sabit sayı olarak yazılır (yalnızca yapılandırmadan gelen int): parametre olsaydı
                // PostgreSQL genel plana geçip bütün okuma tablosunu tarayabilirdi
                + " FROM (SELECT reading_id FROM alarms ORDER BY id DESC LIMIT " + maxAlarms + ") a"
                + " JOIN readings r ON r.id = a.reading_id"
                + " LEFT JOIN LATERAL (SELECT x.id, x.measured_at FROM readings x"
                + "   WHERE x.device_id = r.device_id AND (x.measured_at, x.id) > (r.measured_at, r.id)"
                + "   ORDER BY x.measured_at, x.id LIMIT 1) n ON true"
                + device
                + "), marked AS ("
                + " SELECT q.*, CASE WHEN lag(q.next_id) OVER w = q.id THEN 0 ELSE 1 END AS starts"
                + " FROM alarm_reading q WINDOW w AS (PARTITION BY q.device_id ORDER BY q.measured_at, q.id)"
                + "), numbered AS ("
                + " SELECT m.*, sum(m.starts) OVER (PARTITION BY m.device_id ORDER BY m.measured_at, m.id) AS event_no"
                + " FROM marked m"
                + "), events AS ("
                + " SELECT device_id, event_no, min(measured_at) AS started_at, max(measured_at) AS last_seen_at,"
                + "  min(value) AS min_value, max(value) AS max_value, count(*) AS reading_count,"
                + "  (array_agg(next_at ORDER BY measured_at DESC, id DESC))[1] AS ended_at"
                + " FROM numbered GROUP BY device_id, event_no"
                + "), filtered AS ("
                + " SELECT e.*, d.sensor_type, d.unit FROM events e JOIN devices d ON d.device_id = e.device_id"
                + state
                + ")"
                + " SELECT t.total, p.device_id, p.sensor_type, p.unit, p.started_at, p.last_seen_at, p.ended_at,"
                + "  p.min_value, p.max_value, p.reading_count"
                + " FROM (SELECT count(*) AS total FROM filtered) t"
                + " LEFT JOIN (SELECT * FROM filtered ORDER BY started_at DESC, device_id, event_no DESC"
                + "  LIMIT :limit OFFSET :offset) p ON true"
                + " ORDER BY p.started_at DESC, p.device_id, p.event_no DESC";

        List<AlarmEvent> items = new ArrayList<>();
        long[] total = new long[1];
        jdbc.sql(sql).params(params).query(rs -> {
            total[0] = rs.getLong(1);
            if (rs.getString(2) != null) {
                items.add(map(rs));
            }
        });
        return new PageResponse<>(items, page, size, total[0]);
    }

    private static AlarmEvent map(ResultSet rs) throws SQLException {
        Instant endedAt = instant(rs, 7);
        return new AlarmEvent(rs.getString(2), SensorType.valueOf(rs.getString(3)), rs.getString(4), instant(rs, 5),
                instant(rs, 6), endedAt, rs.getDouble(8), rs.getDouble(9), rs.getLong(10),
                endedAt == null ? AlarmEventStatus.AKTIF : AlarmEventStatus.TEMIZLENDI);
    }

    private static Instant instant(ResultSet rs, int column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
