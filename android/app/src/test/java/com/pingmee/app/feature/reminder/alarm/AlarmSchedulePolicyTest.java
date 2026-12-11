package com.pingmee.app.feature.reminder.alarm;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class AlarmSchedulePolicyTest {
    private static final class FakeOs implements AlarmSchedulePolicy.Registration {
        final List<String> calls=new ArrayList<>();
        boolean rejectClock,rejectExact,failInexact;
        public void clock(){calls.add("clock");if(rejectClock)throw new SecurityException();}
        public void exact(){calls.add("exact");if(rejectExact)throw new SecurityException();}
        public void inexact(){calls.add("inexact");if(failInexact)throw new IllegalStateException();}
    }
    @Test public void revocationDuringRegistrationConfirmsOnlyInexact() {
        var os=new FakeOs();os.rejectClock=true;os.rejectExact=true;
        assertEquals(AlarmSchedulePolicy.Mode.INEXACT,AlarmSchedulePolicy.register(true,true,os));
        assertEquals(List.of("clock","exact","inexact"),os.calls);
    }
    @Test public void noSpecialAccessDoesNotAttemptEitherExactApi() {
        var os=new FakeOs();
        assertEquals(AlarmSchedulePolicy.Mode.INEXACT,AlarmSchedulePolicy.register(false,true,os));
        assertEquals(List.of("inexact"),os.calls);
    }
    @Test public void exactRejectionOfClockStillAllowsExact() {
        var os=new FakeOs();os.rejectClock=true;
        assertEquals(AlarmSchedulePolicy.Mode.EXACT,AlarmSchedulePolicy.register(true,true,os));
        assertEquals(List.of("clock","exact"),os.calls);
    }
    @Test public void failedFallbackCannotYieldReceipt() {
        var os=new FakeOs();os.failInexact=true;
        assertThrows(IllegalStateException.class,()->AlarmSchedulePolicy.register(false,false,os));
    }
    @Test public void crashAfterEditNeedsRecoveryEvenAtSameTime() {
        assertFalse(AlarmSchedulePolicy.confirmMatches("guest",2,123,true,"guest",1,123,"exact"));
        assertFalse(AlarmSchedulePolicy.confirmMatches("guest",2,123,true,"guest",2,122,"exact"));
        assertFalse(AlarmSchedulePolicy.confirmMatches("guest",2,123,true,"other",2,123,"exact"));
        assertFalse(AlarmSchedulePolicy.confirmMatches("guest",2,123,true,"",0,0,""));
        assertTrue(AlarmSchedulePolicy.confirmMatches("guest",2,123,true,"guest",2,123,"exact"));
    }
    @Test public void cleanupMayNotCancelARevisionSavedDuringRecovery() {
        assertTrue(AlarmSchedulePolicy.sameOccurrence("guest",2,123,"missed","guest",2,123,"missed"));
        assertFalse(AlarmSchedulePolicy.sameOccurrence("guest",2,123,"missed","guest",3,456,"pending"));
        assertFalse(AlarmSchedulePolicy.sameOccurrence("guest",2,123,"missed","other",2,123,"missed"));
        assertFalse(AlarmSchedulePolicy.sameOccurrence("guest",2,123,"missed","guest",2,123,"pending"));
    }
    @Test public void grantAndRevocationRequireModeTransition() {
        assertTrue(AlarmSchedulePolicy.confirmMatches("guest",2,123,false,"guest",2,123,"inexact"));
        assertFalse(AlarmSchedulePolicy.confirmMatches("guest",2,123,true,"guest",2,123,"inexact"));
        assertFalse(AlarmSchedulePolicy.confirmMatches("guest",2,123,false,"guest",2,123,"exact"));
        assertTrue(AlarmSchedulePolicy.confirmMatches("guest",2,123,true,"guest",2,123,"alarm-clock"));
    }
}
