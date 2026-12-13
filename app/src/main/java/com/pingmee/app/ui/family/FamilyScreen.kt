package com.pingmee.app.ui.family

import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import com.pingmee.app.ui.reminderLabel
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.PingMeeApp
import com.pingmee.app.data.AuthManager.VerifiedSession
import com.pingmee.app.data.FamilyAssignment
import com.pingmee.app.data.FamilyDelivery
import com.pingmee.app.data.FamilyDirection
import com.pingmee.app.data.FamilyGroup
import com.pingmee.app.data.FamilyMember
import com.pingmee.app.data.PersonalTaskAnnouncement
import com.pingmee.app.data.SupabaseRpc
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun FamilyPanel(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun MemberHeading(name: String, detail: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            if (detail.isNotBlank()) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun FamilyScreen(
    session: VerifiedSession?,
    rpc: SupabaseRpc,
    onSignIn: () -> Unit,
    onAssignmentsChanged: () -> Unit,
    onEnableDelivery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (session == null) {
        Column(modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(reminderLabel("Family"), style = MaterialTheme.typography.headlineLarge)
            FamilyPanel {
                Text(stringResource(R.string.fam_share), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.fam_create) + " · " + stringResource(R.string.fam_join_invite))
                Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fam_login)) }
            }
        }
    } else key(session) {
        SignedInFamily(session, rpc, onAssignmentsChanged, onEnableDelivery, modifier)
    }
}

private enum class FamilyForm(val title: Int, val field: Int) {
    CREATE(R.string.fam_create, R.string.fam_family_name),
    JOIN_CODE(R.string.fam_join_code, R.string.fam_code),
    JOIN_INVITE(R.string.fam_join_invite, R.string.fam_token),
}

