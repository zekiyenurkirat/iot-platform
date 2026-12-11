package tr.edu.sakarya.iot.query.alarm;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import tr.edu.sakarya.iot.common.validation.ReadingValidator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.sakarya.iot.query.web.Limits;
import tr.edu.sakarya.iot.query.web.PageResponse;

@RestController
@RequestMapping("/api/alarms")
public class AlarmController {

    private final AlarmRepository alarms;

    public AlarmController(AlarmRepository alarms) {
        this.alarms = alarms;
    }

    @GetMapping
    @Operation(summary = "Alarmlar (en yeni önce, sayfalı; from dahil, to hariç)")
    public PageResponse<Alarm> list(
            @RequestParam(required = false) @Pattern(regexp = ReadingValidator.DEVICE_ID_REGEX) String deviceId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "" + Limits.DEFAULT_PAGE_SIZE) @Min(1) @Max(Limits.MAX_PAGE_SIZE) int size) {
        Limits.checkRange(from, to);
        return new PageResponse<>(alarms.find(deviceId, from, to, size, (long) page * size), page, size,
                alarms.count(deviceId, from, to));
    }
}
