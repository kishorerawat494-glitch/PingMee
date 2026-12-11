package com.pingmee.app.ui.screens

import com.pingmee.app.R
import com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver
import androidx.compose.ui.res.stringResource

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDateTime
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.*
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun FamilyScreen(app:AppData?,state:NativeRoot.Families,model:NativeRoot.Model,back:()->Unit){
    val context=LocalContext.current
    var mode by remember(app?.scope){mutableStateOf("")}
    var text by remember(app?.scope){mutableStateOf("")}
    var changeMember by remember(app?.scope){mutableStateOf<Member?>(null)}
    val selectedReminder by model.sharedDetail.collectAsStateWithLifecycle()
    val attribution by model.familyAttribution.collectAsStateWithLifecycle()
    val actions by model.busyActions.collectAsStateWithLifecycle()
    fun familyBusy(id:String)=actions.any{it.group=="family"&&(it.id.isEmpty()||it.id==id)}
    val reminderId=selectedReminder?.id
    var pendingAction by remember(app?.scope,reminderId){mutableStateOf("")}
    var rescheduleAt by remember(app?.scope,reminderId){mutableStateOf<LocalDateTime?>(null)}
    var removeMember by remember(app?.scope){mutableStateOf<Member?>(null)}
    var received by remember(app?.scope){mutableStateOf(true)}
    val group=state.selected
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val palette=pingMeePalette(prefs.dark)
    val photoBusy=actions.any{it.group=="familyPhoto"&&it.id==group?.id}
    val scope=app?.takeIf{it.signedIn}?.scope
    var familySpoken by remember(scope){mutableStateOf(scope?.let{
        FamilyAlarmReceiver.spokenEnabled(context,it.owner)
    } == true)}
    val cover=if(group==null) null else rememberFamilyImage(scope,group.id,null,state.mediaRevision,model)
    var coverSheet by remember(scope,group?.id){mutableStateOf(false)}
    var confirmCoverRemoval by remember(scope,group?.id){mutableStateOf(false)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { model.finishFamilyCoverPick(it) }
    val clipboard=LocalClipboardManager.current
    val cardShape=RoundedCornerShape(18.dp)
    val colors=MaterialTheme.colorScheme
    val visibleShared=remember(state.tasks, received) {
        state.tasks.filter { it.direction == if (received) "received" else "sent" }
    }
    val addColor=ButtonDefaults.buttonColors(containerColor=colors.primary, contentColor=colors.onPrimary)
    Scaffold(containerColor=palette.top,topBar={CenterAlignedTopAppBar(
        title={PingMeePageHeading(stringResource(R.string.pm_family),color=palette.ink)},
        colors=TopAppBarDefaults.topAppBarColors(containerColor=palette.top),
        navigationIcon={IconButton(onClick={if(group!=null) model.loadFamily(null) else back()}){
            Icon(painterResource(R.drawable.pm_profile_back),stringResource(R.string.pm_back),tint=palette.ink)
        }},
        actions={if(app?.signedIn==true)TextButton(onClick={model.loadFamily()}){
            Text(stringResource(R.string.pm_refresh),color=palette.violet)
        }})}){padding->
        LazyColumn(Modifier.padding(padding).fillMaxSize().background(Brush.verticalGradient(listOf(palette.top,palette.bottom))),
            contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            if(app?.signedIn!=true)item{
                Card(shape=cardShape,colors=CardDefaults.cardColors(containerColor=palette.paper),modifier=Modifier.fillMaxWidth()){
                    Column(Modifier.fillMaxWidth().padding(22.dp),horizontalAlignment=Alignment.CenterHorizontally,
                        verticalArrangement=Arrangement.spacedBy(10.dp)){
                        UtilityReviewIcon(R.drawable.pm_nav_family)
                        Text(stringResource(R.string.pm_family), fontFamily=homeTitle,
                            style=MaterialTheme.typography.headlineSmall, color=palette.ink)
                        Text(stringResource(R.string.pm_sign_in_to_join_a_family_and_assign_reminders),
                            color=palette.ink,style=MaterialTheme.typography.bodyLarge)
                        Button(onClick={model.openRoute("settings")},colors=addColor,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(R.string.pm_account_settings))
                        }
                    }
                }
            } else {
                if(state.loading||actions.any{it.group=="family"})item{LinearProgressIndicator(Modifier.fillMaxWidth(),color=palette.violet)}
                if(group==null){
                    item {
                        UtilityReviewCard {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                Text(stringResource(R.string.pm_family_spoken_toggle), modifier=Modifier.weight(1f),color=palette.ink)
                                Switch(checked=familySpoken,onCheckedChange={desired->
                                    scope?.let{if(FamilyAlarmReceiver.setSpokenEnabled(context,it.owner,desired)) familySpoken=desired}
                                })
                            }
                        }
                    }
                    item{
                        Card(shape=cardShape,colors=CardDefaults.cardColors(containerColor=palette.lilac),modifier=Modifier.fillMaxWidth()){
                            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                Text(stringResource(R.string.pm_family_reminders_header),fontFamily=homeTitle,style=MaterialTheme.typography.titleLarge,color=palette.ink)
                                Text(stringResource(R.string.pm_family_reminders_caption),color=palette.quiet)
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    Button(onClick={text="";mode="create"},enabled=!familyBusy("create"),modifier=Modifier.weight(1f),colors=addColor){
                                        Text(stringResource(R.string.pm_create_family))
                                    }
                                    OutlinedButton(onClick={text="";mode="join"},enabled=!familyBusy("join"),modifier=Modifier.weight(1f)){
                                        Text(stringResource(R.string.pm_join_with_code))
                                    }
                                }
                            }
                        }
                    }
                    item{Text(stringResource(R.string.pm_family_your_groups),fontFamily=homeTitle,color=palette.ink,
                        style=MaterialTheme.typography.titleMedium)}
                    items(state.groups,key={it.id}){g->
                        val thumbnail=rememberFamilyImage(scope,g.id,null,state.mediaRevision,model)
                        Card(onClick={model.loadFamily(g,false)},modifier=Modifier.fillMaxWidth(),shape=cardShape,
                            colors=CardDefaults.cardColors(containerColor=palette.paper)){
                            Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                                FamilyAvatar(thumbnail,g.label,palette,isGroup=true)
                                Column(Modifier.weight(1f)){
                                    Text(g.label,fontWeight=FontWeight.Bold,color=palette.ink)
                                    Text(stringResource(if(g.owned)R.string.pm_owner else R.string.pm_member),color=palette.violet,style=MaterialTheme.typography.labelMedium)
                                }
                                Icon(painterResource(R.drawable.pm_home_chevron),null,tint=palette.quiet)
                            }
                        }
                    }
                    if(!state.loading&&state.groups.isEmpty())item{Text(stringResource(R.string.pm_no_family_groups_yet),color=palette.quiet)}
                    item{
                        Text(stringResource(R.string.pm_family_reminders_header),fontFamily=homeTitle,color=palette.ink,style=MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            FilterChip(received,{received=true},label={Text(stringResource(R.string.pm_received))})
                            FilterChip(!received,{received=false},label={Text(stringResource(R.string.pm_sent))})
                        }
                    }
                    if (visibleShared.isEmpty()) item {
                        UtilityReviewCard {
                            Text(stringResource(if (received) R.string.pm_no_received_family_reminders else R.string.pm_no_sent_family_reminders),
                                Modifier.padding(14.dp), color = palette.quiet)
                        }
                    }
                    items(visibleShared, key = { it.id + "|" + it.direction }) { reminder ->
                        OutlinedCard(onClick = { model.openSharedDetail(reminder) }, modifier = Modifier.fillMaxWidth(),
                            shape = cardShape, border = BorderStroke(1.dp, colors.outlineVariant),
                            colors = CardDefaults.outlinedCardColors(containerColor = palette.paper)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                UtilityReviewIcon(R.drawable.pm_nav_family)
                                Column(Modifier.weight(1f)) {
                                    Text(reminder.title, style = MaterialTheme.typography.titleMedium, color = palette.ink)
                                    Text(sharedDueText(reminder), style = MaterialTheme.typography.bodySmall, color = palette.quiet)
                                    sharedScheduleLabel(reminder)?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=palette.quiet) }
                                }
                            }
                        }
                    }
                }else{
                    item{
                        Row(Modifier.fillMaxWidth().padding(start=2.dp,end=2.dp,bottom=10.dp),
                            horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(group.label,Modifier.weight(1f),fontFamily=homeTitle,color=palette.ink,
                                style=MaterialTheme.typography.headlineMedium)
                            Surface(shape=RoundedCornerShape(50),color=if(prefs.dark)palette.violet else palette.lilac){
                                Text(stringResource(if(group.owned)R.string.pm_owner else R.string.pm_member),Modifier.padding(horizontal=12.dp,vertical=6.dp),
                                    color=if(prefs.dark)palette.top else palette.violet,style=MaterialTheme.typography.labelMedium)
                            }
                        }
                        FamilyCover(cover,palette,group.owned,photoBusy){coverSheet=true}
                    }
                    if (group.owned) {
                        // The approved layout uses one edge-aligned invite button, not a card around it.
                        if (state.code.isEmpty()) item(key = "family-invite") {
                            Button(onClick={model.familyCode(group,false)}, enabled=!familyBusy(group.id),
                                modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),
                                colors=addColor, shape=RoundedCornerShape(14.dp)){
                                Icon(painterResource(R.drawable.pm_nav_family),null,Modifier.size(20.dp))
                                Spacer(Modifier.width(9.dp))
                                Text(stringResource(R.string.pm_add_members))
                            }
                        } else item(key = "family-code") {
                            ElevatedCard(Modifier.fillMaxWidth(),shape=cardShape,
                                colors=CardDefaults.elevatedCardColors(containerColor=palette.paper)){
                                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                    Text(stringResource(R.string.pm_add_members),fontFamily=homeTitle,
                                        style=MaterialTheme.typography.titleLarge,color=palette.ink)
                                    Text(state.code,style=MaterialTheme.typography.headlineMedium,
                                        fontFamily=FontFamily.Monospace,color=palette.violet)
                                    Text(stringResource(R.string.pm_works_until_you_replace_it))
                                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                        OutlinedButton(onClick={clipboard.setText(AnnotatedString(state.code))}){
                                            Text(stringResource(R.string.pm_family_copy_code))
                                        }
                                        Button(colors=addColor,onClick={
                                            val i=Intent(Intent.ACTION_SEND).setType("text/plain")
                                                .putExtra(Intent.EXTRA_TEXT,context.getString(R.string.pm_join_1_s_on_pingmee_with_code_2_s,group.label,state.code))
                                            context.startActivity(Intent.createChooser(i,context.getString(R.string.pm_share_family_code)))
                                        }){Text(stringResource(R.string.pm_share))}
                                    }
                                    TextButton(onClick={mode="rotate"},enabled=!familyBusy(group.id)){
                                        Text(stringResource(R.string.pm_replace_code))
                                    }
                                }
                            }
                        }
                    }
                    item{Text(stringResource(R.string.pm_members),Modifier.padding(start=2.dp,top=8.dp),
                        fontFamily=homeTitle,color=palette.ink,style=MaterialTheme.typography.headlineSmall)}
                    item{
                        Card(Modifier.fillMaxWidth(),shape=cardShape,colors=CardDefaults.cardColors(containerColor=palette.paper)){
                            Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                                ProfileAvatar(app?.email.orEmpty(),40.dp,palette.lilac,palette.ink)
                                Column(Modifier.weight(1f)){
                                    Text(stringResource(R.string.pm_family_you),fontWeight=FontWeight.Bold,color=palette.ink)
                                    Text(stringResource(if(group.owned)R.string.pm_owner else R.string.pm_member),color=palette.quiet,
                                        style=MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    items(state.members,key={it.id}){m->
                        val image=rememberFamilyImage(scope,group.id,m.id,state.mediaRevision,model)
                        var menu by remember(group.id,m.id){mutableStateOf(false)}
                        Card(Modifier.fillMaxWidth(),shape=cardShape,colors=CardDefaults.cardColors(containerColor=palette.paper)){
                            Row(Modifier.padding(10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                                FamilyAvatar(image,m.name,palette)
                                Text(m.name,Modifier.weight(1f),fontWeight=FontWeight.Bold,color=palette.ink)
                                if(m.canAssign)FilledTonalButton(onClick={model.beginEditor(TaskEditor(member=m))},
                                    enabled=!familyBusy(m.id)){
                                    Text(stringResource(R.string.pm_assign_reminder),style=MaterialTheme.typography.labelMedium)
                                }
                                Box{
                                    IconButton(onClick={menu=true},enabled=!familyBusy(m.id)){
                                        Icon(painterResource(R.drawable.pm_family_more),stringResource(R.string.pm_family_member_actions),tint=palette.quiet)
                                    }
                                    DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                                        DropdownMenuItem(text={Text(stringResource(if(m.canSendToMe)R.string.pm_stop_their_assignments else R.string.pm_allow_their_assignments))},
                                            onClick={menu=false;changeMember=m})
                                        if(group.owned)DropdownMenuItem(text={Text(stringResource(R.string.pm_remove_member))},
                                            onClick={menu=false;removeMember=m})
                                    }
                                }
                            }
                        }
                    }
                    if(!group.owned)item{TextButton(onClick={mode="leave"},enabled=!familyBusy(group.id)){
                        Text(stringResource(R.string.pm_leave_family),color=MaterialTheme.colorScheme.error)
                    }}
                }
            }
        }
    }
    if(group?.owned==true && coverSheet) FamilyPhotoSheet(cover!=null,photoBusy,palette,{coverSheet=false},
        choose={
            if(model.beginFamilyCoverPick(group)){
                coverSheet=false
                try{picker.launch(arrayOf("image/*"))}
                catch(e:android.content.ActivityNotFoundException){model.familyPhotoPickerUnavailable()}
            }
        },
        remove={coverSheet=false;confirmCoverRemoval=true})
    if(group?.owned==true && confirmCoverRemoval) AlertDialog(
        onDismissRequest={confirmCoverRemoval=false},
        title={Text(stringResource(R.string.pm_photo_remove))},
        text={Text(stringResource(R.string.pm_family_photo_default))},
        confirmButton={TextButton(onClick={confirmCoverRemoval=false;model.removeFamilyCover(group)},enabled=!photoBusy){
            Text(stringResource(R.string.pm_photo_remove))}},
        dismissButton={TextButton(onClick={confirmCoverRemoval=false}){Text(stringResource(R.string.pm_cancel))}})
    if(mode=="create"||mode=="join"){
        val create=mode=="create"
        AlertDialog(onDismissRequest={mode=""},title={Text(if(create)stringResource(R.string.pm_create_family) else stringResource(R.string.pm_join_a_family))},
            text={OutlinedTextField(text,{text=if(create)it.take(80) else it.uppercase().take(8)},
                label={Text(if(create)stringResource(R.string.pm_family_name) else stringResource(R.string.pm_8_character_code))},singleLine=true)},
            confirmButton={TextButton(onClick={if(create)model.createFamily(text) else model.joinFamily(text);mode=""},enabled=!familyBusy(if(create)"create" else "join")&&(if(create)text.isNotBlank() else text.length==8)){Text(if(create)stringResource(R.string.pm_create) else stringResource(R.string.pm_join))}},
            dismissButton={TextButton(onClick={mode=""}){Text(stringResource(R.string.pm_cancel))}})
    }
    if(mode=="rotate"&&group!=null){
        AlertDialog(onDismissRequest={mode=""},title={Text(stringResource(R.string.pm_replace_family_code))},text={Text(stringResource(R.string.pm_existing_members_stay_connected_the_old_code_stops_wor))},
            confirmButton={TextButton(onClick={mode="";model.familyCode(group,true)},enabled=!familyBusy(group.id)){Text(stringResource(R.string.pm_replace_code))}},
            dismissButton={TextButton(onClick={mode=""}){Text(stringResource(R.string.pm_keep_code))}})
    }
    changeMember?.let{m->
        AlertDialog(onDismissRequest={changeMember=null},title={Text(if(m.canSendToMe)stringResource(R.string.pm_stop_assignments) else stringResource(R.string.pm_allow_assignments))},
            text={Text(if(m.canSendToMe)stringResource(R.string.pm_stop_assignments_from_1_s_and_cancel_their_active_remi,m.name) else stringResource(R.string.pm_let_1_s_assign_you_reminders,m.name))},
            confirmButton={TextButton(onClick={changeMember=null;model.allow(m,!m.canSendToMe)},enabled=!familyBusy(m.id)){Text(if(m.canSendToMe)stringResource(R.string.pm_stop_assignments_108) else stringResource(R.string.pm_allow))}},
            dismissButton={TextButton(onClick={changeMember=null}){Text(stringResource(R.string.pm_keep_unchanged))}})
    }
    if(mode=="leave"&&group!=null)AlertDialog(onDismissRequest={mode=""},title={Text(stringResource(R.string.pm_leave_family))},
        text={Text(stringResource(R.string.pm_active_family_reminders_will_be_cancelled))},confirmButton={TextButton(onClick={mode="";model.leaveFamily(group)},enabled=!familyBusy(group.id)){Text(stringResource(R.string.pm_leave_family_113))}},
        dismissButton={TextButton(onClick={mode=""}){Text(stringResource(R.string.pm_stay))}})
    removeMember?.let{m->if(group!=null)AlertDialog(onDismissRequest={removeMember=null},title={Text(stringResource(R.string.pm_remove_1_s,m.name))},
        text={Text(stringResource(R.string.pm_this_also_cancels_their_active_family_reminders))},confirmButton={TextButton(onClick={removeMember=null;model.removeMember(group,m)},enabled=!familyBusy(m.id)){Text(stringResource(R.string.pm_remove_member))}},
        dismissButton={TextButton(onClick={removeMember=null}){Text(stringResource(R.string.pm_keep_member))}})}
    var sharedTitle by remember { mutableStateOf("") }
    var sharedNotes by remember { mutableStateOf("") }
    selectedReminder?.takeIf{app?.signedIn==true}?.let{r->
        val label=when(pendingAction){"done"->stringResource(R.string.pm_mark_done);"decline"->stringResource(R.string.pm_decline);"cancel"->stringResource(R.string.pm_cancel_reminder);"reschedule"->stringResource(R.string.pm_reschedule);"edit"->stringResource(R.string.pm_edit_reminder);else->""}
        AlertDialog(onDismissRequest={pendingAction="";model.closeSharedDetail()},title={Text(r.title)},text={
            Column {
                Text(sharedDueText(r))
                sharedScheduleLabel(r)?.let { Text(it) }
                if(r.notes.isNotEmpty())Text(r.notes)
                if(attribution.isNotBlank())Text(stringResource(R.string.pm_set_by_1_s,attribution))
                if(r.status=="active"&&r.revision>0){
                    if(pendingAction.isEmpty()){
                        if(r.direction=="received"){
                            TextButton(onClick={pendingAction="done"},enabled=!familyBusy(r.id)){Text(stringResource(R.string.pm_mark_done))}
                            TextButton(onClick={pendingAction="decline"},enabled=!familyBusy(r.id)){Text(stringResource(R.string.pm_decline))}
                        }else if(r.direction=="sent"){
                            TextButton(onClick={sharedTitle=r.title;sharedNotes=r.notes;pendingAction="edit"},enabled=!familyBusy(r.id)){
                                Text(stringResource(R.string.pm_edit_reminder))
                            }
                            TextButton(onClick={pendingAction="cancel"},enabled=!familyBusy(r.id)){Text(stringResource(R.string.pm_cancel_reminder))}
                            val due=r.due
                            if(due!=null&&r.timezone!=null)TextButton(onClick={
                                val local=due.atZone(ZoneId.systemDefault()).toLocalDateTime()
                                rescheduleAt=local.withSecond(0).withNano(0)
                                pendingAction="reschedule"
                            },enabled=!familyBusy(r.id)){Text(stringResource(R.string.pm_reschedule))}
                        }
                    }else if(pendingAction=="edit"){
                        OutlinedTextField(sharedTitle,{sharedTitle=it.take(120)},label={Text(stringResource(R.string.pm_task_title))})
                        OutlinedTextField(sharedNotes,{sharedNotes=it.take(1000)},label={Text(stringResource(R.string.pm_notes))})
                    }else if(pendingAction=="reschedule"){
                        rescheduleAt?.let{draft->
                            ReminderDateTimePicker(
                                date=draft.toLocalDate(), time=draft.toLocalTime(),
                                onDate={rescheduleAt=LocalDateTime.of(it,draft.toLocalTime())},
                                onTime={rescheduleAt=LocalDateTime.of(draft.toLocalDate(),it)},
                                enabled=!familyBusy(r.id)
                            )
                        }
                    }else Text(stringResource(R.string.pm_1_s_this_reminder,label))
                }
            }
        },confirmButton={TextButton(
            enabled=pendingAction.isEmpty()||(!familyBusy(r.id)&&(pendingAction!="reschedule"||rescheduleAt!=null)&&(pendingAction!="edit"||sharedTitle.isNotBlank())),
            onClick={
                if(pendingAction.isEmpty())model.closeSharedDetail()
                else if(pendingAction=="edit")model.sharedAction(r,pendingAction,title=sharedTitle,notes=sharedNotes)
                else if(pendingAction=="reschedule"){
                    rescheduleAt?.let{model.sharedAction(r,pendingAction,it.toLocalDate(),it.toLocalTime())}
                }else model.sharedAction(r,pendingAction)
            }
        ){Text(label.ifBlank{stringResource(R.string.pm_close)})}},
        dismissButton={if(pendingAction.isNotBlank())TextButton(onClick={pendingAction=""}){Text(stringResource(R.string.pm_keep_unchanged))}})
    }
}

@Composable
private fun sharedDueText(row:SharedReminder):String {
    val due=row.due
    val zone=row.timezone
    return if(due!=null&&zone!=null)ReminderRepository.dueText(LocalContext.current,due.toEpochMilli(),zone)
    else stringResource(R.string.pm_family_time_unavailable)
}


@Composable
private fun sharedScheduleLabel(row:SharedReminder):String? {
    if(row.direction!="sent"||row.status!="active")return null
    return stringResource(when(row.scheduleMode){
        "exact"->R.string.pm_family_schedule_confirmed
        "inexact"->R.string.pm_family_schedule_fallback
        else->R.string.pm_family_schedule_pending
    })
}
