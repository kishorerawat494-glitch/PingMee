package com.pingmee.app.data

import com.pingmee.app.data.AuthManager.VerifiedSession
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class FamilyRequestRejected(val reason: String) : Exception("Family request rejected: $reason")

data class FamilyGroup(val id: String, val label: String, val owner: Boolean, val sharedZone: String?, val coverPath: String?)

data class FamilyMember(
    val id: String,
    val displayName: String,
    val canAssignToMe: Boolean,
    val iCanAssign: Boolean,
    val timeZone: ZoneId?,
    val relation: String?,
)

enum class FamilyDirection { SENT, RECEIVED }

enum class FamilyRole(val wire: String) {
    ASSIGNEE("assignee"),
    NOTIFY("notify"),
}

enum class FamilyCompletionMode(val wire: String) {
    ANY_ONE("any_one"),
    EVERYONE("everyone"),
}

data class FamilyParticipantSpec(
    val reminderId: String,
    val memberId: String,
    val role: FamilyRole = FamilyRole.ASSIGNEE,
)

enum class FamilyDelivery(val wire: String, val scheduleMode: String? = null) {
    SYNC_PENDING("sync_pending"),
    EXACT("scheduled", "exact"),
    INEXACT("scheduled", "inexact"),
    SCHEDULED("scheduled"),
    ALERTS_OFF("alerts_off"),
    OVERDUE("overdue"),
}

data class FamilyAssignment(
    val id: String,
    val title: String,
    val notes: String,
    val due: Instant,
    val timeZone: ZoneId,
    val status: String,
    val revision: Long,
    val direction: FamilyDirection,
    val delivery: FamilyDelivery,
    val senderName: String?,
    val senderRelation: String?,
    internal val taskKey: String,
    val repeatRule: String = "Once",
    val announcement: PersonalTaskAnnouncement? = null,
    val bundleId: String? = null,
    val role: FamilyRole = FamilyRole.ASSIGNEE,
    val completionMode: FamilyCompletionMode = FamilyCompletionMode.ANY_ONE,
    val recipientName: String? = null,
    val completedByName: String? = null,
    val recipientAcceptance: FamilyAcceptance? = null,
) {
    fun upcoming(now: Instant): Boolean =
        status == "active" && delivery != FamilyDelivery.OVERDUE && due > now
}

data class FamilyDeliveryReceipt(val applied: Boolean, val revision: Long?)

enum class FamilyAcceptance(internal val wire: String?) {
    PENDING("pending"), ACCEPTED("accepted"), REJECTED("rejected"),
    UNVERIFIED(null),
}

internal enum class FamilyAcceptanceAction(val wire: String, val expected: FamilyAcceptance) {
    ACCEPT("accept", FamilyAcceptance.ACCEPTED),
    REJECT("reject", FamilyAcceptance.REJECTED),
}

internal fun FamilyAssignment.usesRecipientAcceptance(now: Instant): Boolean =
    direction == FamilyDirection.RECEIVED && role == FamilyRole.ASSIGNEE &&
        bundleId == null && status == "active" && due > now

internal fun FamilyAcceptanceRead.forRecipient(task: FamilyAssignment): FamilyAcceptance? =
    when (this) {
        // 026 intentionally returns null for non-backfilled/legacy rows.
        FamilyAcceptanceRead.MissingEndpoint, FamilyAcceptanceRead.NoCurrentAssignment -> null
        is FamilyAcceptanceRead.Confirmed -> status.takeIf { due == task.due } ?: FamilyAcceptance.UNVERIFIED
    }


internal sealed interface FamilyAcceptanceRead {
    data object MissingEndpoint : FamilyAcceptanceRead
    data object NoCurrentAssignment : FamilyAcceptanceRead
    data class Confirmed(val due: Instant, val status: FamilyAcceptance) : FamilyAcceptanceRead
}

enum class AccountDeletionState { PENDING, IN_REVIEW }

data class AccountDeletionStatus(
    val requestId: String,
    val state: AccountDeletionState,
    val requestedAt: Instant,
)

data class PersonalTaskAnnouncement(val languageTag: String, val text: String)

data class PersonalTaskAlarm(
    val mode: Boolean,
    val voice: Boolean,
    val spokenType: Boolean,
    val fullScreen: Boolean,
    val followupAt: Long,
    val snoozedUntil: Long,
)

data class PersonalTaskData(
    val title: String,
    val notes: String,
    val dueAt: Long,
    val anchorAt: Long,
    val zone: String,
    val state: String,
    val priority: String,
    val category: String,
    val repeatRule: String,
    val event: String = "",
    val advance: Int = 0,
    val announcement: PersonalTaskAnnouncement? = null,
    val alarm: PersonalTaskAlarm? = null,
)

data class PersonalTaskRecord(val id: String, val revision: Long, val task: PersonalTaskData?)

data class PersonalTaskPage(
    val records: List<PersonalTaskRecord>,
    val snapshotToken: String,
    val nextCursor: String?,
    val complete: Boolean,
)

sealed interface PersonalTaskWriteResult {
    data class Applied(val revision: Long) : PersonalTaskWriteResult
    data object Conflict : PersonalTaskWriteResult
}

data class RemoteNote(val id: String, val stamp: String, val note: QuickNote?)

class SupabaseRpc(private val client: SupabaseClient, private val auth: AuthManager) {
    internal var onSenderMutation: ((com.pingmee.app.alarm.FamilySenderCheck, Boolean) -> Unit)? = null

    private suspend fun senderMutation(session: VerifiedSession, id: String, revision: Long, due: Instant, pending: Boolean) {
        withContext(NonCancellable) {
            withContext(Dispatchers.IO) writer@{
                if (!auth.isCurrentVerifiedSession(session)) return@writer
                try {
                    onSenderMutation?.invoke(com.pingmee.app.alarm.FamilySenderCheck(session.authUserId, id, revision, due.toEpochMilli()), pending)
                } catch (_: RuntimeException) {
                    // The server mutation already committed. Normal Family refresh can reconcile the local ledger.
                }
            }
        }
    }

    internal suspend fun familySenderAcceptance(
        session: VerifiedSession,
        id: String,
        revision: Long,
    ): FamilyAcceptanceRead = familyAcceptance(session, id, revision, "read")

