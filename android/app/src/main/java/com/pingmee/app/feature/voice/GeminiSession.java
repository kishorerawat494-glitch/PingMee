package com.pingmee.app.feature.voice;


import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.data.FamilyGateway;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

public final class GeminiSession {
    public static final String LIVE="gemini-4-live", TRANSLATE="gemini-4-live-translate";
    public static final String WS="wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained";
    private static String endpoint(){
        String stage=com.pingmee.app.BuildConfig.PINGMEE_VOICE_STAGE_URL;
        return com.pingmee.app.BuildConfig.DEBUG&&!stage.isEmpty()?stage:FamilyGateway.PROJECT;
    }
    static final String REMINDER_PROTOCOL="structured-v2";
    static final String REMINDER_TOOL_BEHAVIOR="BLOCKING";
    static String functionPath(){
        return "/functions/v1/pingmee-gemini-live-v2";
    }
    public static boolean enabled(AuthGateway auth){return AuthGateway.STAGED_CLOUD_ENABLED&&auth!=null&&endpoint().equals(auth.projectEndpoint());}
    /** Best-effort TLS warmup. No login, token mint, audio, or session is started. */
    static void warmTransport(AuthGateway auth,LiveTokenRequest scope)throws IOException{
        if(!enabled(auth))return;
        HttpsURLConnection c=(HttpsURLConnection)new URL(endpoint()+"/auth/v1/health").openConnection();
        boolean reusable=false;
        try{
            scope.attach(c);
            c.setRequestMethod("HEAD");c.setConnectTimeout(2200);c.setReadTimeout(2200);
            c.setInstanceFollowRedirects(false);
            int status=c.getResponseCode();
            scope.check();
            if(status<200||status>=500)return;
            try(InputStream response=status>=400?c.getErrorStream():c.getInputStream()){
                // HEAD carries no body. Closing its stream lets the next request reuse the transport.
            }
            reusable=true;
        }finally{
            scope.detach(c);
            if(!reusable)c.disconnect();
        }
    }
    public static boolean targetSupported(String value){
        return value!=null&&value.matches("ar|bn|de|en|es|fa|fr|gu|hi|id|it|ja|kn|ko|ml|mr|nl|pa|pl|pt|ru|ta|te|th|tr|uk|ur|vi|zh|zh-CN|zh-TW");
    }
    final String token,model;
    final JSONObject setup;
    private GeminiSession(String token,String model,JSONObject setup){this.token=token;this.model=model;this.setup=setup;}

