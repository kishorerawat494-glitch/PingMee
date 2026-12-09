package com.pingmee.app.feature.auth;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
/** Opaque native-only lease derived from the randomized encrypted account envelope. */
public final class PersonalSessionStamp {
    private PersonalSessionStamp() {}
    public static String of(String encrypted) {
        if(encrypted==null||encrypted.isEmpty())return "";
        try{return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(encrypted.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception unavailable){return "";}
    }
    public static boolean matches(String expected,String current){return expected!=null&&!expected.isEmpty()&&expected.equals(current);}
}
