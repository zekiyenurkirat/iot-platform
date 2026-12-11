package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import tr.edu.sakarya.iot.query.auth.UserAccount;

/** Girişte deneme sınırı HTTP düzeyinde: 5 yanlış, sonra 429 + Retry-After. */
@TestPropertySource(properties = {"app.login.max-failures=5", "app.login.lock-seconds=60"})
class LoginLockTest extends ApiTestBase {

    @Autowired
    private PasswordEncoder encoder;

    private MockHttpServletResponse login(String user, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .header("Origin", "http://localhost:5173")
                        .content("{\"username\":\"" + user + "\",\"password\":\"" + password + "\"}"))
                .andReturn().getResponse();
    }

    private void account(String name) {
        String hash = encoder.encode("dogru-parola-123");
        when(users.findByUsername(name)).thenReturn(Optional.of(new UserAccount(name, hash, "VIEWER")));
    }

    @Test
    void bes_yanlistan_sonra_dogru_parola_da_429_ve_veritabanina_gidilmez() throws Exception {
        account("kilit-var");
        for (int i = 0; i < 5; i++) {
            assertEquals(401, login("kilit-var", "yanlis-parola-1").getStatus(), "deneme " + (i + 1));
        }
        clearInvocations(users);

        MockHttpServletResponse locked = login("kilit-var", "dogru-parola-123");

        assertEquals(429, locked.getStatus());
        long retryAfter = Long.parseLong(locked.getHeader("Retry-After"));
        assertTrue(retryAfter > 50 && retryAfter <= 60, "Retry-After=" + retryAfter);
        assertTrue(locked.getHeader("Access-Control-Expose-Headers").contains("Retry-After"), "arayüz okuyabilmeli");
        verify(users, never()).findByUsername(anyString());
    }

    @Test
    void olmayan_kullanici_da_ayni_bicimde_engellenir() throws Exception {
        when(users.findByUsername("kilit-yok")).thenReturn(Optional.empty());
        account("kilit-var-2");
        for (int i = 0; i < 5; i++) {
            login("kilit-yok", "yanlis-parola-1");
            login("kilit-var-2", "yanlis-parola-1");
        }

        MockHttpServletResponse unknown = login("kilit-yok", "x-parola-123456");
        MockHttpServletResponse known = login("kilit-var-2", "x-parola-123456");

        assertEquals(429, unknown.getStatus());
        assertEquals(429, known.getStatus());
        assertEquals(strip(known.getContentAsString()), strip(unknown.getContentAsString()));
    }

    private static String strip(String body) {
        return body.replaceAll("\\d+ saniye", "N saniye");
    }

    @Test
    void denetim_karakterli_kullanici_adi_da_sayilir_ve_engellenir() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertEquals(400, login("kilit\\u0000", "yanlis-parola-1").getStatus(), "deneme " + (i + 1));
        }
        assertEquals(429, login("kilit\\u0000", "yanlis-parola-1").getStatus());
        verify(users, never()).findByUsername(anyString());
    }

    @Test
    void yetmis_iki_bayti_asan_parola_da_sayilir_ve_engellenir() throws Exception {
        account("uzun-parolali");
        for (int i = 0; i < 5; i++) {
            assertEquals(400, login("uzun-parolali", "a".repeat(73)).getStatus(), "deneme " + (i + 1));
        }
        assertEquals(429, login("uzun-parolali", "dogru-parola-123").getStatus());
        verify(users, never()).findByUsername(anyString());
    }

    @Test
    void basarili_giris_sayaci_sifirlar() throws Exception {
        account("sifirlanan");
        for (int i = 0; i < 4; i++) {
            login("sifirlanan", "yanlis-parola-1");
        }
        assertEquals(200, login("sifirlanan", "dogru-parola-123").getStatus());
        for (int i = 0; i < 4; i++) {
            assertEquals(401, login("sifirlanan", "yanlis-parola-1").getStatus());
        }
    }

    @Test
    void veritabani_hatasi_yanlis_parola_sayilmaz() throws Exception {
        when(users.findByUsername("db-yok")).thenThrow(new DataAccessResourceFailureException("bağlantı yok (sahte)"));
        for (int i = 0; i < 12; i++) {
            assertEquals(503, login("db-yok", "herhangi-parola-1").getStatus(), "deneme " + (i + 1));
        }
    }
}
