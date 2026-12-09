package tr.edu.sakarya.iot.common.util;

/**
 * Dışarıdan gelen metni loga güvenle yazmak için: kontrol karakterlerini (satır sonu dahil) boşluğa çevirir ve
 * uzunluğu sınırlar. Böylece gelen mesaj loga sahte satır ekleyemez (log enjeksiyonu) ve log şişmez.
 */
public final class LogSanitizer {

    private LogSanitizer() {
    }

    /** Kontrol karakterlerini boşluğa çevirir; {@code maxChars}'tan uzunsa keser ve kaç karakter atıldığını yazar. */
    public static String clean(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(text.length(), maxChars + 24));
        int kept = 0;
        int totalChars = text.codePointCount(0, text.length());
        for (int i = 0; i < text.length() && kept < maxChars; ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            boolean control = Character.isISOControl(cp) || cp == 0x2028 || cp == 0x2029;
            sb.appendCodePoint(control ? ' ' : cp);
            kept++;
        }
        if (totalChars > kept) {
            sb.append("…(+").append(totalChars - kept).append(" karakter)");
        }
        return sb.toString();
    }
}
