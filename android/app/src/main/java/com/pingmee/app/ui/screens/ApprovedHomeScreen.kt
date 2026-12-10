package com.pingmee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.*
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

internal data class HomePalette(val top:Color,val bottom:Color,val paper:Color,val ink:Color,val quiet:Color,val violet:Color,val lilac:Color)
private val dayPalette=HomePalette(Color(0xFFF3E8FB),Color(0xFFF8F0FB),Color(0xFFFFF9FF),Color(0xFF271234),Color(0xFF685578),Color(0xFF643092),Color(0xFFEDD9F8))
private val nightPalette=HomePalette(Color(0xFF25172E),Color(0xFF1D1425),Color(0xFF302039),Color(0xFFFFF5FF),Color(0xFFCCB8D7),Color(0xFFECBFFF),Color(0xFF503261))
internal val homeTitle=FontFamily(Font(R.font.pingmee_jakarta_bold,FontWeight.Bold))
internal fun pingMeePalette(dark:Boolean)=if(dark) nightPalette else dayPalette
private val cardShape=RoundedCornerShape(20.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ApprovedHomeScreen(data:AppData?,dark:Boolean,model:NativeRoot.Model){
    val palette=pingMeePalette(dark)
    val context=LocalContext.current
    // Reading configuration ties date/header rendering to locale and time-zone refreshes.
    val configuration=LocalConfiguration.current
    val rtl=LocalLayoutDirection.current==LayoutDirection.Rtl
    val locale=remember(configuration){AppLocale.locale(context)}
    val number=remember(locale){NumberFormat.getIntegerInstance(locale)}
    val zone=remember(configuration){ZoneId.systemDefault()}
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit){
        while(true){
            now=System.currentTimeMillis()
            delay(60_000L-now%60_000L)
        }
    }
    val today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val active=remember(data?.tasks){data?.tasks.orEmpty().filter{it.status!="done"}.sortedBy{it.due}}
    val daily=remember(active,today,zone){
        active.filter{Instant.ofEpochMilli(it.due).atZone(zone).toLocalDate()==today}
    }
    val eventsToday=remember(active,today,now){
        active.filter{it.eventType.isNotEmpty()&&Instant.ofEpochMilli(it.due).atZone(it.zone)
            .toLocalDate().plusDays(it.advanceDays.toLong())==Instant.ofEpochMilli(now).atZone(it.zone).toLocalDate()}
    }
    val next=remember(active,now){active.firstOrNull{it.due>=now}}
    val syncing by model.refreshing.collectAsStateWithLifecycle()
    val busy by model.busyActions.collectAsStateWithLifecycle()
    val saving by model.working.collectAsStateWithLifecycle()
    val localized=AppLocale.context(context)
    val datePattern=android.text.format.DateFormat.getBestDateTimePattern(locale,"EEEEddMMMM")
    val date=remember(today,datePattern,locale){java.time.format.DateTimeFormatter.ofPattern(datePattern,locale).format(today)}
    PullToRefreshBox(isRefreshing=syncing,onRefresh=model::sync,
        modifier=Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.top,palette.bottom)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal))){
        LazyColumn(contentPadding=PaddingValues(start=14.dp,end=14.dp,top=6.dp,bottom=16.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)){
            item {
                PingMeeBrandHeader(data,dark,model,palette)
                Text(stringResource(R.string.pm_today),color=palette.ink,fontFamily=homeTitle,fontSize=42.sp,
                    lineHeight=50.sp,modifier=Modifier.padding(top=2.dp))
                Text(date,color=palette.quiet,style=MaterialTheme.typography.titleSmall)
            }
            if(data==null)item{LinearProgressIndicator(Modifier.fillMaxWidth(),color=palette.violet)}
            item {
                val nextTask=next
                if(nextTask==null){
                    Card(shape=cardShape,colors=CardDefaults.cardColors(containerColor=palette.paper),
                        elevation=CardDefaults.cardElevation(defaultElevation=2.dp)){
                        Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                            HomeIcon(R.drawable.pm_home_bell,palette.violet,size=32)
                            Spacer(Modifier.width(12.dp))
                            Column{
                                Text(stringResource(R.string.pm_home_next),color=palette.violet,style=MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.pm_no_reminders_here),color=palette.quiet,style=MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }else Card(onClick={model.beginEditor(TaskEditor(nextTask))},
                    enabled=busy.none{it.group=="task"&&it.id==nextTask.id.toString()},
                    shape=cardShape,colors=CardDefaults.cardColors(containerColor=palette.paper),
                    elevation=CardDefaults.cardElevation(defaultElevation=3.dp)){
                    Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Text(stringResource(R.string.pm_home_next),color=palette.violet,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                            val at=Instant.ofEpochMilli(nextTask.due).atZone(zone)
                            Text(ReminderRepository.timeText(localized,at.toLocalTime()),color=palette.ink,fontFamily=homeTitle,
                                fontSize=40.sp,lineHeight=46.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                            if(at.toLocalDate()!=today)Text(ReminderRepository.dateText(localized,at.toLocalDate()),
                                color=palette.quiet,style=MaterialTheme.typography.bodySmall)
                            Text(nextTask.title,color=palette.ink,fontFamily=homeTitle,fontSize=19.sp,lineHeight=24.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Surface(color=palette.lilac,shape=CircleShape){
                                Row(Modifier.padding(horizontal=10.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                                    Box(Modifier.size(7.dp).background(priorityDot(nextTask.priority,palette.violet,dark),CircleShape))
                                    Spacer(Modifier.width(6.dp))
                                    Text(localizedOption(nextTask.priority),color=palette.ink,style=MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.size(66.dp).background(Brush.radialGradient(listOf(palette.lilac,palette.paper)),RoundedCornerShape(20.dp)),
                            contentAlignment=Alignment.Center){
                            ReminderArtwork(nextTask,taskIcon(nextTask),palette.violet,58)
                        }
                    }
                }
            }
            if(data!=null&&!data.notifications)item{
                Surface(color=if(dark)Color(0xFF402C24) else Color(0xFFFFF0D8),shape=RoundedCornerShape(12.dp)){
                    Row(Modifier.fillMaxWidth().padding(start=9.dp,end=3.dp),verticalAlignment=Alignment.CenterVertically){
                        HomeIcon(R.drawable.pm_home_bell,if(dark)Color(0xFFFFCF91) else Color(0xFF824500),size=20)
                        Text(stringResource(R.string.pm_notifications_are_off),color=palette.ink,
                            modifier=Modifier.weight(1f).padding(horizontal=7.dp),style=MaterialTheme.typography.bodySmall)
                        TextButton(onClick=model::permissions){Text(stringResource(R.string.pm_enable),color=palette.ink)}
                    }
                }
            }
            item{
                BoxWithConstraints(Modifier.fillMaxWidth()){
                    val kind=listOf(
                        HomeCount(R.string.pm_nav_tasks,R.drawable.pm_summary_tasks,daily.count{it.eventType.isEmpty()},"tasks",0xFFF0E0FC,0xFF4A305A,0xFF653590,0xFFE4BFFF),
                        HomeCount(R.string.pm_events,R.drawable.pm_summary_events,eventsToday.count{it.eventType!="Birthday"},"events",0xFFE7E7FC,0xFF31375B,0xFF434CA1,0xFFC8CBFF),
                        HomeCount(R.string.pm_home_birthdays,R.drawable.pm_summary_birthdays,eventsToday.count{it.eventType=="Birthday"},"events",0xFFE5F2E2,0xFF2F4534,0xFF226640,0xFFA4E7B9),
                        HomeCount(R.string.pm_home_important,R.drawable.pm_summary_important,daily.count{it.eventType.isEmpty()&&it.priority in setOf("High","Urgent")},"important",0xFFFBE8E8,0xFF503039,0xFF9F3549,0xFFFFB6C0))
                    val split=maxWidth<340.dp||configuration.fontScale>1.2f
                    Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
                        kind.chunked(if(split)2 else 4).forEach{group->
                            Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
                                group.forEach{tile->
                                    Card(onClick={model.openRoute(tile.route)},shape=RoundedCornerShape(14.dp),
                                        modifier=Modifier.weight(1f),
                                        colors=CardDefaults.cardColors(containerColor=Color(if(dark)tile.night else tile.light))){
                                        Column(Modifier.fillMaxWidth().heightIn(min=64.dp).padding(8.dp),
                                            verticalArrangement=Arrangement.SpaceBetween){
                                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                                Text(number.format(tile.count),color=palette.ink,fontFamily=homeTitle,fontSize=if(tile.count>=100)17.sp else 22.sp,
                                                    maxLines=1,modifier=Modifier.weight(1f))
                                                val accent=Color(if(dark)tile.nightInk else tile.lightInk)
                                                Box(Modifier.size(26.dp)
                                                    .background(accent.copy(alpha=0.10f),RoundedCornerShape(8.dp)),
                                                    contentAlignment=Alignment.Center){
                                                    HomeIcon(tile.icon,accent,size=20)
                                                }
                                            }
                                            Text(stringResource(tile.label),color=palette.quiet,
                                                style=MaterialTheme.typography.labelSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item{
                val enabled=data!=null&&!saving
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Button(onClick={model.beginEditor()},enabled=enabled,shape=RoundedCornerShape(14.dp),
                        colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF673093),contentColor=Color.White),
                        modifier=Modifier.weight(1f).heightIn(min=46.dp),contentPadding=PaddingValues(7.dp)){
                        Icon(Icons.Default.Add,null,Modifier.size(18.dp));Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.pm_home_add_task),fontWeight=FontWeight.Bold)
                    }
                    FilledTonalButton(onClick={model.beginEditor(compact=true)},enabled=enabled,shape=RoundedCornerShape(14.dp),
                        colors=ButtonDefaults.filledTonalButtonColors(containerColor=palette.lilac,contentColor=palette.ink),
                        modifier=Modifier.weight(1f).heightIn(min=46.dp),contentPadding=PaddingValues(7.dp)){
                        HomeIcon(R.drawable.pm_home_bolt,palette.violet,size=18);Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.pm_quick_add),fontWeight=FontWeight.Bold)
                    }
                }
            }
            item{
                Card(onClick={model.openRoute("utilities")},modifier=Modifier.testTag("pingmee:tab:utilities"),
                    shape=RoundedCornerShape(15.dp),colors=CardDefaults.cardColors(containerColor=palette.paper),
                    elevation=CardDefaults.cardElevation(defaultElevation=2.dp)){
                    Row(Modifier.fillMaxWidth().padding(13.dp),verticalAlignment=Alignment.CenterVertically){
                        HomeIcon(R.drawable.pm_nav_utilities,palette.violet)
                        Text(stringResource(R.string.pm_utility_home),Modifier.weight(1f).padding(horizontal=10.dp),
                            color=palette.ink,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                        Icon(painterResource(R.drawable.pm_home_chevron),null,
                            Modifier.size(20.dp).graphicsLayer{scaleX=if(rtl)-1f else 1f},tint=palette.quiet)
                    }
                }
            }
            item{
                Text(stringResource(R.string.pm_home_schedule),color=palette.ink,fontFamily=homeTitle,
                    fontSize=23.sp,lineHeight=29.sp,modifier=Modifier.padding(top=4.dp))
                if(data!=null&&daily.isEmpty())Text(stringResource(R.string.pm_no_reminders_here),
                    color=palette.quiet,modifier=Modifier.padding(top=7.dp))
            }
            items(daily,key={it.id}){task->
                val doneLabel=stringResource(R.string.pm_mark_done)
                val enabled=busy.none{it.group=="task"&&it.id==task.id.toString()}
                Card(onClick={model.beginEditor(TaskEditor(task))},enabled=enabled,shape=RoundedCornerShape(14.dp),
                    colors=CardDefaults.cardColors(containerColor=palette.paper),
                    elevation=CardDefaults.cardElevation(defaultElevation=2.dp)){
                    Row(Modifier.fillMaxWidth().padding(end=10.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={model.taskAction(task,"complete")},enabled=enabled,modifier=Modifier.semantics{contentDescription=doneLabel}){
                            Box(Modifier.size(20.dp).background(palette.lilac,CircleShape),contentAlignment=Alignment.Center){
                                Box(Modifier.size(15.dp).background(palette.paper,CircleShape))
                            }
                        }
                        ReminderArtwork(task,taskIcon(task),palette.violet,28)
                        Text(task.title,Modifier.weight(1f).padding(horizontal=8.dp,vertical=7.dp),color=palette.ink,
                            style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Surface(color=palette.lilac,shape=RoundedCornerShape(10.dp)){
                            Text(ReminderRepository.timeText(localized,Instant.ofEpochMilli(task.due).atZone(zone).toLocalTime()),
                                Modifier.padding(horizontal=8.dp,vertical=5.dp),color=palette.ink,style=MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            item {
                TextButton(onClick={model.openRoute("family")},modifier=Modifier.testTag("pingmee:tab:family")){
                    HomeIcon(R.drawable.pm_nav_family,palette.violet,size=19)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.pm_family),color=palette.violet)
                }
            }
        }
    }
}

private data class HomeCount(val label:Int,val icon:Int,val count:Int,val route:String,
                             val light:Long,val night:Long,val lightInk:Long,val nightInk:Long)

@Composable internal fun PingMeeBrandHeader(data:AppData?,dark:Boolean,model:NativeRoot.Model,palette:HomePalette){
    val accountLabel=stringResource(R.string.pm_settings)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        HomeIcon(R.drawable.pm_home_bell,palette.violet,size=29)
        Spacer(Modifier.width(7.dp))
        Text(stringResource(R.string.app_name),color=palette.ink,fontFamily=homeTitle,
            fontSize=23.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
        IconButton(onClick={model.setDark(!dark)}){
            HomeIcon(R.drawable.pm_home_moon,palette.ink,R.string.pm_dark_appearance)
        }
        IconButton(onClick=model::permissions){
            HomeIcon(R.drawable.pm_home_bell,palette.ink,R.string.pm_home_notifications)
        }
        IconButton(onClick={model.openRoute("settings")},modifier=Modifier.semantics{contentDescription=accountLabel}){
            ProfileAvatar(data?.takeIf{it.signedIn}?.email.orEmpty(),36.dp,palette.lilac,palette.ink)
        }
    }
}

@Composable private fun HomeIcon(id:Int,color:Color,label:Int?=null,size:Int=22){
    Icon(painterResource(id),label?.let{stringResource(it)},Modifier.size(size.dp),tint=color)
}

private fun taskIcon(task:NativeTask):Int=when{
    task.eventType=="Birthday"->R.drawable.pm_home_cake
    task.eventType.isNotEmpty()->R.drawable.pm_nav_events_approved
    task.category in setOf("Work","Study") -> R.drawable.pm_home_bag
    task.category=="Health" -> R.drawable.pm_home_health
    task.category=="Bills" -> R.drawable.pm_nav_tasks_approved
    task.category=="Personal" -> R.drawable.pm_home_profile
    else->R.drawable.pm_home_bell
}

private fun priorityDot(priority:String,fallback:Color,dark:Boolean):Color=when(priority){
    "Urgent"->if(dark)Color(0xFFFFACAF) else Color(0xFFBD2234)
    "High"->if(dark)Color(0xFFFFCF91) else Color(0xFFA45714)
    else->fallback
}
