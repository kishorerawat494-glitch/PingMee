package com.remindai.mvp;

public final class AuthRulesSmoke {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        // RFC 7636 S256 test vector.
        check(AuthGateway.pkceChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
            .equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        check(AuthGateway.callbackUri("com.pingmee.app://auth/callback?code=abc"));
        check(AuthGateway.callbackUri("com.pingmee.app://auth/callback?error=access_denied"));
        check(!AuthGateway.callbackUri("com.pingmee.app://auth@wrong.example/callback?code=abc"));
        check(!AuthGateway.callbackUri("https://auth/callback?code=abc"));
        check(!AuthGateway.callbackUri("com.pingmee.app://auth/callback/other?code=abc"));
        check(!AuthGateway.callbackUri("com.pingmee.app://auth/call%62ack?code=abc"));
        check(!AuthGateway.callbackUri("com.pingmee.app://auth/callback#access_token=a"));
        check(!AuthGateway.callbackUri("com.pingmee.app://auth/callback?code="+"x".repeat(2050)));
        check(!AuthGateway.callbackUri("com.remindai.mvp://auth/callback?code=abc"));
        System.out.println("OAuth callback and PKCE policy passed.");
    }
}
