package com.pingmee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteSyncRejectionTest {
    private val note = QuickNote("id", "Title", "Text", false, "", null, 1L, "owner")
    private fun sent(stamp: String? = null, note: QuickNote? = this.note) =
        NoteSync("owner", "id", stamp, pending = true, mutationId = "submitted", sent = note)

    @Test fun newNoteRejectionPreservesPendingLocalDataWithoutResending() {
        val rejected = sent().afterValidationRejection(note)
        assertTrue(rejected.pending)
        assertTrue(rejected.isRejected)
        assertNull(rejected.serverStamp)
        assertEquals(note, rejected.sent)
    }

    @Test fun existingNoteRejectionDoesNotAcknowledgeTheLocalEdit() {
        val rejected = sent("2026-12-24T00:00:00Z").afterValidationRejection(note)
        assertTrue(rejected.pending)
        assertTrue(rejected.isRejected)
        assertEquals("2026-12-24T00:00:00Z", rejected.serverStamp)
        assertEquals(note, rejected.sent)
    }

    @Test fun editDuringRejectedRequestIsStillEligibleForUpload() {
        val edited = note.copy(content = "New draft", updatedAt = 2L)
        val rejected = sent().afterValidationRejection(edited)
        assertTrue(rejected.pending)
        assertFalse(rejected.isRejected)
        assertNull(rejected.mutationId)
        assertNull(rejected.sent)
    }

    @Test fun rejectedDeletionRemainsPendingForReview() {
        val rejected = sent("2026-12-24T00:00:00Z", null).afterValidationRejection(null)
        assertTrue(rejected.pending)
        assertTrue(rejected.isRejected)
        assertNull(rejected.sent)
    }
}
