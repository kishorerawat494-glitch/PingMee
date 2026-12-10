package com.pingmee.app.feature.auth;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Versioned owner-neutral payload. The transport binds it to a verified local account. */
final class UtilityHandoff {
    static final int MAX_BYTES=256*1024;
    static final int MAX_TODOS=1500;
    static final String TODOS="pingmee-tools-todos-v1";
    static final Set<String> ARRAYS=Set.of(
        "pingmee-tools-expenses-v1","pingmee-tools-expense-cats-v1","pingmee-tools-notes-v1",TODOS,"habits"
    );
    static final Set<String> OBJECTS=Set.of("focus","locale");
    static final String BUDGET="pingmee-tools-expense-budget-v1";
    static final String FOCUS_MINUTES="pingmee-focus-mins-v1";
    private UtilityHandoff(){}

    /** Reject the whole replacement on bad input; keep the preceding checkpoint intact. */
    static JSONObject checked(String raw){
        if(raw==null||raw.length()>MAX_BYTES||raw.getBytes(StandardCharsets.UTF_8).length>MAX_BYTES)
            throw new IllegalArgumentException("utility size");
        try {
            JSONObject payload=new JSONObject(raw);
            if(payload.length()!=2||!"1".equals(String.valueOf(payload.get("version"))))throw new IllegalArgumentException("utility version");
            JSONObject values=payload.getJSONObject("values");
            if(values.length()>200)throw new IllegalArgumentException("utility key count");
            for(java.util.Iterator<String> keys=values.keys();keys.hasNext();){
                String key=keys.next();
                Object rawValue=values.get(key);
                if(!(rawValue instanceof String value))throw new IllegalArgumentException("utility value");
                if(TODOS.equals(key))todos(value);
                else if(ARRAYS.contains(key))new JSONArray(value);
                else if(OBJECTS.contains(key))new JSONObject(value);
                else if(FOCUS_MINUTES.equals(key)||BUDGET.equals(key)||key.matches(BUDGET+":[A-Z]{3}")){
                    double n=Double.parseDouble(value);
                    if(!Double.isFinite(n)||n<0)throw new IllegalArgumentException("utility number");
                }else throw new IllegalArgumentException("utility key");
            }
            return payload;
        }catch(org.json.JSONException invalid){throw new IllegalArgumentException("utility format",invalid);}
    }
    static JSONArray todos(String raw){
        try{
            JSONArray a=new JSONArray(raw);
            if(a.length()>MAX_TODOS)throw new IllegalArgumentException("too many to-dos");
            Set<String> ids=new HashSet<>();
            for(int i=0;i<a.length();i++){
                JSONObject row=a.getJSONObject(i);
                Object id=row.get("id");
                if(!(id instanceof String||id instanceof Number)||String.valueOf(id).isBlank()
                   ||String.valueOf(id).length()>128||!ids.add(String.valueOf(id))
                   ||!(row.get("title") instanceof String title)||title.isBlank()||title.length()>120
                   ||!(row.get("done") instanceof Boolean))throw new IllegalArgumentException("invalid to-do");
            }
            return a;
        }catch(org.json.JSONException invalid){throw new IllegalArgumentException("to-do format",invalid);}
    }
}
