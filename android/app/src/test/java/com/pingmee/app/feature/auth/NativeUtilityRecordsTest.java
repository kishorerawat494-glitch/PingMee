package com.pingmee.app.feature.auth;

import java.util.function.BiPredicate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class NativeUtilityRecordsTest {
    private static final String OWNER="dddddddd-aaaa-aaaa-aaaa-dddddddddddd";
    private static final String OTHER="eeeeeeee-aaaa-aaaa-aaaa-eeeeeeeeeeee";
    private static final String ID="aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final String FIRST="bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
    private static final String SECOND="cccccccc-cccc-cccc-cccc-cccccccccccc";
    private static JSONObject payload(String nonce)throws Exception{return new JSONObject().put("id",ID).put("mutation_id",nonce);}
    private static String archive(String kind,Object data)throws Exception{
        return new JSONObject().put("version",1).put("values",new JSONObject().put(NativeUtilityRecords.key(kind),data.toString())).toString();
    }
    private static JSONObject journal(String op,JSONObject payload)throws Exception{return new JSONObject().put("op",op).put("payload",payload);}
    private static JSONObject note()throws Exception{return new JSONObject().put("id",ID).put("text","Test").put("date","2026-12-10").put("created_at","2026-12-10T14:00:00Z");}
    @Test public void boundaryRequiresCurrentSignedInOwnerAndExactLease(){
        BiPredicate<String,String> current=(owner,lease)->OWNER.equals(owner)&&"current".equals(lease);
        assertTrue(NativeUtilityRecords.allowsAccount(OWNER,"current",current));
        assertFalse(NativeUtilityRecords.allowsAccount(OTHER,"current",current));
        assertFalse(NativeUtilityRecords.allowsAccount(OWNER,"stale",current));
        assertFalse(NativeUtilityRecords.allowsAccount("guest","current",(o,l)->true));
        assertFalse(NativeUtilityRecords.allowsAccount(OWNER,"",(o,l)->true));
    }
    @Test public void notesPreserveIdsTimestampsAndMoveJournalWithoutDuplication()throws Exception{
        JSONObject queue=new JSONObject();
        JSONObject row=note().put("_utilityOps",new JSONArray().put(journal("insert_note",payload(FIRST).put("text","Test"))));
        String archive=archive("notes",new JSONArray().put(row));
        for(int replay=0;replay<2;replay++){
            JSONObject saved=new JSONArray(NativeUtilityRecords.importRows("notes",OWNER,archive,queue)).getJSONObject(0);
            assertEquals(ID,saved.getString("id"));
            assertEquals("2026-12-10T14:00:00Z",saved.getString("created_at"));
            assertFalse(saved.has("_utilityOps"));
        }
        assertEquals(1,queue.length());
    }
    @Test public void aDeleteKeepsItsPositionAndDoesNotResurrect()throws Exception{
        JSONObject queue=new JSONObject();
        JSONObject deleted=new JSONObject().put("id",ID).put("_deleted",true).put("_utilityOps",new JSONArray()
            .put(journal("insert_note",payload(FIRST).put("text","Test"))).put(journal("delete_note",payload(SECOND))));
        assertEquals("[]",NativeUtilityRecords.importRows("notes",OWNER,archive("notes",new JSONArray().put(deleted)),queue));
        assertEquals(1,queue.getJSONObject(FIRST).getLong("sequence"));
        assertEquals(2,queue.getJSONObject(SECOND).getLong("sequence"));
    }
    @Test public void rejectsIncompleteOrOtherKindJournals()throws Exception{
        JSONObject queue=new JSONObject();
        assertThrows(NativeUtilityRecords.Access.class,()->NativeUtilityRecords.importRows("notes",OWNER,
            archive("notes",new JSONArray().put(new JSONObject().put("id",ID).put("_deleted",true))),queue));
        JSONObject row=note().put("_utilityOps",new JSONArray().put(journal("delete_expense",payload(FIRST))));
        assertThrows(NativeUtilityRecords.Access.class,()->NativeUtilityRecords.importRows("notes",OWNER,archive("notes",new JSONArray().put(row)),queue));
        assertEquals(0,queue.length());
    }
    @Test public void expenseReplayHasExactWireFieldsAndIndependentValues()throws Exception{
        JSONObject p=payload(FIRST).put("title","Market").put("amount",19.90).put("cat","Food").put("date","2026-12-10").put("currency_code","INR");
        JSONObject row=new JSONObject(p.toString()).put("_utilityOps",new JSONArray().put(journal("edit_expense",p)));
        row.remove("mutation_id");
        JSONObject q=new JSONObject();
        String saved=NativeUtilityRecords.importRows("expenses",OWNER,archive("expenses",new JSONArray().put(row)),q);
        assertEquals("INR",new JSONArray(saved).getJSONObject(0).getString("currency_code"));
        assertEquals("Food",q.getJSONObject(FIRST).getJSONObject("data").getString("cat"));
        assertThrows(NativeUtilityRecords.Access.class,()->NativeUtilityRecords.add(q,"edit_expense",p.put("amount",20)));
    }
    @Test public void freshNativeStoresAreValidWithoutAWebHandoff() throws Exception {
        for(String kind:new String[]{"notes","expenses","habits","focus"}){
            String raw=NativeUtilityRecords.empty(kind);
            NativeUtilityRecords.validate(kind,raw,false);
            if("focus".equals(kind)){
                JSONObject focus=new JSONObject(raw);
                assertTrue(focus.has("active")&&focus.isNull("active"));
                assertEquals(0,focus.getJSONArray("history").length());
            }else assertEquals(0,new JSONArray(raw).length());
        }
    }
    @Test public void missingArchiveIsNotAnEmptyArchive()throws Exception{
        assertThrows(IllegalArgumentException.class,()->NativeUtilityRecords.importRows("notes",OWNER,"",new JSONObject()));
        String empty="{\"version\":1,\"values\":{}}";
        assertEquals("[]",NativeUtilityRecords.importRows("habits",OWNER,empty,new JSONObject()));
        assertTrue(new JSONObject(NativeUtilityRecords.importRows("focus",OWNER,empty,new JSONObject())).has("active"));
    }
    @Test public void localOnlyHistoryRetainsIdentifiersAndValuesUntouched()throws Exception{
        JSONArray habit=new JSONArray().put(new JSONObject().put("id",7).put("title","Walk").put("days",new JSONArray().put(1)).put("completed",new JSONArray()).put("start","2026-12-10"));
        JSONObject history=new JSONObject().put("active",JSONObject.NULL).put("history",new JSONArray()
            .put(new JSONObject().put("id","session-1").put("category","Work").put("durationMs",1_500_000).put("finishedAt",5_000_000)));
        JSONObject q=new JSONObject();
        assertEquals(habit.toString(),NativeUtilityRecords.importRows("habits",OWNER,archive("habits",habit),q));
        assertEquals(history.toString(),NativeUtilityRecords.importRows("focus",OWNER,archive("focus",history),q));
        assertEquals(0,q.length());
    }
}
