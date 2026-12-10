package tr.edu.sakarya.iot.query.stats;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import tr.edu.sakarya.iot.query.duplicate.DuplicateCause;

public record Stats(
        long readings,
        long devices,
        long alarms,
        @Schema(description = "Engellenen mükerrer: yalnızca TEKRAR_GONDERIM")
        long blockedDuplicates,
        @Schema(description = "Nedene göre bütün mükerrer kayıtları")
        Map<DuplicateCause, Long> duplicatesByCause,
        @Schema(description = "YALNIZCA işleme servisinin reddettikleri. Veri alım servisinin reddettiği geçersiz MQTT "
                + "mesajları veritabanına yazılmaz, bu sayıda yoktur.")
        long rejectedByProcessingService,
        Instant lastRecordedAt) {
}
