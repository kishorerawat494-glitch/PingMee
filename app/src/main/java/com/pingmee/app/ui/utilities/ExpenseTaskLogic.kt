package com.pingmee.app.ui.utilities

import com.pingmee.app.data.Reminder
import com.pingmee.app.data.SupabaseHttpException
import com.pingmee.app.data.SupabaseRpc
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Currency
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

internal const val MAX_STORED_EXPENSES = 500
internal val SUPPORTED_EXPENSE_CURRENCIES = listOf(
    "INR", "USD", "EUR", "GBP", "AED", "SAR", "JPY", "AUD", "CAD", "SGD",
)

internal fun normalizeExpenseCurrency(code: String?): String {
    val normalized = code?.trim()?.uppercase(Locale.ROOT)
    return if (normalized in SUPPORTED_EXPENSE_CURRENCIES) requireNotNull(normalized) else "INR"
}

internal fun boundStoredExpenses(
    items: List<ExpenseRecord>,
    max: Int = MAX_STORED_EXPENSES,
    protectedIds: Set<String> = emptySet(),
): List<ExpenseRecord> {
    val cap = max.coerceAtLeast(0)
    val sorted = items.sortedWith(
        compareByDescending<ExpenseRecord> { it.dateIso }.thenByDescending { it.id },
    )
    if (sorted.size <= cap || protectedIds.isEmpty()) return sorted.take(cap)
    // Keep dirty/pending local upserts exempt from cache eviction until cloud acknowledges them.
    val protected = sorted.filter { it.id in protectedIds }
    val rest = sorted.filterNot { it.id in protectedIds }
    val keptIds = (protected + rest.take((cap - protected.size).coerceAtLeast(0)))
        .mapTo(HashSet()) { it.id }
    return sorted.filter { it.id in keptIds }
}

internal fun filterLast30Days(
    items: List<ExpenseRecord>,
    today: LocalDate = LocalDate.now(),
): List<ExpenseRecord> {
    val start = today.minusDays(29)
    return items.filter { record ->
        val date = runCatching { LocalDate.parse(record.dateIso) }.getOrNull() ?: return@filter false
        !date.isBefore(start) && !date.isAfter(today)
    }
}

internal fun formatExpenseCurrency(amount: Number, currencyCode: String, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance(normalizeExpenseCurrency(currencyCode))
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }.format(amount)

internal fun expenseTotalsByCurrency(items: List<ExpenseRecord>): Map<String, BigDecimal> =
    items.filter { normalizeExpenseAmount(it.amount) != null }
        .groupBy { normalizeExpenseCurrency(it.currencyCode) }
        .mapValues { (_, rows) ->
            rows.fold(BigDecimal.ZERO) { sum, row ->
                sum.add(BigDecimal.valueOf(requireNotNull(normalizeExpenseAmount(row.amount))))
            }
        }

internal fun expenseSyncWindowStart(today: LocalDate): LocalDate =
    minOf(today.minusDays(30), today.withDayOfMonth(1))

internal data class ExpenseCandidate(
    val sourceReminderId: String,
    val amount: Double?,
    val note: String,
    val category: String,
    val currencyCode: String,
)

internal val EXPENSE_CATEGORIES = listOf(
    "Food", "Groceries", "Transport", "Bills", "Health", "Shopping", "Family", "Other",
)

