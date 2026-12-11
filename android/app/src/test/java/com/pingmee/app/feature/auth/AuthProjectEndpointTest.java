package com.pingmee.app.feature.auth;

import org.junit.Test;

import static org.junit.Assert.*;

public class AuthProjectEndpointTest {
    private static final String PROD = AuthPolicy.PRODUCTION_PROJECT;
    private static final String STAGE = "https://abcdefghijklmnopqrst.supabase.co";

    @Test public void defaultsToCanonicalProductionOnly() {
        assertEquals(PROD, AuthPolicy.projectEndpoint(PROD, "", false));
        assertEquals(PROD, AuthPolicy.projectEndpoint(PROD + "/", "", true));
        assertEquals("", AuthPolicy.projectEndpoint(STAGE, "", false));
        assertEquals("", AuthPolicy.projectEndpoint(STAGE, "", true));
    }

    @Test public void explicitStageIsDebugOnlyAndCannotFallBackToProduction() {
        assertEquals(STAGE, AuthPolicy.projectEndpoint(STAGE, STAGE, true));
        assertEquals(STAGE, AuthPolicy.projectEndpoint(STAGE + "/", STAGE, true));
        assertEquals("", AuthPolicy.projectEndpoint(STAGE, STAGE, false));
        assertEquals("", AuthPolicy.projectEndpoint(PROD, STAGE, true));
        assertEquals("", AuthPolicy.projectEndpoint(PROD, PROD, true));
        assertEquals("", AuthPolicy.projectEndpoint(STAGE, "https://invalid.supabase.co", true));
    }

    @Test public void rejectsCredentialDangerousUrlVariants() {
        for (String url : new String[] { PROD.replace("https", "http"),
                PROD.replace("https://", "https://u:p@"),
                PROD + ":443", PROD + "?x=y", PROD + "#x", PROD + "/api",
                PROD + ".example.com", PROD + "/%2f", PROD + "/.." }) {
            assertEquals(url, "", AuthPolicy.projectEndpoint(url, "", false));
        }
    }

    @Test public void realtimeUsesSelectedProjectAndCanonicalCallbackRemainsUnchanged() {
        for (String host : new String[] { PROD, STAGE }) {
            assertEquals(host.replace("https://", "wss://")
                    + "/realtime/v1/websocket?apikey=key&vsn=1.0.0",
                AuthPolicy.realtimeEndpoint(host, "key").toString());
        }
        assertTrue(AuthPolicy.callbackUri("com.pingmee.app://auth/callback?code=12345678"));
        assertFalse(AuthPolicy.callbackUri("com.pingmee.app.voiceqa://auth/callback?code=12345678"));
        assertFalse(AuthPolicy.callbackUri("com.pingmee.app://auth/callback?code=12345678&extra=x"));
    }
}
