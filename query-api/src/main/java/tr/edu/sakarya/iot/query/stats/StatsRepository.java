package tr.edu.sakarya.iot.query.stats;

import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tr.edu.sakarya.iot.query.duplicate.DuplicateCause;

@Repository
public class StatsRepository {

    private final JdbcClient jdbc;

    public StatsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Totals totals() {
        return jdbc.sql("SELECT (SELECT count(*) FROM readings), (SELECT count(*) FROM devices), "
                        + "(SELECT count(*) FROM alarms), (SELECT count(*) FROM rejected_messages), "
                        + "(SELECT received_at FROM readings ORDER BY id DESC LIMIT 1)")
                .query((rs, row) -> {
                    OffsetDateTime last = rs.getObject(5, OffsetDateTime.class);
                    return new Totals(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4),
                            last == null ? null : last.toInstant());
                })
                .single();
    }

    /** Her neden için sayı; kaydı olmayan neden 0. */
    public Map<DuplicateCause, Long> duplicatesByCause() {
        Map<DuplicateCause, Long> counts = new EnumMap<>(DuplicateCause.class);
        for (DuplicateCause cause : DuplicateCause.values()) {
            counts.put(cause, 0L);
        }
        jdbc.sql("SELECT cause, count(*) FROM duplicate_events GROUP BY cause")
                .query(rs -> {
                    counts.put(DuplicateCause.valueOf(rs.getString(1)), rs.getLong(2));
                });
        return counts;
    }
}