    internal suspend fun familyRecipientAcceptance(
        session: VerifiedSession,
        task: FamilyAssignment,
    ): FamilyAcceptanceRead {
        require(task.usesRecipientAcceptance(Instant.now()))
        return familyAcceptance(session, task.id, task.revision, "read")
    }

    internal suspend fun respondToFamilyAssignment(
        session: VerifiedSession,
        task: FamilyAssignment,
        action: FamilyAcceptanceAction,
    ): FamilyAcceptance {
        require(task.usesRecipientAcceptance(Instant.now()))
        val result = familyAcceptance(session, task.id, task.revision, action.wire)
        check(result is FamilyAcceptanceRead.Confirmed && result.due == task.due && result.status == action.expected) {
            "Family acceptance changed"
        }
        return result.status
    }

    private suspend fun familyAcceptance(
        session: VerifiedSession,
        id: String,
        revision: Long,
        action: String,
    ): FamilyAcceptanceRead {
        val taskId = validUuid(id)
        require(revision > 0)
        val result = try {
            call(session, "pingmee_family_acceptance_v1",
                JSONObject().put("p_id", taskId).put("p_revision", revision).put("p_action", action))
        } catch (error: SupabaseHttpException) {
            if (error.status == 404 && error.code == "PGRST202") {
                check(auth.isCurrentVerifiedSession(session)) { "Account session changed" }
                return FamilyAcceptanceRead.MissingEndpoint
            }
            throw error
        } ?: return FamilyAcceptanceRead.NoCurrentAssignment
        val row = result as? JSONObject ?: error("Invalid Family acceptance response")
        check(row.uuid("id") == taskId && row.opt("revision")?.toString()?.toLongOrNull() == revision)
        val due = OffsetDateTime.parse(row.getString("due_at")).toInstant()
        val status = FamilyAcceptance.entries.singleOrNull { it.wire == row.getString("acceptance_status") }
            ?: error("Invalid Family acceptance status")
        return FamilyAcceptanceRead.Confirmed(due, status)
    }

    internal suspend fun familySenderTask(session: VerifiedSession, id: String): FamilyAssignment? {
        // The existing authorized RPC uses UUID keyset paging (id > p_after). The immediate
        // predecessor makes the requested row first if visible without paging private tables.
        val target = java.util.UUID.fromString(validUuid(id))
        val lsb = target.leastSignificantBits
        val msb = target.mostSignificantBits
        if (lsb == 0L && msb == 0L) return null
        val after = java.util.UUID(if (lsb == 0L) msb - 1L else msb, lsb - 1L).toString()
        val args = JSONObject().put("p_after", after)
        val page = call(session, "pingmee_family_task_page", args) as? JSONArray
            ?: error("Invalid Family task page")
        if (page.length() == 0) return null
        val row = page.getJSONObject(0)
        return if (row.uuid("id") == id) assignment(row) else null
    }
    suspend fun syncNotes(session: VerifiedSession, dao: QuickNoteDao): Boolean {
        val owner = session.authUserId
        val conflicts = mutableSetOf<String>()
        var after = ""
        var complete = true
        while (true) {
            val batch = dao.claim(owner, after)
            for (change in batch) {
                val mutation = change.mutationId ?: continue
                val note = change.sent
                val operation = if (note == null) "delete_linked_note" else "save_linked_note"
                val data = JSONObject().put("id", change.noteId).put("mutation_id", mutation)
                    .put("expected_updated_at", change.serverStamp ?: JSONObject.NULL)
                if (note != null) {
                    val lines = if (note.checklist) note.content.lines().map { it.replace("\r", "") } else null
                    // The server compares content with the checklist joined using LF, including for old CRLF notes.
                    data.put("title", note.title).put("content", lines?.joinToString("\n") ?: note.content)
                        .put("note_type", if (note.checklist) "checklist" else "note")
                        .put("reminder_id", note.reminderId ?: JSONObject.NULL)
                    if (lines != null) {
                        val checked = note.checkedItems.split(',').mapNotNull(String::toIntOrNull).toSet()
                        val items = JSONArray()
                        lines.forEachIndexed { index, text ->
                            items.put(JSONObject().put("text", text).put("checked", index in checked))
                        }
                        data.put("checklist_items", items)
                    }
                }
                val result = try {
                    call(session, "pingmee_mobile_utility_mutation_v3",
                        JSONObject().put("p_op", operation).put("p_data", data)) as JSONObject
                } catch (e: SupabaseHttpException) {
                    if (e.status !in setOf(400, 413, 422)) throw e
                    // Validation failure is not an acknowledgement. Retain local data and
                    // quarantine this submitted version until the user edits or explicitly retries.
                    dao.reject(change)
                    continue
                }
                if (result.optBoolean("conflict")) {
                    conflicts.add(change.noteId)
                    continue
                }
                if (result.optBoolean("link_unavailable")) {
                    dao.unlinkStaleReminder(change)
                    complete = false
                    continue
                }
                check(result.getBoolean("ok") && result.getInt("receipt_version") == 3 &&
                    result.uuid("owner") == owner && result.uuid("record_id") == change.noteId &&
                    result.uuid("mutation_id") == mutation && result.getString("operation") == operation)
                val stamp = result.getString("updated_at")
                OffsetDateTime.parse(stamp)
                dao.acknowledge(change, stamp)
            }
            if (batch.size < 50) break
            after = batch.last().noteId
        }
        val rows = mutableListOf<RemoteNote>()
        var token: String? = null
        var cursor: String? = null
        do {
            val page = call(session, "pingmee_read_mobile_utilities_v3", JSONObject()
                .put("p_kind", "linked_note").put("p_after", cursor ?: JSONObject.NULL).put("p_limit", 50)) as JSONObject
            val fingerprint = page.getString("snapshot_token")
            check(PERSONAL_SNAPSHOT_TOKEN.matches(fingerprint))
            if (token != null && fingerprint != token) return false
            token = fingerprint
            val records = page.getJSONArray("rows")
            check(records.length() <= 50)
            for (index in 0 until records.length()) {
                val row = records.getJSONObject(index)
                val id = row.uuid("id")
                check(id > (rows.lastOrNull()?.id ?: ""))
                val stamp = row.getString("updated_at")
                val time = OffsetDateTime.parse(stamp).toInstant().toEpochMilli()
                val note = if (row.getBoolean("deleted")) null else {
                    val checklist = row.getString("note_type") == "checklist"
                    val items = row.optJSONArray("checklist_items")
                    val checked = mutableListOf<Int>()
                    val content = if (checklist) {
                        val list = requireNotNull(items)
                        (0 until list.length()).joinToString("\n") { i ->
                            val item = list.getJSONObject(i)
                            if (item.getBoolean("checked")) checked.add(i)
                            item.getString("text")
                        }
                    } else row.getString("content")
                    QuickNote(id, row.getString("title"), content, checklist, checked.joinToString(","),
                        row.optionalString("reminder_id"), time, owner)
                }
                rows.add(RemoteNote(id, stamp, note))
            }
            cursor = page.optionalString("next_cursor")
            check(page.getBoolean("complete") == (cursor == null))
            if (cursor != null) check(records.length() == 50 && cursor == rows.last().id)
        } while (cursor != null)
        if (!conflicts.all { id -> rows.any { it.id == id } }) return false
        return dao.mergeNotes(owner, rows, conflicts) { auth.isCurrentVerifiedSession(session) } && complete
    }
    suspend fun readPersonalTasks(
        session: VerifiedSession,
        afterId: String? = null,
        limit: Int = 100,
    ): PersonalTaskPage {
        require(limit in 1..100)
        val cursor = afterId?.let(::validUuid)
        val body = JSONObject().put("p_after", cursor ?: JSONObject.NULL).put("p_limit", limit)
        val page = call(session, "pingmee_read_personal_tasks_v4", body) as? JSONObject
            ?: error("Invalid personal task page")
        val token = page.getString("snapshot_token").also { check(PERSONAL_SNAPSHOT_TOKEN.matches(it)) }
        val complete = page.getBoolean("complete")
        val nextCursor = if (page.isNull("next_cursor")) null else page.uuid("next_cursor")
        val rows = page.getJSONArray("tasks")
        check(rows.length() <= limit)
        val records = List(rows.length()) { index -> readPersonalRecord(rows.getJSONObject(index)) }
        check(records.zipWithNext().all { (previous, current) -> previous.id < current.id })
        check(cursor == null || records.isEmpty() || records.first().id > cursor)
        if (complete) {
            check(nextCursor == null)
        } else {
            check(records.size == limit && nextCursor == records.last().id)
        }
        return PersonalTaskPage(records, token, nextCursor, complete)
    }

