package com.pingmee.app.ui.utilities
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import com.pingmee.app.ui.theme.EmptyState

import android.content.Context
import com.pingmee.app.ui.theme.ActionGradient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.ui.theme.CatalogIcon
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.data.Reminder
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Currency
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ExpenseRecord(
    val id: String,
    val amount: Double,
    val note: String,
    val category: String,
    val dateIso: String,
    val sourceReminderId: String? = null,
)

private object ExpenseStore {
    private const val PREF_NAME = "pingmee_p2_utilities"
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "pingmee-expenses-io").apply { isDaemon = true }
    }
    val ioDispatcher = ioExecutor.asCoroutineDispatcher()
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private fun itemsKey(owner: String) = "expenses_${owner.ifBlank { "guest" }}"
    private fun budgetKey(owner: String) = "expense_budget_${owner.ifBlank { "guest" }}"
    private fun currencyKey(owner: String) = "expense_currency_${owner.ifBlank { "guest" }}"
    private fun pendingKey(owner: String) = "expense_sync_pending_${owner.ifBlank { "guest" }}"

    fun enqueue(block: () -> Unit) {
        ioScope.launch { block() }
    }

    @Synchronized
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
                            sourceReminderId = o.optString("sourceReminderId", "").takeIf {
                                it.isNotBlank() && !o.isNull("sourceReminderId")
                            },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveItems(
        context: Context,
        owner: String,
        items: List<ExpenseRecord>,
        protectedIds: Set<String> = emptySet(),
    ) {
        val bounded = boundStoredExpenses(items, MAX_STORED_EXPENSES, protectedIds)
        val arr = JSONArray()
        bounded.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("amount", e.amount)
                    .put("note", e.note)
                    .put("category", e.category)
                    .put("dateIso", e.dateIso)
                    .put("sourceReminderId", e.sourceReminderId),
            )
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(itemsKey(owner), arr.toString())
            .apply()
    }

    @Synchronized
    fun loadBudget(context: Context, owner: String): Double {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(budgetKey(owner), null)?.toDoubleOrNull() ?: 25000.0
    }

    @Synchronized
    fun saveBudget(context: Context, owner: String, budget: Double) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(budgetKey(owner), budget.toString())
            .apply()
    }

    @Synchronized
    fun loadCurrency(context: Context, owner: String): String =
        normalizeExpenseCurrency(
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(currencyKey(owner), "INR"),
        )

    @Synchronized
    fun saveCurrency(context: Context, owner: String, currencyCode: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(currencyKey(owner), normalizeExpenseCurrency(currencyCode))
            .apply()
    }

    @Synchronized
    fun loadPending(context: Context, owner: String): PendingExpenseSync {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(pendingKey(owner), null) ?: return PendingExpenseSync()
        return runCatching {
            val obj = JSONObject(raw)
            val upserts = buildMap<String, String> {
                obj.optJSONObject("upserts")?.let { map ->
                    map.keys().forEach { key ->
                        val value = map.optString(key)
                        if (key.isNotBlank() && value.isNotBlank()) put(key, value)
                    }
                }
            }
            val deletes = buildMap<String, String> {
                obj.optJSONObject("deletes")?.let { map ->
                    map.keys().forEach { key ->
                        val value = map.optString(key)
                        if (key.isNotBlank() && value.isNotBlank()) put(key, value)
                    }
                }
            }
            val prefsMutationId = obj.optString("prefsMutationId", "").takeIf {
                it.isNotBlank() && !obj.isNull("prefsMutationId")
            } ?: if (obj.optBoolean("prefsDirty", false)) UUID.randomUUID().toString() else null
            PendingExpenseSync(
                upserts = upserts,
                deletes = deletes,
                prefsMutationId = prefsMutationId,
            )
        }.getOrDefault(PendingExpenseSync())
    }

    @Synchronized
    fun savePending(context: Context, owner: String, pending: PendingExpenseSync) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (pending.isEmpty) {
            prefs.edit().remove(pendingKey(owner)).apply()
            return
        }
        val upsertsObj = JSONObject()
        pending.upserts.forEach { (k, v) -> upsertsObj.put(k, v) }
        val deletesObj = JSONObject()
        pending.deletes.forEach { (k, v) -> deletesObj.put(k, v) }
        val payload = JSONObject()
            .put("upserts", upsertsObj)
            .put("deletes", deletesObj)
            .put("prefsMutationId", pending.prefsMutationId)
        prefs.edit().putString(pendingKey(owner), payload.toString()).apply()
    }
}

