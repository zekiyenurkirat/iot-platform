package tr.edu.sakarya.iot.query.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger LOG = LoggerFactory.getLogger(AuthController.class);

    private static final Pattern CONTROL_CHARACTER = Pattern.compile("\\p{Cc}");
    /** BCrypt parolanın yalnızca ilk 72 baytını kullanır; uzunu sessizce kesilmesin diye reddedilir. */
    private static final int MAX_PASSWORD_BYTES = 72;
    private final LoginService loginService;
    private final TokenService tokenService;
    private final LoginAttempts attempts;

    public AuthController(LoginService loginService, TokenService tokenService, LoginAttempts attempts) {
        this.loginService = loginService;
        this.tokenService = tokenService;
        this.attempts = attempts;
    }

    /** {@link #toString()} parolayı gizler. */
    public record LoginRequest(@NotBlank @Size(max = 50) String username, @NotBlank String password) {
        @Override
        public String toString() {
            return "LoginRequest[username=" + username + ", password=****]";
        }
    }

    public record LoginResponse(String token, String tokenType, long expiresIn, String role) {
        @Override
        public String toString() {
            return "LoginResponse[token=****, tokenType=" + tokenType + ", expiresIn=" + expiresIn + ", role=" + role + "]";
        }
    }

    @PostMapping("/login")
    @SecurityRequirements   // Swagger'da bu uç belirteç istemez
    @Operation(summary = "Giriş yapar ve süreli bir JWT döndürür",
            description = "Aynı adla art arda yanlış denemeden sonra geçici olarak 429 döner (Retry-After, saniye).")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        attempts.tryAcquire(request.username()).ifPresent(remaining -> {
            throw tooMany(remaining);
        });
        // Denetim karakteri (ör. boş bayt) veritabanına gönderilmez. Deneme yukarıda sayıldı: bu istekler de sınıra takılır
        if (CONTROL_CHARACTER.matcher(request.username()).find()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kullanıcı adı denetim karakteri içeremez");
        }
        // Sınır karakterle değil baytla: Türkçe harf UTF-8'de 2 bayttır. Bu deneme de yukarıda sayıldı
        if (request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parola en fazla 72 bayt olabilir");
        }
        Optional<UserAccount> found;
        try {
            found = loginService.authenticate(request.username(), request.password());
        } catch (RuntimeException e) {
            attempts.release(request.username());   // ör. veritabanı yok: yanlış parola sayılmaz
            throw e;
        }
        UserAccount user = found.orElseThrow(() -> {
            LOG.info("Başarısız giriş denemesi");   // kullanıcı adı yazılmaz: parola yanlışlıkla ad alanına girilebilir
            return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Kullanıcı adı veya parola hatalı");
        });
        attempts.succeeded(request.username());
        return new LoginResponse(tokenService.issue(user.username(), user.role()), "Bearer", tokenService.ttlSeconds(),
                user.role());
    }

    private static ErrorResponseException tooMany(Duration remaining) {
        long seconds = Math.max(1, (remaining.toMillis() + 999) / 1000);
        LOG.warn("Giriş engellendi: art arda çok fazla yanlış deneme");
        ErrorResponseException error = new ErrorResponseException(HttpStatus.TOO_MANY_REQUESTS,
                ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                        "Çok fazla hatalı deneme; " + seconds + " saniye sonra yeniden deneyin"), null);
        error.getHeaders().set(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
        return error;
    }
}
