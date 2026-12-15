package com.pingmee.app.ui.utilities

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.PingMeeApp
import com.pingmee.app.R
import com.pingmee.app.data.CurrencyRateClient
import com.pingmee.app.ui.theme.Glyph
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val calculationSaver = listSaver<Calculation, String>(
    save = { listOf(it.display, it.expression, it.left.toString(), it.operator, it.right.toString(), it.fresh.toString()) },
    restore = { Calculation(it[0], it[1], it[2].toDoubleOrNull(), it[3], it[4].toDoubleOrNull(), it[5].toBoolean()) },
)

@Composable
fun CalculatorScreen() {
    var mode by rememberSaveable { mutableStateOf("Calculator") }
    val holder = rememberSaveableStateHolder()
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            stringResource(R.string.util_tools),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (item in listOf("Calculator", "Currency", "Units")) {
                    val selected = mode == item
                    Surface(
                        selected = selected,
                        onClick = { mode = item },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { role = Role.Tab }.testTag("calc_mode_$item"),
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) colors.primary else Color.Transparent,
                        contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(
                                when (item) {
                                    "Calculator" -> "Calculator"
                                    "Currency" -> "Wallet"
                                    else -> "Utilities"
                                },
                                modifier = Modifier.size(16.dp),
                                color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                            )
                            Text(
                                stringResource(
                                    when (item) {
                                        "Calculator" -> R.string.util_calc
                                        "Currency" -> R.string.util_currency
                                        else -> R.string.util_units
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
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
private fun ResultDisplay(
    label: String,
    amount: String,
    valueTag: String? = null,
    copyable: Boolean = true,
    onDelete: (() -> Unit)? = null,
) {
    val clipboard = LocalClipboardManager.current
    val scrollState = rememberScrollState()
    var copied by remember(amount) { mutableStateOf(false) }

    LaunchedEffect(amount) {
        scrollState.scrollTo(scrollState.maxValue)
    }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    val errorLabel = stringResource(R.string.util_error)
    val canCopy = copyable && amount.isNotBlank() && amount != "—" && amount != errorLabel
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = colors.primary,
        contentColor = colors.onPrimary,
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), horizontalAlignment = Alignment.End) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onPrimary.copy(alpha = 0.78f),
                )
                if (canCopy) {
                    Surface(
                        onClick = {
                            clipboard.setText(AnnotatedString(amount))
                            copied = true
                        },
                        modifier = Modifier.heightIn(min = 36.dp).testTag("calc_copy_result"),
                        shape = RoundedCornerShape(999.dp),
                        color = colors.onPrimary.copy(alpha = 0.14f),
                        contentColor = colors.onPrimary,
                    ) {
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (copied) "Copied" else "Copy",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete, modifier = Modifier.testTag("calc_key_DEL")) {
                        val back = stringResource(R.string.util_back)
                        Text(
                            "⌫",
                            Modifier.semantics { contentDescription = back },
                            color = colors.onPrimary,
                            fontSize = 20.sp,
                        )
                    }
                }
            }
            Text(
                amount,
                modifier = (if (valueTag != null) Modifier.testTag(valueTag) else Modifier).horizontalScroll(scrollState),
                maxLines = 1,
                softWrap = false,
                fontFamily = MaterialTheme.typography.headlineLarge.fontFamily,
                fontSize = if (amount.length > 10) 28.sp else 44.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onPrimary,
            )
        }
    }
}