private val taskExpenseCategories = setOf("Bills", "Shopping", "Groceries", "Family")
private const val groupedAmount = "(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,2}(?:,[0-9]{2})+,[0-9]{3})"
private const val decimalAmount = "(?:$groupedAmount|[0-9]+)(?:\\.[0-9]{1,2})?"
private const val end = "(?![0-9]|[,.][0-9]|[:/-])"
private val baseCurrencyTokens = listOf("₹", "INR", "Rs.?")
private val extraCurrencySymbols = mapOf(
    "USD" to listOf("$", "US$"),
    "EUR" to listOf("€"),
    "GBP" to listOf("£"),
    "AED" to listOf("د.إ"),
    "SAR" to listOf("ر.س"),
    "JPY" to listOf("¥", "￥"),
    "AUD" to listOf("A$", "$"),
    "CAD" to listOf("C$", "$"),
    "SGD" to listOf("S$", "$"),
)
private val currencyRegexCache = ConcurrentHashMap<String, Regex>()
private fun currencyAmountRegex(currencyCode: String): Regex {
    val code = normalizeExpenseCurrency(currencyCode)
    return currencyRegexCache.getOrPut(code) {
        val extras = buildSet {
            add(code)
            extraCurrencySymbols[code]?.let(::addAll)
            runCatching { Currency.getInstance(code).getSymbol(Locale.US) }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::add)
            runCatching { Currency.getInstance(code).getSymbol(Locale.ROOT) }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::add)
        }.map { Regex.escape(it) }
        val tokens = ((if (code == "INR") baseCurrencyTokens else emptyList()) + extras).distinct().joinToString("|")
        Regex("(?<![\\p{L}\\p{N}-])(?:$tokens)\\s*($decimalAmount)$end", RegexOption.IGNORE_CASE)
    }
}
private val nonMonetaryUnit = "(?!\\s*(?:(?:pages?|steps?|words?|chars?|characters?|items?|units?|km|m|cm|mm|mi|miles?|ft|kg|g|mg|lb|lbs|oz|ml|l|liters?|litres?|cal|calories?|kcal|hours?|hrs?|mins?|minutes?|secs?|seconds?|days?|weeks?|months?|years?|people|persons?|users?|members?|pts?|points?|reps?|sets?|laps?|mah|gb|mb|kb|tb|hz|ghz|mhz|px|dpi)\\b|%))"
private val bareAmount = Regex(
    "(?<![\\p{L}\\p{N},.\\-/:])($groupedAmount(?:\\.[0-9]{1,2})?)$end$nonMonetaryUnit",
    RegexOption.IGNORE_CASE,
)
private val contextualAmount = Regex(
    "(?<![\\p{L}])(?:pay|spend|cost|paid|price|amount|total)\\s*[:=]?\\s*($decimalAmount)$end",
    RegexOption.IGNORE_CASE,
)

internal fun autoDetectCategory(note: String): String {
    val lower = note.lowercase(Locale.ROOT)
    return when {
        listOf("swiggy", "zomato", "coffee", "tea", "lunch", "dinner", "restaurant", "cafe", "pizza").any { it in lower } -> "Food"
        listOf("milk", "blinkit", "zepto", "bigbasket", "grocery", "groceries", "veggies", "fruit", "mart").any { it in lower } -> "Groceries"
        listOf("uber", "ola", "metro", "petrol", "fuel", "auto", "cab", "bus", "train").any { it in lower } -> "Transport"
        listOf("electricity", "wifi", "internet", "recharge", "rent", "water", "gas", "bill").any { it in lower } -> "Bills"
        listOf("medicine", "pharmacy", "doctor", "clinic", "hospital", "lab", "health").any { it in lower } -> "Health"
        listOf("amazon", "flipkart", "myntra", "clothes", "shoes", "shop").any { it in lower } -> "Shopping"
        listOf("school", "fees", "gift", "parents", "family", "kids").any { it in lower } -> "Family"
        else -> "Other"
    }
}

internal fun extractExpenseCandidate(
    reminder: Reminder,
    currencyCode: String = "INR",
): ExpenseCandidate? {
    if (reminder.isOccasion() || reminder.id.isBlank()) return null
    val explicitCategory = EXPENSE_CATEGORIES.firstOrNull { it.equals(reminder.category, ignoreCase = true) }
    val expenseText = "${reminder.title}\n${reminder.notes}".normalizeExpenseDigits()
    val defaultCurrency = normalizeExpenseCurrency(currencyCode)
    fun validAmount(match: MatchResult): Double? =
        match.groupValues[1].replace(",", "").toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0.0 && it <= 999_999_999.99 }
    // Explicit currency always wins over a default currency preference.
    val explicit = (listOf(defaultCurrency) + SUPPORTED_EXPENSE_CURRENCIES).distinct()
        .asSequence()
        .mapNotNull { code ->
            currencyAmountRegex(code).findAll(expenseText).mapNotNull(::validAmount)
                .firstOrNull()?.let { amount -> code to amount }
        }.firstOrNull()
    val amount = explicit?.second ?: sequenceOf(bareAmount, contextualAmount)
        .flatMap { it.findAll(expenseText) }.mapNotNull(::validAmount).firstOrNull()
    if (explicitCategory !in taskExpenseCategories && amount == null) return null
    return ExpenseCandidate(
        sourceReminderId = reminder.id,
        amount = amount,
        note = reminder.title.trim().ifEmpty { reminder.notes.trim() }.take(100),
        category = explicitCategory ?: autoDetectCategory(expenseText),
        currencyCode = explicit?.first ?: defaultCurrency,
    )
}

