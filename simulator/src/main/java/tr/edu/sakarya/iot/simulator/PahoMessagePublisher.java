package tr.edu.sakarya.iot.simulator;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;
import tr.edu.sakarya.iot.common.mqtt.MqttTls;

/**
 * Eclipse Paho (mqttv3, MQTT 3.1.1) ile asenkron yayın.
 *
 * <p>Asenkron istemci aynı anda çok sayıda mesajı havada tutabilir (senkron istemci her mesajın onayını bekler,
 * yüksek hızda yavaş kalır). Havadaki mesaj sayısı bir semaforla sınırlıdır (geri basınç): sınır dolunca gönderen
 * bekler; sınırsız gönderseydik Paho kendi sınırına çarpıp mesajları hata ile reddederdi.
 */
public final class PahoMessagePublisher implements MessagePublisher {

    /** Onay bekleyen en fazla mesaj sayısı (semafor). */
    static final int MAX_IN_FLIGHT = 1000;
    /** Paho'nun kendi sınırı: semafordan büyük tutulur ki Paho sınırına hiç çarpmayalım. */
    static final int PAHO_MAX_INFLIGHT = MAX_IN_FLIGHT + 100;

    private static final int CONNECT_TIMEOUT_SECONDS = 10;
    private static final int SLOT_WAIT_SECONDS = 5;
    private static final int QOS_AT_LEAST_ONCE = 1;

    private final MqttConnectionSettings settings;
    private final Semaphore slots = new Semaphore(MAX_IN_FLIGHT);
    private volatile MqttAsyncClient client;

    public PahoMessagePublisher(MqttConnectionSettings settings) {
        this.settings = settings;
    }

    @Override
    public void connect() {
        try {
            // MemoryPersistence: varsayılan dosya kalıcılığı çalıştığı klasöre dosya bırakırdı.
            String clientId = "simulator-" + UUID.randomUUID().toString().substring(0, 8);
            MqttAsyncClient created = new MqttAsyncClient(settings.serverUri(), clientId, new MemoryPersistence());
            created.setCallback(new MqttCallback() {
                @Override
                public void connectionLost(Throwable cause) {
                    // isConnected() false olur; simülatör döngüsü bunu görüp üretimi durdurur. Yeniden bağlanma YOK.
                }

                @Override
                public void messageArrived(String topic, MqttMessage message) {
                    // Simülatör abone olmaz.
                }

                @Override
                public void deliveryComplete(IMqttDeliveryToken token) {
                    // Onayı publish'in kendi dinleyicisi işler.
                }
            });
            created.connect(connectOptions(settings)).waitForCompletion(CONNECT_TIMEOUT_SECONDS * 1000L);
            this.client = created;
        } catch (MqttException e) {
            throw new MqttConnectException("MQTT bağlantısı kurulamadı (" + settings.serverUri() + "): " + e.getMessage(), e);
        }
    }

    /**
     * TEK yer: bağlantı seçenekleri. U9'da TLS (SSL soket fabrikası, CA sertifikası doğrulaması, ana bilgisayar adı
     * doğrulaması) buraya eklenecek.
     */
    static MqttConnectOptions connectOptions(MqttConnectionSettings s) {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1); // karar: MQTT 3.1.1 (3.1'e geri düşme yok)
        options.setCleanSession(true);          // yayıncı için kalıcı oturum gerekmez (abone olan servis kalıcı kullanacak)
        options.setAutomaticReconnect(false);   // bağlantı kopunca sessizce yeniden bağlanıp mesaj tekrarlamayız
        options.setMaxInflight(PAHO_MAX_INFLIGHT);
        options.setConnectionTimeout(CONNECT_TIMEOUT_SECONDS);
        options.setKeepAliveInterval(30);
        if (s.hasCredentials()) {
            options.setUserName(s.username());
            if (s.password() != null) {
                options.setPassword(s.password().toCharArray());
            }
        }
                // TLS: broker yalnızca projenin CA'sıyla doğrulanır, sunucu adı da denetlenir
        options.setSocketFactory(MqttTls.socketFactory(s.caFile()));
        options.setHttpsHostnameVerificationEnabled(true);
        return options;
    }

    @Override
    public CompletableFuture<Void> publish(String topic, String payload) {
        CompletableFuture<Void> result = new CompletableFuture<>();
        try {
            if (!slots.tryAcquire(SLOT_WAIT_SECONDS, TimeUnit.SECONDS)) {
                result.completeExceptionally(new IllegalStateException(
                        "Onay bekleyen mesaj sınırı doldu (broker yanıt vermiyor olabilir)"));
                return result;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            result.completeExceptionally(e);
            return result;
        }
        try {
            MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(QOS_AT_LEAST_ONCE);
            message.setRetained(false);
            client.publish(topic, message, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken asyncActionToken) {
                    slots.release();
                    result.complete(null); // QoS 1: PUBACK geldi
                }

                @Override
                public void onFailure(IMqttToken asyncActionToken, Throwable exception) {
                    slots.release();
                    result.completeExceptionally(exception);
                }
            });
        } catch (MqttException | RuntimeException e) {
            slots.release();
            result.completeExceptionally(e);
        }
        return result;
    }

    @Override
    public boolean isConnected() {
        MqttAsyncClient c = client;
        return c != null && c.isConnected();
    }

    @Override
    public void close() {
        MqttAsyncClient c = client;
        if (c == null) {
            return;
        }
        try {
            if (c.isConnected()) {
                c.disconnect().waitForCompletion(3000);
            }
        } catch (MqttException e) {
            // kapanışta hata önemsiz: bağlantı zaten kopmuş olabilir
        } finally {
            try {
                c.close();
            } catch (MqttException ignored) {
                // zaten kapalı
            }
        }
    }
}
