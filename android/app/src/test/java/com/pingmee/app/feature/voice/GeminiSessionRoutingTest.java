package com.pingmee.app.feature.voice;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class GeminiSessionRoutingTest {
    @Test public void nativeClientUsesOnlyTheStrictVersionedBroker() {
        assertEquals("/functions/v1/pingmee-gemini-live-v2", GeminiSession.functionPath());
        assertEquals("structured-v2", GeminiSession.REMINDER_PROTOCOL);
        assertEquals("BLOCKING", GeminiSession.REMINDER_TOOL_BEHAVIOR);
    }
}