    suspend fun savePersonalTask(
        session: VerifiedSession,
        id: String,
        expectedRevision: Long,
        mutationId: String,
        task: PersonalTaskData,
    ): PersonalTaskWriteResult = writePersonalTask(session, id, expectedRevision, mutationId, task)

    suspend fun deletePersonalTask(
        session: VerifiedSession,
        id: String,
        expectedRevision: Long,
        mutationId: String,
    ): PersonalTaskWriteResult = writePersonalTask(session, id, expectedRevision, mutationId, null)

    private suspend fun writePersonalTask(
        session: VerifiedSession,
        id: String,
        expectedRevision: Long,
        mutationId: String,
        task: PersonalTaskData?,
    ): PersonalTaskWriteResult {
        require(expectedRevision in 0 until Long.MAX_VALUE && (task != null || expectedRevision > 0))
        val recordId = validUuid(id)
        val mutation = validUuid(mutationId)
        val operation = if (task == null) "delete" else "save"
        val payload = task?.let(::writePersonalData)
        val body = JSONObject()
            .put("p_id", recordId)
            .put("p_revision", expectedRevision)
            .put("p_mutation", mutation)
            .put("p_operation", operation)
            .put("p_task", payload ?: JSONObject.NULL)
        val receipt = call(session, "pingmee_write_personal_task_v4", body) as? JSONObject
            ?: error("Invalid personal task receipt")
        if (!receipt.getBoolean("ok")) {
            check(receipt.optBoolean("conflict")) { "Personal task write rejected" }
            return PersonalTaskWriteResult.Conflict
        }
        val revision = receipt.getLong("revision")
        check(
            receipt.getInt("receipt_version") == 4 && revision == expectedRevision + 1 &&
                receipt.uuid("owner") == validUuid(session.authUserId) &&
                receipt.uuid("mutation_id") == mutation && receipt.uuid("record_id") == recordId &&
                receipt.getString("operation") == operation,
        ) { "Personal task receipt does not match the submitted mutation" }
        task?.announcement?.let { expected ->
            val stored = receipt.getJSONObject("announcement_stored")
            check(
                stored.getString("language") == expected.languageTag && stored.getString("announcement_text") == expected.text,
            ) { "Personal task receipt does not confirm the submitted announcement" }
        }
        return PersonalTaskWriteResult.Applied(revision)
    }

    private fun readPersonalRecord(row: JSONObject): PersonalTaskRecord {
        val id = row.uuid("id")
        val revision = row.getLong("revision").also { check(it > 0) }
        if (row.getBoolean("deleted")) return PersonalTaskRecord(id, revision, null)

        val announcement = if (row.has("language") || row.has("announcement_text")) {
            PersonalTaskAnnouncement(row.getString("language"), row.getString("announcement_text"))
        } else null
        val alarm = row.getJSONObject("alarm").let {
            PersonalTaskAlarm(
                mode = it.getBoolean("mode"),
                voice = it.getBoolean("voice"),
                spokenType = it.getBoolean("spoken_type"),
                fullScreen = it.getBoolean("full_screen"),
                followupAt = it.getLong("followup_at"),
                snoozedUntil = it.getLong("snoozed_until"),
            )
        }
        val task = PersonalTaskData(
            title = row.getString("title"),
            notes = row.getString("notes"),
            dueAt = row.getLong("due"),
            anchorAt = row.getLong("anchor"),
            zone = row.getString("zone"),
            state = row.getString("state"),
            priority = row.getString("priority"),
            category = row.getString("category"),
            repeatRule = row.getString("repeat"),
            event = row.getString("event"),
            advance = row.getInt("advance").coerceIn(0, WallClockCalculator.MAX_ADVANCE_DAYS),
            announcement = announcement,
            alarm = alarm,
        )
        return PersonalTaskRecord(id, revision, task)
    }

