package tr.edu.sakarya.iot.common.mqtt;

import java.util.Objects;

/**
 * MQTT bağlantı ayarlarının TEK yeri: sunucu, port, kullanıcı adı ve parola.
 *
 * <p>Simülatör ve veri alım servisi aynı ayarı kullanır (bu yüzden common modülünde). U9'da TLS eklenirken değişecek
 * yerler yalnızca burası ({@link #serverUri()}, şema tcp:// yerine ssl://) ve istemcilerin Paho bağlantı
 * seçenekleri olacak; geri kalan kod bu ayarları bilmez.
 *
 * <p>Parola asla komut satırından alınmaz (süreç listesinde ve kabuk geçmişinde görünür), ortam değişkeninden
 * okunur. {@link #toString()} parolayı gizler, böylece yanlışlıkla loga yazılsa bile sızmaz.
 */
public record MqttConnectionSettings(String host, int port, String username, String password) {

    public static final String USERNAME_ENV = "MQTT_USERNAME";
    public static final String PASSWORD_ENV = "MQTT_PASSWORD";

    public MqttConnectionSettings {
        Objects.requireNonNull(host, "host");
        if (password != null && username == null) {
            throw new IllegalArgumentException("Parola verildiyse kullanıcı adı da gerekir");
        }
    }

    /** Şimdilik şifresiz bağlantı. U9'da TLS açılınca şema "ssl" olacak. */
    public String serverUri() {
        return "tcp://" + host + ":" + port;
    }

    public boolean hasCredentials() {
        return username != null;
    }

    @Override
    public String toString() {
        return "MqttConnectionSettings[host=" + host + ", port=" + port + ", username=" + username
                + ", password=" + (password == null ? "yok" : "****") + "]";
    }
}
