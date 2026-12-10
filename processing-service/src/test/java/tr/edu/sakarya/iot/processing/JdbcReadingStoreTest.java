package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Veritabanına bağlanmadan doğrulanabilen kısımlar: hata sınıflandırması, zaman dönüşümü, SQL metinleri. */
class JdbcReadingStoreTest {

    private static StoreException.Kind kindOf(String sqlState) {
        return JdbcReadingStore.classify(new SQLException("deneme", sqlState), "bağlam").kind();
    }

    @Test
    void baglanti_ve_sunucu_hatalari_gecici_sayilir() {
        assertEquals(StoreException.Kind.TRANSIENT, kindOf("08001"), "bağlantı kurulamadı");
        assertEquals(StoreException.Kind.TRANSIENT, kindOf("08006"), "bağlantı koptu");
        assertEquals(StoreException.Kind.TRANSIENT, kindOf("57P01"), "yönetici kapattı");
        assertEquals(StoreException.Kind.TRANSIENT, kindOf("57P03"), "henüz bağlantı kabul etmiyor");
        assertEquals(StoreException.Kind.TRANSIENT, kindOf("40P01"), "kilitlenme");
        assertEquals(StoreException.Kind.TRANSIENT, kindOf("40001"), "serileştirme hatası");
        assertEquals(StoreException.Kind.TRANSIENT, kindOf("53300"), "çok fazla bağlantı");
    }

    @Test
    void kayda_ozgu_veri_hatalari_data_sayilir() {
        assertEquals(StoreException.Kind.DATA, kindOf("22008"), "tarih aralık dışı");
        assertEquals(StoreException.Kind.DATA, kindOf("22021"), "geçersiz bayt dizisi (NUL)");
        assertEquals(StoreException.Kind.DATA, kindOf("23503"), "yabancı anahtar");
        assertEquals(StoreException.Kind.DATA, kindOf("23514"), "CHECK kısıtı");
    }

    @Test
    void yapilandirma_hatalari_kurtarilamaz_sayilir() {
        assertEquals(StoreException.Kind.FATAL, kindOf("28P01"), "yanlış parola");
        assertEquals(StoreException.Kind.FATAL, kindOf("28000"), "kimlik doğrulama");
        assertEquals(StoreException.Kind.FATAL, kindOf("3D000"), "veritabanı yok");
        assertEquals(StoreException.Kind.FATAL, kindOf("42P01"), "tablo yok");
        assertEquals(StoreException.Kind.FATAL, kindOf("42501"), "yetki yok");
    }

    @Test
    void bilinmeyen_ya_da_bos_durum_kodu_veri_kaybetmemek_icin_gecici_sayilir() {
        assertEquals(StoreException.Kind.TRANSIENT, kindOf("99999"));
        assertEquals(StoreException.Kind.TRANSIENT, kindOf(null));
    }

    @Test
    void hata_mesaji_ve_durum_kodu_tasinir() {
        StoreException e = JdbcReadingStore.classify(new SQLException("boom", "23505"), "Okuma yazılamadı");

        assertTrue(e.getMessage().contains("23505"));
        assertTrue(e.getMessage().contains("Okuma yazılamadı"));
    }

    @Test
    void instant_utc_offsetdatetime_a_cevrilir_ve_ani_degistirmez() {
        Instant instant = Instant.parse("2000-01-01T10:15:30.123456Z");

        OffsetDateTime converted = JdbcReadingStore.toUtc(instant);

        assertEquals(ZoneOffset.UTC, converted.getOffset());
        assertEquals(instant, converted.toInstant());
        assertEquals("2000-01-01T10:15:30.123456Z", converted.toString());
    }

    @Test
    void mukerrer_onleme_sql_i_event_id_uzerinde_on_conflict_do_nothing_returning_kullanir() {
        String sql = JdbcReadingStore.INSERT_READING;

        assertTrue(sql.contains("ON CONFLICT (event_id) DO NOTHING"), sql);
        assertTrue(sql.contains("RETURNING id"), sql);
    }

    @Test
    void alarm_ve_reddedilen_ve_cihaz_sql_leri_cakisma_durumunda_hata_vermez() {
        assertTrue(JdbcReadingStore.INSERT_ALARM.contains("ON CONFLICT (reading_id) DO NOTHING"));
        assertTrue(JdbcReadingStore.INSERT_REJECTED
                .contains("ON CONFLICT (topic, kafka_partition, kafka_offset, kafka_timestamp) DO NOTHING"));
        assertTrue(JdbcReadingStore.INSERT_DUPLICATE
                .contains("ON CONFLICT (topic, kafka_partition, kafka_offset, kafka_timestamp) DO NOTHING"));
        assertTrue(JdbcReadingStore.INSERT_DEVICE.contains("ON CONFLICT (device_id) DO NOTHING"));
    }

    @Test
    void mukerrer_sql_i_uc_nedeni_satirin_kafka_konumundan_belirler() {
        String sql = JdbcReadingStore.INSERT_DUPLICATE;

        assertTrue(sql.contains("'BILINMIYOR'") && sql.contains("'YENIDEN_OKUMA'") && sql.contains("'TEKRAR_GONDERIM'"), sql);
        assertTrue(sql.contains("r.kafka_timestamp = ?"), "konu yeniden yaratılırsa aynı konum yeniden okuma sayılmaz");
        assertEquals(11, sql.chars().filter(c -> c == '?').count());
    }

    @Test
    void okuma_sql_i_her_satira_kendi_received_at_degerini_parametre_olarak_verir() {
        // received_at DEFAULT now()'a bırakılmaz (now() işlem boyunca sabittir); uygulama saati parametreyle yazılır
        assertTrue(JdbcReadingStore.INSERT_READING.contains("received_at"));
        assertEquals(9, JdbcReadingStore.INSERT_READING.chars().filter(c -> c == '?').count());
        assertFalse(JdbcReadingStore.INSERT_READING.contains("now()"));
    }
}