    private fun writePersonalData(task: PersonalTaskData): JSONObject {
        require(task.title.isNotBlank() && task.title.codePointCount(0, task.title.length) <= 120)
        require(task.notes.codePointCount(0, task.notes.length) <= 1000)
        require(task.dueAt in 0..LAST_SUPPORTED_EPOCH_MS && task.anchorAt in 0..LAST_SUPPORTED_EPOCH_MS)
        require(task.state in setOf("pending", "notified", "missed", "done"))
        require(task.repeatRule in setOf("Once", "Daily", "Weekly", "Monthly", "Yearly"))
        ZoneId.of(task.zone)
        val body = JSONObject()
            .put("title", task.title)
            .put("notes", task.notes)
            .put("due", task.dueAt)
            .put("anchor", task.anchorAt)
            .put("zone", task.zone)
            .put("state", task.state)
            .put("priority", task.priority)
            .put("category", task.category)
            .put("repeat", task.repeatRule)
            .put("event", task.event)
            .put("advance", task.advance)
        task.announcement?.let {
            require(
                (it.languageTag.isEmpty() && it.text.isEmpty()) ||
                    (task.event.isEmpty() && it.languageTag.length <= 56 && PERSONAL_LANGUAGE_TAG.matches(it.languageTag) &&
                        it.text.isNotBlank() && it.text.codePointCount(0, it.text.length) <= 240 &&
                        it.text.none { character -> Character.isISOControl(character) }),
            )
            body.put("language", it.languageTag).put("announcement_text", it.text)
        }
        task.alarm?.let {
            require(it.followupAt in 0..LAST_SUPPORTED_EPOCH_MS && it.snoozedUntil in 0..LAST_SUPPORTED_EPOCH_MS)
            require(it.mode || (!it.voice && !it.spokenType && it.followupAt == 0L))
            require(task.event.isEmpty() || (!it.mode && it.snoozedUntil == 0L))
            require(it.followupAt == 0L || (task.state == "notified" && it.followupAt >= task.dueAt))
            require(it.snoozedUntil == 0L || (task.state == "pending" && it.snoozedUntil == task.dueAt))
            body.put(
                "alarm",
                JSONObject()
                    .put("mode", it.mode)
                    .put("voice", it.voice)
                    .put("spoken_type", it.spokenType)
                    .put("full_screen", it.fullScreen)
                    .put("followup_at", it.followupAt)
                    .put("snoozed_until", it.snoozedUntil),
            )
        }
        require(body.toString().toByteArray(Charsets.UTF_8).size <= 8192)
        return body
    }

    suspend fun updateAccountProfile(
        session: VerifiedSession,
        displayName: String,
        countryCode: String,
        phoneNumber: String?,
    ): AuthManager.Profile {
        val name = displayName.trim()
        val country = countryCode.trim().uppercase(Locale.ROOT)
        val phone = phoneNumber?.trim()?.replace(Regex("[ ()-]"), "")?.ifBlank { null }
        require(name.length in 1..60 && name.none { Character.isISOControl(it) })
        require(country in Locale.getISOCountries())
        require(phone == null || phone.matches(Regex("\\+[1-9][0-9]{6,14}")))

        val fields = JSONObject()
            .put("display_name", name)
            .put("country_code", country)
            .put("contact_phone_e164", phone ?: JSONObject.NULL)
        val response = call(
            session, "pingmee_mobile_profile_v2", JSONObject().put("p_profile", fields),
        ) as? JSONObject ?: error("Invalid account profile response")
        return AuthManager.Profile(
            userId = response.getLong("user_id").also { check(it > 0) },
            displayName = response.getString("display_name"),
            countryCode = response.optionalString("country_code"),
            phoneNumber = response.optionalString("contact_phone_e164"),
        )
    }

    suspend fun accountDeletionStatus(session: VerifiedSession): AccountDeletionStatus? =
        call(session, "pingmee_account_deletion_status", JSONObject())?.let(::deletionStatus)

    suspend fun requestAccountDeletion(session: VerifiedSession, plan: Map<String, String>): AccountDeletionStatus {
        val choices = JSONObject()
        plan.forEach { (group, choice) -> choices.put(validUuid(group), if (choice == "dissolve") choice else validUuid(choice)) }
        return deletionStatus(call(session, "pingmee_confirm_account_deletion",
            JSONObject().put("p_confirmation", "delete permanently").put("p_family_plan", choices)))
    }

    suspend fun isAccountPurgeComplete(requestId: String): Boolean {
        val id = validUuid(requestId)
        return client.post(
            "/rest/v1/rpc/pingmee_account_purge_completed", JSONObject().put("p_request", id),
        ) == true
    }

    private fun deletionStatus(payload: Any?): AccountDeletionStatus {
        val body = payload as? JSONObject ?: error("Invalid account deletion response")
        val state = when (body.getString("status")) {
            "pending" -> AccountDeletionState.PENDING
            "in_review" -> AccountDeletionState.IN_REVIEW
            else -> error("Unrecognized account deletion status")
        }
        return AccountDeletionStatus(
            requestId = body.uuid("request_id"),
            state = state,
            requestedAt = OffsetDateTime.parse(body.getString("requested_at")).toInstant(),
        )
    }

    suspend fun familyGroups(session: VerifiedSession): List<FamilyGroup> =
        family(session, "list_groups").rows { row ->
            FamilyGroup(row.uuid("id"), row.getString("label"), row.getBoolean("owner"),
                row.optionalString("my_zone"), row.optionalString("cover_path"))
        }

    suspend fun familyMembers(session: VerifiedSession, groupId: String): List<FamilyMember> =
        family(session, "members", JSONObject().put("group_id", validUuid(groupId))).rows { row ->
            val memberId = row.getString("id")
            require(memberId.isNotBlank())
            FamilyMember(
                memberId,
                row.getString("display_name"),
                row.getBoolean("can_assign_to_me"),
                row.getBoolean("i_can_assign"),
                row.optionalString("time_zone")?.let(ZoneId::of),
                row.optionalString("relation"),
            )
        }

