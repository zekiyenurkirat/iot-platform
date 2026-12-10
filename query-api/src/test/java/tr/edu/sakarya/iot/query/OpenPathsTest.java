package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tr.edu.sakarya.iot.query.auth.TokenService;
import tr.edu.sakarya.iot.query.device.DeviceRepository;

/**
 * Belirteçsiz açık kalan yollar yalnızca giriş ve Swagger'dır. Gerçek sunucuda sınanır: çatının kendiliğinden eklediği
 * adresler (koruma bilgisi, /logout) ve hata yönlendirmesi MockMvc'de görünmeyebilir.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "DB_PORT=1",
        "server.ssl.enabled=false",
        "spring.datasource.password=yalnizca-test",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
class OpenPathsTest {

    @LocalServerPort
    private int port;
    @Autowired
    private TokenService tokens;
    @MockitoBean
    private DeviceRepository devices;

    private record Response(int status, String authenticateHeader) {
    }

    private Response call(String method, String path, String token, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + path).toURL().openConnection();
        c.setInstanceFollowRedirects(false);
        c.setRequestMethod(method);
        if (token != null) {
            c.setRequestProperty("Authorization", "Bearer " + token);
        }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        }
        Response response = new Response(c.getResponseCode(), c.getHeaderField("WWW-Authenticate"));
        c.disconnect();
        return response;
    }

    @Test
    void giris_ve_swagger_disinda_belirtecsiz_acik_yol_yoktur() throws IOException {
        List<String> acik = new ArrayList<>();
        for (String istek : List.of(
                "GET /.well-known/oauth-protected-resource", "GET /.well-known/oauth-protected-resource/api/devices",
                "GET /.well-known/openid-configuration", "GET /error", "POST /error", "GET /logout", "POST /logout",
                "GET /login", "GET /", "GET /favicon.ico", "GET /actuator", "GET /actuator/health", "GET /v3/api-docs.yaml",
                "GET /api/devices", "GET /api/auth/login", "PUT /api/auth/login", "GET /api/stats", "GET /api/yok")) {
            String[] parca = istek.split(" ");
            int status = call(parca[0], parca[1], null, null).status();
            if (status != 401) {
                acik.add(istek + " -> " + status);
            }
        }

        assertEquals(List.of(), acik, "belirteçsiz 401 dönmesi gereken yollar");
    }

    @Test
    void giris_ve_swagger_acik_kalir() throws IOException {
        assertEquals(400, call("POST", "/api/auth/login", null, "{}").status(), "giriş denetleyiciye ulaşır");
        assertEquals(200, call("GET", "/v3/api-docs", null, null).status());
        assertEquals(200, call("GET", "/v3/api-docs/swagger-config", null, null).status());
        assertEquals(200, call("GET", "/swagger-ui/index.html", null, null).status());
        assertEquals(302, call("GET", "/swagger-ui.html", null, null).status());
    }

    @Test
    void yanit_basligi_kapali_bir_adrese_yonlendirmez() throws IOException {
        String header = call("GET", "/api/devices", null, null).authenticateHeader();

        assertEquals("Bearer", header);
        assertFalse(call("GET", "/api/devices", "bozuk-belirtec", null).authenticateHeader().contains("resource_metadata"));
    }

    @Test
    void gercek_sunucu_hatasi_401_e_donusmez() throws IOException {
        when(devices.findAll()).thenThrow(new BadSqlGrammarException("sorgu", "SELECT yok", new SQLException("yok", "42703")));

        assertEquals(500, call("GET", "/api/devices", tokens.issue("viewer", "VIEWER"), null).status());
    }
}
