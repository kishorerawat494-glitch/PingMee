package com.pingmee.app.feature.auth;

import org.json.JSONObject;
import org.json.JSONArray;

public final class UtilityHandoffSmoke {
    private static int passed;
    static JSONObject wrap(JSONObject values){return new JSONObject().put("version",1).put("values",values);}
    static JSONObject todo(Object id,String title,Object done){return new JSONObject().put("id",id).put("title",title).put("done",done);}
    static void check(boolean ok){if(!ok)throw new AssertionError("utility handoff "+(passed+1));passed++;}
    static void reject(Runnable r){try{r.run();throw new AssertionError("invalid archive accepted");}catch(IllegalArgumentException ok){passed++;}}
    public static void main(String[] args){
        String todoRows=new JSONArray().put(todo(1,"Buy milk",false)).put(todo("guest-item","Call",true)).toString();
        String pending="[{\"id\":\"one\",\"_deleted\":true,\"_utilityOps\":[{\"op\":\"delete_note\"}]}]";
        JSONObject values=new JSONObject().put(UtilityHandoff.TODOS,todoRows)
            .put("pingmee-tools-notes-v1",pending).put("pingmee-tools-expense-budget-v1:INR","1200")
            .put("focus","{\"active\":null,\"history\":[]}").put("habits","[]");
        JSONObject decoded=UtilityHandoff.checked(wrap(values).toString()).getJSONObject("values");
        check(decoded.getString("pingmee-tools-notes-v1").equals(pending));
        check(UtilityHandoff.todos(decoded.getString(UtilityHandoff.TODOS)).getJSONObject(1).getBoolean("done"));
        check(UtilityHandoff.checked(wrap(new JSONObject()).toString()).getJSONObject("values").isEmpty());
        reject(()->UtilityHandoff.checked(wrap(new JSONObject().put("tokens","[]")).toString()));
        reject(()->UtilityHandoff.checked(wrap(new JSONObject().put("focus","[]")).toString()));
        reject(()->UtilityHandoff.checked(wrap(new JSONObject().put("pingmee-tools-expense-budget-v1:INR","NaN")).toString()));
        reject(()->UtilityHandoff.checked(wrap(new JSONObject().put("pingmee-tools-expense-budget-v1:inr","100")).toString()));
        reject(()->UtilityHandoff.checked(wrap(new JSONObject().put("habits",new JSONArray())).toString()));
        reject(()->UtilityHandoff.checked(wrap(new JSONObject()).put("version",2).toString()));
        reject(()->UtilityHandoff.checked(wrap(new JSONObject().put("locale","{\"text\":\""+"界".repeat(90000)+"\"}")).toString()));
        reject(()->UtilityHandoff.todos(new JSONArray().put(todo(1,"Test",true)).put(todo("1","Duplicate",false)).toString()));
        reject(()->UtilityHandoff.todos(new JSONArray().put(todo("x","Test","true")).toString()));
        reject(()->UtilityHandoff.todos(new JSONArray().put(todo("","Test",true)).toString()));
        reject(()->UtilityHandoff.todos(new JSONArray().put(todo("x"," ",true)).toString()));
        System.out.println("PASS: "+passed+" utility handoff payload assertions");
    }
}
