package tr.edu.sakarya.iot.query.rejected;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RejectedMessageRepository {

    private final JdbcClient jdbc;

    public RejectedMessageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** En yeni önce. */
    public List<RejectedMessage> find(int limit, long offset) {
        return jdbc.sql("SELECT id, topic, kafka_partition, kafka_offset, kafka_timestamp, reason, payload, created_at "
                        + "FROM rejected_messages ORDER BY id DESC LIMIT :limit OFFSET :offset")
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, row) -> map(rs))
                .list();
    }

    public long count() {
        return jdbc.sql("SELECT count(*) FROM rejected_messages").query(Long.class).single();
    }

    private static RejectedMessage map(ResultSet rs) throws SQLException {
        OffsetDateTime kafkaTime = rs.getObject(5, OffsetDateTime.class);
        return new RejectedMessage(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getLong(4),
                kafkaTime == null ? null : kafkaTime.toInstant(), rs.getString(6), rs.getString(7),
                rs.getObject(8, OffsetDateTime.class).toInstant());
    }
}