@Composable
private fun SignedInFamily(
    session: VerifiedSession,
    rpc: SupabaseRpc,
    onAssignmentsChanged: () -> Unit,
    onEnableDelivery: () -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val app = LocalContext.current.applicationContext as PingMeeApp
    val sync = requireNotNull(app.backend).sync
    val alarms by remember(session) { app.familyAlarms.observe(session.authUserId) }
        .collectAsStateWithLifecycle(emptyList())
    var groups by remember { mutableStateOf(emptyList<FamilyGroup>()) }
    var assignments by remember { mutableStateOf(emptyList<FamilyAssignment>()) }
    var showPast by rememberSaveable(session.authUserId) { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }
    var editing by remember { mutableStateOf<FamilyAssignment?>(null) }
    var members by remember { mutableStateOf(emptyList<FamilyMember>()) }
    var group by remember { mutableStateOf<FamilyGroup?>(null) }
    var form by remember { mutableStateOf<FamilyForm?>(null) }
    var memberToAssign by remember { mutableStateOf<FamilyMember?>(null) }
    var pickingRecipient by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }
    var historyLimit by rememberSaveable(session.authUserId) { mutableStateOf(20) }
    var pendingAction by remember { mutableStateOf<Pair<FamilyAssignment, String>?>(null) }
    var code by remember { mutableStateOf<Pair<String, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        val latestGroups = rpc.familyGroups(session)
        val selected = latestGroups.firstOrNull { it.id == group?.id } ?: latestGroups.firstOrNull()
        if (selected?.id != group?.id) {
            code = null
            memberToAssign = null
            managing = false
            pickingRecipient = false
        }
        val latestMembers = selected?.let { rpc.familyMembers(session, it.id) }.orEmpty()
        val latestTasks = sync.familyTasks(session)
        groups = latestGroups
        assignments = latestTasks
        members = latestMembers
        group = selected
    }

    suspend fun work(action: suspend () -> Unit) {
        busy = true
        problem = null
        try {
            action()
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            problem = "Couldn’t complete the Family request. Refresh and try again."
        } finally {
            busy = false
        }
    }

    fun launch(action: suspend () -> Unit) {
        if (!busy) scope.launch { work(action) }
    }

    LaunchedEffect(Unit) {
        work { refresh() }
        sync.familyChanges.collect {
            if (!busy) work { assignments = sync.familyTasks(session) }
        }
    }
    val tasks = remember(assignments, alarms) {
        val local = alarms.associateBy { it.id }
        assignments.map { task ->
            val alarm = local[task.id]?.takeIf { it.revision == task.revision && task.status == "active" }
            when {
                alarm == null -> task
                alarm.done -> task.copy(status = "done")
                alarm.missed -> task.copy(status = "missed")
                alarm.notified -> task.copy(status = "delivered", due = Instant.ofEpochMilli(alarm.fireAt))
                alarm.fireAt != alarm.dueAt -> task.copy(status = "snoozed", due = Instant.ofEpochMilli(alarm.fireAt))
                else -> task
            }
        }.sortedBy { it.due }
    }
    LaunchedEffect(tasks) {
        while (true) {
            now = Instant.now()
            val next = tasks.firstOrNull { it.due > now }?.due
            delay(next?.let { (it.toEpochMilli() - now.toEpochMilli()).coerceIn(1L, 60_000L) } ?: 60_000L)
        }
    }
    val (upcoming, past) = tasks.partition { it.upcoming(now) || it.status == "snoozed" && it.due > now }
    val visible = if (showPast) past.asReversed().take(historyLimit) else upcoming
    fun stillActive(task: FamilyAssignment) = upcoming.any {
        it.id == task.id && it.revision == task.revision && it.upcoming(Instant.now())
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(reminderLabel("Family"), Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
                TextButton(onClick = { launch { refresh(); onAssignmentsChanged() } }, enabled = !busy) {
                    Text(stringResource(R.string.fam_refresh))
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        val selected = group
        if (selected == null && !busy && problem == null) {
            item {
                FamilyPanel {
                    Text(stringResource(R.string.fam_your_family), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.fam_share))
                    Button(onClick = { form = FamilyForm.CREATE }, enabled = !busy) { Text(stringResource(R.string.fam_create)) }
                    TextButton(onClick = { form = FamilyForm.JOIN_CODE }, enabled = !busy) { Text(stringResource(R.string.fam_join_code)) }
                    TextButton(onClick = { form = FamilyForm.JOIN_INVITE }, enabled = !busy) { Text(stringResource(R.string.fam_join_invite)) }
                    TextButton(onClick = onEnableDelivery, enabled = !busy) { Text(stringResource(R.string.fam_enable)) }
                }
            }
        }
        if (selected != null) {
            if (groups.size > 1) item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { family ->
                        FilterChip(selected.id == family.id, {
                            launch {
                                members = rpc.familyMembers(session, family.id)
                                group = family
                                managing = false
                                code = null
                            }
                        }, { Text(family.label) }, enabled = !busy)
                    }
                }
            }
            item {
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF392854), contentColor = Color.White) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.fam_your_family), style = MaterialTheme.typography.labelMedium)
                        Text(selected.label, style = MaterialTheme.typography.headlineSmall)
                        val count = members.size + 1
                        val role = if (selected.owner) stringResource(R.string.fam_owner) else stringResource(R.string.fam_member)
                        Text(stringResource(R.string.fam_members) + " · $count · $role")
                        if (selected.owner) {
                            Button(onClick = {
                                launch { code = "Invitation" to rpc.issueFamilyInvite(session, selected.id) }
                            }, enabled = !busy) { Text(stringResource(R.string.fam_invite)) }
                        }
                        if (members.any { it.iCanAssign }) {
                            Button(onClick = { pickingRecipient = true }, enabled = !busy) { Text(stringResource(R.string.fam_assign)) }
                        }
                    }
                }
            }
            if (selected.coverPath != null || managing && selected.owner) item(key = "photo:${selected.id}") {
                FamilyCover(selected, session, rpc, managing, onSaved = {
                    val updated = selected.copy(coverPath = "${selected.id}/cover.webp")
                    groups = groups.map { if (it.id == updated.id) updated else it }
                    if (group?.id == updated.id) group = updated
                })
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.fam_members), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { managing = !managing }, enabled = !busy) {
                        Text(if (managing) stringResource(R.string.fam_close) else stringResource(R.string.fam_manage))
                    }
                }
            }
            if (managing) item {
                FamilyPanel {
                    Text(stringResource(R.string.fam_settings), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onEnableDelivery, enabled = !busy) { Text(stringResource(R.string.fam_enable)) }
                    val localZone = ZoneId.systemDefault()
                    selected.sharedZone?.let { Text("Shared time zone · $it") }
                    TextButton(onClick = {
                        launch {
                            rpc.shareFamilyZone(session, selected.id, localZone.takeUnless { selected.sharedZone == it.id })
                            refresh()
                        }
                    }, enabled = !busy) {
                        Text(if (selected.sharedZone == localZone.id) "Stop sharing time zone" else "Share ${localZone.id} with this family")
                    }
                    if (selected.owner) {
                        TextButton(onClick = {
                            launch { code = "Family code" to rpc.familyCode(session, selected.id, rotate = false) }
                        }, enabled = !busy) { Text(stringResource(R.string.fam_show_code)) }
                    }
                    TextButton(onClick = { form = FamilyForm.CREATE }, enabled = !busy) { Text(stringResource(R.string.fam_create)) }
                    TextButton(onClick = { form = FamilyForm.JOIN_CODE }, enabled = !busy) { Text(stringResource(R.string.fam_join_code)) }
                    TextButton(onClick = { form = FamilyForm.JOIN_INVITE }, enabled = !busy) { Text(stringResource(R.string.fam_join_invite)) }
                }
            }
            item {
                FamilyPanel {
                    MemberHeading(stringResource(R.string.fam_you), if (selected.owner) stringResource(R.string.fam_owner) else stringResource(R.string.fam_member))
                    if (members.isEmpty()) Text("No other members yet.")
                }
            }
            items(members, key = { "member:${it.id}" }) { member ->
                FamilyPanel {
                    MemberHeading(member.displayName, listOfNotNull(member.relation, member.timeZone?.id).joinToString(" · "))
                    if (member.iCanAssign) {
                        OutlinedButton(onClick = { memberToAssign = member }, enabled = !busy) { Text(stringResource(R.string.fam_assign)) }
                    } else Text(stringResource(R.string.fam_blocked), style = MaterialTheme.typography.labelMedium)
                    if (managing) {
                        var choosing by remember { mutableStateOf(false) }
                        TextButton(onClick = { choosing = true }, enabled = !busy) {
                            Text(member.relation?.let { "My $it" } ?: stringResource(R.string.fam_relationship))
                        }
                        if (choosing) AlertDialog(
                            onDismissRequest = { choosing = false },
                            title = { Text("Who is ${member.displayName} to you?") },
                            text = {
                                Column(Modifier.verticalScroll(rememberScrollState())) {
                                    listOf("mother","father","daughter","son","sister","brother","spouse","friend","").forEach { role ->
                                        TextButton(onClick = {
                                            choosing = false
                                            launch {
                                                rpc.setFamilyRelation(session, selected.id, member.id, role)
                                                refresh()
                                                onAssignmentsChanged()
                                            }
                                        }) { Text(role.ifEmpty { "No relationship label" }) }
                                    }
                                }
                            },
                            confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.fam_close)) } },
                        )
                        TextButton(onClick = {
                            launch {
                                rpc.familyAssignmentConsent(session, selected.id, member.id, allow = !member.canAssignToMe)
                                onAssignmentsChanged()
                                refresh()
                            }
                        }, enabled = !busy) {
                            Text(if (member.canAssignToMe) stringResource(R.string.fam_stop) else stringResource(R.string.fam_allow))
                        }
                    }
                }
            }
        }
        item {
            Text(stringResource(R.string.fam_shared) + if (groups.size > 1) " · " + reminderLabel("All") else "",
                style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!showPast, { showPast = false }, { Text(reminderLabel("Upcoming") + " (${upcoming.size})") })
                FilterChip(showPast, { showPast = true }, { Text(stringResource(R.string.fam_past) + " (${past.size})") })
            }
        }
        if (visible.isEmpty() && !busy && problem == null) item {
            Text(stringResource(R.string.fam_empty))
        }
        items(visible, key = FamilyAssignment::id) { task ->
            FamilyAssignmentRow(task, busy, showPast, onEdit = { editing = task }) { action ->
                pendingAction = task to action
            }
        }
        if (showPast && visible.size < past.size) item {
            OutlinedButton(onClick = { historyLimit += 20 }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fam_history)) }
        }
    }

    if (pickingRecipient) AlertDialog(
        onDismissRequest = { pickingRecipient = false },
        title = { Text(stringResource(R.string.fam_assign)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                members.filter { it.iCanAssign }.forEach { member ->
                    TextButton(onClick = {
                        pickingRecipient = false
                        memberToAssign = member
                    }) { Text(listOfNotNull(member.displayName, member.relation, member.timeZone?.id).joinToString(" · ")) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickingRecipient = false }) { Text(reminderLabel("Cancel")) } },
    )

    form?.let { input ->
        var value by remember(input) { mutableStateOf("") }
        val creating = input == FamilyForm.CREATE
        val valid = if (creating) value.isNotBlank() else value.matches(Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}"))
        AlertDialog(
            onDismissRequest = { if (!busy) form = null },
            title = { Text(stringResource(input.title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value, {
                        value = if (creating) it.take(50) else it.trim().uppercase(Locale.ROOT)
                    }, label = { Text(stringResource(input.field)) }, singleLine = true, enabled = !busy,
                        isError = !creating && value.length >= 8 && !valid,
                        supportingText = { if (!creating) Text(stringResource(R.string.fam_code)) })
                    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    launch {
                        when (input) {
                            FamilyForm.CREATE -> rpc.createFamilyGroup(session, value)
                            FamilyForm.JOIN_CODE -> rpc.joinByFamilyCode(session, value)
                            FamilyForm.JOIN_INVITE -> rpc.joinByFamilyInvite(session, value)
                        }
                        form = null
                        refresh()
                    }
                }, enabled = !busy && valid) { Text(if (creating) stringResource(R.string.fam_create_action) else stringResource(R.string.fam_join)) }
            },
            dismissButton = { TextButton(onClick = { form = null }, enabled = !busy) { Text(reminderLabel("Cancel")) } },
        )
    }
    code?.let { (label, value) ->
        AlertDialog(
            onDismissRequest = { code = null },
            title = { Text(if (label == "Invitation") stringResource(R.string.fam_token) else stringResource(R.string.fam_show_code)) },
            text = {
                Column {
                    SelectionContainer { Text(value) }
                    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = {
                if (label == "Invitation") TextButton(enabled = !busy, onClick = {
                    val id = group?.id ?: return@TextButton
                    launch { rpc.revokeFamilyInvite(session, id, value); code = null }
                }) { Text(stringResource(R.string.fam_revoke)) }
            },
            confirmButton = { TextButton(onClick = { code = null }) { Text(stringResource(R.string.fam_close)) } },
        )
    }
    pendingAction?.let { (task, action) ->
        val current = stillActive(task)
        AlertDialog(
            onDismissRequest = { if (!busy) pendingAction = null },
            title = { Text(when (action) { "Decline" -> stringResource(R.string.fam_decline); "Mark done" -> stringResource(R.string.fam_done); else -> stringResource(R.string.fam_cancel) }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(task.title)
                    if (!current) Text("This reminder has changed or is already past due.")
                    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    launch {
                        if (task.direction == FamilyDirection.SENT) rpc.cancelFamilyReminder(session, task)
                        else sync.finishFamilyReminder(session, task, decline = action == "Decline")
                        val status = when {
                            task.direction == FamilyDirection.SENT -> "cancelled"
                            action == "Decline" -> "declined"
                            else -> "done"
                        }
                        assignments = assignments.map {
                            if (it.id == task.id) it.copy(status = status, revision = task.revision + 1) else it
                        }
                        pendingAction = null
                        onAssignmentsChanged()
                        refresh()
                    }
                }, enabled = !busy && current) { Text(when (action) { "Decline" -> stringResource(R.string.fam_decline); "Mark done" -> stringResource(R.string.fam_done); else -> stringResource(R.string.fam_cancel) }) }
            },
            dismissButton = { TextButton(onClick = { pendingAction = null }, enabled = !busy) { Text(stringResource(R.string.fam_back)) } },
        )
    }
    val recipient = memberToAssign
    val recipientGroup = group
    editing?.let { task ->
        val current = stillActive(task)
        FamilyAssignmentEditor(
            member = null, busy = busy, problem = problem, onClose = { editing = null },
            existing = task, current = current,
        ) { draft ->
            launch {
                val updated = rpc.editFamilyReminder(session, task, draft.title, draft.notes, draft.due,
                    draft.zone, announcement = draft.announcement)
                assignments = assignments.map { if (it.id == task.id) updated else it }
                editing = null
                onAssignmentsChanged()
                refresh()
            }
        }
    }
    if (recipient != null && recipientGroup != null) {
        FamilyAssignmentEditor(recipient, busy, problem, onClose = { memberToAssign = null }) { draft ->
            launch {
                val latest = rpc.familyMembers(session, recipientGroup.id)
                members = latest
                val current = latest.singleOrNull { it.id == recipient.id && it.iCanAssign }
                if (current != recipient) {
                    memberToAssign = null
                    problem = "The recipient’s details or permissions changed. Review the member list."
                    return@launch
                }
                rpc.assignFamilyReminder(session, recipientGroup.id, recipient.id, draft.id,
                    draft.title, draft.notes, draft.due, draft.zone, draft.repeatRule, draft.announcement)
                memberToAssign = null
                onAssignmentsChanged()
                refresh()
            }
        }
    }
}

