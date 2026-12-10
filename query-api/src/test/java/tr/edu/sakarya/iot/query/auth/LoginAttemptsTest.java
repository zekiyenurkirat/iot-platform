package tr.edu.sakarya.iot.query.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.query.config.AppProperties;

class LoginAttemptsTest {

    /** Elle ilerletilen saat. */
    private static final class ManualClock extends Clock {
        Instant now = Instant.parse("2000-01-01T00:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final ManualClock clock = new ManualClock();
    private final LoginAttempts attempts = new LoginAttempts(
            new AppProperties(null, null, new AppProperties.Login(5, 60)), clock);

    private int allowed(String user, int tries) {
        int count = 0;
        for (int i = 0; i < tries; i++) {
            if (attempts.tryAcquire(user).isEmpty()) {
                count++;
            }
        }
        return count;
    }

    @Test
    void bes_deneme_serbest_sonrasi_engelli_sure_dolunca_yeniden_serbest() {
        assertEquals(5, allowed("a", 8));
        assertEquals(Duration.ofSeconds(60), attempts.tryAcquire("a").orElseThrow());

        clock.now = clock.now.plusSeconds(59);
        assertEquals(Duration.ofSeconds(1), attempts.tryAcquire("a").orElseThrow(), "engel süresi uzamaz");
        clock.now = clock.now.plusSeconds(1);
        assertEquals(5, allowed("a", 8), "süre dolunca sayaç baştan");
    }

    @Test
    void sayaclar_ada_gore_ayri_ve_basari_sifirlar() {
        assertEquals(5, allowed("a", 6));
        assertEquals(4, allowed("b", 4));
        attempts.succeeded("b");

        assertEquals(5, allowed("b", 6));
    }

    @Test
    void sonuclanamayan_deneme_geri_verilir() {
        for (int i = 0; i < 20; i++) {
            assertTrue(attempts.tryAcquire("a").isEmpty(), "deneme " + i);
            attempts.release("a");
        }
    }

    @Test
    void ayni_anda_gelen_istekler_siniri_asamaz() throws Exception {
        List<Callable<Boolean>> calls = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            calls.add(() -> attempts.tryAcquire("a").isEmpty());
        }
        try (var pool = Executors.newFixedThreadPool(32)) {
            long granted = 0;
            for (var future : pool.invokeAll(calls)) {
                granted += future.get() ? 1 : 0;
            }
            assertEquals(5, granted);
        }
    }

    @Test
    void bellekteki_ad_sayisi_sinirlidir() {
        for (int i = 0; i < LoginAttempts.MAX_TRACKED + 500; i++) {
            attempts.tryAcquire("ad-" + i);
        }

        assertEquals(LoginAttempts.MAX_TRACKED, attempts.tracked());
    }
}
