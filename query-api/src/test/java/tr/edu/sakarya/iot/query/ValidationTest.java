package tr.edu.sakarya.iot.query;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.query.reading.Reading;

/** Sınırlar (2. raporun T4 senaryosu: sınır üstü boyut reddedilir), geçersiz girdiler ve olmayan kayıtlar. */
class ValidationTest extends ApiTestBase {

    private static final Instant T = Instant.parse("2000-01-01T00:00:00Z");
    private static final Reading READING = new Reading(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"),
            "sensor-001", SensorType.TEMPERATURE, "C", 21.5, T, T.plusSeconds(1));

    @BeforeEach
    void setUp() {
        when(devices.exists("sensor-001")).thenReturn(true);
        when(devices.exists("yok")).thenReturn(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/devices/sensor-001/readings?size=101", "/api/devices/sensor-001/readings?size=0",
            "/api/devices/sensor-001/readings?page=-1", "/api/readings?limit=201", "/api/readings?limit=0",
            "/api/alarms?size=101", "/api/alarms?from=2000-01-02T00:00:00Z&to=2000-01-01T00:00:00Z",
            "/api/devices/sensor-001/readings?from=dun"})
    void sinir_disi_ya_da_gecersiz_parametre_400_ve_sorgu_yapilmaz(String path) throws Exception {
        mvc.perform(get(path).header("Authorization", viewer())).andExpect(status().isBadRequest());

        verify(readings, never()).findByDevice(anyString(), any(), any(), anyInt(), anyLong());
        verify(readings, never()).findLastRecorded(any(), anyInt());
        verify(alarms, never()).find(any(), any(), any(), anyInt(), anyLong());
    }

    @Test
    void sinir_degerleri_kabul_edilir_ve_sayfa_konumu_dogru_hesaplanir() throws Exception {
        when(readings.findByDevice(eq("sensor-001"), isNull(), isNull(), eq(100), eq(200L))).thenReturn(List.of(READING));
        when(readings.countByDevice("sensor-001", null, null)).thenReturn(201L);

        mvc.perform(get("/api/devices/sensor-001/readings?page=2&size=100").header("Authorization", viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.totalItems").value(201))
                .andExpect(jsonPath("$.items[0].eventId").value(READING.eventId().toString()))
                .andExpect(jsonPath("$.items[0].measuredAt").value("2000-01-01T00:00:00Z"));
        mvc.perform(get("/api/readings?limit=200").header("Authorization", viewer())).andExpect(status().isOk());
    }

    @Test
    void son_kaydedilen_okumalar_varsayilan_50_ve_cihaz_filtresi() throws Exception {
        when(readings.findLastRecorded(null, 50)).thenReturn(List.of(READING));
        when(readings.findLastRecorded("sensor-001", 5)).thenReturn(List.of(READING));

        mvc.perform(get("/api/readings").header("Authorization", viewer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].deviceId").value("sensor-001"));
        mvc.perform(get("/api/readings?deviceId=sensor-001&limit=5").header("Authorization", viewer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].unit").value("C"));
        verify(readings).findLastRecorded("sensor-001", 5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/devices/yok/readings", "/api/devices/yok/latest", "/api/readings?deviceId=yok"})
    void olmayan_cihaz_404(String path) throws Exception {
        mvc.perform(get(path).header("Authorization", viewer())).andExpect(status().isNotFound());
    }

    @Test
    void okumasi_olmayan_cihazin_son_degeri_404() throws Exception {
        when(readings.latestByDevice("sensor-001")).thenReturn(Optional.empty());

        mvc.perform(get("/api/devices/sensor-001/latest").header("Authorization", viewer()))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"minValue\":50,\"maxValue\":10}", "{\"minValue\":10,\"maxValue\":10}",
            "{\"minValue\":10}", "{}", "bozuk"})
    void gecersiz_esik_400_ve_guncelleme_yapilmaz(String body) throws Exception {
        mvc.perform(put("/api/thresholds/TEMPERATURE").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        verify(thresholds, never()).update(any(), anyDouble(), anyDouble());
    }

    @Test
    void bilinmeyen_sensor_tipi_400() throws Exception {
        mvc.perform(put("/api/thresholds/PRESSURE").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"minValue\":1,\"maxValue\":2}"))
                .andExpect(status().isBadRequest());
    }
}
