package com.pingmee.app.feature.auth;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Properties;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Browser OAuth. No Google credentials or Supabase session tokens reach the UI bridge. */
public final class AuthGateway {
    public static final String AUTH_SCHEME="com.pingmee.app";
    public static final String REDIRECT=AUTH_SCHEME+"://auth/callback";
    private static final String KEY_ALIAS="remindai-account-v1";
    private static final long TTL=10*60*1000L;
    private final Activity activity;
    private final Context appContext;
    private final SharedPreferences store;
    private final String base,key;
    private final boolean loginQa;
    private String accessToken="";
    private boolean exchanging;
    private final java.util.concurrent.ExecutorService syncWorker=java.util.concurrent.Executors.newSingleThreadExecutor();

    public AuthGateway(Context context){
        this.appContext=context.getApplicationContext();
        this.loginQa="com.pingmee.app.qalogin".equals(context.getPackageName());
        this.activity=context instanceof Activity?(Activity)context:null;
        this.store=context.getSharedPreferences("remindai-account",Context.MODE_PRIVATE);
        String b="",k="";
        try(InputStream stream=context.getAssets().open("supabase.properties")){
            Properties p=new Properties();p.load(stream);
            URI uri=new URI(p.getProperty("url","").trim());
            String pk=p.getProperty("publishableKey","").trim();
            String host=uri.getHost();
            if("https".equalsIgnoreCase(uri.getScheme())&&host!=null&&host.matches("[A-Za-z0-9][A-Za-z0-9.-]*\\.supabase\\.co")
                &&uri.getPort()==-1&&uri.getUserInfo()==null&&uri.getRawFragment()==null&&uri.getRawQuery()==null
                &&(uri.getPath().isEmpty()||uri.getPath().equals("/"))&&pk.matches("sb_publishable_[A-Za-z0-9_-]{16,160}")){
                b="https://"+host;k=pk;
            }
        }catch(Exception ignored){}
        base=b;key=k;
    }

    public JSONObject status(){
        JSONObject result=new JSONObject();
        JSONObject local=new JSONObject();
        try{local=new JSONObject(read("account","{}"));}catch(Exception ignored){}
        try{
            boolean signedIn=!base.isEmpty()&&base.equals(local.optString("project"))&&!local.optString("id").isEmpty()&&local.optLong("expires")>System.currentTimeMillis();
            result.put("configured",!base.isEmpty()).put("loginQa",loginQa).put("signedIn",signedIn).put("email",signedIn?local.optString("email"):"")
                .put("accountKey",base.equals(local.optString("project"))?local.optString("id"):"");
        }catch(org.json.JSONException ignored){}
        return result;
    }

