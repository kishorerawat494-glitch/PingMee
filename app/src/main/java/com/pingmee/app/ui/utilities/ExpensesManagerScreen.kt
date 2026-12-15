package com.pingmee.app.ui.utilities

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.ui.theme.Glyph
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class ExpenseRecord(
    val id: String,
    val amount: Double,
    val note: String,
    val category: String,
    val dateIso: String,
)

private val EXPENSE_CATEGORIES = listOf(
    "Food", "Groceries", "Transport", "Bills", "Health", "Shopping", "Family", "Other",
)

private fun autoDetectCategory(note: String): String {
    val lower = note.lowercase(Locale.ROOT)
    return when {
        listOf("swiggy", "zomato", "coffee", "tea", "lunch", "dinner", "restaurant", "cafe", "pizza").any { it in lower } -> "Food"
        listOf("milk", "blinkit", "zepto", "bigbasket", "grocery", "veggies", "fruit", "mart").any { it in lower } -> "Groceries"
        listOf("uber", "ola", "metro", "petrol", "fuel", "auto", "cab", "bus", "train").any { it in lower } -> "Transport"
        listOf("electricity", "wifi", "internet", "recharge", "rent", "water", "gas", "bill").any { it in lower } -> "Bills"
        listOf("medicine", "pharmacy", "doctor", "clinic", "hospital", "lab", "health").any { it in lower } -> "Health"
        listOf("amazon", "flipkart", "myntra", "clothes", "shoes", "shop").any { it in lower } -> "Shopping"
        listOf("school", "fees", "gift", "parents", "family", "kids").any { it in lower } -> "Family"
        else -> "Other"
    }
}

private object ExpenseStore {
    private const val PREF_NAME = "pingmee_p2_utilities"

    private fun itemsKey(owner: String) = "expenses_${owner.ifBlank { "guest" }}"
    private fun budgetKey(owner: String) = "expense_budget_${owner.ifBlank { "guest" }}"

