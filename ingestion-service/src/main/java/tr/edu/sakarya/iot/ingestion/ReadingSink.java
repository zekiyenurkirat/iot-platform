package tr.edu.sakarya.iot.ingestion;

import java.util.concurrent.CompletableFuture;

/** Doğrulanmış okumanın yazıldığı yer (Kafka). Arayüz sayesinde testlerde gerçek Kafka gerekmez. */
public interface ReadingSink {

    /**
     * Mesajı yazmayı başlatır. Dönen sonuç, Kafka yazımı onaylandığında tamamlanır; hata olursa istisnayla biter.
     * MQTT onayı ancak bu sonuç başarıyla tamamlanınca verilir.
     */
    CompletableFuture<Void> send(String key, String value);
}
