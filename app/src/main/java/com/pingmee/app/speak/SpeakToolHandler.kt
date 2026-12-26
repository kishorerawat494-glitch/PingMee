package com.pingmee.app.speak

import com.pingmee.app.alarm.stripSpeechTags
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.pingmee.app.R
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.data.AuthManager
import com.pingmee.app.data.FamilyCompletionMode
import com.pingmee.app.data.FamilyGroup
import com.pingmee.app.data.FamilyMember
import com.pingmee.app.data.FamilyParticipantSpec
import com.pingmee.app.data.FamilyRole
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.EventRules
import com.pingmee.app.data.DuplicateReminderException
import com.pingmee.app.data.PersonalTaskAnnouncement
import com.pingmee.app.data.QuickNote
import com.pingmee.app.data.Reminder
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.SupabaseRpc
import com.pingmee.app.ui.navigation.reminderClockFormatter
import com.pingmee.app.util.AppLog
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

internal enum class SpeakReviewReason(val code: String) {
    PAST_TIME("past_time"), NOT_FOUND("not_found"), MULTIPLE_MATCHES("multiple_matches"),
    MISSING_ANNOUNCEMENT("missing_announcement"), TIMEZONE_MISMATCH("timezone_mismatch"),
    INVALID_TIME("invalid_time"), INVALID_INPUT("invalid_input"), STALE_STATE("stale_state"),
}

internal data class SpeakTargetMatch(val reminder: Reminder?, val reason: SpeakReviewReason?)

internal fun matchSpeakTarget(reminders: List<Reminder>, owner: String, query: String): SpeakTargetMatch {
    val active = reminders.filter { it.owner == owner && !it.done }
    val normalized = query.trim()
    val fillerWords = setOf("my", "reminder", "alarm", "task")
    val stripped = normalized.split(Regex("\\s+")).dropWhile { it.lowercase(Locale.ROOT) in fillerWords }
        .dropLastWhile { it.lowercase(Locale.ROOT) in fillerWords }.joinToString(" ")
    fun matches(value: String): List<Reminder> {
        if (value.isBlank()) return emptyList()
        val exact = active.filter { it.title.equals(value, ignoreCase = true) }
        return exact.ifEmpty { if (value.length >= 3) active.filter { it.title.contains(value, ignoreCase = true) } else emptyList() }
    }
    val found = matches(normalized).ifEmpty {
        if (stripped != normalized && stripped.length >= 3)
            active.filter { it.title.contains(stripped, ignoreCase = true) } else emptyList()
    }
    return when (found.size) {
        0 -> SpeakTargetMatch(null, SpeakReviewReason.NOT_FOUND)
        1 -> SpeakTargetMatch(found.single(), null)
        else -> SpeakTargetMatch(null, SpeakReviewReason.MULTIPLE_MATCHES)
    }
}

internal fun speakDueReason(day: String?, at: LocalTime?, reference: ZonedDateTime): SpeakReviewReason? {
    at ?: return SpeakReviewReason.INVALID_TIME
    val date = SpokenDate.resolve(day, reference, at) ?: return SpeakReviewReason.INVALID_TIME
    val local = LocalDateTime.of(date, at)
    val offset = reference.zone.rules.getValidOffsets(local).singleOrNull() ?: return SpeakReviewReason.INVALID_TIME
    return if (local.toInstant(offset) <= reference.toInstant()) SpeakReviewReason.PAST_TIME else null
}

internal interface SpeakReminderStore {
    val activeOwner: Flow<String>
    fun reminders(owner: String): Flow<List<Reminder>>
    suspend fun createVoice(reminder: Reminder, linkedNote: QuickNote? = null): AlarmScheduleReceipt
    suspend fun edit(updated: Reminder): AlarmScheduleReceipt?
    suspend fun cancel(id: String, revision: Long): Boolean
    suspend fun finish(id: String, revision: Long, snooze: Boolean): Boolean
}

internal interface SpeakFamilyGateway {
    suspend fun verifiedSession(): AuthManager.VerifiedSession?
    suspend fun familyGroups(session: AuthManager.VerifiedSession): List<FamilyGroup>
    suspend fun familyMembers(session: AuthManager.VerifiedSession, groupId: String): List<FamilyMember>
    suspend fun assignFamilyReminder(
        session: AuthManager.VerifiedSession,
        groupId: String,
        memberId: String,
        reminderId: String,
        title: String,
        notes: String,
        due: Instant,
        zone: ZoneId,
        repeatRule: String = "Once",
        announcement: PersonalTaskAnnouncement? = null,
    )
    suspend fun assignFamilyReminderMulti(
        session: AuthManager.VerifiedSession,
        groupId: String,
        bundleId: String,
        participants: List<FamilyParticipantSpec>,
        title: String,
        notes: String,
        due: Instant,
        zone: ZoneId,
        repeatRule: String = "Once",
        completionMode: FamilyCompletionMode = FamilyCompletionMode.ANY_ONE,
        announcement: PersonalTaskAnnouncement? = null,
    )
}

internal fun formatSpeakClockTime(
    rawTime: String,
    locale: Locale,
    use24HourClock: Boolean,
): String = runCatching {
    LocalTime.parse(rawTime).format(reminderClockFormatter(locale, use24HourClock))
}.getOrElse { rawTime }

