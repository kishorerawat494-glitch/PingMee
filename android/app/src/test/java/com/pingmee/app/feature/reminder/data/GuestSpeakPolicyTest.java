package com.pingmee.app.feature.reminder.data;

import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GuestSpeakPolicyTest {
    @Test public void skipsExistingAndBatchDuplicatesBeforeTakingFirstAvailableSlots(){
        var r=GuestSpeakPolicy.select(List.of("existing","a","a","b","c","d","d"),Set.of("existing"),3,2);
        assertEquals(List.of(1,3),r.accepted());
        assertEquals(2,r.blocked());
    }

    @Test public void noSlotsDoesNotCountDuplicateAsARejectedUniqueSave(){
        var r=GuestSpeakPolicy.select(List.of("a","a","b"),Set.of("b"),0,5);
        assertTrue(r.accepted().isEmpty());
        assertEquals(1,r.blocked());
    }

    @Test public void saltedHashIsStableAndDoesNotExposeReminderTitle(){
        String same=GuestSpeakPolicy.digest("installsalt","999|Personal|take medicine");
        assertEquals(same,GuestSpeakPolicy.digest("installsalt","999|Personal|take medicine"));
        assertNotEquals(same,GuestSpeakPolicy.digest("another-install","999|Personal|take medicine"));
        assertFalse(same.contains("medicine"));
        assertEquals(64,same.length());
    }

    @Test public void partialReservationIsRespectedEvenWithLocalSlotsAvailable(){
        var r=GuestSpeakPolicy.select(List.of("a","b"),Set.of(),1,3);
        assertEquals(List.of(0),r.accepted());
        assertEquals(1,r.blocked());
    }

    @Test public void fourUsedPlusThreeRequestedSavesOneAndBlocksTwo(){
        var r=GuestSpeakPolicy.select(List.of("first","second","third"),Set.of(),1,1);
        assertEquals(List.of(0),r.accepted());
        assertEquals(2,r.blocked());
        var sixth=GuestSpeakPolicy.select(List.of("sixth"),Set.of(),0,0);
        assertTrue(sixth.accepted().isEmpty());assertEquals(1,sixth.blocked());
    }
}