    static final class Failure extends IOException {
        final LiveVoiceState.Error error;
        Failure(LiveVoiceState.Error error){super(error.name());this.error=error;}
    }
    static GeminiSession open(AuthGateway auth,String mode,String target,String owner,String style,ZoneId zone,String thinking,LiveTokenRequest requestScope)throws Exception{
        requestScope.check();
        if(!enabled(auth))throw new Failure(LiveVoiceState.Error.SERVICE_UNAVAILABLE);
        if("guest".equals(owner)){
            if(!"reminder".equals(mode)||zone==null||!zone.equals(ZoneId.systemDefault())||!"MINIMAL".equals(thinking))
                throw new Failure(LiveVoiceState.Error.PROTOCOL);
            String binding=auth.sessionBinding();
            requireOwner(auth,owner);
            var guest=new GuestSpeakClient(auth,binding);
            var query=new JSONObject().put("timezone",zone.getId()).put("current_datetime",ZonedDateTime.now(zone).toString())
                .put("locale",com.pingmee.app.ui.AppLocale.geminiTag());
            String requested=VoicePreferenceRules.style(style);
            if(!"Auto".equals(requested))query.put("voiceStyle",requested);
            JSONObject reply=guest.mint(query,requestScope);
            requireOwner(auth,owner);
            if(!auth.liveSpeakCurrent(owner,binding))throw new Failure(LiveVoiceState.Error.SIGN_IN_REQUIRED);
            String token=reply.getString("token"), model=reply.getString("model");
            JSONObject setup=reply.getJSONObject("setup");
            if(!LIVE.equals(model)||!("models/"+LIVE).equals(setup.optString("model"))||
                !token.matches("auth_tokens/[A-Za-z0-9._~+%=-]{1,4070}")||!hasStructuredTools(setup,true))
                throw new Failure(LiveVoiceState.Error.PROTOCOL);
            return new GeminiSession(token,model,setup);
        }
        final String access;
        final String binding=auth.sessionBinding();
        try{synchronized(auth){
            requestScope.check();requireOwner(auth,owner);access=auth.assistantAccessToken();requireOwner(auth,owner);
            if(!binding.equals(auth.sessionBinding()))throw new Failure(LiveVoiceState.Error.SIGN_IN_REQUIRED);
        }}catch(AuthGateway.Rejected bad){throw new Failure(bad.code==401||bad.code==403?LiveVoiceState.Error.SIGN_IN_REQUIRED:LiveVoiceState.Error.NETWORK);}
        requestScope.check();
        if(access.isEmpty())throw new Failure(LiveVoiceState.Error.SIGN_IN_REQUIRED);
        JSONObject query=new JSONObject().put("mode",mode);
        String requestedStyle=VoicePreferenceRules.style(style);
        if(!"Auto".equals(requestedStyle))query.put("voiceStyle",requestedStyle);
        if("translate".equals(mode)){
            if(!targetSupported(target))throw new Failure(LiveVoiceState.Error.PROTOCOL);
            query.put("targetLanguage",target);
        }
        if("reminder".equals(mode)){
            if(zone==null||!zone.equals(ZoneId.systemDefault())||
                !"MINIMAL".equals(thinking))throw new Failure(LiveVoiceState.Error.PROTOCOL);
            query.put("protocol",REMINDER_PROTOCOL).put("announcement_version","native-v1").put("owner",owner).put("timezone",zone.getId())
                .put("current_datetime",ZonedDateTime.now(zone).toString()).put("locale",com.pingmee.app.ui.AppLocale.geminiTag())
                .put("thinking_level",thinking);
        } else if(zone!=null)throw new Failure(LiveVoiceState.Error.PROTOCOL);
        HttpsURLConnection c=(HttpsURLConnection)new URL(endpoint()+functionPath()).openConnection();
        try{
            requestScope.attach(c);
            c.setRequestMethod("POST");c.setConnectTimeout(7000);c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");
            c.setRequestProperty("Authorization","Bearer "+access);c.setRequestProperty("apikey",auth.publishableKey());
            c.setRequestProperty("x-pingmee-request-id",java.util.UUID.randomUUID().toString());
            byte[] request=query.toString().getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);c.setFixedLengthStreamingMode(request.length);
            requestScope.check();
            try(OutputStream out=c.getOutputStream()){out.write(request);}
            int status=c.getResponseCode();
            requestScope.check();
            if(status==401||status==403)throw new Failure(LiveVoiceState.Error.SIGN_IN_REQUIRED);
            if(status==429||status==409)throw new Failure(LiveVoiceState.Error.BUSY);
            if(status==400||status==415)throw new Failure(LiveVoiceState.Error.PROTOCOL);
            if(status!=200)throw new Failure(LiveVoiceState.Error.SERVICE_UNAVAILABLE);
            JSONObject reply=read(c.getInputStream());
            requestScope.check();
            String token=reply.getString("token"), model=reply.getString("model");
            JSONObject setup=reply.getJSONObject("setup");
            String expected="translate".equals(mode)?TRANSLATE:LIVE;
            if(!expected.equals(model)||!setup.getString("model").equals("models/"+expected)||
                !token.matches("auth_tokens/[A-Za-z0-9._~+%=-]{1,4070}"))throw new Failure(LiveVoiceState.Error.PROTOCOL);
            if(!"Auto".equals(requestedStyle)){
                JSONObject voice=setup.optJSONObject("generationConfig");
                voice=voice==null?null:voice.optJSONObject("speechConfig");
                voice=voice==null?null:voice.optJSONObject("voiceConfig");
                voice=voice==null?null:voice.optJSONObject("prebuiltVoiceConfig");
                if(voice==null||!VoicePreferenceRules.cloudVoice(requestedStyle).equals(voice.optString("voiceName")))throw new Failure(LiveVoiceState.Error.STYLE_UNAVAILABLE);
            }
            if(zone!=null&&!hasStructuredTools(setup,false))throw new Failure(LiveVoiceState.Error.PROTOCOL);
            requireOwner(auth,owner);
            if(!binding.equals(auth.sessionBinding()))throw new Failure(LiveVoiceState.Error.SIGN_IN_REQUIRED);
            return new GeminiSession(token,model,setup);
        }catch(org.json.JSONException malformed){
            throw new Failure(LiveVoiceState.Error.PROTOCOL);
        }finally{requestScope.detach(c);c.disconnect();}
    }
    private static boolean hasStructuredTools(JSONObject setup,boolean guest){
        var tools=setup.optJSONArray("tools");
        if(tools==null||tools.length()!=1||tools.optJSONObject(0)==null)return false;
        var declarations=tools.optJSONObject(0).optJSONArray("functionDeclarations");
        if(declarations==null||declarations.length()!=(guest?2:3))return false;
        java.util.Set<String> names=new java.util.HashSet<>();
        for(int i=0;i<declarations.length();i++){
            JSONObject tool=declarations.optJSONObject(i);
            if(tool==null||!REMINDER_TOOL_BEHAVIOR.equals(tool.optString("behavior")))return false;
            String name=tool.optString("name");
            var params=tool.optJSONObject("parameters");
            var properties=params==null?null:params.optJSONObject("properties");
            if(properties==null)return false;
            if("create_tasks".equals(name)){
                var array=properties.optJSONObject("tasks");
                var items=array==null?null:array.optJSONObject("items");
                var fields=items==null?null:items.optJSONObject("properties");
                var required=items==null?null:items.optJSONArray("required");
                boolean present=false;
                if(required!=null)for(int j=0;j<required.length();j++)present|="announcement_text".equals(required.optString(j));
                if(fields==null||fields.optJSONObject("announcement_text")==null||!present)return false;
            }
            if("update_or_cancel_task".equals(name)&&(!properties.has("updated_announcement_text")||!properties.has("updated_language")))return false;
            names.add(name);
        }
        return names.equals(guest?java.util.Set.of("create_tasks","ask_clarification"):java.util.Set.of("create_tasks","ask_clarification","update_or_cancel_task"));
    }
    static boolean sameOwner(AuthGateway auth,String owner){return auth!=null&&VoiceRecoveryRules.sameOwner(owner,auth.liveSpeakOwner());}
    static void requireOwner(AuthGateway auth,String owner)throws IOException{if(!sameOwner(auth,owner))throw new Failure(LiveVoiceState.Error.SIGN_IN_REQUIRED);}
    static JSONObject read(InputStream stream)throws Exception{
        if(stream==null)throw new Failure(LiveVoiceState.Error.PROTOCOL);
        try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[2048];int n;
            while((n=in.read(buffer))!=-1){if(out.size()+n>32768)throw new Failure(LiveVoiceState.Error.PROTOCOL);out.write(buffer,0,n);}
            return new JSONObject(out.toString("UTF-8"));
        }
    }
}
