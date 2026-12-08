package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Pacer testleri sahte saatle çalışır: gerçekten beklemez, kesin ve hızlıdır. */
class PacerTest {

    @Test
    void saniyedeBinMesajHizindaBinMesajYaklasikBirSaniyeSurer() {
        FakeClock clock = new FakeClock();
        Pacer pacer = new Pacer(1000, clock.nano(), clock.sleeper());

        for (int i = 0; i < 1000; i++) {
            pacer.awaitNextSlot();
        }

        // 1000 mesajın son dilimi t = 999 ms'dedir
        assertEquals(999_000_000L, clock.now);
    }

    @Test
    void saniyedeOnMesajHizindaOnbirinciMesajBirSaniyedeGonderilir() {
        FakeClock clock = new FakeClock();
        Pacer pacer = new Pacer(10, clock.nano(), clock.sleeper());

        for (int i = 0; i < 11; i++) {
            pacer.awaitNextSlot();
        }

        assertEquals(1_000_000_000L, clock.now);
    }

    @Test
    void kucukGeriKalmadaBeklemedenYetisirOrtalamaHizKorunur() {
        FakeClock clock = new FakeClock();
        Pacer pacer = new Pacer(100, clock.nano(), clock.sleeper()); // dilim = 10 ms
        pacer.awaitNextSlot();

        clock.now = 50_000_000L; // 50 ms geride (sınırın altında)
        for (int i = 0; i < 5; i++) { // 10, 20, 30, 40, 50 ms dilimleri geçmişte kaldı
            pacer.awaitNextSlot();
        }

        assertEquals(0, clock.sleptTotal, "geride kalınca beklemeden gönderilmeli");
    }

    @Test
    void cokGeriKalininceTakvimSifirlanirVeBirikenYigilmaGonderilmez() {
        FakeClock clock = new FakeClock();
        Pacer pacer = new Pacer(100, clock.nano(), clock.sleeper()); // dilim = 10 ms
        pacer.awaitNextSlot();

        clock.now = 1_000_000_000L; // 1 sn geride (sınırın çok üstünde, örn. uzun geri basınç)
        pacer.awaitNextSlot();      // takvim şimdiye sıfırlanır
        pacer.awaitNextSlot();      // bir sonraki mesaj normal aralıkla (10 ms) beklemeli

        assertEquals(10_000_000L, clock.sleptTotal);
    }

    @Test
    void sifirVeEksiHizReddedilir() {
        FakeClock clock = new FakeClock();
        assertThrows(IllegalArgumentException.class, () -> new Pacer(0, clock.nano(), clock.sleeper()));
        assertThrows(IllegalArgumentException.class, () -> new Pacer(-5, clock.nano(), clock.sleeper()));
    }
}
