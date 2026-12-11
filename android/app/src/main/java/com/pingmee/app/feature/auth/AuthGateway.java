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
    private final Context ws08Application;
    private final SharedPreferences store;
    private final String base,key;
    private boolean exchanging;
    private static final long RECOVERY_TTL=10*60*1000L;
    private final java.util.concurrent.ExecutorService syncWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean profileSyncQueued=new java.util.concurrent.atomic.AtomicBoolean();

    public AuthGateway(Context context){
        ws08Application=context.getApplicationContext();
        this.activity=context instanceof Activity?(Activity)context:null;
        this.store=context.getSharedPreferences("remindai-account",Context.MODE_PRIVATE);
        String b="",k="";
        try(InputStream stream=context.getAssets().open("supabase.properties")){
            Properties p=new Properties();p.load(stream);
            String endpoint=AuthPolicy.projectEndpoint(p.getProperty("url",""),
                com.pingmee.app.BuildConfig.PINGMEE_VOICE_STAGE_URL, com.pingmee.app.BuildConfig.DEBUG);
            String pk=p.getProperty("publishableKey","").trim();
            if(!endpoint.isEmpty()&&pk.matches("sb_publishable_[A-Za-z0-9_-]{16,160}")){b=endpoint;k=pk;}
        }catch(Exception ignored){}
        base=b;key=k;
        synchronized(AuthSessionGate.LOCK){
            if(!AuthPolicy.validOwner(store.getString("profile-binding","")))
                store.edit().putString("profile-binding",AuthSessionGate.newBinding()).commit();
        }
    }

    public JSONObject status(){
        JSONObject result=new JSONObject();
        JSONObject local=new JSONObject();
        String binding=store.getString("profile-binding","");
        try{local=new JSONObject(read("account","{}"));}catch(Exception ignored){}
        if(!AuthSessionGate.matches(binding,store.getString("profile-binding","")))return result;
        try{
            String state=AuthPolicy.sessionState(base,local.optString("project"),local.optString("id"),local.optString("access"),local.optLong("expires"),System.currentTimeMillis());
            boolean signedIn="signed_in".equals(state);
            boolean retained="retained".equals(state)||(!signedIn&&store.contains("account"));
            result.put("configured",!base.isEmpty()).put("signedIn",signedIn).put("reauthRequired",retained).put("email",signedIn?local.optString("email"):"")
                .put("profileBinding",retained?"":binding).put("accountActionBinding",(signedIn||retained)?binding:"");
            if(signedIn){
                try{JSONObject receipt=new JSONObject(read("deletion-receipt-"+local.optString("id"),"{}"));
                    String deletion=AuthPolicy.queueReceiptState(receipt.optString("request_id"),receipt.optString("status"),receipt.optString("requested_at"));
                    if(deletion!=null)result.put("deletionStatus",deletion);
                }catch(Exception ignored){}
            }
        }catch(org.json.JSONException ignored){}
        return result;
    }

    private String profileRecord() throws Exception {
        JSONObject account=new JSONObject(read("account","{}"));
        String id=account.optString("id");
        return !base.isEmpty()&&base.equals(account.optString("project"))&&AuthPolicy.validOwner(id)?"profile-"+id:"profile-guest";
    }
    public synchronized JSONObject profileDetails(JSONObject oldSettings) throws Exception {
        synchronized(AuthSessionGate.LOCK){
        if(status().optBoolean("reauthRequired"))return new JSONObject();
        String key=profileRecord(), raw=read(key,"");
        JSONObject details=!raw.isEmpty()?new JSONObject(raw):new JSONObject();
        return details.put("_binding",store.getString("profile-binding",""));
        }
    }
    public synchronized JSONObject signedInProfileDetails(String owner,String binding) throws Exception {
        synchronized(AuthSessionGate.LOCK){
            if(!status().optBoolean("signedIn")||!localActionCurrent(owner,binding)||!owner.equals(familyOwner()))return new JSONObject();
            return new JSONObject(read(profileRecord(),"{}"));
        }
    }
    public synchronized boolean saveBoundProfileDetails(String owner,String binding,JSONObject profile) throws Exception {
        synchronized(AuthSessionGate.LOCK){
            if(!status().optBoolean("signedIn")||!localActionCurrent(owner,binding)||!owner.equals(familyOwner()))return false;
            return saveProfileDetails(validatedProfile(profile),sessionBinding());
        }
    }
    private static JSONObject validatedProfile(JSONObject input) throws Exception {
        JSONObject clean=new JSONObject();
        for(String key:new String[]{"name","phone","country","region","contactEmail","languageTag"}){
            String value=input.optString(key,"").trim();
            int limit=switch(key){case "contactEmail" -> 320; case "region" -> 80; case "phone","languageTag" -> 32; case "country" -> 2; default -> 60;};
            if(value.length()>limit||value.codePoints().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Invalid profile");
            if("country".equals(key)&&!java.util.Arrays.asList(java.util.Locale.getISOCountries()).contains(value))throw new IllegalArgumentException("Invalid country");
            if("name".equals(key)&&value.isEmpty())throw new IllegalArgumentException("Invalid name");
            if("contactEmail".equals(key)&&!value.isEmpty()&&!AuthPolicy.validEmail(value))throw new IllegalArgumentException("Invalid contact email");
            if("phone".equals(key)&&!value.isEmpty()){
                value=value.replaceAll("[ ()-]","");
                if(!value.matches("^\\+[1-9][0-9]{6,14}$"))throw new IllegalArgumentException("Invalid phone");
            }
            clean.put(key,value);
        }
        return clean;
    }
    public synchronized boolean saveProfileDetails(JSONObject data,String expectedBinding) throws Exception {
        synchronized(AuthSessionGate.LOCK){
        if(status().optBoolean("reauthRequired")||!AuthSessionGate.matches(expectedBinding,store.getString("profile-binding","")))return false;
        String record=profileRecord();
        if(!"profile-guest".equals(record))data.put("_pending",java.util.UUID.randomUUID().toString());
        return put(record,data.toString());
        }
    }
    public void syncProfile(Runnable ready){
        if(!configured()||!profileSyncQueued.compareAndSet(false,true))return;
        try{syncWorker.execute(()->{
            if(!AuthSessionGate.PROFILE_SYNC.compareAndSet(false,true)){profileSyncQueued.set(false);return;}
            boolean changed=false;
            try{
                final String record,token,snapshot,binding;
                synchronized(this){synchronized(AuthSessionGate.LOCK){
                    record=profileRecord();
                    if("profile-guest".equals(record))return;
                    token=assistantAccessToken();
                    if(token.isEmpty()||!record.equals(profileRecord()))return;
                    snapshot=read(record,"{}");binding=sessionBinding();
                }}
                JSONObject local=new JSONObject(snapshot);
                JSONObject remote=request("/rest/v1/rpc/pingmee_mobile_profile_v2","POST",token,new JSONObject());
                if(remote.optLong("sync_revision",-1)<0)return;
                // Only push an explicit edit; never overwrite cloud profile during initial hydration.
                boolean seed=local.optBoolean("_signup_seed")&&remote.optLong("sync_revision",0)==0;
                if(local.has("_pending")||seed){
                    String name=local.optString("name").trim(),country=local.optString("country").trim().toUpperCase(java.util.Locale.ROOT);
                    String phone=local.optString("phone").trim().replaceAll("[ ()-]","");
                    boolean validPhone=phone.matches("^\\+[1-9][0-9]{6,14}$");
                    boolean validCountry=java.util.Arrays.asList(java.util.Locale.getISOCountries()).contains(country);
                    if(name.length()>60||name.codePoints().anyMatch(Character::isISOControl))return;
                    JSONObject body=new JSONObject().put("display_name",name).put("country_code",validCountry?country:JSONObject.NULL);
                    if(phone.isEmpty()||validPhone)body.put("contact_phone_e164",validPhone?phone:JSONObject.NULL);
                    synchronized(this){synchronized(AuthSessionGate.LOCK){
                        if(!AuthSessionGate.matches(binding,sessionBinding())||!record.equals(profileRecord())||!snapshot.equals(read(record,"{}")))return;
                    }}
                    // The captured bearer is for the original account, never for a replacement account.
                    remote=request("/rest/v1/rpc/pingmee_mobile_profile_v2","POST",token,new JSONObject().put("p_profile",body));
                }
                if(remote==null||remote.optLong("sync_revision",-1)<0)return;
                JSONObject result=new JSONObject().put("name",remote.optString("display_name",""))
                    .put("country",remote.isNull("country_code")?"":remote.optString("country_code",""))
                    .put("phone",remote.isNull("contact_phone_e164")?"":remote.optString("contact_phone_e164",""))
                    .put("_revision",remote.optLong("sync_revision"));
                for(String key:new String[]{"region","contactEmail","languageTag"})if(local.has(key))result.put(key,local.optString(key));
                String oldPhone=local.optString("phone");
                if(!oldPhone.isEmpty()&&!oldPhone.replaceAll("[ ()-]","").matches("^\\+[1-9][0-9]{6,14}$")&&result.optString("phone").isEmpty()){
                    result.put("phone",oldPhone).put("_localPhone",true);
                }
                synchronized(this){synchronized(AuthSessionGate.LOCK){
                    if(!AuthSessionGate.matches(binding,sessionBinding())||!record.equals(profileRecord())||!snapshot.equals(read(record,"{}"))||snapshot.equals(result.toString()))return;
                    changed=put(record,result.toString());
                }}
            }catch(Exception ignored){}finally{AuthSessionGate.PROFILE_SYNC.set(false);profileSyncQueued.set(false);}
            if(changed&&ready!=null)ready.run();
        });}catch(java.util.concurrent.RejectedExecutionException ignored){profileSyncQueued.set(false);}
    }
    public void close(){syncWorker.shutdownNow();}
    /** A retained, valid offline session keeps its owner; a revoked/undecipherable account is not guest. */
    public synchronized String utilityOwner(){
        synchronized(AuthSessionGate.LOCK){
            if(!store.contains("account"))return "guest";
            try{JSONObject row=new JSONObject(read("account","{}"));String owner=row.optString("id");
                return !base.isEmpty()&&base.equals(row.optString("project"))&&canonicalTaskUuid(owner)&&!row.optString("access").isEmpty()&&!row.optString("refresh").isEmpty()?owner:"";
            }catch(Exception unavailable){return "";}
        }
    }
    /** Separate local guard; guest credentials are never read by Supabase auth/sync paths. */
    public synchronized String liveSpeakOwner(){
        synchronized(AuthSessionGate.LOCK){
            if(!store.contains("account"))return "guest";
            String owner=familyOwner();
            return !owner.isEmpty()&&owner.equals(utilityOwner())&&status().optBoolean("signedIn",false)?owner:"";
        }
    }
    public synchronized boolean liveSpeakCurrent(String owner,String binding){
        return owner!=null&&!owner.isEmpty()&&owner.equals(liveSpeakOwner())&&binding!=null&&binding.equals(sessionBinding());
    }
    private String guestSpeakKey(String suffix){return "guest-speak-v1:"+base+":"+suffix;}
    public synchronized String guestSpeakInstallation(String binding)throws Exception{
        synchronized(AuthSessionGate.LOCK){
            if(!liveSpeakCurrent("guest",binding))throw new IOException("Guest Speak scope changed");
            String key=guestSpeakKey("installation");
            String id=read(key,"");
            if(canonicalTaskUuid(id))return id;
            id=java.util.UUID.randomUUID().toString();
            if(!put(key,id))throw new IOException("Guest identity not saved");
            return id;
        }
    }
    public synchronized String guestSpeakToken(String binding)throws Exception{
        synchronized(AuthSessionGate.LOCK){
            if(!liveSpeakCurrent("guest",binding))throw new IOException("Guest Speak scope changed");
            return new JSONObject(read(guestSpeakKey("credential"),"{}")).optString("token");
        }
    }
    public synchronized boolean saveGuestSpeakCredential(String binding,String id,String token)throws Exception{
        synchronized(AuthSessionGate.LOCK){
            if(!liveSpeakCurrent("guest",binding))return false;
            String key=guestSpeakKey("credential");
            String prior=new JSONObject(read(key,"{}")).optString("id");
            // Never replay locally recorded reservations against a different server identity.
            return (prior.isEmpty()||prior.equals(id))&&put(key,new JSONObject().put("id",id).put("token",token).toString());
        }
    }
    public interface GuestSpeakAttestation { String token(String installationId) throws IOException; }
    private volatile GuestSpeakAttestation guestIntegrity;
    public void setGuestSpeakAttestation(GuestSpeakAttestation provider){guestIntegrity=provider;}
    public String guestSpeakAttestation(String installationId)throws IOException{
        GuestSpeakAttestation provider=guestIntegrity;
        return provider==null?"":provider.token(installationId);
    }

    // Cloud contracts are enabled; requests still require a validated project and account.
    public static final boolean STAGED_CLOUD_ENABLED=true;
    private boolean utilityRetryRunning;
    private boolean utilityRetryRequested;
    private String utilityEpochKey(String owner){return "utility_epoch_v3-"+owner;}
    // Caller holds AuthSessionGate.LOCK; queue and epoch are one durable commit.
    private boolean putUtilityQueue(String owner,String record,JSONObject queue)throws Exception{
        return store.edit().putString(record,encrypt(queue.toString())).putString(utilityEpochKey(owner),java.util.UUID.randomUUID().toString()).commit();
    }
    public synchronized String utilitySessionLeaseV3(){
        synchronized(AuthSessionGate.LOCK){
            String owner=utilityOwner(),binding=sessionBinding();
            return owner.isEmpty()||!AuthPolicy.validOwner(binding)?"":owner+":"+binding;
        }
    }
    public synchronized boolean localActionCurrent(String owner,String binding){
        synchronized(AuthSessionGate.LOCK){return owner!=null&&!owner.isEmpty()&&owner.equals(utilityOwner())&&binding!=null&&!binding.isEmpty()&&binding.equals(utilitySessionLeaseV3());}
    }
    private static String utilityArchiveKey(String owner){return "native-utility-handoff-v1-"+owner;}
    private synchronized String nativeUtilityHandoff(String owner,String lease)throws IOException{
        synchronized(AuthSessionGate.LOCK){
            if(!localActionCurrent(owner,lease))throw new IOException("utility account");
            try {
                String key=utilityArchiveKey(owner);
                if(store.getBoolean(key+"-blocked",false))throw new IOException("utility archive incomplete");
                String raw=read(key,"");
                if(!raw.isEmpty())UtilityHandoff.checked(raw);
                return raw;
            }catch(Exception invalid){throw new IOException("utility archive",invalid);}
        }
    }
    private String currentTodos(String owner,String lease)throws Exception{
        requireUtilityAccount(owner,lease);
        String key="native-todos-v1-"+owner;
        String raw;
        if(store.contains(key))raw=read(key,"");
        else{
            String archive=nativeUtilityHandoff(owner,lease);
            raw=archive.isEmpty()?"[]":UtilityHandoff.checked(archive).getJSONObject("values").optString(UtilityHandoff.TODOS,"[]");
        }
        UtilityHandoff.todos(raw);
        return raw;
    }
    /** Owner-scoped compare-and-set; missing archive is an empty new list, not an error. */
    public synchronized boolean writeNativeTodos(String owner,String lease,String expected,String next){
        synchronized(AuthSessionGate.LOCK){
            if(expected==null||next==null||next.length()>UtilityHandoff.MAX_BYTES)return false;
            try{
                if(!currentTodos(owner,lease).equals(expected))return false;
                NativeUtilityRecords.bounded(next,UtilityHandoff.MAX_BYTES);
                UtilityHandoff.todos(next);
                return store.edit().putString("native-todos-v1-"+owner,encrypt(next)).commit();
            }catch(Exception invalid){return false;}
        }
    }
    public synchronized String readNativeTodos(String owner,String lease)throws IOException{
        synchronized(AuthSessionGate.LOCK){
            try{return currentTodos(owner,lease);}
            catch(Exception invalid){throw new IOException("utility to-dos",invalid);}
        }
    }
    private static String nativeUtilityKey(String owner,String kind){return "native-utility-v1-"+kind+"-"+owner;}
    private void requireUtilityAccount(String owner,String lease){
        if(!NativeUtilityRecords.allowsAccount(owner,lease,this::localActionCurrent))
            throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.ACCOUNT);
    }
    /** Import only a complete encrypted archive from the current verified owner, once. */
    public synchronized String readNativeUtility(String owner,String lease,String kind){
        synchronized(AuthSessionGate.LOCK){
            requireUtilityAccount(owner,lease);
            NativeUtilityRecords.key(kind);
            try{
                String key=nativeUtilityKey(owner,kind);
                if(store.contains(key)){
                    String raw=read(key,"");
                    NativeUtilityRecords.validate(kind,raw,false);
                    return raw;
                }
                final String archive;
                try{archive=nativeUtilityHandoff(owner,lease);}
                catch(IOException e){throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.HANDOFF,e);}
                String outbox="utility-v2-"+owner;
                JSONObject queue=new JSONObject(read(outbox,"{}"));
                String raw=archive.isEmpty()?NativeUtilityRecords.empty(kind):NativeUtilityRecords.importRows(kind,owner,archive,queue);
                NativeUtilityRecords.validate(kind,raw,false);
                android.content.SharedPreferences.Editor edit=store.edit().putString(key,encrypt(raw));
                if(NativeUtilityRecords.cloud(kind)&&queue.length()>0){
                    edit.putString(outbox,encrypt(queue.toString()))
                        .putString(utilityEpochKey(owner),java.util.UUID.randomUUID().toString());
                }
                if(!edit.commit())throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.STORAGE);
                if(NativeUtilityRecords.cloud(kind)&&queue.length()>0)retryUtilityV2();
                return raw;
            }catch(NativeUtilityRecords.Access e){throw e;}
             catch(org.json.JSONException|IllegalArgumentException e){throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.INVALID,e);}
             catch(Exception e){throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.STORAGE,e);}
        }
    }
    /** Persist native rows and new pickup-ready outbox entry in one encrypted commit. */
    public synchronized void writeNativeUtility(String owner,String lease,String kind,String expected,String next,String op,JSONObject data){
        synchronized(AuthSessionGate.LOCK){
            requireUtilityAccount(owner,lease);
            NativeUtilityRecords.key(kind);
            try{
                String key=nativeUtilityKey(owner,kind);
                if(!store.contains(key)||!read(key,"").equals(expected))
                    throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.CONFLICT);
                NativeUtilityRecords.validate(kind,next,false);
                android.content.SharedPreferences.Editor edit=store.edit().putString(key,encrypt(next));
                if(op!=null||data!=null){
                    if(op==null||data==null)throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.INVALID);
                    NativeUtilityRecords.checkOperation(kind,op,data);
                    String outbox="utility-v2-"+owner;
                    JSONObject queue=new JSONObject(read(outbox,"{}"));
                    NativeUtilityRecords.add(queue,op,data);
                    edit.putString(outbox,encrypt(queue.toString()))
                        .putString(utilityEpochKey(owner),java.util.UUID.randomUUID().toString());
                }
                if(!edit.commit())throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.STORAGE);
                if(data!=null)retryUtilityV2();
            }catch(NativeUtilityRecords.Access e){throw e;}
             catch(org.json.JSONException|IllegalArgumentException e){throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.INVALID,e);}
             catch(Exception e){throw new NativeUtilityRecords.Access(NativeUtilityRecords.Failure.STORAGE,e);}
        }
    }

    private static String utilityRowKey(String operation,JSONObject data){
        return (operation.endsWith("note")?"note:":"expense:")+data.optString("id");
    }

    public synchronized int pendingUtilityCount(String owner){
        synchronized(AuthSessionGate.LOCK){
            if(owner==null||!owner.equals(utilityOwner())||owner.isEmpty()||"guest".equals(owner))return -1;
            try{return new JSONObject(read("utility-v2-"+owner,"{}")).length();}catch(Exception ignored){return -1;}
        }
    }
    public synchronized String utilityQueueStatusV3(String owner){
        synchronized(AuthSessionGate.LOCK){
            if(pendingUtilityCount(owner)<0)return "unavailable";
            if(!STAGED_CLOUD_ENABLED)return "held";
            try{JSONObject q=new JSONObject(read("utility-v2-"+owner,"{}"));
                if(q.length()==0)return "empty";
                for(java.util.Iterator<String> k=q.keys();k.hasNext();)if(q.getJSONObject(k.next()).optInt("failures")>0)return "retrying";
                return "pending";
            }catch(Exception e){return "unavailable";}
        }
    }
    public synchronized String utilitySnapshotEpochV2(String owner) {
        if(!STAGED_CLOUD_ENABLED)return "";
        synchronized(AuthSessionGate.LOCK){
            try {
                FamilySession session = familySession(false);
                if(session==null||!session.owner().equals(owner)||pendingUtilityCount(owner)!=0)return "";
                String stamp=utilitySessionLeaseV3();
                return stamp.isEmpty()?"":stamp+":"+store.getString(utilityEpochKey(owner),"initial");
            } catch (Exception ignored) {return "";}
        }
    }
    private static boolean isUtilityMutationAcknowledged(String owner,String recordId,String operation,String mutation,JSONObject response){
        return UtilityReceiptGuard.matches(owner,recordId,operation,mutation,response.opt("ok"),response.opt("receipt_version"),response.opt("owner"),response.opt("record_id"),response.opt("operation"),response.opt("mutation_id"));
    }

    /** Native, owner-bound utility pagination. An unavailable page must never be treated as empty. */
    public JSONObject readUtilityV2(String owner, String kind, String after) throws Exception {
        if(!STAGED_CLOUD_ENABLED)throw new IOException("Cloud restore awaiting backend acceptance");
        final String lease=utilitySessionLeaseV3();
        if(!localActionCurrent(owner,lease))throw new IOException("Account changed");
        if (!"expense".equals(kind) && !"note".equals(kind)) {
            throw new IllegalArgumentException("Invalid utility kind");
        }
        if (after != null && !canonicalTaskUuid(after)) {
            throw new IllegalArgumentException("Invalid utility cursor");
        }
        FamilySession session = familySession(false);
        if (session == null || !session.owner().equals(owner)) {
            throw new IOException("Utility sync session changed");
        }
        JSONObject page = request("/rest/v1/rpc/pingmee_read_mobile_utilities_v3", "POST",
            session.token(), new JSONObject().put("p_kind", kind)
                .put("p_after", after == null ? JSONObject.NULL : after).put("p_limit", 100), 1_100_000);
        if (!session.equals(familySession(false))||!localActionCurrent(owner,lease)) {
            throw new IOException("Utility sync session changed");
        }
        validateUtilityPage(page, after);
        return page;
    }

    private static void validateUtilityPage(JSONObject page, String after) throws Exception {
        org.json.JSONArray rows = page.getJSONArray("rows");
        Object cursor = page.get("next_cursor");
        if(!page.getString("snapshot_token").matches("[0-9a-f]{64}")
            || !(page.get("complete") instanceof Boolean)
            || page.getBoolean("complete") != (cursor == JSONObject.NULL))throw new IOException("Invalid utility snapshot");
        if (rows.length() > 100) {
            throw new IOException("Invalid utility page size");
        }
        String previous = after;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String id = row.getString("id");
            if (!canonicalTaskUuid(id) || (previous != null && id.compareTo(previous) <= 0)
                || !(row.get("deleted") instanceof Boolean) || row.getString("updated_at").isEmpty()) {
                throw new IOException("Invalid utility row");
            }
            previous = id;
        }
        if (cursor != JSONObject.NULL && (rows.length() == 0 || !cursor.equals(previous))) {
            throw new IOException("Invalid utility next cursor");
        }
    }

    private synchronized void delayUtilityRow(String owner,String lease,String record,String rowKey,JSONObject row){
        synchronized(AuthSessionGate.LOCK){
        if(!owner.equals(utilityOwner())||!lease.equals(utilitySessionLeaseV3()))return;
        try{JSONObject queue=new JSONObject(read(record,"{}")),latest=queue.optJSONObject(rowKey);
            if(latest!=null&&row.optString("nonce").equals(latest.optString("nonce"))){
                int failures=Math.min(10,Math.max(0,latest.optInt("failures"))+1);
                long delay=Math.min(600000L,5000L*(1L<<failures));
                latest.put("failures",failures).put("retryAfter",System.currentTimeMillis()+delay);putUtilityQueue(owner,record,queue);
            }
        }catch(Exception ignored){}
        }
    }
    public synchronized void retryUtilityV2(){
        if(!STAGED_CLOUD_ENABLED)return;
        final String owner=utilityOwner();
        if(owner.isEmpty()||"guest".equals(owner))return;
        if(utilityRetryRunning){utilityRetryRequested=true;return;}
        utilityRetryRunning=true;
        try{syncWorker.execute(()->{
            try{
                String record="utility-v2-"+owner;
                JSONObject snapshot;
                FamilySession session=familySession(true);
                final String lease;
                synchronized(this){synchronized(AuthSessionGate.LOCK){
                    if(session==null||!owner.equals(session.owner())||!owner.equals(utilityOwner())||!session.equals(familySession(false)))return;
                    lease=utilitySessionLeaseV3();if(lease.isEmpty())return;
                    snapshot=new JSONObject(read(record,"{}"));
                }}
                if(snapshot.length()==0)return;
                java.util.List<String> entries=new java.util.ArrayList<>();
                snapshot.keys().forEachRemaining(entries::add);
                entries.sort(java.util.Comparator.comparingLong(key->snapshot.optJSONObject(key).optLong("sequence")));
                java.util.Set<String> blockedRows=new java.util.HashSet<>();
                int attempts=0;
                for(String entryKey:entries){
                    if(!session.equals(familySession(false))||!lease.equals(utilitySessionLeaseV3()))return;
                    if(attempts==8){retryUtilityV2();return;}
                    JSONObject row=snapshot.getJSONObject(entryKey);
                    String op=row.getString("op");JSONObject data=row.getJSONObject("data");
                    String rowKey=utilityRowKey(op,data);
                    if(blockedRows.contains(rowKey))continue;
                    if(row.optLong("retryAfter")>System.currentTimeMillis()){blockedRows.add(rowKey);continue;}
                    JSONObject result;attempts++;
                    if(!data.has("mutation_id")&&canonicalTaskUuid(row.optString("nonce")))
                        data.put("mutation_id",row.getString("nonce"));
                    try{result=request("/rest/v1/rpc/pingmee_mobile_utility_mutation_v3","POST",session.token(),new JSONObject().put("p_op",op).put("p_data",data));}
                    catch(Rejected e){
                        if(e.code==401||e.code==403||e.code==429||e.code>=500){delayUtilityRow(owner,lease,record,entryKey,row);return;}
                        delayUtilityRow(owner,lease,record,entryKey,row);blockedRows.add(rowKey);continue;
                    }
                    catch(IOException e){delayUtilityRow(owner,lease,record,entryKey,row);return;}
                    if(isUtilityMutationAcknowledged(owner,data.getString("id"),op,row.getString("nonce"),result)){
                        synchronized(this){synchronized(AuthSessionGate.LOCK){
                            if(!owner.equals(utilityOwner())||!lease.equals(utilitySessionLeaseV3()))return;
                            JSONObject queue=new JSONObject(read(record,"{}")),latest=queue.optJSONObject(entryKey);
                            if(latest!=null&&row.optString("nonce").equals(latest.optString("nonce"))){
                                queue.remove(entryKey);
                                if(!putUtilityQueue(owner,record,queue))return;
                            }
                        }}
                    }else{
                        delayUtilityRow(owner,lease,record,entryKey,row);blockedRows.add(rowKey);
                    }
                }
            }catch(Exception ignored){}finally{finishUtilityRetry();}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){utilityRetryRunning=false;}
    }
    private synchronized void finishUtilityRetry(){
        utilityRetryRunning=false;
        if(utilityRetryRequested){
            utilityRetryRequested=false;
            retryUtilityV2();
        }
    }
    public boolean configured(){return !base.isEmpty();}
    public String assistantEndpoint(){return base+"/functions/v1/reminder-assistant-account";}
    public String projectEndpoint(){return base;}
    public String publishableKey(){return key;}
    public synchronized String assistantAccessToken() throws Exception{
        synchronized(AuthSessionGate.LOCK){
        if(!configured())return "";
        refreshIfNeeded();
        JSONObject session=new JSONObject(read("account","{}"));
        if(!"signed_in".equals(AuthPolicy.sessionState(base,session.optString("project"),session.optString("id"),session.optString("access"),session.optLong("expires"),System.currentTimeMillis())))return "";
        return session.optString("access");
        }
    }
    /** Native-only family access. Background refresh never rotates a refresh token. */
    public record FamilySession(String owner, String token) {}
    public synchronized String familyOwner() {
        try {
            JSONObject a=new JSONObject(read("account","{}"));
            String owner=a.optString("id");
            return !base.isEmpty()&&base.equals(a.optString("project"))&&owner.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")?owner:"";
        }catch(Exception ignored){return "";}
    }
    public synchronized FamilySession familySession(boolean refresh) throws Exception {
        synchronized(AuthSessionGate.LOCK){
        if(!configured())return null;
        if(refresh)refreshIfNeeded();
        JSONObject a=new JSONObject(read("account","{}"));
        String owner=a.optString("id"), token=a.optString("access");
        if(!base.equals(a.optString("project"))||!owner.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")||a.optLong("expires")<=System.currentTimeMillis()
            ||!token.matches("[A-Za-z0-9._~-]{20,12000}"))return null;
        return new FamilySession(owner,token);
        }
    }
    /** WS02: serialize background refresh with WS03 login/logout and WS01 session persistence. */
    public synchronized FamilySession familyBackgroundSession(String owner,String binding) throws Exception {
        synchronized(AuthSessionGate.LOCK){
            if(!AuthSessionGate.matches(binding,sessionBinding())||!AuthPolicy.validOwner(owner)||!owner.equals(familyOwner()))return null;
            FamilySession result=familySession(true);
            return result!=null&&owner.equals(result.owner())&&AuthSessionGate.matches(binding,sessionBinding())?result:null;
        }
    }
    /** Native-only, account-bound device registration. No raw token is exposed through the web bridge. */
    public void familyDevice(String owner,String registration,String token,boolean enable) throws Exception{
        familyDevice(owner,sessionBinding(),registration,token,enable);
    }
    public void familyDevice(String owner,String binding,String registration,String token,boolean enable) throws Exception{
        if(!STAGED_CLOUD_ENABLED)throw new IOException("Family backend awaiting acceptance");
        final FamilySession session;
        synchronized(this){synchronized(AuthSessionGate.LOCK){
            if(!AuthSessionGate.matches(binding,sessionBinding())||!owner.equals(familyOwner()))throw new IOException("Family device unavailable");
            session=familySession(false);
            if(session==null||!session.owner().equals(owner)||registration==null||!registration.matches("[0-9a-f-]{36}"))throw new IOException("Family device unavailable");
        }}
        if(enable&&(token==null||!token.matches("[A-Za-z0-9_:.-]{24,4096}")))throw new IOException("Invalid registration");
        JSONObject body=new JSONObject().put("installation_id",registration);
        if(enable)body.put("fcm_token",token);
        // The deployed RPCs return void (HTTP 204, or JSON null). A successful HTTP response is the acknowledgment.
        request(enable?"/rest/v1/rpc/pingmee_register_push_device":"/rest/v1/rpc/pingmee_unregister_push_device","POST",session.token(),body);
        if(!AuthSessionGate.matches(binding,sessionBinding())||!owner.equals(familyOwner()))throw new IOException("Account changed");
    }
    public boolean googleEnabled() throws Exception{
        JSONObject external=request("/auth/v1/settings","GET","",null).optJSONObject("external");
        return external!=null&&external.optBoolean("google",false);
    }

    public synchronized String email(boolean create,String email,String password) throws Exception{
        return email(create,email,password,null);
    }
    public synchronized String email(boolean create,String email,String password,JSONObject profile) throws Exception{
        synchronized(AuthSessionGate.LOCK){
        if(!configured()||!AuthPolicy.validEmail(email)||!AuthPolicy.validPassword(create,password))
            throw new IllegalArgumentException("Invalid credentials");
        if(store.contains("account"))throw new IOException("Sign out before changing accounts");
        if(!store.edit().remove("pending").remove("recovery").commit())throw new IOException("Could not clear previous sign-in");
        JSONObject body=new JSONObject().put("email",email).put("password",password);
        if(create&&profile!=null){
            JSONObject clean=validatedProfile(profile);
            body.put("data",new JSONObject().put("full_name",clean.optString("name"))
                .put("phone",clean.optString("phone")).put("country",clean.optString("country"))
                .put("pingmee_language",clean.optString("languageTag")).put("pingmee_new_profile",true));
        }
        JSONObject result=request(create?"/auth/v1/signup":"/auth/v1/token?grant_type=password","POST","",body);
        if(create&&result.optString("access_token").isEmpty())return "check_email";
        saveSession(result,"",true,email);
        return "signed_in";
        }
    }

    public synchronized void verifySignupCode(String email,String code) throws Exception{
        synchronized(AuthSessionGate.LOCK){
        if(!configured()||!AuthPolicy.validEmail(email)||!AuthPolicy.validOtp(code))
            throw new IllegalArgumentException("Invalid verification input");
        if(store.contains("account"))throw new IOException("Sign out before changing accounts");
        if(!store.edit().remove("pending").remove("recovery").commit())throw new IOException("Could not clear previous sign-in");
        JSONObject body=new JSONObject().put("type","email").put("email",email).put("token",code);
        saveSession(request("/auth/v1/verify","POST","",body),"",true,email);
        }
    }

    public synchronized void resendSignupCode(String email) throws Exception{
        synchronized(AuthSessionGate.LOCK){
        if(!configured()||!AuthPolicy.validEmail(email)||store.contains("account"))throw new IllegalArgumentException("Invalid verification email");
        request("/auth/v1/resend","POST","",new JSONObject().put("type","signup").put("email",email));
        }
    }

    public synchronized void forgotPassword(String email) throws Exception{
        synchronized(AuthSessionGate.LOCK){
        if(!AuthPolicy.PRODUCTION_PROJECT.equals(base)||!AuthPolicy.validEmail(email)||store.contains("account")||exchanging)throw new IllegalArgumentException("Recovery unavailable");
        String verifier=newVerifier();
        JSONObject pending=new JSONObject().put("project",base).put("purpose","recovery").put("email",email)
            .put("verifier",verifier).put("at",System.currentTimeMillis());
        if(!store.edit().remove("recovery").putString("pending",encrypt(pending.toString())).commit())throw new IOException("Could not store recovery request");
        String redirect=URLEncoder.encode(REDIRECT,"UTF-8");
        try{request("/auth/v1/recover?redirect_to="+redirect,"POST","",new JSONObject().put("email",email)
            .put("code_challenge",pkceChallenge(verifier)).put("code_challenge_method","s256"));}
        catch(Exception e){store.edit().remove("pending").commit();throw e;}
        }
    }
    private static String newVerifier(){byte[] random=new byte[32];new SecureRandom().nextBytes(random);return url64(random);}
    public synchronized boolean recoveryReady(){
        synchronized(AuthSessionGate.LOCK){
        try{JSONObject r=new JSONObject(read("recovery","{}"));long age=System.currentTimeMillis()-r.optLong("at");
            return !store.contains("account")&&base.equals(r.optString("project"))&&AuthPolicy.validOwner(r.optString("binding"))&&AuthPolicy.validOwner(r.optString("owner"))&&age>=0&&age<=RECOVERY_TTL&&r.optLong("expires")>System.currentTimeMillis();}
        catch(Exception e){return false;}
        }
    }
    public synchronized String recoveryBinding(){
        synchronized(AuthSessionGate.LOCK){
            if(!recoveryReady())return "";
            try{return new JSONObject(read("recovery","{}")).optString("binding");}catch(Exception ignored){return "";}
        }
    }
    public synchronized void cancelRecovery(String expectedBinding){
        final String token;
        synchronized(AuthSessionGate.LOCK){
            if(!AuthSessionGate.matches(expectedBinding,recoveryBinding()))return;
            try{
                JSONObject r=new JSONObject(read("recovery","{}"));
                token=r.optString("access");
                if(!store.edit().remove("recovery").commit())return;
            }catch(Exception ignored){return;}
        }
        // Best effort: revoke just the cancelled recovery session, not other devices.
        // Captured bearer belongs to the cancelled recovery; never read the next user's token.
        if(!token.matches("[A-Za-z0-9._~-]{20,12000}"))return;
        try{syncWorker.execute(()->{try{request("/auth/v1/logout?scope=local","POST",token,null);}catch(Exception ignored){}});}
        catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    public synchronized boolean resetPassword(String password,String expectedBinding)throws Exception{
        synchronized(AuthSessionGate.LOCK){
        if(!recoveryReady()||!AuthSessionGate.matches(expectedBinding,recoveryBinding())||!AuthPolicy.validPassword(true,password))throw new IOException("Recovery expired or password invalid");
        JSONObject r=new JSONObject(read("recovery","{}"));String token=r.getString("access");
        JSONObject updated=request("/auth/v1/user","PUT",token,new JSONObject().put("password",password));
        if(!r.optString("owner").equals(updated.optString("id")))throw new IOException("Password update could not be verified");
        // Never promote recovery tokens into ordinary app sessions.
        if(!store.edit().remove("recovery").commit())throw new IOException("Password changed; could not clear recovery state");
        try{request("/auth/v1/logout?scope=global","POST",token,null);return true;}catch(Exception ignored){return false;}
        }
    }

    public synchronized boolean refreshIfNeeded() throws Exception{
        synchronized(AuthSessionGate.LOCK){
        if(!configured())return false;
        String expected=store.getString("account",null);
        JSONObject previous=new JSONObject(read("account","{}"));
        if(expected==null||!expected.equals(store.getString("account",null)))return false;
        if(!base.equals(previous.optString("project"))||!AuthPolicy.validOwner(previous.optString("id"))||previous.optLong("expires")>System.currentTimeMillis()+120_000)return false;
        String refresh=previous.optString("refresh");
        if(!refresh.matches("[A-Za-z0-9._~-]{8,1200}")){
            if(previous.has("access")||previous.has("refresh"))invalidateRetainedSession(previous);
            return false;
        }
        try{
            JSONObject next=request("/auth/v1/token?grant_type=refresh_token","POST","",new JSONObject().put("refresh_token",refresh));
            saveSession(next,previous.optString("id"),false,"");
            return true;
        }catch(Rejected e){
            if(AuthPolicy.terminalRefreshFailure(e.code))invalidateRetainedSession(previous);
            throw e;
        }
        }
    }

    // Keep the owner marker until explicit sign-out invokes the existing account cleanup hooks.
    // The expired/revoked account cannot access cloud APIs and must not become another user's guest data.
    private void invalidateRetainedSession(JSONObject previous)throws Exception{
        previous.remove("access");previous.remove("refresh");previous.put("expires",0);
        if(!store.edit().putString("account",encrypt(previous.toString())).putString("profile-binding",AuthSessionGate.newBinding()).putString("departure-cleanup-boundary",DepartureCleanupPolicy.generation(System.currentTimeMillis())).remove("pending").remove("recovery").commit())
            throw new IOException("Could not invalidate session");
        AccountDeparture.enqueue(ws08Application);
        com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(ws08Application);
    }
    private synchronized void saveSession(JSONObject session) throws Exception{saveSession(session,"",true,"");}
    private synchronized void saveSession(JSONObject session,String expectedOwner,boolean clearPending,String expectedEmail) throws Exception{
        String token=session.optString("access_token"),refresh=session.optString("refresh_token");
        if(!token.matches("[A-Za-z0-9._~-]{20,12000}")||!refresh.matches("[A-Za-z0-9._~-]{8,1200}"))
            throw new IOException("Could not verify account");
        JSONObject user=request("/auth/v1/user","GET",token,null);
        String id=user.optString("id"), email=user.optString("email","");
        if(!AuthPolicy.validOwner(id)||email.length()>320||email.codePoints().anyMatch(Character::isISOControl))
            throw new IOException("Could not verify account");
        if(!expectedEmail.isEmpty()&&!AuthPolicy.matchingEmail(expectedEmail,email))throw new IOException("Account mismatch");
        if(!expectedOwner.isEmpty()&&!expectedOwner.equals(id)){
            JSONObject previous=new JSONObject(read("account","{}"));
            if(expectedOwner.equals(previous.optString("id")))invalidateRetainedSession(previous);
            throw new IOException("Account mismatch");
        }
        long ttl=Math.max(1,Math.min(session.optLong("expires_in",3600),86400));
        JSONObject account=new JSONObject().put("project",base).put("id",id).put("email",email)
            .put("access",token).put("refresh",refresh).put("expires",System.currentTimeMillis()+ttl*1000);
        SharedPreferences.Editor edit=store.edit().putString("account",encrypt(account.toString()));
        if(clearPending)edit.putString("departure-cleanup-boundary",DepartureCleanupPolicy.generation(System.currentTimeMillis())).remove("pending").remove("recovery").putString("profile-binding",AuthSessionGate.newBinding()).putString("utility_guest_epoch",java.util.UUID.randomUUID().toString());
        if(!edit.commit())
            throw new IOException("Could not save account");
        if(clearPending){AccountDeparture.enqueue(ws08Application);com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(ws08Application);}
        try{
            JSONObject meta=user.optJSONObject("user_metadata");
            if(meta!=null){
                String pKey="profile-"+id;
                String raw=read(pKey,"");
                JSONObject profile=raw.isEmpty()?new JSONObject():new JSONObject(raw);
                if(profile.has("_revision")||profile.has("_pending")||profile.optBoolean("_signup_seed"))return;
                boolean changed=false;
                String mName=meta.optString("full_name",meta.optString("name","")).trim();
                String mPhone=meta.optString("phone","").trim();
                String mCountry=meta.optString("country","").trim();
                if(!mName.isEmpty()&&profile.optString("name","").trim().isEmpty()){profile.put("name",mName);changed=true;}
                if(!mPhone.isEmpty()&&profile.optString("phone","").trim().isEmpty()){profile.put("phone",mPhone);changed=true;}
                if(!mCountry.isEmpty()&&profile.optString("country","").trim().isEmpty()){profile.put("country",mCountry);changed=true;}
                String locale=meta.optString("pingmee_language","").trim();
                if(!locale.isEmpty()&&locale.length()<=32&&profile.optString("languageTag").isEmpty()){profile.put("languageTag",locale);changed=true;}
                if(changed){
                    if(meta.optBoolean("pingmee_new_profile"))profile.put("_signup_seed",true);
                    put(pKey,profile.toString());
                }
            }
        }catch(Exception ignored){}
    }

    public synchronized void start() throws Exception{
        synchronized(AuthSessionGate.LOCK){
        // The staging applicationId is isolated; do not dispatch the production OAuth callback from it.
        if(activity==null||!AuthPolicy.PRODUCTION_PROJECT.equals(base)||exchanging||store.contains("account"))throw new IOException("Sign-in not available");
        String verifier=newVerifier();
        String challenge=pkceChallenge(verifier);
        JSONObject pending=new JSONObject().put("project",base).put("purpose","google").put("verifier",verifier).put("at",System.currentTimeMillis());
        if(!store.edit().remove("recovery").putString("pending",encrypt(pending.toString())).commit())throw new IOException("Could not store sign-in request");
        Uri url=Uri.parse(base+"/auth/v1/authorize").buildUpon().appendQueryParameter("provider","google").appendQueryParameter("prompt","select_account")
            .appendQueryParameter("redirect_to",REDIRECT).appendQueryParameter("code_challenge",challenge)
            .appendQueryParameter("code_challenge_method","s256").build();
        try{activity.startActivity(new Intent(Intent.ACTION_VIEW,url).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(RuntimeException e){store.edit().remove("pending").commit();throw e;}
        }
    }

    public boolean accepts(Intent intent){
        if(!AuthPolicy.PRODUCTION_PROJECT.equals(base)||intent==null||!Intent.ACTION_VIEW.equals(intent.getAction()))return false;
        Uri u=intent.getData();
        return u!=null&&callbackUri(u.toString());
    }

    public static boolean callbackUri(String value){return AuthPolicy.callbackUri(value);}

    public static String pkceChallenge(String verifier) throws NoSuchAlgorithmException {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    }

    public synchronized String finish(Intent intent) throws Exception{
        synchronized(AuthSessionGate.LOCK){
        if(!accepts(intent)||base.isEmpty()||exchanging||store.contains("account"))throw new IOException("Unexpected callback");
        Uri u=intent.getData();String code=u.getQueryParameter("code");
        JSONObject pending=new JSONObject(read("pending","{}"));
        String purpose=pending.optString("purpose"),verifier=pending.optString("verifier");
        if(!AuthPolicy.pendingValid(base,pending.optString("project"),purpose,verifier,pending.optLong("at"),System.currentTimeMillis()))throw new IOException("Sign-in request expired");
        // Serialize exchanges across instances. Invalid/stale codes cannot destroy a newer pending request.
        exchanging=true;
        try{
            JSONObject session=request("/auth/v1/token?grant_type=pkce","POST","",new JSONObject().put("auth_code",code).put("code_verifier",verifier));
            if("recovery".equals(purpose)){
                String token=session.optString("access_token");
                if(!token.matches("[A-Za-z0-9._~-]{20,12000}"))throw new IOException("Invalid recovery token");
                JSONObject user=request("/auth/v1/user","GET",token,null);
                if(!AuthPolicy.validOwner(user.optString("id"))||!AuthPolicy.matchingEmail(pending.optString("email"),user.optString("email")))throw new IOException("Recovery account mismatch");
                long ttl=Math.max(1,Math.min(session.optLong("expires_in",3600),600));
                String record=new JSONObject().put("project",base).put("access",token).put("at",System.currentTimeMillis()).put("expires",System.currentTimeMillis()+ttl*1000).put("owner",user.optString("id")).put("binding",AuthSessionGate.newBinding()).toString();
                if(!store.edit().putString("recovery",encrypt(record)).remove("pending").commit())throw new IOException("Could not save recovery");
                return "recovery";
            }
            saveSession(session);return "signed_in";
        }finally{exchanging=false;}
        }
    }

    public String sessionBinding(){return store.getString("profile-binding","");}
    /** Quick local delivery guard: no networking, keystore reads, or auth worker creation. */
    public static String deliveryBinding(Context context){
        return context.getSharedPreferences("remindai-account",Context.MODE_PRIVATE).getString("profile-binding","");
    }
    public synchronized boolean signOut(){return signOut(sessionBinding());}
    public synchronized boolean signOut(String expectedBinding){
        synchronized(AuthSessionGate.LOCK){
        if(!AuthSessionGate.matches(expectedBinding,sessionBinding()))throw new IllegalStateException("Account changed; sign out again");
        String token;
        synchronized(this){
            token="";
            try{JSONObject saved=new JSONObject(read("account","{}"));
                if(base.equals(saved.optString("project"))&&AuthPolicy.validOwner(saved.optString("id"))){
                    if(saved.optLong("expires")<=System.currentTimeMillis()&&saved.has("refresh")){
                        try{refreshIfNeeded();}catch(Exception ignored){}
                        JSONObject after=new JSONObject(read("account","{}"));
                        if(saved.optString("id").equals(after.optString("id"))&&base.equals(after.optString("project")))saved=after;
                    }
                    token=saved.optString("access");
                }
            }catch(Exception ignored){}
            if(!store.edit().remove("account").remove("pending").remove("recovery").putString("profile-binding",AuthSessionGate.newBinding()).putString("utility_guest_epoch",java.util.UUID.randomUUID().toString()).putString("departure-cleanup-boundary",DepartureCleanupPolicy.generation(System.currentTimeMillis())).commit())throw new IllegalStateException("Could not clear account");
            // Keep encrypted owner-scoped records and outboxes for resuming sync on the same account.
            AccountDeparture.enqueue(ws08Application);
            com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(ws08Application);
        }
        if(token.isEmpty())return false;
        try{request("/auth/v1/logout?scope=local","POST",token,null);return true;}
        catch(Exception ignored){return false;}
        }
    }
    public String requestAccountDeletion(String confirmedOwner,String confirmedBinding)throws Exception{
        final String token;
        synchronized(this){synchronized(AuthSessionGate.LOCK){
            requireDeletionBinding(confirmedOwner,confirmedBinding);
            token=assistantAccessToken();
            requireDeletionBinding(confirmedOwner,confirmedBinding);
            if(token.isEmpty())throw new IOException("Sign in again before requesting deletion");
        }}
        // The server may accept the original account's request even if the local session changes.
        // Never hold the shared account lock over this RPC or attach its response to a new session.
        JSONObject receipt=request("/rest/v1/rpc/pingmee_request_account_deletion","POST",token,new JSONObject());
        synchronized(this){synchronized(AuthSessionGate.LOCK){
            requireDeletionBinding(confirmedOwner,confirmedBinding);
            return persistDeletionReceipt(confirmedOwner,receipt);
        }}
    }
    /** WS04 Batch09 status endpoint is read-only. A missing/failed response never proves completion.
     * Capture the owner, session generation and receipt preimage before network I/O. Do not
     * hold the cross-instance auth lock while waiting for a status response.
     */
    public String readAccountDeletionStatus(String confirmedOwner,String confirmedBinding)throws Exception{
        final String token, preimage;
        synchronized(this){synchronized(AuthSessionGate.LOCK){
            requireDeletionBinding(confirmedOwner,confirmedBinding);
            token=assistantAccessToken();
            requireDeletionBinding(confirmedOwner,confirmedBinding);
            if(token.isEmpty())throw new IOException("Sign in again to check deletion status");
            preimage=read("deletion-receipt-"+confirmedOwner,"");
        }}
        JSONObject receipt=request("/rest/v1/rpc/pingmee_account_deletion_status","POST",token,new JSONObject());
        synchronized(this){synchronized(AuthSessionGate.LOCK){
            requireDeletionBinding(confirmedOwner,confirmedBinding);
            if(!preimage.equals(read("deletion-receipt-"+confirmedOwner,"")))throw new IOException("Deletion receipt changed; retry status check");
            if(receipt==null){
                if(!preimage.isEmpty())throw new IOException("Previously recorded deletion receipt missing; contact support");
                return "no_request";
            }
            return persistDeletionReceipt(confirmedOwner,receipt);
        }}
    }
    private void requireDeletionBinding(String owner,String binding)throws IOException{
        if(!AuthPolicy.validOwner(owner)||!owner.equals(familyOwner())||!AuthSessionGate.matches(binding,sessionBinding()))throw new IOException("Account changed");
    }
    // Caller holds this instance and the shared session lock; request and status share identical validation.
    private String persistDeletionReceipt(String owner,JSONObject receipt)throws Exception{
        if(receipt==null)throw new IOException("Missing deletion receipt");
        String state=AuthPolicy.queueReceiptState(receipt.optString("request_id"),receipt.optString("status"),receipt.optString("requested_at"));
        if(state==null)throw new IOException("Deletion receipt unavailable or unsupported by current server contract");
        String receiptKey="deletion-receipt-"+owner;
        String cached=read(receiptKey,"");
        JSONObject prior=null;
        if(!cached.isEmpty()){
            prior=new JSONObject(cached);
            if(AuthPolicy.queueReceiptState(prior.optString("request_id"),prior.optString("status"),prior.optString("requested_at"))==null
                ||!AuthPolicy.sameQueueReceipt(prior.optString("request_id"),prior.optString("requested_at"),receipt.optString("request_id"),receipt.optString("requested_at")))
                throw new IOException("Conflicting deletion receipt; contact support for reconciliation");
            if("in_review".equals(prior.optString("status"))&&"pending".equals(state))
                throw new IOException("Deletion review state cannot regress; contact support for reconciliation");
        }
        // Persist only the validated receipt fields, never incidental server response metadata.
        JSONObject validated=new JSONObject().put("request_id",prior==null?receipt.optString("request_id"):prior.optString("request_id"))
            .put("status",state).put("requested_at",prior==null?receipt.optString("requested_at"):prior.optString("requested_at"));
        validated.put("project",base);
        if(!put(receiptKey,validated.toString()))throw new IOException("Could not store deletion receipt; retry safely");
        return state;
    }
    private static final String PURGE_PROOF="/rest/v1/rpc/pingmee_account_purge_completed";
    /** Only a locally recorded owner receipt and a positive server proof authorize destructive device cleanup. */
    void reconcileConfirmedPurges() throws Exception{
        if(!configured()||!STAGED_CLOUD_ENABLED)return;
        for(String field:store.getAll().keySet()){
            if(!field.startsWith("deletion-receipt-"))continue;
            String owner=field.substring("deletion-receipt-".length());
            if(!canonicalTaskUuid(owner))continue;
            final String original=read(field,"");
            if(original.isEmpty())continue;
            JSONObject receipt=new JSONObject(original);
            if(!base.equals(receipt.optString("project"))||
                AuthPolicy.queueReceiptState(receipt.optString("request_id"),receipt.optString("status"),receipt.optString("requested_at"))==null)continue;
            if(!request(PURGE_PROOF,"POST","",new JSONObject().put("p_request",receipt.getString("request_id")),128).optBoolean("completed"))continue;
            synchronized(this){synchronized(AuthSessionGate.LOCK){
                if(!original.equals(read(field,"")))continue;
                JSONObject session=new JSONObject(read("account","{}"));
                if(owner.equals(session.optString("id"))&&base.equals(session.optString("project"))){
                    if(!store.edit().remove("account").remove("pending").remove("recovery")
                        .putString("profile-binding",AuthSessionGate.newBinding())
                        .putString("utility_guest_epoch",java.util.UUID.randomUUID().toString())
                        .putString("departure-cleanup-boundary",DepartureCleanupPolicy.generation(System.currentTimeMillis()))
                        .commit())throw new IOException("Device cleanup pending");
                }
            }}
            // Do not hold the auth lock while acquiring alarm/receiver locks.
            try(com.pingmee.app.feature.reminder.data.ReminderStore db=new com.pingmee.app.feature.reminder.data.ReminderStore(ws08Application)){
                com.pingmee.app.feature.reminder.alarm.AlertEngine.suspendInactive(ws08Application,db);
                com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver.purgeDepartedOwner(ws08Application,owner);
                db.purgeInactiveAccount(owner,transaction->{
                    synchronized(this){synchronized(AuthSessionGate.LOCK){
                        try{
                            if(!original.equals(read(field,""))||owner.equals(backupOwner()))return;
                            transaction.run();
                            SharedPreferences.Editor erase=store.edit()
                                .remove("profile-"+owner).remove(utilityArchiveKey(owner)).remove(utilityEpochKey(owner))
                                .remove("utility-v2-"+owner).remove("native-todos-v1-"+owner);
                            for(String kind:new String[]{"notes","expenses","habits","focus"})erase.remove(nativeUtilityKey(owner,kind));
                            if(!erase.remove(field).commit())throw new IllegalStateException("Device cleanup pending");
                        }catch(Exception failure){throw new IllegalStateException("Device cleanup pending",failure);}
                    }}
                });
            }
            AccountDeparture.enqueue(ws08Application);
            com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(ws08Application);
        }
    }
    public static final class Rejected extends IOException {
        public final int code;
        public final String passwordError;
        Rejected(int code,String passwordError){
            super("Request rejected");this.code=code;this.passwordError=passwordError;
        }
    }
    public record BackupSession(String owner,String token){}
    public synchronized String backupOwner(){
        try { String k=profileRecord();return "profile-guest".equals(k)?"":k.substring(8); }
        catch(Exception e){return "";}
    }
    public synchronized BackupSession backupSession() throws Exception{
        synchronized(AuthSessionGate.LOCK){
        String token=assistantAccessToken(),owner=backupOwner();
        return token.isEmpty()||owner.isEmpty()?null:new BackupSession(owner,token);
        }
    }
    // V3 task sync: additive API only; existing snapshot backup stays available until the coordinated migration.
    private static boolean canonicalTaskUuid(String id){
        try{return id!=null&&java.util.UUID.fromString(id).toString().equals(id);}
        catch(IllegalArgumentException invalid){return false;}
    }
    private void requirePersonalTaskSession(BackupSession session)throws IOException{
        if(session==null||!canonicalTaskUuid(session.owner())||session.token()==null||session.token().isEmpty()
            ||!session.owner().equals(backupOwner()))throw new IOException("Task sync session changed");
    }
    public JSONObject readPersonalTasks(BackupSession session,String after)throws Exception{
        requirePersonalTaskSession(session);
        if(after!=null&&!canonicalTaskUuid(after))throw new IllegalArgumentException("Invalid task cursor");
        JSONObject result=request("/rest/v1/rpc/pingmee_read_personal_tasks_v3","POST",session.token(),new JSONObject()
            .put("p_after",after==null?JSONObject.NULL:after).put("p_limit",100),1100000);
        requirePersonalTaskSession(session);
        if(!result.has("tasks")||!result.has("has_more"))throw new IOException("Invalid task page");
        result.getJSONArray("tasks");result.getBoolean("has_more");
        return result;
    }
    public JSONObject writePersonalTask(BackupSession session,String id,long revision,String mutation,String operation,JSONObject task)throws Exception{
        requirePersonalTaskSession(session);
        if(!canonicalTaskUuid(id)||!canonicalTaskUuid(mutation)||revision<0
            ||!("save".equals(operation)||"delete".equals(operation))
            ||("save".equals(operation)&&task==null)||("delete".equals(operation)&&(task!=null||revision==0)))
            throw new IllegalArgumentException("Invalid task mutation");
        JSONObject result=request("/rest/v1/rpc/pingmee_write_personal_task_v3","POST",session.token(),new JSONObject()
            .put("p_id",id).put("p_revision",revision).put("p_mutation",mutation).put("p_operation",operation)
            .put("p_task",task==null?JSONObject.NULL:task));
        requirePersonalTaskSession(session);
        if(!result.has("ok"))throw new IOException("Invalid task acknowledgement");
        if(result.getBoolean("ok")&&result.getLong("revision")<=revision)throw new IOException("Invalid task revision");
        return result;
    }
    // Cross-instance session: owner, token and encrypted-record stamp come from one guarded read.
    public record PersonalSyncSession(String owner,String token,String stamp){}
    public synchronized String personalSyncStampV4(){return PersonalSessionStamp.of(store.getString("account",null));}
    public synchronized PersonalSyncSession personalSyncSessionV4()throws Exception{
        if(!configured())return null;
        refreshIfNeeded();
        synchronized(AuthSessionGate.LOCK){
            JSONObject row=new JSONObject(read("account","{}"));
            String owner=row.optString("id"),token=row.optString("access"),stamp=personalSyncStampV4();
            if(!base.equals(row.optString("project"))||!canonicalTaskUuid(owner)||stamp.isEmpty()||row.optLong("expires")<=System.currentTimeMillis()||!token.matches("[A-Za-z0-9._~-]{20,12000}"))return null;
            return new PersonalSyncSession(owner,token,stamp);
        }
    }
    public synchronized boolean personalSyncCurrentV4(PersonalSyncSession s){
        return s!=null&&PersonalSessionStamp.matches(s.stamp(),personalSyncStampV4())&&s.owner().equals(backupOwner())&&PersonalSessionStamp.matches(s.stamp(),personalSyncStampV4());
    }
    private void requirePersonalSyncV4(PersonalSyncSession s)throws IOException{
        if(!personalSyncCurrentV4(s))throw new IOException("Task sync session changed");
    }
    // WS01: additive candidate; only call after V4 backend contract is deployed and verified.
    public JSONObject readPersonalTaskSnapshotV4(PersonalSyncSession session,String after)throws Exception{
        requirePersonalSyncV4(session);
        if(after!=null&&!canonicalTaskUuid(after))throw new IllegalArgumentException("Invalid task cursor");
        JSONObject result=request("/rest/v1/rpc/pingmee_read_personal_tasks_v4","POST",session.token(),new JSONObject()
            .put("p_after",after==null?JSONObject.NULL:after).put("p_limit",100),1100000);
        requirePersonalSyncV4(session);
        return result;
    }
    public JSONObject writePersonalTaskReceiptV4(PersonalSyncSession session,String id,long revision,String mutation,String operation,JSONObject task)throws Exception{
        requirePersonalSyncV4(session);
        if(!canonicalTaskUuid(id)||!canonicalTaskUuid(mutation)||revision<0||!("save".equals(operation)||"delete".equals(operation))||("save".equals(operation)&&task==null)||("delete".equals(operation)&&(task!=null||revision==0)))throw new IllegalArgumentException("Invalid task mutation");
        JSONObject result=request("/rest/v1/rpc/pingmee_write_personal_task_v4","POST",session.token(),new JSONObject()
            .put("p_id",id).put("p_revision",revision).put("p_mutation",mutation).put("p_operation",operation).put("p_task",task==null?JSONObject.NULL:task));
        requirePersonalSyncV4(session);
        if(!(result.get("ok") instanceof Boolean))throw new IOException("Invalid task acknowledgment");
        if(result.getBoolean("ok")&&(!mutation.equals(result.getString("mutation_id"))||result.getInt("receipt_version")!=4||result.getLong("revision")!=revision+1||!session.owner().equals(result.optString("owner"))||!id.equals(result.optString("record_id"))||!operation.equals(result.optString("operation"))))throw new IOException("Invalid task receipt");
        return result;
    }
    public JSONObject readReminderBackup(BackupSession session)throws Exception{
        requirePersonalTaskSession(session);
        JSONObject result=request("/rest/v1/rpc/pingmee_read_device_backup","POST",session.token(),new JSONObject(),1100000);
        requirePersonalTaskSession(session);
        return result;
    }
    public JSONObject saveReminderBackup(BackupSession session,JSONObject payload,String revision)throws Exception{
        requirePersonalTaskSession(session);
        JSONObject result=request("/rest/v1/rpc/pingmee_save_device_backup","POST",session.token(),new JSONObject()
            .put("backup",payload).put("expected_revision",revision.isEmpty()?JSONObject.NULL:revision));
        requirePersonalTaskSession(session);
        return result;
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
        if(!STAGED_CLOUD_ENABLED&&java.util.Set.of("/rest/v1/rpc/pingmee_read_mobile_utilities_v3","/rest/v1/rpc/pingmee_mobile_utility_mutation_v3","/rest/v1/rpc/pingmee_read_personal_tasks_v4","/rest/v1/rpc/pingmee_write_personal_task_v4","/rest/v1/rpc/pingmee_request_account_deletion","/rest/v1/rpc/pingmee_account_deletion_status").contains(suffix))throw new IOException("Staged backend contract not enabled in testing build");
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
            if(code<200||code>=300){
                String passwordError="";
                if(suffix.equals("/auth/v1/token?grant_type=password")&&code>=400&&code<500&&code!=429&&code!=408)
                    passwordError=passwordErrorCode(c);
                throw new Rejected(code,passwordError);
            }
            if(code==204||suffix.startsWith("/auth/v1/logout")||suffix.equals("/rest/v1/rpc/pingmee_register_push_device")||suffix.equals("/rest/v1/rpc/pingmee_unregister_push_device"))return new JSONObject();
            try(InputStream in=c.getInputStream();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
                byte[] chunk=new byte[2048];int n;
                while((n=in.read(chunk))!=-1){if(buf.size()+n>maxBytes)throw new IOException("Response too large");buf.write(chunk,0,n);}
                String raw=buf.toString("UTF-8");
                if(suffix.equals("/rest/v1/rpc/pingmee_account_deletion_status")&&"null".equals(raw.trim()))return null;
                if(suffix.equals(PURGE_PROOF)){
                    if("true".equals(raw.trim()))return new JSONObject().put("completed",true);
                    if("false".equals(raw.trim()))return new JSONObject().put("completed",false);
                    throw new IOException("Invalid account completion proof");
                }
                return new JSONObject(raw);
            }
        }finally{c.disconnect();}
    }

    private static String passwordErrorCode(HttpsURLConnection c){
        // Keep only a recognized machine code; never surface or store the server error description.
        String header=c.getHeaderField("X-Sb-Error-Code");
        if("invalid_credentials".equals(header)||"email_not_confirmed".equals(header))return header;
        try(InputStream in=c.getErrorStream();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
            if(in==null)return "";
            byte[] chunk=new byte[512];
            int n;
            while((n=in.read(chunk))!=-1){
                if(buf.size()+n>4096)return "";
                buf.write(chunk,0,n);
            }
            String code=new JSONObject(buf.toString("UTF-8")).optString("error_code");
            return "invalid_credentials".equals(code)||"email_not_confirmed".equals(code)?code:"";
        }catch(IOException|org.json.JSONException ignored){return "";}
    }

    private static String url64(byte[] b){return Base64.encodeToString(b,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);}
    private SecretKey encryptionKey() throws Exception{
        synchronized(AuthSessionGate.KEY_LOCK){
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(KEY_ALIAS))return (SecretKey)ks.getKey(KEY_ALIAS,null);
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
        }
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