internal fun unloggedExpenseCandidates(
    reminders: List<Reminder>,
    owner: String,
    items: List<ExpenseRecord>,
    currencyCode: String = "INR",
): List<ExpenseCandidate> {
    val loggedSources = items.mapNotNullTo(mutableSetOf()) { it.sourceReminderId }
    return reminders.asSequence()
        .filter { it.owner == owner && it.id !in loggedSources }
        .distinctBy { it.id }
        .mapNotNull { extractExpenseCandidate(it, currencyCode) }
        .toList()
}

internal fun upsertExpense(items: List<ExpenseRecord>, record: ExpenseRecord): List<ExpenseRecord> {
    if (record.sourceReminderId != null && items.any {
        it.id != record.id && it.sourceReminderId == record.sourceReminderId
    }) return items
    if (items.none { it.id == record.id }) return listOf(record) + items
    return items.map { if (it.id == record.id) record else it }
}

internal const val MIN_EXPENSE_AMOUNT = 0.01
internal const val MAX_EXPENSE_AMOUNT = 999_999_999_999.99

internal fun normalizeExpenseAmount(value: Double?): Double? {
    if (value == null || !value.isFinite()) return null
    val rounded = java.math.BigDecimal.valueOf(value)
        .setScale(2, java.math.RoundingMode.HALF_UP)
        .toDouble()
    return rounded.takeIf { it.isFinite() && it >= MIN_EXPENSE_AMOUNT && it <= MAX_EXPENSE_AMOUNT }
}

internal fun parseExpenseAmount(raw: String, decimalSeparator: Char): Double? {
    val normalized = raw.trim().normalizeExpenseDigits().replace(decimalSeparator, '.')
    if (!Regex("[0-9]{1,12}(?:\\.[0-9]{0,2})?|\\.[0-9]{1,2}").matches(normalized)) return null
    return normalizeExpenseAmount(normalized.toDoubleOrNull())
}

private fun String.normalizeExpenseDigits(): String = map { ch ->
    ch.digitToIntOrNull()?.let { ('0'.code + it).toChar() } ?: ch
}.joinToString("")

sealed interface ExpenseCloudOutcome<out T> {
    data class Ok<T>(val value: T) : ExpenseCloudOutcome<T>
    data object Unavailable : ExpenseCloudOutcome<Nothing>
    data object Failed : ExpenseCloudOutcome<Nothing>
}

interface ExpenseCloudGateway {
    suspend fun read(
        fromDateIso: String,
        toDateIso: String,
        limit: Int = MAX_STORED_EXPENSES,
    ): ExpenseCloudOutcome<SupabaseRpc.ExpenseCloudSnapshot>

    suspend fun upsert(record: ExpenseRecord, currencyCode: String, mutationId: String): ExpenseCloudOutcome<Unit>
    suspend fun delete(id: String, mutationId: String): ExpenseCloudOutcome<Unit>
    suspend fun savePrefs(currencyCode: String, monthlyBudget: Double): ExpenseCloudOutcome<Unit>
}

internal data class PendingExpenseSync(
    val upserts: Map<String, String> = emptyMap(),
    val deletes: Map<String, String> = emptyMap(),
    val prefsMutationId: String? = null,
) {
    val prefsDirty: Boolean get() = prefsMutationId != null
    val isEmpty: Boolean get() = upserts.isEmpty() && deletes.isEmpty() && prefsMutationId == null
}

