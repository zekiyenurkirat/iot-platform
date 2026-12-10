package tr.edu.sakarya.iot.query.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Yetkilendirme: belirteçsiz açık yollar yalnızca giriş ve Swagger; eşik güncelleme ile reddedilen mesajlar yalnızca
 * ADMIN; diğer {@code /api/**} ADMIN ve VIEWER; tanımlanmayan her yol kapalı. Oturum ve çerez yoktur (belirteç
 * Authorization başlığında taşınır), bu yüzden CSRF koruması ve {@code /logout} kapalıdır.
 */
@Configuration
public class SecurityConfig {

    /** V3 göçündeki özetlerle aynı BCrypt maliyeti (gen_salt('bf', 10)). */
    public static final int BCRYPT_STRENGTH = 10;

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(BCRYPT_STRENGTH);
    }

    /**
     * Spring Security, kaynak sunucusu açıkken {@code /.well-known/oauth-protected-resource} adresini (RFC 9728)
     * belirteçsiz yayımlar ve bunun kapatma ayarı yoktur. Bu yüzden {@code /.well-known/**} kaynak sunucusu OLMAYAN
     * ayrı bir zincire alınır: yayımlayan süzgeç bu zincirde bulunmaz, her istek 401 alır.
     */
    @Bean
    @Order(1)
    SecurityFilterChain wellKnownClosed(HttpSecurity http) throws Exception {
        http.securityMatcher("/.well-known/**")
                .csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests.anyRequest().denyAll())
                .exceptionHandling(handling -> handling.authenticationEntryPoint(unauthorizedEntryPoint()));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
        AuthenticationEntryPoint unauthorized = unauthorizedEntryPoint();
        AccessDeniedHandler forbidden = (request, response, failure) -> {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            problem(response, "Forbidden", HttpServletResponse.SC_FORBIDDEN, "Bu işlem için yetkiniz yok");
        };

        http.csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)   // aksi halde /logout belirteçsiz 302 döner
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        // Yalnızca sunucunun kendi hata yönlendirmesi; /error'a doğrudan istek kapalıdır
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.PUT, "/api/thresholds/**").hasRole("ADMIN")
                        .requestMatchers("/api/rejected-messages/**").hasRole("ADMIN")   // ham mesaj gövdesi içerir
                        .requestMatchers("/api/**").hasAnyRole("ADMIN", "VIEWER")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter()))
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden));
        return http.build();
    }

    /** 401: WWW-Authenticate başlığını (RFC 6750) Spring yazar; gövdeyi problem+json olarak biz ekleriz. */
    private static AuthenticationEntryPoint unauthorizedEntryPoint() {
        BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (request, response, failure) -> {
            bearer.commence(request, response, failure);
            // Başlık kapalı olan koruma bilgisi adresine yönlendirmesin: resource_metadata parametresi çıkarılır
            String header = response.getHeader(HttpHeaders.WWW_AUTHENTICATE);
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE,
                    header.replaceAll(",? *resource_metadata=\"[^\"]*\"", "").replace("Bearer,", "Bearer"));
            problem(response, "Unauthorized", response.getStatus(), "Geçerli bir belirteç gerekli");
        };
    }

    /** Belirteçteki "role" talebi Spring yetkisine çevrilir: ADMIN → ROLE_ADMIN. */
    private static JwtAuthenticationConverter roleConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        List<String> origins = properties.cors().allowedOrigins();
        if (origins.contains("*")) {
            throw new IllegalStateException("CORS_ALLOWED_ORIGINS için '*' kullanılamaz; kaynakları tek tek yazın");
        }
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        cors.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER));   // arayüz engel süresini okuyabilsin
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }

    private static void problem(HttpServletResponse response, String title, int status, String detail) throws IOException {
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"detail\":\"" + detail + "\"}");
    }
}
