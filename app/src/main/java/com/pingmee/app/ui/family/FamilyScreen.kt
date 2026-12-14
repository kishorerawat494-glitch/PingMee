package com.pingmee.app.ui.family

import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import com.pingmee.app.ui.displayFamilyRelation
import com.pingmee.app.ui.localizedFamilyRelation
import com.pingmee.app.ui.localizedMyFamilyRelation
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(reminderLabel("Family"), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                FamilyPanel {
                    Text(stringResource(R.string.fam_share), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.fam_create) + " · " + stringResource(R.string.fam_join_invite))
                    Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fam_login)) }
                }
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
    val context = LocalContext.current
    val app = context.applicationContext as PingMeeApp
    val sync = requireNotNull(app.backend).sync
    val alarms by remember(session) { app.familyAlarms.observe(session.authUserId) }
        .collectAsStateWithLifecycle(emptyList())
    var groups by remember { mutableStateOf(emptyList<FamilyGroup>()) }
    var assignments by remember { mutableStateOf(emptyList<FamilyAssignment>()) }
    var showPast by rememberSaveable(session.authUserId) { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }
    var editingId by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var members by remember { mutableStateOf(emptyList<FamilyMember>()) }
    var group by remember { mutableStateOf<FamilyGroup?>(null) }
    var formName by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var memberToAssignId by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var pickingRecipient by rememberSaveable(session.authUserId) { mutableStateOf(false) }
    var managing by rememberSaveable(session.authUserId) { mutableStateOf(false) }
    var historyLimit by rememberSaveable(session.authUserId) { mutableStateOf(20) }
    var pendingActionId by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var pendingActionType by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf<Pair<String, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val form = formName?.let { runCatching { FamilyForm.valueOf(it) }.getOrNull() }
    val editing = editingId?.let { id -> assignments.firstOrNull { it.id == id } }
    val memberToAssign = memberToAssignId?.let { id -> members.firstOrNull { it.id == id } }
    val pendingAction = pendingActionId?.let { id -> assignments.firstOrNull { it.id == id } }
        ?.let { task -> pendingActionType?.let { task to it } }

    suspend fun refresh() {
        val latestGroups = rpc.familyGroups(session)
        val selected = latestGroups.firstOrNull { it.id == group?.id } ?: latestGroups.firstOrNull()
        if (selected?.id != group?.id) {
            code = null
            memberToAssignId = null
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
            problem = context.getString(R.string.fam_request_error)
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
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(reminderLabel("Family"), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                TextButton(onClick = { launch { refresh(); onAssignmentsChanged() } }, enabled = !busy) {
                    Text(stringResource(R.string.fam_refresh))
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            problem?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
        }
        val selected = group
        if (selected == null && !busy && problem == null) {
            item {
                FamilyPanel {
                    Text(stringResource(R.string.fam_your_family), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.fam_share))
                    Button(onClick = { formName = FamilyForm.CREATE.name }, enabled = !busy) { Text(stringResource(R.string.fam_create)) }
                    TextButton(onClick = { formName = FamilyForm.JOIN_CODE.name }, enabled = !busy) { Text(stringResource(R.string.fam_join_code)) }
                    TextButton(onClick = { formName = FamilyForm.JOIN_INVITE.name }, enabled = !busy) { Text(stringResource(R.string.fam_join_invite)) }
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
                    Text(stringResource(R.string.fam_members), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { managing = !managing }, enabled = !busy) {
                        Text(if (managing) stringResource(R.string.fam_close) else stringResource(R.string.fam_manage))
                    }
                }
            }
            if (managing) item {
                FamilyPanel {
                    Text(stringResource(R.string.fam_settings), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onEnableDelivery, enabled = !busy) { Text(stringResource(R.string.fam_enable)) }
                    val localZone = ZoneId.systemDefault()
                    selected.sharedZone?.let { Text(stringResource(R.string.fam_shared_zone, it)) }
                    TextButton(onClick = {
                        launch {
                            rpc.shareFamilyZone(session, selected.id, localZone.takeUnless { selected.sharedZone == it.id })
                            refresh()
                        }
                    }, enabled = !busy) {
                        Text(if (selected.sharedZone == localZone.id) stringResource(R.string.fam_stop_sharing_zone) else stringResource(R.string.fam_share_zone, localZone.id))
                    }
                    if (selected.owner) {
                        TextButton(onClick = {
                            launch { code = "Family code" to rpc.familyCode(session, selected.id, rotate = false) }
                        }, enabled = !busy) { Text(stringResource(R.string.fam_show_code)) }
                    }
                    TextButton(onClick = { formName = FamilyForm.CREATE.name }, enabled = !busy) { Text(stringResource(R.string.fam_create)) }
                    TextButton(onClick = { formName = FamilyForm.JOIN_CODE.name }, enabled = !busy) { Text(stringResource(R.string.fam_join_code)) }
                    TextButton(onClick = { formName = FamilyForm.JOIN_INVITE.name }, enabled = !busy) { Text(stringResource(R.string.fam_join_invite)) }
                }
            }
            item {
                FamilyPanel {
                    MemberHeading(stringResource(R.string.fam_you), if (selected.owner) stringResource(R.string.fam_owner) else stringResource(R.string.fam_member))
                    if (members.isEmpty()) Text(stringResource(R.string.fam_no_other_members))
                }
            }
            items(members, key = { "member:${it.id}" }) { member ->
                FamilyPanel {
                    MemberHeading(member.displayName, listOfNotNull(displayFamilyRelation(context, member.relation), member.timeZone?.id).joinToString(" · "))
                    if (member.iCanAssign) {
                        OutlinedButton(onClick = { memberToAssignId = member.id }, enabled = !busy) { Text(stringResource(R.string.fam_assign)) }
                    } else Text(stringResource(R.string.fam_blocked), style = MaterialTheme.typography.labelMedium)
                    if (managing) {
                        var choosing by remember { mutableStateOf(false) }
                        TextButton(onClick = { choosing = true }, enabled = !busy) {
                            Text(member.relation?.let { localizedMyFamilyRelation(context, it) } ?: stringResource(R.string.fam_relationship))
                        }
                        if (choosing) AlertDialog(
                            onDismissRequest = { choosing = false },
                            title = { Text(stringResource(R.string.fam_relation_question, member.displayName)) },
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
                                        }) { Text(if (role.isEmpty()) stringResource(R.string.fam_rel_none) else displayFamilyRelation(context, role).orEmpty()) }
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
                Modifier.semantics { heading() },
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
            FamilyAssignmentRow(task, busy, showPast, onEdit = { editingId = task.id }) { action ->
                pendingActionId = task.id
                pendingActionType = action
            }
        }
        if (showPast && visible.size < past.size) item {
            OutlinedButton(onClick = { historyLimit += 20 }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fam_history)) }
        }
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
                        memberToAssignId = member.id
                    }) { Text(listOfNotNull(member.displayName, displayFamilyRelation(context, member.relation), member.timeZone?.id).joinToString(" · ")) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickingRecipient = false }) { Text(reminderLabel("Cancel")) } },
    )

    form?.let { input ->
        var value by rememberSaveable(input) { mutableStateOf("") }
        val creating = input == FamilyForm.CREATE
        val valid = if (creating) value.isNotBlank() else value.matches(Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}"))
        AlertDialog(
            onDismissRequest = { if (!busy) formName = null },
            title = { Text(stringResource(input.title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value,
                        { value = if (creating) it.take(50) else it.trim().uppercase(Locale.ROOT) },
                        label = { Text(stringResource(input.field)) },
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(
                            capitalization = if (creating) KeyboardCapitalization.Words else KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done,
                        ),
                        isError = !creating && value.length >= 8 && !valid,
                        supportingText = { if (!creating) Text(stringResource(R.string.fam_code)) },
                    )
                    problem?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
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
                        formName = null
                        refresh()
                    }
                }, enabled = !busy && valid) { Text(if (creating) stringResource(R.string.fam_create_action) else stringResource(R.string.fam_join)) }
            },
            dismissButton = { TextButton(onClick = { formName = null }, enabled = !busy) { Text(reminderLabel("Cancel")) } },
        )
    }
    code?.let { (label, value) ->
        AlertDialog(
            onDismissRequest = { code = null },
            title = { Text(if (label == "Invitation") stringResource(R.string.fam_token) else stringResource(R.string.fam_show_code)) },
            text = {
                Column {
                    SelectionContainer { Text(value) }
                    problem?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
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
            onDismissRequest = { if (!busy) { pendingActionId = null; pendingActionType = null } },
            title = { Text(when (action) { "Decline" -> stringResource(R.string.fam_decline); "Mark done" -> stringResource(R.string.fam_done); else -> stringResource(R.string.fam_cancel) }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(task.title)
                    if (!current) Text(stringResource(R.string.fam_reminder_changed_past_due))
                    problem?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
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
                        pendingActionId = null
                        pendingActionType = null
                        onAssignmentsChanged()
                        refresh()
                    }
                }, enabled = !busy && current) { Text(when (action) { "Decline" -> stringResource(R.string.fam_decline); "Mark done" -> stringResource(R.string.fam_done); else -> stringResource(R.string.fam_cancel) }) }
            },
            dismissButton = { TextButton(onClick = { pendingActionId = null; pendingActionType = null }, enabled = !busy) { Text(stringResource(R.string.fam_back)) } },
        )
    }
    val recipient = memberToAssign
    val recipientGroup = group
    editing?.let { task ->
        val current = stillActive(task)
        FamilyAssignmentEditor(
            member = null, busy = busy, problem = problem, onClose = { editingId = null },
            existing = task, current = current,
        ) { draft ->
            launch {
                val updated = rpc.editFamilyReminder(session, task, draft.title, draft.notes, draft.due,
                    draft.zone, announcement = draft.announcement)
                assignments = assignments.map { if (it.id == task.id) updated else it }
                editingId = null
                onAssignmentsChanged()
                refresh()
            }
        }
    }
    if (recipient != null && recipientGroup != null) {
        FamilyAssignmentEditor(recipient, busy, problem, onClose = { memberToAssignId = null }) { draft ->
            launch {
                val latest = rpc.familyMembers(session, recipientGroup.id)
                members = latest
                val current = latest.singleOrNull { it.id == recipient.id && it.iCanAssign }
                if (current != recipient) {
                    memberToAssignId = null
                    problem = context.getString(R.string.fam_recipient_changed)
                    return@launch
                }
                rpc.assignFamilyReminder(session, recipientGroup.id, recipient.id, draft.id,
                    draft.title, draft.notes, draft.due, draft.zone, draft.repeatRule, draft.announcement)
                memberToAssignId = null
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
            val context = LocalContext.current
            val sender = task.senderName ?: stringResource(R.string.fam_member_default)
            val relation = localizedFamilyRelation(context, task.senderRelation)
            Text(if (relation != null) stringResource(R.string.fam_from_sender_relation, sender, relation) else stringResource(R.string.fam_from_sender, sender))
        } else if (!past) {
            Text(when (task.delivery) {
                FamilyDelivery.EXACT, FamilyDelivery.SCHEDULED -> stringResource(R.string.fam_delivery_scheduled)
                FamilyDelivery.INEXACT -> stringResource(R.string.fam_delivery_inexact)
                FamilyDelivery.ALERTS_OFF -> stringResource(R.string.fam_delivery_alerts_off)
                FamilyDelivery.OVERDUE -> stringResource(R.string.fam_delivery_overdue)
                FamilyDelivery.SYNC_PENDING -> stringResource(R.string.fam_pending)
            })
        } else Text(stringResource(R.string.fam_sent))
        if (past || task.status == "snoozed") Text(when (task.status) {
            "done" -> reminderLabel("Done")
            "cancelled" -> stringResource(R.string.fam_status_cancelled)
            "declined" -> stringResource(R.string.fam_status_declined)
            "missed" -> reminderLabel("Missed")
            "delivered" -> stringResource(R.string.fam_status_delivered)
            "snoozed" -> stringResource(if (past) R.string.fam_status_past_due else R.string.fam_status_snoozed)
            else -> stringResource(R.string.fam_status_past_due)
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
    var title by rememberSaveable(id) { mutableStateOf(existing?.title.orEmpty()) }
    var notes by rememberSaveable(id) { mutableStateOf(existing?.notes.orEmpty()) }
    var repeatRule by rememberSaveable(id) { mutableStateOf(existing?.repeatRule ?: "Once") }
    val previous = existing?.announcement
    val defaultLanguage = context.resources.configuration.locales[0].toLanguageTag()
    var speech by rememberSaveable(id) { mutableStateOf(previous?.text.orEmpty()) }
    var language by rememberSaveable(id) { mutableStateOf(previous?.languageTag ?: defaultLanguage) }
    var languagesOpen by rememberSaveable(id) { mutableStateOf(false) }
    var dateText by rememberSaveable(id) { mutableStateOf(original?.toLocalDate()?.toString()) }
    var timeText by rememberSaveable(id) { mutableStateOf(original?.toLocalTime()?.toString()) }
    val date = dateText?.let(LocalDate::parse)
    val time = timeText?.let(LocalTime::parse)
    var zoneText by rememberSaveable(id) { mutableStateOf((existing?.timeZone ?: member?.timeZone)?.id.orEmpty()) }
    var invalid by rememberSaveable(id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(if (existing == null) stringResource(R.string.fam_assign) else reminderLabel("Edit reminder")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                member?.let { MemberHeading(it.displayName, displayFamilyRelation(context, it.relation).orEmpty()) }
                if (!current) Text(
                    stringResource(R.string.fam_reminder_changed_past_due),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedTextField(
                    title, { title = it.take(120) },
                    label = { Text(reminderLabel("Title")) },
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    singleLine = true,
                )
                OutlinedTextField(
                    zoneText, { zoneText = it.take(80) }, label = { Text(stringResource(R.string.fam_zone)) },
                    supportingText = { if (existing == null && member?.timeZone == null) Text(stringResource(R.string.fam_zone_hint)) },
                    readOnly = member?.timeZone != null,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    singleLine = true,
                )
                val datePrompt = stringResource(R.string.fam_date)
                val dateDisplay = date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: datePrompt
                TextButton(
                    onClick = {
                        val initial = date ?: LocalDate.now(runCatching { ZoneId.of(zoneText.trim()) }.getOrDefault(ZoneId.systemDefault()))
                        DatePickerDialog(context, { _, year, month, day -> dateText = LocalDate.of(year, month + 1, day).toString() },
                            initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
                    },
                    enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = "$datePrompt · $dateDisplay" },
                ) {
                    Text(dateDisplay)
                }
                val timePrompt = stringResource(R.string.fam_time)
                val timeDisplay = time?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) ?: timePrompt
                TextButton(
                    onClick = {
                        val initial = time ?: LocalTime.NOON
                        TimePickerDialog(context, { _, hour, minute -> timeText = LocalTime.of(hour, minute).toString() },
                            initial.hour, initial.minute, DateFormat.is24HourFormat(context)).show()
                    },
                    enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = "$timePrompt · $timeDisplay" },
                ) {
                    Text(timeDisplay)
                }
                if (existing == null) {
                    Text(reminderLabel("Repeat"), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Once", "Daily", "Weekly", "Monthly", "Yearly").forEach { rule ->
                            FilterChip(rule == repeatRule, { repeatRule = rule }, { Text(reminderLabel(rule)) }, enabled = !busy)
                        }
                    }
                } else Text(reminderLabel("Repeat") + " · " + reminderLabel(repeatRule))
                OutlinedTextField(
                    speech, { speech = it.take(500) },
                    label = { Text(stringResource(R.string.fam_announcement)) },
                    placeholder = { Text(stringResource(R.string.fam_use_title)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    enabled = !busy,
                )
                if (speech.isNotBlank()) {
                    Box {
                        TextButton(onClick = { languagesOpen = true }, enabled = !busy) {
                            Text(stringResource(R.string.fam_language) + " · " + Locale.forLanguageTag(language).getDisplayName(context.resources.configuration.locales[0]))
                        }
                        DropdownMenu(expanded = languagesOpen, onDismissRequest = { languagesOpen = false }) {
                            val languages = "ar bn de en es fa fr gu hi id it ja kn ko ml mr nl pa pl pt ru ta te th tr uk ur vi zh-CN zh-TW"
                            (listOfNotNull(defaultLanguage, previous?.languageTag) + languages.split(" ")).distinct().forEach { tag ->
                                DropdownMenuItem(text = { Text(Locale.forLanguageTag(tag).getDisplayName(context.resources.configuration.locales[0])) }, onClick = {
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
                OutlinedTextField(
                    notes, { notes = it.take(1000) },
                    label = { Text(reminderLabel("Notes")) },
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                Text(stringResource(R.string.fam_delivery_pending_hint),
                    style = MaterialTheme.typography.bodySmall)
                (invalid ?: problem)?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val zone = zoneText.trim().takeIf { it in ZoneId.getAvailableZoneIds() }?.let(ZoneId::of)
                val day = date
                val at = time
                if (zone == null || day == null || at == null) {
                    invalid = context.getString(R.string.fam_invalid_schedule)
                    return@TextButton
                }
                val local = day.atTime(at)
                val offset = zone.rules.getValidOffsets(local).singleOrNull()
                val due = if (original != null && zone == original.zone && local == original.toLocalDateTime()) {
                    original.toInstant()
                } else offset?.let(local::toInstant)
                if (due == null || due <= Instant.now()) {
                    invalid = context.getString(R.string.fam_invalid_future_time)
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
    if (error) Text(
        stringResource(R.string.fam_photo_error),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
    )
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
