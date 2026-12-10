package com.pingmee.app.ui.screens

import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.*
import java.time.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun HomeScreen(route:String,state:AppData?,model:NativeRoot.Model,dark:Boolean){
    val palette=pingMeePalette(dark)
    val context=LocalContext.current
    val zone=ZoneId.systemDefault()
    val local=LocalDate.now(zone)
    val matching=remember(state?.tasks,route,local,zone){
        state?.tasks.orEmpty().filter{task ->
            val day=Instant.ofEpochMilli(task.due).atZone(zone).toLocalDate()
            when(route){"done"->task.status=="done";"upcoming"->task.status!="done"&&day>local;"important"->task.status!="done"&&day==local&&task.eventType.isEmpty()&&task.priority in setOf("High","Urgent");else->task.status!="done"&&day<=local}
        }.sortedWith(compareBy<NativeTask>{it.due}.thenBy{com.pingmee.app.feature.reminder.model.ReminderOrder.rank(it.category,it.priority)})
    }
    val haptics=LocalHapticFeedback.current
    var menu by remember(state?.scope){mutableStateOf<NativeTask?>(null)}
    var remove by remember(state?.scope){mutableStateOf<NativeTask?>(null)}
    val actions by model.busyActions.collectAsStateWithLifecycle()
    fun taskBusy(id:Long)=actions.any{it.group=="task"&&it.id==id.toString()}
    val refreshing by model.refreshing.collectAsStateWithLifecycle()
    val shape=RoundedCornerShape(18.dp)
    val label=when(route){"important"->R.string.pm_home_important;else->R.string.pm_nav_tasks}
    PullToRefreshBox(isRefreshing=refreshing,onRefresh=model::sync,
        modifier=Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.top,palette.bottom)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal))){
        LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,top=6.dp,bottom=24.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
                item {
                    PingMeeBrandHeader(state,dark,model,palette)
                    Text(stringResource(label),color=palette.ink,fontFamily=homeTitle,fontSize=40.sp,lineHeight=48.sp)
                    Text(stringResource(R.string.pm_tasks_subtitle),color=palette.quiet,style=MaterialTheme.typography.bodyMedium)
                }
                item {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        listOf("tasks" to R.string.pm_today,"upcoming" to R.string.pm_upcoming,"done" to R.string.pm_completed).forEach{(path,tabLabel)->
                            FilterChip(selected=route==path,onClick={model.openRoute(path)},label={
                                Text(stringResource(tabLabel),Modifier.fillMaxWidth(),textAlign=TextAlign.Center)
                            },shape=RoundedCornerShape(14.dp),colors=FilterChipDefaults.filterChipColors(
                                containerColor=palette.paper,labelColor=palette.quiet,
                                selectedContainerColor=palette.lilac,selectedLabelColor=palette.violet),
                                modifier=Modifier.weight(1f).heightIn(min=48.dp)
                                    .testTag(if(path=="tasks")"pingmee:tasks:today" else "pingmee:tab:$path"))
                        }
                    }
                }
                if(route!="done")item{
                    Button(onClick={model.beginEditor()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),
                        shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=palette.violet,
                            contentColor=if(dark)Color(0xFF271234) else Color.White)){
                        Icon(Icons.Default.Add,null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.pm_home_add_task),fontWeight=FontWeight.Bold)
                    }
                }
                if(state==null)item{LinearProgressIndicator(Modifier.fillMaxWidth(),color=palette.violet)}
                else {
                    if(route!="done"&&!state.notifications)item{
                        Surface(shape=shape,color=palette.lilac,modifier=Modifier.fillMaxWidth()){
                            Row(Modifier.padding(start=12.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
                                Icon(painterResource(R.drawable.pm_home_bell),null,tint=palette.violet,modifier=Modifier.size(22.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.pm_notifications_are_off),Modifier.weight(1f),color=palette.ink)
                                TextButton(onClick=model::permissions){Text(stringResource(R.string.pm_enable_alerts),color=palette.violet)}
                            }
                        }
                    }
                    item {
                        val heading=when(route){
                            "done"->stringResource(R.string.pm_completed)
                            "upcoming"->stringResource(R.string.pm_upcoming)
                            "important"->stringResource(R.string.pm_home_important)
                            else->stringResource(R.string.pm_today)+" · "+ReminderRepository.dateText(context,local)
                        }
                        Text(heading,color=palette.violet,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    }
                    if(matching.isEmpty())item{
                        Surface(shape=shape,color=palette.paper,modifier=Modifier.fillMaxWidth()){
                            Column(Modifier.padding(24.dp).fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
                                Icon(painterResource(R.drawable.pm_summary_tasks),null,tint=palette.violet,modifier=Modifier.size(42.dp))
                                Spacer(Modifier.height(10.dp))
                                Text(stringResource(if(route=="done")R.string.pm_no_completed_reminders_yet else R.string.pm_no_reminders_here),
                                    color=palette.quiet,textAlign=TextAlign.Center,style=MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                items(matching,key={it.id}){task->
                    key(task.rev){
                        val busy=taskBusy(task.id)
                        val busyNow by rememberUpdatedState(busy)
                        val swipe=rememberSwipeToDismissBoxState(confirmValueChange={value->
                            if(!busyNow)when(value){
                                SwipeToDismissBoxValue.StartToEnd->{model.taskAction(task,"complete");haptics.performHapticFeedback(HapticFeedbackType.LongPress)}
                                SwipeToDismissBoxValue.EndToStart->{model.taskAction(task,"snooze");haptics.performHapticFeedback(HapticFeedbackType.LongPress)}
                                else->{}
                            }
                            false
                        })
                        SwipeToDismissBox(state=swipe,enableDismissFromStartToEnd=!busy&&task.status!="done",enableDismissFromEndToStart=!busy&&task.status!="done"&&task.eventType.isEmpty(),
                            backgroundContent={Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.secondaryContainer){
                                Box(Modifier.padding(16.dp)){Text(if(swipe.dismissDirection==SwipeToDismissBoxValue.EndToStart)stringResource(R.string.pm_snooze_5_min) else stringResource(R.string.pm_complete))}
                            }}
                        ){
                            Card(onClick={menu=task},modifier=Modifier.fillMaxWidth(),shape=shape,
                                colors=CardDefaults.cardColors(containerColor=palette.paper),
                                elevation=CardDefaults.cardElevation(defaultElevation=2.dp)){
                                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                                        Box(Modifier.size(42.dp).background(palette.lilac,RoundedCornerShape(12.dp)),
                                            contentAlignment=Alignment.Center){
                                            ReminderArtwork(task,R.drawable.pm_summary_tasks,palette.violet,30)
                                        }
                                        Column(Modifier.weight(1f)){
                                            Text(task.title,color=palette.ink,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
                                            Text(localizedOption(task.category)+" · "+localizedOption(task.priority)+
                                                if(task.repeat!="Once")" · "+localizedOption(task.repeat) else "",
                                                color=palette.quiet,style=MaterialTheme.typography.labelMedium)
                                        }
                                        val due=Instant.ofEpochMilli(task.due).atZone(zone)
                                        Surface(shape=RoundedCornerShape(10.dp),color=palette.lilac){
                                            val time=ReminderRepository.timeText(context,due.toLocalTime())
                                            val dueLabel=if(due.toLocalDate()==local)time else
                                                ReminderRepository.dateText(context,due.toLocalDate())+"\n"+time
                                            Text(dueLabel,Modifier.widthIn(max=94.dp).padding(horizontal=8.dp,vertical=5.dp),
                                                textAlign=TextAlign.Center,color=palette.violet,fontWeight=FontWeight.Bold,
                                                style=MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    if(task.notes.isNotEmpty())Text(task.notes,color=palette.quiet,style=MaterialTheme.typography.bodySmall)
                                    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=8.dp),color=palette.violet)
                                }
                            }
                        }
                    }
                }
            }
        }
    menu?.let{task->
        AlertDialog(onDismissRequest={menu=null},title={Text(task.title)},text={
            Column{
                Text(ReminderRepository.dueText(LocalContext.current,task.due))
                if(task.notes.isNotEmpty())Text(task.notes)
                if(task.status!="done"){
                    TextButton(onClick={menu=null;model.taskAction(task,"complete")},enabled=!taskBusy(task.id)){Text(stringResource(R.string.pm_mark_done))}
                    if(task.eventType.isEmpty()){
                        TextButton(onClick={menu=null;model.taskAction(task,"snooze")},enabled=!taskBusy(task.id)){Text(stringResource(R.string.pm_snooze_5_minutes))}
                    }
                    TextButton(onClick={menu=null;model.beginEditor(TaskEditor(task))},enabled=!taskBusy(task.id)){Text(stringResource(if(task.eventType.isEmpty())R.string.pm_edit_reminder else R.string.pm_edit_event))}
                    TextButton(onClick={menu=null;remove=task},enabled=!taskBusy(task.id)){Text(stringResource(R.string.pm_delete_reminder))}
                }
            }
        },confirmButton={TextButton(onClick={menu=null}){Text(stringResource(R.string.pm_close))}})
    }
    remove?.let{task->AlertDialog(onDismissRequest={remove=null},title={Text(stringResource(R.string.pm_delete_this_reminder))},text={Text(task.title)},
        confirmButton={TextButton(onClick={remove=null;model.taskAction(task,"delete")},enabled=!taskBusy(task.id)){Text(stringResource(R.string.pm_delete))}},
        dismissButton={TextButton(onClick={remove=null}){Text(stringResource(R.string.pm_keep))}})}
}
