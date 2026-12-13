package dev.flowengine.util;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;

import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CronUtilTest {

    @Test
    void normalizesFiveFieldCronToSpringSixFieldForm() {
        assertEquals("0 0 9 * * *", CronUtil.normalize("0 9 * * *"));
        assertEquals("*/1 * * * * *", CronUtil.normalize("*/1 * * * * *"));
        assertEquals("@daily", CronUtil.normalize("@DAILY"));
    }

    @Test
    void calculatesNextRunForFiveFieldCron() {
        CronExpression expression = CronUtil.parse("0 9 * * *");
        ZonedDateTime next = expression.next(ZonedDateTime.parse("2026-12-13T08:00:00+08:00"));
        assertEquals(ZonedDateTime.parse("2026-12-13T09:00:00+08:00"), next);
    }

    @Test
    void rejectsInvalidCronWithFriendlyMessage() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> CronUtil.parse("not a cron"));
        assertTrue(error.getMessage().contains("Cron expression"));
    }
}
