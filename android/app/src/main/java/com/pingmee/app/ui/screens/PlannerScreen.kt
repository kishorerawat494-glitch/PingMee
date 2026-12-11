package com.pingmee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.LocalFloatingTabsInset
import com.pingmee.app.ui.data.*
import kotlinx.coroutines.delay
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PlannerScreen(data:AppData?,model:NativeRoot.Model,back:()->Unit,eventsEntry:Boolean=false){
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val dark=prefs.dark
    if(eventsEntry){
        EventsScreen(data,dark,model)
        return
    }
    val palette=pingMeePalette(dark)
    val rtl=LocalLayoutDirection.current==LayoutDirection.Rtl
    val context=LocalContext.current
    val config=LocalConfiguration.current
    val locale=remember(context,config){AppLocale.locale(context)}
    val numbers=remember(locale){NumberFormat.getIntegerInstance(locale)}
    val zone=ZoneId.systemDefault()
    var today by remember(zone){mutableStateOf(LocalDate.now(zone))}
    LaunchedEffect(zone){
        while(true){
            today=LocalDate.now(zone)
            delay(60_000L-System.currentTimeMillis()%60_000L)
        }
    }
    var selectedDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var monthly by rememberSaveable { mutableStateOf(false) }
    val selected=LocalDate.ofEpochDay(selectedDay)
    val firstDay=WeekFields.of(locale).firstDayOfWeek
    fun weekStart(day:LocalDate)=day.minusDays(((day.dayOfWeek.value-firstDay.value+7)%7).toLong())
    val month=YearMonth.from(selected)
    val calendarDays=remember(selected,monthly,firstDay){
        val start=if(monthly)weekStart(month.atDay(1)) else weekStart(selected)
        val count=if(monthly)((month.atEndOfMonth().toEpochDay()-start.toEpochDay())/7+1).toInt()*7 else 7
        List(count){start.plusDays(it.toLong())}
    }
    val heading=remember(locale){DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale,"MMMM y"),locale)}
    val days=remember(locale){DateTimeFormatter.ofPattern("EEEEE",locale)}
    val taskGroups=remember(data?.tasks,zone){
        data?.tasks.orEmpty().filter { it.status!="done" }.sortedBy { it.due }.groupBy{
            Instant.ofEpochMilli(it.due).atZone(zone).toLocalDate()
        }
    }
    val actions by model.busyActions.collectAsStateWithLifecycle()
    val refreshing by model.refreshing.collectAsStateWithLifecycle()
    PullToRefreshBox(isRefreshing=refreshing,onRefresh=model::sync,
        modifier=Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.top,palette.bottom)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal))){
        LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,top=6.dp,bottom=24.dp + LocalFloatingTabsInset.current),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            item {
                PingMeeBrandHeader(data,dark,model,palette)
                PingMeePageHeading(stringResource(R.string.pm_planner),color=palette.ink)
                Text(stringResource(R.string.pm_planner_subtitle),color=palette.quiet)
            }
            item {
                Surface(shape=RoundedCornerShape(20.dp),color=palette.paper,modifier=Modifier.fillMaxWidth()){
                    Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            FilterChip(!monthly,{monthly=false},{Text(stringResource(R.string.pm_calendar_week))})
                            FilterChip(monthly,{monthly=true},{Text(stringResource(R.string.pm_calendar_month))})
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick={selectedDay=today.toEpochDay()}){Text(stringResource(R.string.pm_today))}
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            IconButton(onClick={selectedDay=(if(monthly)selected.minusMonths(1) else selected.minusWeeks(1)).toEpochDay()}){
                                Icon(Icons.Filled.KeyboardArrowLeft,stringResource(R.string.pm_calendar_previous),Modifier.scale(if(rtl)-1f else 1f,1f))
                            }
                            val range=if(monthly)heading.format(selected) else {
                                val start=ReminderRepository.dateText(context,calendarDays.first())
                                val end=ReminderRepository.dateText(context,calendarDays.last())
                                "$start – $end"
                            }
                            Text(range,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=palette.ink)
                            IconButton(onClick={selectedDay=(if(monthly)selected.plusMonths(1) else selected.plusWeeks(1)).toEpochDay()}){
                                Icon(Icons.Filled.KeyboardArrowRight,stringResource(R.string.pm_calendar_next),Modifier.scale(if(rtl)-1f else 1f,1f))
                            }
                        }
                        Row(Modifier.fillMaxWidth()){
                            calendarDays.take(7).forEach { day->
                                Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Text(days.format(day),color=palette.quiet)}
                            }
                        }
                        calendarDays.chunked(7).forEach { week->
                            Row(Modifier.fillMaxWidth()){
                                week.forEach { day->
                                    val chosen=day==selected
                                    val count=taskGroups[day]?.size ?: 0
                                    val dateLabel=ReminderRepository.dateText(context,day)
                                    val reminderLabel=if(count>0)pluralStringResource(R.plurals.pm_reminder_count,count,count) else null
                                    val cellDescription=listOfNotNull(dateLabel,reminderLabel).joinToString(" · ")
                                    Surface(onClick={selectedDay=day.toEpochDay()},modifier=Modifier.weight(1f).heightIn(min=48.dp)
                                        .semantics { this.selected=chosen; contentDescription=cellDescription },
                                        shape=RoundedCornerShape(10.dp),color=if(chosen)palette.lilac else palette.paper){
                                        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                                            Text(numbers.format(day.dayOfMonth),color=if(chosen)palette.violet else if(monthly&&YearMonth.from(day)!=month)palette.quiet else palette.ink,
                                                fontWeight=if(chosen||day==today)FontWeight.Bold else FontWeight.Normal)
                                            if(count>0){
                                                Text(numbers.format(count),color=palette.violet,style=MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(ReminderRepository.dateText(context,selected),Modifier.weight(1f),color=palette.ink,
                        fontFamily=homeTitle,style=MaterialTheme.typography.titleLarge)
                    IconButton(onClick={model.beginEditor(TaskEditor(day=selected))}){
                        Icon(Icons.Default.Add,stringResource(R.string.pm_home_add_task),tint=palette.violet)
                    }
                }
            }
            if(data==null)item{ LinearProgressIndicator(Modifier.fillMaxWidth(),color=palette.violet) }
            else if(taskGroups[selected].isNullOrEmpty())item{ Text(stringResource(R.string.pm_no_reminders_here),color=palette.quiet) }
            items(taskGroups[selected].orEmpty(),key={it.id}){ task->
                val busy=actions.any{it.group=="task"&&it.id==task.id.toString()}
                val date=Instant.ofEpochMilli(task.due).atZone(zone)
                val finish:(()->Unit)?=if(task.status=="done")null else ({ model.taskAction(task,"complete") })
                StandaloneReminderCard(task,palette,dark,!busy,
                    ReminderRepository.timeText(context,date.toLocalTime()),
                    { model.beginEditor(TaskEditor(task)) },finish)
            }
            item {
                OutlinedButton(onClick={model.openRoute("reschedule")},modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.pm_reschedule))
                }
            }
        }
    }
}
