package tr.edu.sakarya.iot.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

/** Dışarıdan gelen metin loga güvenle yazılır: satır enjeksiyonu yok, uzunluk sınırlı. */
class LogSanitizerTest {

    @Test
    void satir_sonlari_ve_kontrol_karakterleri_bosluga_cevrilir() {
        String cleaned = LogSanitizer.clean("a\r\nSAHTE SATIR\tb\u0000c", 100);

        assertEquals("a  SAHTE SATIR b c", cleaned);
        assertFalse(cleaned.contains("\n"));
        assertFalse(cleaned.contains("\r"));
    }

    @Test
    void sinirdan_uzun_metin_kesilir_ve_atilan_karakter_sayisi_yazilir() {
        assertEquals("abcde…(+5 karakter)", LogSanitizer.clean("abcdefghij", 5));
    }

    @Test
    void sinira_sigan_metin_degismez() {
        assertEquals("abcde", LogSanitizer.clean("abcde", 5));
    }

    @Test
    void null_bos_metin_olur() {
        assertEquals("", LogSanitizer.clean(null, 10));
    }

    @Test
    void ucuncu_ve_dorduncu_bayt_gerektiren_karakterler_ortadan_bolunmez() {
        String text = "😀😀😀😀";   // her biri tek karakter (iki UTF-16 birimi)

        assertEquals("😀😀…(+2 karakter)", LogSanitizer.clean(text, 2));
    }

    @Test
    void unicode_satir_ayiricilari_da_temizlenir() {
        assertEquals("a b c", LogSanitizer.clean("a\u2028b\u2029c", 10));
    }
}