    suspend fun familyTasks(session: VerifiedSession): List<FamilyAssignment> {
        val tasks = mutableListOf<FamilyAssignment>()
        repeat(MAX_FAMILY_PAGES) {
            val args = JSONObject().put("p_after", tasks.lastOrNull()?.id ?: JSONObject.NULL)
            val page = call(session, "pingmee_family_task_page", args).rows(::assignment)
            check(page.size <= 100)
            for (item in page) {
                check(item.id > (tasks.lastOrNull()?.id ?: ""))
                tasks.add(item)
            }
            if (page.size < 100) return tasks.sortedBy { it.due }
        }
        error("Family task list exceeded the paging limit")
    }

    suspend fun taskIcons(session: VerifiedSession, knownRevision: String?): Pair<String, Map<String, ByteArray>>? {
        check(auth.isCurrentVerifiedSession(session))
        try {
            val args = JSONObject().put("action", "task_icons")
            if (knownRevision != null) args.put("known_revision", knownRevision)
            val ticket = client.post("/functions/v1/pingmee-media-url", args, session.accessToken) as? JSONObject
                ?: error("Invalid icon manifest response")
            val revision = ticket.optionalString("revision") ?: error("Missing icon revision")
            require(revision.matches(Regex("[A-Za-z0-9._-]{1,64}")))
            if (ticket.optBoolean("unchanged", false)) {
                check(revision == knownRevision)
                return null
            }
            val urls = ticket.getJSONObject("urls")
            require(urls.length() in 1..256)
            val downloaded = linkedMapOf<String, ByteArray>()
            val keys = urls.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                require(key.matches(Regex("[a-z0-9][a-z0-9_-]{0,47}")))
                check(auth.isCurrentVerifiedSession(session))
                val bytes = client.fetchR2MediaBytes(urls.getString(key))
                require(bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                    String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP")
                downloaded[key] = bytes
            }
            check(auth.isCurrentVerifiedSession(session))
            return revision to downloaded.toMap()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // R2 unavailable: retain the existing authenticated catalog as a safe fallback.
            check(auth.isCurrentVerifiedSession(session))
        }
        val response = call(session, "pingmee_task_icon_catalog", JSONObject()).jsonObject()
        val revision = response.optionalString("revision") ?: return null
        if (revision == knownRevision) return null
        val icons = response.getJSONObject("icons")
        return revision to icons.keys().asSequence().associateWith { key ->
            val bytes = android.util.Base64.decode(icons.getString(key), android.util.Base64.DEFAULT)
            require(bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP")
            bytes
        }
    }

    suspend fun familyAlarmPage(session: VerifiedSession, afterId: String?): List<FamilyAssignment> {
        val args = JSONObject()
        afterId?.let { args.put("after_id", validUuid(it)) }
        return family(session, "list_alarm_tasks", args).rows(::assignment).also { page ->
            check(page.size <= 100)
            check(page.all { it.direction == FamilyDirection.RECEIVED && it.status == "active" })
        }
    }

    suspend fun createFamilyGroup(session: VerifiedSession, label: String): String? {
        val name = label.trim()
        require(name.length in 1..50)
        return family(session, "create_group", JSONObject().put("label", name)).jsonObject()
            .requireOk()
            .optionalString("id")
    }

    suspend fun familyAssignmentConsent(
        session: VerifiedSession,
        groupId: String,
        memberId: String,
        allow: Boolean,
    ) {
        require(memberId.isNotBlank())
        val args = JSONObject().put("group_id", validUuid(groupId)).put("member_id", memberId)
        family(session, if (allow) "allow" else "revoke", args).jsonObject()
    }

    suspend fun assignFamilyReminder(
        session: VerifiedSession,
        groupId: String,
        memberId: String,
        reminderId: String,
        title: String,
        notes: String,
        due: Instant,
        zone: ZoneId,
        repeatRule: String = "Once",
        announcement: PersonalTaskAnnouncement? = null,
    ) {
        require(repeatRule in setOf("Once", "Daily", "Weekly", "Monthly", "Yearly"))
        require(memberId.isNotBlank() && title.trim().length in 1..120 && notes.length <= 1000)
        require(due > Instant.now())
        val args = JSONObject()
            .put("group_id", validUuid(groupId))
            .put("member_id", memberId)
            .put("id", validUuid(reminderId))
            .put("title", title.trim())
            .put("notes", notes)
            .put("kind", "reminder")
            .put("due_at", due.toString())
            .put("time_zone", zone.id)
        val action = if (repeatRule == "Once") "assign" else "assign_series"
        if (action == "assign_series") args.put("repeat_rule", repeatRule)
        if (announcement != null) args.put("announcement", familyAnnouncement(announcement))
        val receipt = family(session, action, args).jsonObject()
        check(receipt.uuid("id") == reminderId && receipt.getString("status") == "active" && receipt.getLong("revision") > 0)
        if (announcement != null) verifyFamilyAnnouncement(receipt, announcement)
        senderMutation(session, reminderId, receipt.getLong("revision"), due, pending = true)
    }

    suspend fun assignFamilyReminderMulti(
        session: VerifiedSession,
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
    ) {
        require(repeatRule in setOf("Once", "Daily", "Weekly", "Monthly", "Yearly"))
        require(participants.size in 1..20)
        require(title.trim().length in 1..120 && notes.length <= 1000 && due > Instant.now())
        val items = JSONArray()
        for (part in participants) {
            require(part.memberId.isNotBlank())
            items.put(
                JSONObject()
                    .put("id", validUuid(part.reminderId))
                    .put("member_id", part.memberId)
                    .put("role", part.role.wire),
            )
        }
        val args = JSONObject()
            .put("group_id", validUuid(groupId))
            .put("bundle_id", validUuid(bundleId))
            .put("title", title.trim())
            .put("notes", notes)
            .put("due_at", due.toString())
            .put("time_zone", zone.id)
            .put("repeat_rule", repeatRule)
            .put("completion_mode", completionMode.wire)
            .put("participants", items)
        if (announcement != null) args.put("announcement", familyAnnouncement(announcement))
        val receipt = family(session, "assign_multi", args).jsonObject()
        check(receipt.getBoolean("ok") && receipt.getJSONArray("created").length() == participants.size)
    }

    suspend fun editFamilyReminder(
        session: VerifiedSession,
        assignment: FamilyAssignment,
        title: String,
        notes: String,
        due: Instant,
        zone: ZoneId,
        announcement: PersonalTaskAnnouncement? = assignment.announcement,
    ): FamilyAssignment {
        require(assignment.direction == FamilyDirection.SENT && assignment.upcoming(Instant.now()))
        require(title.trim().length in 1..120 && notes.length <= 1000 && due > Instant.now())
        val args = assignment.reference().put("title", title.trim()).put("notes", notes)
            .put("due_at", due.toString()).put("time_zone", zone.id)
        val changedAnnouncement = announcement != assignment.announcement
        if (changedAnnouncement) args.put("announcement", announcement?.let(::familyAnnouncement) ?: JSONObject.NULL)
        val action = if (!changedAnnouncement && title.trim() == assignment.title && notes == assignment.notes) "reschedule" else "edit"
        val result = family(session, action, args).jsonObject()
        if (changedAnnouncement) verifyFamilyAnnouncement(result, announcement)
        val applied = result.getBoolean("applied")
        val expected = if (applied) assignment.revision + 1 else assignment.revision
        check(result.getLong("revision") == expected)
        if (applied && assignment.bundleId == null) senderMutation(session, assignment.id, expected, due, pending = true)
        return if (!applied) assignment else assignment.copy(
            title = title.trim(), notes = notes, due = due, timeZone = zone,
            revision = expected, delivery = FamilyDelivery.SYNC_PENDING,
            announcement = announcement,
        )
    }

    suspend fun cancelFamilyReminder(session: VerifiedSession, assignment: FamilyAssignment) {
        require(assignment.direction == FamilyDirection.SENT && assignment.upcoming(Instant.now()))
        val result = family(session, "cancel", assignment.reference()).jsonObject()
        check(result.getBoolean("applied") && result.getLong("revision") == assignment.revision + 1)
        if (assignment.bundleId == null) senderMutation(
            session, assignment.id, result.getLong("revision"), assignment.due, pending = false,
        )
    }

    suspend fun finishFamilyReminder(session: VerifiedSession, assignment: FamilyAssignment, decline: Boolean) {
        require(assignment.direction == FamilyDirection.RECEIVED && assignment.upcoming(Instant.now()))
        val result = family(session, if (decline) "decline" else "done", assignment.reference()).jsonObject()
        check(result.getBoolean("applied") && result.getLong("revision") == assignment.revision + 1)
    }

    suspend fun acknowledgeDelivery(
        session: VerifiedSession,
        assignment: FamilyAssignment,
        delivery: FamilyDelivery,
    ): FamilyDeliveryReceipt {
        require(assignment.direction == FamilyDirection.RECEIVED && assignment.status == "active")
        require(delivery in setOf(FamilyDelivery.EXACT, FamilyDelivery.INEXACT, FamilyDelivery.ALERTS_OFF, FamilyDelivery.OVERDUE))
        val args = assignment.reference().put("delivery", delivery.wire)
        delivery.scheduleMode?.let { args.put("schedule_mode", it) }
        val result = family(session, "delivery", args).jsonObject()
        check(result.getBoolean("ok"))
        return FamilyDeliveryReceipt(
            applied = result.getBoolean("applied"),
            revision = if (result.isNull("revision")) null else result.getLong("revision"),
        ).also { receipt ->
            check(receipt.revision == null || receipt.revision == assignment.revision)
        }
    }

    suspend fun acknowledgeAlarmDone(session: VerifiedSession, alarm: FamilyAlarm) {
        require(alarm.done && alarm.owner == session.authUserId)
        val args = JSONObject().put("id", alarm.id).put("task_key", alarm.taskKey).put("revision", alarm.revision)
        val result = family(session, "alarm_done", args).jsonObject()
        check(result.getBoolean("ok"))
    }

    suspend fun familyCode(session: VerifiedSession, groupId: String, rotate: Boolean): String {
        val args = JSONObject().put("group_id", validUuid(groupId))
        return permanentCode(session, if (rotate) "rotate_code" else "code", args).getString("token")
    }

    suspend fun joinByFamilyCode(session: VerifiedSession, code: String): String? {
        val normalized = code.trim().uppercase(Locale.ROOT)
        require(normalized.matches(Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}")))
        return permanentCode(session, "join_code", JSONObject().put("token", normalized))
            .optionalString("id")
    }

    suspend fun issueFamilyInvite(session: VerifiedSession, groupId: String): String =
        family(session, "invite", JSONObject().put("group_id", validUuid(groupId)))
            .jsonObject().requireOk().getString("token")

    suspend fun joinByFamilyInvite(session: VerifiedSession, invite: String): String? {
        val token = invite.trim().uppercase(Locale.ROOT)
        require(token.matches(Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}")))
        return family(session, "join", JSONObject().put("token", token)).jsonObject()
            .requireOk()
            .optionalString("id")
    }

    suspend fun revokeFamilyInvite(session: VerifiedSession, groupId: String, token: String) {
        family(session, "revoke_invite", JSONObject().put("group_id", validUuid(groupId)).put("token", token))
            .jsonObject().requireOk()
    }

    suspend fun familyCover(session: VerifiedSession, group: FamilyGroup, image: ByteArray? = null): ByteArray {
        check(auth.isCurrentVerifiedSession(session))
        if (image != null) {
            require(group.owner)
            client.familyCover(group.id, session.accessToken, image)
            check(auth.isCurrentVerifiedSession(session))
            return image
        }
        require(group.coverPath == "family-covers/${group.id}/cover.webp" || group.coverPath == "${group.id}/cover.webp")
        return requireNotNull(client.familyCover(group.id, session.accessToken)).also {
            check(auth.isCurrentVerifiedSession(session))
        }
    }

    suspend fun profilePhoto(session: VerifiedSession, image: ByteArray? = null): ByteArray? {
        check(auth.isCurrentVerifiedSession(session))
        if (image != null) {
            client.profilePhoto(session.accessToken, image)
            return image
        }
        return client.profilePhoto(session.accessToken)?.also {
            check(auth.isCurrentVerifiedSession(session))
        }
    }

    suspend fun deleteFamilyCover(session: VerifiedSession, group: FamilyGroup) {
        check(auth.isCurrentVerifiedSession(session))
        require(group.owner)
        client.deleteFamilyCover(group.id, session.accessToken)
        check(auth.isCurrentVerifiedSession(session))
    }

    internal suspend fun recordWithdrawal(session: VerifiedSession, event: VoiceWithdrawal) {
        require(session.authUserId == event.owner)
        val result = call(session, "pingmee_record_voice_withdrawal", JSONObject()
            .put("p_event_id", event.id.toString())
            .put("p_recorded_at", java.time.Instant.ofEpochMilli(event.atMillis).toString())
            .put("p_notice", event.notice)
            .put("p_build", event.build))
        check(result is JSONObject && result.optString("event_id") == event.id.toString())
    }

    data class ConsentSyncItem(
        val key: String,
        val granted: Boolean,
        val osState: String,
        val noticeVersion: Int,
        val appVersionCode: Int,
        val clientRecordedAtIso: String?,
    )

    suspend fun recordUserConsents(session: VerifiedSession, items: List<ConsentSyncItem>) {
        if (items.isEmpty()) return
        check(auth.isCurrentVerifiedSession(session))
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject()
                .put("consent_key", item.key)
                .put("granted", item.granted)
                .put("os_state", item.osState)
                .put("notice_version", item.noticeVersion.coerceAtLeast(1))
                .put("app_version_code", item.appVersionCode.coerceAtLeast(1))
            if (!item.clientRecordedAtIso.isNullOrBlank()) {
                obj.put("client_recorded_at", item.clientRecordedAtIso)
            }
            array.put(obj)
        }
        call(session, "pingmee_record_user_consent", JSONObject().put("p_items", array))
    }

    data class ExpenseCloudItem(
        val id: String,
        val amount: Double,
        val note: String,
        val category: String,
        val currencyCode: String,
        val dateIso: String,
        val sourceReminderId: String?,
    )

    data class ExpenseCloudSnapshot(
        val currencyCode: String?,
        val monthlyBudget: Double?,
        val items: List<ExpenseCloudItem>,
    )

    suspend fun readExpenses(
        session: VerifiedSession,
        fromDateIso: String,
        toDateIso: String,
        limit: Int = 500,
    ): ExpenseCloudSnapshot {
        val result = call(
            session,
            "pingmee_expenses_read_v1",
            JSONObject()
                .put("p_from", fromDateIso)
                .put("p_to", toDateIso)
                .put("p_limit", limit.coerceIn(1, 500)),
        ).jsonObject()
        val array = result.optJSONArray("items") ?: JSONArray()
        val items = buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(
                    ExpenseCloudItem(
                        id = obj.uuid("id"),
                        amount = obj.getDouble("amount"),
                        note = obj.getString("note"),
                        category = obj.getString("category"),
                        currencyCode = obj.optString("currency_code", "INR"),
                        dateIso = obj.getString("date_iso"),
                        sourceReminderId = obj.optionalString("source_reminder_id"),
                    ),
                )
            }
        }
        val hasPrefs = if (result.has("has_prefs")) result.optBoolean("has_prefs", false) else true
        val currencyCode = if (hasPrefs) {
            result.optionalString("currency_code")?.uppercase(Locale.ROOT)
        } else null
        val monthlyBudget = if (hasPrefs && !result.isNull("monthly_budget")) {
            result.optDouble("monthly_budget", Double.NaN)
                .takeIf { it.isFinite() && it >= 0.01 && it <= 999_999_999_999.99 }
        } else null
        return ExpenseCloudSnapshot(
            currencyCode = currencyCode,
            monthlyBudget = monthlyBudget,
            items = items,
        )
    }