@Composable
private fun Keypad() {
    var state by rememberSaveable(stateSaver = calculationSaver) { mutableStateOf(Calculation()) }
    ResultDisplay(
        label = state.expression.ifEmpty { stringResource(R.string.util_standard) },
        amount = if (state.display == "Error") stringResource(R.string.util_error) else state.display,
        valueTag = "calc_display",
        onDelete = { state = state.press("DEL") },
    )
    val colors = MaterialTheme.colorScheme
    for (row in listOf("AC ± % ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "0 . =")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (key in row.split(" ")) {
                val active = state.left != null && key == state.operator
                val isEquals = key == "="
                val isOperator = key in setOf("+", "−", "÷", "×")
                val isUtility = key in setOf("AC", "±", "%")
                Surface(
                    onClick = { state = state.press(key) },
                    modifier = Modifier.weight(if (key == "0") 2f else 1f).heightIn(min = 56.dp).testTag("calc_key_$key"),
                    shape = RoundedCornerShape(16.dp),
                    color = when {
                        isEquals -> colors.primary
                        isOperator -> colors.primaryContainer
                        isUtility -> colors.surfaceContainerLow
                        else -> colors.surface
                    },
                    contentColor = when {
                        isEquals -> colors.onPrimary
                        isOperator -> colors.onPrimaryContainer
                        isUtility -> colors.onSurfaceVariant
                        else -> colors.onSurface
                    },
                    border = when {
                        active -> BorderStroke(2.dp, colors.primary)
                        isEquals || isOperator -> null
                        else -> BorderStroke(1.dp, colors.outlineVariant)
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(key, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    }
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
    val colors = MaterialTheme.colorScheme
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
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            focusedBorderColor = colors.primary,
            unfocusedBorderColor = colors.outlineVariant,
        ),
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
    options: List<String>,
    from: String,
    to: String,
    swapTag: String,
    select: (String, String) -> Unit,
    swap: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (isSource in listOf(true, false)) {
            var open by rememberSaveable { mutableStateOf(false) }
            Box(Modifier.fillMaxWidth()) {
                Surface(
                    onClick = { open = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                if (isSource) stringResource(R.string.util_from) else stringResource(R.string.util_to),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                if (isSource) from else to,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                        }
                        Canvas(Modifier.size(18.dp)) {
                            val sw = size.width * 0.11f
                            val tint = colors.onSurfaceVariant
                            drawLine(tint, Offset(size.width * 0.22f, size.height * 0.36f), Offset(size.width * 0.5f, size.height * 0.66f), sw, StrokeCap.Round)
                            drawLine(tint, Offset(size.width * 0.5f, size.height * 0.66f), Offset(size.width * 0.78f, size.height * 0.36f), sw, StrokeCap.Round)
                        }
                    }
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = {
                                open = false
                                if (isSource) select(option, to) else select(from, option)
                            },
                        )
                    }
                }
            }
            if (isSource) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Surface(
                        onClick = swap,
                        modifier = Modifier.heightIn(min = 48.dp).testTag(swapTag),
                        shape = RoundedCornerShape(999.dp),
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("⇅", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${stringResource(R.string.util_swap)} · $from / $to",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnitConverter() {
    var category by rememberSaveable { mutableStateOf("Length") }
    var from by rememberSaveable { mutableStateOf("cm") }
    var to by rememberSaveable { mutableStateOf("in") }
    var amount by rememberSaveable { mutableStateOf("100") }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        converterUnits.forEach { (name, units) ->
            val colors = MaterialTheme.colorScheme
            FilterChip(
                selected = category == name,
                modifier = Modifier.testTag("unit_category_$name"),
                shape = RoundedCornerShape(999.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.primary,
                    selectedLabelColor = colors.onPrimary,
                    containerColor = colors.surface,
                    labelColor = colors.onSurfaceVariant,
                ),
                label = {
                    Text(
                        stringResource(
                            when (name) {
                                "Length" -> R.string.util_length
                                "Area" -> R.string.util_area
                                "Volume" -> R.string.util_volume
                                "Mass" -> R.string.util_mass
                                "Temperature" -> R.string.util_temperature
                                "Speed" -> R.string.util_speed
                                "Time" -> R.string.util_time
                                else -> R.string.util_data
                            },
                        ),
                    )
                },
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
    val scope = rememberCoroutineScope()
    var from by rememberSaveable { mutableStateOf("INR") }
    var to by rememberSaveable { mutableStateOf("USD") }
    var amount by rememberSaveable { mutableStateOf("100") }
    var manual by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf<Double?>(null) }
    var date by rememberSaveable { mutableStateOf<String?>(null) }
    var fromCache by rememberSaveable { mutableStateOf(false) }
    var rateStale by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(false) }
    var autoLoading by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(from, to) {
        if (from == to) {
            rate = null
            date = null
            fromCache = false
            rateStale = false
            autoLoading = false
        } else if (rate == null && manual.isBlank()) {
            val pair = from to to
            val cached = withContext(Dispatchers.IO) { app.currencyRates.cached(pair.first, pair.second) }
            if (from != pair.first || to != pair.second) return@LaunchedEffect
            if (cached != null) {
                rate = cached.quote.rate
                date = cached.quote.date?.toString()
                fromCache = true
                rateStale = cached.stale
            } else {
                autoLoading = true
                try {
                    val quote = app.currencyRates.latest(pair.first, pair.second)
                    if (from == quote.base && to == quote.quote && manual.isBlank()) {
                        rate = quote.rate
                        date = quote.date?.toString()
                        fromCache = false
                        rateStale = app.currencyRates.isQuoteStale(quote)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Stay quiet on background auto-fetch failure; user can enter a manual rate or tap Refresh.
                } finally {
                    autoLoading = false
                }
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
                val cached = withContext(Dispatchers.IO) { app.currencyRates.cached(pair.first, pair.second) }
                if (cached != null && from == pair.first && to == pair.second) {
                    rate = cached.quote.rate
                    date = cached.quote.date?.toString()
                    fromCache = true
                    rateStale = cached.stale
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
    PairSelector(
        options = CurrencyRateClient.supported.toList(),
        from = from,
        to = to,
        swapTag = "currency_swap_button",
        select = { a, b ->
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
        },
        swap = {
            refresh = false
            failed = false
            val newFrom = to
            val newTo = from
            val previousRate = rate
            from = newFrom
            to = newTo
            if (manual.isNotBlank()) {
                manual = convertedRate?.let { CurrencyRateClient.invertRate(it) }?.let { inverted ->
                    val plain = BigDecimal.valueOf(inverted).round(MathContext(12)).stripTrailingZeros().toPlainString()
                    if (plain.length <= 24) plain else displayNumber(inverted)
                }.orEmpty()
            }
            if (newFrom != newTo) {
                rate = previousRate?.let { CurrencyRateClient.invertRate(it) }
                scope.launch {
                    val cachedSwap = withContext(Dispatchers.IO) { app.currencyRates.cached(newFrom, newTo) }
                    if (cachedSwap != null && from == newFrom && to == newTo) {
                        rate = cachedSwap.quote.rate
                        date = cachedSwap.quote.date?.toString()
                        fromCache = true
                        rateStale = cachedSwap.stale
                    }
                }
            }
        },
    )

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
        DecimalField(stringResource(R.string.util_manual) + " · 1 $from → $to", manual, "currency_manual_rate_input") {
            manual = it
            refresh = false
            failed = false
        }
        val loadingRates = refresh || autoLoading
        if (loadingRates) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(
            onClick = { failed = false; refresh = true },
            enabled = !loadingRates,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("currency_refresh_button"),
        ) {
            Text(if (loadingRates) stringResource(R.string.util_refresh_busy) else stringResource(R.string.util_refresh))
        }
    }
    val prettyDate = remember(date) { formatQuoteDate(date) }
    Text(
        when {
            from == to -> stringResource(R.string.util_same)
            manual.isNotBlank() -> if (convertedRate != null) stringResource(R.string.util_offline) else stringResource(R.string.util_rate_error)
            convertedRate != null -> {
                val pairRate = "1 $from = ${displayNumber(convertedRate)} $to"
                val withDate = if (prettyDate != null) "$pairRate · $prettyDate" else pairRate
                if (fromCache) "${stringResource(R.string.util_cached)} · $withDate" else withDate
            }
            else -> stringResource(R.string.util_rate_hint)
        },
        Modifier.testTag("currency_status_text"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (from != to && manual.isBlank() && convertedRate != null && rateStale) {
        Text(
            stringResource(R.string.util_rate_stale, prettyDate ?: date.orEmpty()),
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

private fun formatQuoteDate(rawIsoDate: String?): String? {
    val clean = rawIsoDate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(LocalDate.parse(clean))
    }.getOrDefault(clean)
}
