package com.pingmee.app.feature.reminder.data;

import org.junit.Test;
import java.time.ZonedDateTime;
import static org.junit.Assert.assertEquals;

public final class YearlyRecurrenceTest {
    private static final String ZONE = "Asia/Kolkata";

    private static long epoch(String local) {
        return ZonedDateTime.parse(local + "+05:30[" + ZONE + "]").toInstant().toEpochMilli();
    }

    @Test public void leapDaySeriesClampsInCommonYearsWithoutLosingLeapAnchor() {
        long anchor = epoch("2024-02-29T07:30:00");
        assertEquals(epoch("2025-02-28T07:30:00"), PlanRules.next(anchor,"Yearly",ZONE,anchor));
        assertEquals(epoch("2028-02-29T07:30:00"), PlanRules.next(anchor,"Yearly",ZONE,epoch("2027-02-28T07:30:00")));
    }

    @Test public void yearlyEventAdvanceDoesNotMoveTheSeriesAnchor() {
        long anchor = epoch("2024-02-29T07:30:00");
        assertEquals(epoch("2025-02-27T07:30:00"), PlanRules.eventAlert(anchor,1,ZONE,anchor,true));
        assertEquals(epoch("2028-02-28T07:30:00"), PlanRules.eventAlert(anchor,1,ZONE,epoch("2027-02-27T07:30:00"),true));
    }
}