    suspend fun upsertExpense(
        session: VerifiedSession,
        item: ExpenseCloudItem,
        mutationId: String,
    ) {
        require(item.amount.isFinite() && item.amount in 0.01..999_999_999_999.99)
        call(
            session,
            "pingmee_expenses_upsert_v1",
            JSONObject()
                .put("p_id", validUuid(item.id))
                .put("p_mutation_id", validUuid(mutationId))
                .put("p_amount", item.amount)
                .put("p_note", truncateCodePoints(item.note.trim(), 120))
                .put("p_category", truncateCodePoints(item.category.trim(), 32))
                .put("p_currency_code", item.currencyCode.uppercase(Locale.ROOT))
                .put("p_spent_on", item.dateIso)
                .put("p_source_reminder_id", item.sourceReminderId?.take(128) ?: JSONObject.NULL),
        ).jsonObject()
    }

    suspend fun deleteExpense(session: VerifiedSession, id: String, mutationId: String) {
        call(
            session,
            "pingmee_expenses_delete_v1",
            JSONObject()
                .put("p_id", validUuid(id))
                .put("p_mutation_id", validUuid(mutationId)),
        ).jsonObject()
    }

    suspend fun saveExpensePrefs(session: VerifiedSession, currencyCode: String, monthlyBudget: Double) {
        require(monthlyBudget.isFinite() && monthlyBudget in 0.01..999_999_999_999.99)
        call(
            session,
            "pingmee_expenses_save_prefs_v1",
            JSONObject()
                .put("p_currency_code", currencyCode.uppercase(Locale.ROOT))
                .put("p_monthly_budget", monthlyBudget),
        ).jsonObject()
    }

