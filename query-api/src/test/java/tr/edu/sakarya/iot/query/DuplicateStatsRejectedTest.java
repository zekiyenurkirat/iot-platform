package tr.edu.sakarya.iot.query;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.query.duplicate.DuplicateCause;
import tr.edu.sakarya.iot.query.duplicate.DuplicateEvent;
import tr.edu.sakarya.iot.query.rejected.RejectedMessage;
import tr.edu.sakarya.iot.query.stats.Totals;

/** V5 uç noktaları: varsayılan neden filtresi, ana sayının tanımı, "reddedilen"in kapsamı ve yetki. */
class DuplicateStatsRejectedTest extends ApiTestBase {

    private static final Instant T = Instant.parse("2000-01-01T00:00:00Z");

    @ParameterizedTest
    @CsvSource({"'',TEKRAR_GONDERIM", "?cause=YENIDEN_OKUMA,YENIDEN_OKUMA", "?cause=BILINMIYOR,BILINMIYOR"})
    void mukerrer_listesi_varsayilan_olarak_yalnizca_tekrar_gonderimi_sorgular(String query, DuplicateCause expected)
            throws Exception {
        when(duplicates.find(expected, null, 20, 0)).thenReturn(List.of(new DuplicateEvent(UUID.randomUUID(), "sensor-001",
                expected, T, SensorType.TEMPERATURE, "C", 21.5, T, "sensor.readings", 1, 7, T)));
        when(duplicates.count(expected, null)).thenReturn(1L);

        mvc.perform(get("/api/duplicates" + query).header("Authorization", viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].cause").value(expected.name()))
                .andExpect(jsonPath("$.items[0].offset").value(7));
    }

    @Test
    void cause_hepsi_filtre_uygulamaz() throws Exception {
        mvc.perform(get("/api/duplicates?cause=HEPSI").header("Authorization", viewer())).andExpect(status().isOk());

        verify(duplicates).find(null, null, 20, 0);
        verify(duplicates).count(null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/duplicates?cause=HATA", "/api/duplicates?size=101", "/api/duplicates?page=-1"})
    void gecersiz_parametre_400(String path) throws Exception {
        mvc.perform(get(path).header("Authorization", viewer())).andExpect(status().isBadRequest());

        verify(duplicates, never()).find(any(), any(), anyInt(), anyLong());
    }

    @Test
    void olmayan_cihaz_404() throws Exception {
        mvc.perform(get("/api/duplicates?deviceId=yok").header("Authorization", viewer())).andExpect(status().isNotFound());
    }

    @Test
    void ana_engellenen_mukerrer_sayisi_yalnizca_tekrar_gonderimdir() throws Exception {
        when(stats.totals()).thenReturn(new Totals(100, 10, 7, 2, T));
        when(stats.duplicatesByCause()).thenReturn(Map.of(DuplicateCause.TEKRAR_GONDERIM, 5L,
                DuplicateCause.YENIDEN_OKUMA, 900L, DuplicateCause.BILINMIYOR, 30L));

        mvc.perform(get("/api/stats").header("Authorization", viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blockedDuplicates").value(5))
                .andExpect(jsonPath("$.duplicatesByCause.YENIDEN_OKUMA").value(900))
                .andExpect(jsonPath("$.rejectedByProcessingService").value(2))
                .andExpect(jsonPath("$.readings").value(100))
                .andExpect(jsonPath("$.lastRecordedAt").value("2000-01-01T00:00:00Z"));
    }

    @Test
    void reddedilenler_yalnizca_admine_aciktir() throws Exception {
        when(rejectedMessages.find(20, 0)).thenReturn(List.of(
                new RejectedMessage(1, "sensor.readings", 0, 4, null, "neden", "{bozuk", T)));
        when(rejectedMessages.count()).thenReturn(1L);

        mvc.perform(get("/api/rejected-messages").header("Authorization", viewer())).andExpect(status().isForbidden());
        verify(rejectedMessages, never()).find(anyInt(), anyLong());

        mvc.perform(get("/api/rejected-messages").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].payload").value("{bozuk"));
        mvc.perform(get("/api/rejected-messages?size=101").header("Authorization", admin()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void api_belgesi_reddedilenin_yalnizca_isleme_servisine_ait_oldugunu_soyler() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/stats'].get.description").value(containsString("yalnızca işleme")))
                .andExpect(jsonPath("$.paths['/api/rejected-messages'].get.description")
                        .value(containsString("Yalnızca işleme")));
    }
}
