package tr.edu.sakarya.iot.ingestion;

import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;
import tr.edu.sakarya.iot.common.mqtt.MqttTls;
import tr.edu.sakarya.iot.common.util.Backoff;

/**
 * Mosquitto'dan okuyan Paho (mqttv3, MQTT 3.1.1) bağlantısı.
 *
 * <ul>
 *   <li><b>Kalıcı oturum:</b> {@code cleanSession=false} + sabit clientId. Servis kapalıyken gelen QoS 1 mesajlar
 *       broker'ın oturumunda bekler (MQTT-3.1.2-4/-5) ve yeniden bağlanınca iletilir.</li>
 *   <li><b>Manuel onay:</b> {@code setManualAcks(true)}. {@code messageArrived} bitince onay GİTMEZ; onay yalnızca
 *       {@link #ack} ile, Kafka yazımı onaylandıktan sonra ({@link OrderedAcker} üzerinden) gönderilir.</li>
 *   <li><b>Kademe 2 (yenileme):</b> Kafka yazımı kesin olarak başarısız olursa bağlantı bu sınıfın kendi iş
 *       parçacığında kesilip yeniden kurulur; broker onaylanmamışları sırayla yeniden yollar (MQTT-4.4.0-1).
 *       Bağlantıyı {@code messageArrived} içinden kesmeyiz (Paho belgesi: kilitlenme riski).</li>
 *   <li><b>Nesil:</b> her bağlantı bir nesil numarası taşır; onaylar yalnızca kendi neslinin bağlantı nesnesine
 *       gider, yeni bağlantıya asla.</li>
 * </ul>
 *
 * <p>Her denemede yeni bir {@link MqttAsyncClient} kurulur (eski bağlantıdan kalan durum olmasın).
 */
public final class MqttReceiver implements ConnectionResetRequester, AckSender {

    private static final Logger LOG = LoggerFactory.getLogger(MqttReceiver.class);
    private static final int SUBSCRIBE_QOS = 1;
    private static final long CONNECT_TIMEOUT_MS = 15_000;
    private static final long SUBSCRIBE_TIMEOUT_MS = 10_000;

    private record Connection(long generation, MqttAsyncClient client) {
    }

    private final IngestionConfig config;
    private final OrderedAcker acker;
    private final IngestionStats stats;
    private final BlockingQueue<Long> resetEvents = new LinkedBlockingQueue<>();
    private final CountDownLatch stopSignal = new CountDownLatch(1);
    private volatile Connection connection;
    private volatile boolean stopping;
    private volatile Ingestor ingestor;
    private Thread loopThread;

    public MqttReceiver(IngestionConfig config, OrderedAcker acker, IngestionStats stats) {
        this.config = config;
        this.acker = acker;
        this.stats = stats;
    }

