package com.pingmee.app.feature.auth;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/** Native utility handoff and the shared v3 mutation queue use exactly the same wire contract. */
public final class NativeUtilityRecords {
    private NativeUtilityRecords(){}
    public enum Failure { ACCOUNT, HANDOFF, CONFLICT, INVALID, STORAGE }
    public static final class Access extends RuntimeException {
        public final Failure failure;
        Access(Failure failure,Throwable cause){super(failure.name(),cause);this.failure=failure;}
        Access(Failure failure){this(failure,null);}
    }
    static boolean uuid(String id){return id!=null&&id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");}
    static boolean allowsAccount(String owner,String lease,java.util.function.BiPredicate<String,String> current){
        return uuid(owner)&&lease!=null&&!lease.isBlank()&&current.test(owner,lease);
    }
    static boolean cloud(String kind){return "notes".equals(kind)||"expenses".equals(kind);}
    static String key(String kind){
        return switch(kind){
            case "notes" -> "pingmee-tools-notes-v1";
            case "expenses" -> "pingmee-tools-expenses-v1";
            case "habits","focus" -> kind;
            default -> throw new Access(Failure.INVALID);
        };
    }
    static void bounded(String raw,int limit){
        if(raw==null||raw.length()>limit||raw.getBytes(StandardCharsets.UTF_8).length>limit)throw new Access(Failure.INVALID);
    }
    static void add(JSONObject queue,String operation,JSONObject payload)throws Exception{
        String nonce=payload.getString("mutation_id"), id=payload.getString("id");
        if(!uuid(nonce)||!uuid(id)||!operation.matches("(insert|edit|delete)_(note|expense)"))throw new Access(Failure.INVALID);
        bounded(payload.toString(),4096);
        long max=0;
        for(var it=queue.keys();it.hasNext();){
            String k=it.next();
            JSONObject entry=queue.getJSONObject(k);
            long sequence=entry.getLong("sequence");
            if(sequence<1||!k.equals(entry.getString("nonce")))throw new Access(Failure.INVALID);
            max=Math.max(max,sequence);
            if(nonce.equals(k)){
                JSONObject data=entry.getJSONObject("data");
                if(!operation.equals(entry.getString("op"))||!same(data,payload))throw new Access(Failure.CONFLICT);
                return;
            }
        }
        if(max==Long.MAX_VALUE||queue.length()>=500)throw new Access(Failure.STORAGE);
        queue.put(nonce,new JSONObject().put("nonce",nonce).put("sequence",max+1).put("op",operation).put("data",payload));
    }
    private static boolean same(JSONObject left,JSONObject right)throws Exception{
        if(left.length()!=right.length())return false;
        for(var it=left.keys();it.hasNext();){
            String k=it.next();Object a=left.get(k), b=right.opt(k);
            if(a instanceof Number&&b instanceof Number){
                if(new java.math.BigDecimal(a.toString()).compareTo(new java.math.BigDecimal(b.toString()))!=0)return false;
            }else if(!a.equals(b))return false;
        }
        return true;
    }
    static void checkOperation(String kind,String op,JSONObject p)throws Exception{
        String noun=switch(kind){case "notes"->"note";case "expenses"->"expense";default->throw new Access(Failure.INVALID);};
        if(!op.matches("(insert|edit|delete)_"+noun))throw new Access(Failure.INVALID);
        if(op.startsWith("delete_")){
            if(p.length()!=2)throw new Access(Failure.INVALID);
        }else if("note".equals(noun)){
            if(!(p.get("text") instanceof String)||p.length()!=3)throw new Access(Failure.INVALID);
        }else{
            if(!(p.get("title") instanceof String)||!(p.get("cat") instanceof String)||
               !(p.get("date") instanceof String)||!p.getString("currency_code").matches("[A-Z]{3}")||
               new java.math.BigDecimal(p.get("amount").toString()).signum()<=0||p.length()!=7)throw new Access(Failure.INVALID);
        }
    }
    static String empty(String kind){
        key(kind);
        return "focus".equals(kind)?"{\"active\":null,\"history\":[]}":"[]";
    }
    static String importRows(String kind,String owner,String archive,JSONObject queue)throws Exception{
        JSONObject values=UtilityHandoff.checked(archive).getJSONObject("values");
        String raw=values.optString(key(kind),empty(kind));
        validate(kind,raw,true);
        if(!cloud(kind))return raw;
        JSONArray input=new JSONArray(raw), next=new JSONArray();
        for(int i=0;i<input.length();i++){
            JSONObject row=input.getJSONObject(i);
            Object sourceId=row.get("id");
            String id=sourceId.toString();
            boolean tombstone=row.optBoolean("_deleted");
            if(row.has("_utilityOps")){
                JSONArray ops=row.getJSONArray("_utilityOps");
                if(tombstone&&(ops.length()==0||!ops.getJSONObject(ops.length()-1).getString("op").startsWith("delete_")))throw new Access(Failure.INVALID);
                for(int j=0;j<ops.length();j++){
                    JSONObject m=ops.getJSONObject(j),payload=m.getJSONObject("payload");
                    String op=m.getString("op");
                    if(!uuid(id)||!id.equals(payload.get("id")))throw new Access(Failure.INVALID);
                    checkOperation(kind,op,payload); add(queue,op,payload);
                }
                if(row.has("_cloudOp"))throw new Access(Failure.INVALID);
            }else if(row.has("_cloudOp")){
                String op=row.getString("_cloudOp");
                if(!uuid(id)||tombstone!=op.startsWith("delete_"))throw new Access(Failure.INVALID);
                String nonce=UUID.nameUUIDFromBytes(("pingmee-native-replay-v1:"+owner+":"+id+":"+op).getBytes(StandardCharsets.UTF_8)).toString();
                JSONObject payload=new JSONObject().put("id",id).put("mutation_id",nonce);
                if(!tombstone){
                    if("notes".equals(kind))payload.put("text",row.get("text"));
                    else for(String k:Set.of("title","cat","date","amount","currency_code"))payload.put(k,row.get(k));
                }
                checkOperation(kind,op,payload);add(queue,op,payload);
            }else if(tombstone)throw new Access(Failure.INVALID);
            if(!tombstone){row.remove("_utilityOps");row.remove("_cloudOp");row.remove("_deleted");next.put(row);}
        }
        return next.toString();
    }
    static void validate(String kind,String raw,boolean importing)throws Exception{
        key(kind);bounded(raw,UtilityHandoff.MAX_BYTES);
        if("focus".equals(kind)){
            JSONObject focus=new JSONObject(raw);
            if(!focus.has("active"))throw new Access(Failure.INVALID);
            if(!focus.isNull("active")){
                JSONObject active=focus.getJSONObject("active");
                focusRecord(active,"deadline");
                long remaining=active.getLong("remainingMs");
                if(remaining<0||remaining>active.getLong("durationMs")||
                   !Set.of("paused","running").contains(active.getString("status")))throw new Access(Failure.INVALID);
            }
            JSONArray history=focus.getJSONArray("history");
            Set<String> seen=new HashSet<>();
            for(int i=0;i<history.length();i++){
                JSONObject session=history.getJSONObject(i);
                focusRecord(session,"finishedAt");
                if(!seen.add(session.getString("id")))throw new Access(Failure.INVALID);
            }
            return;
        }
        JSONArray rows=new JSONArray(raw); Set<String> ids=new HashSet<>();
        if(rows.length()>1500)throw new Access(Failure.INVALID);
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);Object id=row.get("id");
            if(!(id instanceof String||id instanceof Number)||id.toString().isBlank()||id.toString().length()>128||!ids.add(id.toString()))
                throw new Access(Failure.INVALID);
            if(!cloud(kind)){
                if(row.getString("title").isBlank())throw new Access(Failure.INVALID);
                date(row.getString("start"));
                JSONArray days=row.getJSONArray("days"), completed=row.getJSONArray("completed");
                if(days.length()==0||days.length()>7)throw new Access(Failure.INVALID);
                Set<Integer> selected=new HashSet<>();
                for(int j=0;j<days.length();j++){
                    Object day=days.get(j);
                    if(!(day instanceof Number n)||n.intValue()!=n.doubleValue()||n.intValue()<0||n.intValue()>6||!selected.add(n.intValue()))
                        throw new Access(Failure.INVALID);
                }
                for(int j=0;j<completed.length();j++)date(completed.getString(j));
                if(!row.isNull("archivedOn")&&!row.getString("archivedOn").isEmpty())date(row.getString("archivedOn"));
                continue;
            }
            if(!importing&&(row.has("_utilityOps")||row.has("_cloudOp")||row.has("_deleted")))throw new Access(Failure.INVALID);
            if(row.has("_deleted")&&!(row.get("_deleted") instanceof Boolean))throw new Access(Failure.INVALID);
            if(!row.optBoolean("_deleted")){
                if("notes".equals(kind)){
                    if(!(row.get("text") instanceof String)||!(row.get("date") instanceof String))throw new Access(Failure.INVALID);
                }else if(!(row.get("title") instanceof String)||!(row.get("cat") instanceof String)||
                         !(row.get("date") instanceof String)||new java.math.BigDecimal(row.get("amount").toString()).signum()<=0||
                         (row.has("currency_code")&&!row.getString("currency_code").matches("[A-Z]{3}")))throw new Access(Failure.INVALID);
            }
        }
    }
    private static void date(String input){
        try {
            int year=java.time.LocalDate.parse(input).getYear();
            if(year<1||year>9999)throw new Access(Failure.INVALID);
        }catch(java.time.DateTimeException e){throw new Access(Failure.INVALID,e);}
    }
    private static void focusRecord(JSONObject row,String time)throws Exception{
        long duration=row.getLong("durationMs");
        if(row.getString("id").isBlank()||row.getString("category").isBlank()||
           duration<1000||duration>86400000||row.getLong(time)<0)throw new Access(Failure.INVALID);
    }
}