internal data class ExpenseSyncResult(
    val remainingPending: PendingExpenseSync,
    val cloudItems: List<SupabaseRpc.ExpenseCloudItem>? = null,
    val adoptedCurrency: String? = null,
    val adoptedBudget: Double? = null,
    val cloudUnavailable: Boolean = false,
)

internal fun isExpensesEndpointMissing(error: Throwable): Boolean =
    error is SupabaseHttpException && (error.status == 404 || error.code == "PGRST202")

internal fun queueExpenseUpsert(
    pending: PendingExpenseSync,
    id: String,
    mutationId: String,
): PendingExpenseSync = pending.copy(
    upserts = pending.upserts + (id to mutationId),
    deletes = pending.deletes - id,
)

internal fun queueExpenseDelete(
    pending: PendingExpenseSync,
    id: String,
    mutationId: String,
): PendingExpenseSync = pending.copy(
    upserts = pending.upserts - id,
    deletes = pending.deletes + (id to mutationId),
)

internal fun queueExpensePrefs(
    pending: PendingExpenseSync,
    mutationId: String,
): PendingExpenseSync = pending.copy(prefsMutationId = mutationId)

internal fun reconcilePendingExpenseSync(
    snapshot: PendingExpenseSync,
    current: PendingExpenseSync,
    remaining: PendingExpenseSync,
): PendingExpenseSync = PendingExpenseSync(
    upserts = current.upserts.filter { (id, mut) ->
        snapshot.upserts[id] != mut || id in remaining.upserts
    },
    deletes = current.deletes.filter { (id, mut) ->
        snapshot.deletes[id] != mut || id in remaining.deletes
    },
    prefsMutationId = if (
        snapshot.prefsMutationId != null &&
        current.prefsMutationId == snapshot.prefsMutationId &&
        remaining.prefsMutationId == null
    ) {
        null
    } else {
        current.prefsMutationId
    },
)

internal fun ExpenseRecord.toCloudItem(currencyCode: String): SupabaseRpc.ExpenseCloudItem =
    SupabaseRpc.ExpenseCloudItem(
        id = id,
        amount = amount,
        note = note.trim().ifEmpty { category }.take(120),
        category = category.trim().ifEmpty { "Other" }.take(32),
        currencyCode = normalizeExpenseCurrency(this.currencyCode.ifBlank { currencyCode }),
        dateIso = dateIso,
        sourceReminderId = sourceReminderId?.takeIf { it.isNotBlank() }?.take(128),
    )

internal fun SupabaseRpc.ExpenseCloudItem.toExpenseRecord(): ExpenseRecord =
    ExpenseRecord(
        id = id,
        amount = amount,
        note = note,
        category = category,
        dateIso = dateIso,
        sourceReminderId = sourceReminderId,
        currencyCode = normalizeExpenseCurrency(currencyCode),
    )

internal fun mergeExpensesFromCloud(
    local: List<ExpenseRecord>,
    cloud: List<SupabaseRpc.ExpenseCloudItem>,
    pending: PendingExpenseSync,
    boundToCacheLimit: Boolean = true,
): List<ExpenseRecord> {
    val byId = LinkedHashMap<String, ExpenseRecord>()
    local.forEach { record ->
        if (record.id !in pending.deletes) byId[record.id] = record
    }
    val localSources = byId.values.mapNotNull { record ->
        record.sourceReminderId?.let { it to record.id }
    }.toMap().toMutableMap()
    cloud.forEach { item ->
        if (item.id in pending.deletes || item.id in pending.upserts) return@forEach
        val existingOwner = item.sourceReminderId?.let { localSources[it] }
        if (existingOwner != null && existingOwner != item.id) return@forEach
        val record = item.toExpenseRecord()
        byId[record.id] = record
        record.sourceReminderId?.let { localSources[it] = record.id }
    }
    if (boundToCacheLimit) {
        return boundStoredExpenses(byId.values.toList(), MAX_STORED_EXPENSES, pending.upserts.keys)
    }
    return byId.values.sortedWith(
        compareByDescending<ExpenseRecord> { it.dateIso }.thenByDescending { it.id },
    )
}