    /** Paho bağlantı seçenekleri tek yerde (U9'da TLS buraya eklenecek). */
    static MqttConnectOptions connectOptions(MqttConnectionSettings settings) {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1);
        options.setCleanSession(false);          // kalıcı oturum
        options.setAutomaticReconnect(false);    // yeniden bağlanmayı biz yönetiriz (nesil ve onay kuyruğu için)
        options.setKeepAliveInterval(30);
        options.setConnectionTimeout(10);
        if (settings.hasCredentials()) {
            options.setUserName(settings.username());
            if (settings.password() != null) {
                options.setPassword(settings.password().toCharArray());
            }
        }
        // TLS: broker yalnızca projenin CA'sıyla doğrulanır, sunucu adı da denetlenir
        options.setSocketFactory(MqttTls.socketFactory(settings.caFile()));
        options.setHttpsHostnameVerificationEnabled(true);
        return options;
    }

    public void start(Ingestor ingestor) {
        this.ingestor = ingestor;
        loopThread = new Thread(this::run, "mqtt-baglanti");
        loopThread.start();
    }

    /** Bağlantı döngüsünü durdurur; bağlantı DISCONNECT ile düzgünce kapatılır (oturum broker'da kalır). */
    public void stop(Duration waitTime) {
        stopping = true;
        stopSignal.countDown();
        if (loopThread != null) {
            try {
                loopThread.join(waitTime.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Başka iş parçacığından çağrılır (Kafka geri çağrısı); yalnızca istek bırakır, bağlantıyı bu sınıfın döngüsü keser. */
    @Override
    public void requestReset(long generation) {
        resetEvents.offer(generation);
    }

    @Override
    public void ack(long generation, int messageId, int qos) {
        Connection current = connection;
        if (current == null || current.generation() != generation) {
            return; // eski bağlantı: onay yeni bağlantıya gönderilmez
        }
        try {
            current.client().messageArrivedComplete(messageId, qos);
        } catch (MqttException e) {
            LOG.warn("PUBACK gönderilemedi (messageId={}); bağlantı kopmuş olabilir: {}", messageId, e.toString());
        }
    }

    private void run() {
        Backoff backoff = new Backoff(1_000, 30_000);
        boolean first = true;
        while (!stopping) {
            long generation = acker.reset(); // yeni nesil: eski bağlantıya ait her şey geçersiz
            resetEvents.clear();
            try {
                connectAndSubscribe(generation);
                backoff.reset();
                if (!first) {
                    stats.reconnected();
                }
                first = false;
                awaitReset(generation);
            } catch (MqttException | RuntimeException e) {
                LOG.warn("MQTT bağlantısı kurulamadı ya da koptu: {}", e.toString());
            } finally {
                closeConnection(stopping);
            }
            if (stopping) {
                break;
            }
            long delay = backoff.nextDelayMs();
            LOG.info("{} ms sonra MQTT'ye yeniden bağlanılacak", delay);
            try {
                if (stopSignal.await(delay, TimeUnit.MILLISECONDS)) {
                    break;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void connectAndSubscribe(long generation) throws MqttException {
        MqttConnectionSettings settings = config.mqtt();
        MqttAsyncClient client = new MqttAsyncClient(settings.serverUri(), config.clientId(), new MemoryPersistence());
        client.setManualAcks(true);
        client.setCallback(new Callback(generation));
        // CONNACK'ten hemen sonra yeniden iletilen mesajların onayı için bağlantı nesnesi önce kaydedilir
        connection = new Connection(generation, client);
        client.connect(connectOptions(settings)).waitForCompletion(CONNECT_TIMEOUT_MS);
        IMqttToken subscription = client.subscribe(config.topicFilter(), SUBSCRIBE_QOS);
        subscription.waitForCompletion(SUBSCRIBE_TIMEOUT_MS);
        int[] granted = subscription.getGrantedQos();
        if (granted == null || granted.length == 0 || granted[0] != SUBSCRIBE_QOS) {
            throw new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED);
        }
        LOG.info("MQTT'ye bağlanıldı ve abone olundu: {} clientId={} abonelik={} (kalıcı oturum, manuel onay, nesil {})",
                settings.serverUri(), config.clientId(), config.topicFilter(), generation);
    }

    /** Bu nesildeki bağlantıyı koparmak için bir istek ya da bağlantı kaybı gelene kadar bekler. */
    private void awaitReset(long generation) {
        while (!stopping) {
            try {
                Long requested = resetEvents.poll(500, TimeUnit.MILLISECONDS);
                if (requested != null && requested == generation) {
                    LOG.warn("Bağlantı yenileniyor (nesil {}): onaylanmamış mesajlar broker tarafından yeniden iletilecek",
                            generation);
                    return;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void closeConnection(boolean graceful) {
        Connection current = connection;
        connection = null;
        if (current == null) {
            return;
        }
        MqttAsyncClient client = current.client();
        try {
            if (graceful && client.isConnected()) {
                client.disconnect(3_000).waitForCompletion(5_000);
            } else {
                client.disconnectForcibly(0, 1_000, false);
            }
        } catch (MqttException e) {
            LOG.debug("Bağlantı kapatılırken hata: {}", e.toString());
        }
        try {
            client.close(true);
        } catch (MqttException e) {
            LOG.debug("İstemci kapatılırken hata: {}", e.toString());
        }
    }

    private final class Callback implements MqttCallback {

        private final long generation;

        Callback(long generation) {
            this.generation = generation;
        }

        @Override
        public void connectionLost(Throwable cause) {
            LOG.warn("MQTT bağlantısı koptu (nesil {}): {}", generation, cause.toString());
            resetEvents.offer(generation);
        }

        /** Hiçbir koşulda istisna fırlatmaz (fırlatırsa Paho istemciyi kapatır) ve bağlantıyı burada kesmez. */
        @Override
        public void messageArrived(String topic, MqttMessage message) {
            try {
                ingestor.onMessage(generation, topic, message.getPayload(), message.getId(), message.getQos());
            } catch (Throwable t) {
                LOG.error("Mesaj işlenirken beklenmeyen hata, mesaj ONAYLANMADI: {}", t.toString());
                requestReset(generation);
            }
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
            // Yalnızca yayın yapan istemciler için anlamlı; biz yayın yapmıyoruz
        }
    }
}
