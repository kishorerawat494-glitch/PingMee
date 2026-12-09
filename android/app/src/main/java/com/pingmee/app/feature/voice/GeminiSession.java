package com.pingmee.app.feature.voice;


import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.data.FamilyGateway;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

public final class GeminiSession {
    public static final String LIVE="gemini-4-live", TRANSLATE="gemini-4-live-translate";
    public static final String WS="wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained";
    public static boolean enabled(AuthGateway auth){return AuthGateway.STAGED_CLOUD_ENABLED&&auth!=null&&FamilyGateway.PROJECT.equals(auth.projectEndpoint());}
    public static boolean targetSupported(String value){
        return value!=null&&value.matches("ar|bn|de|en|es|fa|fr|gu|hi|id|it|ja|kn|ko|ml|mr|nl|pa|pl|pt|ru|ta|te|th|tr|uk|ur|vi|zh|zh-CN|zh-TW");
    }
    final String token,model;
    final JSONObject setup;
    private GeminiSession(String token,String model,JSONObject setup){this.token=token;this.model=model;this.setup=setup;}

    static GeminiSession open(AuthGateway auth,String mode,String target,String owner) throws Exception {
        return open(auth,mode,target,owner,"Auto");
    }
    static GeminiSession open(AuthGateway auth,String mode,String target,String owner,String style) throws Exception {
        if(!enabled(auth))throw new IOException("backend");
        final String access;
        final String binding=auth.sessionBinding();
        try{synchronized(auth){requireOwner(auth,owner);access=auth.assistantAccessToken();requireOwner(auth,owner);if(!binding.equals(auth.sessionBinding()))throw new IOException("sign_in");}}catch(AuthGateway.Rejected bad){throw new IOException(bad.code==401||bad.code==403?"sign_in":"backend");}
        if(access.isEmpty())throw new IOException("sign_in");
        JSONObject query=new JSONObject().put("mode",mode);
        String requestedStyle=VoicePreferenceRules.style(style);
        if(!"Auto".equals(requestedStyle))query.put("voiceStyle",requestedStyle);
        if("translate".equals(mode)){
            if(!targetSupported(target))throw new IOException("language");
            query.put("targetLanguage",target);
        }
        final String requestId=java.util.UUID.randomUUID().toString();
        HttpsURLConnection c=(HttpsURLConnection)new URL(FamilyGateway.PROJECT+"/functions/v1/pingmee-gemini-live").openConnection();
        try{
            c.setRequestMethod("POST");c.setConnectTimeout(7000);c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");
            c.setRequestProperty("Authorization","Bearer "+access);c.setRequestProperty("apikey",auth.publishableKey());
            c.setRequestProperty("x-pingmee-request-id",requestId);
            byte[] request=query.toString().getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);c.setFixedLengthStreamingMode(request.length);
            try(OutputStream out=c.getOutputStream()){out.write(request);}
            int status=c.getResponseCode();
            if(status==401||status==403)throw new IOException("sign_in");
            if(status==429||status==409)throw new IOException("busy");
            if(status==400&&!"Auto".equals(requestedStyle))throw new IOException("voice_style_unavailable");
            if(status!=200){
                String code="";
                try{code=read(c.getErrorStream()).optString("error");}catch(Exception ignored){}
                if("gemini_not_configured".equals(code))throw new IOException("key_missing");
                if("gemini_key_or_model_access_denied".equals(code))throw new IOException("model_access");
                throw new IOException("backend");
            }
            JSONObject reply=read(c.getInputStream());
            String token=reply.getString("token"), model=reply.getString("model");
            JSONObject setup=reply.getJSONObject("setup");
            String expected="translate".equals(mode)?TRANSLATE:LIVE;
            if(!expected.equals(model)||!setup.getString("model").equals("models/"+expected)||
                !token.startsWith("auth_tokens/")||token.length()<=12||token.length()>4096||token.codePoints().anyMatch(cp->Character.isISOControl(cp)||Character.isWhitespace(cp)||Character.isSpaceChar(cp)))throw new IOException("backend");
            if(!"Auto".equals(requestedStyle)){
                JSONObject voice=setup.optJSONObject("generationConfig");
                voice=voice==null?null:voice.optJSONObject("speechConfig");
                voice=voice==null?null:voice.optJSONObject("voiceConfig");
                voice=voice==null?null:voice.optJSONObject("prebuiltVoiceConfig");
                if(voice==null||!VoicePreferenceRules.cloudVoice(requestedStyle).equals(voice.optString("voiceName")))throw new IOException("voice_style_unavailable");
            }
            requireOwner(auth,owner);
            if(!binding.equals(auth.sessionBinding()))throw new IOException("sign_in");
            return new GeminiSession(token,model,setup);
        }finally{c.disconnect();}
    }
    static boolean sameOwner(AuthGateway auth,String owner){return auth!=null&&VoiceRecoveryRules.sameOwner(owner,auth.familyOwner());}
    static void requireOwner(AuthGateway auth,String owner)throws IOException{if(!sameOwner(auth,owner))throw new IOException("sign_in");}
    private static JSONObject read(InputStream stream)throws Exception{
        if(stream==null)throw new IOException("backend");
        try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[2048];int n;
            while((n=in.read(buffer))!=-1){if(out.size()+n>32768)throw new IOException("backend");out.write(buffer,0,n);}
            return new JSONObject(out.toString("UTF-8"));
        }
    }
}
