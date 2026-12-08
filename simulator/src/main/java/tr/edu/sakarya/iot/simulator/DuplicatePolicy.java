package tr.edu.sakarya.iot.simulator;

import java.util.Random;

/**
 * Bir mesajın hemen ardından aynısının tekrar gönderilip gönderilmeyeceğine karar verir.
 *
 * <p>Değerleri üreten rastgele sayı akışından AYRI bir {@code Random} kullanılır; böylece mükerrer oranını
 * değiştirmek üretilen değerleri değiştirmez.
 */
public final class DuplicatePolicy {

    private final double rate;
    private final Random random;

    public DuplicatePolicy(double rate, Random random) {
        this.rate = rate;
        this.random = random;
    }

    /** Oran 0 ise asla, 1 ise her zaman true döner. Her çağrıda bir sayı çekilir (akış hizalı kalır). */
    public boolean shouldDuplicate() {
        return random.nextDouble() < rate;
    }
}
