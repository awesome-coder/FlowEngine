package dev.flowengine.api;

import dev.flowengine.util.CronUtil;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/cron")
public class CronController {

    @PostMapping("/preview")
    public CronPreview preview(@RequestBody(required = false) Map<String, Object> body) {
        String raw = body == null ? "" : String.valueOf(body.getOrDefault("expression", ""));
        ZoneId zone = ZoneId.systemDefault();
        try {
            CronExpression expression = CronUtil.parse(raw);
            ZonedDateTime cursor = ZonedDateTime.now(zone).withNano(0).plusSeconds(1);
            List<String> next = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                cursor = expression.next(cursor);
                if (cursor == null) break;
                next.add(cursor.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            }
            return new CronPreview(true, raw.trim(), CronUtil.normalize(raw), zone.getId(), next, null);
        } catch (IllegalArgumentException e) {
            return new CronPreview(false, raw.trim(), null, zone.getId(), List.of(), e.getMessage());
        }
    }

    public record CronPreview(
            boolean valid,
            String expression,
            String normalized,
            String timezone,
            List<String> next,
            String error
    ) {
    }
}
