package tr.edu.sakarya.iot.processing;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.util.LogSanitizer;
import tr.edu.sakarya.iot.common.validation.ValidationResult;

/**
 * Kafka'dan gelen baytları okumaya çevirir. Veri alım servisi geçersiz mesajı Kafka'ya zaten yazmaz; buradaki
 * doğrulama "derinlemesine savunma"dır (başka bir üretici yazmış olabilir, konu elle bozulmuş olabilir).
 * Aynı {@link ReadingJson} kullanıldığı için kurallar iki serviste birebir aynıdır. Hiçbir durumda istisna fırlatmaz.
 */
public final class RecordDecoder {

    private final ReadingJson json = new ReadingJson();

    /** Ya bir okuma ya da ret nedenleri taşır. */
    public record Decoded(SensorReading reading, List<String> errors) {
        public boolean isValid() {
            return reading != null;
        }

        /** Tek satırlık ret nedeni (kontrol karakterleri temizlenmiş, uzunluğu sınırlı). */
        public String reason() {
            return LogSanitizer.clean(String.join("; ", errors), 450);
        }
    }

    public Decoded decode(byte[] value) {
        if (value == null) {
            return rejected("Mesaj gövdesi boş (null)");
        }
        String text;
        try {
            // Katı çözümleme: geçersiz UTF-8 baytı sessizce '?' olmasın, mesaj reddedilsin
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(value)).toString();
        } catch (CharacterCodingException e) {
            return rejected("Mesaj geçerli UTF-8 değil");
        }
        ValidationResult result = json.parse(text);
        if (result.isValid()) {
            return new Decoded(result.reading(), List.of());
        }
        return new Decoded(null, result.errors());
    }

    private static Decoded rejected(String error) {
        return new Decoded(null, List.of(error));
    }
}
