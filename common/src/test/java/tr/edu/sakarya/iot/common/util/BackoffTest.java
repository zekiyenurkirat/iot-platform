package tr.edu.sakarya.iot.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class BackoffTest {

    @Test
    void her_basarisizlikta_ikiye_katlanir_ve_ust_siniri_asmaz() {
        Backoff b = new Backoff(1_000, 5_000);

        assertEquals(1_000, b.nextDelayMs());
        assertEquals(2_000, b.nextDelayMs());
        assertEquals(4_000, b.nextDelayMs());
        assertEquals(5_000, b.nextDelayMs());
        assertEquals(5_000, b.nextDelayMs());
    }

    @Test
    void basaridan_sonra_sifirlanir() {
        Backoff b = new Backoff(1_000, 30_000);
        b.nextDelayMs();
        b.nextDelayMs();

        b.reset();

        assertEquals(1_000, b.nextDelayMs());
    }

    @Test
    void gecersiz_parametreler_reddedilir() {
        assertThrows(IllegalArgumentException.class, () -> new Backoff(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new Backoff(100, 50));
    }
}
