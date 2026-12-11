package com.pingmee.app.feature.auth;
import java.net.URI;
/** Pure, dependency-free validation used by AuthGateway. */
public final class AuthPolicy {
    private AuthPolicy(){}
    public static final String PRODUCTION_PROJECT = "https://jqaxymcmurmrfxzcezfv.supabase.co";

    /** Only the production endpoint or the exact, build-selected debug project may receive credentials. */
    public static String projectEndpoint(String configuredUrl, String stagingUrl, boolean debug) {
        if (configuredUrl == null || stagingUrl == null) return "";
        String expected = PRODUCTION_PROJECT;
        if (!stagingUrl.isEmpty()) {
            if (!debug || PRODUCTION_PROJECT.equals(stagingUrl)
                || !stagingUrl.matches("https://[a-z0-9]{20}\\.supabase\\.co")) return "";
            expected = stagingUrl;
        }
        String candidate = configuredUrl.trim();
        return candidate.equals(expected) || candidate.equals(expected + "/") ? expected : "";
    }

    public static URI realtimeEndpoint(String validatedProject, String encodedPublishableKey) {
        return URI.create("wss://" + URI.create(validatedProject).getHost()
            + "/realtime/v1/websocket?apikey=" + encodedPublishableKey + "&vsn=1.0.0");
    }

    public static boolean callbackUri(String value){
        if(value==null||value.length()>2048)return false;
        try{
            URI u=new URI(value);
            if(u.isOpaque()||!"com.pingmee.app".equals(u.getScheme())||!"auth".equals(u.getRawAuthority())||!"/callback".equals(u.getRawPath())||u.getRawFragment()!=null)return false;
            String q=u.getRawQuery();return q!=null&&q.matches("code=[A-Za-z0-9._~-]{8,512}");
        }catch(Exception e){return false;}
    }
    public static boolean pendingValid(String project,String pendingProject,String purpose,String verifier,long at,long now){
        return project!=null&&!project.isEmpty()&&project.equals(pendingProject)&&("google".equals(purpose)||"recovery".equals(purpose))&&verifier!=null&&verifier.matches("[A-Za-z0-9_-]{43}")&&at>0&&now>=at&&now-at<=600000L;
    }
    public static boolean validOwner(String id){
        return id!=null&&id.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    }
    public static String sessionState(String project,String storedProject,String owner,String token,long expires,long now){
        if(project==null||project.isEmpty()||!project.equals(storedProject)||!validOwner(owner))return "guest";
        return token!=null&&token.matches("[A-Za-z0-9._~-]{20,12000}")&&expires>now?"signed_in":"retained";
    }
    public static boolean validEmail(String email){
        return email!=null&&email.length()<=254&&email.matches("[^\\s@]+@[^\\s@]+[.][^\\s@]+")
            &&email.codePoints().noneMatch(Character::isISOControl);
    }
    public static boolean matchingEmail(String requested,String verified){
        return validEmail(requested)&&validEmail(verified)&&requested.equalsIgnoreCase(verified);
    }
    public static boolean validPassword(boolean create,String password){
        return password!=null&&!password.isEmpty()&&password.length()<=128&&(!create||password.length()>=8);
    }
    public static boolean validOtp(String code){return code!=null&&code.matches("[0-9]{6}");}
    public static String rejectedMessage(String action,int code){
        if(code==429)return "Too many requests. Try again later.";
        if("delete_account".equals(action))return "Deletion could not be confirmed by the server. Your account has not been confirmed deleted. Try again later.";
        if(code>=500||code==408)return "Could not connect. Check your internet and try again.";
        if("verify_signup".equals(action))return "That code is invalid or expired. Check it or request a new one.";
        if("resend_signup".equals(action)||"forgot_password".equals(action))return "Request could not be confirmed. Check your email or try again later.";
        if("signup".equals(action))return "Could not create your account. Check your email and password or try again later.";
        if("signin".equals(action))return "Check your email and password, and confirm your email first.";
        return "Request failed. Try again.";
    }
    public static boolean terminalRefreshFailure(int code){return code==400||code==401||code==403;}
    /** Current deployed request RPC only proves pending or in_review, never completion. */
    public static String queueReceiptState(String id,String state,String requestedAt){
        if(!validOwner(id)||!("pending".equals(state)||"in_review".equals(state))||requestedAt==null)return null;
        try{java.time.OffsetDateTime.parse(requestedAt);return state;}catch(java.time.DateTimeException e){return null;}
    }
    /** Repeated requests must refer to the same server-issued receipt and original instant.
     * A replacement receipt after queue loss needs operator reconciliation, not silent overwrite.
     * WS04 Batch09 forbids in_review -> pending; the gateway enforces this transition.
     */
    public static boolean sameQueueReceipt(String oldId,String oldAt,String newId,String newAt){
        if(!validOwner(oldId)||!validOwner(newId)||!oldId.equalsIgnoreCase(newId)||oldAt==null||newAt==null)return false;
        try{return java.time.OffsetDateTime.parse(oldAt).toInstant().equals(java.time.OffsetDateTime.parse(newAt).toInstant());}
        catch(java.time.DateTimeException invalid){return false;}
    }
    public static String deletionState(String id,String state){
        if(id==null||!id.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))return null;
        if("completed".equals(state))return "completed";
        if("requested".equals(state)||"pending".equals(state)||"in_review".equals(state)||"processing".equals(state))return state;
        return null;
    }
}
