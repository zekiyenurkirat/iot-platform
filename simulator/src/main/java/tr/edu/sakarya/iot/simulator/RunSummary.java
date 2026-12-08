package tr.edu.sakarya.iot.simulator;

/**
 * Bir çalıştırmanın sonucu. Ekrana ({@link SummaryFormatter}) ve JSON dosyasına ({@link SummaryWriter}) yazılır;
 * U7'de veritabanı sayılarıyla karşılaştırılacak.
 *
 * @param unconfirmed gönderildi ama zaman sınırı içinde ne onay (PUBACK) ne hata geldi
 * @param firstFailure ilk hatanın nedeni (hata yoksa null)
 */
public record RunSummary(
        Outcome outcome,
        long seed,
        String broker,
        int devices,
        long requestedUniqueMessages,
        double rate,
        double duplicateRate,
        double anomalyRate,
        long uniqueSent,
        long duplicateSent,
        long acknowledged,
        long failed,
        long unconfirmed,
        double durationSeconds,
        String firstFailure) {

    /** Çalışmanın nasıl bittiği. */
    public enum Outcome {
        /** İstenen tüm benzersiz mesajlar gönderildi. */
        COMPLETED,
        /** Ctrl+C ile yarıda kesildi; o ana kadar gönderilenler sayıldı. */
        INTERRUPTED,
        /** Broker bağlantısı koptu. */
        CONNECTION_LOST
    }

    /** Çalışmanın genel değerlendirmesi; ekrandaki "SONUÇ" satırını ve çıkış kodunu belirler. */
    public enum Verdict {
        /** Bitti, hata yok, onaysız yok. Çıkış kodu 0. */
        OK,
        /** Ctrl+C ile kesildi AMA hata ve onaysız mesaj yok: kesilmek bir sorun değildir. Çıkış kodu 130. */
        INTERRUPTED,
        /** Hata ya da onaysız mesaj var ya da bağlantı koptu. Çıkış kodu 1. */
        PROBLEM
    }

    /** Hata veya onaysız mesaj her durumda SORUN'dur; yoksa kesilme ayrı bir durumdur, bağlantı kopması sorundur. */
    public Verdict verdict() {
        if (failed > 0 || unconfirmed > 0) {
            return Verdict.PROBLEM;
        }
        return switch (outcome) {
            case COMPLETED -> Verdict.OK;
            case INTERRUPTED -> Verdict.INTERRUPTED;
            case CONNECTION_LOST -> Verdict.PROBLEM;
        };
    }

    /** 0 tamam, 130 Ctrl+C ile (temiz) kesildi, 1 sorun. */
    public int exitCode() {
        return switch (verdict()) {
            case OK -> 0;
            case INTERRUPTED -> 130;
            case PROBLEM -> 1;
        };
    }

    public long totalSent() {
        return uniqueSent + duplicateSent;
    }

    public double averageRatePerSecond() {
        return durationSeconds > 0 ? totalSent() / durationSeconds : 0;
    }

    /** Tam başarı: bitti, hata yok, onaysız yok. */
    public boolean isClean() {
        return verdict() == Verdict.OK;
    }
}
