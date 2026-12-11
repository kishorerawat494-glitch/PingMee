package com.pingmee.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.math.BigDecimal
import java.text.Collator
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

private sealed interface ExpenseIssue {
    data class Store(val kind: UtilityError) : ExpenseIssue
    data object Invalid : ExpenseIssue
}

private sealed interface ExpenseDialog {
    data class Edit(val expense: Expense?) : ExpenseDialog
    data class Delete(val expense: Expense) : ExpenseDialog
}

private suspend fun attemptExpense(block: suspend () -> Unit): ExpenseIssue? = try {
    block()
    null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: UtilityException) {
    ExpenseIssue.Store(failure.kind)
} catch (_: ExpenseDataException) {
    ExpenseIssue.Invalid
} catch (_: JSONException) {
    ExpenseIssue.Store(UtilityError.STORAGE)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpensesScreen(store: NativeUtilityStore?, back: () -> Unit) = key(store?.scope) {
    val context = LocalContext.current
    val locale = AppLocale.locale(context)
    val repo = remember(store) { store?.let(::ExpensesRepository) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<Expense>>(emptyList()) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var category by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var issue by remember { mutableStateOf<ExpenseIssue?>(null) }
    var dialog by remember { mutableStateOf<ExpenseDialog?>(null) }
    var busy by remember { mutableStateOf(false) }
    var actionIssue by remember { mutableStateOf<ExpenseIssue?>(null) }
    val monthRows = remember(rows, month) { ExpensesRepository.monthly(rows, month) }
    val categories = remember(monthRows, locale) {
        monthRows.map(Expense::category).distinct().sortedWith(Collator.getInstance(locale))
    }
    val active = category?.takeIf { it in categories }
    val visible = remember(monthRows, active) {
        monthRows.filter { active == null || it.category == active }
            .sortedWith(compareByDescending<Expense> { it.date }.thenBy { it.id })
    }
    val monthTotals = remember(monthRows) { ExpensesRepository.totals(monthRows) }
    val categoryTotals = remember(monthRows) { monthRows.groupBy(Expense::category).mapValues { ExpensesRepository.totals(it.value) } }
    val monthText = remember(month, locale) { month.format(DateTimeFormatter.ofPattern("LLLL uuuu", locale)) }

    LaunchedEffect(repo, refresh) {
        loading = true
        issue = if (repo == null) ExpenseIssue.Store(UtilityError.ACCOUNT) else attemptExpense {
            rows = withContext(Dispatchers.IO) { repo.load() }
        }
        loading = false
    }

    fun show(next: ExpenseDialog) {
        actionIssue = null
        dialog = next
    }
    fun mutate(action: (ExpensesRepository) -> Unit) {
        val repository = repo ?: return
        busy = true
        actionIssue = null
        scope.launch {
            try {
                actionIssue = attemptExpense { withContext(Dispatchers.IO) { action(repository) } }
                if (actionIssue == null) {
                    dialog = null
                    loading = true
                    refresh += 1
                }
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        topBar = { UtilityReviewHeader(R.string.pm_exp_title, R.drawable.pm_nav_expenses, back) },
        floatingActionButton = {
            if (repo != null && !loading && issue == null) FloatingActionButton(
                onClick = { show(ExpenseDialog.Edit(null)) },
            ) { Icon(Icons.Default.Add, stringResource(R.string.pm_exp_add)) }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            issue?.let { readIssue -> item {
                Text(expenseIssueText(readIssue), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { refresh += 1 }) { Text(stringResource(R.string.pm_retry)) }
            } }
            if (!loading && issue == null) {
                item {
                    Text(monthText, style = MaterialTheme.typography.titleMedium)
                    Row {
                        TextButton(onClick = { month = month.minusMonths(1); category = null },
                            enabled = month.year > 1900 || month.monthValue > 1) {
                            Text(stringResource(R.string.pm_exp_previous))
                        }
                        TextButton(onClick = { month = month.plusMonths(1); category = null },
                            enabled = month.year < 2100 || month.monthValue < 12) {
                            Text(stringResource(R.string.pm_exp_next))
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { menu = true }) {
                            Text(active ?: stringResource(R.string.pm_exp_all_categories))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.pm_exp_all_categories)) },
                                onClick = { category = null; menu = false })
                            categories.forEach { name ->
                                DropdownMenuItem(text = { Text(name) }, onClick = { category = name; menu = false })
                            }
                        }
                    }
                }
                if (monthTotals.isNotEmpty()) item {
                    ExpenseTotals(stringResource(R.string.pm_exp_month_total), monthTotals, locale, featured = true)
                }
                (if (active == null) categories else listOf(active)).forEach { name ->
                    item { ExpenseTotals(name, categoryTotals[name].orEmpty(), locale, reference = monthTotals) }
                }
                if (visible.isEmpty()) item { Text(stringResource(R.string.pm_exp_empty)) }
                items(visible, key = Expense::id) { row ->
                    UtilityReviewCard {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                UtilityReviewIcon(R.drawable.pm_nav_expenses)
                                Column(Modifier.weight(1f)) {
                                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                                    Text(row.category, style = MaterialTheme.typography.bodySmall)
                                }
                                Text(expenseAmountText(row.amount, row.currency, locale), color = MaterialTheme.colorScheme.primary)
                            }
                            Text(ReminderRepository.dateText(context, row.date), style = MaterialTheme.typography.bodySmall)
                            Row {
                                TextButton(onClick = { show(ExpenseDialog.Edit(row)) }) {
                                    Text(stringResource(R.string.pm_exp_edit))
                                }
                                TextButton(onClick = { show(ExpenseDialog.Delete(row)) }) {
                                    Text(stringResource(R.string.pm_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    when (val shown = dialog) {
        is ExpenseDialog.Edit -> ExpenseEditorDialog(shown.expense, busy, actionIssue,
            onDismiss = { dialog = null }, onSave = { draft -> mutate { it.save(draft) } })
        is ExpenseDialog.Delete -> AlertDialog(
            onDismissRequest = { if (!busy) dialog = null },
            title = { Text(stringResource(R.string.pm_exp_delete_title)) },
            text = {
                Column {
                    Text(shown.expense.title)
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    actionIssue?.let { Text(expenseIssueText(it), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(enabled = !busy, onClick = { mutate { it.delete(shown.expense) } }) {
                Text(stringResource(R.string.pm_delete))
            } },
            dismissButton = { TextButton(enabled = !busy, onClick = { dialog = null }) {
                Text(stringResource(R.string.pm_cancel))
            } },
        )
        null -> Unit
    }
}

@Composable
private fun ExpenseTotals(
    title: String, totals: Map<Currency?, BigDecimal>, locale: Locale,
    featured: Boolean = false, reference: Map<Currency?, BigDecimal> = emptyMap()
) {
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
        containerColor = if (featured) colors.primaryContainer else colors.surface,
        contentColor = if (featured) colors.onPrimaryContainer else colors.onSurface
    )) {
        Column(Modifier.fillMaxWidth().padding(if (featured) 18.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontFamily = homeTitle)
            totals.forEach { (currency, total) ->
                Text(expenseAmountText(total, currency, locale), style = if (featured)
                    MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyMedium)
                reference[currency]?.takeIf { it.signum() > 0 }?.let { whole ->
                    val share = total.divide(whole, java.math.MathContext.DECIMAL32).toFloat().coerceIn(0f, 1f)
                    LinearProgressIndicator(progress = { share }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ExpenseEditorDialog(
    original: Expense?, busy: Boolean, issue: ExpenseIssue?, onDismiss: () -> Unit, onSave: (ExpenseDraft) -> Unit,
) {
    val locale = AppLocale.locale(LocalContext.current)
    var title by remember(original) { mutableStateOf(original?.title.orEmpty()) }
    var category by remember(original) { mutableStateOf(original?.category.orEmpty()) }
    var date by remember(original) { mutableStateOf(original?.date ?: LocalDate.now()) }
    var amountText by remember(original, locale) {
        mutableStateOf(original?.let { ExpenseValues.displayAmount(it.amount, null, locale, true) }.orEmpty())
    }
    var currencyText by remember(original) { mutableStateOf(original?.currency?.currencyCode.orEmpty()) }
    val amount = remember(amountText, locale) { ExpenseValues.parseInput(amountText, locale) }
    val currency = remember(currencyText) { ExpenseValues.currency(currencyText.trim().uppercase(Locale.ROOT)) }
    val canSave = title.isNotBlank() && title.trim().length <= 80 &&
        category.isNotBlank() && category.trim().length <= 24 && amount != null &&
        (currency != null || (original != null && original.currency == null && currencyText.isBlank()))
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(if (original == null) R.string.pm_exp_add else R.string.pm_exp_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.pm_exp_name)) },
                    singleLine = true, enabled = !busy)
                OutlinedTextField(amountText, { amountText = it }, label = { Text(stringResource(R.string.pm_exp_amount)) },
                    singleLine = true, enabled = !busy, isError = amountText.isNotBlank() && amount == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(category, { category = it }, label = { Text(stringResource(R.string.pm_exp_category)) },
                    singleLine = true, enabled = !busy)
                OutlinedTextField(currencyText, { currencyText = it }, label = { Text(stringResource(R.string.pm_exp_currency)) },
                    singleLine = true, enabled = !busy, readOnly = original?.currency != null,
                    isError = currencyText.isNotBlank() && currency == null)
                ReminderDateTimePicker(date = date, onDate = { date = it }, enabled = !busy)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                issue?.let { Text(expenseIssueText(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = !busy && canSave, onClick = { amount?.let {
            onSave(ExpenseDraft(original, title, it, category, date, currency))
        } }) { Text(stringResource(R.string.pm_exp_save)) } },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.pm_cancel)) } },
    )
}

@Composable
private fun expenseIssueText(issue: ExpenseIssue): String = when (issue) {
    ExpenseIssue.Invalid -> stringResource(R.string.pm_exp_invalid)
    is ExpenseIssue.Store -> utilityErrorText(issue.kind)
}

@Composable
private fun expenseAmountText(amount: BigDecimal, currency: Currency?, locale: Locale): String {
    val formatted = remember(amount, currency, locale) { ExpenseValues.displayAmount(amount, currency, locale, false) }
    return if (currency == null) stringResource(R.string.pm_exp_unknown_currency, formatted) else formatted
}
