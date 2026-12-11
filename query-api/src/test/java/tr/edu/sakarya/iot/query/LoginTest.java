package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.sakarya.iot.query.auth.AuthController;
import tr.edu.sakarya.iot.query.auth.UserAccount;

class LoginTest extends ApiTestBase {

    private static final String PASSWORD = "dogru-parola-123";

    @Autowired
    private JsonMapper json;

    @MockitoSpyBean
    private PasswordEncoder encoder;

    @BeforeEach
    void setUp() {
        String hash = encoder.encode(PASSWORD);   // stub ifadesinin içinde casus çağrılmaz
        when(users.findByUsername("viewer")).thenReturn(Optional.of(new UserAccount("viewer", hash, "VIEWER")));
        when(users.findByUsername("yok")).thenReturn(Optional.empty());
        when(devices.findAll()).thenReturn(List.of());
    }

    private MvcResult login(String user, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user + "\",\"password\":\"" + password + "\"}"))
                .andReturn();
    }

    @Test
    void dogru_parola_sureli_belirtec_ve_rol_dondurur_belirtec_calisir() throws Exception {
        MvcResult result = login("viewer", PASSWORD);

        assertEquals(200, result.getResponse().getStatus());
        JsonNode body = json.readTree(result.getResponse().getContentAsString());
        assertEquals("Bearer", body.get("tokenType").stringValue());
        assertEquals(3600, body.get("expiresIn").longValue());
        assertEquals("VIEWER", body.get("role").stringValue());
        mvc.perform(get("/api/devices").header("Authorization", "Bearer " + body.get("token").stringValue()))
                .andExpect(status().isOk());
    }

    @Test
    void yanlis_parola_ve_olmayan_kullanici_ayni_yaniti_alir() throws Exception {
        MvcResult wrong = login("viewer", "yanlis-parola-999");
        MvcResult unknown = login("yok", "yanlis-parola-999");

        assertEquals(401, wrong.getResponse().getStatus());
        assertEquals(401, unknown.getResponse().getStatus());
        assertEquals(wrong.getResponse().getContentAsString(), unknown.getResponse().getContentAsString());
    }

    @Test
    void olmayan_kullanicida_da_ayni_maliyette_bir_bcrypt_karsilastirmasi_yapilir() throws Exception {
        clearInvocations(encoder);

        login("yok", "herhangi-parola-1");

        verify(encoder, times(1)).matches(eq("herhangi-parola-1"), argThat(hash -> hash.startsWith("$2a$10$")));
    }

    @Test
    void olmayan_kullanici_yaniti_yanlis_paroladan_belirgin_hizli_degil() throws Exception {
        for (int i = 0; i < 3; i++) {   // ısınma
            login("viewer", "yanlis-parola-999");
            login("yok", "yanlis-parola-999");
        }
        long wrong = medianMillis("viewer");
        long unknown = medianMillis("yok");

        // Sahte karşılaştırma olmasaydı "yok" yanıtı BCrypt süresi kadar (onlarca ms) kısalırdı
        assertTrue(unknown * 2 > wrong, "olmayan kullanıcı " + unknown + " ms, yanlış parola " + wrong + " ms");
        assertTrue(wrong * 2 > unknown, "olmayan kullanıcı " + unknown + " ms, yanlış parola " + wrong + " ms");
    }

    private long medianMillis(String user) throws Exception {
        long[] samples = new long[7];
        for (int i = 0; i < samples.length; i++) {
            long start = System.nanoTime();
            login(user, "yanlis-parola-999");
            samples[i] = (System.nanoTime() - start) / 1_000_000;
        }
        Arrays.sort(samples);
        return samples[samples.length / 2];
    }

    @Test
    void cok_uzun_parola_500_degil_400() throws Exception {
        assertEquals(400, login("viewer", "a".repeat(90)).getResponse().getStatus());
    }

    @Test
    void bos_alan_400() throws Exception {
        assertEquals(400, login("", PASSWORD).getResponse().getStatus());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void parola_ve_ozet_metne_donusturmede_gorunmez() {
        assertFalse(new AuthController.LoginRequest("viewer", PASSWORD).toString().contains(PASSWORD));
        assertFalse(new UserAccount("viewer", "$2a$10$gizliozet", "VIEWER").toString().contains("gizliozet"));
        assertFalse(new AuthController.LoginResponse("gizli-belirtec", "Bearer", 1, "VIEWER").toString()
                .contains("gizli-belirtec"));
    }
}
