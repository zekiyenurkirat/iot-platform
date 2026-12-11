package tr.edu.sakarya.iot.query.duplicate;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import tr.edu.sakarya.iot.common.validation.ReadingValidator;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tr.edu.sakarya.iot.query.device.DeviceRepository;
import tr.edu.sakarya.iot.query.web.Limits;
import tr.edu.sakarya.iot.query.web.PageResponse;

@RestController
@RequestMapping("/api/duplicates")
public class DuplicateController {

    private final DuplicateRepository duplicates;
    private final DeviceRepository devices;

    public DuplicateController(DuplicateRepository duplicates, DeviceRepository devices) {
        this.duplicates = duplicates;
        this.devices = devices;
    }

    @GetMapping
    @Operation(summary = "Engellenen mükerrerler (en son yakalanan önce, sayfalı)",
            description = "Varsayılan cause=TEKRAR_GONDERIM: aynı eventId Kafka'ya ikinci kez yazılmış (sensör yeniden göndermiş ya da "
                    + "MQTT yeniden teslim etmiş). YENIDEN_OKUMA: aynı Kafka konumunun yeniden işlenmesi. BILINMIYOR: asıl satır V5'ten önce yazılmış. HEPSI: filtre yok.")
    public PageResponse<DuplicateEvent> list(
            @RequestParam(defaultValue = "TEKRAR_GONDERIM") CauseFilter cause,
            @RequestParam(required = false) @Pattern(regexp = ReadingValidator.DEVICE_ID_REGEX) String deviceId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "" + Limits.DEFAULT_PAGE_SIZE) @Min(1) @Max(Limits.MAX_PAGE_SIZE) int size) {
        if (deviceId != null && !devices.exists(deviceId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cihaz bulunamadı");
        }
        return new PageResponse<>(duplicates.find(cause.cause(), deviceId, size, (long) page * size), page, size,
                duplicates.count(cause.cause(), deviceId));
    }
}
