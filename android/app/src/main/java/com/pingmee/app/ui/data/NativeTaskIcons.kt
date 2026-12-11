package com.pingmee.app.ui.data

import android.content.Context
import android.util.Log
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.pingmee.app.R
import com.pingmee.app.ui.AppLocale
import org.json.JSONObject

internal val LocalTaskIconRules=staticCompositionLocalOf { TaskIconRules(emptyList()) }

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

/** Keep localized task matching, but use a consistent, offline vector family for card art. */
internal fun cardIconFor(key:String,eventType:String,category:String):Int {
    return when {
        eventType=="Birthday" -> R.drawable.pm_summary_birthdays
        eventType=="Anniversary" -> R.drawable.pm_events_rings
        eventType=="Other" -> R.drawable.pm_events_other
        eventType.isNotBlank() -> R.drawable.pm_nav_event_ticket
        else -> when(key){
            "birthday" -> R.drawable.pm_summary_birthdays
            "anniversary" -> R.drawable.pm_events_rings
            "event","meeting","presentation","interview","movie" -> R.drawable.pm_nav_event_ticket
            "medicine","vaccination" -> R.drawable.pm_card_capsule
            "call" -> R.drawable.pm_card_call
            "groceries","shopping" -> R.drawable.pm_card_groceries
            "gardening","plants" -> R.drawable.pm_card_plant
            "health","doctor","hospital","dental-checkup","eye-checkup","lab-test","personal-care","skincare" -> R.drawable.pm_card_health
            "work","deadline" -> R.drawable.pm_card_work
            "study","exam","reading","online-class" -> R.drawable.pm_card_study
            "bills","electricity-bill","emi","recharge","rent","subscription","tax","insurance" -> R.drawable.pm_card_bill
            "bank","finance","savings" -> R.drawable.pm_nav_expenses
            "travel","flight","hotel","luggage","passport" -> R.drawable.pm_card_travel
            "bus","train","vehicle","car-service","fuel" -> R.drawable.pm_card_transport
            "water" -> R.drawable.pm_card_water
            "diet","meal","cooking" -> R.drawable.pm_card_food
            "gym","sports","yoga" -> R.drawable.pm_card_activity
            "email" -> R.drawable.pm_card_mail
            "home","cleaning","laundry","maintenance" -> R.drawable.pm_card_home
            "sleep","meditation" -> R.drawable.pm_card_sleep
            "music","hobby","gaming" -> R.drawable.pm_card_music
            "delivery" -> R.drawable.pm_card_box
            "pets" -> R.drawable.pm_card_pet
            "family","kids" -> R.drawable.pm_nav_family
            "documents","identity-card" -> R.drawable.pm_nav_notes
            "goals","task","custom" -> R.drawable.pm_summary_tasks
            "alarm","wake-up" -> R.drawable.pm_nav_focus
            "prayer" -> R.drawable.pm_home_star
            else -> if(category=="Personal") R.drawable.pm_home_profile else R.drawable.pm_home_bell
        }
    }
}

@Composable internal fun ReminderArtwork(task:NativeTask,tint:Color,size:Int){
    val rules=LocalTaskIconRules.current
    val context=LocalContext.current
    val config=LocalConfiguration.current
    val locale=remember(config){AppLocale.locale(context).toLanguageTag()}
    val icon=remember(rules,task.title,task.category,task.eventType,locale){
        cardIconFor(rules.select(task.title,task.category,task.eventType,locale),task.eventType,task.category)
    }
    Icon(painterResource(icon),null,Modifier.size(size.dp),tint=tint)
}
