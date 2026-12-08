package tr.edu.sakarya.iot.ingestion;

import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * MQTT onaylarını (PUBACK) mesajların GELİŞ SIRASIYLA gönderir.
 *
 * <p>Neden: MQTT 3.1.1 Bölüm 4.6 [MQTT-4.6.0-2]: istemci PUBACK paketlerini ilgili PUBLISH paketlerini aldığı
 * sırayla göndermek ZORUNDADIR. Kafka onayları ise farklı sırada gelebilir (3 bölüm). Bu yüzden her mesaj bir
 * kuyruğa girer; yalnızca kuyruğun BAŞINDAKİ tamamlanmış mesajlar için onay gönderilir, arkadakiler başı bekler.
 *
 * <p>Nesil (generation) sayacı: her yeniden bağlanışta {@link #reset()} nesli artırır ve kuyruğu temizler. Eski
 * bağlantıdan geç gelen bir varış ya da Kafka tamamlaması nesli eşleşmediği için yok sayılır; böylece yeni
 * bağlantıda aynı numaralı başka bir mesajı yanlışlıkla onaylayamaz. Onaylanmamış mesajları broker yeniden yollar.
 *
 * <p>Onaylar tek bir {@link Executor} üzerinden, kuyruk sırasıyla gönderilir (Kafka'nın iş parçacığı bloklanmasın).
 */
public final class OrderedAcker {

    private static final Logger LOG = LoggerFactory.getLogger(OrderedAcker.class);

    /** Bir mesajın "bileti": hangi nesilde, kaçıncı sırada geldi. */
    public record Ticket(long generation, long sequence, int messageId, int qos) {
    }

    public enum Status {
        /** Yeni mesaj, kuyruğa alındı. */
        NEW,
        /** Aynı messageId zaten işleniyor (aynı bağlantıda yeniden gönderim); tekrar işlenmez. */
        DUPLICATE_PENDING,
        /** Eski bağlantıya ait varış; yok sayıldı, onaylanmadığı için broker yeniden yollayacak. */
        STALE
    }

    public record Arrival(Status status, Ticket ticket) {
    }

    private static final class Entry {
        final Ticket ticket;
        boolean done;

        Entry(Ticket ticket) {
            this.ticket = ticket;
        }
    }

    private final Object lock = new Object();
    private final AckSender sender;
    private final Executor ackExecutor;
    private final IngestionStats stats;
    private final LinkedHashMap<Long, Entry> queue = new LinkedHashMap<>();
    private final HashMap<Integer, Entry> byMessageId = new HashMap<>();
    private long generation;
    private long nextSequence;

    public OrderedAcker(AckSender sender, Executor ackExecutor, IngestionStats stats) {
        this.sender = sender;
        this.ackExecutor = ackExecutor;
        this.stats = stats;
    }

    /** Yeni bir bağlantı nesli başlatır: kuyruk temizlenir, eski nesle ait her şey geçersiz olur. */
    public long reset() {
        synchronized (lock) {
            stats.discardedOnReset(queue.size());
            queue.clear();
            byMessageId.clear();
            generation++;
            lock.notifyAll();
            return generation;
        }
    }

    public long currentGeneration() {
        synchronized (lock) {
            return generation;
        }
    }

    public boolean isCurrent(Ticket ticket) {
        synchronized (lock) {
            return ticket.generation() == generation;
        }
    }

    /** Mesaj geldi: geliş sırasına yazılır. Eski nesilse ya da aynı numara zaten işleniyorsa yeni kayıt açılmaz. */
    public Arrival arrived(long messageGeneration, int messageId, int qos) {
        synchronized (lock) {
            if (messageGeneration != generation) {
                stats.staleIgnored();
                return new Arrival(Status.STALE, null);
            }
            Entry existing = byMessageId.get(messageId);
            if (existing != null) {
                return new Arrival(Status.DUPLICATE_PENDING, existing.ticket);
            }
            Ticket ticket = new Ticket(generation, ++nextSequence, messageId, qos);
            Entry entry = new Entry(ticket);
            queue.put(ticket.sequence(), entry);
            byMessageId.put(messageId, entry);
            return new Arrival(Status.NEW, ticket);
        }
    }

    /** Mesajın işi bitti (Kafka yazıldı ya da mesaj reddedildi). Başı tamamlanmışsa onaylar sırayla gönderilir. */
    public void complete(Ticket ticket) {
        synchronized (lock) {
            if (ticket.generation() != generation) {
                stats.staleIgnored();
                LOG.debug("Eski bağlantıya ait tamamlama yok sayıldı (nesil {}, şimdiki {})", ticket.generation(), generation);
                return;
            }
            Entry entry = queue.get(ticket.sequence());
            if (entry == null) {
                return;
            }
            entry.done = true;
            releaseReady();
        }
    }

    /** Kilit altında çağrılır. Baştan başlayarak tamamlanmış kayıtları kuyruktan çıkarır ve onay gönderimini sıraya koyar. */
    private void releaseReady() {
        Iterator<Entry> it = queue.values().iterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            if (!entry.done) {
                break;
            }
            it.remove();
            byMessageId.remove(entry.ticket.messageId());
            Ticket ticket = entry.ticket;
            ackExecutor.execute(() -> sendAck(ticket));
        }
        if (queue.isEmpty()) {
            lock.notifyAll();
        }
    }

    private void sendAck(Ticket ticket) {
        synchronized (lock) {
            if (ticket.generation() != generation) {
                // Onay sıraya konduktan sonra bağlantı yenilendi: bu numara artık başka bir mesajı gösterebilir
                stats.staleIgnored();
                return;
            }
        }
        try {
            sender.ack(ticket.generation(), ticket.messageId(), ticket.qos());
            stats.ackSent();
        } catch (RuntimeException e) {
            LOG.warn("MQTT onayı gönderilemedi (messageId={}): {}", ticket.messageId(), e.toString());
        }
    }

    /** Onay bekleyen (kuyruktaki) mesaj sayısı. */
    public int pendingCount() {
        synchronized (lock) {
            return queue.size();
        }
    }

    /** Kuyruk boşalana kadar bekler; süre dolarsa false döner. */
    public boolean awaitDrained(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        synchronized (lock) {
            while (!queue.isEmpty()) {
                long remainingMs = (deadline - System.nanoTime()) / 1_000_000L;
                if (remainingMs <= 0) {
                    return false;
                }
                try {
                    lock.wait(remainingMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return true;
        }
    }
}
