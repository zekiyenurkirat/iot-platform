package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class DuplicatePolicyTest {

    @Test
    void oran0IkenHicMukerrerOlmaz() {
        DuplicatePolicy policy = new DuplicatePolicy(0.0, new Random(1));
        for (int i = 0; i < 10_000; i++) {
            assertFalse(policy.shouldDuplicate());
        }
    }

    @Test
    void oran1IkenHerZamanMukerrerOlur() {
        DuplicatePolicy policy = new DuplicatePolicy(1.0, new Random(1));
        for (int i = 0; i < 10_000; i++) {
            assertTrue(policy.shouldDuplicate());
        }
    }

    @Test
    void oranYaklasikOlarakTutar() {
        DuplicatePolicy policy = new DuplicatePolicy(0.3, new Random(7));
        int duplicates = 0;
        int draws = 100_000;
        for (int i = 0; i < draws; i++) {
            if (policy.shouldDuplicate()) {
                duplicates++;
            }
        }
        assertEquals(0.3, duplicates / (double) draws, 0.01);
    }

    @Test
    void ayniSeedAyniKararDizisiniUretir() {
        DuplicatePolicy a = new DuplicatePolicy(0.5, new Random(99));
        DuplicatePolicy b = new DuplicatePolicy(0.5, new Random(99));
        for (int i = 0; i < 1000; i++) {
            assertEquals(a.shouldDuplicate(), b.shouldDuplicate());
        }
    }
}
