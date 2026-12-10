package com.pingmee.app.ui.data

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class NotesCodecTest {
    private val rowId = "10000000-0000-0000-0000-000000000001"
    private val nonce = "20000000-0000-0000-0000-000000000001"
    private val now = Instant.parse("2026-12-10T06:00:00Z")
    private val rows = """[{"id":"$rowId","text":"Original","date":"2026-01-06","created_at":"2026-01-06T10:00:00Z","original_extra":{"kind":"checklist"}}]"""

    @Test fun importedIdentityTimestampsAndExtrasSurviveEdit() {
        val edit = NotesCodec.edit(rows, NoteChange.Edit(NotesCodec.list(rows).single(), "New content"), true, now) { nonce }
        val row = JSONArray(edit.next).getJSONObject(0)
        assertEquals(rowId, row.getString("id"))
        assertEquals("2026-01-06T10:00:00Z", row.getString("created_at"))
        assertEquals("2026-01-06", row.getString("date"))
        assertEquals(now.toString(), row.getString("updated_at"))
        assertEquals("checklist", row.getJSONObject("original_extra").getString("kind"))
        val mutation = requireNotNull(edit.mutation)
        assertEquals("edit_note", mutation.op)
        assertEquals(rowId, mutation.payload.getString("id"))
        assertEquals(nonce, mutation.payload.getString("mutation_id"))
        assertEquals("New content", mutation.payload.getString("text"))
    }

    @Test fun pinStateIsStableAndAnOldSnapshotCannotOverwriteAnEdit() {
        val original = NotesCodec.list(rows).single()
        val pin = NotesCodec.edit(rows, NoteChange.Pin(original), true, now)
        assertNull(pin.mutation)
        assertTrue(NotesCodec.list(pin.next).single().pinned)
        val unpin = NotesCodec.edit(pin.next, NoteChange.Pin(NotesCodec.list(pin.next).single()), true, now)
        assertFalse(NotesCodec.list(unpin.next).single().pinned)
        try {
            NotesCodec.edit(pin.next, NoteChange.Delete(original), true, now)
            fail("Expected stale note conflict")
        } catch (_: NoteConflict) { }
    }

    @Test fun distinctCloudMutationIdAndCanonicalDeleteShape() {
        val ids = listOf(rowId, nonce).iterator()
        val add = NotesCodec.edit("[]", NoteChange.Create(" New note "), true, now) { ids.next() }
        assertEquals("New note", NotesCodec.list(add.next).single().text)
        assertEquals("insert_note", add.mutation?.op)
        assertEquals(nonce, add.mutation?.payload?.getString("mutation_id"))
        val deletion = NotesCodec.edit(add.next, NoteChange.Delete(NotesCodec.list(add.next).single()), true, now) { nonce }
        assertTrue(NotesCodec.list(deletion.next).isEmpty())
        assertEquals("delete_note", deletion.mutation?.op)
        assertFalse(deletion.mutation!!.payload.has("text"))
    }

    @Test fun legacyNumericNotesCanBeEditedWithoutInventingCloudIdentity() {
        val legacy = """[{"id":41,"text":"Original","date":"2025-01-02"}]"""
        val note = NotesCodec.list(legacy).single()
        assertEquals(LocalDate.of(2025, 1, 2), note.date)
        val edit = NotesCodec.edit(legacy, NoteChange.Edit(note, "Revised"), true, now)
        assertNull(edit.mutation)
        assertEquals(41, JSONArray(edit.next).getJSONObject(0).getInt("id"))
    }

    @Test fun noCloudForGuestAndInvalidSnapshotIsNotPartiallyLoaded() {
        val edit = NotesCodec.edit(rows, NoteChange.Edit(NotesCodec.list(rows).single(), "Private"), false, now)
        assertNull(edit.mutation)
        try {
            NotesCodec.list("""[{"id":"a","text":"valid"},{"id":"b"}]""")
            fail("Expected rejection of incomplete snapshot")
        } catch (_: IllegalArgumentException) { }
    }
}
