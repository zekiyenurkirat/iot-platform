package tr.edu.sakarya.iot.processing;

import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.consumer.CommitFailedException;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.RetriableException;
import org.apache.kafka.common.errors.WakeupException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tr.edu.sakarya.iot.common.util.Backoff;

/**
 * Kafka tüketici döngüsü: <b>oku → veritabanına yaz (COMMIT) → ancak sonra offset'i kaydet</b>.
 *
 * <p>Neden bu sıra: offset'i önce kaydedip sonra çökersek o mesajlar veritabanına hiç yazılmadan "okundu" sayılır
 * (KAYIP). Önce yazıp sonra çökersek mesajlar yeniden okunur ama UNIQUE(event_id) onları mükerrer sayıp eklemez
 * (KAYIP YOK, çift kayıt YOK). Bu yüzden {@code enable.auto.commit=false}: offset'i yalnızca bu sınıf kaydeder.
 *
 * <p>Veritabanı geçici olarak kapalıysa aynı grup bellekte tutulur, bekleyip yeniden denenir; bu sırada bölümler
 * durdurulup (pause) {@code poll()} çağrılmaya devam edilir ki Kafka bizi ölü sayıp gruptan atmasın
 * ({@code max.poll.interval.ms}). Veritabanı gelince kaldığı yerden devam edilir.
 */
public final class ProcessingLoop {

    private static final Logger LOG = LoggerFactory.getLogger(ProcessingLoop.class);

    private final Consumer<String, byte[]> consumer;
    private final BatchProcessor processor;
    private final ProcessingStats stats;
    private final String topic;
    private final Duration pollTimeout;
    private final long retryInitialMs;
    private final long retryMaxMs;
    private volatile boolean stopping;

    public ProcessingLoop(Consumer<String, byte[]> consumer, BatchProcessor processor, ProcessingStats stats,
                          String topic, Duration pollTimeout, long retryInitialMs, long retryMaxMs) {
        this.consumer = consumer;
        this.processor = processor;
        this.stats = stats;
        this.topic = topic;
        this.pollTimeout = pollTimeout;
        this.retryInitialMs = retryInitialMs;
        this.retryMaxMs = retryMaxMs;
    }

    /** Başka bir iş parçacığından (kapanış kancası) çağrılabilir: bekleyen poll()'u uyandırır, döngü biter. */
    public void stop() {
        stopping = true;
        consumer.wakeup();
    }

    /**
     * Durdurulana kadar çalışır; tüketiciyi kapatır.
     *
     * @throws StoreException geçici olmayan veritabanı hatası: servis durmalı, offset ilerletilmemiştir
     */
    public void run() throws StoreException {
        try {
            consumer.subscribe(List.of(topic));
            while (!stopping) {
                ConsumerRecords<String, byte[]> polled;
                try {
                    polled = consumer.poll(pollTimeout);
                } catch (WakeupException e) {
                    if (stopping) {
                        break;
                    }
                    throw e;
                }
                if (polled.isEmpty()) {
                    continue;
                }
                List<InboundRecord> batch = new ArrayList<>(polled.count());
                for (ConsumerRecord<String, byte[]> r : polled) {
                    batch.add(new InboundRecord(r.topic(), r.partition(), r.offset(), Instant.ofEpochMilli(r.timestamp()),
                            r.value()));
                }
                if (!processWithRetry(batch)) {
                    break;   // durdurma istendi; grup işlenmedi, offset ilerletilmeyecek (yeniden okunacak)
                }
                commitOffsets(polled);
            }
        } finally {
            try {
                consumer.close();
            } catch (RuntimeException e) {
                LOG.warn("Tüketici kapatılırken: {}", e.toString());
            }
        }
    }

    /** @return grup işlendiyse true; işlenmeden durdurulduysa false */
    private boolean processWithRetry(List<InboundRecord> batch) throws StoreException {
        Backoff backoff = new Backoff(retryInitialMs, retryMaxMs);
        boolean paused = false;
        while (true) {
            try {
                processor.process(batch);
                if (paused) {
                    consumer.resume(consumer.assignment());
                }
                return true;
            } catch (StoreException e) {
                if (e.kind() != StoreException.Kind.TRANSIENT) {
                    throw e;
                }
                long delay = backoff.nextDelayMs();
                LOG.warn("Veritabanı geçici hata verdi; offset ilerletilmedi, {} ms sonra aynı {} kayıt yeniden denenecek: {}",
                        delay, batch.size(), e.getMessage());
                if (stopping) {
                    return false;
                }
                // Bölümler durdurulmuşken poll() hiç kayıt getirmez; yalnızca hem bekler hem de grup üyeliğini canlı tutar.
                // Her turda yeniden durdururuz: araya bir rebalance girip yeni bölüm atandıysa o da durdurulsun.
                consumer.pause(consumer.assignment());
                paused = true;
                try {
                    if (!consumer.poll(Duration.ofMillis(delay)).isEmpty()) {
                        // Durdurulmuş bölümden kayıt gelmemeli. Gelirse atlayıp offset ilerletmek KAYIP olurdu: dur.
                        throw new IllegalStateException("Bekleme sırasında beklenmeyen kayıt geldi; kayıp riskine karşı durduruluyor");
                    }
                } catch (WakeupException w) {
                    if (stopping) {
                        return false;
                    }
                    throw w;
                }
            }
        }
    }

    /**
     * İşlenen grubun offset'lerini kaydeder: her bölüm için son offset + 1 ("bir sonraki okunacak kayıt").
     * Kayıt başarısız olursa servis durmaz: mesajlar zaten veritabanında, bir sonraki başarılı kayıt bunları da
     * kapsar; en kötü ihtimalle yeniden okunur ve mükerrer sayılır (satır sayısı değişmez).
     */
    private void commitOffsets(ConsumerRecords<String, byte[]> polled) {
        Map<TopicPartition, OffsetAndMetadata> offsets = new HashMap<>();
        for (ConsumerRecord<String, byte[]> r : polled) {
            offsets.merge(new TopicPartition(r.topic(), r.partition()), new OffsetAndMetadata(r.offset() + 1),
                    (a, b) -> a.offset() >= b.offset() ? a : b);
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                consumer.commitSync(offsets);
                stats.offsetCommitted();
                return;
            } catch (WakeupException e) {
                // Kapanış isteği tam commit sırasında geldi. Veritabanı yazımı bitmişti; offset'i yine de kaydet (bir kez daha dene)
                LOG.debug("commitSync sırasında uyandırıldı, yeniden deneniyor");
            } catch (CommitFailedException | RetriableException e) {
                stats.commitFailed();
                LOG.warn("Offset kaydı başarısız (mesajlar veritabanında; yeniden okunursa mükerrer sayılır): {}", e.toString());
                return;
            }
        }
    }
}
