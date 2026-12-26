package com.pingmee.app.ui.family

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.PingMeeApp
import com.pingmee.app.R
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeChevron
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import com.pingmee.app.data.AuthManager.VerifiedSession
import com.pingmee.app.data.FamilyAssignment
import com.pingmee.app.data.FamilyAcceptance
import com.pingmee.app.data.FamilyAcceptanceAction
import com.pingmee.app.data.FamilyCompletionMode
import com.pingmee.app.data.FamilyDelivery
import com.pingmee.app.data.FamilyDirection
import com.pingmee.app.data.FamilyGroup
import com.pingmee.app.data.FamilyMember
import com.pingmee.app.data.FamilyParticipantSpec
import com.pingmee.app.data.FamilyRequestRejected
import com.pingmee.app.data.FamilyRole
import com.pingmee.app.data.PersonalTaskAnnouncement
import com.pingmee.app.data.SupabaseHttpException
import com.pingmee.app.data.SupabaseRpc
import com.pingmee.app.ui.displayFamilyRelation
import com.pingmee.app.ui.localizedFamilyRelation
import com.pingmee.app.ui.localizedMyFamilyRelation
import com.pingmee.app.ui.reminderLabel
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.DecimalStyle
import com.pingmee.app.ui.navigation.reminderClockFormatter
import com.pingmee.app.ui.navigation.resolveReminder24Hour
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class FamilyJoinRoute(val isInvite: Boolean, val value: String)

internal fun parseFamilyInviteRoute(raw: String): FamilyJoinRoute {
    val trimmed = raw.trim()
    val isInvite = trimmed.startsWith("token:", ignoreCase = true)
    val payload = when {
        isInvite -> trimmed.substring("token:".length)
        trimmed.startsWith("code:", ignoreCase = true) -> trimmed.substring("code:".length)
        else -> trimmed
    }.trim()
    val normalized = normalizeFamilyCode(payload)
    return FamilyJoinRoute(
        isInvite = isInvite,
        value = if (normalized.matches(FAMILY_CODE_PATTERN)) normalized else payload,
    )
}

internal fun applyOptimisticFamilyAction(
    assignments: List<FamilyAssignment>,
    targetIds: Set<String>,
    status: String,
): List<FamilyAssignment> = assignments.map {
    if (it.id in targetIds) it.copy(status = status, revision = it.revision + 1) else it
}

internal fun isFamilyErrorStatus(status: String): Boolean =
    status == "declined" || status == "rejected"

private val FAMILY_CODE_PATTERN = Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}")
private val FAMILY_CODE_STRIP = Regex("[\\s-]+")
private val FAMILY_RELATIONS = listOf("mother", "father", "daughter", "son", "sister", "brother", "spouse", "friend", "")
private val REPEAT_RULES = listOf("Once", "Daily", "Weekly", "Monthly", "Yearly")
private val ANNOUNCEMENT_LANGUAGES = listOf(
    "ar", "bn", "de", "en", "es", "fa", "fr", "gu", "hi", "id",
    "it", "ja", "kn", "ko", "ml", "mr", "nl", "pa", "pl", "pt",
    "ru", "ta", "te", "th", "tr", "uk", "ur", "vi", "zh-CN", "zh-TW",
)

private val RELATION_ALIASES = mapOf(
    "father" to listOf("father", "dad", "papa", "baba", "abbu", "pitaji"),
    "mother" to listOf("mother", "mom", "mummy", "maa", "amma", "ammi"),
    "spouse" to listOf("spouse", "wife", "husband", "partner"),
    "brother" to listOf("brother", "bro", "bhaiya", "bhai"),
    "sister" to listOf("sister", "sis", "didi", "behen"),
    "son" to listOf("son", "beta"),
    "daughter" to listOf("daughter", "beti"),
)

private enum class FamilyForm(val title: Int, val field: Int) {
    CREATE(R.string.fam_create, R.string.fam_family_name),
    JOIN_CODE(R.string.fam_join_code, R.string.fam_code),
    JOIN_INVITE(R.string.fam_join_invite, R.string.fam_token),
}

private enum class FamilyCodeKind { INVITE, PERMANENT }
private enum class PendingTaskAction { CANCEL, DONE, DECLINE }
private enum class DirectionFilter { ALL, RECEIVED, SENT }

private data class FamilyCodeDialogState(val kind: FamilyCodeKind, val code: String)

private data class MultiAssignmentDraft(
    val id: String,
    val title: String,
    val notes: String,
    val due: Instant,
    val zone: ZoneId,
    val repeatRule: String,
    val announcement: PersonalTaskAnnouncement?,
    val assigneeIds: List<String>,
    val notifyIds: List<String>,
    val completionMode: FamilyCompletionMode,
)

internal data class SmartSuggestion(val member: FamilyMember, val role: FamilyRole)

/**
 * Groups sent sibling assignments that share a [FamilyAssignment.bundleId] into one UI card
 * so the sender sees a unified multi-recipient view instead of duplicate rows.
 */
private data class FamilyTaskCardModel(
    val key: String,
    val primary: FamilyAssignment,
    val siblings: List<FamilyAssignment>,
)

private fun normalizeFamilyCode(raw: String): String =
    raw.replace(FAMILY_CODE_STRIP, "").uppercase(Locale.ROOT)

private fun friendlyZoneShort(zone: ZoneId, locale: Locale): String =
    zone.getDisplayName(TextStyle.SHORT, locale)

private fun differentZoneLabel(zone: ZoneId?, localZone: ZoneId = ZoneId.systemDefault(), locale: Locale): String? {
    if (zone == null || zone == localZone) return null
    return friendlyZoneShort(zone, locale)
}

private fun friendlyFamilyError(context: Context, error: Exception): String = context.getString(when {
    error is FamilyRequestRejected && error.reason == "try_later" -> R.string.fam_ui_rate_limited
    error is FamilyRequestRejected && error.reason == "invite_unavailable" -> R.string.fam_ui_invite_invalid
    error is SupabaseHttpException && error.status in setOf(400, 404, 422) -> R.string.fam_ui_request_invalid
    error is SupabaseHttpException && error.status == 409 -> R.string.fam_ui_reminder_changed
    error is IOException -> R.string.fam_ui_offline
    else -> R.string.fam_request_error
})

internal fun deterministicParticipantId(draftId: String, memberId: String): String =
    UUID.nameUUIDFromBytes("$draftId:$memberId".toByteArray(Charsets.UTF_8)).toString()

internal fun detectMentionedMembers(
    text: String,
    members: List<FamilyMember>,
    selectedAssignees: Set<String>,
    selectedNotify: Set<String>,
): List<SmartSuggestion> {
    val lower = text.lowercase(Locale.ROOT)
    if (lower.isBlank()) return emptyList()
    val hits = mutableListOf<Pair<Int, FamilyMember>>()
    for (member in members) {
        if (!member.iCanAssign) continue
        val tokens = buildList {
            member.displayName.trim().lowercase(Locale.ROOT).takeIf { it.length >= 2 }?.let { full ->
                add(full)
                full.split(' ').firstOrNull()?.takeIf { it.length >= 2 }?.let(::add)
            }
            member.relation?.lowercase(Locale.ROOT)?.let { rel ->
                add(rel)
                RELATION_ALIASES[rel]?.let(::addAll)
            }
        }.distinct()

        var bestIndex = Int.MAX_VALUE
        for (token in tokens) {
            val match = Regex("(?<!\\p{L}\\p{N})${Regex.escape(token)}(?!\\p{L}\\p{N})").find(lower)
            if (match != null && match.range.first < bestIndex) {
                bestIndex = match.range.first
            }
        }
        if (bestIndex != Int.MAX_VALUE) {
            hits.add(bestIndex to member)
        }
    }
    hits.sortBy { it.first }

    val suggestions = mutableListOf<SmartSuggestion>()
    var hasAssignee = selectedAssignees.isNotEmpty()
    for ((idx, member) in hits) {
        if (member.id in selectedAssignees || member.id in selectedNotify) continue
        val before = lower.substring((idx - 12).coerceAtLeast(0), idx)
        val isForTarget = Regex("(?<!\\p{L}\\p{N})(for|about)\\s*$").containsMatchIn(before)
        val role = if (isForTarget && hasAssignee) FamilyRole.NOTIFY else FamilyRole.ASSIGNEE
        if (role == FamilyRole.ASSIGNEE) hasAssignee = true
        suggestions.add(SmartSuggestion(member, role))
    }
    return suggestions
}

