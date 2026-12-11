package com.pingmee.app.feature.voice;

import com.pingmee.app.feature.auth.AuthGateway;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Dedicated guest-only service. A guest token is never a Supabase access token. */
final class GuestSpeakClient {
    static final String PATH="/functions/v1/pingmee-guest-speak";
    private final AuthGateway auth;
    private final String binding;
    private String token;
    GuestSpeakClient(AuthGateway auth,String binding){this.auth=auth;this.binding=binding;}

    private void check() throws GeminiSession.Failure {
        if(!GeminiSession.enabled(auth)||!auth.liveSpeakCurrent("guest",binding))
            throw new GeminiSession.Failure(LiveVoiceState.Error.SIGN_IN_REQUIRED);
    }

    JSONObject mint(JSONObject query,LiveTokenRequest scope)throws Exception{
        check();connect(scope);
        try{return request(query.put("action","mint"),token,scope);}
        catch(Expired guestExpired){
            bootstrap(scope);
            return request(query,token,scope);
        }
    }

    void connect(LiveTokenRequest scope)throws Exception{
        check();token=auth.guestSpeakToken(binding);
        if(token.isEmpty())bootstrap(scope);
    }

    int reserve(String id,int count)throws Exception{
        var body=new JSONObject().put("action","reserve").put("operation_id",id).put("count",count);
        Object granted=sameIdentityRequest(body).get("granted");
        if(!(granted instanceof Integer n)||n<0||n>count)throw new GeminiSession.Failure(LiveVoiceState.Error.PROTOCOL);
        return n;
    }

    void settle(String id,int count)throws Exception{
        var body=new JSONObject().put("action","settle").put("operation_id",id).put("count",count);
        if(!Boolean.TRUE.equals(sameIdentityRequest(body).opt("ok")))throw new GeminiSession.Failure(LiveVoiceState.Error.SERVICE_UNAVAILABLE);
    }

    private JSONObject sameIdentityRequest(JSONObject body)throws Exception{
        LiveTokenRequest scope=new LiveTokenRequest();
        if(token==null||token.isEmpty())connect(scope);
        try{return request(body,token,scope);}
        catch(Expired expired){bootstrap(scope);return request(body,token,scope);}
    }

    private void bootstrap(LiveTokenRequest scope)throws Exception{
        check();
        String installation=auth.guestSpeakInstallation(binding);
        var body=new JSONObject().put("action","bootstrap").put("installation_id",installation);
        // An optional integrity provider is bound to this installation. The server controls
        // whether unverified bootstraps are allowed for development.
        String attestation=auth.guestSpeakAttestation(installation);
        if(attestation!=null&&!attestation.isBlank())body.put("attestation",attestation);
        JSONObject reply=request(body,"",scope);
        String credential=reply.getString("guest_token"),id=reply.getString("guest_id");
        if(!credential.matches("pmg1_[A-Za-z0-9_-]{32}\\.[A-Za-z0-9_-]{43}")||!java.util.UUID.fromString(id).toString().equals(id))
            throw new GeminiSession.Failure(LiveVoiceState.Error.PROTOCOL);
        if(!auth.saveGuestSpeakCredential(binding,id,credential))throw new GeminiSession.Failure(LiveVoiceState.Error.SIGN_IN_REQUIRED);
        token=credential;
    }

    private JSONObject request(JSONObject body,String bearer,LiveTokenRequest scope)throws Exception{
        check();scope.check();
        HttpsURLConnection c=(HttpsURLConnection)new URL(auth.projectEndpoint()+PATH).openConnection();
        try{
            scope.attach(c);
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(6000);c.setReadTimeout(12000);
            c.setRequestMethod("POST");c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");
            c.setRequestProperty("apikey",auth.publishableKey());
            if(!bearer.isEmpty())c.setRequestProperty("Authorization","Bearer "+bearer);
            byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
            try(var out=c.getOutputStream()){out.write(bytes);}
            int status=c.getResponseCode();check();scope.check();
            if(status==401&&!bearer.isEmpty())throw new Expired();
            if(status==429){
                var error=GeminiSession.read(c.getErrorStream());
                String code=error.optString("error");
                throw new GeminiSession.Failure("guest_quota_exceeded".equals(code)?
                    LiveVoiceState.Error.GUEST_LIMIT:LiveVoiceState.Error.BUSY);
            }
            if(status!=200)throw new GeminiSession.Failure(status==403?
                LiveVoiceState.Error.SIGN_IN_REQUIRED:LiveVoiceState.Error.SERVICE_UNAVAILABLE);
            return GeminiSession.read(c.getInputStream());
        }finally{scope.detach(c);c.disconnect();}
    }

    private static final class Expired extends java.io.IOException {}
}
