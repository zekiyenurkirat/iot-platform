package tr.edu.sakarya.iot.query.threshold;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tr.edu.sakarya.iot.common.model.SensorType;

@RestController
@RequestMapping("/api/thresholds")
public class ThresholdController {

    private static final Logger LOG = LoggerFactory.getLogger(ThresholdController.class);

    private final ThresholdRepository thresholds;

    public ThresholdController(ThresholdRepository thresholds) {
        this.thresholds = thresholds;
    }

    public record ThresholdUpdate(@NotNull Double minValue, @NotNull Double maxValue) {
    }

    @GetMapping
    @Operation(summary = "Eşik değerleri")
    public List<Threshold> list() {
        return thresholds.findAll();
    }

    @PutMapping("/{sensorType}")
    @Operation(summary = "Eşik değerini günceller (yalnızca ADMIN)")
    public Threshold update(@PathVariable SensorType sensorType, @Valid @RequestBody ThresholdUpdate update,
                            Authentication authentication) {
        double min = update.minValue();
        double max = update.maxValue();
        if (!Double.isFinite(min) || !Double.isFinite(max) || min >= max) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "minValue, maxValue'dan küçük ve sonlu olmalı");
        }
        ThresholdChange change = thresholds.update(sensorType, min, max)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Eşik tanımı yok"));
        LOG.info("Eşik güncellendi: {} {}–{} → {}–{}, kullanıcı={}", sensorType, plain(change.oldMinValue()),
                plain(change.oldMaxValue()), plain(min), plain(max), authentication.getName());
        return change.current();
    }

    /** 50.0 yerine 50, 10.5 yerine 10.5 yazar. */
    private static String plain(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
