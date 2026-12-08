package tr.edu.sakarya.iot.common.validation;

import java.util.List;
import tr.edu.sakarya.iot.common.model.SensorReading;

/**
 * Doğrulama sonucu: ya geçerli bir okuma ya da hata listesi taşır, ikisini birden değil.
 *
 * <p>İstisna fırlatmak yerine hata listesi döndürülür; böylece veri alım servisi mesajın neden
 * reddedildiğini loglayabilir ve "reddedilen" sayacını artırabilir.
 */
public record ValidationResult(SensorReading reading, List<String> errors) {

    public ValidationResult {
        errors = List.copyOf(errors);
        if ((reading == null) == errors.isEmpty()) {
            throw new IllegalArgumentException("Sonuç ya bir okuma ya da en az bir hata içermelidir");
        }
    }

    public static ValidationResult valid(SensorReading reading) {
        return new ValidationResult(reading, List.of());
    }

    public static ValidationResult invalid(List<String> errors) {
        return new ValidationResult(null, errors);
    }

    public boolean isValid() {
        return reading != null;
    }
}
