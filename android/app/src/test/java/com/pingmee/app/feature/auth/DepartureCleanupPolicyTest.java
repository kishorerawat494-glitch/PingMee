package com.pingmee.app.feature.auth;

import static org.junit.Assert.*;
import org.junit.Test;

public class DepartureCleanupPolicyTest {
    @Test public void oldWorkerCannotAcknowledgeAnotherTransitionEvenAtSameTimestamp() {
        String first=DepartureCleanupPolicy.generation(123),second=DepartureCleanupPolicy.generation(123);
        assertEquals(123,DepartureCleanupPolicy.boundary(first));
        assertFalse(DepartureCleanupPolicy.mayAcknowledge(first,second));
        assertFalse(DepartureCleanupPolicy.mayAcknowledge("",""));
        assertTrue(DepartureCleanupPolicy.mayAcknowledge(first,first));
    }
    @Test public void onlyPriorProfilePhotoTempsAreEligible() {
        assertTrue(DepartureCleanupPolicy.transientPhoto("profile-photo-a.tmp",1,2));
        assertFalse(DepartureCleanupPolicy.transientPhoto("profile-photo-a.tmp",3,2));
        assertFalse(DepartureCleanupPolicy.transientPhoto("profile-photo-a.webp",1,2));
        assertFalse(DepartureCleanupPolicy.transientPhoto("task-icons-a.json",1,2));
    }
}
