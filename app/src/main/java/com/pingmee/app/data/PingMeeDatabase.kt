package com.pingmee.app.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "reminders", indices = [Index(value = ["owner", "dueAt"])])
data class Reminder(
    @PrimaryKey val id: String,
    val title: String,
    val dueAt: Long,
    val anchorAt: Long,
    val zone: String,
    val category: String,
    val priority: String,
    val repeatRule: String,
    val notes: String,
    val announcementText: String,
    val languageTag: String,
    val revision: Long = 1,
    val done: Boolean = false,
    val notified: Boolean = false,
    val missed: Boolean = false,
    val owner: String = GUEST_OWNER,
    val eventCategory: String? = null,
    val advanceDays: Int = 0,
    @Embedded(prefix = "alarm_") val cloudAlarm: PersonalTaskAlarm? = null,
) {
    fun isOccasion(): Boolean = EventRules.isEvent(category)

    fun daysUntilEvent(now: Long): Long? = if (isOccasion()) {
        WallClockCalculator.daysUntilEvent(anchorAt, repeatRule, zone, now)
    } else null
}

const val GUEST_OWNER = "guest"
const val ALERT_WINDOW_MS = 60_000L

// The submitted image stays immutable across process death and later offline edits.
// A null image with a mutation ID is a delete. A null remote with a revision is a tombstone.
@Entity(tableName = "personal_sync", primaryKeys = ["owner", "reminderId"])
data class PersonalSync(
    val owner: String,
    val reminderId: String,
    val cloudRevision: Long = 0,
    val pending: Boolean = false,
    val mutationId: String? = null,
    @Embedded(prefix = "sent_") val sent: Reminder? = null,
    val conflictRevision: Long? = null,
    @Embedded(prefix = "remote_") val remote: Reminder? = null,
)

@Dao
interface ReminderDao {
    @Query("SELECT * FROM personal_sync WHERE owner = :owner AND reminderId = :id")
    suspend fun sync(owner: String, id: String): PersonalSync?

    @Query("SELECT * FROM personal_sync WHERE owner = :owner AND pending = 1 ORDER BY reminderId")
    fun pendingSync(owner: String): Flow<List<PersonalSync>>

    @Query("SELECT * FROM personal_sync WHERE owner = :owner AND pending = 1 AND conflictRevision IS NULL AND reminderId > :after ORDER BY reminderId LIMIT 50")
    suspend fun outbound(owner: String, after: String): List<PersonalSync>

    @Upsert
    suspend fun track(sync: PersonalSync)

    @Query("DELETE FROM personal_sync WHERE owner = :owner")
    suspend fun clearSync(owner: String)

    @Query("SELECT * FROM reminders WHERE owner = :owner ORDER BY dueAt, id")
    fun observeAll(owner: String): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun find(id: String): Reminder?

    @Query("SELECT * FROM reminders WHERE done = 0 AND notified = 0 AND missed = 0 AND owner = :owner")
    suspend fun pending(owner: String): List<Reminder>

    @Query("SELECT * FROM reminders WHERE done = 0 AND notified = 1 AND missed = 0 AND repeatRule != 'Once' AND owner = :owner")
    suspend fun notifiedRecurring(owner: String): List<Reminder>

    @Query("SELECT * FROM reminders WHERE done = 0 AND notified = 1 AND missed = 0 AND owner = :owner")
    suspend fun notifiedActive(owner: String): List<Reminder>

    @Query("SELECT * FROM reminders WHERE done = 0 AND owner = :owner")
    suspend fun active(owner: String): List<Reminder>

    @Query("SELECT * FROM reminders WHERE owner = :owner AND category IN ('Event', 'Birthday', 'Anniversary')")
    suspend fun occasions(owner: String): List<Reminder>

    @Insert
    suspend fun insert(reminder: Reminder)

    @Update
    suspend fun update(reminder: Reminder)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM reminders WHERE owner = :owner")
    suspend fun deleteOwner(owner: String)
}

