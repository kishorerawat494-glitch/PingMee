package com.pingmee.app.ui.utilities
import com.pingmee.app.ui.theme.EmptyState

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.theme.Art
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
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

    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.ui_transfer),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            FamilyTransferHeroIllustration(Modifier.size(width = 220.dp, height = 128.dp))
        }

        if (openReminders.isNotEmpty()) {
            val preview = openReminders.firstOrNull { it.title == selectedTaskTitle } ?: openReminders.first()
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant),
                onClick = { selectedTaskTitle = preview.title },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Art(preview.category)
                    Box(Modifier.width(1.dp).height(38.dp).background(colors.outlineVariant))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = preview.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Glyph("Events", Modifier.size(14.dp), color = colors.primary)
                            Text(
                                text = formatter.format(Instant.ofEpochMilli(preview.dueAt).atZone(ZoneId.systemDefault())),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (openReminders.size > 1) {
                    Text(
                        stringResource(R.string.pm_reminders),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        openReminders.take(6).forEach { rem ->
                            FilterChip(
                                selected = selectedTaskTitle == rem.title,
                                onClick = { selectedTaskTitle = rem.title },
                                shape = RoundedCornerShape(999.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary,
                                    selectedLabelColor = colors.onPrimary,
                                    containerColor = colors.surfaceContainerLow,
                                    labelColor = colors.onSurfaceVariant,
                                ),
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    label = { Text(stringResource(R.string.pm_title)) },
                )
                Text(
                    stringResource(R.string.ui_assignee),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Spouse", "Mom", "Dad", "Sibling").forEach { quick ->
                        val selected = assignee == quick
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton) { assignee = quick },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) colors.primaryContainer.copy(alpha = 0.7f) else colors.surfaceContainerLow,
                            border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = CircleShape,
                                    color = colors.primaryContainer,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = utilityLabel(quick).take(1),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primary,
                                        )
                                    }
                                }
                                Text(
                                    text = utilityLabel(quick),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                RadioButton(selected = selected, onClick = null)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = assignee,
                    onValueChange = { assignee = it.take(60) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    label = { Text(stringResource(R.string.ui_member_name)) },
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    label = { Text(stringResource(R.string.pm_notes_optional)) },
                )
                Text(stringResource(R.string.transfer_local_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                PingMeeGradientPillButton(
                    text = stringResource(R.string.transfer_save_local),
                    enabled = selectedTaskTitle.isNotBlank() && assignee.isNotBlank(),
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
                )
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
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primary,
                        selectedLabelColor = colors.onPrimary,
                        containerColor = colors.surface,
                        labelColor = colors.onSurfaceVariant,
                    ),
                    label = { Text("${utilityLabel(tab)} · $count") },
                )
            }
        }

        val visible = when (filter) {
            "Pending" -> records.filter { it.status == "Pending" }
            "Completed" -> records.filter { it.status == "Completed" }
            else -> records
        }

        if (visible.isEmpty()) {
            EmptyState("Family", stringResource(R.string.ui_no_transfers))
        } else {
            visible.forEach { rec ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(rec.taskTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (rec.status == "Completed") colors.primaryContainer else colors.secondaryContainer,
                                contentColor = if (rec.status == "Completed") colors.primary else colors.onSecondaryContainer,
                            ) {
                                Text(
                                    utilityLabel(rec.status),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Text(
                            "${stringResource(R.string.ui_assignee)} · ${rec.assigneeName}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (rec.note.isNotBlank()) {
                            Text(
                                rec.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Text(
                            formatter.format(Instant.ofEpochMilli(rec.createdAtMs).atZone(ZoneId.systemDefault())),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val shareText = buildString {
                                        appendLine(context.getString(R.string.ui_transfer))
                                        appendLine(rec.taskTitle)
                                        append(context.getString(R.string.ui_assignee) + " · " + rec.assigneeName)
                                        if (rec.note.isNotBlank()) append("\nNote: ${rec.note}")
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(intent, context.getString(R.string.ui_share)))
                                },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                            ) { Text(stringResource(R.string.ui_share)) }
                            TextButton(
                                onClick = {
                                    val nextStatus = if (rec.status == "Pending") "Completed" else "Pending"
                                    persist(records.map { if (it.id == rec.id) it.copy(status = nextStatus) else it })
                                },
                            ) { Text(if (rec.status == "Pending") stringResource(R.string.fam_done) else stringResource(R.string.ui_reopen)) }
                            TextButton(
                                onClick = { persist(records.filterNot { it.id == rec.id }) },
                            ) { Text(stringResource(R.string.pm_delete), color = colors.error) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyTransferHeroIllustration(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Soft backdrop blob
        drawOval(
            color = colors.primaryContainer.copy(alpha = 0.75f),
            topLeft = Offset(w * 0.10f, h * 0.16f),
            size = Size(w * 0.80f, h * 0.72f),
        )
        // Briefcase body
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFF8347EB), Color(0xFF56189A))),
            topLeft = Offset(w * 0.30f, h * 0.32f),
            size = Size(w * 0.34f, h * 0.38f),
            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
        )
        // Briefcase handle
        drawRoundRect(
            color = colors.primary,
            topLeft = Offset(w * 0.40f, h * 0.21f),
            size = Size(w * 0.14f, h * 0.14f),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 4.dp.toPx()),
        )
        // Briefcase clasp
        drawRoundRect(
            color = colors.primaryContainer,
            topLeft = Offset(w * 0.44f, h * 0.47f),
            size = Size(w * 0.06f, h * 0.09f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
        )
        // Curved transfer arrow
        val arrow = Path().apply {
            moveTo(w * 0.56f, h * 0.24f)
            cubicTo(w * 0.68f, h * 0.18f, w * 0.76f, h * 0.28f, w * 0.73f, h * 0.44f)
        }
        drawPath(arrow, colors.secondary, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
        drawLine(colors.secondary, Offset(w * 0.68f, h * 0.38f), Offset(w * 0.73f, h * 0.45f), 4.dp.toPx(), StrokeCap.Round)
        drawLine(colors.secondary, Offset(w * 0.78f, h * 0.39f), Offset(w * 0.73f, h * 0.45f), 4.dp.toPx(), StrokeCap.Round)
        // Receiving hand / sleeve
        drawRoundRect(
            color = colors.secondary.copy(alpha = 0.7f),
            topLeft = Offset(w * 0.66f, h * 0.68f),
            size = Size(w * 0.22f, h * 0.14f),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        )
        drawOval(
            color = colors.primaryContainer,
            topLeft = Offset(w * 0.50f, h * 0.67f),
            size = Size(w * 0.20f, h * 0.12f),
        )
    }
}
