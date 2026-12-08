package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.simulator.RunSummary.Outcome;

/** Ekrandaki "SONUÇ" satırı: tamam, yarıda kesildi, sorun var; birbirine karışmamalı. */
class SummaryFormatterTest {

    private static String text(Outcome outcome, long failed, long unconfirmed) {
        return SummaryFormatter.format(new RunSummary(outcome, 1L, "tcp://localhost:1883", 3, 100, 5.0, 0, 0, 71, 0,
                71 - failed - unconfirmed, failed, unconfirmed, 14.5, failed > 0 ? "IllegalStateException: x" : null));
    }

    @Test
    void temizTamamlanmaTamamYazar() {
        String t = text(Outcome.COMPLETED, 0, 0);

        assertTrue(t.contains("SONUÇ: TAMAM"));
        assertFalse(t.contains("SORUN VAR"));
        assertFalse(t.contains("YARIDA KESİLDİ (çıkış"));
    }

    @Test
    void ctrlCIleTemizKesilmeYaridaKesildiYazarSorunVarYazmaz() {
        String t = text(Outcome.INTERRUPTED, 0, 0);

        assertTrue(t.contains("SONUÇ: YARIDA KESİLDİ"), t);
        assertTrue(t.contains("çıkış kodu 130"));
        assertFalse(t.contains("SORUN VAR"), "hata ve onaysız yokken kesilmek sorun değildir");
    }

    @Test
    void kesilipHataVarsaSorunVarYazar() {
        String t = text(Outcome.INTERRUPTED, 2, 0);

        assertTrue(t.contains("SONUÇ: SORUN VAR"));
        assertFalse(t.contains("SONUÇ: YARIDA KESİLDİ"));
        assertTrue(t.contains("ilk hata nedeni"));
    }

    @Test
    void kesilipOnaysizVarsaSorunVarYazar() {
        String t = text(Outcome.INTERRUPTED, 0, 4);

        assertTrue(t.contains("SONUÇ: SORUN VAR"));
        assertFalse(t.contains("SONUÇ: YARIDA KESİLDİ"));
    }

    @Test
    void baglantiKopmasiSorunVarYazar() {
        assertTrue(text(Outcome.CONNECTION_LOST, 0, 0).contains("SONUÇ: SORUN VAR"));
    }

    @Test
    void durumSatiriKesilmeyiAcikcaSoyler() {
        assertTrue(text(Outcome.INTERRUPTED, 0, 0).contains("yarıda kesildi (Ctrl+C)"));
    }
}
