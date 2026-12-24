package com.pingmee.app.ui.utilities
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import com.pingmee.app.ui.theme.EmptyState

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.graphics.Color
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
import com.pingmee.app.ui.theme.CatalogIcon
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.data.Reminder
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Currency
import java.util.UUID

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob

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
    val currencyCode: String = "INR",
)

private object ExpenseStore {
    private const val PREF_NAME = "pingmee_p2_utilities"
    val ioDispatcher = UtilitiesIo.dispatcher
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
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(itemsKey(owner), null) ?: return emptyList()
        val legacyCurrency = loadCurrency(context, owner)
        return runCatching {
            val arr = JSONArray(raw)
            var upgraded = false
            val records = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val storedCurrency = o.optString("currencyCode", "")
                    val currency = normalizeExpenseCurrency(storedCurrency.ifBlank { legacyCurrency })
                    if (storedCurrency != currency) {
                        o.put("currencyCode", currency)
                        upgraded = true
                    }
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
                            currencyCode = currency,
                        ),
                    )
                }
            }
            // Legacy row currency was never stored. Freeze the persisted owner preference
            // at first upgrade, so subsequent default changes cannot relabel old entries.
            if (upgraded) prefs.edit().putString(itemsKey(owner), arr.toString()).apply()
            records
        }.getOrThrow()
    }

    private fun encodeItems(owner: String, items: List<ExpenseRecord>, protectedIds: Set<String>): String {
        val bounded = boundStoredExpenses(items, if (owner.isBlank() || owner == "guest") items.size else MAX_STORED_EXPENSES, protectedIds)
        val arr = JSONArray()
        bounded.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("amount", e.amount)
                    .put("note", e.note)
                    .put("category", e.category)
                    .put("dateIso", e.dateIso)
                    .put("sourceReminderId", e.sourceReminderId)
                    .put("currencyCode", normalizeExpenseCurrency(e.currencyCode)),
            )
        }
        return arr.toString()
    }

    @Synchronized
    fun saveItems(context: Context, owner: String, items: List<ExpenseRecord>, protectedIds: Set<String> = emptySet()) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(itemsKey(owner), encodeItems(owner, items, protectedIds)).apply()
    }

    @Synchronized
    fun saveSnapshot(
        context: Context,
        owner: String,
        items: List<ExpenseRecord>,
        pending: PendingExpenseSync,
        currency: String? = null,
        budget: Double? = null,
    ) {
        val editor = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(itemsKey(owner), encodeItems(owner, items, pending.upserts.keys))
        writePending(editor, owner, pending)
        currency?.let { editor.putString(currencyKey(owner), normalizeExpenseCurrency(it)) }
        budget?.let { editor.putString(budgetKey(owner), it.toString()) }
        editor.apply()
    }

    @Synchronized
    fun loadBudget(context: Context, owner: String): Double {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(budgetKey(owner), null)?.toDoubleOrNull()?.let(::normalizeExpenseAmount) ?: 25000.0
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
        }.getOrThrow()
    }

    @Synchronized
    fun savePending(context: Context, owner: String, pending: PendingExpenseSync) {
        val editor = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
        writePending(editor, owner, pending)
        editor.apply()
    }

    private fun writePending(editor: android.content.SharedPreferences.Editor, owner: String, pending: PendingExpenseSync) {
        if (pending.isEmpty) {
            editor.remove(pendingKey(owner))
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
        editor.putString(pendingKey(owner), payload.toString())
    }
}

