package tr.edu.sakarya.iot.common.validation;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * Bir JSON mesajının Tablo 4.1'deki şemaya uyup uymadığını denetler.
 *
 * <p>Kurallar: altı alanın hepsi zorunlu; bilinmeyen alan yasak (Jackson 3 bunu varsayılan olarak
 * yapmaz, bu yüzden burada açıkça denetlenir); alan türleri katı (sayı alanına metin kabul edilmez).
 * Tüm hatalar birlikte raporlanır, ilk hatada durulmaz.
 */
public final class ReadingValidator {

    /** Kabul edilen alan adları: SensorReading kaydının bileşenlerinden okunur (tek doğruluk kaynağı). */
    public static final List<String> FIELD_NAMES = Arrays.stream(SensorReading.class.getRecordComponents())
            .map(RecordComponent::getName)
            .toList();

    /** MQTT konusu sensors/{deviceId}/{sensorType} olduğu için +, # ve / yasaktır; izinli küme dar tutulur. */
    /** Cihaz adı kuralı; sorgulama API'si de {@code deviceId} girdilerini bununla denetler. */
    public static final String DEVICE_ID_REGEX = "[A-Za-z0-9_-]{1,64}";

    private static final Pattern DEVICE_ID = Pattern.compile(DEVICE_ID_REGEX);

    private static final int MAX_UNIT_LENGTH = 16;

    public ValidationResult validate(JsonNode root) {
        if (root == null || !root.isObject()) {
            return ValidationResult.invalid(List.of("Mesaj bir JSON nesnesi olmalı"));
        }
        List<String> errors = new ArrayList<>();

        for (String name : root.propertyNames()) {
            if (!FIELD_NAMES.contains(name)) {
                errors.add("Bilinmeyen alan: " + name);
            }
        }

        UUID eventId = readEventId(root, errors);
        String deviceId = readDeviceId(root, errors);
        SensorType sensorType = readSensorType(root, errors);
        Double value = readValue(root, errors);
        String unit = readUnit(root, errors);
        Instant timestamp = readTimestamp(root, errors);

        if (!errors.isEmpty()) {
            return ValidationResult.invalid(errors);
        }
        return ValidationResult.valid(new SensorReading(eventId, deviceId, sensorType, value, unit, timestamp));
    }

    private static UUID readEventId(JsonNode root, List<String> errors) {
        String text = requiredText(root, "eventId", errors);
        if (text == null) {
            return null;
        }
        try {
            UUID uuid = UUID.fromString(text);
            // UUID.fromString "1-1-1-1-1" gibi eksik biçimleri de kabul eder; kurallı 36 karakterlik biçim istenir.
            if (!uuid.toString().equalsIgnoreCase(text)) {
                errors.add("eventId kurallı UUID biçiminde olmalı");
                return null;
            }
            return uuid;
        } catch (IllegalArgumentException e) {
            errors.add("eventId geçerli bir UUID olmalı");
            return null;
        }
    }

    private static String readDeviceId(JsonNode root, List<String> errors) {
        String text = requiredText(root, "deviceId", errors);
        if (text == null) {
            return null;
        }
        if (!DEVICE_ID.matcher(text).matches()) {
            errors.add("deviceId yalnızca harf, rakam, '-' ve '_' içermeli (1-64 karakter)");
            return null;
        }
        return text;
    }

    private static SensorType readSensorType(JsonNode root, List<String> errors) {
        String text = requiredText(root, "sensorType", errors);
        if (text == null) {
            return null;
        }
        try {
            return SensorType.valueOf(text);
        } catch (IllegalArgumentException e) {
            errors.add("sensorType TEMPERATURE, HUMIDITY veya VIBRATION olmalı");
            return null;
        }
    }

    private static Double readValue(JsonNode root, List<String> errors) {
        JsonNode node = root.get("value");
        if (node == null) {
            errors.add("Eksik alan: value");
            return null;
        }
        if (!node.isNumber()) {
            errors.add("value bir sayı olmalı");
            return null;
        }
        double number = node.doubleValue();
        if (!Double.isFinite(number)) {
            errors.add("value sonlu bir sayı olmalı");
            return null;
        }
        return number;
    }

    private static String readUnit(JsonNode root, List<String> errors) {
        String text = requiredText(root, "unit", errors);
        if (text == null) {
            return null;
        }
        if (text.isBlank() || text.length() > MAX_UNIT_LENGTH) {
            errors.add("unit boş olmamalı ve en fazla " + MAX_UNIT_LENGTH + " karakter olmalı");
            return null;
        }
        // NUL karakteri gibi kontrol karakterleri PostgreSQL metin sütununa yazılamaz (SQLState 22021) ve loga sahte satır
        // ekletebilir; deviceId için aynı koruma DEVICE_ID deseninden gelir (problem notları P11). Değer yansıtılmaz.
        if (containsUnsafeChar(text)) {
            errors.add("unit kontrol karakteri (satır sonu, NUL vb.) ya da eşlenmemiş vekil karakter içermemeli");
            return null;
        }
        return text;
    }

    /** ISO kontrol karakterleri (NUL, satır sonu, ESC, 0x85 ...), U+2028/U+2029 ve eşlenmemiş UTF-16 vekil karakterleri. */
    static boolean containsUnsafeChar(String text) {
        return text.codePoints().anyMatch(cp -> Character.isISOControl(cp) || cp == 0x2028 || cp == 0x2029
                || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE));
    }

    private static Instant readTimestamp(JsonNode root, List<String> errors) {
        String text = requiredText(root, "timestamp", errors);
        if (text == null) {
            return null;
        }
        // Tüm zamanlar UTC ve ISO-8601: yalnızca 'Z' ile biten zaman kabul edilir, ofsetli biçim (+03:00) reddedilir.
        if (!text.endsWith("Z")) {
            errors.add("timestamp UTC olmalı (ISO-8601, 'Z' ile biten)");
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            errors.add("timestamp geçerli bir ISO-8601 zamanı olmalı");
            return null;
        }
    }

    /** Alanın var olduğunu ve JSON metni olduğunu denetler; sorun varsa hata ekler ve null döndürür. */
    private static String requiredText(JsonNode root, String field, List<String> errors) {
        JsonNode node = root.get(field);
        if (node == null) {
            errors.add("Eksik alan: " + field);
            return null;
        }
        if (!node.isString()) {
            errors.add(field + " bir metin olmalı");
            return null;
        }
        return node.stringValue();
    }
}
