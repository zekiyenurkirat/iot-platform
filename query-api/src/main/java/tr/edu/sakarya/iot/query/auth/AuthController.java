package tr.edu.sakarya.iot.query.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger LOG = LoggerFactory.getLogger(AuthController.class);

    private final LoginService loginService;
    private final TokenService tokenService;

    public AuthController(LoginService loginService, TokenService tokenService) {
        this.loginService = loginService;
        this.tokenService = tokenService;
    }

    /** {@link #toString()} parolayı gizler. */
    public record LoginRequest(@NotBlank @Size(max = 50) String username, @NotBlank @Size(max = 100) String password) {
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
    @Operation(summary = "Giriş yapar ve süreli bir JWT döndürür")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        UserAccount user = loginService.authenticate(request.username(), request.password())
                .orElseThrow(() -> {
                    LOG.info("Başarısız giriş denemesi");   // kullanıcı adı yazılmaz: parola yanlışlıkla ad alanına girilebilir
                    return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Kullanıcı adı veya parola hatalı");
                });
        return new LoginResponse(tokenService.issue(user.username(), user.role()), "Bearer", tokenService.ttlSeconds(),
                user.role());
    }
}