@Composable
private fun FamilyAssignmentRow(
    task: FamilyAssignment,
    busy: Boolean,
    past: Boolean,
    onEdit: () -> Unit,
    onAct: (String) -> Unit,
) {
    FamilyPanel {
        Text(task.title, style = MaterialTheme.typography.titleMedium)
        val due = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .format(task.due.atZone(task.timeZone))
        Text("$due · ${task.timeZone.id} · ${reminderLabel(task.repeatRule)}", style = MaterialTheme.typography.bodySmall)
        if (task.direction == FamilyDirection.RECEIVED) {
            val sender = task.senderName ?: "Family member"
            Text(task.senderRelation?.let { "From $sender · $it" } ?: "From $sender")
        } else if (!past) {
            Text(when (task.delivery) {
                FamilyDelivery.EXACT -> "Scheduled on recipient device"
                FamilyDelivery.INEXACT -> "Scheduled on recipient device · may arrive late"
                FamilyDelivery.SCHEDULED -> "Scheduled on recipient device"
                FamilyDelivery.ALERTS_OFF -> "Recipient alerts are off"
                FamilyDelivery.OVERDUE -> "Overdue"
                FamilyDelivery.SYNC_PENDING -> stringResource(R.string.fam_pending)
            })
        } else Text(stringResource(R.string.fam_sent))
        if (past || task.status == "snoozed") Text(when (task.status) {
            "done" -> reminderLabel("Done")
            "cancelled" -> "Cancelled"
            "declined" -> "Declined"
            "missed" -> reminderLabel("Missed")
            "delivered" -> "Delivered"
            "snoozed" -> if (past) "Past due" else "Snoozed on this device"
            else -> "Past due"
        }, color = MaterialTheme.colorScheme.onSurfaceVariant)
        task.announcement?.let {
            Text(stringResource(R.string.fam_announcement) + " · ${it.languageTag}", style = MaterialTheme.typography.labelMedium)
            Text(it.text)
        }
        if (task.notes.isNotBlank()) Text(task.notes)
        if (!past && task.status == "active") {
            if (task.direction == FamilyDirection.SENT) {
                TextButton(onClick = onEdit, enabled = !busy) { Text(stringResource(R.string.fam_edit)) }
                TextButton(onClick = { onAct("Cancel reminder") }, enabled = !busy) { Text(stringResource(R.string.fam_cancel)) }
            } else {
                TextButton(onClick = { onAct("Mark done") }, enabled = !busy) { Text(stringResource(R.string.fam_done)) }
                TextButton(onClick = { onAct("Decline") }, enabled = !busy) { Text(stringResource(R.string.fam_decline)) }
            }
        }
    }
}

