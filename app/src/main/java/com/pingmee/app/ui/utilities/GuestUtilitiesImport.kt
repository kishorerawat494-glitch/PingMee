package com.pingmee.app.ui.utilities

import android.content.Context
import com.pingmee.app.data.GUEST_OWNER
import java.util.UUID
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val PREF_NAME = "pingmee_p2_utilities"
internal val guestUtilityKinds = setOf("expenses", "habits", "focus_logs")

internal fun guestUtilityCounts(context: Context): Map<String, Int> {
    val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    return guestUtilityKinds.associateWith { kind ->
        prefs.getString("${kind}_$GUEST_OWNER", null)?.let { raw ->
            // A damaged snapshot is not treated as absent: retain it for review.
            runCatching { JSONArray(raw).length() }.getOrDefault(1)
        } ?: 0
    }.filterValues { it > 0 }
}

internal fun importedUtilityId(owner: String, kind: String, id: String): String =
    UUID.nameUUIDFromBytes("$owner:$kind:$id".toByteArray(Charsets.UTF_8)).toString()

internal fun importedUtilityLink(owner: String, id: String?, selectedReminders: Set<String>): String? =
    id?.takeIf { it in selectedReminders }?.let {
        UUID.nameUUIDFromBytes("$owner:$it".toByteArray(Charsets.UTF_8)).toString()
    }

/** Merge only explicitly chosen guest categories. Never overwrite existing records or pending deletes. */
internal fun buildGuestUtilityImport(
    owner: String,
    selected: Set<String>,
    selectedReminders: Set<String>,
    read: (String) -> String?,
    mutationId: () -> String = { UUID.randomUUID().toString() },
): Map<String, String?> {
    require(owner != GUEST_OWNER && UUID.fromString(owner).toString() == owner)
    require(selected.all { it in guestUtilityKinds })
    val edits = linkedMapOf<String, String?>()
    fun rows(key: String): List<JSONObject> {
        val raw = read(key) ?: return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { arr.getJSONObject(it) }
    }
    val pendingKey = "expense_sync_pending_$owner"
    val pending = read(pendingKey)?.let { JSONObject(it) } ?: JSONObject()
    for (kind in selected) {
        val source = "${kind}_$GUEST_OWNER"
        val target = "${kind}_$owner"
        val guests = rows(source)
        if (guests.isEmpty()) continue
        val existing = rows(target)
        val merged = existing.toMutableList()
        val ids = existing.mapTo(mutableSetOf()) { it.getString("id") }
        val links = existing.mapNotNullTo(mutableSetOf()) {
            it.optString("sourceReminderId").takeIf { value -> value.isNotBlank() && value != "null" }
        }
        val capacity = when (kind) {
            "expenses" -> MAX_STORED_EXPENSES
            "habits" -> MAX_HABITS
            else -> 120
        }
        val upserts = pending.optJSONObject("upserts") ?: JSONObject()
        val deletes = pending.optJSONObject("deletes") ?: JSONObject()
        for (guest in guests) {
            val sourceId = guest.getString("id")
            require(sourceId.isNotBlank())
            val id = importedUtilityId(owner, kind, sourceId)
            if (id in ids || (kind == "expenses" && deletes.has(id))) continue
            val item = JSONObject(guest.toString()).put("id", id)
            val linkKey = when (kind) { "expenses" -> "sourceReminderId"; "habits" -> "linkedReminderId"; else -> null }
            if (linkKey != null) {
                var link = importedUtilityLink(owner, guest.optString(linkKey), selectedReminders)
                if (kind == "expenses" && link != null && !links.add(link)) link = null
                if (link == null) item.remove(linkKey) else item.put(linkKey, link)
            }
            if (kind == "expenses") {
                val currency = item.optString("currencyCode").takeIf { it.isNotBlank() }
                    ?: read("expense_currency_$GUEST_OWNER")
                item.put("currencyCode", normalizeExpenseCurrency(currency))
                upserts.put(id, mutationId())
            }
            merged.add(item)
            ids.add(id)
        }
        // Do not silently evict existing or imported items to fit storage caps.
        require(merged.size <= capacity) { "Utility import capacity exceeded" }
        val ordered = if (kind == "habits") merged else merged.sortedByDescending { it.optString("dateIso") }
        edits[target] = JSONArray(ordered).toString()
        edits[source] = null
        if (kind == "expenses") {
            pending.put("upserts", upserts)
            pending.put("deletes", deletes)
            edits[pendingKey] = pending.toString()
            edits["expense_sync_pending_$GUEST_OWNER"] = null
        }
    }
    return edits
}

internal suspend fun importGuestUtilities(
    context: Context, owner: String, selected: Set<String>, selectedReminders: Set<String>,
) = withContext(UtilitiesIo.dispatcher) {
    if (selected.isEmpty()) return@withContext
    val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    val edits = buildGuestUtilityImport(owner, selected, selectedReminders, { prefs.getString(it, null) })
    if (edits.isNotEmpty()) {
        val edit = prefs.edit()
        edits.forEach { (key, value) ->
            if (value == null) edit.remove(key) else edit.putString(key, value)
        }
        check(edit.commit()) { "Could not save utility import" }
    }
}