internal suspend fun syncExpensesWindow(
    gateway: ExpenseCloudGateway,
    localItems: List<ExpenseRecord>,
    currencyCode: String,
    monthlyBudget: Double,
    pending: PendingExpenseSync,
    fromDateIso: String,
    toDateIso: String,
): ExpenseSyncResult {
    var remainingPrefsMutationId = pending.prefsMutationId
    val remainingUpserts = pending.upserts.toMutableMap()
    val remainingDeletes = pending.deletes.toMutableMap()

    fun unavailable() = ExpenseSyncResult(
        remainingPending = PendingExpenseSync(remainingUpserts, remainingDeletes, remainingPrefsMutationId),
        cloudUnavailable = true,
    )

    if (remainingPrefsMutationId != null) {
        val validBudget = normalizeExpenseAmount(monthlyBudget)
        if (validBudget == null) {
            remainingPrefsMutationId = null
        } else {
            when (gateway.savePrefs(normalizeExpenseCurrency(currencyCode), validBudget)) {
                is ExpenseCloudOutcome.Ok -> remainingPrefsMutationId = null
                ExpenseCloudOutcome.Unavailable -> return unavailable()
                ExpenseCloudOutcome.Failed -> Unit
            }
        }
    }

    val byId = localItems.associateBy { it.id }
    for ((id, mutationId) in pending.upserts) {
        val record = byId[id]
        if (record == null) {
            // Dirty upsert payload may be temporarily absent from a filtered view; never drop it unacknowledged.
            continue
        }
        val validAmount = normalizeExpenseAmount(record.amount)
        if (validAmount == null) {
            remainingUpserts.remove(id)
            continue
        }
        when (gateway.upsert(record.copy(amount = validAmount), normalizeExpenseCurrency(record.currencyCode.ifBlank { currencyCode }), mutationId)) {
            is ExpenseCloudOutcome.Ok -> remainingUpserts.remove(id)
            ExpenseCloudOutcome.Unavailable -> return unavailable()
            ExpenseCloudOutcome.Failed -> Unit
        }
    }

    for ((id, mutationId) in pending.deletes) {
        when (gateway.delete(id, mutationId)) {
            is ExpenseCloudOutcome.Ok -> remainingDeletes.remove(id)
            ExpenseCloudOutcome.Unavailable -> return unavailable()
            ExpenseCloudOutcome.Failed -> Unit
        }
    }

    val remaining = PendingExpenseSync(
        remainingUpserts.toMap(),
        remainingDeletes.toMap(),
        remainingPrefsMutationId,
    )
    return when (val read = gateway.read(fromDateIso, toDateIso, MAX_STORED_EXPENSES)) {
        ExpenseCloudOutcome.Unavailable -> ExpenseSyncResult(remaining, cloudUnavailable = true)
        ExpenseCloudOutcome.Failed -> ExpenseSyncResult(remaining)
        is ExpenseCloudOutcome.Ok -> {
            val snapshot = read.value
            val cloudCurrency = snapshot.currencyCode?.trim()?.uppercase(Locale.ROOT)
                ?.takeIf { it in SUPPORTED_EXPENSE_CURRENCIES }
            val cloudBudget = normalizeExpenseAmount(snapshot.monthlyBudget)
            ExpenseSyncResult(
                remainingPending = remaining,
                cloudItems = snapshot.items,
                adoptedCurrency = if (!remaining.prefsDirty) cloudCurrency else null,
                adoptedBudget = if (!remaining.prefsDirty) cloudBudget else null,
            )
        }
    }
}

internal suspend fun runExpenseCloudCall(
    block: suspend () -> Unit,
    onError: (Exception) -> Unit,
): ExpenseCloudOutcome<Unit> = runExpenseCloudCallValue(block, onError)

internal suspend fun <T> runExpenseCloudCallValue(
    block: suspend () -> T,
    onError: (Exception) -> Unit,
): ExpenseCloudOutcome<T> = try {
    ExpenseCloudOutcome.Ok(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    if (isExpensesEndpointMissing(failure)) {
        ExpenseCloudOutcome.Unavailable
    } else {
        onError(failure)
        ExpenseCloudOutcome.Failed
    }
}