private fun groupAssignmentsForDisplay(items: List<FamilyAssignment>): List<FamilyTaskCardModel> {
    val result = mutableListOf<FamilyTaskCardModel>()
    val consumedBundles = mutableSetOf<String>()
    val byBundle = items
        .filter { it.direction == FamilyDirection.SENT && it.bundleId != null }
        .groupBy { it.bundleId!! }

    for (item in items) {
        if (item.direction == FamilyDirection.SENT && item.bundleId != null) {
            val bId = item.bundleId
            if (bId in consumedBundles) continue
            consumedBundles.add(bId)
            val group = byBundle[bId].orEmpty()
            result.add(FamilyTaskCardModel("bundle:$bId", group.first(), group))
        } else {
            result.add(FamilyTaskCardModel(item.id, item, listOf(item)))
        }
    }
    return result
}

@Composable
private fun FamilyPanel(
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (highlighted) colors.primary else colors.surface,
        contentColor = if (highlighted) colors.onPrimary else colors.onSurface,
        border = if (highlighted) null else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun StatusPill(text: String, containerColor: Color, contentColor: Color) {
    Surface(shape = RoundedCornerShape(999.dp), color = containerColor, contentColor = contentColor) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
        )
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
    pendingFamilyInvite: String? = null,
    onConsumeFamilyInvite: () -> Unit = {},
    timeFormatMode: String = "12h",
) {
    if (session == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    reminderLabel("Family"),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                )
                FamilyPanel {
                    Text(stringResource(R.string.fam_share), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.fam_create) + " · " + stringResource(R.string.fam_join_invite))
                    Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.fam_login))
                    }
                }
            }
        }
    } else key(session) {
        SignedInFamily(
            session = session,
            rpc = rpc,
            onAssignmentsChanged = onAssignmentsChanged,
            onEnableDelivery = onEnableDelivery,
            modifier = modifier,
            pendingFamilyInvite = pendingFamilyInvite,
            onConsumeFamilyInvite = onConsumeFamilyInvite,
            timeFormatMode = timeFormatMode,
        )
    }
}

