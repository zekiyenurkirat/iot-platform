package tr.edu.sakarya.iot.ingestion;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;

/** Testlerin ortak sahte nesneleri ve örnek veri üreticileri. */
final class TestSupport {

    private TestSupport() {
    }

    static String validJson(String deviceId, SensorType type) {
        return new ReadingJson().toJson(new SensorReading(UUID.randomUUID(), deviceId, type, 23.5, "C",
                Instant.parse("2000-01-01T00:00:00Z")));
    }

    static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    static String topic(String deviceId, SensorType type) {
        return "sensors/" + deviceId + "/" + type.name();
    }

    /** Gönderilen onayları kaydeder. */
    static final class RecordingAckSender implements AckSender {
        record Ack(long generation, int messageId, int qos) {
        }

        final List<Ack> acks = new ArrayList<>();

        @Override
        public synchronized void ack(long generation, int messageId, int qos) {
            acks.add(new Ack(generation, messageId, qos));
        }

        synchronized List<Integer> ids() {
            return acks.stream().map(Ack::messageId).toList();
        }
    }

    /** Görevleri hemen çalıştırmaz, biriktirir; testte "onay sıraya kondu ama henüz gönderilmedi" durumunu kurar. */
    static final class ManualExecutor implements Executor {
        final List<Runnable> tasks = new ArrayList<>();

        @Override
        public void execute(Runnable command) {
            tasks.add(command);
        }

        void runAll() {
            List<Runnable> copy = new ArrayList<>(tasks);
            tasks.clear();
            copy.forEach(Runnable::run);
        }
    }

    /** Kafka yerine geçen sahte: her yazım için tamamlanması test tarafından belirlenen bir sonuç döner. */
    static final class FakeSink implements ReadingSink {
        record Sent(String key, String value, CompletableFuture<Void> future) {
        }

        final List<Sent> sent = new ArrayList<>();
        RuntimeException throwOnSend;

        @Override
        public CompletableFuture<Void> send(String key, String value) {
            if (throwOnSend != null) {
                throw throwOnSend;
            }
            CompletableFuture<Void> f = new CompletableFuture<>();
            sent.add(new Sent(key, value, f));
            return f;
        }

        void succeed(int index) {
            sent.get(index).future().complete(null);
        }

        void fail(int index) {
            sent.get(index).future().completeExceptionally(new IllegalStateException("kafka kapalı (sahte)"));
        }
    }

    /** Bağlantı yenileme isteklerini kaydeder. */
    static final class RecordingResetRequester implements ConnectionResetRequester {
        final List<Long> requests = new ArrayList<>();

        @Override
        public void requestReset(long generation) {
            requests.add(generation);
        }
    }
}