private data class AssignmentDraft(
    val id: String,
    val title: String,
    val notes: String,
    val due: Instant,
    val zone: ZoneId,
    val repeatRule: String,
    val announcement: PersonalTaskAnnouncement?,
)

@Composable
private fun FamilyAssignmentEditor(
    member: FamilyMember?,
    busy: Boolean,
    problem: String?,
    onClose: () -> Unit,
    existing: FamilyAssignment? = null,
    current: Boolean = true,
    onSave: (AssignmentDraft) -> Unit,
) {
    val context = LocalContext.current
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    val original = existing?.let { it.due.atZone(it.timeZone) }
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var repeatRule by remember { mutableStateOf(existing?.repeatRule ?: "Once") }
    val previous = existing?.announcement
    val defaultLanguage = context.resources.configuration.locales[0].toLanguageTag()
    var speech by remember { mutableStateOf(previous?.text.orEmpty()) }
    var language by remember { mutableStateOf(previous?.languageTag ?: defaultLanguage) }
    var languagesOpen by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(original?.toLocalDate()) }
    var time by remember { mutableStateOf(original?.toLocalTime()) }
    var zoneText by remember { mutableStateOf((existing?.timeZone ?: member?.timeZone)?.id.orEmpty()) }
    var invalid by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(if (existing == null) stringResource(R.string.fam_assign) else reminderLabel("Edit reminder")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                member?.let { MemberHeading(it.displayName, it.relation.orEmpty()) }
                if (!current) Text("This reminder has changed or is already past due.", color = MaterialTheme.colorScheme.error)
                OutlinedTextField(title, { title = it.take(120) }, label = { Text(reminderLabel("Title")) }, singleLine = true)
                OutlinedTextField(
                    zoneText, { zoneText = it.take(80) }, label = { Text(stringResource(R.string.fam_zone)) },
                    supportingText = { if (existing == null && member?.timeZone == null) Text("Enter an IANA time zone, such as Asia/Kolkata.") },
                    readOnly = member?.timeZone != null,
                    singleLine = true,
                )
                TextButton(onClick = {
                    val initial = date ?: LocalDate.now(runCatching { ZoneId.of(zoneText.trim()) }.getOrDefault(ZoneId.systemDefault()))
                    DatePickerDialog(context, { _, year, month, day -> date = LocalDate.of(year, month + 1, day) },
                        initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
                }, enabled = !busy) {
                    Text(date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: stringResource(R.string.fam_date))
                }
                TextButton(onClick = {
                    val initial = time ?: LocalTime.NOON
                    TimePickerDialog(context, { _, hour, minute -> time = LocalTime.of(hour, minute) },
                        initial.hour, initial.minute, DateFormat.is24HourFormat(context)).show()
                }, enabled = !busy) {
                    Text(time?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) ?: stringResource(R.string.fam_time))
                }
                if (existing == null) {
                    Text(reminderLabel("Repeat"), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Once", "Daily", "Weekly", "Monthly", "Yearly").forEach { rule ->
                            FilterChip(rule == repeatRule, { repeatRule = rule }, { Text(reminderLabel(rule)) }, enabled = !busy)
                        }
                    }
                } else Text(reminderLabel("Repeat") + " · " + reminderLabel(repeatRule))
                OutlinedTextField(speech, { speech = it.take(500) }, label = { Text(stringResource(R.string.fam_announcement)) },
                    placeholder = { Text(stringResource(R.string.fam_use_title)) }, enabled = !busy)
                if (speech.isNotBlank()) {
                    Box {
                        TextButton(onClick = { languagesOpen = true }, enabled = !busy) {
                            Text(stringResource(R.string.fam_language) + " · " + Locale.forLanguageTag(language).getDisplayName(context.resources.configuration.locales[0]))
                        }
                        DropdownMenu(expanded = languagesOpen, onDismissRequest = { languagesOpen = false }) {
                            val languages = "ar bn de en es fa fr gu hi id it ja kn ko ml mr nl pa pl pt ru ta te th tr uk ur vi zh-CN zh-TW"
                            (listOfNotNull(defaultLanguage, previous?.languageTag) + languages.split(" ")).distinct().forEach { tag ->
                                DropdownMenuItem(text = { Text(Locale.forLanguageTag(tag).displayName) }, onClick = {
                                    language = tag
                                    languagesOpen = false
                                })
                            }
                        }
                    }
                    TextButton(onClick = { speech = "" }, enabled = !busy) { Text(stringResource(R.string.fam_use_title)) }
                }
                if (previous != null && (previous.text != speech || previous.languageTag != language)) {
                    TextButton(onClick = { speech = previous.text; language = previous.languageTag }, enabled = !busy) {
                        Text(stringResource(R.string.fam_original))
                    }
                }
                OutlinedTextField(notes, { notes = it.take(1000) }, label = { Text(reminderLabel("Notes")) })
                Text("Delivery stays pending until the recipient’s device confirms scheduling.",
                    style = MaterialTheme.typography.bodySmall)
                (invalid ?: problem)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val zone = zoneText.trim().takeIf { it in ZoneId.getAvailableZoneIds() }?.let(ZoneId::of)
                val day = date
                val at = time
                if (zone == null || day == null || at == null) {
                    invalid = "Choose a date, time, and valid recipient time zone."
                    return@TextButton
                }
                val local = day.atTime(at)
                val offset = zone.rules.getValidOffsets(local).singleOrNull()
                val due = if (original != null && zone == original.zone && local == original.toLocalDateTime()) {
                    original.toInstant()
                } else offset?.let(local::toInstant)
                if (due == null || due <= Instant.now()) {
                    invalid = "Choose a future time that occurs once in this time zone."
                    return@TextButton
                }
                invalid = null
                val announcement = speech.trim().takeIf { it.isNotEmpty() }?.let { PersonalTaskAnnouncement(language, it) }
                onSave(AssignmentDraft(id, title.trim(), notes, due, zone, repeatRule, announcement))
            }, enabled = current && !busy && title.isNotBlank()) { Text(if (existing == null) stringResource(R.string.fam_send) else reminderLabel("Save")) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(reminderLabel("Cancel")) } },
    )
}