internal fun formatSpeakSendDateTime(
    localDateTime: LocalDateTime,
    locale: Locale,
    use24HourClock: Boolean,
): String {
    val dateText = localDateTime.format(
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withDecimalStyle(DecimalStyle.of(locale)),
    )
    val timeText = localDateTime.format(reminderClockFormatter(locale, use24HourClock))
    return "$dateText · $timeText"
}

internal interface SpeakPromptFormatter {
    fun formatSendPreview(
        recipientName: String,
        groupLabel: String,
        title: String,
        localDateTime: LocalDateTime,
        zoneId: String,
    ): String

    fun formatShiftPreview(
        fromDay: LocalDate,
        targetDay: LocalDate,
        zoneId: String,
    ): String

    fun formatNotifyLine(names: String): String

    fun formatCancelPreview(
        title: String,
        localDateTime: LocalDateTime,
        zoneId: String,
    ): String {
        val local = formatSpeakSendDateTime(localDateTime, displayLocale(), use24HourClock = true)
        return if (zoneId.isBlank()) "$title · $local" else "$title · $local ($zoneId)"
    }

    fun formatUpdatePreview(
        oldTitle: String,
        oldDateTime: LocalDateTime,
        newTitle: String,
        newDateTime: LocalDateTime,
        zoneId: String,
    ): String {
        val locale = displayLocale()
        val before = formatSpeakSendDateTime(oldDateTime, locale, use24HourClock = true)
        val after = formatSpeakSendDateTime(newDateTime, locale, use24HourClock = true)
        val suffix = if (zoneId.isBlank()) "" else " ($zoneId)"
        return "$oldTitle · $before$suffix → $newTitle · $after$suffix"
    }

    fun displayLocale(): Locale = Locale.getDefault()
}

