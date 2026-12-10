package com.pingmee.app.ui.data

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.pingmee.app.ui.AppLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal val LocalTaskIcons=staticCompositionLocalOf { NativeIconCatalog() }

internal data class NativeIconCatalog(
    val revision:String="",
    val images:Map<String,String> = emptyMap(),
    val rules:TaskIconRules=TaskIconRules(emptyList())
){
    fun withCatalog(payload:JSONObject):NativeIconCatalog{
        val icons=payload.getJSONObject("icons")
        return copy(revision=payload.getString("revision"),
            images=icons.keys().asSequence().associateWith{icons.getString(it)})
    }
}

internal fun loadTaskIconRules(context:Context):TaskIconRules{
    return try{
        val src=context.assets.open("task-icon-terms.json").bufferedReader().use{JSONObject(it.readText())}
        TaskIconRules(buildList {
            for(language in src.keys()){
                val rows=src.getJSONArray(language)
                for(i in 0 until rows.length()){
                    val row=rows.getJSONArray(i)
                    val key=row.getString(0)
                    val words=row.getJSONArray(1)
                    for(j in 0 until words.length())add(TaskIconRules.Term(key,words.getString(j),language))
                }
            }
        })
    }catch(e:Exception){
        Log.w("PingMeeTaskIcons","Unable to load task icon matching terms",e)
        TaskIconRules(emptyList())
    }
}

@Composable internal fun ReminderArtwork(task:NativeTask,fallback:Int,tint:Color,size:Int){
    val catalog=LocalTaskIcons.current
    val context=LocalContext.current
    val config=LocalConfiguration.current
    val locale=remember(config){AppLocale.locale(context).toLanguageTag()}
    val key=remember(catalog.rules,task.title,task.category,task.eventType,locale){
        catalog.rules.select(task.title,task.category,task.eventType,locale)
    }
    val encoded=catalog.images[key] ?: catalog.images["general-reminder"]
    val bitmap by androidx.compose.runtime.key(encoded) {
        produceState<ImageBitmap?>(null,encoded){
            if(encoded!=null)value=withContext(Dispatchers.Default){
                try{
                    val bytes=Base64.decode(encoded,Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()
                }catch(e:IllegalArgumentException){
                    Log.w("PingMeeTaskIcons","Unable to decode validated catalog image",e)
                    null
                }
            }
        }
    }
    val image=bitmap
    if(image!=null)Image(image,null,Modifier.size(size.dp),contentScale=ContentScale.Fit)
    else Icon(painterResource(fallback),null,Modifier.size(size.dp),tint=tint)
}
