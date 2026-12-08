package tr.edu.sakarya.iot.simulator;

import java.util.Locale;

/** Özeti ekrana yazılacak okunur metne çevirir. */
final class SummaryFormatter {

    private SummaryFormatter() {
    }

    static String format(RunSummary s) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== Simülatör özeti ===\n");
        line(sb, "durum", describe(s.outcome()));
        line(sb, "seed", String.valueOf(s.seed()));
        line(sb, "cihaz sayısı", String.valueOf(s.devices()));
        line(sb, "benzersiz gönderilen", String.valueOf(s.uniqueSent()));
        line(sb, "mükerrer gönderilen", String.valueOf(s.duplicateSent()));
        line(sb, "toplam gönderilen", String.valueOf(s.totalSent()));
        line(sb, "broker onayı (PUBACK)", String.valueOf(s.acknowledged()));
        line(sb, "hata (yeniden denenmez)", String.valueOf(s.failed()));
        line(sb, "onaysız (zaman aşımı)", String.valueOf(s.unconfirmed()));
        line(sb, "süre (sn)", String.format(Locale.ROOT, "%.2f", s.durationSeconds()));
        line(sb, "ortalama hız (msg/sn)", String.format(Locale.ROOT, "%.1f", s.averageRatePerSecond()));
        if (s.firstFailure() != null) {
            line(sb, "ilk hata nedeni", s.firstFailure());
        }
        sb.append(switch (s.verdict()) {
            case OK -> "SONUÇ: TAMAM";
            case INTERRUPTED -> "SONUÇ: YARIDA KESİLDİ (çıkış kodu 130)";
            case PROBLEM -> "SONUÇ: SORUN VAR (çıkış kodu 1)";
        }).append('\n');
        return sb.toString();
    }

    private static void line(StringBuilder sb, String label, String value) {
        sb.append(String.format("%-26s: %s%n", label, value));
    }

    private static String describe(RunSummary.Outcome outcome) {
        return switch (outcome) {
            case COMPLETED -> "tamamlandı";
            case INTERRUPTED -> "yarıda kesildi (Ctrl+C)";
            case CONNECTION_LOST -> "bağlantı koptu";
        };
    }
}