    private String profileRecord() throws Exception {
        JSONObject account=new JSONObject(read("account","{}"));
        String id=account.optString("id");
        return base.equals(account.optString("project"))&&id.matches("[0-9a-fA-F-]{36}")?"profile-"+id:"profile-guest";
    }
    public synchronized JSONObject profileDetails(JSONObject oldSettings) throws Exception {
        String key=profileRecord(), raw=read(key,"");
        if(!raw.isEmpty())return new JSONObject(raw);
        return "profile-guest".equals(key)?new JSONObject().put("name",oldSettings.optString("profileName")).put("country",oldSettings.optString("profileCountry")):new JSONObject();
    }
    public synchronized boolean saveProfileDetails(JSONObject data) throws Exception {
        String record=profileRecord();
        if(!"profile-guest".equals(record))data.put("_pending",java.util.UUID.randomUUID().toString());
        return put(record,data.toString());
    }
    public void syncProfile(Runnable ready){
        if(!configured())return;
        try{syncWorker.execute(()->{
            try{
                final String record,token,snapshot;
                synchronized(this){
                    record=profileRecord();
                    if("profile-guest".equals(record))return;
                    token=assistantAccessToken();
                    if(token.isEmpty()||!record.equals(profileRecord()))return;
                    snapshot=read(record,"{}");
                }
                String fields="select=display_name,country_code,contact_phone_e164,sync_revision",id=record.substring(8);
                JSONObject local=new JSONObject(snapshot);
                JSONObject remote=profileRows("GET","?"+fields+"&user_id=eq."+id,token,null).optJSONObject(0);
                boolean dirty=local.has("_pending");
                if(dirty||remote==null){
                    String name=local.optString("name").trim(),country=local.optString("country").trim().toUpperCase(java.util.Locale.ROOT);
                    String phone=local.optString("phone").trim().replaceAll("[ ()-]","");
                    boolean validPhone=phone.matches("^\\+[1-9][0-9]{6,14}$");
                    boolean validCountry=java.util.Arrays.asList(java.util.Locale.getISOCountries()).contains(country);
                    if(name.length()>60||name.codePoints().anyMatch(Character::isISOControl))return;
                    JSONObject body=new JSONObject().put("display_name",name).put("country_code",validCountry?country:JSONObject.NULL);
                    if(phone.isEmpty()||validPhone)body.put("contact_phone_e164",validPhone?phone:JSONObject.NULL);
                    synchronized(this){if(!record.equals(profileRecord())||!snapshot.equals(read(record,"{}")))return;}
                    // Create-only on first hydration so another device's new profile is never overwritten by old metadata.
                    if(remote==null)remote=profileRows("POST","?"+fields,token,body).optJSONObject(0);
                    else remote=profileRows("PATCH","?"+fields+"&user_id=eq."+id,token,body).optJSONObject(0);
                }
                if(remote==null||!remote.has("sync_revision"))return;
                JSONObject result=new JSONObject().put("name",remote.optString("display_name",""))
                    .put("country",remote.isNull("country_code")?"":remote.optString("country_code",""))
                    .put("phone",remote.isNull("contact_phone_e164")?"":remote.optString("contact_phone_e164",""))
                    .put("_revision",remote.optLong("sync_revision"));
                String oldPhone=local.optString("phone");
                if(!oldPhone.isEmpty()&&!oldPhone.replaceAll("[ ()-]","").matches("^\\+[1-9][0-9]{6,14}$")&&result.optString("phone").isEmpty()){
                    result.put("phone",oldPhone).put("_localPhone",true);
                }
                synchronized(this){
                    if(!record.equals(profileRecord())||!snapshot.equals(read(record,"{}"))||snapshot.equals(result.toString())||!put(record,result.toString()))return;
                }
                if(ready!=null)ready.run();
            }catch(Exception ignored){}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    private org.json.JSONArray profileRows(String method,String suffix,String token,JSONObject body)throws Exception{
        JSONObject response=request("/rest/v1/rpc/pingmee_mobile_profile_v2","POST",token,
            new JSONObject().put("p_profile",body==null?JSONObject.NULL:body),16384);
        return new org.json.JSONArray().put(response);
    }
    public void close(){syncWorker.shutdownNow();}
    public void syncUtilityV2(String op,JSONObject data){
        if(!configured())return;
        final String owner=backupOwner(),id=data.optString("id");
        if(owner.isEmpty()||!id.matches("[a-f0-9-]{36}"))return;
        if(!java.util.Arrays.asList("save_quick_note","insert_note","delete_note","insert_expense","delete_expense").contains(op))return;
        final String rowKey=(op.contains("note")?"note:":"expense:")+id;
        try{
            synchronized(this){
                if(!owner.equals(backupOwner()))return;
                final String key="utility-v2-"+owner;
                JSONObject queue=new JSONObject(read(key,"{}"));
                if(queue.length()>=500&&!queue.has(rowKey))return;
                queue.put(rowKey,new JSONObject().put("nonce",java.util.UUID.randomUUID().toString()).put("op",op).put("data",data));
                if(!put(key,queue.toString()))return;
            }
            retryUtilityV2();
        }catch(Exception ignored){}
    }
    public void retryUtilityV2(){
        final String owner=backupOwner();
        if(owner.isEmpty())return;
        try{syncWorker.execute(()->{
            try{
                final String key="utility-v2-"+owner;
                JSONObject snapshot;
                synchronized(this){
                    if(!owner.equals(backupOwner()))return;
                    snapshot=new JSONObject(read(key,"{}"));
                }
                if(snapshot.length()==0)return;
                String token=assistantAccessToken();
                if(token.isEmpty()||!owner.equals(backupOwner()))return;
                java.util.Iterator<String> entries=snapshot.keys();
                int tries=0;
                while(entries.hasNext()&&tries++<8&&owner.equals(backupOwner())){
                    String rowKey=entries.next();
                    JSONObject row=snapshot.getJSONObject(rowKey), data=row.getJSONObject("data");
                    String op=row.getString("op");
                    JSONObject result;
                    try{
                        if("save_quick_note".equals(op)){
                            result=request("/rest/v1/rpc/pingmee_save_quick_note_v2","POST",token,new JSONObject().put("p_note",data));
                        }else result=request("/rest/v1/rpc/pingmee_mobile_utility_mutation_v2","POST",token,
                            new JSONObject().put("p_op",op).put("p_data",data));
                    }catch(Rejected e){
                        if(e.code==401||e.code==403||e.code>=500)break;
                        continue;
                    }catch(IOException e){break;}
                    if(result.optBoolean("ok")||op.startsWith("delete_"))synchronized(this){
                        JSONObject queue=new JSONObject(read(key,"{}")), latest=queue.optJSONObject(rowKey);
                        if(latest!=null&&row.optString("nonce").equals(latest.optString("nonce"))){
                            queue.remove(rowKey);put(key,queue.toString());
                        }
                    }
                }
            }catch(Exception ignored){}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    public boolean configured(){return !base.isEmpty();}
    public String assistantEndpoint(){return base+"/functions/v1/reminder-assistant-account";}
    public String projectEndpoint(){return loginQa?"":base;}
    public boolean loginQa(){return loginQa;}
    public String publishableKey(){return key;}
    public synchronized String assistantAccessToken() throws Exception{
        if(loginQa||!configured())return "";
        refreshIfNeeded();
        JSONObject session=new JSONObject(read("account","{}"));
        if(!base.equals(session.optString("project"))||session.optLong("expires")<=System.currentTimeMillis())return "";
        return session.optString("access");
    }
    public boolean googleEnabled() throws Exception{
        if(loginQa)return false;
        JSONObject external=request("/auth/v1/settings","GET","",null).optJSONObject("external");
        return external!=null&&external.optBoolean("google",false);
    }

    public String email(boolean create,String email,String password) throws Exception{
        if((loginQa&&create)||!configured()||email==null||email.length()>254||!email.matches("[^\\s@]+@[^\\s@]+[.][^\\s@]+")
           ||password==null||password.isEmpty()||password.length()>128||(create&&password.length()<8))
            throw new IOException("Invalid credentials");
        JSONObject body=new JSONObject().put("email",email).put("password",password);
        JSONObject result=request(create?"/auth/v1/signup":"/auth/v1/token?grant_type=password","POST","",body);
        if(create&&result.optString("access_token").isEmpty())return "check_email";
        saveSession(result);
        return "signed_in";
    }

    private static boolean validSignupEmail(String email){
        return email!=null&&email.length()<=254&&email.matches("[^\\s@]+@[^\\s@]+[.][^\\s@]+")
            &&email.codePoints().noneMatch(Character::isISOControl);
    }

    public void verifySignupCode(String email,String code) throws Exception{
        if(loginQa||!configured()||!validSignupEmail(email)||code==null||!code.matches("[0-9]{6}"))
            throw new IllegalArgumentException("Invalid verification input");
        JSONObject body=new JSONObject().put("type","email").put("email",email).put("token",code);
        saveSession(request("/auth/v1/verify","POST","",body));
    }

    public void resendSignupCode(String email) throws Exception{
        if(loginQa||!configured()||!validSignupEmail(email))throw new IllegalArgumentException("Invalid verification email");
        request("/auth/v1/resend","POST","",new JSONObject().put("type","signup").put("email",email));
    }

    public void forgotPassword(String email) throws Exception{
        if(loginQa||!configured()||!validSignupEmail(email))throw new IllegalArgumentException("Invalid email");
        String redirect=URLEncoder.encode(REDIRECT,"UTF-8");
        request("/auth/v1/recover?redirect_to="+redirect,"POST","",new JSONObject().put("email",email));
    }

    public synchronized boolean refreshIfNeeded() throws Exception{
        if(!configured())return false;
        JSONObject previous=new JSONObject(read("account","{}"));
        if(!base.equals(previous.optString("project"))||previous.optLong("expires")>System.currentTimeMillis()+120_000)return false;
        String refresh=previous.optString("refresh");
        if(!refresh.matches("[A-Za-z0-9._~-]{8,1200}"))return false;
        try{
            saveSession(request("/auth/v1/token?grant_type=refresh_token","POST","",new JSONObject().put("refresh_token",refresh)));
            return true;
        }catch(Rejected e){
            if(e.code==400||e.code==401||e.code==403)store.edit().remove("account").commit();
            throw e;
        }
    }

    private synchronized void saveSession(JSONObject session) throws Exception{
        String token=session.optString("access_token"),refresh=session.optString("refresh_token");
        if(!token.matches("[A-Za-z0-9._~-]{20,12000}")||!refresh.matches("[A-Za-z0-9._~-]{8,1200}"))
            throw new IOException("Could not verify account");
        JSONObject user=request("/auth/v1/user","GET",token,null);
        String id=user.optString("id"), email=user.optString("email","");
        if(!id.matches("[0-9a-fA-F-]{36}")||email.length()>320||email.codePoints().anyMatch(Character::isISOControl))
            throw new IOException("Could not verify account");
        long ttl=Math.max(1,Math.min(session.optLong("expires_in",3600),86400));
        JSONObject account=new JSONObject().put("project",base).put("id",id).put("email",email)
            .put("access",token).put("refresh",refresh).put("expires",System.currentTimeMillis()+ttl*1000);
        if(!store.edit().putString("account",encrypt(account.toString())).remove("pending").commit())
            throw new IOException("Could not save account");
        accessToken=token;
        com.pingmee.app.feature.reminder.data.ReminderStore.setOwner(appContext,id);
        try{
            JSONObject meta=user.optJSONObject("user_metadata");
            if(meta!=null){
                String pKey="profile-"+id;
                String raw=read(pKey,"");
                JSONObject profile=raw.isEmpty()?new JSONObject():new JSONObject(raw);
                if(profile.has("_revision")||profile.has("_pending"))return;
                boolean changed=false;
                String mName=meta.optString("full_name",meta.optString("name","")).trim();
                String mPhone=meta.optString("phone","").trim();
                String mCountry=meta.optString("country","").trim();
                if(!mName.isEmpty()&&profile.optString("name","").trim().isEmpty()){profile.put("name",mName);changed=true;}
                if(!mPhone.isEmpty()&&profile.optString("phone","").trim().isEmpty()){profile.put("phone",mPhone);changed=true;}
                if(!mCountry.isEmpty()&&profile.optString("country","").trim().isEmpty()){profile.put("country",mCountry);changed=true;}
                if(changed)put(pKey,profile.toString());
            }
        }catch(Exception ignored){}
    }

    public synchronized void start() throws Exception{
        if(loginQa||activity==null||base.isEmpty()||exchanging)throw new IOException("Sign-in not available");
        byte[] random=new byte[32];new SecureRandom().nextBytes(random);
        String verifier=url64(random);
        String challenge=pkceChallenge(verifier);
        JSONObject pending=new JSONObject().put("project",base).put("verifier",verifier).put("at",System.currentTimeMillis());
        if(!put("pending",pending.toString()))throw new IOException("Could not store sign-in request");
        Uri url=Uri.parse(base+"/auth/v1/authorize").buildUpon().appendQueryParameter("provider","google").appendQueryParameter("prompt","select_account")
            .appendQueryParameter("redirect_to",REDIRECT).appendQueryParameter("code_challenge",challenge)
            .appendQueryParameter("code_challenge_method","s256").build();
        try{activity.startActivity(new Intent(Intent.ACTION_VIEW,url).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(RuntimeException e){store.edit().remove("pending").commit();throw e;}
    }

    public boolean accepts(Intent intent){
        if(loginQa||intent==null||!Intent.ACTION_VIEW.equals(intent.getAction()))return false;
        Uri u=intent.getData();
        return u!=null&&callbackUri(u.toString());
    }

    public static boolean callbackUri(String value){
        if(value==null||value.length()>2048)return false;
        try{
            URI u=new URI(value);
            return !u.isOpaque()&&AUTH_SCHEME.equals(u.getScheme())&&"auth".equals(u.getRawAuthority())
                &&"/callback".equals(u.getRawPath())&&(u.getRawFragment()==null||u.getRawFragment().contains("access_token="));
        }catch(java.net.URISyntaxException e){return false;}
    }

    public static String pkceChallenge(String verifier) throws NoSuchAlgorithmException {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    }

    public void finish(Intent intent) throws Exception{
        if(!accepts(intent)||base.isEmpty())throw new IOException("Unexpected callback");
        Uri u=intent.getData();
        if(u.toString().length()>2048)throw new IOException("Sign-in cancelled or rejected");
        String frag=u.getFragment();
        if(u.getQueryParameters("code").isEmpty()&&frag!=null&&frag.contains("access_token=")){
            Uri parsed=Uri.parse("https://x?"+frag);
            String at=parsed.getQueryParameter("access_token");
            String rt=parsed.getQueryParameter("refresh_token");
            String exp=parsed.getQueryParameter("expires_in");
            JSONObject session=new JSONObject().put("access_token",at==null?"":at).put("refresh_token",rt==null?"":rt);
            if(exp!=null)try{session.put("expires_in",Long.parseLong(exp));}catch(NumberFormatException ignored){}
            saveSession(session);
            return;
        }
        if(u.getQueryParameters("code").size()!=1)throw new IOException("Sign-in cancelled or rejected");
        String code=u.getQueryParameter("code");
        if(code==null||!code.matches("[A-Za-z0-9._~-]{8,512}"))throw new IOException("Invalid login code");
        final String snapshot;
        final String verifier;
        synchronized(this){
            if(exchanging)throw new IOException("Sign-in already in progress");
            snapshot=store.getString("pending",null);
            JSONObject pending=new JSONObject(read("pending","{}"));
            long elapsed=System.currentTimeMillis()-pending.optLong("at");
            verifier=pending.optString("verifier");
            if(!base.equals(pending.optString("project"))||elapsed<0||elapsed>TTL||!verifier.matches("[A-Za-z0-9_-]{43}"))
                throw new IOException("Sign-in request expired");
            exchanging=true;
        }
        try{
            JSONObject session=request("/auth/v1/token?grant_type=pkce","POST","",new JSONObject()
                .put("auth_code",code).put("code_verifier",verifier));
            synchronized(this){
                if(!java.util.Objects.equals(snapshot,store.getString("pending",null)))throw new IOException("Sign-in no longer pending");
            }
            saveSession(session);
        }finally{synchronized(this){exchanging=false;}}
    }

    public void signOut(){
        String token;
        synchronized(this){
            token=accessToken;
            if(token.isEmpty())try{token=new JSONObject(read("account","{}")).optString("access");}catch(Exception ignored){}
            accessToken="";store.edit().remove("account").remove("pending").commit();
            com.pingmee.app.feature.reminder.data.ReminderStore.setOwner(appContext,"");
        }
        if(!token.isEmpty())try{request("/auth/v1/logout?scope=local","POST",token,null);}catch(Exception ignored){}
    }
    public void requestAccountDeletion() throws Exception {
        final String owner=backupOwner();
        final String token=assistantAccessToken();
        if(owner.isEmpty()||token.isEmpty()||!owner.equals(backupOwner()))throw new IOException("Sign in required");
        JSONObject answer=request("/rest/v1/rpc/pingmee_submit_account_deletion_v2","POST",token,new JSONObject());
        if(!answer.optBoolean("ok"))throw new IOException("Deletion request was not saved");
        if(!owner.equals(backupOwner()))return;
        String pKey=profileRecord();
        signOut();
        if(!"profile-guest".equals(pKey))store.edit().remove(pKey).commit();
    }

    public static final class Rejected extends IOException {
        public final int code;
        Rejected(int code){super("Request rejected");this.code=code;}
    }
    public record BackupSession(String owner,String token){}
    public synchronized String backupOwner(){
        if(loginQa)return "";
        try { String k=profileRecord();return "profile-guest".equals(k)?"":k.substring(8); }
        catch(Exception e){return "";}
    }
    public synchronized BackupSession backupSession() throws Exception{
        String token=assistantAccessToken(),owner=backupOwner();
        return token.isEmpty()||owner.isEmpty()?null:new BackupSession(owner,token);
    }
    public JSONObject readPersonalTasks(BackupSession session,String after)throws Exception{
        return request("/rest/v1/rpc/pingmee_read_personal_tasks_v3","POST",session.token(),
            new JSONObject().put("p_after",after==null?JSONObject.NULL:after).put("p_limit",100),500000);
    }
    public JSONObject writePersonalTask(BackupSession session,String id,long revision,String mutation,String op,JSONObject task)throws Exception{
        return request("/rest/v1/rpc/pingmee_write_personal_task_v3","POST",session.token(),
            new JSONObject().put("p_id",id).put("p_revision",revision).put("p_mutation",mutation)
            .put("p_operation",op).put("p_task",task==null?JSONObject.NULL:task));
    }
    public JSONObject fetchTaskIconCatalog() throws Exception {
        if (!configured()) throw new IOException("Icon catalog unavailable");
        return request("/rest/v1/rpc/pingmee_task_icon_catalog","POST","",new JSONObject(),524288);
    }
    public String iconProjectKey(){return Uri.parse(base).getHost();}
    private JSONObject request(String suffix,String method,String bearer,JSONObject body)throws Exception{
        return request(suffix,method,bearer,body,65536);
    }
    private JSONObject request(String suffix,String method,String bearer,JSONObject body,int maxBytes)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(base+suffix).openConnection();
        try{
            c.setConnectTimeout(7000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);c.setRequestMethod(method);c.setRequestProperty("apikey",key);
            c.setRequestProperty("Accept","application/json");
            if(!bearer.isEmpty())c.setRequestProperty("Authorization","Bearer "+bearer);
            if(body!=null){
                byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
                c.setRequestProperty("Content-Type","application/json");c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            }
            int code=c.getResponseCode();
            if(code<200||code>=300)throw new Rejected(code);
            if(code==204||suffix.startsWith("/auth/v1/logout"))return new JSONObject();
            try(InputStream in=c.getInputStream();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
                byte[] chunk=new byte[2048];int n;
                while((n=in.read(chunk))!=-1){if(buf.size()+n>maxBytes)throw new IOException("Response too large");buf.write(chunk,0,n);}
                return new JSONObject(buf.toString("UTF-8"));
            }
        }finally{c.disconnect();}
    }

    private static String url64(byte[] b){return Base64.encodeToString(b,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);}
    private synchronized SecretKey encryptionKey() throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(KEY_ALIAS))return (SecretKey)ks.getKey(KEY_ALIAS,null);
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    private String encrypt(String value) throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,encryptionKey());
        return url64(c.getIV())+"."+url64(c.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }
    private String read(String field,String fallback) throws Exception{
        String raw=store.getString(field,null);
        if(raw==null)return fallback;
        String[] parts=raw.split("\\.",2);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,encryptionKey(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.URL_SAFE)));
        return new String(c.doFinal(Base64.decode(parts[1],Base64.URL_SAFE)),StandardCharsets.UTF_8);
    }
    private boolean put(String field,String value) throws Exception{return store.edit().putString(field,encrypt(value)).commit();}
}
