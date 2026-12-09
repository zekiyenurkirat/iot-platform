package tr.edu.sakarya.iot.ingestion;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.util.LogSanitizer;
import tr.edu.sakarya.iot.common.validation.ValidationResult;

/**
 * MQTT'den gelen bir mesajın Kafka'ya yazılıp yazılmayacağına karar verir. Sıra: (1) boyut üst sınırı,
 * (2) UTF-8, (3) konu biçimi, (4) şema doğrulaması (common modülü), (5) konu ile gövde tutarlılığı.
 *
 * <p>Konu {@code sensors/{deviceId}/{sensorType}} biçimindedir. Gövdedeki deviceId ve sensorType konudakiyle aynı
 * olmalı: aksi halde bir cihaz başka bir cihaz adına veri yazıyor olabilir (U9'daki erişim listesiyle birlikte
 * ikinci savunma). Geçerli mesaj Kafka'ya olduğu gibi (alındığı metin) gider; anahtar doğrulanmış deviceId'dir.
 */
public final class InboundValidator {

    /** Karar: kabul (Kafka'ya yazılır) ya da ret (nedenleriyle). */
    public sealed interface Decision permits Accepted, Rejected {
    }

    public record Accepted(String key, String value) implements Decision {
    }

    public record Rejected(List<String> reasons) implements Decision {
        public Rejected {
            reasons = List.copyOf(reasons);
        }
    }

    static final String TOPIC_PREFIX = "sensors";

    private final int maxPayloadBytes;
    private final ReadingJson json = new ReadingJson();

    public InboundValidator(int maxPayloadBytes) {
        if (maxPayloadBytes <= 0) {
            throw new IllegalArgumentException("Boyut sınırı 0'dan büyük olmalı");
        }
        this.maxPayloadBytes = maxPayloadBytes;
    }

    public Decision decide(String topic, byte[] payload) {
        if (payload.length > maxPayloadBytes) {
            // Çok büyük mesaj ayrıştırılmaz bile (bellek ve işlemci harcatmasın)
            return new Rejected(List.of("payload en fazla " + maxPayloadBytes + " bayt olmalı (gelen: "
                    + payload.length + " bayt)"));
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(payload))
                    .toString();
        } catch (CharacterCodingException e) {
            return new Rejected(List.of("payload geçerli UTF-8 değil"));
        }

        List<String> reasons = new ArrayList<>();
        String[] parts = topic.split("/", -1);
        boolean topicOk = parts.length == 3 && TOPIC_PREFIX.equals(parts[0]) && !parts[1].isEmpty()
                && !parts[2].isEmpty();
        if (!topicOk) {
            reasons.add("konu sensors/{deviceId}/{sensorType} biçiminde olmalı");
        }

        ValidationResult result = json.parse(text);
        if (!result.isValid()) {
            reasons.addAll(result.errors());
        } else if (topicOk) {
            SensorReading reading = result.reading();
            if (!reading.deviceId().equals(parts[1])) {
                reasons.add("konudaki deviceId ('" + LogSanitizer.clean(parts[1], 40)
                        + "') gövdedeki deviceId ile uyuşmuyor");
            }
            if (!reading.sensorType().name().equals(parts[2])) {
                reasons.add("konudaki sensorType ('" + LogSanitizer.clean(parts[2], 40)
                        + "') gövdedeki sensorType ile uyuşmuyor");
            }
        }

        if (!reasons.isEmpty()) {
            return new Rejected(reasons);
        }
        return new Accepted(result.reading().deviceId(), text);
    }
}
