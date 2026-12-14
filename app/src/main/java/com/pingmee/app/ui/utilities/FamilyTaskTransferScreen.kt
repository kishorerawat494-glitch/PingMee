package com.pingmee.app.ui.utilities

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pingmee.app.data.Reminder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class TaskTransferRecord(
    val id: String,
    val taskTitle: String,
    val assigneeName: String,
    val note: String,
    val status: String, // "Pending" or "Completed"
    val createdAtMs: Long,
)

private object TransferStore {
    private const val PREF_NAME = "pingmee_p2_utilities"

    private fun key(owner: String) = "family_transfers_${owner.ifBlank { "guest" }}"

    fun load(context: Context, owner: String): List<TaskTransferRecord> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(key(owner), null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        TaskTransferRecord(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            taskTitle = o.optString("taskTitle"),
                            assigneeName = o.optString("assigneeName"),
                            note = o.optString("note"),
                            status = o.optString("status", "Pending"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, owner: String, records: List<TaskTransferRecord>) {
        val arr = JSONArray()
        records.take(100).forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("taskTitle", r.taskTitle)
                    .put("assigneeName", r.assigneeName)
                    .put("note", r.note)
                    .put("status", r.status)
                    .put("createdAtMs", r.createdAtMs),
            )
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key(owner), arr.toString())
            .apply()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FamilyTaskTransferScreen(
    owner: String,
    openReminders: List<Reminder>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var records by remember(owner) { mutableStateOf(TransferStore.load(context, owner)) }
    var selectedTaskTitle by remember(owner) { mutableStateOf("") }
    var assignee by remember(owner) { mutableStateOf("") }
    var note by remember(owner) { mutableStateOf("") }
    var filter by remember { mutableStateOf("Pending") }
    val formatter = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }

    fun persist(next: List<TaskTransferRecord>) {
        records = next
        TransferStore.save(context, owner, next)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Transfer Task Responsibility",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (openReminders.isNotEmpty()) {
                    Text(
                        "Quick pick from open reminders:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        openReminders.take(6).forEach { rem ->
                            FilterChip(
                                selected = selectedTaskTitle == rem.title,
                                onClick = { selectedTaskTitle = rem.title },
                                label = { Text(rem.title.take(28)) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = selectedTaskTitle,
                    onValueChange = { selectedTaskTitle = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("Task to transfer") },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Spouse", "Mom", "Dad", "Sibling").forEach { quick ->
                        FilterChip(
                            selected = assignee == quick,
                            onClick = { assignee = quick },
                            label = { Text(quick) },
                        )
                    }
                }
                OutlinedTextField(
                    value = assignee,
                    onValueChange = { assignee = it.take(60) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("Assign to family member") },
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("Handoff note (optional)") },
                )
                Button(
                    onClick = {
                        val cleanTask = selectedTaskTitle.trim()
                        val cleanAssignee = assignee.trim()
                        if (cleanTask.isNotEmpty() && cleanAssignee.isNotEmpty()) {
                            val entry = TaskTransferRecord(
                                id = UUID.randomUUID().toString(),
                                taskTitle = cleanTask,
                                assigneeName = cleanAssignee,
                                note = note.trim(),
                                status = "Pending",
                                createdAtMs = System.currentTimeMillis(),
                            )
                            persist(listOf(entry) + records)
                            selectedTaskTitle = ""
                            assignee = ""
                            note = ""
                        }
                    },
                    enabled = selectedTaskTitle.isNotBlank() && assignee.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Transfer Responsibility")
                }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Pending", "Completed", "All").forEach { tab ->
                val count = when (tab) {
                    "Pending" -> records.count { it.status == "Pending" }
                    "Completed" -> records.count { it.status == "Completed" }
                    else -> records.size
                }
                FilterChip(
                    selected = filter == tab,
                    onClick = { filter = tab },
                    label = { Text("$tab · $count") },
                )
            }
        }

        val visible = when (filter) {
            "Pending" -> records.filter { it.status == "Pending" }
            "Completed" -> records.filter { it.status == "Completed" }
            else -> records
        }

        if (visible.isEmpty()) {
            Text(
                "No transferred tasks here yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            visible.forEach { rec ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(rec.taskTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                rec.status,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (rec.status == "Completed") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        Text(
                            "Assigned to: ${rec.assigneeName}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (rec.note.isNotBlank()) {
                            Text(
                                rec.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            formatter.format(Instant.ofEpochMilli(rec.createdAtMs).atZone(ZoneId.systemDefault())),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val shareText = buildString {
                                        appendLine("PingMee Task Handoff")
                                        appendLine("Task: ${rec.taskTitle}")
                                        append("Assigned to: ${rec.assigneeName}")
                                        if (rec.note.isNotBlank()) append("\nNote: ${rec.note}")
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share task handoff"))
                                },
                            ) { Text("Share") }
                            TextButton(
                                onClick = {
                                    val nextStatus = if (rec.status == "Pending") "Completed" else "Pending"
                                    persist(records.map { if (it.id == rec.id) it.copy(status = nextStatus) else it })
                                },
                            ) { Text(if (rec.status == "Pending") "Mark Done" else "Reopen") }
                            TextButton(
                                onClick = { persist(records.filterNot { it.id == rec.id }) },
                            ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}
