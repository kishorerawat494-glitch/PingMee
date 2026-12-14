package com.pingmee.app.ui.utilities

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.PingMeeApp
import com.pingmee.app.data.CurrencyRateClient
import java.math.BigDecimal
import java.math.MathContext
import kotlinx.coroutines.CancellationException

private val calculationSaver = listSaver<Calculation, String>(
    save = { listOf(it.display, it.expression, it.left.toString(), it.operator, it.right.toString(), it.fresh.toString()) },
    restore = { Calculation(it[0], it[1], it[2].toDoubleOrNull(), it[3], it[4].toDoubleOrNull(), it[5].toBoolean()) },
)

@Composable
fun CalculatorScreen() {
    var mode by rememberSaveable { mutableStateOf("Calculator") }
    val holder = rememberSaveableStateHolder()
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.util_tools), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Surface(color = colors.surfaceVariant, shape = RoundedCornerShape(15.dp)) {
            Row(Modifier.fillMaxWidth().padding(4.dp)) {
                for (item in listOf("Calculator", "Currency", "Units")) {
                    Surface(
                        selected = mode == item, onClick = { mode = item },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { role = Role.Tab }.testTag("calc_mode_$item"),
                        shape = RoundedCornerShape(11.dp),
                        color = if (mode == item) colors.surface else Color.Transparent,
                        contentColor = if (mode == item) colors.primary else colors.onSurfaceVariant,
                    ) {
                        Box(contentAlignment = Alignment.Center) { Text(stringResource(when (item) { "Calculator" -> R.string.util_calc; "Currency" -> R.string.util_currency; else -> R.string.util_units }), style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }
        }
        holder.SaveableStateProvider(mode) {
            when (mode) {
                "Calculator" -> Keypad()
                "Currency" -> CurrencyConverter()
                else -> UnitConverter()
            }
        }
    }
}

@Composable
private fun ResultDisplay(label: String, amount: String, valueTag: String? = null, onDelete: (() -> Unit)? = null) {
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = Color(0xFF392854), contentColor = Color.White,
    ) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.End) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = Color(0xFFF0EAF8))
                if (onDelete != null) TextButton(onClick = onDelete, modifier = Modifier.testTag("calc_key_DEL")) {
                    val back = stringResource(R.string.util_back)
                    Text("⌫", Modifier.semantics { contentDescription = back }, color = Color.White, fontSize = 22.sp)
                }
            }
            Text(
                amount,
                modifier = (if (valueTag != null) Modifier.testTag(valueTag) else Modifier).horizontalScroll(rememberScrollState()),
                maxLines = 1,
                softWrap = false,
                fontSize = if (amount.length > 10) 28.sp else 42.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun Keypad() {
    var state by rememberSaveable(stateSaver = calculationSaver) { mutableStateOf(Calculation()) }
    ResultDisplay(
        state.expression.ifEmpty { stringResource(R.string.util_standard) },
        if (state.display == "Error") stringResource(R.string.util_error) else state.display,
        valueTag = "calc_display",
    ) { state = state.press("DEL") }
    val colors = MaterialTheme.colorScheme
    for (row in listOf("AC ± % ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "0 . =")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (key in row.split(" ")) {
                val active = state.left != null && key == state.operator
                Surface(
                    onClick = { state = state.press(key) },
                    modifier = Modifier.weight(if (key == "0") 2f else 1f).heightIn(min = 52.dp).testTag("calc_key_$key"),
                    shape = RoundedCornerShape(14.dp),
                    color = when (key) {
                        "=" -> colors.primary
                        "+", "−", "÷", "×" -> colors.primaryContainer
                        "AC", "±", "%" -> colors.surfaceVariant
                        else -> colors.surface
                    },
                    border = if (active) BorderStroke(2.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Box(contentAlignment = Alignment.Center) { Text(key, fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun DecimalField(
    label: String,
    value: String,
    testTag: String,
    allowNegative: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        { input ->
            onChange(
                input.take(24).replace(',', '.').replace('٫', '.').replace('−', '-')
                    .map { digit -> digit.digitToIntOrNull()?.digitToChar() ?: digit }
                    .joinToString(""),
            )
        },
        modifier = Modifier.fillMaxWidth().testTag(testTag),
        label = { Text(label) },
        singleLine = true,
        trailingIcon = if (!allowNegative) null else {
            {
                TextButton(
                    onClick = {
                        val toggled = if (value.startsWith("-")) value.drop(1) else "-$value"
                        onChange(toggled.take(24))
                    },
                    modifier = Modifier.testTag("${testTag}_sign"),
                ) { Text("±") }
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
    )
}

@Composable
private fun PairSelector(
    options: List<String>, from: String, to: String, swapTag: String, select: (String, String) -> Unit, swap: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (isSource in listOf(true, false)) {
            var open by rememberSaveable { mutableStateOf(false) }
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isSource) stringResource(R.string.util_from) + " · $from" else stringResource(R.string.util_to) + " · $to")
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    options.forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = {
                            open = false
                            if (isSource) select(option, to) else select(from, option)
                        })
                    }
                }
            }
        }
    }
    TextButton(onClick = swap, modifier = Modifier.fillMaxWidth().testTag(swapTag)) { Text(stringResource(R.string.util_swap) + " · $from ⇄ $to") }
}

@Composable
private fun UnitConverter() {
    var category by rememberSaveable { mutableStateOf("Length") }
    var from by rememberSaveable { mutableStateOf("cm") }
    var to by rememberSaveable { mutableStateOf("in") }
    var amount by rememberSaveable { mutableStateOf("100") }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        converterUnits.forEach { (name, units) ->
            FilterChip(
                selected = category == name,
                modifier = Modifier.testTag("unit_category_$name"),
                label = { Text(stringResource(when (name) {
                    "Length" -> R.string.util_length
                    "Area" -> R.string.util_area
                    "Volume" -> R.string.util_volume
                    "Mass" -> R.string.util_mass
                    "Temperature" -> R.string.util_temperature
                    "Speed" -> R.string.util_speed
                    "Time" -> R.string.util_time
                    else -> R.string.util_data
                })) },
                onClick = {
                    if (category != name) {
                        category = name
                        val keys = units.keys.toList()
                        from = keys[0]
                        to = keys[1]
                    }
                },
            )
        }
    }
    DecimalField(stringResource(R.string.util_amount), amount, "unit_amount_input", allowNegative = category == "Temperature") { amount = it }
    PairSelector(converterUnits.getValue(category).keys.toList(), from, to, "unit_swap_button", { a, b -> from = a; to = b }) {
        val old = from
        from = to
        to = old
    }
    val parsedAmount = parseDecimalInput(amount)
    val result = convertUnit(parsedAmount ?: Double.NaN, category, from, to)
    val overflow = (parsedAmount != null && parsedAmount >= 0.0 && !result.isFinite()) ||
        (parsedAmount == null && isDecimalSyntax(amount) && !amount.trim().startsWith("-"))
    ResultDisplay(stringResource(R.string.util_result), if (result.isFinite()) "${displayNumber(result)} $to" else "—", "unit_result_display")
    if (!result.isFinite()) Text(
        when {
            overflow -> stringResource(R.string.util_overflow_error)
            category == "Temperature" -> stringResource(R.string.util_temp_error)
            else -> stringResource(R.string.util_amount_error)
        },
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("unit_error_text"),
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun CurrencyConverter() {
    val app = LocalContext.current.applicationContext as PingMeeApp
    var from by rememberSaveable { mutableStateOf("INR") }
    var to by rememberSaveable { mutableStateOf("USD") }
    var amount by rememberSaveable { mutableStateOf("100") }
    var manual by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf<Double?>(null) }
    var date by rememberSaveable { mutableStateOf<String?>(null) }
    var fromCache by rememberSaveable { mutableStateOf(false) }
    var rateStale by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(from, to) {
        if (from == to) {
            rate = null
            date = null
            fromCache = false
            rateStale = false
        } else if (rate == null && manual.isBlank()) {
            app.currencyRates.cached(from, to)?.let { cached ->
                rate = cached.quote.rate
                date = cached.quote.date?.toString()
                fromCache = true
                rateStale = cached.stale
            }
        }
    }
    LaunchedEffect(refresh, from, to) {
        if (refresh) {
            val pair = from to to
            try {
                val quote = app.currencyRates.latest(pair.first, pair.second)
                if (from == quote.base && to == quote.quote && refresh) {
                    rate = quote.rate
                    date = quote.date?.toString()
                    fromCache = false
                    rateStale = app.currencyRates.isQuoteStale(quote)
                    manual = ""
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
                app.currencyRates.cached(pair.first, pair.second)?.let { cached ->
                    if (from == pair.first && to == pair.second) {
                        rate = cached.quote.rate
                        date = cached.quote.date?.toString()
                        fromCache = true
                        rateStale = cached.stale
                    }
                }
            }
            refresh = false
        }
    }
    val convertedRate = when {
        from == to -> 1.0
        manual.isNotBlank() -> parseDecimalInput(manual)
        else -> rate
    }?.takeIf { it.isFinite() && it > 0.0 }
    DecimalField(stringResource(R.string.util_amount), amount, "currency_amount_input") { amount = it }
    PairSelector(CurrencyRateClient.supported.toList(), from, to, "currency_swap_button", { a, b ->
        if (a != from || b != to) {
            from = a
            to = b
            refresh = false
            failed = false
            manual = ""
            date = null
            rate = null
            fromCache = false
            rateStale = false
        }
    }) {
        refresh = false
        failed = false
        val old = from
        from = to
        to = old
        val cachedSwap = if (from != to) app.currencyRates.cached(from, to) else null
        if (cachedSwap != null) {
            rate = cachedSwap.quote.rate
            date = cachedSwap.quote.date?.toString()
            fromCache = true
            rateStale = cachedSwap.stale
        } else {
            rate = rate?.let { CurrencyRateClient.invertRate(it) }
        }
        if (manual.isNotBlank()) {
            manual = convertedRate?.let { CurrencyRateClient.invertRate(it) }?.let { inverted ->
                val plain = BigDecimal.valueOf(inverted).round(MathContext(12)).stripTrailingZeros().toPlainString()
                if (plain.length <= 24) plain else displayNumber(inverted)
            }.orEmpty()
        }
    }
    val value = parseDecimalInput(amount)?.takeIf { it >= 0.0 }
    val amountOverflow = value == null && isDecimalSyntax(amount) && !amount.trim().startsWith("-")
    val result = if (value != null && convertedRate != null) value * convertedRate else Double.NaN
    val resultOverflow = value != null && convertedRate != null && !result.isFinite()
    ResultDisplay(stringResource(R.string.util_result), if (result.isFinite()) "${displayNumber(result)} $to" else "—", "currency_result_display")
    if (amountOverflow || resultOverflow) Text(
        stringResource(R.string.util_overflow_error),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("currency_error_text"),
        color = MaterialTheme.colorScheme.error,
    ) else if (value == null) Text(
        stringResource(R.string.util_amount_error),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("currency_error_text"),
        color = MaterialTheme.colorScheme.error,
    )
    if (from != to) {
        DecimalField(stringResource(R.string.util_manual) + " · 1 $from → $to", manual, "currency_manual_rate_input") { manual = it; refresh = false; failed = false }
        if (refresh) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(onClick = { failed = false; refresh = true }, enabled = !refresh, modifier = Modifier.fillMaxWidth().testTag("currency_refresh_button")) {
            Text(if (refresh) stringResource(R.string.util_refresh_busy) else stringResource(R.string.util_refresh))
        }
    }
    Text(
        when {
            from == to -> stringResource(R.string.util_same)
            manual.isNotBlank() -> if (convertedRate != null) stringResource(R.string.util_offline) else stringResource(R.string.util_rate_error)
            convertedRate != null -> {
                val baseText = "Frankfurter · $date · 1 $from = ${displayNumber(convertedRate)} $to"
                if (fromCache) "${stringResource(R.string.util_cached)} · $baseText" else baseText
            }
            else -> stringResource(R.string.util_rate_hint)
        },
        Modifier.testTag("currency_status_text"),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (from != to && manual.isBlank() && convertedRate != null && rateStale) {
        Text(
            stringResource(R.string.util_rate_stale, date.orEmpty()),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("currency_stale_warning"),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (failed) Text(
        stringResource(R.string.util_refresh_error),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("currency_refresh_error"),
        color = MaterialTheme.colorScheme.error,
    )
}
