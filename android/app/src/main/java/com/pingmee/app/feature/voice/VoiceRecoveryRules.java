package com.pingmee.app.feature.voice;
/** One bounded fresh-session retry. Never replay microphone or reminder tool input. */
public final class VoiceRecoveryRules {
    private VoiceRecoveryRules() {}
    public static boolean retryable(String reason, String mode, boolean inputSent, int retries) {
        return retries==0 && ("socket".equals(reason)||"network".equals(reason)||"expired".equals(reason))
            && (!"reminder".equals(mode)||!inputSent);
    }
    /** Guest is explicit: a signed-in state with missing owner or an expired owned session is not guest. */
    public static String localOwner(boolean signedIn,String owner){
        if(owner==null)return "";
        if(signedIn)return owner.isBlank()?"":owner;
        return owner.isEmpty()?"guest":"";
    }
    public static String scopedLocalOwner(boolean signedIn,String familyOwner,String scope){
        if(familyOwner==null||scope==null||scope.isBlank())return "";
        // A locally persisted, canonical owner remains usable offline even when its access token expires.
        // Cloud routes separately require current consent and authenticated provider access.
        if(familyOwner.isEmpty())return !signedIn&&"guest".equals(scope)?"guest":"";
        try{String expected=java.util.UUID.fromString(familyOwner).toString();return expected.equals(java.util.UUID.fromString(scope).toString())?expected:"";}
        catch(IllegalArgumentException invalid){return "";}
    }
    public static boolean canContinue(boolean consent,String expected,String current){
        return consent&&sameOwner(expected,current);
    }
    public static boolean sameOwner(String expected,String current) {
        return expected!=null&&!expected.isBlank()&&expected.equals(current);
    }
}
