package tr.edu.sakarya.iot.common.mqtt;

import java.nio.file.Path;
import java.util.Objects;

/**
 * MQTT bağlantı ayarlarının TEK yeri: sunucu, port, kullanıcı adı, parola ve brokeri doğrulayacak CA dosyası.
 *
 * <p>Simülatör ve veri alım servisi aynı ayarı kullanır (bu yüzden common modülünde). Bağlantı her zaman TLS'dir
 * ({@code ssl://}); şifresiz bağlantı seçeneği yoktur.
 *
 * <p>Parola asla komut satırından alınmaz (süreç listesinde ve kabuk geçmişinde görünür), ortam değişkeninden
 * okunur. {@link #toString()} parolayı gizler, böylece yanlışlıkla loga yazılsa bile sızmaz.
 */
public record MqttConnectionSettings(String host, int port, String username, String password, Path caFile) {

    public static final String USERNAME_ENV = "MQTT_USERNAME";
    public static final String PASSWORD_ENV = "MQTT_PASSWORD";
    public static final String CA_FILE_ENV = "MQTT_CA_FILE";

    public MqttConnectionSettings {
        Objects.requireNonNull(host, "host");
        if (password != null && username == null) {
            throw new IllegalArgumentException("Parola verildiyse kullanıcı adı da gerekir");
        }
    }

    /** Yalnızca TLS. */
    public String serverUri() {
        return "ssl://" + host + ":" + port;
    }

    public boolean hasCredentials() {
        return username != null;
    }

    @Override
    public String toString() {
        return "MqttConnectionSettings[host=" + host + ", port=" + port + ", username=" + username
                + ", password=" + (password == null ? "yok" : "****") + ", caFile=" + caFile + "]";
    }
}
