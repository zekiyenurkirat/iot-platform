package tr.edu.sakarya.iot.query;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tr.edu.sakarya.iot.query.auth.TokenService;

/**
 * Veritabanı GERÇEKTEN kapalı (kimsenin dinlemediği bir port): sahte sınıf yok, gerçek bağlantı hatası oluşur. Giriş ve
 * okuma istekleri 500 değil 503 dönmeli ve iç ayrıntı sızdırmamalı.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:1/iotdb",
        "server.ssl.enabled=false",
        "spring.datasource.password=yalnizca-test",
        "spring.datasource.hikari.connection-timeout=1000",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
@AutoConfigureMockMvc
class DatabaseDownTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TokenService tokens;

    @Test
    void veritabani_kapaliyken_giris_503_ve_anlamli_ileti() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"herhangi-parola-1\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.detail").value(containsString("Veritabanına ulaşılamıyor")))
                .andExpect(content().string(not(containsString("jdbc"))))
                .andExpect(content().string(not(containsString("Exception"))));
    }

    @Test
    void veritabani_kapaliyken_okuma_istegi_de_503() throws Exception {
        mvc.perform(get("/api/devices").header("Authorization", "Bearer " + tokens.issue("viewer", "VIEWER")))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void veritabani_kapaliyken_belirtecsiz_istek_yine_401() throws Exception {
        mvc.perform(get("/api/devices")).andExpect(status().isUnauthorized());
    }
}
