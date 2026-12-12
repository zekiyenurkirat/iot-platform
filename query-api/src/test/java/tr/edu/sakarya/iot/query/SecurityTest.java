package tr.edu.sakarya.iot.query;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.query.threshold.Threshold;
import tr.edu.sakarya.iot.query.threshold.ThresholdChange;

/** Kimlik doğrulama ve yetki: 2. raporun T1, T2, T3 senaryoları. */
class SecurityTest extends ApiTestBase {

    private static final String UPDATE = "{\"minValue\":10,\"maxValue\":50}";

    @ParameterizedTest
    @ValueSource(strings = {"/api/devices", "/api/devices/x/readings", "/api/devices/x/latest", "/api/readings",
            "/api/alarms", "/api/thresholds", "/api/duplicates", "/api/stats", "/api/rejected-messages",
            "/api/alarm-events"})
    void belirtecsiz_istek_401(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void imzasi_bozulmus_belirtec_401() throws Exception {
        String token = tokens.issue("viewer", "VIEWER");
        int i = token.lastIndexOf('.') + 5;
        String bozuk = token.substring(0, i) + (token.charAt(i) == 'A' ? 'B' : 'A') + token.substring(i + 1);

        mvc.perform(get("/api/devices").header("Authorization", "Bearer " + bozuk)).andExpect(status().isUnauthorized());
    }

    @Test
    void suresi_dolmus_belirtec_401() throws Exception {
        // Spring 60 sn saat kayması payı tanır; süre bunun ötesinde dolmuş olmalı
        String expired = token(jwtEncoder, issuer(), Instant.now().minusSeconds(180));

        mvc.perform(get("/api/devices").header("Authorization", "Bearer " + expired)).andExpect(status().isUnauthorized());
    }

    @Test
    void baska_anahtarla_imzalanmis_belirtec_401() throws Exception {
        var otherKey = new SecretKeySpec("baska-bir-anahtar-0123456789abcdefgh".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        String forged = token(new NimbusJwtEncoder(new ImmutableSecret<>(otherKey)), issuer(), Instant.now().plusSeconds(600));

        mvc.perform(get("/api/devices").header("Authorization", "Bearer " + forged)).andExpect(status().isUnauthorized());
    }

    @Test
    void baska_yayincinin_belirteci_401() throws Exception {
        String foreign = token(jwtEncoder, "baska-servis", Instant.now().plusSeconds(600));

        mvc.perform(get("/api/devices").header("Authorization", "Bearer " + foreign)).andExpect(status().isUnauthorized());
    }

    @Test
    void viewer_okuyabilir() throws Exception {
        when(devices.findAll()).thenReturn(List.of());

        mvc.perform(get("/api/devices").header("Authorization", viewer())).andExpect(status().isOk());
    }

    @Test
    void viewer_esik_guncelleyemez_403() throws Exception {
        mvc.perform(put("/api/thresholds/TEMPERATURE").header("Authorization", viewer())
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(thresholds, never()).update(any(), anyDouble(), anyDouble());
    }

    @Test
    void admin_esik_guncelleyebilir() throws Exception {
        when(thresholds.update(SensorType.TEMPERATURE, 10, 50))
                .thenReturn(Optional.of(new ThresholdChange(10, 45,
                        new Threshold(SensorType.TEMPERATURE, 10, 50, Instant.parse("2000-01-01T00:00:00Z")))));

        mvc.perform(put("/api/thresholds/TEMPERATURE").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxValue").value(50.0));
    }

    @Test
    void tanimsiz_yol_kimliksiz_401_kimlikli_ise_api_disinda_403_api_icinde_404() throws Exception {
        mvc.perform(get("/gizli")).andExpect(status().isUnauthorized());
        mvc.perform(get("/gizli").header("Authorization", admin())).andExpect(status().isForbidden());
        mvc.perform(get("/api/yok").header("Authorization", viewer())).andExpect(status().isNotFound());
    }

    @Test
    void api_tanimi_ve_swagger_belirtecsiz_aciktir_ve_bearer_semasi_tanimlidir() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