    suspend fun deleteProfilePhoto(session: VerifiedSession) {
        check(auth.isCurrentVerifiedSession(session))
        client.deleteProfilePhoto(session.accessToken)
        check(auth.isCurrentVerifiedSession(session))
    }

    suspend fun shareFamilyZone(session: VerifiedSession, groupId: String, zone: ZoneId?) {
        family(session, "set_zone", JSONObject().put("group_id", validUuid(groupId))
            .put("time_zone", zone?.id ?: JSONObject.NULL)).jsonObject()
    }

    suspend fun setFamilyRelation(session: VerifiedSession, groupId: String, memberId: String, relation: String) {
        family(session, "set_relation", JSONObject().put("group_id", validUuid(groupId))
            .put("member_id", validUuid(memberId)).put("relation", relation)).jsonObject()
    }

    suspend fun registerFamilyPush(session: VerifiedSession, installationId: String, fcmToken: String) {
        require(fcmToken.isNotBlank())
        call(
            session,
            "pingmee_register_push_device",
            JSONObject().put("installation_id", validUuid(installationId)).put("fcm_token", fcmToken),
        )
    }

    suspend fun unregisterFamilyPush(session: VerifiedSession, installationId: String) {
        // Sign-out invalidates the local identity before revoking its remote device binding.
        client.post(
            "/rest/v1/rpc/pingmee_unregister_push_device",
            JSONObject().put("installation_id", validUuid(installationId)),
            session.accessToken,
        )
    }

