package com.pingmee.app.feature.family.data;


import com.pingmee.app.feature.auth.AuthGateway;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;
import org.json.JSONTokener;

public final class FamilyGateway {
    public static final String PROJECT = "https://jqaxymcmurmrfxzcezfv.supabase.co";
    private final AuthGateway auth;
    private final boolean allowRefresh;
    private final String expectedOwner, expectedBinding;
    private AuthGateway.FamilySession session;
    public FamilyGateway(AuthGateway auth){this(auth,true);}
    public FamilyGateway(AuthGateway auth,boolean allowRefresh){this.auth=auth;this.allowRefresh=allowRefresh;this.expectedOwner=auth.familyOwner();this.expectedBinding=auth.sessionBinding();}
    public FamilyGateway(AuthGateway auth,boolean allowRefresh,String expectedOwner){this(auth,allowRefresh,expectedOwner,auth.sessionBinding());}
    public FamilyGateway(AuthGateway auth,boolean allowRefresh,String expectedOwner,String expectedBinding){this.auth=auth;this.allowRefresh=allowRefresh;this.expectedOwner=expectedOwner;this.expectedBinding=expectedBinding;}
    private synchronized AuthGateway.FamilySession session() throws Exception {
        if(expectedBinding.isEmpty()||!expectedBinding.equals(auth.sessionBinding()))throw new IOException("unauthorized");
        if(session==null)session=allowRefresh?auth.familyBackgroundSession(expectedOwner,expectedBinding):auth.familySession(false);
        if(session==null||!expectedBinding.equals(auth.sessionBinding())||expectedOwner.isEmpty()||!expectedOwner.equals(session.owner())||!session.owner().equals(auth.familyOwner()))throw new IOException("unauthorized");
        return session;
    }
    /** Bind the authenticated owner without depending on a successful list RPC. */
    public synchronized String bind() throws Exception {
        if(!configured()||session().token().isEmpty())throw new IOException("unauthorized");
        return session.owner();
    }
    public synchronized String owner(){return session!=null&&!expectedBinding.isEmpty()&&expectedBinding.equals(auth.sessionBinding())&&expectedOwner.equals(session.owner())&&session.owner().equals(auth.familyOwner())?session.owner():"";}

    public boolean configured(){return AuthGateway.STAGED_CLOUD_ENABLED&&PROJECT.equals(auth.projectEndpoint());}
    public Object call(String action, JSONObject args) throws Exception {
        if(!configured())throw new IOException("unavailable");
        String token=session().token();
        if(token.isEmpty())throw new IOException("unauthorized");
        boolean permanent=action.matches("code|rotate_code|join_code");
        JSONObject body=permanent?new JSONObject().put("p_action",action).put("p_args",args):new JSONObject().put("action",action).put("args",args);
        HttpsURLConnection c=(HttpsURLConnection)new URL(PROJECT+"/rest/v1/rpc/"+(permanent?"pingmee_permanent_family_code":"pingmee_family_app_v2")).openConnection();
        try {
            c.setRequestMethod("POST");c.setConnectTimeout(8000);c.setReadTimeout(12000);
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestProperty("apikey",auth.publishableKey());
            c.setRequestProperty("Authorization","Bearer "+token);
            c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("Accept","application/json");
            byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            int code=c.getResponseCode();
            if(code==401)throw new IOException("unauthorized");
            if(code==403)throw new IOException("denied");
            if(code==400||code==409)throw new IOException("invalid");
            if(code!=200)throw new IOException("unavailable");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
                byte[] chunk=new byte[4096];int n;
                while((n=in.read(chunk))!=-1){if(buf.size()+n>1_000_000)throw new IOException("unavailable");buf.write(chunk,0,n);}
                Object result=new JSONTokener(buf.toString("UTF-8")).nextValue();
                if(owner().isEmpty())throw new IOException("unauthorized");
                if(!permanent && result instanceof JSONObject object && object.has("ok") && !object.optBoolean("ok")){
                    String reason=object.optString("reason", "invalid");
                    throw new IOException("try_later".equals(reason)||"active_invite_limit".equals(reason)?"unavailable":"invalid");
                }
                return result;
            }
        } finally {c.disconnect();}
    }
}
