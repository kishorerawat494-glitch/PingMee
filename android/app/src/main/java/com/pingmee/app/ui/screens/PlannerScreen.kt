package com.pingmee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PlannerScreen(data:AppData?,model:NativeRoot.Model,back:()->Unit,eventsEntry:Boolean=false){
    var tab by androidx.compose.runtime.saveable.rememberSaveable(eventsEntry) { mutableIntStateOf(if(eventsEntry)1 else 0) }
    val events=tab!=0
    val past=tab==2
    var marked by remember(data?.scope) { mutableStateOf<NativeTask?>(null) }
    val context=LocalContext.current
    val actions by model.busyActions.collectAsStateWithLifecycle()
    fun taskBusy(id:Long)=actions.any{it.group=="task"&&it.id==id.toString()}
    val eventZones=remember(data?.tasks){
        data?.tasks.orEmpty().asSequence().filter{it.eventType.isNotEmpty()}.map{it.zone}.toSet()
    }
    val todayByZone=eventZones.associateWith{LocalDate.now(it)}
    val selected=remember(data?.tasks,tab,todayByZone){
        val rows=data?.tasks.orEmpty().filter{row->
            if(!events)row.eventType.isEmpty()&&row.status!="done"
            else row.eventType.isNotEmpty()&&
                (if(past) row.status=="done"||eventDay(row)<todayByZone.getValue(row.zone)
                else row.status!="done"&&eventDay(row)>=todayByZone.getValue(row.zone))
        }
        if(past)rows.sortedByDescending{it.due} else rows.sortedBy{it.due}
    }
    if(!eventsEntry && !events){
        UpcomingPlanner(data,model,selected,::taskBusy,back,{tab=1},{tab=2}){marked=it}
    }else Scaffold(topBar={TopAppBar(title={Text(stringResource(if(eventsEntry)R.string.pm_events else R.string.pm_planner))},
        navigationIcon={TextButton(onClick=back){Text(stringResource(R.string.pm_back))}},
        actions={TextButton(onClick={model.openRoute("reschedule")}){Text(stringResource(R.string.pm_reschedule))}})},
        floatingActionButton={
            if(!past)FloatingActionButton(onClick={
                model.beginEditor(if(events)newEventEditor("Birthday") else TaskEditor())
            }){Icon(Icons.Default.Add,stringResource(if(events)R.string.pm_add_event else R.string.pm_quick_add))}
        }
    ){padding->
        Column(Modifier.padding(padding).fillMaxSize()){
            TabRow(selectedTabIndex=tab){
                Tab(selected=tab==0,onClick={tab=0},text={Text(stringResource(R.string.pm_upcoming))})
                Tab(selected=tab==1,onClick={tab=1},text={Text(stringResource(R.string.pm_events))})
                Tab(selected=past,onClick={tab=2},text={Text(stringResource(R.string.pm_past_events))})
            }
            LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,top=10.dp,bottom=92.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(data==null)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
                else if(selected.isEmpty())item{Text(stringResource(if(past)R.string.pm_no_past_events else if(events)R.string.pm_no_events else R.string.pm_no_reminders_here))}
                items(selected,key={it.id}){row->
                    Card(onClick={model.beginEditor(TaskEditor(row))},enabled=row.status!="done"&&!taskBusy(row.id),modifier=Modifier.fillMaxWidth()){
                        Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            Column(Modifier.weight(1f)){
                                Text(row.title,style=MaterialTheme.typography.titleMedium)
                                if(row.eventType.isNotEmpty()){
                                    Text(ReminderRepository.dateText(context,eventDay(row)))
                                }
                                Text(ReminderRepository.dueText(context,row.due,row.zone),style=MaterialTheme.typography.bodyMedium)
                                if(row.notes.isNotBlank())Text(row.notes)
                                if(taskBusy(row.id))LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=8.dp))
                            }
                            if(row.status!="done")TextButton(onClick={marked=row},enabled=!taskBusy(row.id)){Text(stringResource(R.string.pm_delete))}
                        }
                    }
                }
            }
        }
    }
    marked?.let{row->AlertDialog(onDismissRequest={marked=null},title={Text(stringResource(if(events)R.string.pm_delete_event else R.string.pm_delete_this_reminder))},
        text={Text(row.title)},confirmButton={TextButton(onClick={marked=null;model.taskAction(row,"delete")},enabled=!taskBusy(row.id)){Text(stringResource(R.string.pm_delete))}},
        dismissButton={TextButton(onClick={marked=null}){Text(stringResource(R.string.pm_keep))}})}
}