    private suspend fun permanentCode(session: VerifiedSession, action: String, args: JSONObject): JSONObject =
        call(
            session, "pingmee_permanent_family_code", JSONObject().put("p_action", action).put("p_args", args),
        ).jsonObject().requireOk()

    private fun JSONObject.requireOk(): JSONObject {
        if (has("ok") && !getBoolean("ok")) {
            throw FamilyRequestRejected(optionalString("reason") ?: "rejected")
        }
        return this
    }

    private suspend fun family(session: VerifiedSession, action: String, args: JSONObject = JSONObject()): Any? =
        call(session, "pingmee_family_app_v2", JSONObject().put("action", action).put("args", args))

    private suspend fun call(session: VerifiedSession, name: String, body: JSONObject): Any? {
        check(auth.isCurrentVerifiedSession(session)) { "Account session changed" }
        val result = client.post("/rest/v1/rpc/$name", body, session.accessToken)
        check(auth.isCurrentVerifiedSession(session)) { "Account session changed" }
        return result
    }

    internal suspend fun recordAndroidSignIn(session: VerifiedSession, languageTag: String) {
        call(session, "pingmee_record_sign_in_v1", JSONObject()
            .put("p_platform", "android")
            .put("p_locale", languageTag)
            .put("p_client_version", com.pingmee.app.BuildConfig.VERSION_NAME))
    }

    private fun assignment(row: JSONObject): FamilyAssignment {
        val mode = row.optionalString("schedule_mode")
        val delivery = FamilyDelivery.entries.firstOrNull {
            row.getString("delivery") == it.wire && mode == it.scheduleMode
        } ?: error("Invalid Family delivery state")
        val direction = when (row.getString("direction")) {
            "sent" -> FamilyDirection.SENT
            "received" -> FamilyDirection.RECEIVED
            else -> error("Invalid Family assignment direction")
        }
        val revision = row.getLong("revision").also { require(it > 0) }
        val key = row.getString("task_key").also { require(it.matches(Regex("[0-9a-f]{64}"))) }
        val verifiedRelation = direction == FamilyDirection.RECEIVED && row.optInt("relation_version") == 3
        return FamilyAssignment(
            id = row.uuid("id"),
            title = row.getString("title"),
            notes = row.optString("notes", ""),
            due = OffsetDateTime.parse(row.getString("due_at")).toInstant(),
            timeZone = ZoneId.of(row.getString("time_zone")),
            status = row.getString("status"),
            revision = revision,
            direction = direction,
            delivery = delivery,
            senderName = row.optionalString("sender_name"),
            senderRelation = if (verifiedRelation) row.optionalString("sender_relation") else null,
            taskKey = key,
            repeatRule = row.optionalString("repeat_rule") ?: "Once",
            announcement = row.optionalString("announcement_text")?.let {
                PersonalTaskAnnouncement(row.getString("announcement_language"), it)
            },
            bundleId = row.optionalString("bundle_id")?.let(::validUuid),
            role = when (row.optionalString("family_role")) {
                "notify" -> FamilyRole.NOTIFY
                else -> FamilyRole.ASSIGNEE
            },
            completionMode = when (row.optionalString("completion_mode")) {
                "everyone" -> FamilyCompletionMode.EVERYONE
                else -> FamilyCompletionMode.ANY_ONE
            },
            recipientName = row.optionalString("recipient_name"),
            completedByName = row.optionalString("completed_by_name"),
        )
    }

    private fun familyAnnouncement(value: PersonalTaskAnnouncement): JSONObject {
        require(value.text == value.text.trim() && value.text.length in 1..500)
        require(value.languageTag.matches(Regex("[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,4}")))
        return JSONObject().put("text", value.text).put("language", value.languageTag)
    }

    private fun verifyFamilyAnnouncement(result: JSONObject, expected: PersonalTaskAnnouncement?) {
        check(result.has("announcement_stored"))
        if (expected == null) check(result.isNull("announcement_stored"))
        else {
            val value = result.getJSONObject("announcement_stored")
            check(value.getString("text") == expected.text && value.getString("language") == expected.languageTag)
        }
    }

    private fun FamilyAssignment.reference() =
        JSONObject().put("id", id).put("task_key", taskKey).put("revision", revision)

    private fun validUuid(value: String): String = UUID.fromString(value).toString().also {
        require(it.equals(value, ignoreCase = true))
    }

    private fun JSONObject.uuid(name: String) = validUuid(getString(name))

    private fun JSONObject.optionalString(name: String): String? =
        if (isNull(name)) null else getString(name).takeIf(String::isNotBlank)

    private fun Any?.jsonObject(): JSONObject = (this as? JSONObject ?: error("Invalid Family response")).also {
        check(!it.has("ok") || it.getBoolean("ok")) { "Family action unavailable" }
    }

    private fun <T> Any?.rows(read: (JSONObject) -> T): List<T> {
        val rows = this as? JSONArray ?: error("Invalid Family list")
        return List(rows.length()) { index -> read(rows.getJSONObject(index)) }
    }

    internal companion object {
        const val MAX_FAMILY_PAGES = 100
        const val LAST_SUPPORTED_EPOCH_MS = 253402300799999L
        val PERSONAL_LANGUAGE_TAG = Regex("[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,7}")
        val PERSONAL_SNAPSHOT_TOKEN = Regex("[0-9a-f]{64}")

        internal fun truncateCodePoints(value: String, maxCodePoints: Int): String {
            if (maxCodePoints <= 0 || value.isEmpty()) return ""
            return if (value.codePointCount(0, value.length) <= maxCodePoints) value
            else value.substring(0, value.offsetByCodePoints(0, maxCodePoints))
        }
    }
}


// Verification and successful login do not depend on telemetry or RPC availability.
internal fun launchSilentSignInLog(
    scope: kotlinx.coroutines.CoroutineScope,
    write: suspend () -> Unit,
): kotlinx.coroutines.Job = scope.launch(Dispatchers.IO) {
    try {
        write()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Best effort: no retry, logging, or UI changes for offline/older backends.
    }
}
