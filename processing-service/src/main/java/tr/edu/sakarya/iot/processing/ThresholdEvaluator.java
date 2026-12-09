package tr.edu.sakarya.iot.processing;

import java.util.Optional;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * Eşik kuralı: değer alt eşiğin altındaysa ya da üst eşiğin üstündeyse alarm. Değer eşiğe TAM eşitse alarm yoktur
 * ("min <= değer <= max" normaldir). Saf mantıktır; veritabanına dokunmaz.
 *
 * <p>Alarm iletisi bilerek ASCII'dir (ç, ğ, ı, ö, ş, ü yok): Windows konsolunda ve ekran görüntülerinde Türkçe
 * karakterler bozulabiliyor (problem notları P1).
 */
public final class ThresholdEvaluator {

    private ThresholdEvaluator() {
    }

    /** Alarm gerekiyorsa iletiyi, gerekmiyorsa boş döndürür. */
    public static Optional<String> evaluate(SensorType type, double value, Threshold threshold) {
        if (value > threshold.max()) {
            return Optional.of("deger " + value + " ust esik " + threshold.max() + " uzerinde (" + type + ")");
        }
        if (value < threshold.min()) {
            return Optional.of("deger " + value + " alt esik " + threshold.min() + " altinda (" + type + ")");
        }
        return Optional.empty();
    }
}
