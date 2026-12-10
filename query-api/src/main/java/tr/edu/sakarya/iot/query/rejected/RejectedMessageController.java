package tr.edu.sakarya.iot.query.rejected;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.sakarya.iot.query.web.Limits;
import tr.edu.sakarya.iot.query.web.PageResponse;

@RestController
@RequestMapping("/api/rejected-messages")
public class RejectedMessageController {

    private final RejectedMessageRepository messages;

    public RejectedMessageController(RejectedMessageRepository messages) {
        this.messages = messages;
    }

    @GetMapping
    @Operation(summary = "İşleme servisinin reddettiği mesajlar (yalnızca ADMIN; en yeni önce, sayfalı)",
            description = "Yalnızca işleme servisinin reddettikleri listelenir. Veri alım servisinin reddettiği geçersiz MQTT "
                    + "mesajları veritabanına yazılmaz; yalnızca onun logundadır.")
    public PageResponse<RejectedMessage> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "" + Limits.DEFAULT_PAGE_SIZE) @Min(1) @Max(Limits.MAX_PAGE_SIZE) int size) {
        return new PageResponse<>(messages.find(size, (long) page * size), page, size, messages.count());
    }
}
