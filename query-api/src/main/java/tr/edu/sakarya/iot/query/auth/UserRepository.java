package tr.edu.sakarya.iot.query.auth;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserAccount> findByUsername(String username) {
        return jdbc.sql("SELECT username, password_hash, role FROM users WHERE username = :username")
                .param("username", username)
                .query((rs, row) -> new UserAccount(rs.getString(1), rs.getString(2), rs.getString(3)))
                .optional();
    }
}
