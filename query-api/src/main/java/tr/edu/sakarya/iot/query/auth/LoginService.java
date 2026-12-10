package tr.edu.sakarya.iot.query.auth;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Kullanıcı adı ve parola doğrulaması.
 *
 * <p>Zamanlama koruması: kullanıcı yoksa da aynı maliyette bir BCrypt karşılaştırması yapılır (sahte özetle). Aksi halde
 * "olmayan kullanıcı" yanıtı belirgin biçimde hızlı olur ve saldırgan hangi kullanıcı adlarının var olduğunu yanıt
 * süresinden öğrenebilirdi.
 */
@Service
public class LoginService {

    /** BCrypt en çok 72 bayt kullanır. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String dummyHash;

    public LoginService(UserRepository users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    /** @return kimlik doğruysa kullanıcı, değilse boş (neden ayrımı dışarıya verilmez) */
    public Optional<UserAccount> authenticate(String username, String password) {
        Optional<UserAccount> user = users.findByUsername(username);
        String hash = user.map(UserAccount::passwordHash).orElse(dummyHash);
        boolean tooLong = password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
        // Her durumda tam bir karşılaştırma yapılır (süre kullanıcının varlığına ya da parola uzunluğuna bağlı olmasın)
        boolean matches = encoder.matches(tooLong ? "x" : password, hash);
        return user.filter(account -> matches && !tooLong);
    }
}
