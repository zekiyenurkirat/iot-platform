package tr.edu.sakarya.iot.query;

import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tr.edu.sakarya.iot.query.alarm.AlarmRepository;
import tr.edu.sakarya.iot.query.alarmevent.AlarmEventRepository;
import tr.edu.sakarya.iot.query.auth.TokenService;
import tr.edu.sakarya.iot.query.auth.UserRepository;
import tr.edu.sakarya.iot.query.config.JwtConfig;
import tr.edu.sakarya.iot.query.device.DeviceRepository;
import tr.edu.sakarya.iot.query.duplicate.DuplicateRepository;
import tr.edu.sakarya.iot.query.reading.ReadingRepository;
import tr.edu.sakarya.iot.query.rejected.RejectedMessageRepository;
import tr.edu.sakarya.iot.query.stats.StatsRepository;
import tr.edu.sakarya.iot.query.threshold.ThresholdRepository;

/**
 * Gerçek güvenlik, doğrulama ve JSON yapılandırmasıyla uygulama; veritabanı sınıfları sahtedir (Mockito). Veritabanı
 * gerekmez: bağlantı havuzu ilk sorguya kadar bağlanmaz. Parola ve anahtar yalnızca test değerleridir.
 */
@SpringBootTest(properties = {
        "DB_PORT=1",
        "server.ssl.enabled=false",
        "app.login.max-failures=1000",
        "spring.datasource.password=yalnizca-test",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
@AutoConfigureMockMvc
public abstract class ApiTestBase {

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected TokenService tokens;
    @Autowired
    protected JwtEncoder jwtEncoder;

    @MockitoBean
    protected UserRepository users;
    @MockitoBean
    protected DeviceRepository devices;
    @MockitoBean
    protected ReadingRepository readings;
    @MockitoBean
    protected AlarmRepository alarms;
    @MockitoBean
    protected AlarmEventRepository alarmEvents;
    @MockitoBean
    protected ThresholdRepository thresholds;
    @MockitoBean
    protected DuplicateRepository duplicates;
    @MockitoBean
    protected StatsRepository stats;
    @MockitoBean
    protected RejectedMessageRepository rejectedMessages;

    protected String viewer() {
        return "Bearer " + tokens.issue("viewer", "VIEWER");
    }

    protected String admin() {
        return "Bearer " + tokens.issue("admin", "ADMIN");
    }

    /** İsteğe göre yayıncısı ya da süresi farklı bir belirteç (olumsuz testler için). */
    protected static String token(JwtEncoder encoder, String issuer, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).subject("viewer")
                .issuedAt(expiresAt.minusSeconds(60)).expiresAt(expiresAt).claim("role", "VIEWER").build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    protected String issuer() {
        return JwtConfig.ISSUER;
    }
}
