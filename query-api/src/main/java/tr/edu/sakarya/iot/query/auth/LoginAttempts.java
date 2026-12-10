package tr.edu.sakarya.iot.query.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tr.edu.sakarya.iot.query.config.AppProperties;

/**
 * Girişte deneme sınırı: aynı kullanıcı adıyla art arda {@code maxFailures} yanlış denemeden sonra {@code lock}
 * süresince giriş kabul edilmez. Sayaç <b>yazılan ada</b> göre tutulur; kullanıcının var olup olmadığı fark etmez.
 *
 * <p>Deneme, parola denetlenmeden ÖNCE sayılır: aynı anda gönderilen istekler de sınırı aşamaz. Bellekte en çok
 * {@value #MAX_TRACKED} ad tutulur (en uzun süredir dokunulmayan atılır). Yeniden başlatınca sayaçlar sıfırlanır.
 */
@Component
public class LoginAttempts {

    static final int MAX_TRACKED = 10_000;

    private record State(int attempts, Instant lockedUntil) {
    }

    private final Clock clock;
    private final int maxFailures;
    private final Duration lock;
    private final Map<String, State> states = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, State> eldest) {
            return size() > MAX_TRACKED;
        }
    };

    public LoginAttempts(AppProperties properties, Clock clock) {
        this.clock = clock;
        this.maxFailures = properties.login().maxFailures();
        this.lock = Duration.ofSeconds(properties.login().lockSeconds());
        if (maxFailures < 1 || lock.isZero() || lock.isNegative()) {
            throw new IllegalStateException("Giriş sınırı ayarları pozitif olmalı");
        }
    }

    /** Deneme izni ister. Engel varsa kalan süreyi döndürür; yoksa denemeyi sayar ve boş döner. */
    public synchronized Optional<Duration> tryAcquire(String username) {
        Instant now = clock.instant();
        State state = states.get(username);
        if (state != null && state.lockedUntil() != null) {
            if (now.isBefore(state.lockedUntil())) {
                return Optional.of(Duration.between(now, state.lockedUntil()));
            }
            state = null;   // engel süresi doldu: sayaç baştan
        }
        int attempts = (state == null ? 0 : state.attempts()) + 1;
        states.put(username, new State(attempts, attempts >= maxFailures ? now.plus(lock) : null));
        return Optional.empty();
    }

    /** Doğru parola: sayaç sıfırlanır. */
    public synchronized void succeeded(String username) {
        states.remove(username);
    }

    /** Deneme sonuçlanamadı (ör. veritabanı yok): yanlış parola sayılmaz. */
    public synchronized void release(String username) {
        State state = states.get(username);
        if (state != null) {
            if (state.attempts() <= 1) {
                states.remove(username);
            } else {
                states.put(username, new State(state.attempts() - 1, null));
            }
        }
    }

    synchronized int tracked() {
        return states.size();
    }
}