@Composable
private fun FamilyCover(group: FamilyGroup, session: VerifiedSession, rpc: SupabaseRpc, managing: Boolean, onSaved: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var image by remember(group.id) { mutableStateOf<Bitmap?>(null) }
    var busy by remember(group.id) { mutableStateOf(false) }
    var error by remember(group.id) { mutableStateOf(false) }
    LaunchedEffect(group.id, group.coverPath) {
        if (group.coverPath == null || image != null) return@LaunchedEffect
        busy = true
        try {
            val bytes = rpc.familyCover(session, group)
            image = withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                require(bounds.outMimeType == "image/webp" && bounds.outWidth in 1..2048 && bounds.outHeight in 1..2048)
                requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        finally { busy = false }
    }
    image?.let {
        Image(it.asImageBitmap(), stringResource(R.string.fam_photo), Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentScale = ContentScale.Fit)
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (error) Text("Couldn’t load the family photo. Check the connection or choose a smaller image.")
    if (!group.owner || !managing) return
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            error = false
            try {
                val (bitmap, bytes) = withContext(Dispatchers.IO) { prepareFamilyCover(resolver, uri) }
                rpc.familyCover(session, group, bytes)
                image = bitmap
                onSaved()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    TextButton(enabled = !busy, onClick = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }) { Text(stringResource(R.string.fam_photo)) }
}

@Suppress("DEPRECATION")
private fun prepareFamilyCover(resolver: android.content.ContentResolver, uri: android.net.Uri): Pair<Bitmap, ByteArray> {
    val bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) {
        android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = maxOf(info.size.width, info.size.height) / 1280.0
            if (scale > 1) decoder.setTargetSize((info.size.width / scale).toInt().coerceAtLeast(1),
                (info.size.height / scale).toInt().coerceAtLeast(1))
        }
    } else {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0)
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1280) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        options.inJustDecodeBounds = false
        requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) })
    }
    val format = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    val output = java.io.ByteArrayOutputStream()
    for (quality in listOf(86, 72, 55, 38)) {
        output.reset()
        if (bitmap.compress(format, quality, output) && output.size() in 1..262144) return bitmap to output.toByteArray()
    }
    error("Family photo is too large")
}
