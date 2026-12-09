package tr.edu.sakarya.iot.processing;

/**
 * Veritabanı işlemi başarısız oldu. {@link Kind} bir sonraki adımı belirler:
 * <ul>
 *   <li>{@code TRANSIENT}: geçici (bağlantı koptu, veritabanı yeniden başlıyor, kilitlenme). Aynı işlem bekleyip
 *       yeniden denenir; offset ilerlemez, hiçbir şey kaybolmaz.</li>
 *   <li>{@code DATA}: sorun bu kayda özgü (geçersiz değer, kısıt ihlali). Toplu işlem kayıt kayıt ayrıştırılır,
 *       sorunlu kayıt {@code rejected_messages}'a yazılır.</li>
 *   <li>{@code FATAL}: yapılandırma/şema sorunu (yanlış parola, tablo yok, yetki yok). Yeniden denemek işe yaramaz;
 *       servis durur ve offset ilerlemez.</li>
 * </ul>
 * Bilinmeyen hata kodları bilerek TRANSIENT sayılır: yanlışlıkla geçerli veriyi reddetmektense gürültülü biçimde
 * tekrar denemek (veri kaybı yok) daha güvenlidir.
 */
public final class StoreException extends Exception {

    public enum Kind { TRANSIENT, DATA, FATAL }

    private final Kind kind;

    public StoreException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public StoreException(Kind kind, String message) {
        this(kind, message, null);
    }

    public Kind kind() {
        return kind;
    }
}