@Entity(
    tableName = "quick_notes",
    foreignKeys = [ForeignKey(
        entity = Reminder::class,
        parentColumns = ["id"],
        childColumns = ["reminderId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("reminderId"), Index("owner")],
)
data class QuickNote(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val checklist: Boolean,
    val checkedItems: String,
    val reminderId: String?,
    val updatedAt: Long,
    val owner: String = GUEST_OWNER,
)

// A null submitted note with a mutation ID represents a deletion. Keep server
// timestamps verbatim since truncating to Android milliseconds breaks compare-and-set.
@Entity(tableName = "note_sync", primaryKeys = ["owner", "noteId"])
data class NoteSync(
    val owner: String,
    val noteId: String,
    val serverStamp: String? = null,
    val pending: Boolean = false,
    val mutationId: String? = null,
    @Embedded(prefix = "sent_") val sent: QuickNote? = null,
    val conflictStamp: String? = null,
    @Embedded(prefix = "remote_") val remote: QuickNote? = null,
)

// A reserved local-only marker in the existing text column. It is never submitted to RPC.
internal const val NOTE_SYNC_REJECTED = "rejected"
internal val NoteSync.isRejected: Boolean get() = mutationId == NOTE_SYNC_REJECTED

internal fun NoteSync.afterValidationRejection(current: QuickNote?): NoteSync =
    if (current != sent) copy(mutationId = null, sent = null, remote = null, pending = true)
    else copy(mutationId = NOTE_SYNC_REJECTED, pending = true)

@Dao
abstract class QuickNoteDao {
    @Query("SELECT * FROM quick_notes WHERE owner = :owner ORDER BY updatedAt DESC, id")
    abstract fun observeAll(owner: String): Flow<List<QuickNote>>

    @Query("SELECT * FROM quick_notes WHERE id = :id")
    abstract suspend fun find(id: String): QuickNote?

    @Query("SELECT * FROM quick_notes WHERE owner = :owner AND id = :id")
    abstract suspend fun findForOwner(owner: String, id: String): QuickNote?

    @Query("SELECT EXISTS(SELECT 1 FROM quick_notes WHERE reminderId = :reminderId)")
    abstract suspend fun hasLinked(reminderId: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM quick_notes WHERE owner = :owner AND reminderId = :reminderId)")
    abstract suspend fun hasLinkedForOwner(owner: String, reminderId: String): Boolean

    @Query("SELECT * FROM quick_notes WHERE owner = :owner AND reminderId = :id")
    protected abstract suspend fun linked(owner: String, id: String): List<QuickNote>

    @Query("SELECT EXISTS(SELECT 1 FROM reminders WHERE id = :id AND owner = :owner)")
    protected abstract suspend fun ownsReminder(owner: String, id: String): Boolean

    @Upsert
    protected abstract suspend fun putNote(note: QuickNote)

    @Query("DELETE FROM quick_notes WHERE owner = :owner AND id = :id")
    protected abstract suspend fun removeNote(owner: String, id: String)

    @Query("DELETE FROM quick_notes WHERE owner = :owner")
    protected abstract suspend fun clearNotes(owner: String)

    @Query("DELETE FROM note_sync WHERE owner = :owner")
    protected abstract suspend fun clearSync(owner: String)

    @Upsert
    protected abstract suspend fun track(state: NoteSync)

    @Query("SELECT * FROM note_sync WHERE owner = :owner AND noteId = :id")
    protected abstract suspend fun state(owner: String, id: String): NoteSync?

    @Query("SELECT * FROM note_sync WHERE owner = :owner AND pending = 1 ORDER BY noteId")
    abstract fun pendingSync(owner: String): Flow<List<NoteSync>>

    @Query("""
        SELECT s.* FROM note_sync s
        LEFT JOIN quick_notes n ON n.owner = s.owner AND n.id = s.noteId
        LEFT JOIN personal_sync p ON p.owner = s.owner AND p.reminderId = n.reminderId
        WHERE s.owner = :owner AND s.pending = 1 AND s.conflictStamp IS NULL AND s.noteId > :after
          AND (s.mutationId IS NULL OR s.mutationId != 'rejected')
          AND (s.mutationId IS NOT NULL OR n.reminderId IS NULL OR p.cloudRevision > 0)
        ORDER BY s.noteId LIMIT 50
    """)
    protected abstract suspend fun outbound(owner: String, after: String): List<NoteSync>

    @Transaction
    open suspend fun deleteOwner(owner: String) {
        clearNotes(owner)
        clearSync(owner)
    }

    @Transaction
    open suspend fun relink(owner: String, oldId: String, nextId: String) {
        for (note in linked(owner, oldId)) save(note.copy(reminderId = nextId, updatedAt = System.currentTimeMillis()))
    }

    @Transaction
    open suspend fun importCopy(note: QuickNote) {
        // A retry must not overwrite an edited copy or resurrect a pending deletion.
        if (find(note.id) == null && state(note.owner, note.id) == null) save(note)
    }

    @Transaction
    open suspend fun saveDisplayed(note: QuickNote, displayed: QuickNote?) {
        check(find(note.id) == displayed) { "Note changed while editing" }
        save(note)
    }

    @Transaction
    open suspend fun deleteDisplayed(displayed: QuickNote) {
        check(find(displayed.id) == displayed) { "Note changed while editing" }
        delete(displayed.id)
    }

    @Transaction
    open suspend fun save(note: QuickNote) {
        require(UUID.fromString(note.id).toString() == note.id)
        require(note.content.isNotBlank() && note.content.codePointCount(0, note.content.length) <= 500)
        require(note.title.codePointCount(0, note.title.length) <= 120)
        val lines = if (note.checklist) note.content.lines() else null
        if (lines != null) require(note.title.isNotBlank() && lines.size in 1..100 && lines.none(String::isBlank))
        if (note.reminderId != null) require(ownsReminder(note.owner, note.reminderId))
        val normalizedChecked = if (lines != null) {
            note.checkedItems.split(',').mapNotNull(String::toIntOrNull)
                .filter { it in lines.indices }.distinct().sorted().joinToString(",")
        } else ""
        val sanitized = if (normalizedChecked == note.checkedItems) note else note.copy(checkedItems = normalizedChecked)
        val old = find(sanitized.id)
        val sync = state(sanitized.owner, sanitized.id)
        require(if (old == null) sync == null else old.owner == sanitized.owner)
        putNote(sanitized)
        queue(sanitized, sync)
    }

    @Transaction
    open suspend fun delete(id: String) {
        val note = find(id) ?: return
        removeNote(note.owner, id)
        queue(note, state(note.owner, id))
    }

    private suspend fun queue(note: QuickNote, previous: NoteSync?) {
        if (note.owner == GUEST_OWNER) return
        val next = previous ?: NoteSync(note.owner, note.id)
        // Editing a rejected note makes the new version eligible for sync again.
        track(if (next.isRejected) next.copy(pending = true, mutationId = null, sent = null, remote = null)
            else next.copy(pending = true))
    }

    @Transaction
    open suspend fun toggle(displayed: QuickNote, index: Int) {
        val note = checkNotNull(find(displayed.id)?.takeIf {
            it.owner == displayed.owner && it.checklist && it.content == displayed.content
        }) { "Checklist changed" }
        require(index in note.content.lines().indices)
        val validIndices = note.content.lines().indices
        val checked = note.checkedItems.split(',').mapNotNull(String::toIntOrNull)
            .filterTo(mutableSetOf()) { it in validIndices }
        if (!checked.add(index)) checked.remove(index)
        save(note.copy(checkedItems = checked.sorted().joinToString(","), updatedAt = System.currentTimeMillis()))
    }

    @Transaction
    open suspend fun claim(owner: String, after: String): List<NoteSync> {
        require(owner != GUEST_OWNER)
        return outbound(owner, after).map { change ->
            if (change.mutationId != null) return@map change
            val image = find(change.noteId)
            check(image == null || image.owner == owner)
            if (image == null && change.serverStamp == null) {
                // Created and deleted offline before the first request.
                change.copy(pending = false)
            } else change.copy(mutationId = UUID.randomUUID().toString(), sent = image)
        }.also { rows -> for (row in rows) track(row) }
    }

    @Transaction
    open suspend fun acknowledge(change: NoteSync, stamp: String?) {
        if (state(change.owner, change.noteId) != change) return
        val dirty = stamp == null || find(change.noteId) != change.sent
        track(NoteSync(change.owner, change.noteId, stamp ?: change.serverStamp, pending = dirty))
    }

    @Transaction
    open suspend fun reject(change: NoteSync) {
        if (state(change.owner, change.noteId) != change) return
        val current = findForOwner(change.owner, change.noteId)
        track(change.afterValidationRejection(current))
    }

    @Transaction
    open suspend fun retryRejected(change: NoteSync) {
        check(change.isRejected && state(change.owner, change.noteId) == change)
        track(change.copy(mutationId = null, sent = null, remote = null, pending = true))
    }

    @Transaction
    open suspend fun unlinkStaleReminder(change: NoteSync) {
        if (state(change.owner, change.noteId) != change) return
        val current = findForOwner(change.owner, change.noteId)
        val staleReminderId = change.sent?.reminderId
        if (current != null && staleReminderId != null && current.reminderId == staleReminderId) {
            putNote(current.copy(reminderId = null, updatedAt = System.currentTimeMillis()))
        }
        track(NoteSync(change.owner, change.noteId, change.serverStamp, pending = true))
    }

    @Transaction
    open suspend fun mergeNotes(owner: String, rows: List<RemoteNote>, conflicts: Set<String>, current: () -> Boolean): Boolean {
        require(owner != GUEST_OWNER)
        var complete = true
        for ((id, stamp, note) in rows) {
            check(current())
            val old = state(owner, id)
            val prior = old?.conflictStamp ?: old?.serverStamp
            if (prior != null && OffsetDateTime.parse(stamp).isBefore(OffsetDateTime.parse(prior))) continue
            val local = find(id)
            check(local == null || local.owner == owner)
            if (note != null) {
                check(note.owner == owner && note.id == id)
                if (note.reminderId != null && !ownsReminder(owner, note.reminderId)) {
                    complete = false
                    continue
                }
            }
            if (old?.isRejected == true) {
                // A rejected mutation is still unsynced local work, not a server acknowledgement.
                // Retain the local image (or tombstone); expose the remote image for a rejected deletion.
                if (old.remote != note) track(old.copy(remote = note))
                continue
            }
            if (old?.pending == true) {
                // Do not mistake an unacknowledged write for a concurrent remote change.
                if (old.mutationId != null && id !in conflicts) continue
                if (old.serverStamp == stamp && id !in conflicts) continue
                if (local != null || note != null) {
                    track(old.copy(mutationId = null, sent = null, conflictStamp = stamp, remote = note))
                    continue
                }
            }
            if (note == null) removeNote(owner, id) else if (note != local) putNote(note)
            if (old == null || old.serverStamp != stamp || old.pending) track(NoteSync(owner, id, stamp))
        }
        check(current())
        return complete
    }

    @Transaction
    open suspend fun resolveConflict(change: NoteSync, local: QuickNote?, useCloud: Boolean) {
        val owner = change.owner
        val id = change.noteId
        val stamp = requireNotNull(change.conflictStamp)
        check(owner != GUEST_OWNER && state(owner, id) == change && find(id) == local)
        check(local == null || local.owner == owner)
        val remote = change.remote
        when {
            useCloud && remote != null -> {
                val safeLink = remote.reminderId?.takeIf { ownsReminder(owner, it) }
                putNote(if (safeLink == remote.reminderId) remote else remote.copy(reminderId = null))
            }
            useCloud -> removeNote(owner, id)
            remote == null && local != null -> {
                // Deleted IDs are terminal on the server. Preserve the local edit under a new UUID.
                save(local.copy(id = UUID.randomUUID().toString()))
                removeNote(owner, id)
            }
        }
        val pending = !useCloud && remote != null
        track(NoteSync(owner, id, stamp, pending))
    }
}

// Speak recovery data stays on this device and is never part of an alarm or sync query.
@Entity(tableName = "speak_drafts", indices = [Index("owner_id")])
data class SpeakDraft(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "owner_id") val ownerId: String,
    val title: String,
    val notes: String,
    @ColumnInfo(name = "language_tag") val languageTag: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Dao
interface SpeakDraftDao {
    @Query("SELECT * FROM speak_drafts WHERE owner_id = :owner ORDER BY created_at DESC, id")
    fun observe(owner: String): Flow<List<SpeakDraft>>

    @Query("SELECT * FROM speak_drafts WHERE owner_id = :owner AND id = :id")
    suspend fun find(owner: String, id: String): SpeakDraft?

    @Insert
    suspend fun insert(draft: SpeakDraft)

    @Query("DELETE FROM speak_drafts WHERE owner_id = :owner AND id = :id")
    suspend fun delete(owner: String, id: String)

    @Query("DELETE FROM speak_drafts WHERE owner_id = :owner")
    suspend fun deleteOwner(owner: String)
}

@Database(entities = [Reminder::class, QuickNote::class, FamilyAlarm::class, PersonalSync::class, NoteSync::class, SpeakDraft::class], version = 3, exportSchema = true)
abstract class PingMeeDatabase : RoomDatabase() {
    abstract fun reminders(): ReminderDao
    abstract fun quickNotes(): QuickNoteDao
    abstract fun familyAlarms(): FamilyAlarmDao
    abstract fun speakDrafts(): SpeakDraftDao
}
