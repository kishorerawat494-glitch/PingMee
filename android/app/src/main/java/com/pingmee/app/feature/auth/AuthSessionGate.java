package com.pingmee.app.feature.auth;
/** Process-wide serialization of persisted authentication/profile transitions. */
public final class AuthSessionGate {
    private AuthSessionGate() {}
    static final Object LOCK = new Object();
    static final Object KEY_LOCK = new Object();
    static final java.util.concurrent.atomic.AtomicBoolean PROFILE_SYNC = new java.util.concurrent.atomic.AtomicBoolean();
    static String newBinding(){return java.util.UUID.randomUUID().toString();}
    public static boolean matches(String expected,String current){return AuthPolicy.validOwner(expected)&&expected.equals(current);}
}
