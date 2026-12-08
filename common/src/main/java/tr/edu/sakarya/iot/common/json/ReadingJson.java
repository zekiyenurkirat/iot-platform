package tr.edu.sakarya.iot.common.json;

import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.validation.ReadingValidator;
import tr.edu.sakarya.iot.common.validation.ValidationResult;

/**
 * SensorReading <-> JSON dönüşümü. Simülatör {@link #toJson} ile yazar, veri alım servisi
 * {@link #parse} ile okuyup doğrular.
 *
 * <p>Okuma katıdır: aynı anahtarın iki kez geçmesi ve JSON'dan sonra artık içerik reddedilir.
 */
public final class ReadingJson {

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private final ReadingValidator validator = new ReadingValidator();

    /** JSON metnini okur ve şemaya göre doğrular. Hiçbir durumda istisna fırlatmaz. */
    public ValidationResult parse(String json) {
        if (json == null) {
            return ValidationResult.invalid(List.of("Mesaj boş (null)"));
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JacksonException e) {
            // Tam mesaj değil yalnızca hatanın kısa açıklaması: log şişmesini ve içerik sızdırmayı önler.
            return ValidationResult.invalid(List.of("Geçersiz JSON: " + e.getOriginalMessage()));
        }
        return validator.validate(root);
    }

    /** Okumayı JSON'a çevirir; alan sırası Tablo 4.1 / Tablo 4.2 ile aynıdır, zaman ISO-8601 UTC yazılır. */
    public String toJson(SensorReading reading) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("eventId", reading.eventId().toString());
        node.put("deviceId", reading.deviceId());
        node.put("sensorType", reading.sensorType().name());
        node.put("value", reading.value());
        node.put("unit", reading.unit());
        node.put("timestamp", reading.timestamp().toString());
        return MAPPER.writeValueAsString(node);
    }
}