@Composable
private fun SignedInFamily(
    session: VerifiedSession,
    rpc: SupabaseRpc,
    onAssignmentsChanged: () -> Unit,
    onEnableDelivery: () -> Unit,
    modifier: Modifier,
    pendingFamilyInvite: String? = null,
    onConsumeFamilyInvite: () -> Unit = {},
    timeFormatMode: String = "12h",
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val use24Hour = resolveReminder24Hour(context, timeFormatMode)
    val clock = remember(locale, use24Hour) { reminderClockFormatter(locale, use24Hour) }
    val dateFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
    val clipboard = LocalClipboard.current
    val app = context.applicationContext as PingMeeApp
    val sync = requireNotNull(app.backend).sync
    val localZone = remember { ZoneId.systemDefault() }

    val alarms by remember(session) { app.familyAlarms.observe(session.authUserId) }
        .collectAsStateWithLifecycle(emptyList())

    var groups by remember { mutableStateOf(emptyList<FamilyGroup>()) }
    var assignments by remember { mutableStateOf(emptyList<FamilyAssignment>()) }
    var members by remember { mutableStateOf(emptyList<FamilyMember>()) }
    var group by remember { mutableStateOf<FamilyGroup?>(null) }

    var showPast by rememberSaveable(session.authUserId) { mutableStateOf(false) }
    var directionFilterName by rememberSaveable(session.authUserId) { mutableStateOf(DirectionFilter.ALL.name) }
    var now by remember { mutableStateOf(Instant.now()) }
    var editingId by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var formName by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var prefilledInviteValue by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var composingNew by rememberSaveable(session.authUserId) { mutableStateOf(false) }
    var preselectedMemberId by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var managing by rememberSaveable(session.authUserId) { mutableStateOf(false) }
    var historyLimit by rememberSaveable(session.authUserId) { mutableIntStateOf(20) }
    var pendingActionId by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var pendingActionName by rememberSaveable(session.authUserId) { mutableStateOf<String?>(null) }
    var coverReloadNonce by remember { mutableIntStateOf(0) }
    var codeDialog by remember { mutableStateOf<FamilyCodeDialogState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    val form = formName?.let { runCatching { FamilyForm.valueOf(it) }.getOrNull() }
    val directionFilter = runCatching { DirectionFilter.valueOf(directionFilterName) }.getOrDefault(DirectionFilter.ALL)
    val editing = editingId?.let { id -> assignments.firstOrNull { it.id == id } }
    val pendingAction = pendingActionId?.let { id -> assignments.firstOrNull { it.id == id } }
        ?.let { task ->
            pendingActionName?.let { name -> runCatching { PendingTaskAction.valueOf(name) }.getOrNull() }
                ?.let { action -> task to action }
        }

    suspend fun refresh(preferredGroupId: String? = null) {
        val latestGroups = rpc.familyGroups(session)
        val selected = preferredGroupId?.let { target -> latestGroups.firstOrNull { it.id == target } }
            ?: latestGroups.firstOrNull { it.id == group?.id }
            ?: latestGroups.firstOrNull()
        if (selected?.id != group?.id) {
            codeDialog = null
            composingNew = false
            preselectedMemberId = null
            managing = false
        }
        val (latestMembers, latestTasks) = coroutineScope {
            val membersJob = async { selected?.let { rpc.familyMembers(session, it.id) }.orEmpty() }
            val tasksJob = async { sync.familyTasks(session) }
            membersJob.await() to tasksJob.await()
        }
        groups = latestGroups
        assignments = latestTasks
        members = latestMembers
        group = selected
        coverReloadNonce++
    }

    suspend fun work(action: suspend () -> Unit) {
        busy = true
        problem = null
        try {
            action()
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            problem = friendlyFamilyError(context, failure)
        } finally {
            busy = false
        }
    }

    fun launch(action: suspend () -> Unit) {
        if (!busy) scope.launch { work(action) }
    }

    var familyChangesDirty by remember(session.authUserId) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        work { refresh() }
        sync.familyChanges.collect {
            if (busy) {
                familyChangesDirty = true
            } else {
                work { assignments = sync.familyTasks(session) }
            }
        }
    }

    LaunchedEffect(busy, familyChangesDirty) {
        if (!busy && familyChangesDirty) {
            familyChangesDirty = false
            work { assignments = sync.familyTasks(session) }
        }
    }

    LaunchedEffect(pendingFamilyInvite) {
        val invite = pendingFamilyInvite?.trim()?.takeIf { it.isNotEmpty() } ?: return@LaunchedEffect
        val route = parseFamilyInviteRoute(invite)
        prefilledInviteValue = route.value
        formName = if (route.isInvite) FamilyForm.JOIN_INVITE.name else FamilyForm.JOIN_CODE.name
        onConsumeFamilyInvite()
    }

    val tasks = remember(assignments, alarms) {
        val local = alarms.associateBy { it.id }
        assignments.map { task ->
            if (task.recipientAcceptance == FamilyAcceptance.REJECTED) return@map task.copy(status = "rejected")
            if (task.recipientAcceptance == FamilyAcceptance.PENDING) return@map task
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
        val hasTimedTasks = tasks.any { it.status == "active" || it.status == "snoozed" }
        if (!hasTimedTasks) return@LaunchedEffect
        while (true) {
            now = Instant.now()
            val next = tasks.firstOrNull { it.due > now }?.due ?: break
            delay((next.toEpochMilli() - now.toEpochMilli()).coerceIn(1L, 60_000L))
        }
    }

    val allGroupedCards = remember(tasks) { groupAssignmentsForDisplay(tasks) }
    val (upcomingCards, pastCards) = remember(allGroupedCards, now) {
        allGroupedCards.partition { card ->
            card.siblings.any { it.upcoming(now) || (it.status == "snoozed" && it.due > now) }
        }
    }
    val upcoming = remember(tasks, now) {
        tasks.filter { it.upcoming(now) || (it.status == "snoozed" && it.due > now) }
    }
    val past = remember(tasks, now) {
        tasks.filterNot { it.upcoming(now) || (it.status == "snoozed" && it.due > now) }
    }
    val groupedCards = remember(upcomingCards, pastCards, showPast, directionFilter) {
        val base = if (showPast) pastCards.asReversed() else upcomingCards
        when (directionFilter) {
            DirectionFilter.ALL -> base
            DirectionFilter.RECEIVED -> base.filter { it.primary.direction == FamilyDirection.RECEIVED }
            DirectionFilter.SENT -> base.filter { it.primary.direction == FamilyDirection.SENT }
        }
    }
    val visibleCards = remember(groupedCards, showPast, historyLimit) {
        if (showPast) groupedCards.take(historyLimit) else groupedCards
    }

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
                PingMeeBrandBar()
            }
            val selected = group
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        selected?.label ?: reminderLabel("Family"),
                        Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    TextButton(onClick = { launch { refresh(); onAssignmentsChanged() } }, enabled = !busy) {
                        Text(stringResource(R.string.fam_refresh))
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                problem?.let {
                    Text(
                        it,
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (selected == null && !busy && problem == null) {
                item {
                    val colors = MaterialTheme.colorScheme
                    var inlineCode by rememberSaveable(session.authUserId) { mutableStateOf("") }
                    val normalizedInline = normalizeFamilyCode(inlineCode)
                    val inlineValid = normalizedInline.matches(FAMILY_CODE_PATTERN)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FamilyHeroIllustration(Modifier.size(width = 220.dp, height = 148.dp))
                        PingMeeGradientPillButton(
                            text = stringResource(R.string.fam_create),
                            onClick = { formName = FamilyForm.CREATE.name },
                            enabled = !busy,
                            leadingContent = { Glyph("Add", Modifier.size(18.dp), color = Color.White) },
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = colors.surfaceContainerLow,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Glyph("Family", Modifier.size(22.dp), color = colors.primary)
                                    Text(
                                        text = stringResource(R.string.fam_join_code),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.fam_code),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                                OutlinedTextField(
                                    value = inlineCode,
                                    onValueChange = { inlineCode = normalizeFamilyCode(it).take(8) },
                                    placeholder = { Text(stringResource(R.string.fam_code)) },
                                    singleLine = true,
                                    enabled = !busy,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = colors.surface,
                                        unfocusedContainerColor = colors.surface,
                                        unfocusedBorderColor = colors.outlineVariant,
                                    ),
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Characters,
                                        imeAction = ImeAction.Done,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                PingMeeGradientPillButton(
                                    text = stringResource(R.string.fam_join_code),
                                    enabled = !busy && inlineValid,
                                    onClick = {
                                        launch {
                                            val joinedId = rpc.joinByFamilyCode(session, normalizedInline)
                                            inlineCode = ""
                                            refresh(preferredGroupId = joinedId)
                                        }
                                    },
                                )
                                PingMeeSoftPillButton(
                                    text = stringResource(R.string.fam_join_invite),
                                    enabled = !busy,
                                    outlined = true,
                                    onClick = { formName = FamilyForm.JOIN_INVITE.name },
                                )
                            }
                        }
                        TextButton(onClick = onEnableDelivery, enabled = !busy) {
                            Text(stringResource(R.string.fam_enable))
                        }
                    }
                }
            }

            if (selected != null) {
                if (groups.size > 1) item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        groups.forEach { family ->
                            FilterChip(
                                selected = selected.id == family.id,
                                onClick = {
                                    launch {
                                        members = rpc.familyMembers(session, family.id)
                                        group = family
                                        managing = false
                                        codeDialog = null
                                        composingNew = false
                                        preselectedMemberId = null
                                        coverReloadNonce++
                                    }
                                },
                                label = { Text(family.label) },
                                enabled = !busy,
                            )
                        }
                    }
                }

                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.fam_your_family), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f))
                            Text(selected.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            val count = members.size + 1
                            val role = if (selected.owner) stringResource(R.string.fam_owner) else stringResource(R.string.fam_member)
                            Text(
                                text = stringResource(R.string.fam_members) + " · ${numbers.format(count)} · $role",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (members.any { it.iCanAssign }) {
                                    Button(
                                        onClick = {
                                            preselectedMemberId = null
                                            composingNew = true
                                        },
                                        enabled = !busy,
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onPrimary,
                                            contentColor = MaterialTheme.colorScheme.primary,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    ) { Text(stringResource(R.string.fam_assign), fontWeight = FontWeight.Bold) }
                                }
                                if (selected.owner) {
                                    OutlinedButton(
                                        onClick = {
                                            launch {
                                                codeDialog = FamilyCodeDialogState(
                                                    FamilyCodeKind.INVITE,
                                                    rpc.issueFamilyInvite(session, selected.id),
                                                )
                                            }
                                        },
                                        enabled = !busy,
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimary),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.45f)),
                                        modifier = Modifier.weight(1f),
                                    ) { Text(stringResource(R.string.fam_invite)) }
                                }
                            }
                        }
                    }
                }

                if (selected.coverPath != null || selected.owner) {
                    item(key = "photo:${selected.id}") {
                        FamilyCover(
                            group = selected,
                            session = session,
                            rpc = rpc,
                            reloadNonce = coverReloadNonce,
                            onSaved = {
                                val updated = selected.copy(coverPath = "family-covers/${selected.id}/cover.webp")
                                groups = groups.map { if (it.id == updated.id) updated else it }
                                if (group?.id == updated.id) group = updated
                            },
                            onDeleted = {
                                val updated = selected.copy(coverPath = null)
                                groups = groups.map { if (it.id == updated.id) updated else it }
                                if (group?.id == updated.id) group = updated
                            },
                        )
                    }
                }

                if (members.isNotEmpty()) {
                    item(key = "avatars:${selected.id}") {
                        val colors = MaterialTheme.colorScheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            members.forEach { member ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.clickable(enabled = !busy && member.iCanAssign) {
                                        preselectedMemberId = member.id
                                        composingNew = true
                                    },
                                ) {
                                    Surface(
                                        modifier = Modifier.size(56.dp),
                                        shape = CircleShape,
                                        color = colors.primaryContainer,
                                        border = BorderStroke(
                                            width = 2.dp,
                                            color = if (member.iCanAssign) colors.secondary else colors.outlineVariant,
                                        ),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = member.displayName.take(1).uppercase(locale),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.onPrimaryContainer,
                                            )
                                        }
                                    }
                                    Text(
                                        text = member.displayName.split(' ').firstOrNull() ?: member.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (member.iCanAssign) colors.secondary else colors.onSurfaceVariant,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.fam_members),
                            Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        TextButton(onClick = { managing = !managing }, enabled = !busy) {
                            Text(if (managing) stringResource(R.string.fam_close) else stringResource(R.string.fam_manage))
                        }
                    }
                }

                if (managing) item {
                    FamilyPanel {
                        Text(
                            stringResource(R.string.fam_settings),
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val sharingLocalZone = selected.sharedZone == localZone.id
                        val localZoneLabel = friendlyZoneShort(localZone, locale)
                        if (selected.sharedZone != null) {
                            val sharedDisplay = runCatching { ZoneId.of(selected.sharedZone) }
                                .map { friendlyZoneShort(it, locale) }
                                .getOrDefault(localZoneLabel)
                            Text(
                                text = stringResource(R.string.fam_shared_zone, sharedDisplay),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onEnableDelivery, enabled = !busy) {
                                Text(stringResource(R.string.fam_enable))
                            }
                            OutlinedButton(
                                onClick = {
                                    launch {
                                        rpc.shareFamilyZone(session, selected.id, localZone.takeUnless { sharingLocalZone })
                                        runCatching { refresh() }
                                    }
                                },
                                enabled = !busy,
                            ) {
                                Text(
                                    if (sharingLocalZone) stringResource(R.string.fam_stop_sharing_zone)
                                    else stringResource(R.string.fam_share_zone, localZoneLabel),
                                )
                            }
                            if (selected.owner) {
                                OutlinedButton(
                                    onClick = {
                                        launch {
                                            codeDialog = FamilyCodeDialogState(
                                                FamilyCodeKind.PERMANENT,
                                                rpc.familyCode(session, selected.id, rotate = false),
                                            )
                                        }
                                    },
                                    enabled = !busy,
                                ) { Text(stringResource(R.string.fam_show_code)) }
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { formName = FamilyForm.CREATE.name }, enabled = !busy) {
                                Text(stringResource(R.string.fam_create))
                            }
                            TextButton(onClick = { formName = FamilyForm.JOIN_CODE.name }, enabled = !busy) {
                                Text(stringResource(R.string.fam_join_code))
                            }
                            TextButton(onClick = { formName = FamilyForm.JOIN_INVITE.name }, enabled = !busy) {
                                Text(stringResource(R.string.fam_join_invite))
                            }
                        }
                    }
                }

                if (members.isEmpty()) {
                    item {
                        FamilyPanel {
                            Text(
                                stringResource(R.string.fam_no_other_members),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                items(members, key = { "member:${it.id}" }) { member ->
                    val colors = MaterialTheme.colorScheme
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surfaceContainerLow,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        onClick = {
                            if (member.iCanAssign && !busy) {
                                preselectedMemberId = member.id
                                composingNew = true
                            }
                        },
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.primaryContainer,
                                    border = BorderStroke(1.5.dp, colors.secondary.copy(alpha = 0.55f)),
                                ) {
                                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = member.displayName.take(1).uppercase(locale),
                                            fontWeight = FontWeight.Bold,
                                            color = colors.onPrimaryContainer,
                                        )
                                    }
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = member.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    val detail = listOfNotNull(
                                        displayFamilyRelation(context, member.relation),
                                        differentZoneLabel(member.timeZone, localZone, locale),
                                    ).joinToString(" · ")
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        StatusPill(
                                            text = detail.ifBlank { stringResource(R.string.fam_member) },
                                            containerColor = colors.primaryContainer,
                                            contentColor = colors.onPrimaryContainer,
                                        )
                                        if (!member.iCanAssign) {
                                            StatusPill(
                                                text = stringResource(R.string.fam_blocked),
                                                containerColor = colors.surfaceVariant,
                                                contentColor = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                if (member.iCanAssign) {
                                    PingMeeChevron()
                                }
                            }
                            if (managing) {
                                var choosing by rememberSaveable(member.id) { mutableStateOf(false) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { choosing = true }, enabled = !busy) {
                                        Text(
                                            member.relation?.let { localizedMyFamilyRelation(context, it) }
                                                ?: stringResource(R.string.fam_relationship),
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            launch {
                                                rpc.familyAssignmentConsent(session, selected.id, member.id, allow = !member.canAssignToMe)
                                                onAssignmentsChanged()
                                                runCatching { refresh() }
                                            }
                                        },
                                        enabled = !busy,
                                    ) {
                                        Text(if (member.canAssignToMe) stringResource(R.string.fam_stop) else stringResource(R.string.fam_allow))
                                    }
                                }
                                if (choosing) AlertDialog(
                                    onDismissRequest = { choosing = false },
                                    title = { Text(stringResource(R.string.fam_relation_question, member.displayName)) },
                                    text = {
                                        Column(Modifier.verticalScroll(rememberScrollState())) {
                                            FAMILY_RELATIONS.forEach { role ->
                                                TextButton(onClick = {
                                                    choosing = false
                                                    launch {
                                                        rpc.setFamilyRelation(session, selected.id, member.id, role)
                                                        onAssignmentsChanged()
                                                        runCatching { refresh() }
                                                    }
                                                }) {
                                                    Text(
                                                        if (role.isEmpty()) stringResource(R.string.fam_rel_none)
                                                        else displayFamilyRelation(context, role).orEmpty(),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.fam_close)) }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item {
                val colors = MaterialTheme.colorScheme
                val chipColors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.surface,
                    labelColor = colors.onSurface,
                    selectedContainerColor = colors.primary,
                    selectedLabelColor = colors.onPrimary,
                )
                Text(
                    stringResource(R.string.fam_shared) + if (groups.size > 1) " · " + reminderLabel("All") else "",
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showPast,
                        onClick = { showPast = false },
                        shape = RoundedCornerShape(999.dp),
                        colors = chipColors,
                        label = { Text(reminderLabel("Upcoming") + " (${numbers.format(upcoming.size)})") },
                    )
                    FilterChip(
                        selected = showPast,
                        onClick = { showPast = true },
                        shape = RoundedCornerShape(999.dp),
                        colors = chipColors,
                        label = { Text(stringResource(R.string.fam_past) + " (${numbers.format(past.size)})") },
                    )
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = directionFilter == DirectionFilter.ALL,
                        onClick = { directionFilterName = DirectionFilter.ALL.name },
                        shape = RoundedCornerShape(999.dp),
                        colors = chipColors,
                        label = { Text(reminderLabel("All")) },
                    )
                    FilterChip(
                        selected = directionFilter == DirectionFilter.RECEIVED,
                        onClick = { directionFilterName = DirectionFilter.RECEIVED.name },
                        shape = RoundedCornerShape(999.dp),
                        colors = chipColors,
                        label = { Text(stringResource(R.string.ui_received)) },
                    )
                    FilterChip(
                        selected = directionFilter == DirectionFilter.SENT,
                        onClick = { directionFilterName = DirectionFilter.SENT.name },
                        shape = RoundedCornerShape(999.dp),
                        colors = chipColors,
                        label = { Text(stringResource(R.string.fam_sent)) },
                    )
                }
            }

            if (visibleCards.isEmpty() && !busy && problem == null) item {
                FamilyPanel {
                    com.pingmee.app.ui.theme.EmptyState("Family", stringResource(R.string.fam_empty))
                }
            }

            items(visibleCards, key = { it.key }) { card ->
                FamilyAssignmentCard(
                    card = card,
                    busy = busy,
                    past = showPast,
                    localZone = localZone,
                    clock = clock,
                    dateFormat = dateFormat,
                    onEdit = { editingId = card.primary.id },
                    onRefresh = { launch { refresh(); onAssignmentsChanged() } },
                    onReply = { task, action ->
                        launch {
                            if (!stillActive(task)) return@launch
                            val state = try {
                                sync.respondToFamilyAssignment(session, task, action)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                // A concurrent response or revision change must refresh the card.
                                try {
                                    assignments = sync.familyTasks(session)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    // Keep the last verified card and show the localized error below.
                                }
                                throw failure
                            }
                            assignments = assignments.map {
                                if (it.id == task.id && it.revision == task.revision && it.due == task.due)
                                    it.copy(recipientAcceptance = state) else it
                            }
                            onAssignmentsChanged()
                        }
                    },
                    onAct = { task, action ->
                        pendingActionId = task.id
                        pendingActionName = action.name
                    },
                )
            }

            if (showPast && visibleCards.size < groupedCards.size) item {
                OutlinedButton(
                    onClick = { historyLimit += 20 },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.fam_history)) }
            }
        }
    }

    form?.let { input ->
        LaunchedEffect(input) { problem = null }
        var value by rememberSaveable(input, prefilledInviteValue) {
            mutableStateOf(if (input != FamilyForm.CREATE) prefilledInviteValue.orEmpty() else "")
        }
        val creating = input == FamilyForm.CREATE
        val normalized = if (creating) value.trim() else normalizeFamilyCode(value)
        val valid = if (creating) normalized.isNotEmpty() else normalized.matches(FAMILY_CODE_PATTERN)
        AlertDialog(
            onDismissRequest = { if (!busy) { formName = null; prefilledInviteValue = null; problem = null } },
            title = { Text(stringResource(input.title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { raw ->
                            value = if (creating) raw.take(50) else normalizeFamilyCode(raw).take(8)
                        },
                        label = { Text(stringResource(input.field)) },
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(
                            capitalization = if (creating) KeyboardCapitalization.Words else KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done,
                        ),
                        isError = !creating && normalized.length >= 8 && !valid,
                        supportingText = {
                            if (!creating) Text(stringResource(R.string.fam_code))
                        },
                    )
                    problem?.let {
                        Text(
                            it,
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        launch {
                            val createdOrJoinedId = when (input) {
                                FamilyForm.CREATE -> rpc.createFamilyGroup(session, normalized)
                                FamilyForm.JOIN_CODE -> rpc.joinByFamilyCode(session, normalized)
                                FamilyForm.JOIN_INVITE -> rpc.joinByFamilyInvite(session, normalized)
                            }
                            formName = null
                            prefilledInviteValue = null
                            refresh(preferredGroupId = createdOrJoinedId)
                        }
                    },
                    enabled = !busy && valid,
                ) { Text(if (creating) stringResource(R.string.fam_create_action) else stringResource(R.string.fam_join)) }
            },
            dismissButton = {
                TextButton(onClick = { formName = null; prefilledInviteValue = null; problem = null }, enabled = !busy) { Text(reminderLabel("Cancel")) }
            },
        )
    }

    codeDialog?.let { activeCode ->
        var copied by remember(activeCode.code) { mutableStateOf(false) }
        LaunchedEffect(copied) {
            if (copied) {
                delay(2_000L)
                copied = false
            }
        }
        val isInvite = activeCode.kind == FamilyCodeKind.INVITE
        val inviteUrl = if (isInvite) {
            "https://www.pingmeeapp.in/family/?token=${activeCode.code}"
        } else {
            "https://www.pingmeeapp.in/family/?code=${activeCode.code}"
        }
        AlertDialog(
            onDismissRequest = { if (!busy) codeDialog = null },
            title = { Text(if (isInvite) stringResource(R.string.fam_token) else stringResource(R.string.fam_show_code)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectionContainer {
                        Text(
                            text = activeCode.code,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    SelectionContainer {
                        Text(
                            text = inviteUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("invite", inviteUrl)))
                                    copied = true
                                }
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(999.dp),
                        ) { Text(stringResource(if (copied) R.string.fam_ui_link_copied else R.string.fam_ui_copy_link)) }
                        Button(
                            onClick = {
                                val shareText = context.getString(
                                    if (isInvite) R.string.fam_ui_share_invite else R.string.fam_ui_share_family,
                                    inviteUrl, activeCode.code,
                                )
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                runCatching { context.startActivity(Intent.createChooser(sendIntent, null)) }
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(999.dp),
                        ) { Text(stringResource(R.string.ui_share)) }
                    }
                    problem?.let {
                        Text(
                            it,
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            dismissButton = {
                val activeGroup = group
                if (isInvite && activeGroup != null) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            launch {
                                rpc.revokeFamilyInvite(session, activeGroup.id, activeCode.code)
                                codeDialog = null
                            }
                        },
                    ) { Text(stringResource(R.string.fam_revoke)) }
                } else if (!isInvite && activeGroup?.owner == true) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            launch {
                                val rotated = rpc.familyCode(session, activeGroup.id, rotate = true)
                                codeDialog = FamilyCodeDialogState(FamilyCodeKind.PERMANENT, rotated)
                            }
                        },
                    ) { Text(stringResource(R.string.ui_rotate)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { codeDialog = null }, enabled = !busy) { Text(stringResource(R.string.fam_close)) }
            },
        )
    }

    pendingAction?.let { (task, action) ->
        val current = stillActive(task)
        val actionLabel = when (action) {
            PendingTaskAction.DECLINE -> stringResource(R.string.fam_decline)
            PendingTaskAction.DONE -> stringResource(R.string.fam_done)
            PendingTaskAction.CANCEL -> stringResource(R.string.fam_cancel)
        }
        AlertDialog(
            onDismissRequest = { if (!busy) { pendingActionId = null; pendingActionName = null } },
            title = { Text(actionLabel) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(task.title)
                    if (!current) Text(stringResource(R.string.fam_reminder_changed_past_due))
                    problem?.let {
                        Text(
                            it,
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        launch {
                            val updatedIds: Set<String>
                            if (task.direction == FamilyDirection.SENT) {
                                val targets = if (task.bundleId != null) {
                                    assignments.filter {
                                        it.bundleId == task.bundleId && it.direction == FamilyDirection.SENT && it.upcoming(Instant.now())
                                    }
                                } else listOf(task)
                                val cancelledIds = mutableSetOf<String>()
                                try {
                                    for (target in targets) {
                                        rpc.cancelFamilyReminder(session, target)
                                        cancelledIds.add(target.id)
                                    }
                                } catch (failure: CancellationException) {
                                    throw failure
                                } catch (failure: Exception) {
                                    if (cancelledIds.isNotEmpty()) {
                                        assignments = applyOptimisticFamilyAction(assignments, cancelledIds, "cancelled")
                                        onAssignmentsChanged()
                                        runCatching { refresh() }
                                    }
                                    throw failure
                                }
                                updatedIds = cancelledIds
                            } else {
                                sync.finishFamilyReminder(session, task, decline = action == PendingTaskAction.DECLINE)
                                updatedIds = setOf(task.id)
                            }
                            val status = when {
                                task.direction == FamilyDirection.SENT -> "cancelled"
                                action == PendingTaskAction.DECLINE -> "declined"
                                else -> "done"
                            }
                            assignments = applyOptimisticFamilyAction(assignments, updatedIds, status)
                            pendingActionId = null
                            pendingActionName = null
                            onAssignmentsChanged()
                            runCatching { refresh() }
                        }
                    },
                    enabled = !busy && current,
                ) { Text(actionLabel) }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingActionId = null; pendingActionName = null },
                    enabled = !busy,
                ) { Text(stringResource(R.string.fam_back)) }
            },
        )
    }

    editing?.let { task ->
        val current = stillActive(task)
        FamilyAssignmentEditor(
            members = members,
            preselectedMemberId = null,
            localZone = localZone,
            clock = clock,
            dateFormat = dateFormat,
            use24Hour = use24Hour,
            busy = busy,
            problem = problem,
            onClose = { editingId = null },
            existing = task,
            current = current,
        ) { draft ->
            launch {
                val updated = rpc.editFamilyReminder(
                    session, task, draft.title, draft.notes, draft.due,
                    draft.zone, announcement = draft.announcement,
                )
                assignments = assignments.map { if (it.id == task.id) updated else it }
                editingId = null
                onAssignmentsChanged()
                runCatching { refresh() }
            }
        }
    }

    val activeGroup = group
    if (composingNew && activeGroup != null) {
        FamilyAssignmentEditor(
            members = members,
            preselectedMemberId = preselectedMemberId,
            localZone = localZone,
            clock = clock,
            dateFormat = dateFormat,
            use24Hour = use24Hour,
            busy = busy,
            problem = problem,
            onClose = {
                composingNew = false
                preselectedMemberId = null
            },
        ) { draft ->
            launch {
                val latest = rpc.familyMembers(session, activeGroup.id)
                members = latest
                val assignableIds = latest.filter { it.iCanAssign }.map { it.id }.toSet()
                val validAssignees = draft.assigneeIds.filter { it in assignableIds }
                val validNotifies = draft.notifyIds.filter { it in assignableIds && it !in validAssignees }
                if (validAssignees.isEmpty()) {
                    composingNew = false
                    preselectedMemberId = null
                    problem = context.getString(R.string.fam_recipient_changed)
                    return@launch
                }
                if (validAssignees.size == 1 && validNotifies.isEmpty()) {
                    rpc.assignFamilyReminder(
                        session, activeGroup.id, validAssignees.first(), draft.id,
                        draft.title, draft.notes, draft.due, draft.zone, draft.repeatRule, draft.announcement,
                    )
                } else {
                    val specs = buildList {
                        validAssignees.forEach { memberId ->
                            add(FamilyParticipantSpec(deterministicParticipantId(draft.id, memberId), memberId, FamilyRole.ASSIGNEE))
                        }
                        validNotifies.forEach { memberId ->
                            add(FamilyParticipantSpec(deterministicParticipantId(draft.id, memberId), memberId, FamilyRole.NOTIFY))
                        }
                    }
                    rpc.assignFamilyReminderMulti(
                        session = session,
                        groupId = activeGroup.id,
                        bundleId = draft.id,
                        participants = specs,
                        title = draft.title,
                        notes = draft.notes,
                        due = draft.due,
                        zone = draft.zone,
                        repeatRule = draft.repeatRule,
                        completionMode = draft.completionMode,
                        announcement = draft.announcement,
                    )
                }
                composingNew = false
                preselectedMemberId = null
                onAssignmentsChanged()
                runCatching { refresh() }
            }
        }
    }
}

