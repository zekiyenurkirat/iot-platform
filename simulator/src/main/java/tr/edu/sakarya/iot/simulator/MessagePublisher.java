package tr.edu.sakarya.iot.simulator;

import java.util.concurrent.CompletableFuture;

/**
 * Mesaj yayınlama sözleşmesi. Simülatör yalnızca bunu bilir; gerçek gerçekleştirme Paho'dur
 * ({@link PahoMessagePublisher}), testlerde sahte bir yayıncı kullanılır (broker gerekmez).
 */
public interface MessagePublisher extends AutoCloseable {

    /** Brokera bağlanır; bağlanamazsa {@link MqttConnectException} fırlatır. */
    void connect();

    /**
     * Mesajı QoS 1 ile yayınlar. Dönen sonuç, broker onayı (PUBACK) gelince normal, hata olursa istisnalı tamamlanır.
     * Hata halinde mesaj yeniden DENENMEZ.
     */
    CompletableFuture<Void> publish(String topic, String payload);

    boolean isConnected();

    @Override
    void close();
}
