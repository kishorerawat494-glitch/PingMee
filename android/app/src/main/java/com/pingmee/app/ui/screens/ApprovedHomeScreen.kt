package com.pingmee.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.theme.LocalPingMeeLayout
import com.pingmee.app.ui.theme.pingMeeColors
import com.pingmee.app.ui.theme.scaleCardText
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.LocalFloatingTabsInset
import com.pingmee.app.ui.data.*
import com.pingmee.app.ui.theme.PingMeeDisplayFont
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

internal data class HomePalette(val top:Color,val bottom:Color,val paper:Color,val ink:Color,val quiet:Color,val violet:Color,val lilac:Color)
private fun homePalette(dark: Boolean): HomePalette {
    val colors = pingMeeColors(dark)
    return HomePalette(
        top = if (dark) colors.surfaceContainerLow else colors.surfaceContainer,
        bottom = colors.background, paper = colors.surface, ink = colors.onSurface,
        quiet = colors.onSurfaceVariant, violet = colors.primary, lilac = colors.primaryContainer
    )
}
private val dayPalette = homePalette(false)
private val nightPalette = homePalette(true)

internal val homeTitle=PingMeeDisplayFont
internal fun pingMeePalette(dark:Boolean)=if(dark) nightPalette else dayPalette
private val cardShape=RoundedCornerShape(20.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ApprovedHomeScreen(data:AppData?,dark:Boolean,model:NativeRoot.Model){
    val palette=pingMeePalette(dark)
    val layout=LocalPingMeeLayout.current
    val context=LocalContext.current
    // Reading configuration ties date/header rendering to locale and time-zone refreshes.
    val configuration=LocalConfiguration.current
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
    val next=remember(active,today,zone){active.firstOrNull{Instant.ofEpochMilli(it.due).atZone(zone).toLocalDate()>=today}}
    val syncing by model.refreshing.collectAsStateWithLifecycle()
    val busy by model.busyActions.collectAsStateWithLifecycle()
    val undo by model.homeUndo.collectAsStateWithLifecycle()
    val localized=AppLocale.context(context)
    val datePattern=android.text.format.DateFormat.getBestDateTimePattern(locale,"EEEEddMMMM")
    val date=remember(today,datePattern,locale){java.time.format.DateTimeFormatter.ofPattern(datePattern,locale).format(today)}
    PullToRefreshBox(isRefreshing=syncing,onRefresh=model::sync,
        modifier=Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.top,palette.bottom)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal))){
        LazyColumn(modifier=Modifier.testTag("pingmee:home:list"),
            contentPadding=PaddingValues(start=layout.homeGutter.dp,end=layout.homeGutter.dp,top=6.dp,bottom=16.dp + LocalFloatingTabsInset.current),
            verticalArrangement=Arrangement.spacedBy(10.dp)){
            item {
                PingMeeBrandHeader(data,dark,model,palette)
                PingMeePageHeading(stringResource(R.string.pm_today),Modifier.padding(top=2.dp),palette.ink)
                Text(date,color=palette.quiet,style=MaterialTheme.typography.titleSmall)
            }
            if(data.hasAlarmAccessWarning()) item { AlarmAccessWarnings(data,palette) }
            if(data==null)item{LinearProgressIndicator(Modifier.fillMaxWidth(),color=palette.violet)}
            if (data != null) item {
                val nextTask=next
                val textScale=layout.heroTextScale
                if(nextTask==null){
                    Card(modifier=Modifier.fillMaxWidth(),shape=cardShape,colors=CardDefaults.cardColors(containerColor=palette.paper),
                        elevation=CardDefaults.cardElevation(defaultElevation=2.dp)){
                        Row(Modifier.fillMaxWidth().heightIn(min=layout.emptyReminderMinHeight.dp).padding(18.dp),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(56.dp).background(palette.lilac,RoundedCornerShape(16.dp)),contentAlignment=Alignment.Center){
                                HomeIcon(R.drawable.pm_home_bell,palette.violet,size=30)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column{
                                Text(stringResource(R.string.pm_home_next),color=palette.violet,style=MaterialTheme.typography.titleMedium.scaleCardText(textScale))
                                Text(stringResource(R.string.pm_home_no_next_reminder),color=palette.ink,style=MaterialTheme.typography.bodyMedium.scaleCardText(textScale))
                            }
                        }
                    }
                }else Card(modifier=Modifier.fillMaxWidth(),shape=cardShape,colors=CardDefaults.cardColors(containerColor=palette.paper)){
                    val at=Instant.ofEpochMilli(nextTask.due).atZone(zone)
                    val category=if(nextTask.eventType.isEmpty())nextTask.category else nextTask.eventType
                    Column(Modifier.fillMaxWidth().heightIn(min=layout.reminderMinHeight.dp).padding(horizontal=16.dp,vertical=13.dp),
                        verticalArrangement=Arrangement.spacedBy(7.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            HomeIcon(R.drawable.pm_home_bell,palette.violet,size=15)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.pm_home_next),Modifier.weight(1f),color=palette.violet,
                                style=MaterialTheme.typography.labelLarge.scaleCardText(textScale),fontWeight=FontWeight.Bold)
                            HomePriority(nextTask.priority,palette,dark,textScale)
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                Text(nextTask.title,color=palette.ink,fontFamily=homeTitle,fontWeight=FontWeight.Bold,
                                    fontSize=(22f*textScale).sp,lineHeight=(25f*textScale).sp,maxLines=3,overflow=TextOverflow.Ellipsis)
                                HomeMetaPill(ReminderRepository.timeText(localized,at.toLocalTime())+" · "+
                                    ReminderRepository.dateText(localized,at.toLocalDate()),palette,textScale)
                                val categoryText=homeCategoryLabel(category)
                                val repeatText=if(nextTask.repeat!="Once")localizedOption(nextTask.repeat) else null
                                Text(listOfNotNull(categoryText,repeatText,nextTask.notes.takeIf{it.isNotBlank()}).joinToString(" · "),color=palette.quiet,style=MaterialTheme.typography.bodySmall.scaleCardText(textScale),
                                    maxLines=2,overflow=TextOverflow.Ellipsis)
                            }
                            Box(Modifier.size(layout.reminderArtwork.dp).background(palette.lilac,RoundedCornerShape(18.dp)),
                                contentAlignment=Alignment.Center){
                                ReminderArtwork(nextTask,palette.violet,(layout.reminderArtwork*.64f).toInt())
                            }
                        }
                        TextButton(onClick={model.beginEditor(TaskEditor(nextTask))},enabled=busy.none{it.group=="task"&&it.id==nextTask.id.toString()},
                            modifier=Modifier.align(Alignment.End)){
                            Text(stringResource(R.string.pm_view_reminder),color=palette.violet)
                        }
                    }
                }
            }
            if(data!=null&&!data.notifications)item { NotificationPermissionBanner(model,palette) }
            item{
                Column(Modifier.fillMaxWidth()){
                    val counts=listOf(
                        HomeCount(R.string.pm_nav_tasks,R.drawable.pm_summary_tasks,daily.count{it.eventType.isEmpty()},"tasks"),
                        HomeCount(R.string.pm_events,R.drawable.pm_summary_events,active.count{it.eventType=="Event"},"events"),
                        HomeCount(R.string.pm_home_birthdays,R.drawable.pm_summary_birthdays,active.count{it.eventType=="Birthday"},"events"),
                        HomeCount(R.string.pm_home_important,R.drawable.pm_summary_important,active.count{it.priority in setOf("High","Urgent")},"important"))
                    Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                        counts.chunked(layout.summaryColumns).forEach{group->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                group.forEach{tile->
                                    Card(onClick={
                                        when(tile.label){
                                            R.string.pm_home_birthdays->model.openOccasions("Birthday")
                                            R.string.pm_events->model.openOccasions("Event")
                                            else->model.openRoute(tile.route)
                                        }
                                    },shape=RoundedCornerShape(13.dp),
                                        modifier=Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=palette.paper),
                                        border=androidx.compose.foundation.BorderStroke(1.dp,palette.lilac)){
                                        Column(Modifier.fillMaxWidth().heightIn(min=layout.summaryMinHeight.dp).padding(7.dp),
                                            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                                            Text(number.format(tile.count),color=palette.ink,fontFamily=homeTitle,
                                                fontSize=((if(tile.count>=100)20f else 26f)*layout.summaryTextScale).sp,fontWeight=FontWeight.Bold,maxLines=1)
                                            Spacer(Modifier.height(4.dp))
                                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)){
                                                HomeIcon(tile.icon,palette.violet,size=16)
                                                Text(stringResource(tile.label),color=palette.quiet,
                                                    style=MaterialTheme.typography.labelSmall.scaleCardText(layout.summaryTextScale),maxLines=2,overflow=TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item{
                val enabled=data!=null&&busy.none{it.group=="editor"}
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    HomeShortcut(R.string.pm_home_add_task,R.drawable.pm_card_add_task,palette,Modifier.weight(1f),enabled,true){model.beginEditor()}
                    HomeShortcut(R.string.pm_quick_add,R.drawable.pm_home_bolt,palette,Modifier.weight(1f),enabled){model.beginEditor(compact=true)}
                    HomeShortcut(R.string.pm_utility_home,R.drawable.pm_nav_utilities,palette,Modifier.weight(1f).testTag("pingmee:tab:utilities")){model.openRoute("utilities")}
                }
            }
            item{
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(stringResource(R.string.pm_home_schedule),Modifier.weight(1f),color=palette.ink,fontFamily=homeTitle,
                        fontSize=19.sp,lineHeight=24.sp,fontWeight=FontWeight.Bold)
                    TextButton(onClick={model.openRoute("tasks")}){Text(stringResource(R.string.pm_view_all),color=palette.violet)}
                }
                if(data!=null&&daily.isEmpty())Text(stringResource(R.string.pm_no_reminders_here),color=palette.quiet)
            }
            if(undo?.scope==data?.scope&&undo!=null)item{
                Surface(color=palette.lilac,shape=RoundedCornerShape(12.dp)){
                    Row(Modifier.fillMaxWidth().padding(start=10.dp,end=2.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(stringResource(R.string.pm_marked_done),Modifier.weight(1f),color=palette.ink)
                        TextButton(onClick=model::undoHome){Text(stringResource(R.string.pm_undo_save))}
                    }
                }
            }
            items(daily,key={it.id}){task->
                val enabled=busy.none{it.group=="task"&&it.id==task.id.toString()}
                StandaloneReminderCard(task,palette,dark,enabled,
                    ReminderRepository.timeText(localized,Instant.ofEpochMilli(task.due).atZone(zone).toLocalTime()),
                    {model.beginEditor(TaskEditor(task))},{model.completeOnHome(task)})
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

private data class HomeCount(val label:Int,val icon:Int,val count:Int,val route:String)

@Composable private fun HomeShortcut(label:Int,icon:Int,p:HomePalette,modifier:Modifier,
    enabled:Boolean=true,primary:Boolean=false,action:()->Unit){
    val textScale=LocalPingMeeLayout.current.shortcutTextScale
    Card(onClick=action,enabled=enabled,modifier=modifier,shape=RoundedCornerShape(13.dp),
        colors=CardDefaults.cardColors(containerColor=if(primary)p.lilac else p.paper),
        border=androidx.compose.foundation.BorderStroke(1.dp,p.lilac)){
        Column(Modifier.fillMaxWidth().heightIn(min=LocalPingMeeLayout.current.shortcutMinHeight.dp).padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.Center){
            Box(Modifier.size(32.dp).background(p.lilac,RoundedCornerShape(8.dp)),contentAlignment=Alignment.Center){
                HomeIcon(icon,p.violet,size=20)
            }
            Text(stringResource(label),color=p.ink,style=MaterialTheme.typography.labelMedium.scaleCardText(textScale),
                fontWeight=FontWeight.Bold,textAlign=androidx.compose.ui.text.style.TextAlign.Center,maxLines=2)
        }
    }
}

@Composable internal fun HomeMetaPill(label:String,p:HomePalette,textScale:Float=1f){
    Surface(shape=RoundedCornerShape(6.dp),color=p.lilac){
        Text(label,Modifier.padding(horizontal=6.dp,vertical=3.dp),color=p.violet,style=MaterialTheme.typography.labelSmall.scaleCardText(textScale))
    }
}
@Composable internal fun HomePriority(priority:String,p:HomePalette,dark:Boolean,textScale:Float=1f){
    if(priority=="High"||priority=="Urgent"){
        val accent=priorityDot(priority,p.violet,dark)
        Surface(shape=RoundedCornerShape(6.dp),color=accent.copy(alpha=.13f)){
            Text(localizedOption(priority),Modifier.padding(horizontal=5.dp,vertical=2.dp),color=accent,
                style=MaterialTheme.typography.labelSmall.scaleCardText(textScale))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun StandaloneReminderCard(task:NativeTask,palette:HomePalette,dark:Boolean,enabled:Boolean,
    time:String,edit:()->Unit,done:(()->Unit)?){
    val textScale=LocalPingMeeLayout.current.heroTextScale
    val category=if(task.eventType.isEmpty())task.category else task.eventType
    Card(onClick=edit,enabled=enabled,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(15.dp),
        colors=CardDefaults.cardColors(containerColor=palette.paper),
        border=androidx.compose.foundation.BorderStroke(1.dp,palette.lilac)){
        Row(Modifier.fillMaxWidth().heightIn(min=70.dp).padding(horizontal=10.dp,vertical=9.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Box(Modifier.size(46.dp).background(palette.lilac,RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center){
                ReminderArtwork(task,palette.violet,29)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                Text(task.title,color=palette.ink,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleSmall.scaleCardText(textScale),
                    maxLines=3,overflow=TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(5.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                    HomeMetaPill(time,palette,textScale)
                    Text(homeCategoryLabel(category),color=palette.quiet,style=MaterialTheme.typography.labelSmall.scaleCardText(textScale))
                    HomePriority(task.priority,palette,dark,textScale)
                }
            }
            if(done!=null) FilledTonalIconButton(onClick=done,enabled=enabled,modifier=Modifier.size(48.dp),
                colors=IconButtonDefaults.filledTonalIconButtonColors(containerColor=palette.lilac,contentColor=palette.violet)){
                val doneLabel=stringResource(R.string.pm_mark_done)
                Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.semantics{contentDescription=doneLabel}){
                    Icon(Icons.Default.Check,null,Modifier.size(15.dp))
                    Text(stringResource(R.string.pm_done),style=MaterialTheme.typography.labelSmall.scaleCardText(textScale),maxLines=1)
                }
            }
        }
    }
}

@Composable internal fun PingMeeBrandHeader(data:AppData?,dark:Boolean,model:NativeRoot.Model,palette:HomePalette){
    val accountLabel=stringResource(R.string.pm_settings)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Image(painterResource(R.drawable.pm_approved_brand_bell),null,Modifier.size(41.dp))
        Spacer(Modifier.width(5.dp))
        val appName=stringResource(R.string.app_name)
        val wordmark=buildAnnotatedString {
            val lead=appName.removeSuffix("Mee")
            append(lead)
            if(lead!=appName)withStyle(SpanStyle(color=palette.violet)){append("Mee")}
        }
        Text(wordmark,color=palette.ink,fontFamily=homeTitle,fontWeight=FontWeight.Bold,letterSpacing=(-1.1f).sp,
            fontSize=27.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f),
            style=MaterialTheme.typography.titleLarge.copy(textDirection=TextDirection.Ltr))
        IconButton(onClick={model.openRoute("notifications")},modifier=Modifier.testTag("pingmee:inbox:open")){
            HomeIcon(R.drawable.pm_home_bell,palette.ink,R.string.pm_home_notifications)
        }
        IconButton(onClick={model.openRoute("settings")},modifier=Modifier.semantics{contentDescription=accountLabel}){
            ProfileAvatar(data?.takeIf{it.signedIn}?.email.orEmpty(),40.dp,palette.lilac,palette.ink)
        }
    }
}

@Composable private fun HomeIcon(id:Int,color:Color,label:Int?=null,size:Int=22){
    Icon(painterResource(id),label?.let{stringResource(it)},Modifier.size(size.dp),tint=color)
}

@Composable private fun homeCategoryLabel(value:String):String=when(value){
    "Event"->stringResource(R.string.pm_event)
    "Birthday"->stringResource(R.string.pm_birthday)
    "Anniversary"->stringResource(R.string.pm_anniversary)
    else->localizedOption(value)
}

private fun priorityDot(priority:String,fallback:Color,dark:Boolean):Color=when(priority){
    "Urgent"->if(dark)Color(0xFFFFACAF) else Color(0xFFBD2234)
    "High"->if(dark)Color(0xFFFFCF91) else Color(0xFFA45714)
    else->fallback
}

@Composable internal fun NotificationPermissionBanner(model:NativeRoot.Model,palette:HomePalette){
    Surface(shape=RoundedCornerShape(14.dp),color=palette.lilac,modifier=Modifier.fillMaxWidth()){
        Row(Modifier.padding(start=10.dp,end=5.dp),verticalAlignment=Alignment.CenterVertically){
            HomeIcon(R.drawable.pm_home_bell,palette.violet,size=20)
            Text(stringResource(R.string.pm_allow_reminder_notifications),Modifier.weight(1f).padding(horizontal=8.dp),
                color=palette.ink,style=MaterialTheme.typography.bodySmall)
            TextButton(onClick=model::permissions){
                Text(stringResource(R.string.pm_enable_alerts),color=palette.violet)
            }
        }
    }
}