@Composable
private fun FamilyAssignmentCard(
    card: FamilyTaskCardModel,
    busy: Boolean,
    past: Boolean,
    localZone: ZoneId,
    clock: DateTimeFormatter,
    dateFormat: DateTimeFormatter,
    onEdit: () -> Unit,
    onRefresh: () -> Unit,
    onReply: (FamilyAssignment, FamilyAcceptanceAction) -> Unit,
    onAct: (FamilyAssignment, PendingTaskAction) -> Unit,
) {
    val task = card.primary
    val locale = LocalConfiguration.current.locales[0]
    val isReceived = task.direction == FamilyDirection.RECEIVED
    val needsReply = isReceived && !past && task.status == "active" &&
        task.recipientAcceptance == FamilyAcceptance.PENDING
    val replyUnverified = isReceived && !past && task.recipientAcceptance == FamilyAcceptance.UNVERIFIED
    val isHighlighted = needsReply || (isReceived && !past && task.status == "active" &&
        task.role == FamilyRole.ASSIGNEE && task.recipientAcceptance == null)
    val colors = MaterialTheme.colorScheme
    FamilyPanel(highlighted = isHighlighted) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Glyph(PingMeeIcons.reminderKey("Family", title = task.title), Modifier.size(32.dp))
            Text(
                text = task.title,
                modifier = Modifier.weight(1f),
                style = if (isHighlighted) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.SemiBold,
            )
            val badgeText = when {
                !isReceived -> stringResource(R.string.fam_sent)
                task.role == FamilyRole.NOTIFY -> stringResource(R.string.tour_notifications)
                needsReply -> stringResource(R.string.fam_ui_needs_reply)
                replyUnverified -> stringResource(R.string.fam_ui_reply_unverified)
                else -> stringResource(R.string.ui_received)
            }
            val badgeContainer = when {
                isHighlighted -> colors.primaryContainer
                !isReceived -> colors.primaryContainer
                task.role == FamilyRole.NOTIFY -> colors.tertiaryContainer
                else -> colors.secondaryContainer
            }
            val badgeContent = when {
                isHighlighted -> colors.onPrimaryContainer
                !isReceived -> colors.onPrimaryContainer
                task.role == FamilyRole.NOTIFY -> colors.onTertiaryContainer
                else -> colors.onSecondaryContainer
            }
            StatusPill(badgeText, badgeContainer, badgeContent)
        }

        val zonedDue = task.due.atZone(task.timeZone)
        val due = dateFormat.format(zonedDue) + " · " + clock.format(zonedDue)
        val scheduleMeta = listOfNotNull(
            due,
            differentZoneLabel(task.timeZone, localZone, locale),
            reminderLabel(task.repeatRule).takeIf { task.repeatRule != "Once" },
        ).joinToString(" · ")
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Glyph(
                name = "Events",
                modifier = Modifier.size(16.dp),
                color = if (isHighlighted) colors.onPrimary.copy(alpha = 0.85f) else colors.primary,
            )
            Text(
                text = scheduleMeta,
                style = MaterialTheme.typography.bodySmall,
                color = if (isHighlighted) colors.onPrimary.copy(alpha = 0.9f) else colors.onSurfaceVariant,
            )
        }

        if (isReceived) {
            val context = LocalContext.current
            val sender = task.senderName ?: stringResource(R.string.fam_member_default)
            val relation = localizedFamilyRelation(context, task.senderRelation)
            Text(
                text = if (relation != null) stringResource(R.string.fam_from_sender_relation, sender, relation)
                else stringResource(R.string.fam_from_sender, sender),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isHighlighted) colors.onPrimary.copy(alpha = 0.9f) else colors.onSurface,
            )
        } else {
            // Grouped participant pills for sent reminders
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                card.siblings.forEach { sibling ->
                    val name = sibling.recipientName ?: stringResource(R.string.fam_member_default)
                    val roleTag = stringResource(if (sibling.role == FamilyRole.NOTIFY) R.string.fam_ui_notify else R.string.fam_ui_doer)
                    val stateTag = when {
                        sibling.status == "done" -> reminderLabel("Done")
                        sibling.status == "declined" -> stringResource(R.string.fam_status_declined)
                        sibling.status == "rejected" -> stringResource(R.string.fam_ui_rejected)
                        sibling.status == "cancelled" -> stringResource(R.string.fam_status_cancelled)
                        else -> when (sibling.delivery) {
                            FamilyDelivery.EXACT, FamilyDelivery.SCHEDULED -> stringResource(R.string.fam_delivery_scheduled)
                            FamilyDelivery.INEXACT -> stringResource(R.string.fam_delivery_inexact)
                            FamilyDelivery.ALERTS_OFF -> stringResource(R.string.fam_delivery_alerts_off)
                            FamilyDelivery.OVERDUE -> stringResource(R.string.fam_delivery_overdue)
                            FamilyDelivery.SYNC_PENDING -> stringResource(R.string.fam_pending)
                        }
                    }
                    val pillContainer = when {
                        sibling.status == "done" -> MaterialTheme.colorScheme.secondaryContainer
                        isFamilyErrorStatus(sibling.status) -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val pillContent = when {
                        sibling.status == "done" -> MaterialTheme.colorScheme.onSecondaryContainer
                        isFamilyErrorStatus(sibling.status) -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    StatusPill(
                        text = "$name · $roleTag: $stateTag",
                        containerColor = pillContainer,
                        contentColor = pillContent,
                    )
                }
            }
            if (card.siblings.count { it.role == FamilyRole.ASSIGNEE } >= 2 && !past) {
                Text(
                    text = if (task.completionMode == FamilyCompletionMode.ANY_ONE) {
                        stringResource(R.string.ui_anyone)
                    } else {
                        stringResource(R.string.ui_complete)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val assigneeSiblings = card.siblings.filter { it.role == FamilyRole.ASSIGNEE }
        val completedBy = card.siblings.firstNotNullOfOrNull { it.completedByName }
        val allAssigneesDone = assigneeSiblings.isNotEmpty() && assigneeSiblings.all { it.status == "done" }
        val showDoneHeader = completedBy != null &&
            (task.completionMode == FamilyCompletionMode.ANY_ONE || allAssigneesDone)
        if (showDoneHeader) {
            StatusPill(
                text = "${stringResource(R.string.done)} · $completedBy",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        } else if (past || task.status == "snoozed") {
            val statusText = when (task.status) {
                "done" -> reminderLabel("Done")
                "cancelled" -> stringResource(R.string.fam_status_cancelled)
                "declined" -> stringResource(R.string.fam_status_declined)
                "rejected" -> stringResource(R.string.fam_ui_rejected)
                "missed" -> reminderLabel("Missed")
                "delivered" -> stringResource(R.string.fam_status_delivered)
                "snoozed" -> stringResource(if (past) R.string.fam_status_past_due else R.string.fam_status_snoozed)
                else -> stringResource(R.string.fam_status_past_due)
            }
            StatusPill(
                text = statusText,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        task.announcement?.let {
            Text(
                stringResource(R.string.fam_announcement) + " · " + Locale.forLanguageTag(it.languageTag).getDisplayLanguage(locale),
                style = MaterialTheme.typography.labelMedium,
                color = if (isHighlighted) colors.onPrimary.copy(alpha = 0.85f) else colors.primary,
            )
            Text(it.text, style = MaterialTheme.typography.bodyMedium)
        }

        if (task.notes.isNotBlank()) {
            Text(task.notes, style = MaterialTheme.typography.bodyMedium)
        }

        if (!past && task.status == "active" && replyUnverified) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRefresh, enabled = !busy) {
                    Text(stringResource(R.string.fam_refresh))
                }
            }
        } else if (!past && task.status == "active" && !replyUnverified) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isReceived) {
                    if (card.siblings.size == 1) {
                        OutlinedButton(
                            onClick = onEdit,
                            enabled = !busy,
                            shape = RoundedCornerShape(999.dp),
                        ) { Text(stringResource(R.string.fam_edit)) }
                    }
                    TextButton(onClick = { onAct(task, PendingTaskAction.CANCEL) }, enabled = !busy) {
                        Text(stringResource(R.string.fam_cancel))
                    }
                } else if (isHighlighted) {
                    Button(
                        onClick = {
                            if (needsReply) onReply(task, FamilyAcceptanceAction.ACCEPT)
                            else onAct(task, PendingTaskAction.DONE)
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.onPrimary,
                            contentColor = colors.primary,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(if (needsReply) R.string.fam_ui_accept else R.string.fam_done),
                            fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            if (needsReply) onReply(task, FamilyAcceptanceAction.REJECT)
                            else onAct(task, PendingTaskAction.DECLINE)
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onPrimary),
                        border = BorderStroke(1.dp, colors.onPrimary.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(if (needsReply) R.string.fam_ui_reject else R.string.fam_decline)) }
                } else {
                    TextButton(onClick = { onAct(task, PendingTaskAction.DONE) }, enabled = !busy) {
                        Text(if (task.role == FamilyRole.NOTIFY) stringResource(R.string.fam_ui_got_it) else stringResource(R.string.fam_done))
                    }
                    if (task.role == FamilyRole.ASSIGNEE) {
                        TextButton(onClick = { onAct(task, PendingTaskAction.DECLINE) }, enabled = !busy) {
                            Text(stringResource(R.string.fam_decline))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyAssignmentEditor(
    members: List<FamilyMember>,
    preselectedMemberId: String?,
    localZone: ZoneId,
    clock: DateTimeFormatter,
    dateFormat: DateTimeFormatter,
    use24Hour: Boolean,
    busy: Boolean,
    problem: String?,
    onClose: () -> Unit,
    existing: FamilyAssignment? = null,
    current: Boolean = true,
    onSave: (MultiAssignmentDraft) -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    val assignableMembers = remember(members) { members.filter { it.iCanAssign } }

    var selectedAssignees by rememberSaveable(id) {
        mutableStateOf(
            if (existing != null) emptyList()
            else listOfNotNull(preselectedMemberId?.takeIf { mId -> assignableMembers.any { it.id == mId } }),
        )
    }
    var selectedNotify by rememberSaveable(id) { mutableStateOf(emptyList<String>()) }
    var completionModeName by rememberSaveable(id) { mutableStateOf(FamilyCompletionMode.ANY_ONE.name) }
    val completionMode = runCatching { FamilyCompletionMode.valueOf(completionModeName) }
        .getOrDefault(FamilyCompletionMode.ANY_ONE)

    val primaryMember = remember(selectedAssignees, assignableMembers) {
        selectedAssignees.firstOrNull()?.let { firstId -> assignableMembers.firstOrNull { it.id == firstId } }
    }
    val targetZone = existing?.timeZone ?: primaryMember?.timeZone ?: localZone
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
    var invalid by rememberSaveable(id) { mutableStateOf<String?>(null) }

    val smartSuggestions = remember(title, assignableMembers, selectedAssignees, selectedNotify, existing) {
        if (existing != null) emptyList()
        else detectMentionedMembers(title, assignableMembers, selectedAssignees.toSet(), selectedNotify.toSet())
    }

    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surface,
        title = {
            Text(
                text = if (existing == null) stringResource(R.string.fam_assign) else reminderLabel("Edit reminder"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!current) Text(
                    stringResource(R.string.fam_reminder_changed_past_due),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text(reminderLabel("Title")) },
                    placeholder = { Text(stringResource(R.string.pm_title)) },
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (smartSuggestions.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        smartSuggestions.forEach { sug ->
                            val suggestionLabel = stringResource(
                                if (sug.role == FamilyRole.ASSIGNEE) R.string.fam_ui_suggest_assign else R.string.fam_ui_suggest_notify,
                                sug.member.displayName,
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    if (sug.role == FamilyRole.ASSIGNEE) {
                                        selectedAssignees = (selectedAssignees + sug.member.id).distinct()
                                        selectedNotify = selectedNotify - sug.member.id
                                    } else {
                                        selectedNotify = (selectedNotify + sug.member.id).distinct()
                                    }
                                },
                                label = { Text(suggestionLabel) },
                                enabled = !busy,
                            )
                        }
                    }
                }

                if (existing == null && assignableMembers.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ui_assignee), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        if (assignableMembers.size > 1) {
                            TextButton(
                                onClick = {
                                    selectedAssignees = assignableMembers.map { it.id }
                                    selectedNotify = emptyList()
                                },
                                enabled = !busy,
                            ) { Text(stringResource(R.string.ui_everyone)) }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        assignableMembers.forEach { member ->
                            val selected = member.id in selectedAssignees
                            val rel = displayFamilyRelation(context, member.relation)
                            val label = if (rel != null) "${member.displayName} ($rel)" else member.displayName
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (selected) {
                                        selectedAssignees = selectedAssignees - member.id
                                    } else {
                                        selectedAssignees = selectedAssignees + member.id
                                        selectedNotify = selectedNotify - member.id
                                    }
                                },
                                label = { Text(label) },
                                enabled = !busy,
                            )
                        }
                    }

                    val notifyCandidates = assignableMembers.filter { it.id !in selectedAssignees }
                    if (notifyCandidates.isNotEmpty()) {
                        Text(stringResource(R.string.ui_notify), style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            notifyCandidates.forEach { member ->
                                val selected = member.id in selectedNotify
                                val rel = displayFamilyRelation(context, member.relation)
                                val label = if (rel != null) "${member.displayName} ($rel)" else member.displayName
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedNotify = if (selected) selectedNotify - member.id else selectedNotify + member.id
                                    },
                                    label = { Text(label) },
                                    enabled = !busy,
                                )
                            }
                        }
                    }

                    if (selectedAssignees.size >= 2) {
                        Text(stringResource(R.string.pm_completed), style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = completionMode == FamilyCompletionMode.ANY_ONE,
                                onClick = { completionModeName = FamilyCompletionMode.ANY_ONE.name },
                                label = { Text(stringResource(R.string.ui_anyone)) },
                                enabled = !busy,
                            )
                            FilterChip(
                                selected = completionMode == FamilyCompletionMode.EVERYONE,
                                onClick = { completionModeName = FamilyCompletionMode.EVERYONE.name },
                                label = { Text(stringResource(R.string.ui_complete)) },
                                enabled = !busy,
                            )
                        }
                    }
                }

                differentZoneLabel(targetZone, localZone, locale)?.let { zoneHint ->
                    Text(
                        text = "${stringResource(R.string.fam_zone)} · $zoneHint",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val datePrompt = stringResource(R.string.fam_date)
                    val dateDisplay = date?.format(dateFormat) ?: datePrompt
                    OutlinedButton(
                        onClick = {
                            val initial = date ?: LocalDate.now(targetZone)
                            DatePickerDialog(
                                context,
                                { _, year, month, day -> dateText = LocalDate.of(year, month + 1, day).toString() },
                                initial.year, initial.monthValue - 1, initial.dayOfMonth,
                            ).show()
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "$datePrompt · $dateDisplay" },
                    ) {
                        Glyph("Events", Modifier.size(18.dp), color = colors.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(dateDisplay, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }

                    val timePrompt = stringResource(R.string.fam_time)
                    val timeDisplay = time?.format(clock) ?: timePrompt
                    OutlinedButton(
                        onClick = {
                            val initial = time ?: LocalTime.NOON
                            TimePickerDialog(
                                context,
                                { _, hour, minute -> timeText = LocalTime.of(hour, minute).toString() },
                                initial.hour, initial.minute, use24Hour,
                            ).show()
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "$timePrompt · $timeDisplay" },
                    ) {
                        Glyph("Clock", Modifier.size(18.dp), color = colors.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(timeDisplay, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }

                if (existing == null) {
                    Text(reminderLabel("Repeat"), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        REPEAT_RULES.forEach { rule ->
                            FilterChip(
                                selected = rule == repeatRule,
                                onClick = { repeatRule = rule },
                                label = { Text(reminderLabel(rule)) },
                                enabled = !busy,
                            )
                        }
                    }
                } else {
                    Text(reminderLabel("Repeat") + " · " + reminderLabel(repeatRule))
                }

                OutlinedTextField(
                    value = speech,
                    onValueChange = { speech = it.take(500) },
                    label = { Text(stringResource(R.string.fam_announcement)) },
                    placeholder = { Text(stringResource(R.string.fam_use_title)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    enabled = !busy,
                )
                if (speech.isNotBlank()) {
                    val displayLocale = context.resources.configuration.locales[0]
                    Box {
                        TextButton(onClick = { languagesOpen = true }, enabled = !busy) {
                            Text(
                                stringResource(R.string.fam_language) + " · " +
                                    Locale.forLanguageTag(language).getDisplayName(displayLocale),
                            )
                        }
                        DropdownMenu(expanded = languagesOpen, onDismissRequest = { languagesOpen = false }) {
                            val options = remember(defaultLanguage, previous?.languageTag) {
                                (listOfNotNull(defaultLanguage, previous?.languageTag) + ANNOUNCEMENT_LANGUAGES).distinct()
                            }
                            options.forEach { tag ->
                                DropdownMenuItem(
                                    text = { Text(Locale.forLanguageTag(tag).getDisplayName(displayLocale)) },
                                    onClick = {
                                        language = tag
                                        languagesOpen = false
                                    },
                                )
                            }
                        }
                    }
                    TextButton(onClick = { speech = "" }, enabled = !busy) { Text(stringResource(R.string.fam_use_title)) }
                }
                if (previous != null && (previous.text != speech || previous.languageTag != language)) {
                    TextButton(
                        onClick = { speech = previous.text; language = previous.languageTag },
                        enabled = !busy,
                    ) { Text(stringResource(R.string.fam_original)) }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(1000) },
                    label = { Text(reminderLabel("Notes")) },
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                Text(
                    stringResource(R.string.fam_delivery_pending_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                (invalid ?: problem)?.let {
                    Text(
                        it,
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            val hasTargets = existing != null || selectedAssignees.isNotEmpty()
            Button(
                onClick = {
                    val day = date
                    val at = time
                    if (day == null || at == null) {
                        invalid = context.getString(R.string.fam_invalid_schedule)
                        return@Button
                    }
                    val local = day.atTime(at)
                    val offset = targetZone.rules.getValidOffsets(local).firstOrNull()
                    val due = if (original != null && targetZone == original.zone && local == original.toLocalDateTime()) {
                        original.toInstant()
                    } else {
                        offset?.let(local::toInstant)
                    }
                    if (due == null || due <= Instant.now()) {
                        invalid = context.getString(R.string.fam_invalid_future_time)
                        return@Button
                    }
                    invalid = null
                    val announcement = speech.trim().takeIf { it.isNotEmpty() }?.let { PersonalTaskAnnouncement(language, it) }
                    onSave(
                        MultiAssignmentDraft(
                            id = id,
                            title = title.trim(),
                            notes = notes,
                            due = due,
                            zone = targetZone,
                            repeatRule = repeatRule,
                            announcement = announcement,
                            assigneeIds = selectedAssignees,
                            notifyIds = selectedNotify,
                            completionMode = completionMode,
                        ),
                    )
                },
                enabled = current && !busy && title.isNotBlank() && hasTargets,
                shape = RoundedCornerShape(999.dp),
            ) { Text(if (existing == null) stringResource(R.string.fam_send) else reminderLabel("Save")) }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onClose,
                enabled = !busy,
                shape = RoundedCornerShape(999.dp),
            ) { Text(reminderLabel("Cancel")) }
        },
    )
}

@Composable
private fun FamilyCover(
    group: FamilyGroup,
    session: VerifiedSession,
    rpc: SupabaseRpc,
    reloadNonce: Int,
    onSaved: () -> Unit,
    onDeleted: () -> Unit = {},
) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var image by remember(group.id) { mutableStateOf<Bitmap?>(null) }
    var busy by remember(group.id) { mutableStateOf(false) }
    var errorMessage by remember(group.id) { mutableStateOf<Int?>(null) }
    var manualRetry by remember(group.id) { mutableIntStateOf(0) }
    var photoGeneration by remember(group.id) { mutableIntStateOf(0) }
    var localUploadedPath by remember(group.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(group.id, group.coverPath, reloadNonce, manualRetry) {
        val path = group.coverPath
        if (path == null) {
            photoGeneration++
            localUploadedPath = null
            image = null
            busy = false
            return@LaunchedEffect
        }
        if (path == localUploadedPath && image != null && manualRetry == 0) {
            localUploadedPath = null
            return@LaunchedEffect
        }
        val generation = ++photoGeneration
        busy = true
        errorMessage = null
        try {
            val bytes = rpc.familyCover(session, group)
            if (generation != photoGeneration) return@LaunchedEffect
            val decoded = withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                require(bounds.outMimeType == "image/webp" && bounds.outWidth in 1..2048 && bounds.outHeight in 1..2048)
                requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            }
            if (generation == photoGeneration) image = decoded
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (generation == photoGeneration) errorMessage = R.string.fam_ui_photo_load
        } finally {
            if (generation == photoGeneration) busy = false
        }
    }

    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), tonalElevation = 1.dp) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            image?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = stringResource(R.string.fam_photo),
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            errorMessage?.let { msg ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(msg),
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = { manualRetry++ }, enabled = !busy) { Text(stringResource(R.string.voice_retry)) }
                }
            }
            if (group.owner) {
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    if (uri != null) scope.launch {
                        val generation = ++photoGeneration
                        busy = true
                        errorMessage = null
                        try {
                            val (bitmap, bytes) = withContext(Dispatchers.IO) { prepareFamilyCover(resolver, uri) }
                            rpc.familyCover(session, group, bytes)
                            if (generation == photoGeneration) {
                                image = bitmap
                                localUploadedPath = "family-covers/${group.id}/cover.webp"
                                onSaved()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: FamilyCoverTooLarge) {
                            if (generation == photoGeneration) errorMessage = R.string.fam_ui_photo_large
                        } catch (_: Exception) {
                            if (generation == photoGeneration) errorMessage = R.string.fam_ui_photo_upload
                        } finally {
                            if (generation == photoGeneration) busy = false
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    ) { Text(stringResource(if (image != null || group.coverPath != null) R.string.profile_change_photo else R.string.fam_photo)) }
                    if (image != null || group.coverPath != null) {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                scope.launch {
                                    val generation = ++photoGeneration
                                    busy = true
                                    errorMessage = null
                                    try {
                                        rpc.deleteFamilyCover(session, group)
                                        if (generation == photoGeneration) {
                                            localUploadedPath = null
                                            image = null
                                            onDeleted()
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        if (generation == photoGeneration) errorMessage = R.string.fam_ui_photo_delete
                                    } finally {
                                        if (generation == photoGeneration) busy = false
                                    }
                                }
                            },
                        ) { Text(stringResource(R.string.profile_remove_photo), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}

private class FamilyCoverTooLarge : Exception()

@Suppress("DEPRECATION")
private fun prepareFamilyCover(resolver: ContentResolver, uri: Uri): Pair<Bitmap, ByteArray> {
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = maxOf(info.size.width, info.size.height) / 1280.0
            if (scale > 1) {
                decoder.setTargetSize(
                    (info.size.width / scale).toInt().coerceAtLeast(1),
                    (info.size.height / scale).toInt().coerceAtLeast(1),
                )
            }
        }
    } else {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = requireNotNull(resolver.openInputStream(uri))
        boundsStream.use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0)
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1280) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        options.inJustDecodeBounds = false
        val decodeStream = requireNotNull(resolver.openInputStream(uri))
        requireNotNull(decodeStream.use { BitmapFactory.decodeStream(it, null, options) })
    }
    val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    val output = ByteArrayOutputStream()
    for (quality in listOf(86, 72, 55, 38)) {
        output.reset()
        if (bitmap.compress(format, quality, output) && output.size() in 1..262144) {
            return bitmap to output.toByteArray()
        }
    }
    throw FamilyCoverTooLarge()
}

@Composable
private fun FamilyHeroIllustration(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Soft shadow base
        drawOval(
            color = colors.primaryContainer.copy(alpha = 0.7f),
            topLeft = Offset(w * 0.14f, h * 0.82f),
            size = Size(w * 0.72f, h * 0.12f),
        )
        // Left person
        drawCircle(colors.secondary.copy(alpha = 0.45f), radius = w * 0.08f, center = Offset(w * 0.25f, h * 0.61f))
        drawArc(
            color = colors.secondary.copy(alpha = 0.45f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(w * 0.12f, h * 0.69f),
            size = Size(w * 0.26f, h * 0.32f),
        )
        // Right person
        drawCircle(colors.secondary.copy(alpha = 0.35f), radius = w * 0.08f, center = Offset(w * 0.75f, h * 0.61f))
        drawArc(
            color = colors.secondary.copy(alpha = 0.35f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(w * 0.62f, h * 0.69f),
            size = Size(w * 0.26f, h * 0.32f),
        )
        // Center person
        drawCircle(colors.primary.copy(alpha = 0.85f), radius = w * 0.105f, center = Offset(w * 0.50f, h * 0.56f))
        drawArc(
            brush = Brush.verticalGradient(listOf(colors.secondary, colors.primary)),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(w * 0.34f, h * 0.65f),
            size = Size(w * 0.32f, h * 0.38f),
        )
        // Top bell
        drawArc(
            color = colors.primaryContainer,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(w * 0.39f, h * 0.09f),
            size = Size(w * 0.22f, h * 0.30f),
        )
        drawCircle(colors.primary, radius = w * 0.025f, center = Offset(w * 0.50f, h * 0.28f))
        // Bell sound rays
        listOf(
            Offset(w * 0.34f, h * 0.17f) to Offset(w * 0.28f, h * 0.14f),
            Offset(w * 0.33f, h * 0.24f) to Offset(w * 0.27f, h * 0.24f),
            Offset(w * 0.66f, h * 0.17f) to Offset(w * 0.72f, h * 0.14f),
            Offset(w * 0.67f, h * 0.24f) to Offset(w * 0.73f, h * 0.24f),
        ).forEach { (start, end) ->
            drawLine(colors.secondary.copy(alpha = 0.7f), start, end, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}
