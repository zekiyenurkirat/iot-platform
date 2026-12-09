package tr.edu.sakarya.iot.ingestion;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tr.edu.sakarya.iot.common.util.LogSanitizer;
import tr.edu.sakarya.iot.ingestion.InboundValidator.Accepted;
import tr.edu.sakarya.iot.ingestion.InboundValidator.Decision;
import tr.edu.sakarya.iot.ingestion.InboundValidator.Rejected;
import tr.edu.sakarya.iot.ingestion.OrderedAcker.Arrival;
import tr.edu.sakarya.iot.ingestion.OrderedAcker.Ticket;

/**
 * Servisin çekirdeği: her MQTT mesajı için doğrula, geçerliyse Kafka'ya yaz, MQTT onayını ANCAK Kafka yazımı
 * onaylandıktan sonra ver. Paho ve Kafka'yı bilmez; arayüzlerle (sahte nesnelerle) test edilir.
 *
 * <ul>
 *   <li>Geçerli mesaj: Kafka yazımı başarılı olunca {@link OrderedAcker#complete} çağrılır (onay sıraya girer).</li>
 *   <li>Geçersiz mesaj: loglanır, "reddedilen" sayılır ve ONAYLANIR (onaylanmazsa her yeniden bağlanışta tekrar
 *       gelirdi); Kafka'ya yazılmaz.</li>
 *   <li>Kafka hatası: mesaj ONAYLANMAZ; bağlantının yenilenmesi istenir. Oturum kalıcı olduğundan broker
 *       onaylanmamış mesajı yeniden yollar (MQTT-4.4.0-1).</li>
 * </ul>
 */
public final class Ingestor {

    private static final Logger LOG = LoggerFactory.getLogger(Ingestor.class);
    private static final int LOG_BODY_CHARS = 120;

    private final InboundValidator validator;
    private final ReadingSink sink;
    private final OrderedAcker acker;
    private final IngestionStats stats;
    private final ConnectionResetRequester resetRequester;

    public Ingestor(InboundValidator validator, ReadingSink sink, OrderedAcker acker, IngestionStats stats,
                    ConnectionResetRequester resetRequester) {
        this.validator = validator;
        this.sink = sink;
        this.acker = acker;
        this.stats = stats;
        this.resetRequester = resetRequester;
    }

    /** MQTT geri çağrısından çağrılır; hızlı dönmelidir (Kafka yazımı asenkron). Hiçbir durumda istisna fırlatmaz. */
    public void onMessage(long generation, String topic, byte[] payload, int messageId, int qos) {
        // QoS 0 mesajın onayı (PUBACK) yoktur ve messageId'si 0'dır: sıralı onay kuyruğuna girmez (bilet null).
        // Aboneliğimiz QoS 1'dir; yayıncı QoS 1 kullanmalıdır (simülatör kullanır). QoS 0 yalnızca en iyi çabayla işlenir.
        Ticket ticket = null;
        if (qos > 0) {
            Arrival arrival = acker.arrived(generation, messageId, qos);
            if (arrival.status() == OrderedAcker.Status.STALE) {
                LOG.debug("Eski bağlantıya ait mesaj yok sayıldı (messageId={})", messageId);
                return;
            }
            if (arrival.status() == OrderedAcker.Status.DUPLICATE_PENDING) {
                LOG.debug("Aynı messageId zaten işleniyor, tekrar işlenmedi (messageId={})", messageId);
                return;
            }
            ticket = arrival.ticket();
        }
        stats.received();

        Decision decision;
        try {
            decision = validator.decide(topic, payload);
        } catch (RuntimeException e) {
            // Beklenmeyen hata (kodda hata): sessizce onaylayıp mesajı kaybetmeyiz; onaylamayız, bağlantı yenilenir
            stats.processingError();
            LOG.error("Doğrulama sırasında beklenmeyen hata, mesaj ONAYLANMADI: {}", e.toString());
            if (ticket != null) {
                resetRequester.requestReset(ticket.generation());
            }
            return;
        }

        if (decision instanceof Rejected rejected) {
            stats.rejected();
            LOG.warn("REDDEDİLDİ konu='{}' nedenler={} gövde(ilk {} karakter)='{}'",
                    LogSanitizer.clean(topic, 80), rejected.reasons().stream().map(r -> LogSanitizer.clean(r, 200)).toList(),
                    LOG_BODY_CHARS, LogSanitizer.clean(new String(payload, StandardCharsets.UTF_8), LOG_BODY_CHARS));
            complete(ticket);
            return;
        }

        Accepted accepted = (Accepted) decision;
        final Ticket finalTicket = ticket;
        CompletableFuture<Void> future;
        try {
            future = sink.send(accepted.key(), accepted.value());
        } catch (RuntimeException e) {
            onKafkaFailure(finalTicket, e);
            return;
        }
        future.whenComplete((ok, error) -> {
            if (error == null) {
                stats.kafkaWritten();
                complete(finalTicket);
            } else {
                onKafkaFailure(finalTicket, error);
            }
        });
    }

    private void complete(Ticket ticket) {
        if (ticket != null) {
            acker.complete(ticket);
        }
    }

    private void onKafkaFailure(Ticket ticket, Throwable error) {
        stats.kafkaFailed();
        if (ticket == null) {
            LOG.error("QoS 0 mesaj Kafka'ya yazılamadı; onay mekanizması olmadığı için yeniden iletilmeyecek: {}",
                    error.toString());
            return;
        }
        if (!acker.isCurrent(ticket)) {
            LOG.warn("Eski bağlantıya ait Kafka hatası yok sayıldı: {}", error.toString());
            return;
        }
        LOG.error("Kafka yazımı başarısız, mesaj ONAYLANMADI; bağlantı yenilenecek (nesil {}): {}",
                ticket.generation(), error.toString());
        resetRequester.requestReset(ticket.generation());
    }
}
