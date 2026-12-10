package tr.edu.sakarya.iot.query.stats;

import io.swagger.v3.oas.annotations.Operation;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.sakarya.iot.query.duplicate.DuplicateCause;

@RestController
@RequestMapping("/api/stats")
public class StatsController {

    private final StatsRepository stats;

    public StatsController(StatsRepository stats) {
        this.stats = stats;
    }

    @GetMapping
    @Operation(summary = "Toplam sayılar",
            description = "blockedDuplicates yalnızca TEKRAR_GONDERIM'dir. rejectedByProcessingService yalnızca işleme "
                    + "servisinin reddettiklerini sayar; veri alım servisinin reddettiği geçersiz MQTT mesajları yalnızca "
                    + "onun logundadır.")
    public Stats stats() {
        Totals totals = stats.totals();
        Map<DuplicateCause, Long> duplicates = stats.duplicatesByCause();
        return new Stats(totals.readings(), totals.devices(), totals.alarms(),
                duplicates.getOrDefault(DuplicateCause.TEKRAR_GONDERIM, 0L), duplicates,
                totals.rejectedByProcessingService(), totals.lastRecordedAt());
    }
}
