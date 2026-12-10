package com.pingmee.app.ui.data

import com.pingmee.app.feature.auth.AuthGateway
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TodoItem(val id:String,val title:String,val done:Boolean)
data class TodoSnapshot(val raw:String,val rows:List<TodoItem>)

internal class TodoRepository(private val auth:AuthGateway) {
    fun read(scope:AccountScope):TodoSnapshot? {
        val raw=auth.readNativeTodos(scope.owner,scope.binding)
        return raw.takeIf(String::isNotEmpty)?.let{
            val rows=JSONArray(it)
            TodoSnapshot(it,(0 until rows.length()).map { index->
                val row=rows.getJSONObject(index)
                TodoItem(row.get("id").toString(),row.getString("title"),row.getBoolean("done"))
            })
        }
    }
    fun change(scope:AccountScope,expected:TodoSnapshot,title:String?=null,target:String?=null,remove:Boolean=false):Boolean {
        require((title==null)!=(target==null))
        val prior=JSONArray(expected.raw)
        val next=JSONArray()
        if(title!=null){
            val label=title.trim()
            require(label.isNotEmpty()&&label.length<=120)
            next.put(JSONObject().put("id",UUID.randomUUID().toString()).put("title",label).put("done",false))
        }
        var found=false
        for(i in 0 until prior.length()){
            val row=prior.getJSONObject(i)
            if(row.get("id").toString()==target){
                found=true
                if(remove)continue
                row.put("done",!row.getBoolean("done"))
            }
            next.put(row)
        }
        if(target!=null&&!found)return false
        return auth.writeNativeTodos(scope.owner,scope.binding,expected.raw,next.toString())
    }
}
