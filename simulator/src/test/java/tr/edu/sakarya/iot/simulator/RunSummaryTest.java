package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.simulator.RunSummary.Outcome;
import tr.edu.sakarya.iot.simulator.RunSummary.Verdict;

/** Sonuç değerlendirmesi ve çıkış kodu: tamam 0, temiz kesilme 130, sorun 1. */
class RunSummaryTest {

    private static RunSummary summary(Outcome outcome, long failed, long unconfirmed) {
        return new RunSummary(outcome, 1L, "tcp://localhost:1883", 3, 100, 5.0, 0, 0, 71, 0, 71 - failed - unconfirmed,
                failed, unconfirmed, 14.5, failed > 0 ? "IllegalStateException: x" : null);
    }

    @Test
    void tamamlanmisVeTemizCalismaTamamdirKodu0() {
        RunSummary s = summary(Outcome.COMPLETED, 0, 0);

        assertEquals(Verdict.OK, s.verdict());
        assertEquals(0, s.exitCode());
        assertTrue(s.isClean());
    }

    @Test
    void ctrlCIleKesilipHataVeOnaysizYoksaSorunDegildirKodu130() {
        RunSummary s = summary(Outcome.INTERRUPTED, 0, 0);

        assertEquals(Verdict.INTERRUPTED, s.verdict());
        assertEquals(130, s.exitCode());
        assertFalse(s.isClean(), "kesilen çalışma 'tam başarı' sayılmaz");
    }

    @Test
    void kesilipHataVarsaSorunVarKodu1() {
        RunSummary s = summary(Outcome.INTERRUPTED, 2, 0);

        assertEquals(Verdict.PROBLEM, s.verdict());
        assertEquals(1, s.exitCode());
    }

    @Test
    void kesilipOnaysizVarsaSorunVarKodu1() {
        RunSummary s = summary(Outcome.INTERRUPTED, 0, 3);

        assertEquals(Verdict.PROBLEM, s.verdict());
        assertEquals(1, s.exitCode());
    }

    @Test
    void tamamlanipHataVarsaSorunVarKodu1() {
        assertEquals(1, summary(Outcome.COMPLETED, 1, 0).exitCode());
    }

    @Test
    void tamamlanipOnaysizVarsaSorunVarKodu1() {
        assertEquals(1, summary(Outcome.COMPLETED, 0, 1).exitCode());
    }

    @Test
    void baglantiKopmasiHerZamanSorundurKodu1() {
        RunSummary s = summary(Outcome.CONNECTION_LOST, 0, 0);

        assertEquals(Verdict.PROBLEM, s.verdict());
        assertEquals(1, s.exitCode());
    }
}
