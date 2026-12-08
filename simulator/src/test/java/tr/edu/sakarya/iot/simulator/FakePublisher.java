package tr.edu.sakarya.iot.simulator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

/** Testlerde broker yerine kullanılan sahte yayıncı: gönderilenleri kaydeder, davranışı dışarıdan verilir. */
final class FakePublisher implements MessagePublisher {

    record Sent(String topic, String payload) {
    }

    final List<Sent> sent = Collections.synchronizedList(new ArrayList<>());
    final AtomicInteger connectCalls = new AtomicInteger();
    final AtomicInteger closeCalls = new AtomicInteger();
    volatile boolean connected = true;
    volatile RuntimeException connectFailure;
    private final IntFunction<CompletableFuture<Void>> behavior;

    FakePublisher(IntFunction<CompletableFuture<Void>> behavior) {
        this.behavior = behavior;
    }

    /** Her mesaja hemen onay (PUBACK) verir. */
    static FakePublisher acknowledgingAll() {
        return new FakePublisher(i -> CompletableFuture.completedFuture(null));
    }

    /** Verilen sıradaki (0'dan başlayan) yayınlar hata ile biter, diğerleri onaylanır. */
    static FakePublisher failingWhen(IntPredicate shouldFail) {
        return new FakePublisher(i -> shouldFail.test(i)
                ? CompletableFuture.failedFuture(new IllegalStateException("sahte hata #" + i))
                : CompletableFuture.completedFuture(null));
    }

    /** Hiçbir mesajı onaylamaz (broker yanıt vermiyor). */
    static FakePublisher neverAcknowledging() {
        return new FakePublisher(i -> new CompletableFuture<>());
    }

    @Override
    public void connect() {
        connectCalls.incrementAndGet();
        RuntimeException failure = connectFailure;
        if (failure != null) {
            throw failure;
        }
    }

    @Override
    public CompletableFuture<Void> publish(String topic, String payload) {
        int index;
        synchronized (sent) {
            index = sent.size();
            sent.add(new Sent(topic, payload));
        }
        return behavior.apply(index);
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    @Override
    public void close() {
        closeCalls.incrementAndGet();
    }
}