private data class ExpenseStoreSnapshot(
    val currency: String,
    val budget: Double,
    val items: List<ExpenseRecord>,
    val pending: PendingExpenseSync,
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    var storeLoadFailed by remember(owner) { mutableStateOf(false) }
    var loadTrigger by remember(owner) { mutableIntStateOf(0) }
    var cloudArchiveItems by remember(owner, expenseCloud) { mutableStateOf<List<ExpenseRecord>>(emptyList()) }
    var loadedCloudMonths by remember(owner, expenseCloud) { mutableStateOf<Set<YearMonth>>(emptySet()) }
    var cloudUnavailable by remember(owner, expenseCloud) { mutableStateOf(false) }
    var syncing by remember(owner, expenseCloud) { mutableStateOf(false) }
    val signedInOwner = owner.isNotBlank() && owner != "guest"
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
    var formCurrency by rememberSaveable(owner) { mutableStateOf("INR") }
    var formDatePicker by rememberSaveable(owner) { mutableStateOf(false) }
    var sourceReminderId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var amountText by rememberSaveable(owner) { mutableStateOf("") }
    var noteText by rememberSaveable(owner) { mutableStateOf("") }
    var manualCategory by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var filterCategory by rememberSaveable(owner) { mutableStateOf("All") }
    var confirmDeleteId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var visibleLimit by rememberSaveable(owner, last30DaysMode, selectedMonthKey, filterCategory) {
        mutableIntStateOf(50)
    }

    LaunchedEffect(owner, loadTrigger) {
        storeLoadFailed = false
        val loaded = try {
            withContext(ExpenseStore.ioDispatcher) {
                ExpenseStoreSnapshot(
                    currency = ExpenseStore.loadCurrency(appContext, owner),
                    budget = ExpenseStore.loadBudget(appContext, owner),
                    items = ExpenseStore.loadItems(appContext, owner),
                    pending = ExpenseStore.loadPending(appContext, owner),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Never overwrite unreadable storage with an empty default.
            storeLoadFailed = true
            return@LaunchedEffect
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
        syncing = true
        try {
            val result = syncExpensesWindow(
                gateway = gateway,
                localItems = localSnapshot,
                currencyCode = currencySnapshot,
                monthlyBudget = budgetSnapshot,
                pending = pendingSnapshot,
                fromDateIso = expenseSyncWindowStart(today).toString(),
                toDateIso = today.toString(),
            )
            cloudUnavailable = result.cloudUnavailable || result.cloudItems == null
            val nextPending = reconcilePendingExpenseSync(
                snapshot = pendingSnapshot,
                current = pendingState,
                remaining = result.remainingPending,
            )
            pendingState = nextPending
            result.cloudItems?.let { cloudRows ->
                items = mergeExpensesFromCloud(items, cloudRows, nextPending, boundToCacheLimit = true)
                val refreshed = items.associateBy { it.id }
                cloudArchiveItems = cloudArchiveItems.filterNot { it.id in nextPending.deletes }
                    .map { refreshed[it.id] ?: it }
            }
            if (!nextPending.prefsDirty) {
                result.adoptedCurrency?.let { currencyCode = it }
                result.adoptedBudget?.let {
                    monthlyBudget = it
                    if (!editingBudget && !budgetError) budgetDraft = formatBudgetDraft(it)
                }
            }
            val savedItems = items
            val savedCurrency = currencyCode
            val savedBudget = monthlyBudget
            ExpenseStore.enqueue {
                ExpenseStore.saveSnapshot(appContext, owner, savedItems, nextPending, savedCurrency, savedBudget)
            }
        } finally {
            syncing = false
        }
    }

    fun amountInput(value: Double?) = value?.let {
        NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            maximumFractionDigits = 2
        }.format(it)
    }.orEmpty()

    fun openForm(record: ExpenseRecord? = null, candidate: ExpenseCandidate? = null) {
        if (!storeLoaded) return
        editingRecordId = record?.id
        editingRecordDateIso = record?.dateIso ?: LocalDate.now().toString()
        formCurrency = normalizeExpenseCurrency(record?.currencyCode ?: candidate?.currencyCode ?: currencyCode)
        formDatePicker = false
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
    val currencyTotals = remember(periodItems) { expenseTotalsByCurrency(periodItems) }
    val periodTotal = currencyTotals[currencyCode] ?: BigDecimal.ZERO
    val budgetDecimal = BigDecimal.valueOf(monthlyBudget)
    val remainingBudget = budgetDecimal.subtract(periodTotal)
    val overBudget = remainingBudget.signum() < 0
    val budgetRatio = if (monthlyBudget > 0) (periodTotal.toDouble() / monthlyBudget).toFloat().coerceIn(0f, 1f) else 0f

    fun persist(next: List<ExpenseRecord>, pending: PendingExpenseSync) {
        val protectedIds = pending.upserts.keys
        val bounded = boundStoredExpenses(next, if (signedInOwner) MAX_STORED_EXPENSES else next.size, protectedIds)
        items = bounded
        ExpenseStore.enqueue { ExpenseStore.saveSnapshot(appContext, owner, bounded, pending) }
    }

    fun requestSync() {
        cloudUnavailable = false
        syncTrigger++
    }

    fun markPrefsDirtyAndSync() {
        val nextPending = if (signedInOwner) queueExpensePrefs(pendingState, UUID.randomUUID().toString()) else pendingState
        pendingState = nextPending
        val currentItems = items
        val currentCurrency = currencyCode
        val currentBudget = monthlyBudget
        ExpenseStore.enqueue { ExpenseStore.saveSnapshot(appContext, owner, currentItems, nextPending, currentCurrency, currentBudget) }
        if (signedInOwner) requestSync()
    }

    fun queueDeleteAndSync(id: String): PendingExpenseSync {
        if (!signedInOwner) return pendingState
        val nextPending = queueExpenseDelete(pendingState, id, UUID.randomUUID().toString())
        pendingState = nextPending
        return nextPending
    }

    val colors = MaterialTheme.colorScheme
    val deleteLabel = stringResource(R.string.pm_delete)
    val editLabel = stringResource(R.string.pm_edit)
    val previousMonthLabel = stringResource(R.string.pm_prev_month)
    val nextMonthLabel = stringResource(R.string.pm_next_month)
    if (showCurrencyPicker && storeLoaded) {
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
                            modifier = Modifier.heightIn(min = 48.dp),
                            selected = currencyCode == code,
                            onClick = {
                                currencyCode = code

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

    if (showAddForm && storeLoaded && formDatePicker) {
        val today = LocalDate.now()
        val initialDate = runCatching { LocalDate.parse(editingRecordDateIso) }.getOrDefault(today).coerceAtMost(today)
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = remember(today) {
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                        !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(today)
                    override fun isSelectableYear(year: Int): Boolean = year <= today.year
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = { formDatePicker = false },
            confirmButton = {
                TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                    picker.selectedDateMillis?.let {
                        editingRecordDateIso = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()
                    }
                    formDatePicker = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { formDatePicker = false }) { Text(stringResource(R.string.pm_cancel)) }
            },
        ) { DatePicker(state = picker) }
    }
    if (showAddForm && storeLoaded && !formDatePicker) {
        val parsedAmount = parseExpenseAmount(amountText, decimalSeparator)
        val entryDate = runCatching { LocalDate.parse(editingRecordDateIso) }.getOrNull()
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
                        isError = amountText.isNotBlank() && parsedAmount == null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = { Text("${stringResource(R.string.util_amount)} ($formCurrency)") },
                    )
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it.take(100) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.ui_merchant)) },
                    )
                    OutlinedButton(
                        onClick = { formDatePicker = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("${stringResource(R.string.fam_date)} · ${entryDate?.format(dateFormatter).orEmpty()}")
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        EXPENSE_CATEGORIES.forEach { category ->
                            FilterChip(
                                modifier = Modifier.heightIn(min = 48.dp),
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
                    enabled = parsedAmount != null && entryDate != null && !entryDate.isAfter(LocalDate.now()),
                    onClick = {
                        if (!storeLoaded || !showAddForm || parsedAmount == null || entryDate == null) return@TextButton
                        val existingId = editingRecordId
                        val newDate = entryDate
                        val record = ExpenseRecord(
                            id = existingId ?: UUID.randomUUID().toString(),
                            amount = parsedAmount,
                            note = noteText.trim().ifEmpty { fallbackNote },
                            category = detectedCategory,
                            dateIso = newDate.toString(),
                            sourceReminderId = sourceReminderId,
                            currencyCode = formCurrency,
                        )
                        if (record.sourceReminderId != null && allKnownItems.any {
                                it.id != record.id && it.sourceReminderId == record.sourceReminderId
                            }) {
                            showAddForm = false
                            return@TextButton
                        }
                        val next = upsertExpense(items, record)
                        if (next !== items) {
                            if (cloudArchiveItems.any { it.id == record.id }) {
                                cloudArchiveItems = cloudArchiveItems.map { if (it.id == record.id) record else it }
                            }
                            val nextPending = if (signedInOwner) {
                                queueExpenseUpsert(pendingState, record.id, UUID.randomUUID().toString())
                            } else pendingState
                            pendingState = nextPending
                            persist(next, nextPending)
                            if (signedInOwner) requestSync()
                            selectedMonthKey = YearMonth.from(newDate).toString()
                            if (newDate.isBefore(LocalDate.now().minusDays(29))) last30DaysMode = false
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

    val pendingDelete = confirmDeleteId?.let { id -> allKnownItems.firstOrNull { it.id == id } }
    if (pendingDelete != null && storeLoaded) {
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = { Text(deleteLabel) },
            text = { Text("${pendingDelete.note} · ${formatExpenseCurrency(pendingDelete.amount, pendingDelete.currencyCode, locale)}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val nextPending = queueDeleteAndSync(pendingDelete.id)
                        persist(items.filterNot { it.id == pendingDelete.id }, nextPending)
                        if (signedInOwner) requestSync()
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
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
      item(key = "expense_header") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                stringResource(if (last30DaysMode) R.string.util_last_30_days else R.string.ui_month),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurfaceVariant,
                            )
                            Surface(
                                enabled = storeLoaded,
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
                                            .background(colors.primaryContainer, RoundedCornerShape(999.dp))
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            if (editingBudget) stringResource(R.string.done) else stringResource(R.string.ui_budget),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurface,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            stringResource(if (overBudget) R.string.util_expense_over_budget else R.string.util_expense_remaining),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (overBudget) colors.error else colors.onSurfaceVariant,
                        )
                        Text(
                            formatExpenseCurrency(remainingBudget.abs(), currencyCode, locale),
                            style = MaterialTheme.typography.headlineLarge,

                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Text(
                            "${stringResource(R.string.util_expense_spent)} · ${formatExpenseCurrency(periodTotal, currencyCode, locale)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                        )
                        Text(
                            "${stringResource(R.string.ui_budget)} · ${currencyFormatter.format(monthlyBudget)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }

                }
                LinearProgressIndicator(
                    progress = { budgetRatio },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    color = if (overBudget) colors.error else colors.primary,
                    trackColor = colors.surfaceVariant,
                )
                currencyTotals.filterKeys { it != currencyCode }.forEach { (code, total) ->
                    Text(
                        "${stringResource(R.string.util_expense_spent)} · $code · ${formatExpenseCurrency(total, code, locale)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (editingBudget && storeLoaded) {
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
                                focusedBorderColor = colors.primary,
                                unfocusedBorderColor = colors.outlineVariant,
                                errorBorderColor = colors.error,
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text("${stringResource(R.string.ui_budget)} ($currencySymbol)") },
                        )
                        Button(
                            enabled = storeLoaded,
                            onClick = {
                                val parsed = parseExpenseAmount(budgetDraft, decimalSeparator)
                                if (parsed != null) {
                                    monthlyBudget = parsed
                                    budgetDraft = formatBudgetDraft(parsed)
                                    budgetError = false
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
                            color = colors.error,
                        )
                    }
                }
            }
        }

        if ((!storeLoaded && !storeLoadFailed) || syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (storeLoadFailed) {
            Text(stringResource(R.string.util_error), color = colors.error)
            OutlinedButton(onClick = { loadTrigger++ }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.voice_retry))
            }
        }
        if (signedInOwner && (cloudUnavailable || !pendingState.isEmpty || expenseCloud == null)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(if (cloudUnavailable || expenseCloud == null) R.string.util_cloud_unavailable else R.string.util_pending),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                if (expenseCloud != null && !syncing) TextButton(
                    onClick = { requestSync() },
                    enabled = storeLoaded,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.util_expense_retry_sync)) }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                modifier = Modifier.heightIn(min = 48.dp),
                selected = last30DaysMode,
                onClick = {
                    last30DaysMode = true
                    filterCategory = "All"
                },
                shape = RoundedCornerShape(999.dp),
                label = { Text(stringResource(R.string.util_last_30_days)) },
            )
            FilterChip(
                modifier = Modifier.heightIn(min = 48.dp),
                selected = !last30DaysMode,
                onClick = {
                    last30DaysMode = false
                    filterCategory = "All"
                },
                shape = RoundedCornerShape(999.dp),
                label = { Text(stringResource(R.string.ui_month)) },
            )
            FilterChip(
                modifier = Modifier.heightIn(min = 48.dp),
                selected = false,
                onClick = { showCurrencyPicker = true },
                enabled = storeLoaded,
                shape = RoundedCornerShape(999.dp),
                label = { Text("$currencyCode · $currencySymbol") },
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

        if (storeLoaded && candidates.isNotEmpty()) {
            Text(
                stringResource(R.string.ui_expenses_from_tasks),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(candidates, key = { it.sourceReminderId }) { candidate ->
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
                                candidate.amount?.let { formatExpenseCurrency(it, candidate.currencyCode, locale) }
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
            enabled = storeLoaded,
            leadingContent = { Glyph("Add", modifier = Modifier.size(18.dp), color = Color.White) },
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("All") + EXPENSE_CATEGORIES).forEach { cat ->
                val categoryRows = if (cat == "All") periodItems else periodItems.filter { it.category == cat }
                if (cat == "All" || categoryRows.isNotEmpty()) {
                    FilterChip(
                        modifier = Modifier.heightIn(min = 48.dp),
                        selected = filterCategory == cat,
                        onClick = { filterCategory = cat },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primary,
                            selectedLabelColor = colors.onPrimary,
                            containerColor = colors.surface,
                            labelColor = colors.onSurfaceVariant,
                        ),
                        label = { Text(if (cat == "All") stringResource(R.string.pm_all) else utilityLabel(cat)) },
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
                                    if (selectedMonthKey == targetMonth.toString()) olderMonthMessageRes = R.string.util_cloud_unavailable
                                }
                                ExpenseCloudOutcome.Failed -> {
                                    if (selectedMonthKey == targetMonth.toString()) olderMonthMessageRes = R.string.util_cloud_unavailable
                                }
                                is ExpenseCloudOutcome.Ok -> {
                                    val latestPending = pendingState
                                    val cloudRows = outcome.value.items
                                    if (cloudRows.isEmpty()) {
                                        if (selectedMonthKey == targetMonth.toString()) olderMonthMessageRes = R.string.util_cloud_none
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
                enabled = storeLoaded && !loadingOlderMonth,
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
      }
      }
        val visible = if (filterCategory == "All") periodItems else periodItems.filter { it.category == filterCategory }
        val visibleSlice = visible.take(visibleLimit)
        if (storeLoaded && visible.isEmpty()) item(key = "expense_empty") {
            EmptyState("Expenses", stringResource(R.string.ui_no_expenses))
        }
        items(visibleSlice, key = { it.id }) { exp ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),

                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                      Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            color = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Glyph(exp.category, modifier = Modifier.size(22.dp), color = colors.onPrimaryContainer)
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
                      }
                      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                formatExpenseCurrency(exp.amount, exp.currencyCode, locale),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            if (exp.id in pendingState.upserts) Text(
                                stringResource(R.string.util_pending),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Row {
                                IconButton(
                                    onClick = { openForm(record = exp) },
                                    enabled = storeLoaded,
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = editLabel },
                                ) { CatalogIcon(PingMeeIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = { confirmDeleteId = exp.id },
                                    enabled = storeLoaded,
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = deleteLabel },
                                ) {
                                    Glyph("Delete", Modifier.size(20.dp), colors.error)
                                }
                        }
                      }
                    }
                }
            }
            if (visible.size > visibleSlice.size) item(key = "expense_more") {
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
}
