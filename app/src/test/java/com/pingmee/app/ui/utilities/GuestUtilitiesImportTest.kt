package com.pingmee.app.ui.utilities

import com.pingmee.app.data.GUEST_OWNER
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GuestUtilitiesImportTest {
    private val owner = "b38a3582-c679-4ef9-8f12-1b9005d0e687"
    private val other = "a38a3582-c679-4ef9-8f12-1b9005d0e687"

    @Test fun explicitSelectionMaintainsOwnerAndQueuesExpenseMutation() {
        val source = mapOf(
            "expenses_$GUEST_OWNER" to """[{"id":"bill","amount":12.5,"dateIso":"2026-12-01","sourceReminderId":"reminder"}]""",
            "expense_currency_$GUEST_OWNER" to "USD",
            "expenses_$owner" to """[{"id":"existing","currencyCode":"EUR","amount":4}]""",
            "expense_sync_pending_$owner" to """{"upserts":{"existing":"old"},"deletes":{"deleted":"tombstone"}}""",
            "habits_$GUEST_OWNER" to """[{"id":"habit","title":"Walk"}]""",
            "expenses_$other" to """[{"id":"other"}]""",
        )
        val edits = buildGuestUtilityImport(owner, setOf("expenses"), setOf("reminder"), source::get) { "new" }
        val imported = JSONArray(edits.getValue("expenses_$owner")).getJSONObject(0)
        val id = importedUtilityId(owner, "expenses", "bill")
        assertEquals(id, imported.getString("id"))
        assertEquals("USD", imported.getString("currencyCode"))
        assertEquals(importedUtilityLink(owner, "reminder", setOf("reminder")), imported.getString("sourceReminderId"))
        assertEquals(2, JSONArray(edits.getValue("expenses_$owner")).length())
        assertNull(edits["expenses_$GUEST_OWNER"])
        assertFalse(edits.containsKey("habits_$GUEST_OWNER"))
        assertFalse(edits.containsKey("expenses_$other"))
        val pending = JSONObject(requireNotNull(edits.getValue("expense_sync_pending_$owner")))
        assertEquals("new", pending.getJSONObject("upserts").getString(id))
        assertEquals("old", pending.getJSONObject("upserts").getString("existing"))
        assertEquals("tombstone", pending.getJSONObject("deletes").getString("deleted"))
    }

    @Test fun importNeverLinksUnselectedReminderAndPreservesTarget() {
        val source = mapOf(
            "habits_$GUEST_OWNER" to """[{"id":"habit","title":"Walk","linkedReminderId":"unselected"}]""",
            "habits_$owner" to """[{"id":"existing","title":"Read"}]""",
        )
        val edits = buildGuestUtilityImport(owner, setOf("habits"), emptySet(), source::get)
        val rows = JSONArray(edits.getValue("habits_$owner"))
        assertEquals("existing", rows.getJSONObject(0).getString("id"))
        assertFalse(rows.getJSONObject(1).has("linkedReminderId"))
        assertFalse(importedUtilityId(owner, "habits", "habit") == importedUtilityId(other, "habits", "habit"))
    }

    @Test fun capacityFailureAndMalformedSourceAreNonDestructive() {
        val full = JSONArray().apply { repeat(MAX_HABITS) { put(JSONObject().put("id", "existing$it")) } }.toString()
        val source = mapOf("habits_$owner" to full, "habits_$GUEST_OWNER" to """[{"id":"new"}]""")
        assertTrue(runCatching { buildGuestUtilityImport(owner, setOf("habits"), emptySet(), source::get) }.isFailure)
        assertTrue(runCatching { buildGuestUtilityImport(owner, setOf("habits"), emptySet(), { "invalid" }) }.isFailure)
    }
}