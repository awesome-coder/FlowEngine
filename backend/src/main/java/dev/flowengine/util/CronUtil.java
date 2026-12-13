package dev.flowengine.util;

import org.springframework.scheduling.support.CronExpression;

import java.util.Locale;

/** Shared validation and normalization for inject cron schedules. */
public final class CronUtil {

    private CronUtil() {
    }

    /**
     * Accepts the familiar five-field cron syntax (minute hour day month weekday)
     * and converts it to the six-field form used by Spring. Six-field expressions
     * and Spring cron macros are accepted as-is.
     */
    public static CronExpression parse(String value) {
        String normalized = normalize(value);
        try {
            return CronExpression.parse(normalized);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid cron expression: " + e.getMessage(), e);
        }
    }

    public static String normalize(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Cron expression is empty");
        }
        String trimmed = value.trim().replaceAll("\\s+", " ");
        if (trimmed.startsWith("@")) {
            return trimmed.toLowerCase(Locale.ROOT);
        }
        String[] fields = trimmed.split(" ");
        if (fields.length == 5) {
            return "0 " + trimmed;
        }
        if (fields.length == 6) {
            return trimmed;
        }
        throw new IllegalArgumentException(
                "Cron expression must have 5 fields (minute hour day month weekday)");
    }
}
