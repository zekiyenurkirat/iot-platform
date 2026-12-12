package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/**
 * API'nin metin alan HER girdisine (yol değişkeni, sorgu parametresi, gövde alanı) gerçek PostgreSQL ile bozuk
 * değerler gönderir: hiçbiri 5xx yanıtı üretmemeli (U11c, ZAP bulgusu B1: boş bayt 500 döndürüyordu).
 * Veritabanı sahte olsaydı bu hata görünmezdi; onu üreten PostgreSQL'dir.
 */
@Tag("entegrasyon")
@SpringBootTest(properties = {
        "server.ssl.enabled=false",
        "app.login.max-failures=100000",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
@AutoConfigureMockMvc
class HostileInputPostgresTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;

    private static final Map<String, String> VALUES = new LinkedHashMap<>();

    static {
        VALUES.put("boş bayt", "\u0000");
        VALUES.put("ortada boş bayt", "ab\u0000cd");
        VALUES.put("denetim karakteri", "ab\u0007cd");
        VALUES.put("eşsiz vekil karakter", "ab\ud800cd");
        VALUES.put("100 karakter", "a".repeat(100));
        VALUES.put("100 çok baytlı karakter", "ş".repeat(100));
        VALUES.put("5000 karakter", "a".repeat(5000));
    }

    private final List<String> serverErrors = new ArrayList<>();

    @Test
    void hicbir_metin_girdisi_sunucu_hatasi_uretmez() throws Exception {
        TestPostgres db = TestPostgres.get();
        JdbcClient jdbc = JdbcClient.create(new DriverManagerDataSource(db.jdbcUrl(TestPostgres.DATABASE),
                TestPostgres.ADMIN_USER, db.adminPassword()));
        String run = UUID.randomUUID().toString().substring(0, 8);
        String password = "Parola" + UUID.randomUUID().toString().replace("-", "");
        String admin = "b1-admin-" + run;
        jdbc.sql("INSERT INTO users (username, password_hash, role) VALUES (:u, crypt(:p, gen_salt('bf', 10)), 'ADMIN')")
                .param("u", admin).param("p", password).update();
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(login(admin, password))).andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + json.readTree(body).get("token").stringValue();

        for (var value : VALUES.entrySet()) {
            String v = value.getValue();
            String what = value.getKey();
            for (String path : List.of("/api/readings", "/api/alarms", "/api/duplicates")) {
                send(path + " deviceId", what, get(path).param("deviceId", v), bearer);
            }
            send("/api/devices/{id}/readings id", what, get("/api/devices/{id}/readings", v), bearer);
            send("/api/devices/{id}/latest id", what, get("/api/devices/{id}/latest", v), bearer);
            for (String name : List.of("from", "to", "page", "size")) {
                send("/api/alarms " + name, what, get("/api/alarms").param(name, v), bearer);
            }
            send("/api/readings limit", what, get("/api/readings").param("limit", v), bearer);
            for (String name : List.of("deviceId", "status", "page", "size")) {
                send("/api/alarm-events " + name, what, get("/api/alarm-events").param(name, v), bearer);
            }
            send("/api/duplicates cause", what, get("/api/duplicates").param("cause", v), bearer);
            // Gövde bilerek geçersiz (min > max): eşik tablosu değişmez
            send("PUT /api/thresholds/{sensorType} yol", what, put("/api/thresholds/{t}", v)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"minValue\":5,\"maxValue\":1}"), bearer);
            send("PUT /api/thresholds gövde minValue", what, put("/api/thresholds/TEMPERATURE")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("minValue", v, "maxValue", 1))), bearer);
            // Giriş: kullanıcı adı veritabanına gider; parola var olan bir kullanıcıda BCrypt'e gider
            send("POST /api/auth/login username", what, post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON).content(login(v, "yanlis-parola-1")), null);
            send("POST /api/auth/login password", what, post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON).content(login(admin, v)), null);
        }
        assertEquals(List.of(), serverErrors, "5xx üreten girdiler");
    }

    private String login(String username, String password) {
        return json.writeValueAsString(Map.of("username", username, "password", password));
    }

    private void send(String input, String what, MockHttpServletRequestBuilder request, String bearer) {
        if (bearer != null) {
            request.header("Authorization", bearer);
        }
        int status;
        try {
            status = mvc.perform(request).andReturn().getResponse().getStatus();
        } catch (Exception e) {
            // MockMvc, ele alınmayan istisnayı fırlatır; gerçek sunucu bunu 500 olarak döndürür
            status = 500;
        }
        if (status >= 500) {
            serverErrors.add(input + " = " + what + " -> " + status);
        }
    }
}
