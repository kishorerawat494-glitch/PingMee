package com.pingmee.app.feature.family.data;


import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.auth.AuthPolicy;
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
    public static final String PROJECT = AuthPolicy.PRODUCTION_PROJECT;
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

    public boolean configured(){return AuthGateway.STAGED_CLOUD_ENABLED&&!auth.projectEndpoint().isEmpty();}
    public Object call(String action, JSONObject args) throws Exception {
        if(!configured())throw new IOException("unavailable");
        String token=session().token();
        if(token.isEmpty())throw new IOException("unauthorized");
        boolean permanent=action.matches("code|rotate_code|join_code");
        JSONObject body=permanent?new JSONObject().put("p_action",action).put("p_args",args):new JSONObject().put("action",action).put("args",args);
        HttpsURLConnection c=(HttpsURLConnection)new URL(auth.projectEndpoint()+"/rest/v1/rpc/"+(permanent?"pingmee_permanent_family_code":"pingmee_family_app_v2")).openConnection();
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
    private static final String COVER_BUCKET = "pingmee-family-photos";
    private static final String AVATAR_BUCKET = "pingmee-profile-photos";
    private static final int MAX_MEDIA = 262144;

    public byte[] cover(String family) throws Exception {
        return media(COVER_BUCKET, objectId(family)+"/cover.webp", "GET", null);
    }
    public byte[] avatar(String member) throws Exception {
        return media(AVATAR_BUCKET, objectId(member)+"/avatar.jpg", "GET", null);
    }
    public void replaceCover(String family, byte[] webp) throws Exception {
        if (!isWebP(webp)) throw new IOException("invalid_photo");
        media(COVER_BUCKET, objectId(family)+"/cover.webp", "POST", webp);
    }
    public void removeCover(String family) throws Exception {
        media(COVER_BUCKET, objectId(family)+"/cover.webp", "DELETE", null);
    }
    private static String objectId(String id) throws IOException {
        if (id==null || !id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) throw new IOException("invalid");
        return id;
    }
    private static boolean isJpeg(byte[] bytes) {
        return bytes!=null && bytes.length>=4 && bytes.length<=MAX_MEDIA
            && bytes[0]==(byte)0xff && bytes[1]==(byte)0xd8 && bytes[2]==(byte)0xff;
    }
    private static boolean isWebP(byte[] bytes) {
        return bytes!=null && bytes.length>=16 && bytes.length<=MAX_MEDIA
            && bytes[0]=='R' && bytes[1]=='I' && bytes[2]=='F' && bytes[3]=='F'
            && bytes[8]=='W' && bytes[9]=='E' && bytes[10]=='B' && bytes[11]=='P';
    }
    private byte[] media(String bucket, String path, String method, byte[] upload) throws Exception {
        if (!configured()) throw new IOException("unavailable");
        String token=session().token();
        if (token.isEmpty()) throw new IOException("unauthorized");
        boolean get="GET".equals(method), remove="DELETE".equals(method), cover=COVER_BUCKET.equals(bucket);
        String type=cover?"image/webp":"image/jpeg";
        String suffix=get?"authenticated/"+bucket+"/"+path:remove?bucket:bucket+"/"+path;
        HttpsURLConnection c=(HttpsURLConnection)new URL(auth.projectEndpoint()+"/storage/v1/object/"+suffix).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestProperty("Authorization","Bearer "+token);
            c.setRequestProperty("apikey",auth.publishableKey());
            if (get) c.setRequestProperty("Accept",type);
            else {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type",remove?"application/json":type);
                if(!remove){c.setRequestProperty("x-upsert","true");c.setRequestProperty("Cache-Control","max-age=0");}
                byte[] body=remove?new JSONObject().put("prefixes",new org.json.JSONArray().put(path))
                    .toString().getBytes(StandardCharsets.UTF_8):upload;
                c.setFixedLengthStreamingMode(body.length);
                if(owner().isEmpty())throw new IOException("unauthorized");
                try(OutputStream output=c.getOutputStream()){output.write(body);}
            }
            int code=c.getResponseCode();
            if(owner().isEmpty())throw new IOException("unauthorized");
            if(get && (code==404||code==403))return null;
            if(code<200||code>=300)throw new IOException("unavailable");
            if(!get)return null;
            try(InputStream input=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] chunk=new byte[8192];int n;
                while((n=input.read(chunk))!=-1){
                    if(Thread.currentThread().isInterrupted()||n>MAX_MEDIA-out.size())throw new IOException("invalid_photo");
                    out.write(chunk,0,n);
                }
                byte[] bytes=out.toByteArray();
                if(!(cover?isWebP(bytes):isJpeg(bytes))||owner().isEmpty())throw new IOException("invalid_photo");
                return bytes;
            }
        } finally {c.disconnect();}
    }
}