class SpeakToolHandler internal constructor(
    private val formatter: SpeakPromptFormatter,
    private val repository: SpeakReminderStore,
    private val zone: ZoneId,
    private val owner: String,
    private val isCurrentIdentity: () -> Boolean,
    private val familyGateway: SpeakFamilyGateway,
    private val use24HourClock: Boolean,
    private val clock: () -> Instant = Instant::now,
    private val deliveryPermissionMissing: () -> Boolean = { false },
    private val confirmShift: suspend (String) -> Boolean,
) {
    constructor(
        strings: Context,
        repository: ReminderRepository,
        zone: ZoneId,
        owner: String,
        isCurrentIdentity: () -> Boolean,
        auth: AuthManager,
        rpc: SupabaseRpc,
        use24HourClock: Boolean,
        confirmShift: suspend (String) -> Boolean,
    ) : this(
        formatter = object : SpeakPromptFormatter {
            override fun formatSendPreview(
                recipientName: String,
                groupLabel: String,
                title: String,
                localDateTime: LocalDateTime,
                zoneId: String,
            ): String {
                val locale = displayLocale()
                val local = formatSpeakSendDateTime(localDateTime, locale, use24HourClock)
                val formatted = strings.getString(R.string.voice_confirm_send, recipientName, groupLabel, title, local, zoneId)
                return if (zoneId.isBlank()) formatted.replace(" ()", "") else formatted
            }

            override fun formatShiftPreview(fromDay: LocalDate, targetDay: LocalDate, zoneId: String): String {
                val locale = displayLocale()
                val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .withLocale(locale)
                    .withDecimalStyle(DecimalStyle.of(locale))
                return strings.getString(R.string.voice_confirm_shift, fromDay.format(dateFormat), targetDay.format(dateFormat), zoneId)
            }

            override fun formatNotifyLine(names: String): String =
                "\n${strings.getString(R.string.ui_notify)}: $names"

            override fun formatCancelPreview(title: String, localDateTime: LocalDateTime, zoneId: String): String {
                val locale = displayLocale()
                val local = formatSpeakSendDateTime(localDateTime, locale, use24HourClock)
                val suffix = if (zoneId.isBlank()) "" else " ($zoneId)"
                return "${strings.getString(R.string.pm_delete)}\n$title · $local$suffix"
            }

            override fun formatUpdatePreview(
                oldTitle: String,
                oldDateTime: LocalDateTime,
                newTitle: String,
                newDateTime: LocalDateTime,
                zoneId: String,
            ): String {
                val locale = displayLocale()
                val before = formatSpeakSendDateTime(oldDateTime, locale, use24HourClock)
                val after = formatSpeakSendDateTime(newDateTime, locale, use24HourClock)
                val suffix = if (zoneId.isBlank()) "" else " ($zoneId)"
                return "${strings.getString(R.string.pm_edit)}\n$oldTitle · $before$suffix\n→\n$newTitle · $after$suffix"
            }

            override fun displayLocale(): Locale = strings.resources.configuration.locales[0]
        },
        repository = repository,
        zone = zone,
        owner = owner,
        isCurrentIdentity = isCurrentIdentity,
        familyGateway = object : SpeakFamilyGateway {
            override suspend fun verifiedSession() = auth.verifiedSession()
            override suspend fun familyGroups(session: AuthManager.VerifiedSession) = rpc.familyGroups(session)
            override suspend fun familyMembers(session: AuthManager.VerifiedSession, groupId: String) =
                rpc.familyMembers(session, groupId)
            override suspend fun assignFamilyReminder(
                session: AuthManager.VerifiedSession,
                groupId: String,
                memberId: String,
                reminderId: String,
                title: String,
                notes: String,
                due: Instant,
                zone: ZoneId,
                repeatRule: String,
                announcement: PersonalTaskAnnouncement?,
            ) = rpc.assignFamilyReminder(session, groupId, memberId, reminderId, title, notes, due, zone, repeatRule, announcement)
            override suspend fun assignFamilyReminderMulti(
                session: AuthManager.VerifiedSession,
                groupId: String,
                bundleId: String,
                participants: List<FamilyParticipantSpec>,
                title: String,
                notes: String,
                due: Instant,
                zone: ZoneId,
                repeatRule: String,
                completionMode: FamilyCompletionMode,
                announcement: PersonalTaskAnnouncement?,
            ) = rpc.assignFamilyReminderMulti(
                session, groupId, bundleId, participants, title, notes, due, zone, repeatRule, completionMode, announcement,
            )
        },
        use24HourClock = use24HourClock,
        clock = Instant::now,
        deliveryPermissionMissing = {
            val nm = strings.getSystemService(NotificationManager::class.java)
            val am = strings.getSystemService(AlarmManager::class.java)
            nm?.areNotificationsEnabled() == false ||
                (Build.VERSION.SDK_INT >= 31 && am?.canScheduleExactAlarms() == false)
        },
        confirmShift = confirmShift,
    )
    // Local UI callbacks are never serialized into Gemini tool responses.
    internal var onBatchSaved: (Reminder, AlarmScheduleReceipt) -> Unit = { _, _ -> }
    internal var onMutationResult: (Reminder, AlarmScheduleReceipt?, String) -> Unit = { _, _, _ -> }
    internal var onBatchUnresolved: suspend (String, String?, String, String?) -> Unit = { _, _, _, _ -> }

    private val conversation = UUID.randomUUID()
    private val receipts = mutableMapOf<String, Pair<String, JSONObject>>()
    private data class Recipient(val group: FamilyGroup, val member: FamilyMember)
    private val recipients = mutableMapOf<String, Recipient>()

    internal suspend fun execute(name: String, callId: String, args: JSONObject): JSONObject {
        if (!isCurrentIdentity() || repository.activeOwner.first() != owner) return status("rejected")
        if (owner == GUEST_OWNER && name in GUEST_FORBIDDEN_TOOLS) return status("rejected")
        val fingerprint = "$name:${canonicalJson(args)}"
        receipts[callId]?.let { (original, stored) ->
            return if (original == fingerprint) {
                JSONObject(stored.toString()).put("device_clock", deviceClock())
            } else {
                status("rejected")
            }
        }
        if (receipts.size >= 64) return status("busy")

        val response = when (name) {
            "create_tasks" -> createBatch(callId, args)
            "get_upcoming_tasks" -> schedule(args, shift = false)
            "shift_tasks" -> schedule(args, shift = true)
            "get_family_members", "assign_family_reminder" -> family(name, callId, args)
            "update_or_cancel_task" -> update(args)
            "end_session" -> status("closing")
            "ask_clarification" -> {
                if (args.text("question", 300) == null) status("rejected") else status("awaiting_user")
            }
            else -> status("rejected")
        }
        receipts[callId] = fingerprint to JSONObject(response.toString()).apply { remove("device_clock") }
        return response.put("device_clock", deviceClock())
    }

    private fun canonicalRelation(raw: String): String {
        return when (raw.trim().lowercase(Locale.ROOT)) {
            "dad", "papa", "baba", "abbu", "pitaji", "father" -> "father"
            "mom", "mummy", "maa", "amma", "ammi", "mother" -> "mother"
            "wife", "husband", "partner", "spouse" -> "spouse"
            "bro", "bhaiya", "bhai", "brother" -> "brother"
            "sis", "didi", "behen", "sister" -> "sister"
            "beta", "son" -> "son"
            "beti", "daughter" -> "daughter"
            else -> raw.trim().lowercase(Locale.ROOT)
        }
    }

    private fun strictRefList(args: JSONObject, key: String, groupId: String): List<Recipient>? {
        if (!args.hasValue(key)) return emptyList()
        val arr = args.optJSONArray(key) ?: return null
        val resolved = ArrayList<Recipient>(arr.length())
        for (i in 0 until arr.length()) {
            val raw = arr.opt(i) as? String ?: return null
            val target = recipients[raw.trim()] ?: return null
            if (target.group.id != groupId) return null
            resolved.add(target)
        }
        return resolved
    }

    private suspend fun family(name: String, callId: String, args: JSONObject): JSONObject {
        if (owner == GUEST_OWNER) return status("rejected")
        try {
            val session = familyGateway.verifiedSession()?.takeIf { it.authUserId == owner } ?: return status("rejected")
            if (name == "get_family_members") {
                val query = args.text("query", 60) ?: return review(SpeakReviewReason.INVALID_INPUT)
                val groupQuery = args.text("group_query", 60)
                if (args.hasValue("group_query") && groupQuery == null) return review(SpeakReviewReason.INVALID_INPUT)
                val normalizedQuery = canonicalRelation(query)
                val matchAll = normalizedQuery in setOf("everyone", "all", "family")
                val groups = familyGateway.familyGroups(session)
                val targetGroups = if (!groupQuery.isNullOrBlank()) {
                    groups.filter { it.label.contains(groupQuery, ignoreCase = true) }
                } else {
                    groups
                }
                if (targetGroups.isEmpty()) {
                    return status("matches").put("members", JSONArray())
                }
                val gate = Semaphore(4)
                val assignable = coroutineScope {
                    targetGroups.map { group ->
                        async {
                            gate.withPermit {
                                familyGateway.familyMembers(session, group.id)
                                    .filter { it.iCanAssign }
                                    .map { Recipient(group, it) }
                            }
                        }
                    }.awaitAll().flatten()
                }
                val matched = if (matchAll) {
                    assignable
                } else {
                    val exactMatches = assignable.filter { (_, member) ->
                        member.displayName.equals(query, ignoreCase = true) ||
                            member.relation?.equals(normalizedQuery, ignoreCase = true) == true
                    }
                    exactMatches.ifEmpty {
                        assignable.filter { (_, member) ->
                            member.displayName.contains(query, ignoreCase = true) ||
                                member.relation?.contains(normalizedQuery, ignoreCase = true) == true
                        }
                    }
                }
                val results = JSONArray()
                for (candidate in matched) {
                    val memberZone = candidate.member.timeZone ?: zone
                    val existingRef = recipients.entries.firstOrNull {
                        it.value.group.id == candidate.group.id && it.value.member.id == candidate.member.id
                    }?.key
                    val ref = existingRef ?: UUID.randomUUID().toString()
                    recipients[ref] = candidate
                    results.put(JSONObject()
                        .put("recipient", ref)
                        .put("name", candidate.member.displayName)
                        .put("relation", candidate.member.relation ?: "")
                        .put("group", candidate.group.label)
                        .put("zone", memberZone.id)
                        .put("local_time", ZonedDateTime.ofInstant(clock(), memberZone).toOffsetDateTime().toString()))
                }
                return status("matches").put("members", results)
            }
            val primaryTarget = recipients[args.text("recipient", 36) ?: return review(SpeakReviewReason.INVALID_INPUT)]
                ?: return review(SpeakReviewReason.NOT_FOUND)
            val rawExtraAssignees = strictRefList(args, "additional_recipients", primaryTarget.group.id)
                ?: return review(SpeakReviewReason.INVALID_INPUT)
            val extraAssignees = rawExtraAssignees.filter { it.member.id != primaryTarget.member.id }
            val allAssignees = (listOf(primaryTarget) + extraAssignees).distinctBy { it.member.id }
            val assigneeIds = allAssignees.map { it.member.id }.toSet()
            val rawNotifyTargets = strictRefList(args, "notify_recipients", primaryTarget.group.id)
                ?: return review(SpeakReviewReason.INVALID_INPUT)
            val notifyTargets = rawNotifyTargets
                .filter { it.member.id !in assigneeIds }
                .distinctBy { it.member.id }
            val completionMode = when (args.text("completion_mode", 16)?.lowercase(Locale.ROOT)) {
                "everyone" -> FamilyCompletionMode.EVERYONE
                else -> FamilyCompletionMode.ANY_ONE
            }
            val title = args.text("title", 120) ?: return review(SpeakReviewReason.INVALID_INPUT)
            val announcement = if (args.hasValue("announcement_text") || args.hasValue("language")) {
                val sentence = args.text("announcement_text", 240) ?: return review(SpeakReviewReason.MISSING_ANNOUNCEMENT)
                val tag = language(args.text("language", 64)) ?: return review(SpeakReviewReason.MISSING_ANNOUNCEMENT)
                PersonalTaskAnnouncement(tag, sentence)
            } else null
            val recipientZone = primaryTarget.member.timeZone ?: zone
            val reference = ZonedDateTime.ofInstant(clock(), recipientZone)
            speakDueReason(args.text("date", 24), time(args.text("time", 5)), reference)?.let { return review(it) }
            val instant = due(args.text("date", 24), args.text("time", 5), reference)
                ?.let(Instant::ofEpochMilli) ?: return review(SpeakReviewReason.INVALID_TIME)
            val assigneeNames = allAssignees.joinToString(", ") { sanitizePreview(it.member.displayName) }
            val notifyLine = notifyTargets.takeIf { it.isNotEmpty() }
                ?.joinToString(", ") { sanitizePreview(it.member.displayName) }
                ?.let { formatter.formatNotifyLine(it) }
                .orEmpty()
            val zoneDisplay = if (recipientZone == zone) {
                ""
            } else {
                recipientZone.getDisplayName(TextStyle.SHORT, formatter.displayLocale())
            }
            val preview = formatter.formatSendPreview(
                assigneeNames,
                sanitizePreview(primaryTarget.group.label),
                sanitizePreview(title),
                instant.atZone(recipientZone).toLocalDateTime(),
                zoneDisplay,
            ) + notifyLine + (announcement?.let { "\n${sanitizePreview(stripSpeechTags(it.text))}" } ?: "")
            if (!confirmShift(preview)) return status("declined")
            if (!isCurrentIdentity() || repository.activeOwner.first() != owner) return status("rejected")
            val latestMembers = familyGateway.familyMembers(session, primaryTarget.group.id)
            val assignableSet = latestMembers.filter { it.iCanAssign }.map { it.id }.toSet()
            if (instant <= clock()) return review(SpeakReviewReason.PAST_TIME)
            if (allAssignees.any { it.member.id !in assignableSet } ||
                notifyTargets.any { it.member.id !in assignableSet }
            ) return review(SpeakReviewReason.INVALID_INPUT)
            val validAssignees = allAssignees
            val validNotify = notifyTargets
            if (validAssignees.size == 1 && validNotify.isEmpty()) {
                familyGateway.assignFamilyReminder(
                    session, primaryTarget.group.id, validAssignees.first().member.id, mutationId(callId, 0),
                    title, "", instant, recipientZone, announcement = announcement,
                )
            } else {
                val specs = buildList {
                    validAssignees.forEachIndexed { idx, rec ->
                        add(FamilyParticipantSpec(mutationId(callId, idx + 1), rec.member.id, FamilyRole.ASSIGNEE))
                    }
                    validNotify.forEachIndexed { idx, rec ->
                        add(FamilyParticipantSpec(mutationId(callId, validAssignees.size + idx + 1), rec.member.id, FamilyRole.NOTIFY))
                    }
                }
                familyGateway.assignFamilyReminderMulti(
                    session = session,
                    groupId = primaryTarget.group.id,
                    bundleId = mutationId(callId, 0),
                    participants = specs,
                    title = title,
                    notes = "",
                    due = instant,
                    zone = recipientZone,
                    completionMode = completionMode,
                    announcement = announcement,
                )
            }
            return status("committed").put("action", "assign_family").put("delivery", "pending").put("title", title)
                .put("assigned_count", validAssignees.size)
                .put("notified_count", validNotify.size)
                .put("scheduled_local_datetime", instant.atZone(recipientZone).toOffsetDateTime().toString())
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            AppLog.w("SpeakToolHandler", "assignFamily", failure)
            return review(SpeakReviewReason.INVALID_INPUT)
        }
    }

    private suspend fun createBatch(callId: String, args: JSONObject): JSONObject {
        val items = args.optJSONArray("tasks")?.takeIf { it.length() in 1..6 }
            ?: return status("rejected")
        val saved = JSONArray()
        val unclear = JSONArray()
        val reviewItems = JSONArray()
        var firstReviewReason: SpeakReviewReason? = null
        val failed = JSONArray()
        val limited = JSONArray()
        val duplicates = JSONArray()
        val reference = ZonedDateTime.ofInstant(clock(), zone)
        fun idFor(index: Int, item: JSONObject?): String =
            if (owner == GUEST_OWNER) guestMutationId(callId, index, item, reference.toLocalDate())
            else mutationId(callId, index)
        suspend fun recover(index: Int) {
            val item = items.optJSONObject(index)
            val baseNotes = item?.text("notes", 1000).orEmpty()
            val linkedText = item?.opt("linked_note")?.let { raw ->
                when (raw) {
                    JSONObject.NULL -> null
                    is JSONObject -> raw.opt("content")?.takeIf { it !== JSONObject.NULL }?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    else -> raw.toString().trim().takeIf { it.isNotEmpty() }
                }
            }
            val recoveredNotes = when {
                linkedText == null -> baseNotes
                baseNotes.isBlank() -> linkedText
                else -> "$baseNotes\n\n$linkedText"
            }.takeCodePoints(1000)
            onBatchUnresolved(idFor(index, item), item?.text("title", 120), recoveredNotes,
                language(item?.text("language", 64)))
        }
        var processingAt = 0
        try {
            for (index in 0 until items.length()) {
                processingAt = index
                currentCoroutineContext().ensureActive()
                if (!isCurrentIdentity()) break
                val item = items.optJSONObject(index)
                val task = parse(item, idFor(index, item), reference)
                val hasLinkedNote = item?.hasValue("linked_note") == true
                val linkedNote = if (task == null || !hasLinkedNote) null else note(item?.optJSONObject("linked_note"), task)
                if (task == null || (hasLinkedNote && linkedNote == null)) {
                    unclear.put(index + 1)
                    val reason = parseReviewReason(item, reference) ?: SpeakReviewReason.INVALID_INPUT
                    if (firstReviewReason == null) firstReviewReason = reason
                    reviewItems.put(JSONObject().put("index", index + 1).put("reason", reason.code))
                    recover(index)
                    continue
                }
                try {
                    val alarm = repository.createVoice(task, linkedNote)
                    onBatchSaved(task, alarm)
                    val result = receipt(task, alarm)
                    if (linkedNote != null) result.put("linked_note", if (linkedNote.checklist) "checklist" else "note")
                    saved.put(result)
                } catch (_: DuplicateReminderException) {
                    // Existing alarm was not changed. Do not call onBatchSaved,
                    // recover a draft, or count this as a new save.
                    duplicates.put(index + 1)
                } catch (_: com.pingmee.app.data.GuestVoiceLimit) {
                    limited.put(JSONObject().put("index", index + 1).put("title", task.title))
                    failed.put(index + 1)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    AppLog.w("SpeakToolHandler", "createTasks", failure)
                    failed.put(index + 1)
                    recover(index)
                }
            }
        } catch (failure: CancellationException) {
            withContext(NonCancellable) {
                for (remaining in processingAt until items.length()) recover(remaining)
            }
            throw failure
        }
        val outcome = when {
            saved.length() > 0 -> "committed"
            unclear.length() > 0 -> "needs_review"
            duplicates.length() > 0 && failed.length() == 0 -> "duplicate"
            else -> "rejected"
        }
        val result = status(outcome).put("tasks", saved).put("unresolved_items", unclear).put("failed_items", failed)
        if (duplicates.length() > 0) result.put("duplicate_items", duplicates)
        firstReviewReason?.let { result.put("reason", it.code).put("review_items", reviewItems) }
        if (limited.length() > 0) {
            // Include failed writes and incomplete items in the visible list as well.
            // Keep the quota subset separate so only those items are attributed to the cap.
            val unsaved = JSONArray()
            val positions = (0 until failed.length()).map { failed.getInt(it) } +
                (0 until unclear.length()).map { unclear.getInt(it) }
            for (position in positions.sorted()) {
                val title = items.optJSONObject(position - 1)?.text("title", 120)
                unsaved.put(JSONObject().put("index", position).put("title", title.orEmpty()))
            }
            result.put("guest_limit_items", limited).put("guest_unsaved_items", unsaved)
        }
        return result
    }

    private fun note(data: JSONObject?, task: Reminder): QuickNote? {
        data ?: return null
        val checklist = when (data.optString("type")) {
            "note" -> false
            "checklist" -> true
            else -> return null
        }
        val rawText = data.text("content", 500)?.replace("\r", "") ?: return null
        val content = if (checklist) {
            val lines = rawText.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
            if (lines.isEmpty() || lines.size > MAX_CHECKLIST_ITEMS) return null
            lines.joinToString("\n")
        } else {
            rawText
        }
        return QuickNote(
            UUID.nameUUIDFromBytes("note:${task.id}".toByteArray(Charsets.UTF_8)).toString(), task.title, content,
            checklist, "", task.id, clock().toEpochMilli(), owner,
        )
    }

    private fun time(value: String?): LocalTime? {
        if (value == null || !value.matches(Regex("\\d{2}:\\d{2}"))) return null
        return runCatching { LocalTime.parse(value) }.getOrNull()
    }

    private suspend fun schedule(args: JSONObject, shift: Boolean): JSONObject {
        val reference = ZonedDateTime.ofInstant(clock(), zone)
        val day = SpokenDate.resolve(args.text("date", 24), reference) ?: return review(SpeakReviewReason.INVALID_TIME)
        val from = time(args.text("from_time", 5)) ?: return review(SpeakReviewReason.INVALID_TIME)
        val until = args.text("before_time", 5)
        val end = if (until == "24:00") LocalTime.MAX else time(until) ?: return review(SpeakReviewReason.INVALID_INPUT)
        if (from >= end) return review(SpeakReviewReason.INVALID_INPUT)
        val now = clock().toEpochMilli()
        val matches = repository.reminders(owner).first().mapNotNull { task ->
            if (task.owner != owner || task.done || task.notified || task.missed || task.dueAt <= now) return@mapNotNull null
            val at = Instant.ofEpochMilli(task.dueAt).atZone(zone)
            val local = at.toLocalTime()
            if (at.toLocalDate() == day && local >= from && local < end) task to local.toString().take(5) else null
        }
        if (!isCurrentIdentity() || repository.activeOwner.first() != owner) return status("rejected")
        if (!shift) {
            val entries = JSONArray()
            for ((task, at) in matches.take(20)) entries.put(JSONObject().put("title", task.title).put("time", at))
            return status("schedule").put("date", day.toString()).put("count", matches.size).put("entries", entries)
        }
        val target = SpokenDate.resolve(args.text("target_date", 24), reference) ?: return review(SpeakReviewReason.INVALID_INPUT)
        if (matches.isEmpty()) return review(SpeakReviewReason.NOT_FOUND)
        if (target == day || matches.size > 20) return review(SpeakReviewReason.INVALID_INPUT)
        val edits = matches.map { (task, at) ->
            // Editing a repeating series, event, or snooze would change more than this occurrence.
            if (task.zone != zone.id || task.repeatRule != "Once" || task.dueAt != task.anchorAt ||
                task.eventCategory != null || task.category in setOf("Event", "Birthday", "Anniversary")
            ) return review(SpeakReviewReason.INVALID_INPUT)
            speakDueReason(target.toString(), time(at), reference)?.let { return review(it) }
            val epoch = due(target.toString(), at, reference) ?: return review(SpeakReviewReason.INVALID_TIME)
            task.copy(dueAt = epoch, anchorAt = epoch)
        }
        val preview = formatter.formatShiftPreview(day, target, zone.id) +
            "\n\n" + matches.joinToString("\n") { (task, at) ->
                "${formatSpeakClockTime(at, formatter.displayLocale(), use24HourClock)}  ${sanitizePreview(task.title)}"
            }
        if (!confirmShift(preview)) return status("declined")
        val saved = JSONArray()
        val failed = JSONArray()
        for ((index, task) in edits.withIndex()) {
            if (!isCurrentIdentity() || matches[index].first.dueAt <= clock().toEpochMilli() ||
                repository.activeOwner.first() != owner
            ) {
                failed.put(index + 1)
                continue
            }
            try {
                val result = repository.edit(task)
                if (result == null) failed.put(index + 1) else {
                    onMutationResult(task, result, "shift")
                    saved.put(receipt(task, result))
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("SpeakToolHandler", "editTasks", failure)
                failed.put(index + 1)
            }
        }
        return (if (saved.length() > 0) status("committed") else review(SpeakReviewReason.STALE_STATE))
            .put("action", "shift").put("tasks", saved).put("failed_items", failed)
    }

    private fun parseReviewReason(task: JSONObject?, reference: ZonedDateTime): SpeakReviewReason? {
        task ?: return SpeakReviewReason.INVALID_INPUT
        if (task.text("timezone", 96) != zone.id) return SpeakReviewReason.TIMEZONE_MISMATCH
        speakDueReason(task.text("due_date", 24), time(task.text("due_time", 5)), reference)?.let { return it }
        if (language(task.text("language", 64)) == null || task.text("announcement_text", 240) == null)
            return SpeakReviewReason.MISSING_ANNOUNCEMENT
        return null
    }

    private fun parse(task: JSONObject?, id: String, reference: ZonedDateTime): Reminder? {
        task ?: return null
        if (task.text("timezone", 96) != zone.id) return null
        val title = task.text("title", 120) ?: return null
        val due = due(task.text("due_date", 24), task.text("due_time", 5), reference) ?: return null
        val category = task.text("category", 16)?.takeIf { it in categories } ?: return null
        val event = if (task.hasValue("event_type")) {
            when (val type = task.text("event_type", 24)) {
                "Other" -> "Event"
                "Birthday", "Anniversary", "Event" -> type
                else -> return null
            }
        } else null
        val repeat = if (event != null && !task.hasValue("repeat_rule")) EventRules.defaultRepeat(event)
            else task.text("repeat_rule", 10) ?: return null
        if (!EventRules.validNewRepeat(event ?: category, repeat)) return null
        val priority = task.text("priority", 12)?.takeIf { it in priorities } ?: return null
        val rawNotes = task.opt("notes")
        val notes = when {
            rawNotes == null || rawNotes === JSONObject.NULL -> ""
            rawNotes is String -> rawNotes.trim().takeIf { it.codePointCount(0, it.length) <= 1000 } ?: return null
            else -> return null
        }
        val language = language(task.text("language", 64)) ?: return null
        val announcement = task.text("announcement_text", 240) ?: return null
        return Reminder(id, title, due, due, zone.id, event ?: category, priority, repeat, notes, announcement, language,
            owner = owner, eventCategory = category.takeIf { event != null })
    }

    private suspend fun update(args: JSONObject): JSONObject {
        val action = args.text("action", 12) ?: return review(SpeakReviewReason.INVALID_INPUT)
        val query = args.text("target_query", 120) ?: return review(SpeakReviewReason.INVALID_INPUT)
        val match = matchSpeakTarget(repository.reminders(owner).first(), owner, query)
        val original = match.reminder ?: return review(match.reason ?: SpeakReviewReason.NOT_FOUND)
        if (!isCurrentIdentity() || repository.activeOwner.first() != owner) return status("rejected")
        if (action == "cancel" || action == "complete") {
            if (action == "cancel") {
                val targetZone = runCatching { ZoneId.of(original.zone) }.getOrElse { zone }
                val at = Instant.ofEpochMilli(original.dueAt).atZone(targetZone)
                val zoneDisplay = if (targetZone == zone) "" else targetZone.getDisplayName(TextStyle.SHORT, formatter.displayLocale())
                val preview = formatter.formatCancelPreview(sanitizePreview(original.title), at.toLocalDateTime(), zoneDisplay)
                if (!confirmShift(preview)) return status("declined")
                if (!isCurrentIdentity() || repository.activeOwner.first() != owner) return status("rejected")
            }
            return try {
                val committed = if (action == "cancel") repository.cancel(original.id, original.revision)
                    else repository.finish(original.id, original.revision, snooze = false)
                if (!committed) review(SpeakReviewReason.STALE_STATE)
                else {
                    onMutationResult(original, null, action)
                    status("committed").put("action", action).put("title", original.title)
                        .put("local_save", if (action == "cancel") "cancelled" else "completed")
                        .put("cloud_sync", if (owner == GUEST_OWNER) "not_requested" else "pending")
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("SpeakToolHandler", "completeOrCancelTask", failure)
                status("rejected")
            }
        }
        if (action != "update") return review(SpeakReviewReason.INVALID_INPUT)
        if (original.zone != zone.id) return review(SpeakReviewReason.TIMEZONE_MISMATCH)
        val hasDate = args.hasValue("updated_due_date")
        val hasTime = args.hasValue("updated_due_time")
        val hasTitle = args.hasValue("updated_title")
        val hasLanguage = args.hasValue("updated_language")
        val hasAnnouncement = args.hasValue("updated_announcement_text")
        val date = args.text("updated_due_date", 24)
        val time = args.text("updated_due_time", 5)
        val title = args.text("updated_title", 120)
        val language = language(args.text("updated_language", 64))
        val announcement = args.text("updated_announcement_text", 240)
        if ((hasDate && date == null) || (hasTime && time == null)) return review(SpeakReviewReason.INVALID_TIME)
        if (hasTitle && title == null) return review(SpeakReviewReason.INVALID_INPUT)
        if ((hasLanguage && language == null) || (hasAnnouncement && announcement == null))
            return review(SpeakReviewReason.MISSING_ANNOUNCEMENT)
        if ((language == null) != (announcement == null)) return review(SpeakReviewReason.MISSING_ANNOUNCEMENT)
        if (title != null && announcement == null) return review(SpeakReviewReason.MISSING_ANNOUNCEMENT)
        if (date == null && time == null && title == null && announcement == null) return review(SpeakReviewReason.INVALID_INPUT)
        val previous = Instant.ofEpochMilli(original.dueAt).atZone(zone)
        val dateReason = speakDueReason(date ?: previous.toLocalDate().toString(),
            if (time == null) previous.toLocalTime() else this.time(time), ZonedDateTime.ofInstant(clock(), zone))
        if (dateReason != null) return review(dateReason)
        val at = if (date != null || time != null) {
            due(date ?: previous.toLocalDate().toString(), time ?: previous.toLocalTime().toString().take(5))
                ?: return review(SpeakReviewReason.INVALID_INPUT)
        } else original.dueAt
        val edited = original.copy(
            title = title ?: original.title,
            dueAt = at,
            anchorAt = if (at == original.dueAt) original.anchorAt else at,
            announcementText = announcement ?: original.announcementText,
            languageTag = language ?: original.languageTag,
        )
        val preview = formatter.formatUpdatePreview(
            oldTitle = sanitizePreview(original.title),
            oldDateTime = previous.toLocalDateTime(),
            newTitle = sanitizePreview(edited.title),
            newDateTime = Instant.ofEpochMilli(edited.dueAt).atZone(zone).toLocalDateTime(),
            zoneId = "",
        )
        if (!confirmShift(preview)) return status("declined")
        if (!isCurrentIdentity() || repository.activeOwner.first() != owner) return status("rejected")
        return try {
            val alarm = repository.edit(edited) ?: return review(SpeakReviewReason.STALE_STATE)
            onMutationResult(edited, alarm, "update")
            status("committed").put("action", "update").put("tasks", JSONArray().put(receipt(edited, alarm)))
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: DuplicateReminderException) {
            status("duplicate")
        } catch (failure: Exception) {
            AppLog.w("SpeakToolHandler", "updateTask", failure)
            status("rejected")
        }
    }

    private fun due(day: String?, at: String?, reference: ZonedDateTime = ZonedDateTime.ofInstant(clock(), zone)): Long? {
        val clock = time(at) ?: return null
        return SpokenDate.futureInstant(day, clock, reference)?.toEpochMilli()
    }

    private fun language(tag: String?): String? {
        tag ?: return null
        return try {
            Locale.Builder().setLanguageTag(tag).build().takeIf { it.language.isNotBlank() }?.toLanguageTag()
        } catch (_: java.util.IllformedLocaleException) {
            null
        }
    }

    private fun deviceClock(): JSONObject {
        val now = ZonedDateTime.ofInstant(clock(), zone)
        return JSONObject()
            .put("current_datetime", now.toOffsetDateTime().toString())
            .put("clock_format", if (use24HourClock) "24h" else "12h")
            .put("weekday", now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH))
            .put("timezone", zone.id)
    }

    private fun mutationId(callId: String, index: Int) =
        UUID.nameUUIDFromBytes("$conversation:$callId:$index".toByteArray(Charsets.UTF_8)).toString()

    private fun guestMutationId(callId: String, index: Int, item: JSONObject?, day: LocalDate): String {
        val digest = canonicalJson(item)
        return UUID.nameUUIDFromBytes("guest:create_tasks:$day:$callId:$index:$digest".toByteArray(Charsets.UTF_8)).toString()
    }

    private fun canonicalJson(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.keys().asSequence().toList().sorted().joinToString(",", "{", "}") { key ->
            JSONObject.quote(key) + ":" + canonicalJson(value.opt(key))
        }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { idx ->
            canonicalJson(value.opt(idx))
        }
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }

    private fun sanitizePreview(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            if (Character.isISOControl(ch) || ch in '\u200E'..'\u200F' ||
                ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069'
            ) {
                append(' ')
            } else {
                append(ch)
            }
        }
    }.replace(MULTI_SPACE_REGEX, " ").trim()

    private fun String.takeCodePoints(limit: Int): String {
        if (codePointCount(0, length) <= limit) return this
        return substring(0, offsetByCodePoints(0, limit))
    }

    private fun review(reason: SpeakReviewReason) = status("needs_review").put("reason", reason.code)

    private fun status(value: String) = JSONObject().put("status", value)

    private fun receipt(task: Reminder, alarm: AlarmScheduleReceipt) = JSONObject()
        .put("title", task.title)
        .put("scheduled_local_datetime", Instant.ofEpochMilli(task.dueAt).atZone(zone).toOffsetDateTime().toString())
        .put("local_save", "saved")
        .put("alarm_delivery", when (alarm) {
            AlarmScheduleReceipt.EXACT, AlarmScheduleReceipt.ALARM_CLOCK -> "exact_scheduled"
            AlarmScheduleReceipt.INEXACT ->
                if (deliveryPermissionMissing()) "inexact_fallback_permission_missing" else "inexact_fallback"
            AlarmScheduleReceipt.BLOCKED, AlarmScheduleReceipt.FAILED -> "schedule_pending"
        })
        .put("cloud_sync", if (owner == GUEST_OWNER) "not_requested" else "pending")

    private fun JSONObject.hasValue(key: String): Boolean = has(key) && !isNull(key)

    private fun JSONObject.text(key: String, limit: Int): String? =
        (opt(key) as? String)?.trim()?.takeIf { it.isNotBlank() && it.codePointCount(0, it.length) <= limit }

    private companion object {
        const val MAX_CHECKLIST_ITEMS = 100
        val MULTI_SPACE_REGEX = Regex("\\s+")
        val GUEST_FORBIDDEN_TOOLS = setOf(
            "update_or_cancel_task",
            "get_upcoming_tasks",
            "shift_tasks",
            "get_family_members",
            "assign_family_reminder",
        )
        val categories = setOf("Personal", "Work", "Health", "Fitness", "Study", "Bills", "Other")
        val priorities = setOf("Low", "Normal", "Important", "High", "Urgent")
    }
}
