package com.pingmee.app.ui.utilities
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import com.pingmee.app.ui.theme.EmptyState

import android.content.Context
import com.pingmee.app.ui.theme.ActionGradient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Currency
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

@Composable
private fun StackedCoinsArt(modifier: Modifier = Modifier.size(72.dp)) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(
            color = Color.White.copy(alpha = 0.18f),
            radius = w * 0.48f,
            center = Offset(w * 0.5f, h * 0.5f),
        )
        for (i in 0..3) {
            val y = h * (0.64f - i * 0.11f)
            drawOval(
                color = colors.primaryContainer,
                topLeft = Offset(w * 0.44f, y),
                size = Size(w * 0.36f, h * 0.14f),
            )
            drawOval(
                color = colors.secondary,
                topLeft = Offset(w * 0.44f, y),
                size = Size(w * 0.36f, h * 0.14f),
                style = Stroke(w * 0.025f),
            )
        }
        drawCircle(
            color = colors.primaryContainer,
            radius = w * 0.22f,
            center = Offset(w * 0.38f, h * 0.62f),
        )
        drawCircle(
            color = Color.White,
            radius = w * 0.14f,
            center = Offset(w * 0.38f, h * 0.62f),
            style = Stroke(w * 0.035f),
        )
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
    val currencySymbol = remember {
        runCatching { Currency.getInstance(Locale.getDefault()).symbol }.getOrDefault("₹")
    }
    val currencyFormatter = remember {
        NumberFormat.getCurrencyInstance(Locale.getDefault()).apply {
            maximumFractionDigits = 0
        }
    }
    var items by remember(owner) { mutableStateOf(ExpenseStore.loadItems(context, owner)) }
    var monthlyBudget by remember(owner) { mutableStateOf(ExpenseStore.loadBudget(context, owner)) }
    var budgetDraft by remember(owner) { mutableStateOf(monthlyBudget.toInt().toString()) }
    var editingBudget by remember { mutableStateOf(false) }
    var showAddForm by remember { mutableStateOf(false) }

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
    val deleteLabel = stringResource(R.string.pm_delete)
    val summaryGradient = ActionGradient
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.ui_expenses),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
            shadowElevation = 3.dp,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(summaryGradient, RoundedCornerShape(24.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.ui_month),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            Surface(
                                onClick = { editingBudget = !editingBudget },
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.heightIn(min = 28.dp),
                            ) {
                                Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        if (editingBudget) stringResource(R.string.done) else stringResource(R.string.ui_budget),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                        Text(
                            currencyFormatter.format(monthTotal),
                            style = MaterialTheme.typography.headlineLarge,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            "${stringResource(R.string.ui_budget)} · ${currencyFormatter.format(monthlyBudget)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                    StackedCoinsArt()
                }
                LinearProgressIndicator(
                    progress = { budgetRatio },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    color = if (monthTotal > monthlyBudget) colors.errorContainer else Color.White,
                    trackColor = Color.White.copy(alpha = 0.24f),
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
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = colors.outlineVariant,
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text("${stringResource(R.string.ui_budget)} ($currencySymbol)") },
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
                        ) { Text(stringResource(R.string.pm_save), fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }

        PingMeeGradientPillButton(
            text = if (showAddForm) stringResource(R.string.pm_cancel) else stringResource(R.string.ui_add_expense),
            onClick = { showAddForm = !showAddForm },
            leadingContent = {
                Glyph("Add", modifier = Modifier.size(18.dp), color = Color.White)
            },
        )

        if (showAddForm) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.ui_add_expense), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                        label = { Text("${stringResource(R.string.util_amount)} ($currencySymbol)") },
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
                        label = { Text(stringResource(R.string.ui_merchant)) },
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
                                label = { Text(utilityLabel(cat)) },
                            )
                        }
                    }
                    val parsedAmount = amountText.toDoubleOrNull()
                    PingMeeGradientPillButton(
                        text = "${stringResource(R.string.pm_save)} (${utilityLabel(detectedCategory)})",
                        enabled = parsedAmount != null && parsedAmount > 0.0,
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
                                showAddForm = false
                            }
                        },
                        leadingContent = {
                            Glyph("Add", modifier = Modifier.size(18.dp), color = Color.White)
                        },
                    )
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
                        label = { Text(if (cat == "All") stringResource(R.string.pm_all) else "${utilityLabel(cat)} · ${currencyFormatter.format(sum)}") },
                    )
                }
            }
        }

        Text(stringResource(R.string.ui_recent), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val visible = if (filterCategory == "All") monthItems else monthItems.filter { it.category == filterCategory }
        if (visible.isEmpty()) {
            EmptyState("Expenses", stringResource(R.string.ui_no_expenses))
        } else {
            visible.forEach { exp ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            color = colors.primaryContainer,
                            contentColor = colors.secondary,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Glyph(exp.category, modifier = Modifier.size(22.dp), color = colors.secondary)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(exp.note, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${utilityLabel(exp.category)} · ${exp.dateIso}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(28.dp)
                                .background(colors.outlineVariant),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                currencyFormatter.format(exp.amount),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            IconButton(
                                onClick = { persist(items.filterNot { it.id == exp.id }) },
                                modifier = Modifier.size(48.dp).semantics { contentDescription = deleteLabel },
                            ) {
                                Canvas(Modifier.size(14.dp)) {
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
