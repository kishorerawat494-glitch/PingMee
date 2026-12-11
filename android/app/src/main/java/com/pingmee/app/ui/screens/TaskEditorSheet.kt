package com.pingmee.app.ui.screens

import com.pingmee.app.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pingmee.app.ui.data.*

@OptIn(ExperimentalMaterial3Api::class,ExperimentalLayoutApi::class)
@Composable fun TaskEditorSheet(seed:TaskEditor, members:List<Member>,busy:Boolean,onDismiss:()->Unit,onSave:(TaskEditor)->Unit,compact:Boolean=false,alarmData:AppData?=null,dark:Boolean=false){
    var d by remember(seed){mutableStateOf(if(EventDefaults.requiresYearly(seed.eventType))seed.copy(repeat="Yearly") else seed)}
    val event=d.eventType.isNotEmpty()
    var expanded by remember(seed,compact){mutableStateOf(!compact||event)}
    val state=rememberModalBottomSheetState(skipPartiallyExpanded=true)
    ModalBottomSheet(onDismissRequest={if(!busy)onDismiss()},sheetState=state){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp).imePadding().padding(bottom=24.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)){
            PingMeePageHeading(stringResource(if(event){if(d.existing!=null)R.string.pm_edit_event else R.string.pm_add_event} else {if(d.existing!=null)R.string.pm_edit_reminder else if(compact&&!expanded)R.string.pm_home_quick_editor else R.string.pm_new_reminder}))
            AlarmAccessWarnings(alarmData,pingMeePalette(dark))
            if (d.existing == null && compact) {
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    (listOf("") + ReminderRepository.eventTypes).forEach { kind ->
                        FilterChip(selected=d.eventType==kind,enabled=!busy,onClick={
                            if (kind!=d.eventType) {
                                d=d.copy(eventType=kind,repeat=if(kind.isEmpty())"Once" else EventDefaults.repeatFor(kind),
                                    member=null,alarm=kind.isEmpty(),advanceDays=0)
                            }
                        },label={ Text(stringResource(editorKindLabel(kind))) })
                    }
                }
            }
            OutlinedTextField(enabled=!busy,value=d.title,onValueChange={if(it.length<=120)d=d.copy(title=it)},label={Text(stringResource(R.string.pm_task_title))},singleLine=true,modifier=Modifier.fillMaxWidth())
            if(expanded)OutlinedTextField(enabled=!busy,value=d.notes,onValueChange={if(it.length<=1000)d=d.copy(notes=it)},label={Text(stringResource(R.string.pm_notes))},minLines=2,modifier=Modifier.fillMaxWidth())
            ReminderDateTimePicker(
                date=d.day, time=d.time, onDate={d=d.copy(day=it)}, onTime={d=d.copy(time=it)}, enabled=!busy
            )
            if(expanded){
            if(event&&!compact)FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                ReminderRepository.eventTypes.forEach { kind ->
                    val label=editorKindLabel(kind)
                    FilterChip(selected=d.eventType==kind,enabled=!busy,onClick={
                        if(d.eventType!=kind)d=d.copy(eventType=kind,
                            repeat=EventDefaults.repeatAfterKindChange(kind,d.repeat,d.existing!=null))
                    },label={Text(stringResource(label))})
                }
            }
            Text(stringResource(R.string.pm_repeat),style=MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){(if(EventDefaults.requiresYearly(d.eventType))listOf("Yearly") else if(event)listOf("Once","Yearly") else ReminderRepository.repeats).forEach{v->
                FilterChip(selected=d.repeat==v,enabled=!busy&&d.member==null,onClick={d=d.copy(repeat=v)},label={Text(localizedOption(v))})
            }}
            if(event){
                Text(stringResource(R.string.pm_advance_alert),style=MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    ReminderRepository.eventAdvance.forEach{v ->
                        val label=when(v){1->R.string.pm_one_day_before;3->R.string.pm_three_days_before;7->R.string.pm_one_week_before;else->R.string.pm_on_the_day}
                        FilterChip(selected=d.advanceDays==v,enabled=!busy,onClick={d=d.copy(advanceDays=v)},label={Text(stringResource(label))})
                    }
                }
            }else{
            Text(stringResource(R.string.pm_priority),style=MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){ReminderRepository.priorities.forEach{v->
                FilterChip(selected=d.priority==v,enabled=!busy,onClick={d=d.copy(priority=v)},label={Text(localizedOption(v))})
            }}
            Text(stringResource(R.string.pm_category),style=MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){ReminderRepository.categories.forEach{v->
                FilterChip(selected=d.category==v,enabled=!busy,onClick={d=d.copy(category=v)},label={Text(localizedOption(v))})
            }}
            if(d.existing==null&&members.isNotEmpty()){
                Text(stringResource(R.string.pm_assign_to),style=MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    FilterChip(selected=d.member==null,enabled=!busy,onClick={d=d.copy(member=null)},label={Text(stringResource(R.string.pm_me))})
                    members.forEach{m->FilterChip(selected=d.member==m,enabled=!busy,onClick={d=d.copy(member=m,repeat="Once")},label={Text(m.name)})}
                }
            }
            if(d.member==null)Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){Switch(checked=d.alarm,enabled=!busy,onCheckedChange={d=d.copy(alarm=it)});Text(stringResource(R.string.pm_alarm_mode),Modifier.padding(top=12.dp))}
            }
            }else{
                TextButton(onClick={expanded=true},enabled=!busy){Text(stringResource(R.string.pm_home_full_editor))}
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(onClick={onSave(d)},enabled=!busy&&d.title.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text(stringResource(if(event)R.string.pm_save_event else if(d.member!=null)R.string.pm_assign_reminder else R.string.pm_save_reminder))}
        }
    }
}

private fun editorKindLabel(kind: String) = when (kind) {
    "Birthday" -> R.string.pm_birthday
    "Anniversary" -> R.string.pm_anniversary
    "Other" -> R.string.pm_other
    "Event" -> R.string.pm_event
    else -> R.string.pm_nav_tasks
}
