package tr.edu.sakarya.iot.query.reading;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tr.edu.sakarya.iot.query.device.DeviceRepository;
import tr.edu.sakarya.iot.query.web.Limits;
import tr.edu.sakarya.iot.query.web.PageResponse;

@RestController
@RequestMapping("/api")
public class ReadingController {

    private final ReadingRepository readings;
    private final DeviceRepository devices;

    public ReadingController(ReadingRepository readings, DeviceRepository devices) {
        this.readings = readings;
        this.devices = devices;
    }

    @GetMapping("/devices/{id}/readings")
    @Operation(summary = "Bir cihazın okumaları (ölçüm zamanına göre, sayfalı; from dahil, to hariç)")
    public PageResponse<Reading> byDevice(
            @PathVariable("id") String deviceId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "" + Limits.DEFAULT_PAGE_SIZE) @Min(1) @Max(Limits.MAX_PAGE_SIZE) int size) {
        requireDevice(deviceId);
        Limits.checkRange(from, to);
        return new PageResponse<>(readings.findByDevice(deviceId, from, to, size, (long) page * size), page, size,
                readings.countByDevice(deviceId, from, to));
    }

    @GetMapping("/devices/{id}/latest")
    @Operation(summary = "Cihazın ölçüm zamanına göre son değeri")
    public Reading latest(@PathVariable("id") String deviceId) {
        requireDevice(deviceId);
        return readings.latestByDevice(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bu cihaz için okuma yok"));
    }

    @GetMapping("/readings")
    @Operation(summary = "Son kaydedilen okumalar (tüm cihazlar ya da tek cihaz)")
    public List<Reading> lastRecorded(
            @RequestParam(required = false) String deviceId,
            @RequestParam(defaultValue = "" + Limits.DEFAULT_LAST) @Min(1) @Max(Limits.MAX_LAST) int limit) {
        if (deviceId != null) {
            requireDevice(deviceId);
        }
        return readings.findLastRecorded(deviceId, limit);
    }

    private void requireDevice(String deviceId) {
        if (!devices.exists(deviceId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cihaz bulunamadı");
        }
    }
}