    fun loadItems(context: Context, owner: String): List<ExpenseRecord> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(itemsKey(owner), null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ExpenseRecord(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            amount = o.optDouble("amount", 0.0),
                            note = o.optString("note"),
                            category = o.optString("category", "Other"),
                            dateIso = o.optString("dateIso", LocalDate.now().toString()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveItems(context: Context, owner: String, items: List<ExpenseRecord>) {
        val arr = JSONArray()
        items.take(300).forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("amount", e.amount)
                    .put("note", e.note)
                    .put("category", e.category)
                    .put("dateIso", e.dateIso),
            )
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(itemsKey(owner), arr.toString())
            .apply()
    }

    fun loadBudget(context: Context, owner: String): Double {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(budgetKey(owner), null)?.toDoubleOrNull() ?: 25000.0
    }

    fun saveBudget(context: Context, owner: String, budget: Double) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(budgetKey(owner), budget.toString())
            .apply()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpensesManagerScreen(
    owner: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentMonthPrefix = remember { YearMonth.now().toString() } // yyyy-MM
    var items by remember(owner) { mutableStateOf(ExpenseStore.loadItems(context, owner)) }
    var monthlyBudget by remember(owner) { mutableStateOf(ExpenseStore.loadBudget(context, owner)) }
    var budgetDraft by remember(owner) { mutableStateOf(monthlyBudget.toInt().toString()) }
    var editingBudget by remember { mutableStateOf(false) }

    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var manualCategory by remember { mutableStateOf<String?>(null) }
    var filterCategory by remember { mutableStateOf("All") }

    val detectedCategory = manualCategory ?: autoDetectCategory(noteText)
    val monthItems = items.filter { it.dateIso.startsWith(currentMonthPrefix) }
    val monthTotal = monthItems.sumOf { it.amount }
    val budgetRatio = if (monthlyBudget > 0) (monthTotal / monthlyBudget).toFloat().coerceIn(0f, 1f) else 0f

    fun persist(next: List<ExpenseRecord>) {
        items = next
        ExpenseStore.saveItems(context, owner, next)
    }

    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "Expenses",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = colors.primary,
            contentColor = colors.onPrimary,
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "SUMMARY · $currentMonthPrefix",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        color = colors.onPrimary.copy(alpha = 0.78f),
                    )
                    Surface(
                        onClick = { editingBudget = !editingBudget },
                        shape = RoundedCornerShape(999.dp),
                        color = colors.onPrimary.copy(alpha = 0.16f),
                        contentColor = colors.onPrimary,
                        modifier = Modifier.heightIn(min = 36.dp),
                    ) {
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (editingBudget) "Done" else "Budget",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        String.format(Locale.ROOT, "₹%.0f spent", monthTotal),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary,
                    )
                    Text(
                        String.format(Locale.ROOT, "of ₹%.0f", monthlyBudget),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onPrimary.copy(alpha = 0.82f),
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                LinearProgressIndicator(
                    progress = { budgetRatio },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    color = if (monthTotal > monthlyBudget) colors.errorContainer else colors.onPrimary,
                    trackColor = colors.onPrimary.copy(alpha = 0.24f),
                )
                if (editingBudget) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = budgetDraft,
                            onValueChange = { budgetDraft = it.filter { ch -> ch.isDigit() }.take(9) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surface,
                                unfocusedContainerColor = colors.surface,
                                focusedTextColor = colors.onSurface,
                                unfocusedTextColor = colors.onSurface,
                                focusedBorderColor = colors.onPrimary,
                                unfocusedBorderColor = colors.outlineVariant,
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text("Monthly budget (₹)") },
                        )
                        Button(
                            onClick = {
                                val parsed = budgetDraft.toDoubleOrNull()
                                if (parsed != null && parsed > 0) {
                                    monthlyBudget = parsed
                                    ExpenseStore.saveBudget(context, owner, parsed)
                                    editingBudget = false
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Save", fontWeight = FontWeight.SemiBold) }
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
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Add expense", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        val cleaned = raw.filter { it.isDigit() || it == '.' }
                        if (cleaned.count { it == '.' } <= 1) amountText = cleaned.take(12)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = { Text("Amount (₹)") },
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = {
                        noteText = it.take(100)
                        if (manualCategory == null) manualCategory = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    label = { Text("Note / Merchant") },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EXPENSE_CATEGORIES.forEach { cat ->
                        FilterChip(
                            selected = detectedCategory == cat,
                            onClick = { manualCategory = cat },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primary,
                                selectedLabelColor = colors.onPrimary,
                                containerColor = colors.surfaceContainerLow,
                                labelColor = colors.onSurfaceVariant,
                            ),
                            label = { Text(cat) },
                        )
                    }
                }
                val parsedAmount = amountText.toDoubleOrNull()
                Button(
                    onClick = {
                        if (parsedAmount != null && parsedAmount > 0.0) {
                            val record = ExpenseRecord(
                                id = UUID.randomUUID().toString(),
                                amount = parsedAmount,
                                note = noteText.trim().ifEmpty { detectedCategory },
                                category = detectedCategory,
                                dateIso = LocalDate.now().toString(),
                            )
                            persist(listOf(record) + items)
                            amountText = ""
                            noteText = ""
                            manualCategory = null
                        }
                    },
                    enabled = parsedAmount != null && parsedAmount > 0.0,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                ) {
                    Glyph("Add", modifier = Modifier.size(18.dp), color = colors.onPrimary)
                    Text(" Add expense ($detectedCategory)", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("All") + EXPENSE_CATEGORIES).forEach { cat ->
                val sum = if (cat == "All") monthTotal else monthItems.filter { it.category == cat }.sumOf { it.amount }
                if (cat == "All" || sum > 0.0) {
                    FilterChip(
                        selected = filterCategory == cat,
                        onClick = { filterCategory = cat },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primary,
                            selectedLabelColor = colors.onPrimary,
                            containerColor = colors.surface,
                            labelColor = colors.onSurfaceVariant,
                        ),
                        label = { Text(if (cat == "All") "All" else "$cat · ₹${sum.toInt()}") },
                    )
                }
            }
        }

        Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val visible = if (filterCategory == "All") monthItems else monthItems.filter { it.category == filterCategory }
        if (visible.isEmpty()) {
            Text(
                "No expenses recorded for this filter yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        } else {
            visible.forEach { exp ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = colors.primaryContainer,
                            contentColor = colors.primary,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Glyph("Wallet", modifier = Modifier.size(20.dp), color = colors.primary)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(exp.note, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${exp.category} · ${exp.dateIso}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                String.format(Locale.ROOT, "₹%.2f", exp.amount),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            IconButton(
                                onClick = { persist(items.filterNot { it.id == exp.id }) },
                                modifier = Modifier.size(40.dp).semantics { contentDescription = "Remove expense" },
                            ) {
                                Canvas(Modifier.size(16.dp)) {
                                    val sw = size.width * 0.12f
                                    drawLine(colors.error, Offset(size.width * 0.22f, size.height * 0.22f), Offset(size.width * 0.78f, size.height * 0.78f), sw, StrokeCap.Round)
                                    drawLine(colors.error, Offset(size.width * 0.78f, size.height * 0.22f), Offset(size.width * 0.22f, size.height * 0.78f), sw, StrokeCap.Round)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
