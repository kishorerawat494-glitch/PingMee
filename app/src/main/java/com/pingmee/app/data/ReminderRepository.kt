package com.pingmee.app.data

import com.pingmee.app.util.AppLog

import android.content.Context
import androidx.room.withTransaction
import com.pingmee.app.alarm.AlarmReceiver
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.alarm.AlarmScheduler
import com.pingmee.app.alarm.NotificationHelper
import com.pingmee.app.alarm.TtsEngine
import com.pingmee.app.speak.SpeakReminderStore
import com.pingmee.app.ui.utilities.markLinkedHabitsCompleted
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.Locale
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DuplicateReminderException : IllegalStateException("duplicate_reminder")

private fun reminderTitleKey(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFC)
    .trim().replace(Regex("[\\s\\p{Z}]+"), " ").lowercase(Locale.ROOT)

/** A true duplicate is only an identical active occurrence, not a time-slot collision. */
internal fun isDuplicateReminder(existing: Reminder, candidate: Reminder): Boolean =
    existing.id != candidate.id && existing.owner == candidate.owner &&
        !existing.done && !existing.notified && !existing.missed &&
        existing.dueAt == candidate.dueAt && existing.category == candidate.category &&
        existing.eventCategory == candidate.eventCategory && existing.repeatRule == candidate.repeatRule &&
        existing.zone == candidate.zone && existing.advanceDays == candidate.advanceDays &&
        (existing.repeatRule == "Once" || existing.anchorAt == candidate.anchorAt) &&
        existing.priority == candidate.priority && existing.notes.trim() == candidate.notes.trim() &&
        reminderTitleKey(existing.title) == reminderTitleKey(candidate.title)

internal fun completedSpeakDraftReminderId(active: String, draftId: String): String =
    UUID.nameUUIDFromBytes("speak-draft:$active:$draftId".toByteArray(Charsets.UTF_8)).toString()

internal fun Reminder.nextAfter(now: Long) = if (advanceDays > 0 && repeatRule == "Yearly") {
    WallClockCalculator.eventAlert(anchorAt, advanceDays, zone, now, annual = true)
} else WallClockCalculator.next(anchorAt, repeatRule, zone, now)

internal fun sanitizeAnnouncementText(text: String): String {
    val cleaned = text.filterNot(Character::isISOControl).trim()
    if (cleaned.isEmpty()) return ""
    return if (cleaned.codePointCount(0, cleaned.length) <= 240) cleaned
    else cleaned.substring(0, cleaned.offsetByCodePoints(0, 240))
}

internal fun sanitizeLanguageTag(tag: String, fallback: String): String {
    val trimmed = tag.trim()
    return if (trimmed.length in 2..56 && trimmed.matches(LANGUAGE_TAG_REGEX)) trimmed else fallback
}

private val LANGUAGE_TAG_REGEX = Regex("[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,7}")

internal suspend fun finishReminderOccurrence(
    reminder: Reminder,
    now: Long,
    snooze: Boolean,
    persist: suspend (Reminder) -> Unit,
    clear: (Reminder) -> Unit,
    schedule: (Reminder) -> Unit,
    scheduleEventNotice: (Reminder) -> Unit,
    markLinkedHabits: (owner: String, reminderId: String, completedDate: LocalDate) -> Unit,
): Boolean {
    val nextAt = when {
        snooze -> now + 600_000L
        else -> reminder.nextAfter(maxOf(reminder.dueAt, now))
    }
    val next = reminder.copy(
        dueAt = if (nextAt > 0) nextAt else reminder.dueAt,
        revision = reminder.revision + 1,
        done = nextAt <= 0,
        notified = false,
        missed = false,
    )
    persist(next)
    if (!snooze) {
        val zone = runCatching { ZoneId.of(reminder.zone) }.getOrElse { ZoneId.systemDefault() }
        val dueDate = Instant.ofEpochMilli(reminder.dueAt).atZone(zone).toLocalDate()
        try {
            markLinkedHabits(reminder.owner, reminder.id, dueDate)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            AppLog.w("ReminderRepository", "markLinkedHabits", failure)
        }
    }
    clear(reminder)
    if (!next.done) schedule(next) else scheduleEventNotice(next)
    return true
}