private data class ExpenseStoreSnapshot(
    val currency: String,
    val budget: Double,
    val items: List<ExpenseRecord>,
    val pending: PendingExpenseSync,
)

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
    reminders: List<Reminder> = emptyList(),
    modifier: Modifier = Modifier,
    expenseCloud: ExpenseCloudGateway? = null,
) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val decimalSeparator = remember(locale) { DecimalFormatSymbols.getInstance(locale).decimalSeparator }
    val countFormatter = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    var currencyCode by remember(owner) { mutableStateOf("INR") }
    var showCurrencyPicker by rememberSaveable(owner) { mutableStateOf(false) }
    val currencyFormatter = remember(locale, currencyCode) {
        NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance(currencyCode)
            minimumFractionDigits = 0
            maximumFractionDigits = 2
        }
    }
    val currencySymbol = remember(locale, currencyCode) { Currency.getInstance(currencyCode).getSymbol(locale) }
    val monthFormatter = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale).withDecimalStyle(DecimalStyle.of(locale)) }
    val dateFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale)) }
    var last30DaysMode by rememberSaveable(owner) { mutableStateOf(true) }
    var selectedMonthKey by rememberSaveable(owner) { mutableStateOf(YearMonth.now().toString()) }
    val selectedMonth = remember(selectedMonthKey) {
        runCatching { YearMonth.parse(selectedMonthKey) }.getOrDefault(YearMonth.now())
    }
    var items by remember(owner) { mutableStateOf<List<ExpenseRecord>>(emptyList()) }
    var pendingState by remember(owner) { mutableStateOf(PendingExpenseSync()) }
    var storeLoaded by remember(owner) { mutableStateOf(false) }
    var cloudArchiveItems by remember(owner, expenseCloud) { mutableStateOf<List<ExpenseRecord>>(emptyList()) }
    var loadedCloudMonths by remember(owner, expenseCloud) { mutableStateOf<Set<YearMonth>>(emptySet()) }
    var cloudUnavailable by remember(owner, expenseCloud) { mutableStateOf(false) }
    var loadingOlderMonth by remember(owner, expenseCloud) { mutableStateOf(false) }
    var olderMonthMessageRes by remember(owner, selectedMonthKey) { mutableStateOf<Int?>(null) }
    var syncTrigger by remember(owner, expenseCloud) { mutableIntStateOf(0) }
    fun formatBudgetDraft(value: Double): String =
        java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

    var monthlyBudget by remember(owner) { mutableStateOf(25000.0) }
    var budgetDraft by rememberSaveable(owner) { mutableStateOf(formatBudgetDraft(monthlyBudget)) }
    var editingBudget by rememberSaveable(owner) { mutableStateOf(false) }
    var budgetError by rememberSaveable(owner) { mutableStateOf(false) }
    var showAddForm by rememberSaveable(owner) { mutableStateOf(false) }
    var editingRecordId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var editingRecordDateIso by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var sourceReminderId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var amountText by rememberSaveable(owner) { mutableStateOf("") }
    var noteText by rememberSaveable(owner) { mutableStateOf("") }
    var manualCategory by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var filterCategory by rememberSaveable(owner) { mutableStateOf("All") }
    var confirmDeleteId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var visibleLimit by rememberSaveable(owner, last30DaysMode, selectedMonthKey, filterCategory) {
        mutableIntStateOf(50)
    }

    LaunchedEffect(owner) {
        val loaded = withContext(ExpenseStore.ioDispatcher) {
            ExpenseStoreSnapshot(
                currency = ExpenseStore.loadCurrency(appContext, owner),
                budget = ExpenseStore.loadBudget(appContext, owner),
                items = ExpenseStore.loadItems(appContext, owner),
                pending = ExpenseStore.loadPending(appContext, owner),
            )
        }
        currencyCode = loaded.currency
        monthlyBudget = loaded.budget
        if (!editingBudget && !budgetError) {
            budgetDraft = formatBudgetDraft(loaded.budget)
        }
        items = loaded.items
        pendingState = loaded.pending
        storeLoaded = true
    }

    val allKnownItems = remember(items, cloudArchiveItems) {
        val merged = LinkedHashMap<String, ExpenseRecord>()
        items.forEach { merged[it.id] = it }
        cloudArchiveItems.forEach { if (it.id !in merged) merged[it.id] = it }
        merged.values.sortedWith(
            compareByDescending<ExpenseRecord> { it.dateIso }.thenByDescending { it.id },
        )
    }

    LaunchedEffect(owner, expenseCloud, syncTrigger, storeLoaded) {
        val gateway = expenseCloud ?: return@LaunchedEffect
        if (!storeLoaded || cloudUnavailable) return@LaunchedEffect
        val today = LocalDate.now()
        val pendingSnapshot = pendingState
        val localSnapshot = allKnownItems
        val currencySnapshot = currencyCode
        val budgetSnapshot = monthlyBudget
        val result = syncExpensesWindow(
            gateway = gateway,
            localItems = localSnapshot,
            currencyCode = currencySnapshot,
            monthlyBudget = budgetSnapshot,
            pending = pendingSnapshot,
            fromDateIso = today.minusDays(29).toString(),
            toDateIso = today.toString(),
        )
        if (result.cloudUnavailable) {
            cloudUnavailable = true
            return@LaunchedEffect
        }
        val nextPending = reconcilePendingExpenseSync(
            snapshot = pendingSnapshot,
            current = pendingState,
            remaining = result.remainingPending,
        )
        pendingState = nextPending
        withContext(ExpenseStore.ioDispatcher) {
            ExpenseStore.savePending(appContext, owner, nextPending)
        }
        result.cloudItems?.let { cloudRows ->
            val merged = mergeExpensesFromCloud(items, cloudRows, nextPending, boundToCacheLimit = true)
            items = merged
            withContext(ExpenseStore.ioDispatcher) {
                ExpenseStore.saveItems(appContext, owner, merged, nextPending.upserts.keys)
            }
            if (cloudArchiveItems.isNotEmpty()) {
                cloudArchiveItems = cloudArchiveItems.filterNot { it.id in nextPending.deletes }
            }
        }
        if (!nextPending.prefsDirty) {
            result.adoptedCurrency?.let {
                currencyCode = it
                withContext(ExpenseStore.ioDispatcher) { ExpenseStore.saveCurrency(appContext, owner, it) }
            }
            result.adoptedBudget?.let {
                monthlyBudget = it
                if (!editingBudget && !budgetError) budgetDraft = formatBudgetDraft(it)
                withContext(ExpenseStore.ioDispatcher) { ExpenseStore.saveBudget(appContext, owner, it) }
            }
        }
    }

    fun amountInput(value: Double?) = value?.let {
        NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            maximumFractionDigits = 2
        }.format(it)
    }.orEmpty()

    fun openForm(record: ExpenseRecord? = null, candidate: ExpenseCandidate? = null) {
        editingRecordId = record?.id
        editingRecordDateIso = record?.dateIso
        sourceReminderId = record?.sourceReminderId ?: candidate?.sourceReminderId
        amountText = amountInput(record?.amount ?: candidate?.amount)
        noteText = record?.note ?: candidate?.note.orEmpty()
        manualCategory = record?.category ?: candidate?.category
        showAddForm = true
    }

    val detectedCategory = manualCategory ?: autoDetectCategory(noteText)
    val periodItems = if (last30DaysMode) {
        filterLast30Days(allKnownItems)
    } else {
        allKnownItems.filter { it.dateIso.startsWith(selectedMonthKey) }
    }
    val candidates = remember(reminders, owner, allKnownItems, currencyCode) {
        unloggedExpenseCandidates(reminders, owner, allKnownItems, currencyCode)
    }
    val periodTotal = periodItems.sumOf { it.amount }
    val budgetRatio = if (monthlyBudget > 0) (periodTotal / monthlyBudget).toFloat().coerceIn(0f, 1f) else 0f

    fun persist(next: List<ExpenseRecord>, pending: PendingExpenseSync) {
        val protectedIds = pending.upserts.keys
        val bounded = boundStoredExpenses(next, MAX_STORED_EXPENSES, protectedIds)
        items = bounded
        ExpenseStore.enqueue { ExpenseStore.saveItems(appContext, owner, bounded, protectedIds) }
    }

    fun markPrefsDirtyAndSync() {
        if (expenseCloud == null) return
        val nextPending = queueExpensePrefs(pendingState, UUID.randomUUID().toString())
        pendingState = nextPending
        ExpenseStore.enqueue { ExpenseStore.savePending(appContext, owner, nextPending) }
        syncTrigger++
    }

    fun queueDeleteAndSync(id: String): PendingExpenseSync {
        if (expenseCloud == null) return pendingState
        val nextPending = queueExpenseDelete(pendingState, id, UUID.randomUUID().toString())
        pendingState = nextPending
        ExpenseStore.enqueue { ExpenseStore.savePending(appContext, owner, nextPending) }
        syncTrigger++
        return nextPending
    }

    val colors = MaterialTheme.colorScheme
    val deleteLabel = stringResource(R.string.pm_delete)
    val editLabel = stringResource(R.string.pm_edit)
    val previousMonthLabel = stringResource(R.string.pm_prev_month)
    val nextMonthLabel = stringResource(R.string.pm_next_month)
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
                                stringResource(if (last30DaysMode) R.string.util_last_30_days else R.string.ui_month),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            Surface(
                                onClick = {
                                    editingBudget = !editingBudget
                                    budgetError = false
                                    if (editingBudget) budgetDraft = formatBudgetDraft(monthlyBudget)
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Transparent,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        Modifier
                                            .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            if (editingBudget) stringResource(R.string.done) else stringResource(R.string.ui_budget),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            currencyFormatter.format(periodTotal),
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
                    color = if (periodTotal > monthlyBudget) Color(0xFFFFB4C5) else Color.White,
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
                            onValueChange = {
                                budgetDraft = it.filter { ch -> ch.isDigit() || ch == decimalSeparator || ch == '.' }.take(15)
                                budgetError = false
                            },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            isError = budgetError,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surface,
                                unfocusedContainerColor = colors.surface,
                                errorContainerColor = colors.surface,
                                focusedTextColor = colors.onSurface,
                                unfocusedTextColor = colors.onSurface,
                                errorTextColor = colors.onSurface,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = colors.outlineVariant,
                                errorBorderColor = Color(0xFFFFB4C5),
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text("${stringResource(R.string.ui_budget)} ($currencySymbol)") },
                        )
                        Button(
                            onClick = {
                                val parsed = parseExpenseAmount(budgetDraft, decimalSeparator)
                                if (parsed != null) {
                                    monthlyBudget = parsed
                                    budgetDraft = formatBudgetDraft(parsed)
                                    budgetError = false
                                    ExpenseStore.enqueue { ExpenseStore.saveBudget(appContext, owner, parsed) }
                                    markPrefsDirtyAndSync()
                                    editingBudget = false
                                } else {
                                    budgetError = true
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
                    if (budgetError) {
                        Text(
                            stringResource(R.string.util_amount_error),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFB4C5),
                        )
                    }
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = last30DaysMode,
                onClick = {
                    last30DaysMode = true
                    filterCategory = "All"
                },
                shape = RoundedCornerShape(999.dp),
                label = { Text(stringResource(R.string.util_last_30_days)) },
            )
            FilterChip(
                selected = !last30DaysMode,
                onClick = {
                    last30DaysMode = false
                    filterCategory = "All"
                },
                shape = RoundedCornerShape(999.dp),
                label = { Text(stringResource(R.string.ui_month)) },
            )
            FilterChip(
                selected = false,
                onClick = { showCurrencyPicker = true },
                shape = RoundedCornerShape(999.dp),
                label = { Text("$currencyCode · $currencySymbol") },
            )
        }

        if (showCurrencyPicker) {
            AlertDialog(
                onDismissRequest = { showCurrencyPicker = false },
                title = { Text(stringResource(R.string.util_currency)) },
                text = {
                    FlowRow(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SUPPORTED_EXPENSE_CURRENCIES.forEach { code ->
                            val sym = remember(code, locale) { Currency.getInstance(code).getSymbol(locale) }
                            FilterChip(
                                selected = currencyCode == code,
                                onClick = {
                                    currencyCode = code
                                    ExpenseStore.enqueue { ExpenseStore.saveCurrency(appContext, owner, code) }
                                    markPrefsDirtyAndSync()
                                    showCurrencyPicker = false
                                },
                                label = { Text("$code · $sym") },
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showCurrencyPicker = false }) { Text(stringResource(R.string.pm_cancel)) }
                },
            )
        }

        if (!last30DaysMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        selectedMonthKey = selectedMonth.minusMonths(1).toString()
                        filterCategory = "All"
                    },
                    modifier = Modifier.semantics { contentDescription = previousMonthLabel },
                ) { CatalogIcon(PingMeeIcons.KeyboardArrowLeft, contentDescription = null) }
                Text(
                    selectedMonth.format(monthFormatter),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(
                    onClick = {
                        selectedMonthKey = selectedMonth.plusMonths(1).toString()
                        filterCategory = "All"
                    },
                    modifier = Modifier.semantics { contentDescription = nextMonthLabel },
                ) { CatalogIcon(PingMeeIcons.KeyboardArrowRight, contentDescription = null) }
            }
        }

        if (candidates.isNotEmpty()) {
            Text(
                stringResource(R.string.ui_expenses_from_tasks),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                candidates.forEach { candidate ->
                    Surface(
                        onClick = { openForm(candidate = candidate) },
                        modifier = Modifier.width(176.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer,
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(candidate.note.ifBlank { utilityLabel(candidate.category) }, maxLines = 2)
                            Text(
                                candidate.amount?.let { currencyFormatter.format(it) }
                                    ?: utilityLabel(candidate.category),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }

        PingMeeGradientPillButton(
            text = stringResource(R.string.ui_add_expense),
            onClick = { openForm() },
            leadingContent = { Glyph("Add", modifier = Modifier.size(18.dp), color = Color.White) },
        )

        if (showAddForm) {
            val parsedAmount = parseExpenseAmount(amountText, decimalSeparator)
            val fallbackNote = utilityLabel(detectedCategory)
            AlertDialog(
                onDismissRequest = { showAddForm = false },
                title = { Text(if (editingRecordId == null) stringResource(R.string.ui_add_expense) else editLabel) },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { if (it.length <= 15) amountText = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = { Text("${stringResource(R.string.util_amount)} ($currencySymbol)") },
                        )
                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it.take(100) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(stringResource(R.string.ui_merchant)) },
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            EXPENSE_CATEGORIES.forEach { category ->
                                FilterChip(
                                    selected = detectedCategory == category,
                                    onClick = { manualCategory = category },
                                    label = { Text(utilityLabel(category)) },
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = parsedAmount != null,
                        onClick = {
                            if (!showAddForm || parsedAmount == null) return@TextButton
                            val existingId = editingRecordId
                            val newDate = LocalDate.now()
                            val record = ExpenseRecord(
                                id = existingId ?: UUID.randomUUID().toString(),
                                amount = parsedAmount,
                                note = noteText.trim().ifEmpty { fallbackNote },
                                category = detectedCategory,
                                dateIso = if (existingId != null) (editingRecordDateIso ?: newDate.toString()) else newDate.toString(),
                                sourceReminderId = sourceReminderId,
                            )
                            val next = upsertExpense(items, record)
                            if (next !== items) {
                                if (cloudArchiveItems.any { it.id == record.id }) {
                                    cloudArchiveItems = cloudArchiveItems.map { if (it.id == record.id) record else it }
                                }
                                val nextPending = if (expenseCloud != null) {
                                    queueExpenseUpsert(pendingState, record.id, UUID.randomUUID().toString())
                                } else pendingState
                                pendingState = nextPending
                                val protectedIds = nextPending.upserts.keys
                                val bounded = boundStoredExpenses(next, MAX_STORED_EXPENSES, protectedIds)
                                items = bounded
                                ExpenseStore.enqueue {
                                    ExpenseStore.saveItems(appContext, owner, bounded, protectedIds)
                                    if (expenseCloud != null) ExpenseStore.savePending(appContext, owner, nextPending)
                                }
                                if (expenseCloud != null) syncTrigger++
                                if (existingId == null) selectedMonthKey = YearMonth.from(newDate).toString()
                                filterCategory = "All"
                            }
                            showAddForm = false
                        },
                    ) { Text(stringResource(R.string.pm_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { showAddForm = false }) { Text(stringResource(R.string.pm_cancel)) }
                },
            )
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("All") + EXPENSE_CATEGORIES).forEach { cat ->
                val sum = if (cat == "All") periodTotal else periodItems.filter { it.category == cat }.sumOf { it.amount }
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
        val canLoadOlderFromCloud = expenseCloud != null &&
            !cloudUnavailable &&
            !last30DaysMode &&
            selectedMonth.isBefore(YearMonth.now()) &&
            selectedMonth !in loadedCloudMonths
        if (canLoadOlderFromCloud) {
            val targetMonth = selectedMonth
            OutlinedButton(
                onClick = {
                    val gateway = expenseCloud ?: return@OutlinedButton
                    if (loadingOlderMonth) return@OutlinedButton
                    loadingOlderMonth = true
                    olderMonthMessageRes = null
                    scope.launch {
                        try {
                            val outcome = gateway.read(
                                targetMonth.atDay(1).toString(),
                                targetMonth.atEndOfMonth().toString(),
                                MAX_STORED_EXPENSES,
                            )
                            when (outcome) {
                                ExpenseCloudOutcome.Unavailable -> {
                                    cloudUnavailable = true
                                    if (selectedMonth == targetMonth) olderMonthMessageRes = R.string.util_cloud_unavailable
                                }
                                ExpenseCloudOutcome.Failed -> {
                                    if (selectedMonth == targetMonth) olderMonthMessageRes = R.string.util_cloud_unavailable
                                }
                                is ExpenseCloudOutcome.Ok -> {
                                    val latestPending = pendingState
                                    val cloudRows = outcome.value.items
                                    if (cloudRows.isEmpty()) {
                                        if (selectedMonth == targetMonth) olderMonthMessageRes = R.string.util_cloud_none
                                    } else {
                                        cloudArchiveItems = mergeExpensesFromCloud(
                                            cloudArchiveItems,
                                            cloudRows,
                                            latestPending,
                                            boundToCacheLimit = false,
                                        )
                                    }
                                    loadedCloudMonths = loadedCloudMonths + targetMonth
                                }
                            }
                        } finally {
                            loadingOlderMonth = false
                        }
                    }
                },
                enabled = !loadingOlderMonth,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.util_load_older_cloud))
            }
        }
        olderMonthMessageRes?.let { msgRes ->
            Text(
                stringResource(msgRes),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        val visible = if (filterCategory == "All") periodItems else periodItems.filter { it.category == filterCategory }
        val visibleSlice = visible.take(visibleLimit)
        if (visible.isEmpty()) {
            EmptyState("Expenses", stringResource(R.string.ui_no_expenses))
        } else {
            visibleSlice.forEach { exp ->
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
                                "${utilityLabel(exp.category)} · ${runCatching { LocalDate.parse(exp.dateIso).format(dateFormatter) }.getOrDefault(exp.dateIso)}",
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
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                currencyFormatter.format(exp.amount),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Row {
                                IconButton(
                                    onClick = { openForm(record = exp) },
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = editLabel },
                                ) { CatalogIcon(PingMeeIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = { confirmDeleteId = exp.id },
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = deleteLabel },
                                ) {
                                    Glyph("Delete", Modifier.size(20.dp), colors.error)
                                }
                            }
                        }
                    }
                }
            }
            if (visible.size > visibleSlice.size) {
                val remainingCount = visible.size - visibleSlice.size
                OutlinedButton(
                    onClick = { visibleLimit += 50 },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("${stringResource(R.string.pm_more_options)} (${countFormatter.format(remainingCount)})")
                }
            }
        }

        val pendingDelete = confirmDeleteId?.let { id -> allKnownItems.firstOrNull { it.id == id } }
        if (pendingDelete != null) {
            AlertDialog(
                onDismissRequest = { confirmDeleteId = null },
                title = { Text(deleteLabel) },
                text = { Text("${pendingDelete.note} · ${currencyFormatter.format(pendingDelete.amount)}") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val nextPending = queueDeleteAndSync(pendingDelete.id)
                            persist(items.filterNot { it.id == pendingDelete.id }, nextPending)
                            if (cloudArchiveItems.any { it.id == pendingDelete.id }) {
                                cloudArchiveItems = cloudArchiveItems.filterNot { it.id == pendingDelete.id }
                            }
                            confirmDeleteId = null
                        },
                    ) { Text(deleteLabel, color = colors.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDeleteId = null }) { Text(stringResource(R.string.pm_cancel)) }
                },
            )
        }
    }
}
