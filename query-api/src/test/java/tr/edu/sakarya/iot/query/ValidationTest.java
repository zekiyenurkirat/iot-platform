package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tr.edu.sakarya.iot.query.auth.UserAccount;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.query.reading.Reading;

/** Sınırlar (2. raporun T4 senaryosu: sınır üstü boyut reddedilir), geçersiz girdiler ve olmayan kayıtlar. */
class ValidationTest extends ApiTestBase {

    private static final Instant T = Instant.parse("2000-01-01T00:00:00Z");
    private static final Reading READING = new Reading(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"),
            "sensor-001", SensorType.TEMPERATURE, "C", 21.5, T, T.plusSeconds(1));

    @Autowired
    private PasswordEncoder encoder;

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

    /** deviceId alan bütün uçlar × boş bayt, denetim karakteri, izinsiz karakter, boş ve çok uzun değer. */
    @Test
    void gecersiz_cihaz_adi_400_ve_veritabanina_gidilmez() throws Exception {
        for (String id : List.of("\u0000", "sensor\u0000", "sensor\u0007", "sensor 001", "a".repeat(65))) {
            for (MockHttpServletRequestBuilder request : List.of(
                    get("/api/devices/{id}/readings", id), get("/api/devices/{id}/latest", id),
                    get("/api/readings").param("deviceId", id), get("/api/alarms").param("deviceId", id),
                    get("/api/duplicates").param("deviceId", id))) {
                mvc.perform(request.header("Authorization", viewer())).andExpect(status().isBadRequest());
            }
        }
        mvc.perform(get("/api/readings?deviceId=").header("Authorization", viewer())).andExpect(status().isBadRequest());

        verify(devices, never()).exists(anyString());
        verify(alarms, never()).find(any(), any(), any(), anyInt(), anyLong());
        verify(duplicates, never()).find(any(), any(), anyInt(), anyLong());
    }

    @Test
    void en_uzun_gecerli_cihaz_adi_kabul_edilir() throws Exception {
        mvc.perform(get("/api/readings").param("deviceId", "a".repeat(64)).header("Authorization", viewer()))
                .andExpect(status().isNotFound());   // biçimi geçerli, böyle bir cihaz yok
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\u0000", "viewer\\u0000", "vie\\u0007wer", "satir\\nsonu", "sil\\u007f"})
    void kullanici_adinda_denetim_karakteri_400_ve_veritabanina_gidilmez(String jsonName) throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + jsonName + "\",\"password\":\"yanlis-parola-1\"}"))
                .andExpect(status().isBadRequest());

        verify(users, never()).findByUsername(anyString());
    }

    /** BCrypt'in kullandığı 72 baytın tamamı kabul edilir; sınır karakterle değil UTF-8 baytıyla ölçülür. */
    @ParameterizedTest
    @CsvSource({"a, 72", "ş, 36"})
    void tam_72_bayt_parola_kabul_edilir(String letter, int times) throws Exception {
        String password = letter.repeat(times);
        assertEquals(72, password.getBytes(StandardCharsets.UTF_8).length);
        String hash = encoder.encode(password);
        when(users.findByUsername("uzun")).thenReturn(Optional.of(new UserAccount("uzun", hash, "VIEWER")));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"uzun\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk());
    }

    /** 73 bayt: düzeltmeden önce, ilk 72 baytı doğru olan parola kabul ediliyordu. */
    @ParameterizedTest
    @CsvSource({"a, 72, a", "ş, 36, a", "a, 71, ş", "ş, 36, ş", "a, 100, a"})
    void yetmis_iki_bayti_asan_parola_400_ve_veritabanina_gidilmez(String letter, int times, String extra)
            throws Exception {
        String password = letter.repeat(times) + extra;

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"uzun\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isBadRequest());

        verify(users, never()).findByUsername(anyString());
    }

    @Test
    void cok_uzun_kullanici_adi_ve_parola_400() throws Exception {
        for (String body : List.of("{\"username\":\"" + "a".repeat(51) + "\",\"password\":\"yanlis-parola-1\"}",
                "{\"username\":\"viewer\",\"password\":\"" + "a".repeat(101) + "\"}")) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(users, never()).findByUsername(anyString());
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

    @ParameterizedTest
    @ValueSource(strings = {"status=HATA", "status=aktif", "size=101", "size=0", "page=-1", "deviceId=%00",
            "deviceId=iki%20kelime"})
    void gecersiz_alarm_olayi_parametresi_400_ve_sorgu_yapilmaz(String query) throws Exception {
        mvc.perform(get(java.net.URI.create("/api/alarm-events?" + query)).header("Authorization", viewer()))
                .andExpect(status().isBadRequest());

        verify(alarmEvents, never()).find(any(), any(), anyInt(), anyInt());
    }

    @Test
    void alarm_olaylarini_viewer_ve_admin_okur() throws Exception {
        when(alarmEvents.find(null, null, 0, 20))
                .thenReturn(new tr.edu.sakarya.iot.query.web.PageResponse<>(java.util.List.of(), 0, 20, 0));

        for (String who : new String[] {viewer(), admin()}) {
            mvc.perform(get("/api/alarm-events").header("Authorization", who)).andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/api/alarm-events?deviceId=sensor-001%21 | Geçersiz cihaz kimliği",
            "/api/alarm-events?status=HATA | Geçersiz durum değeri (AKTIF ya da TEMIZLENDI olmalı)",
            "/api/alarm-events?size=101 | Geçersiz sayfa boyutu (1 ile 100 arasında olmalı)",
            "/api/alarm-events?page=-1 | Geçersiz sayfa numarası (0 ya da daha büyük bir tam sayı olmalı)",
            "/api/alarms?from=dun | Geçersiz zaman (ISO-8601 olmalı, ör. 2000-01-01T00:00:00Z)",
            "/api/duplicates?cause=HATA | Geçersiz neden değeri",
            "/api/readings?limit=201 | Geçersiz kayıt sayısı (1 ile 200 arasında olmalı)",
            "/api/devices/iki%20kelime/latest | Geçersiz cihaz kimliği"})
    void girdi_hatasi_turkce_ve_alani_soyler(String path, String detail) throws Exception {
        String body = mvc.perform(get(java.net.URI.create(path)).header("Authorization", viewer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(detail))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertEquals(false, body.contains("HATA") || body.contains("dun"), "gönderilen değer geri yazılmaz");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "TEMPERATURE | bozuk | İstek gövdesi okunamadı: geçerli bir JSON olmalı",
            "TEMPERATURE | {} | Geçersiz istek gövdesi: alanları denetleyin",
            "PRESSURE | {\"minValue\":1,\"maxValue\":2} | Geçersiz sensör tipi (TEMPERATURE, HUMIDITY ya da VIBRATION olmalı)"})
    void govde_ve_yol_hatasi_turkce(String type, String content, String detail) throws Exception {
        mvc.perform(put("/api/thresholds/" + type).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(content))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(detail));
    }
}