class ReminderRepository(
    private val context: Context,
    private val database: PingMeeDatabase,
    private val prefs: UserPrefs,
    private val scheduler: AlarmScheduler,
) : SpeakReminderStore {
    private val lock = Mutex()
    private val dao = database.reminders()
    private val notes = database.quickNotes()
    private val speakDrafts = database.speakDrafts()
    private val eventNotices = context.getSharedPreferences("event_day_notices", Context.MODE_PRIVATE)
    override val activeOwner = prefs.settings.map { it.activeAuthId ?: GUEST_OWNER }.distinctUntilChanged()
    override fun reminders(owner: String) = dao.observeAll(owner)
    fun pendingSync(owner: String) = dao.pendingSync(owner)

    // Called exclusively under the repository mutation lock. Keep the check and
    // insert/update together; sync/import/restore intentionally retain remote IDs.
    private suspend fun rejectDuplicate(item: Reminder, linkedNote: QuickNote? = null) {
        if (linkedNote != null || notes.hasLinkedForOwner(item.owner, item.id)) return
        for (existing in dao.pending(item.owner)) {
            if (isDuplicateReminder(existing, item) && !notes.hasLinkedForOwner(item.owner, existing.id))
                throw DuplicateReminderException()
        }
    }

    private suspend fun persist(item: Reminder, insert: Boolean = false, delete: Boolean = false,
                                linkedNote: QuickNote? = null, enqueue: Boolean = true, guestVoice: Boolean = false) {
        database.withTransaction {
            when {
                delete -> dao.delete(item.id)
                insert -> dao.insert(item)
                else -> dao.update(item)
            }
            if (linkedNote != null) {
                require(linkedNote.owner == item.owner && linkedNote.reminderId == item.id)
                require(linkedNote.content.codePointCount(0, linkedNote.content.length) in 1..500 && notes.find(linkedNote.id) == null)
                notes.save(linkedNote)
            }
            if (insert && item.owner == GUEST_OWNER) {
                // Sample the local date after Room and linked-note work. A full day or
                // expired trial rolls the entire insert back before any alarm is scheduled.
                if (guestVoice) prefs.reserveGuestVoice(item.id)
                val deadline = prefs.settings.first().guestTrialEndsAt
                check(GuestAccess.canCreate(GUEST_OWNER, deadline, System.currentTimeMillis()))
            } else if (item.owner != GUEST_OWNER) {
                val state = dao.sync(item.owner, item.id) ?: PersonalSync(item.owner, item.id)
                dao.track(state.copy(pending = true))
            }
        }
        if (enqueue && item.owner != GUEST_OWNER) PersonalSyncWorker.enqueue(context, item.owner)
    }

    fun observeSpeakDrafts(owner: String) = speakDrafts.observe(owner)

    // Used only after capturing bounded, structured task details; never persist raw speech.
    internal suspend fun keepSpeakDraft(draft: SpeakDraft): Boolean = lock.withLock {
        if (activeOwner.first() != draft.ownerId || dao.find(draft.id) != null) return@withLock false
        require(UUID.fromString(draft.id).toString() == draft.id)
        require(draft.title.isNotBlank() && draft.title.codePointCount(0, draft.title.length) <= 120)
        require(draft.notes.codePointCount(0, draft.notes.length) <= 1000)
        require(draft.languageTag.length <= 64)
        if (speakDrafts.find(draft.ownerId, draft.id) == null) speakDrafts.insert(draft)
        true
    }

    // If cancellation raced a write, record only the local result. No alarm receipt was obtained.
    internal suspend fun hasCommittedSpeakReminder(owner: String, id: String): Boolean = lock.withLock {
        activeOwner.first() == owner && dao.find(id)?.owner == owner
    }

    suspend fun completeSpeakDraft(active: String, draft: SpeakDraft, title: String,
                                   notesText: String, time: java.time.LocalDateTime,
                                   importGuest: Boolean): AlarmScheduleReceipt = lock.withLock {
        val settings = prefs.settings.first()
        require(active == (settings.activeAuthId ?: GUEST_OWNER))
        require(draft.ownerId == active || (importGuest && active != GUEST_OWNER && draft.ownerId == GUEST_OWNER))
        check(GuestAccess.canCreate(active, settings.guestTrialEndsAt, System.currentTimeMillis()))
        require(title.isNotBlank() && title.codePointCount(0, title.length) <= 120)
        require(notesText.codePointCount(0, notesText.length) <= 1000)
        val zone = ZoneId.systemDefault()
        val offset = requireNotNull(zone.rules.getValidOffsets(time).singleOrNull())
        val due = time.toInstant(offset).toEpochMilli()
        require(due > System.currentTimeMillis())
        // Distinct, deterministic reminder identity makes completion replay-safe.
        val id = completedSpeakDraftReminderId(active, draft.id)
        val item = Reminder(
            id, title, due, due, zone.id, "Other", "Normal", "Once",
            notesText, sanitizeAnnouncementText(title), sanitizeLanguageTag(draft.languageTag, settings.languageTag), owner = active,
        )
        val guestVoice = active == GUEST_OWNER
        if (guestVoice) resolvedLedger()
        database.withTransaction {
            check(speakDrafts.find(draft.ownerId, draft.id) == draft)
            check(dao.find(id) == null && dao.sync(active, id) == null)
            rejectDuplicate(item)
            persist(item, insert = true, enqueue = false, guestVoice = guestVoice)
            speakDrafts.delete(draft.ownerId, draft.id)
        }
        return withContext(NonCancellable) {
            if (guestVoice) {
                try {
                    resolvedLedger()
                } catch (failure: java.io.IOException) {
                    AppLog.w("ReminderRepository", "reconcileGuestLedger", failure)
                }
            } else {
                runCatching { PersonalSyncWorker.enqueue(context, active) }
            }
            runCatching { schedule(item) }.getOrDefault(AlarmScheduleReceipt.FAILED)
        }
    }

    suspend fun hasActiveAlert(id: String, revision: Long): Boolean = lock.withLock {
        current(id)?.let { it.revision == revision && it.notified && !it.done } == true
    }

    internal suspend fun fallbackSpokenAlert(owner: String, id: String, revision: Long) = lock.withLock {
        val reminder = current(id)?.takeIf { it.owner == owner && it.revision == revision && it.notified && !it.done && !it.missed }
            ?: return@withLock
        val settings = prefs.settings.first()
        if ((settings.activeAuthId ?: GUEST_OWNER) != reminder.owner) return@withLock
        NotificationHelper.fallbackSpoken(context, reminder.id, "${reminder.id}:${reminder.revision}", settings.privateOnLockScreen,
            reminder.languageTag.ifBlank { settings.languageTag })
    }

    suspend fun activeAlertTitle(id: String, revision: Long): String? = lock.withLock {
        current(id)?.takeIf { it.revision == revision && it.notified && !it.done }?.title
    }

    suspend fun create(reminder: Reminder): AlarmScheduleReceipt = lock.withLock {
        createLocked(reminder, null, voice = false)
    }

    override suspend fun createVoice(reminder: Reminder, linkedNote: QuickNote?): AlarmScheduleReceipt = lock.withLock {
        createLocked(reminder, linkedNote, voice = true)
    }

    private suspend fun resolvedLedger(): GuestVoiceLedger {
        val ledger = prefs.guestLedger()
        if (ledger.pending == null) return ledger
        return ledger.reconcile { dao.find(it)?.owner == GUEST_OWNER }.also { prefs.writeGuestLedger(it) }
    }

    internal suspend fun guestVoiceFull(): Boolean = lock.withLock {
        resolvedLedger().full(LocalDate.now())
    }

    private suspend fun createLocked(reminder: Reminder, linkedNote: QuickNote?, voice: Boolean): AlarmScheduleReceipt {
        UUID.fromString(reminder.id)
        val settings = prefs.settings.first()
        require(reminder.owner == (settings.activeAuthId ?: GUEST_OWNER))
        check(GuestAccess.canCreate(reminder.owner, settings.guestTrialEndsAt, System.currentTimeMillis()))
        val current = dao.find(reminder.id)
        if (current != null) {
            require(current.owner == reminder.owner)
            if (voice) require(current.title == reminder.title && current.anchorAt == reminder.anchorAt)
            return if (current.done || current.notified || current.missed) {
                AlarmScheduleReceipt.BLOCKED
            } else runCatching { schedule(current) }.getOrDefault(AlarmScheduleReceipt.FAILED)
        }
        require(reminder.title.isNotBlank() && reminder.title.codePointCount(0, reminder.title.length) <= 120)
        require(reminder.notes.codePointCount(0, reminder.notes.length) <= 1000)
        require(reminder.dueAt > System.currentTimeMillis())
        require(dao.sync(reminder.owner, reminder.id) == null)
        require(EventRules.validNewRepeat(reminder.category, reminder.repeatRule))
        val sanitized = reminder.copy(
            announcementText = sanitizeAnnouncementText(reminder.announcementText),
            languageTag = sanitizeLanguageTag(reminder.languageTag, settings.languageTag),
        )
        // The same UUID replay above remains idempotent. Different UUIDs
        // with an identical pending occurrence must never schedule a second alarm.
        rejectDuplicate(sanitized, linkedNote)
        if (voice && sanitized.owner == GUEST_OWNER) {
            resolvedLedger()
            persist(sanitized, insert = true, linkedNote = linkedNote, guestVoice = true)
            return withContext(NonCancellable) {
                try {
                    resolvedLedger()
                } catch (failure: java.io.IOException) {
                    AppLog.w("ReminderRepository", "reconcileGuestLedger", failure)
                    // The durable pending ID is reconciled on the next entry.
                }
                runCatching { schedule(sanitized) }.getOrDefault(AlarmScheduleReceipt.FAILED)
            }
        }
        persist(sanitized, insert = true, linkedNote = linkedNote, enqueue = false)
        return withContext(NonCancellable) {
            if (sanitized.owner != GUEST_OWNER) runCatching { PersonalSyncWorker.enqueue(context, sanitized.owner) }
            runCatching { schedule(sanitized) }.getOrDefault(AlarmScheduleReceipt.FAILED)
        }
    }

    override suspend fun edit(updated: Reminder): AlarmScheduleReceipt? = lock.withLock {
        val current = current(updated.id)?.takeIf { !it.done && it.revision == updated.revision && it.owner == updated.owner }
            ?: return@withLock null
        val settings = prefs.settings.first()
        require(updated.title.isNotBlank() && updated.title.codePointCount(0, updated.title.length) <= 120)
        require(updated.notes.codePointCount(0, updated.notes.length) <= 1000)
        require(updated.dueAt > System.currentTimeMillis())
        val sameCategory = current.category == updated.category
        require(updated.repeatRule in EventRules.options(updated.category, current))
        val next = updated.copy(
            revision = current.revision + 1, notified = false, missed = false,
            announcementText = sanitizeAnnouncementText(updated.announcementText),
            languageTag = sanitizeLanguageTag(updated.languageTag, settings.languageTag),
            eventCategory = updated.eventCategory.takeIf { updated.isOccasion() },
            advanceDays = if (sameCategory && current.anchorAt == updated.anchorAt) current.advanceDays else 0,
            cloudAlarm = current.cloudAlarm?.copy(followupAt = 0, snoozedUntil = 0),
        )
        rejectDuplicate(next)
        persist(next, enqueue = false)
        withContext(NonCancellable) {
            if (next.owner != GUEST_OWNER) runCatching { PersonalSyncWorker.enqueue(context, next.owner) }
            runCatching { clear(current) }
            runCatching { clearEventNotice(current) }
            if (current.anchorAt != next.anchorAt || current.repeatRule != next.repeatRule) {
                runCatching { eventNotices.edit().remove(next.id).apply() }
            }
            runCatching { schedule(next) }.getOrDefault(AlarmScheduleReceipt.FAILED)
        }
    }

    suspend fun fire(id: String, revision: Long): Unit = lock.withLock {
        var reminder = current(id)?.takeIf {
            !it.done && !it.missed && it.revision == revision
        } ?: return@withLock
        val now = System.currentTimeMillis()
        if (reminder.notified) {
            val nextDue = reminder.nextAfter(reminder.dueAt)
            if (nextDue <= 0) return@withLock
            if (now - nextDue >= ALERT_WINDOW_MS) {
                restoreLocked(reminder.owner)
                return@withLock
            }
            if (now < nextDue) {
                rearmNotified(reminder, now)
                return@withLock
            }
            val next = reminder.rollTo(nextDue)
            persist(next)
            clear(reminder)
            reminder = next
        }
        if (now < reminder.dueAt) {
            schedule(reminder)
            return@withLock
        }
        if (now - reminder.dueAt >= ALERT_WINDOW_MS) {
            restoreLocked(reminder.owner)
            return@withLock
        }
        val settings = prefs.settings.first()
        val spoken = NotificationHelper.shouldSpeak(context, settings.spokenAlertsEnabled)
        if (!NotificationHelper.show(context, reminder, notes.hasLinked(id), settings.privateOnLockScreen, spoken)) {
            return@withLock
        }
        val delivered = reminder.copy(notified = true)
        persist(delivered)
        scheduleRepeat(delivered)
        rearmNotified(delivered, now)
        if (spoken && !TtsEngine.enqueue(context, reminder))
            NotificationHelper.fallbackSpoken(context, reminder.id, "${reminder.id}:${reminder.revision}", settings.privateOnLockScreen, reminder.languageTag.ifBlank { settings.languageTag })
    }

    private fun scheduleRepeat(reminder: Reminder) {
        scheduler.repeatAlert(
            AlarmReceiver.intent(context, reminder, AlarmReceiver.REPEAT_ALERT),
            alertsAllowed = NotificationHelper.allowed(context),
            showAlarm = AlarmScheduler.showAlarmIntent(context, AlarmReceiver.reminderUri(reminder.id, reminder.revision)),
        )
    }

    suspend fun repeatAlert(id: String, revision: Long): Unit = lock.withLock {
        val reminder = current(id)?.takeIf {
            it.revision == revision && it.notified && !it.done && !it.missed
        } ?: return@withLock
        val now = System.currentTimeMillis()
        val successor = reminder.nextAfter(reminder.dueAt)
        if (now < reminder.dueAt || (successor > 0 && now >= successor)) return@withLock
        val settings = prefs.settings.first()
        val spoken = NotificationHelper.shouldSpeak(context, settings.spokenAlertsEnabled)
        if (NotificationHelper.show(context, reminder, notes.hasLinked(id), settings.privateOnLockScreen, spoken)) {
            scheduleRepeat(reminder)
            if (spoken && !TtsEngine.enqueue(context, reminder))
                NotificationHelper.fallbackSpoken(context, reminder.id, "${reminder.id}:${reminder.revision}", settings.privateOnLockScreen, reminder.languageTag.ifBlank { settings.languageTag })
        }
    }

    override suspend fun finish(id: String, revision: Long, snooze: Boolean) = lock.withLock {
        val reminder = current(id)?.takeIf { !it.done && it.revision == revision } ?: return@withLock false
        finishReminderOccurrence(
            reminder = reminder,
            now = System.currentTimeMillis(),
            snooze = snooze,
            persist = { persist(it) },
            clear = ::clear,
            schedule = { schedule(it) },
            scheduleEventNotice = ::scheduleEventNotice,
            markLinkedHabits = { owner, reminderId, completedDate ->
                markLinkedHabitsCompleted(context, owner, reminderId, completedDate)
            },
        )
    }

    override suspend fun cancel(id: String, revision: Long): Boolean = lock.withLock {
        val reminder = current(id)?.takeIf { it.revision == revision } ?: return@withLock false
        if (reminder.owner == GUEST_OWNER) resolvedLedger()
        persist(reminder, delete = true)
        clear(reminder)
        clearEventNotice(reminder)
        eventNotices.edit().remove(reminder.id).apply()
        true
    }

    suspend fun switchOwner(authId: String?, profileId: Long?, importIds: Set<String> = emptySet(), name: String? = null,
                            noteIds: Set<String> = emptySet()): Unit = lock.withLock {
        val previous = activeOwner.first()
        val next = authId ?: GUEST_OWNER
        if (previous == next) return@withLock
        require((importIds.isEmpty() && noteIds.isEmpty()) || (previous == GUEST_OWNER && authId != null))
        val priorAlerts = dao.active(previous)
        fun copyId(id: String) = UUID.nameUUIDFromBytes("$next:$id".toByteArray(Charsets.UTF_8)).toString()
        database.withTransaction {
            for (id in importIds) {
                val guest = dao.find(id)?.takeIf { it.owner == GUEST_OWNER } ?: continue
                val target = copyId(id)
                if (dao.find(target) == null && dao.sync(next, target) == null) {
                    persist(guest.copy(id = target, owner = next, revision = 1, notified = false), insert = true, enqueue = false)
                }
            }
            if (previous != GUEST_OWNER) speakDrafts.deleteOwner(previous)
            for (id in noteIds) {
                val guest = notes.find(id)?.takeIf { it.owner == GUEST_OWNER } ?: continue
                val link = guest.reminderId?.takeIf { it in importIds }?.let { copyId(it) }
                    ?.takeIf { dao.find(it)?.owner == next }
                notes.importCopy(guest.copy(id = copyId("note:$id"), owner = next, reminderId = link))
            }
        }
        priorAlerts.forEach { clear(it) }
        dao.occasions(previous).forEach(::clearEventNotice)
        NotificationHelper.dismiss(context, "missed")
        prefs.setActiveProfile(profileId, authId, name)
        if (authId != null) PersonalSyncWorker.enqueue(context, authId)
        restoreLocked(next)
    }

    suspend fun eraseDeletedOwner(owner: String) = lock.withLock {
        require(UUID.fromString(owner).toString() == owner)
        dao.active(owner).forEach { clear(it) }
        dao.occasions(owner).forEach {
            clearEventNotice(it)
            eventNotices.edit().remove(it.id).apply()
        }
        database.withTransaction {
            speakDrafts.deleteOwner(owner)
            notes.deleteOwner(owner)
            dao.deleteOwner(owner)
            dao.clearSync(owner)
        }
        if (activeOwner.first() == owner) {
            NotificationHelper.dismiss(context, "missed")
            prefs.setActiveProfile(null, null)
            restoreLocked(GUEST_OWNER)
        } // Inactive owner audit cleanup follows receipt validation in AuthManager.
    }

    suspend fun restore(expectedOwner: String, additionalMissed: Int): Boolean = lock.withLock {
        if (activeOwner.first() != expectedOwner) return@withLock false
        restoreLocked(expectedOwner, additionalMissed)
    }

    internal suspend fun outbound(owner: String, after: String): List<PersonalSync> = lock.withLock {
        if (owner != activeOwner.first() || owner == GUEST_OWNER) return@withLock emptyList()
        database.withTransaction {
            dao.outbound(owner, after).map { state ->
                if (state.mutationId != null) return@map state
                val item = dao.find(state.reminderId)
                check(item == null || item.owner == owner)
                if (item == null && state.cloudRevision == 0L) {
                    // Created and deleted offline, before any request could leave the phone.
                    state.copy(pending = false).also { dao.track(it) }
                } else {
                    state.copy(mutationId = UUID.randomUUID().toString(), sent = item).also { dao.track(it) }
                }
            }
        }
    }

    // Only discard the submitted image on a definitive validation failure, never on timeout.
    internal suspend fun reject(change: PersonalSync) = lock.withLock {
        if (activeOwner.first() == change.owner && dao.sync(change.owner, change.reminderId) == change) {
            dao.track(change.copy(mutationId = null, sent = null))
        }
    }

    internal suspend fun acknowledge(change: PersonalSync, revision: Long) = lock.withLock {
        if (activeOwner.first() != change.owner) return@withLock
        database.withTransaction {
            val state = dao.sync(change.owner, change.reminderId) ?: return@withTransaction
            if (state.mutationId != change.mutationId) return@withTransaction
            val edited = dao.find(change.reminderId) != change.sent
            dao.track(PersonalSync(change.owner, change.reminderId, revision, pending = edited))
        }
    }

    internal suspend fun mergeSnapshot(owner: String, records: List<PersonalTaskRecord>, conflicts: Set<String>) =
        lock.withLock {
            if (activeOwner.first() != owner || owner == GUEST_OWNER) return@withLock
            val language = prefs.settings.first().languageTag
            val replaced = mutableListOf<Reminder>()
            val restored = mutableListOf<Reminder>()
            database.withTransaction {
                for (record in records) {
                    val state = dao.sync(owner, record.id) ?: PersonalSync(owner, record.id)
                    if (record.revision <= state.cloudRevision) continue
                    val old = dao.find(record.id)
                    check(old == null || old.owner == owner)
                    var next = record.task?.toLocal(owner, record.id, (old?.revision ?: 0) + 1, language)
                    if (next != null && next.eventCategory != null && old != null &&
                        next.category == old.category && next.title == old.title && next.announcementText.isBlank()) {
                        next = next.copy(announcementText = old.announcementText, languageTag = old.languageTag)
                    }
                    if (state.pending) {
                        // An in-flight write may already be visible. Its idempotent receipt decides.
                        if (state.mutationId == null || record.id in conflicts) {
                            dao.track(state.copy(
                                mutationId = null, sent = null, conflictRevision = record.revision, remote = next,
                            ))
                        }
                        continue
                    }
                    // A cloud-only revision change must not cancel an unanswered local alert.
                    if (sameActiveAlert(old, next)) {
                        dao.track(PersonalSync(owner, record.id, record.revision))
                        continue
                    }
                    if (old != null) replaced.add(old)
                    when {
                        next == null -> if (old != null) dao.delete(record.id)
                        old == null -> dao.insert(next)
                        else -> dao.update(next)
                    }
                    if (next != null) restored.add(next)
                    dao.track(PersonalSync(owner, record.id, record.revision))
                }
            }
            replaced.forEach(::clear)
            replaced.forEach(::clearEventNotice)
            restored.forEach(::scheduleEventNotice)
            val now = System.currentTimeMillis()
            val missedRecurring = restored.count { it.notified && !it.done && !it.missed && rearmNotified(it, now) }
            val pending = restored.filter { !it.done && !it.missed && !it.notified }
            if (missedRecurring > 0 || pending.any { it.dueAt <= now }) restoreLocked(owner, missedRecurring)
            else pending.forEach { schedule(it) }
        }

    private fun sameActiveAlert(local: Reminder?, remote: Reminder?): Boolean =
        local != null && local.notified && !local.done && !local.missed && remote?.copy(revision = local.revision) == local

    suspend fun resolveConflict(conflict: PersonalSync, local: Reminder?, useCloud: Boolean) = lock.withLock {
        val owner = conflict.owner
        val id = conflict.reminderId
        val revision = requireNotNull(conflict.conflictRevision)
        check(activeOwner.first() == owner && owner != GUEST_OWNER)
        check(dao.sync(owner, id) == conflict && dao.find(id) == local)
        check(local == null || local.owner == owner)
        val next = conflict.remote?.copy(revision = (local?.revision ?: 0) + 1)
        val replaceLocal = useCloud && !sameActiveAlert(local, next)
        val copy = if (!useCloud && next == null && local != null) {
            local.copy(id = UUID.randomUUID().toString(), revision = 1)
        } else null
        database.withTransaction {
            if (copy != null) {
                dao.insert(copy)
                notes.relink(owner, id, copy.id)
                dao.delete(id)
                dao.track(PersonalSync(owner, copy.id, pending = true))
            }
            if (replaceLocal) {
                when {
                    next == null -> dao.delete(id)
                    local == null -> dao.insert(next)
                    else -> dao.update(next)
                }
            }
            dao.track(PersonalSync(owner, id, revision, pending = !useCloud && next != null))
        }
        if (replaceLocal || copy != null) {
            local?.let {
                clear(it)
                clearEventNotice(it)
            }
            restoreLocked(owner)
        }
        if (!useCloud) PersonalSyncWorker.enqueue(context, owner)
    }

    private suspend fun current(id: String): Reminder? {
        val owner = activeOwner.first()
        return dao.find(id)?.takeIf { it.owner == owner }
    }

    private suspend fun restoreLocked(owner: String, additionalMissed: Int = 0): Boolean {
        val now = System.currentTimeMillis()
        dao.occasions(owner).forEach(::scheduleEventNotice)
        val missedRecurring = dao.notifiedRecurring(owner).count { rearmNotified(it, now) }
        dao.notifiedActive(owner).forEach { scheduleRepeat(it) }
        val (missed, future) = dao.pending(owner).partition { now - it.dueAt >= ALERT_WINDOW_MS }
        future.forEach { reminder ->
            val targetDue = if (reminder.dueAt <= now) now + 500L else reminder.dueAt
            schedule(reminder, dueAtOverride = targetDue)
        }
        val count = missed.size + missedRecurring + additionalMissed
        if (count == 0) return false
        val shown = NotificationHelper.showMissed(context, count, prefs.settings.first().languageTag)
        missed.forEach { reminder ->
            val nextDue = reminder.nextAfter(now)
            clear(reminder)
            if (nextDue > 0) {
                val next = reminder.rollTo(nextDue)
                persist(next, enqueue = false)
                schedule(next)
            } else {
                persist(reminder.copy(missed = true), enqueue = false)
            }
        }
        if (missed.isNotEmpty() && owner != GUEST_OWNER) PersonalSyncWorker.enqueue(context, owner)
        return shown
    }

    private fun Reminder.rollTo(nextDue: Long) = copy(
        dueAt = nextDue, revision = revision + 1, notified = false,
        cloudAlarm = cloudAlarm?.copy(followupAt = 0, snoozedUntil = 0),
    )

    // Keep Done and Snooze valid until the next occurrence actually takes over.
    private suspend fun rearmNotified(reminder: Reminder, now: Long): Boolean {
        val nextDue = reminder.nextAfter(reminder.dueAt)
        if (nextDue <= 0) return false
        if (now - nextDue >= ALERT_WINDOW_MS) {
            val next = reminder.rollTo(reminder.nextAfter(now))
            persist(next)
            clear(reminder)
            schedule(next)
            return true
        }
        scheduler.schedule(
            maxOf(nextDue, now + 1_000),
            AlarmReceiver.intent(context, reminder, AlarmReceiver.FIRE),
            NotificationHelper.allowed(context),
            showAlarm = AlarmScheduler.showAlarmIntent(context, AlarmReceiver.reminderUri(reminder.id, reminder.revision)),
        )
        return false
    }

    private fun schedule(reminder: Reminder, dueAtOverride: Long = reminder.dueAt): AlarmScheduleReceipt {
        scheduleEventNotice(reminder)
        return scheduler.schedule(
            dueAtOverride,
            AlarmReceiver.intent(context, reminder, AlarmReceiver.FIRE),
            NotificationHelper.allowed(context),
            showAlarm = AlarmScheduler.showAlarmIntent(context, AlarmReceiver.reminderUri(reminder.id, reminder.revision)),
        )
    }

    private fun safeZone(zone: String): ZoneId =
        runCatching { ZoneId.of(zone) }.getOrElse { ZoneId.systemDefault() }

    suspend fun fireEventDay(id: String): Unit = lock.withLock {
        val reminder = current(id)?.takeIf { it.keepsEventNotice() }
            ?: return@withLock
        val now = Instant.now()
        val zone = safeZone(reminder.zone)
        val local = now.atZone(zone)
        val date = nextEventNotice(reminder, zone, local.toLocalDate())
        if (date != null && date == local.toLocalDate() && now.toEpochMilli() >= eventNoticeAt(date, zone)) {
            val settings = prefs.settings.first()
            if (NotificationHelper.showEventDay(context, reminder, settings.languageTag, settings.privateOnLockScreen)) {
                eventNotices.edit().putLong(reminder.id, date.toEpochDay()).apply()
            } else return@withLock
        }
        scheduleEventNotice(reminder)
    }

    private fun scheduleEventNotice(reminder: Reminder) {
        if (!reminder.keepsEventNotice()) return
        val now = Instant.now()
        val zone = safeZone(reminder.zone)
        val date = nextEventNotice(reminder, zone, now.atZone(zone).toLocalDate()) ?: return
        scheduler.schedule(
            maxOf(eventNoticeAt(date, zone), now.toEpochMilli() + 1_000),
            AlarmReceiver.eventDayIntent(context, reminder.id),
            NotificationHelper.eventDayAllowed(context),
        )
    }

    // Completing the regular one-time alert does not remove the calendar event.
    private fun Reminder.keepsEventNotice() = isOccasion() && (!done || repeatRule == "Once")

    private fun nextEventNotice(reminder: Reminder, zone: ZoneId, today: LocalDate): LocalDate? {
        val earliest = if (eventNotices.getLong(reminder.id, Long.MIN_VALUE) == today.toEpochDay()) today.plusDays(1) else today
        return WallClockCalculator.eventDateOnOrAfter(reminder.anchorAt, reminder.repeatRule, zone, earliest)
    }

    private fun eventNoticeAt(date: LocalDate, zone: ZoneId): Long =
        date.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

    private fun clearEventNotice(reminder: Reminder) {
        if (!reminder.isOccasion()) return
        scheduler.cancel(AlarmReceiver.eventDayIntent(context, reminder.id))
        NotificationHelper.dismiss(context, "event-day:${reminder.id}")
    }

    private fun clear(reminder: Reminder) {
        scheduler.cancel(AlarmReceiver.intent(context, reminder, AlarmReceiver.REPEAT_ALERT))
        scheduler.cancel(AlarmReceiver.intent(context, reminder, AlarmReceiver.FIRE))
        NotificationHelper.dismiss(context, reminder.id)
        TtsEngine.cancel(reminder.id, reminder.revision)
    }
}
