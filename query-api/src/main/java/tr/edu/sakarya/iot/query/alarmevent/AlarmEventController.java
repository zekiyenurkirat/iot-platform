package tr.edu.sakarya.iot.query.alarmevent;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.sakarya.iot.common.validation.ReadingValidator;
import tr.edu.sakarya.iot.query.web.Limits;
import tr.edu.sakarya.iot.query.web.PageResponse;

@RestController
@RequestMapping("/api/alarm-events")
public class AlarmEventController {

    private final AlarmEventRepository events;

    public AlarmEventController(AlarmEventRepository events) {
        this.events = events;
    }

    @GetMapping
    @Operation(summary = "Alarm olayları (yalnızca okuma; en son başlayan önce, sayfalı)",
            description = "Bir cihazın art arda (ölçüm zamanına göre) gelen eşik dışı okumaları tek olaydır; araya eşik içi "
                    + "okuma girince olay TEMIZLENDI olur. Alarm kayıtları değişmez. Yalnızca en son 5000 alarm kaydından "
                    + "hesaplanır: daha eski olaylar listede yoktur.")
    public PageResponse<AlarmEvent> list(
            @RequestParam(required = false) @Pattern(regexp = ReadingValidator.DEVICE_ID_REGEX) String deviceId,
            @RequestParam(required = false) AlarmEventStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "" + Limits.DEFAULT_PAGE_SIZE) @Min(1) @Max(Limits.MAX_PAGE_SIZE) int size) {
        return events.find(deviceId, status, page, size);
    }
}
