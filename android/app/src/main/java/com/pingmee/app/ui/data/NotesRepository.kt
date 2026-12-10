package com.pingmee.app.ui.data

import com.pingmee.app.feature.reminder.model.ReminderWireRules
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.util.UUID

internal data class NativeNote(val id: String, val text: String, val date: LocalDate?, val pinned: Boolean, internal val version: String)
internal sealed interface NoteChange {
    data class Create(val text: String) : NoteChange
    data class Edit(val note: NativeNote, val text: String) : NoteChange
    data class Pin(val note: NativeNote) : NoteChange
    data class Delete(val note: NativeNote) : NoteChange
}
internal class NoteConflict : IllegalStateException()
internal class InvalidNote : IllegalArgumentException()

internal class NotesRepository(private val store: NativeUtilityStore) {
    fun list(): List<NativeNote> = NotesCodec.list(store.read(KIND))
    fun change(change: NoteChange): List<NativeNote> {
        val expected = store.read(KIND)
        val edit = NotesCodec.edit(expected, change, NotesCodec.cloudId(store.scope.owner))
        val notes = NotesCodec.list(edit.next)
        if (edit.next != expected) store.write(KIND, expected, edit.next, edit.mutation)
        return notes
    }
    companion object {
        const val KIND = "notes"
        const val MAX_TEXT = 500
    }
}

/** Handoff objects retain original JSON identities, timestamps and unknown fields. */
internal object NotesCodec {
    private val UUID_PATTERN = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    internal data class EditResult(val next: String, val mutation: UtilityMutation?)
    fun cloudId(id: String) = UUID_PATTERN.matches(id)
    private fun rows(raw: String): List<JSONObject> {
        val array = JSONArray(raw)
        val seen = HashSet<String>()
        return List(array.length()) { index ->
            array.getJSONObject(index).also { row ->
                val id = row.opt("id")
                require(id is Number || id is String && id.isNotBlank())
                require(seen.add(id.toString()))
                require(!row.has("_deleted") || row.opt("_deleted") is Boolean)
                require(row.optBoolean("_deleted") || row.opt("text") is String)
            }
        }
    }
    private fun date(row: JSONObject): LocalDate? {
        val stamp = ReminderWireRules.instantOrNull(row.optString("updated_at"))
            ?: ReminderWireRules.instantOrNull(row.optString("created_at"))
        if (stamp != null) return stamp.atZone(ZoneId.systemDefault()).toLocalDate()
        return try { LocalDate.parse(row.optString("date")) } catch (_: DateTimeParseException) { null }
    }
    fun list(raw: String): List<NativeNote> = rows(raw).filterNot { it.optBoolean("_deleted") }.map {
        NativeNote(it.get("id").toString(), it.getString("text"), date(it), it.optBoolean("pinned"), it.toString())
    }
    fun edit(raw: String, change: NoteChange, signedIn: Boolean, now: Instant = Instant.now(),
             uuid: () -> String = { UUID.randomUUID().toString() }): EditResult {
        val next = rows(raw).toMutableList()
        val selected = when (change) {
            is NoteChange.Create -> null
            is NoteChange.Edit -> change.note
            is NoteChange.Pin -> change.note
            is NoteChange.Delete -> change.note
        }
        val index = if (selected == null) -1 else next.indexOfFirst {
            it.get("id").toString() == selected.id && !it.optBoolean("_deleted") && it.toString() == selected.version
        }
        if (selected != null && index < 0) throw NoteConflict()
        val stamp = now.toString()
        fun content(input: String): String = input.trim().takeIf {
            it.isNotEmpty() && it.length <= NotesRepository.MAX_TEXT && '\u0000' !in it
        } ?: throw InvalidNote()
        val operation: String?
        val row: JSONObject
        when (change) {
            is NoteChange.Create -> {
                val id = uuid()
                require(cloudId(id) && next.none { it.get("id").toString() == id })
                row = JSONObject().put("id", id).put("text", content(change.text))
                    .put("date", now.atZone(ZoneId.systemDefault()).toLocalDate().toString())
                    .put("created_at", stamp).put("updated_at", stamp).put("pinned", false)
                next.add(0, row)
                operation = "insert_note"
            }
            is NoteChange.Edit -> {
                row = next[index]
                val edited = content(change.text)
                if (row.getString("text") == edited) return EditResult(raw, null)
                row.put("text", edited).put("updated_at", stamp)
                operation = "edit_note"
            }
            is NoteChange.Pin -> {
                row = next[index]
                row.put("pinned", !row.optBoolean("pinned"))
                operation = null // The existing cloud RPC has no pin field.
            }
            is NoteChange.Delete -> {
                row = next.removeAt(index)
                operation = "delete_note"
            }
        }
        val id = row.get("id").toString()
        val mutation = if (operation != null && signedIn && cloudId(id)) {
            val nonce = uuid()
            require(cloudId(nonce))
            val payload = JSONObject().put("id", id).put("mutation_id", nonce)
            if (operation != "delete_note") payload.put("text", row.getString("text"))
            UtilityMutation(operation, payload)
        } else null
        return EditResult(JSONArray().also { array -> next.forEach { array.put(it) } }.toString(), mutation)
    }
}