private fun eventDay(row:NativeTask):LocalDate =
    Instant.ofEpochMilli(row.due).atZone(row.zone).toLocalDate().plusDays(row.advanceDays.toLong())


private data class PlannerColors(val top:Color,val bottom:Color,val surface:Color,val ink:Color,val muted:Color,
                                 val accent:Color,val chip:Color,val health:Color,val work:Color)
private val plannerLight=PlannerColors(Color(0xFFF3E8FB),Color(0xFFF8F0FB),Color(0xFFFFF9FF),Color(0xFF271234),
    Color(0xFF685578),Color(0xFF643092),Color(0xFFEDD9F8),Color(0xFFE2EFDE),Color(0xFFE7E3F8))
private val plannerDark=PlannerColors(Color(0xFF25172E),Color(0xFF1D1425),Color(0xFF302039),Color(0xFFFFF5FF),
    Color(0xFFCCB8D7),Color(0xFFECBFFF),Color(0xFF503261),Color(0xFF263A30),Color(0xFF353053))
private val plannerTitle=FontFamily(Font(R.font.pingmee_jakarta_bold,FontWeight.Bold))
private val plannerCard=RoundedCornerShape(20.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun UpcomingPlanner(
    data:AppData?,model:NativeRoot.Model,rows:List<NativeTask>,busy:(Long)->Boolean,
    back:()->Unit,toEvents:()->Unit,toPast:()->Unit,mark:(NativeTask)->Unit
){
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val colors=if(prefs.dark)plannerDark else plannerLight
    val context=LocalContext.current
    val config=LocalConfiguration.current
    val localContext=remember(context,config){AppLocale.context(context)}
    val locale=remember(context,config){AppLocale.locale(context)}
    val zone=remember(config){ZoneId.systemDefault()}
    val dateFormat=remember(locale){DateTimeFormatter.ofPattern(
        android.text.format.DateFormat.getBestDateTimePattern(locale,"EEEEdMMMM"),locale)}
    val groups=remember(rows,zone){rows.groupBy{Instant.ofEpochMilli(it.due).atZone(zone).toLocalDate()}}
    var today by remember(zone){mutableStateOf(LocalDate.now(zone))}
    LaunchedEffect(zone){
        while(true){
            today=LocalDate.now(zone)
            delay(60_000L-System.currentTimeMillis()%60_000L)
        }
    }
    Scaffold(
        modifier=Modifier.fillMaxSize(),
        containerColor=Color.Transparent,
        contentWindowInsets=WindowInsets(0,0,0,0),
        floatingActionButton={
            FloatingActionButton(onClick={model.beginEditor(TaskEditor())},containerColor=colors.chip,contentColor=colors.accent){
                Icon(Icons.Default.Add,stringResource(R.string.pm_quick_add))
            }
        }
    ){padding->
        LazyColumn(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(colors.top,colors.bottom)))
                .padding(padding).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal)),
            contentPadding=PaddingValues(start=16.dp,end=16.dp,top=6.dp,bottom=90.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)
        ){
            item {
                PingMeeBrandHeader(data,prefs.dark,model,pingMeePalette(prefs.dark))
                Text(stringResource(R.string.pm_planner),color=colors.ink,fontFamily=plannerTitle,
                    fontSize=40.sp,lineHeight=48.sp,modifier=Modifier.padding(top=6.dp))
                Text(stringResource(R.string.pm_planner_subtitle),color=colors.muted,
                    style=MaterialTheme.typography.titleSmall)
            }
            item {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    Surface(color=colors.chip,shape=RoundedCornerShape(14.dp)){
                        Text(stringResource(R.string.pm_upcoming),Modifier.padding(horizontal=14.dp,vertical=10.dp),
                            color=colors.accent,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(onClick={model.openRoute("reschedule")},modifier=Modifier.weight(1f),
                        shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=colors.accent)){
                        Text(stringResource(R.string.pm_planner_smart_reschedule))
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton(onClick=back){Text(stringResource(R.string.pm_back),color=colors.accent)}
                    TextButton(onClick=toEvents){Text(stringResource(R.string.pm_events),color=colors.accent)}
                    TextButton(onClick=toPast){Text(stringResource(R.string.pm_past_events),color=colors.accent)}
                }
            }
            when {
                data==null->item{LinearProgressIndicator(Modifier.fillMaxWidth(),color=colors.accent)}
                groups.isEmpty()->item{
                    Card(shape=plannerCard,colors=CardDefaults.cardColors(containerColor=colors.surface)){
                        Text(stringResource(R.string.pm_no_reminders_here),Modifier.fillMaxWidth().padding(16.dp),color=colors.muted)
                    }
                }
                else->groups.forEach{(day,entries)->
                    item(key=day){
                        val dayName=when(day){
                            today->stringResource(R.string.pm_today)
                            today.plusDays(1)->stringResource(R.string.pm_planner_tomorrow)
                            else->null
                        }
                        Text(listOfNotNull(dayName,dateFormat.format(day)).joinToString(" · "),
                            Modifier.padding(top=8.dp,start=2.dp),color=colors.accent,
                            style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold)
                    }
                    items(entries,key={it.id}){row->
                        val isBusy=busy(row.id)
                        val icon=when(row.category){
                            "Health"->R.drawable.pm_home_bell
                            "Work"->R.drawable.pm_nav_planner_approved
                            else->R.drawable.pm_planner_clock
                        }
                        val chip=when(row.category){
                            "Health"->colors.health
                            "Work"->colors.work
                            else->colors.chip
                        }
                        Card(onClick={model.beginEditor(TaskEditor(row))},enabled=!isBusy,shape=plannerCard,
                            modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=colors.surface),
                            elevation=CardDefaults.cardElevation(defaultElevation=2.dp)){
                            Row(Modifier.fillMaxWidth().padding(start=12.dp,end=4.dp,top=12.dp,bottom=12.dp),
                                horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.CenterVertically){
                                Box(Modifier.size(37.dp).background(chip,RoundedCornerShape(12.dp)),
                                    contentAlignment=Alignment.Center){
                                    Icon(painterResource(icon),null,Modifier.size(20.dp),tint=colors.accent)
                                }
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                    Text(row.title,color=colors.ink,fontFamily=plannerTitle,
                                        style=MaterialTheme.typography.titleMedium)
                                    Text(listOf(localizedOption(row.category),localizedOption(row.priority)).joinToString(" · "),
                                        color=colors.muted,style=MaterialTheme.typography.bodySmall)
                                    if(row.zone!=zone)Text(ReminderRepository.dueText(localContext,row.due,row.zone),
                                        color=colors.muted,style=MaterialTheme.typography.bodySmall)
                                    if(row.notes.isNotBlank())Text(row.notes,color=colors.muted,
                                        style=MaterialTheme.typography.bodySmall)
                                    if(isBusy)LinearProgressIndicator(Modifier.fillMaxWidth(),color=colors.accent)
                                }
                                Surface(color=colors.chip,shape=RoundedCornerShape(10.dp)){
                                    val due=Instant.ofEpochMilli(row.due).atZone(zone).toLocalTime()
                                    Text(ReminderRepository.timeText(localContext,due),Modifier.padding(horizontal=8.dp,vertical=5.dp),
                                        color=colors.accent,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelMedium)
                                }
                                IconButton(onClick={mark(row)},enabled=!isBusy){
                                    Icon(Icons.Default.Delete,stringResource(R.string.pm_delete),Modifier.size(17.dp),tint=colors.muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
