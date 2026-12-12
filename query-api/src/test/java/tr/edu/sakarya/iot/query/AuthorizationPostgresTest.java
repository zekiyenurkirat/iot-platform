package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/**
 * Y9: 401 ve 403, sahte depo olmadan. Kullanıcılar V3 göçünün oluşturduğu {@code admin} ve {@code viewer}'dır;
 * belirteçler gerçek girişle alınır.
 */
@Tag("entegrasyon")
@SpringBootTest(properties = {
        "server.ssl.enabled=false",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
@AutoConfigureMockMvc
class AuthorizationPostgresTest {

    private static final String[] PROTECTED = {"/api/devices", "/api/readings", "/api/alarms", "/api/thresholds",
            "/api/duplicates", "/api/stats", "/api/rejected-messages", "/api/alarm-events"};
    private static final String NEW_LIMITS = "{\"minValue\":-5,\"maxValue\":99}";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;

    private int login(String username, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    private String token(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("token").stringValue();
    }

    private int status(String path, String authorization) throws Exception {
        var request = get(path);
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    private static String temperatureLimits() throws SQLException {
        try (Connection c = TestPostgres.get().admin(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT min_value || '/' || max_value FROM thresholds "
                     + "WHERE sensor_type = 'TEMPERATURE'")) {
            rs.next();
            return rs.getString(1);
        }
    }

    @Test
    void belirtecsiz_ve_bozuk_belirtecle_her_korumali_yol_401() throws Exception {
        String viewer = token("viewer", TestPostgres.get().viewerLoginPassword());
        int i = viewer.lastIndexOf('.') + 5;
        String tampered = viewer.substring(0, i) + (viewer.charAt(i) == 'A' ? 'B' : 'A') + viewer.substring(i + 1);
        for (String path : PROTECTED) {
            assertEquals(401, status(path, null), path + " belirteçsiz");
            assertEquals(401, status(path, tampered), path + " imzası bozuk belirteç");
        }
    }

    @Test
    void yanlis_parola_ve_olmayan_kullanici_401() throws Exception {
        assertEquals(401, login("viewer", "yanlis-parola-123"));
        assertEquals(401, login("boyle-biri-yok", "yanlis-parola-123"));
    }

    @Test
    void viewer_okur_ama_esik_degistiremez_ve_reddedilenleri_goremez() throws Exception {
        String viewer = token("viewer", TestPostgres.get().viewerLoginPassword());
        String admin = token("admin", TestPostgres.get().adminLoginPassword());
        String before = temperatureLimits();

        assertEquals(200, status("/api/readings", viewer));
        assertEquals(403, mvc.perform(put("/api/thresholds/TEMPERATURE").header("Authorization", viewer)
                .contentType(MediaType.APPLICATION_JSON).content(NEW_LIMITS)).andReturn().getResponse().getStatus());
        assertEquals(403, status("/api/rejected-messages", viewer));
        assertEquals(before, temperatureLimits(), "403 alan istek eşiği değiştirmedi");
        assertEquals(200, status("/api/rejected-messages", admin), "aynı yol ADMIN için açık");
        System.out.println("Y9 | 7 korumali yol: belirtecsiz ve bozuk belirtecle 401; VIEWER: PUT esik 403, reddedilenler 403");
    }
}
