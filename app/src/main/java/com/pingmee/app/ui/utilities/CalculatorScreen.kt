package com.pingmee.app.ui.utilities

import android.content.ClipData
import com.pingmee.app.ui.theme.ActionGradient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.PingMeeApp
import com.pingmee.app.R
import com.pingmee.app.data.CurrencyRateClient
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.CatalogIcon
import com.pingmee.app.ui.theme.PingMeeIcons
import java.math.BigDecimal
import java.math.MathContext
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val calculationSaver = listSaver<Calculation, String>(
    save = { listOf(it.display, it.expression, it.left.toString(), it.operator, it.right.toString(), it.fresh.toString()) },
    restore = { Calculation(it[0], it[1], it[2].toDoubleOrNull(), it[3], it[4].toDoubleOrNull(), it[5].toBoolean()) },
)

private fun formatLocalizedNumericDigits(raw: String, locale: Locale): String {
    val symbols = DecimalFormatSymbols.getInstance(locale)
    val zero = symbols.zeroDigit
    return buildString(raw.length) {
        for (ch in raw) {
            when {
                ch in '0'..'9' -> append((zero.code + (ch - '0')).toChar())
                ch == '.' -> append(symbols.decimalSeparator)
                else -> append(ch)
            }
        }
    }
}

internal fun formatLocalizedCalcOutput(raw: String, locale: Locale, preserveTrailing: Boolean): String {
    if (preserveTrailing) return formatLocalizedNumericDigits(raw, locale)
    val number = raw.toDoubleOrNull() ?: return raw
    if (!number.isFinite() || 'E' in raw || 'e' in raw) return formatLocalizedNumericDigits(raw, locale)
    return NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = true
        minimumFractionDigits = 0
        maximumFractionDigits = 12
    }.format(number)
}

@Composable
fun CalculatorScreen() {
    var mode by rememberSaveable { mutableStateOf("Calculator") }
    val holder = rememberSaveableStateHolder()
    val colors = MaterialTheme.colorScheme
    val config = LocalConfiguration.current
    val fontScale = LocalDensity.current.fontScale
    val scrollTabs = fontScale >= 1.5f || config.screenWidthDp < 360
    Column(verticalArrangement = Arrangement.spacedBy(if (mode == "Calculator") 8.dp else 14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                when (mode) {
                    "Units" -> stringResource(R.string.util_units)
                    "Currency" -> stringResource(R.string.util_currency)
                    else -> stringResource(R.string.util_calc)
                },
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        Surface(
            color = colors.surfaceContainer,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (scrollTabs) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (item in listOf("Calculator", "Currency", "Units")) {
                    val selected = mode == item
                    val activeBrush = ActionGradient
                    Surface(
                        selected = selected,
                        onClick = { mode = item },
                        modifier = (if (scrollTabs) Modifier else Modifier.weight(1f))
                            .heightIn(min = 48.dp)
                            .semantics { role = Role.Tab }
                            .testTag("calc_mode_$item"),
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        contentColor = if (selected) Color.White else colors.onSurfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier
                                .then(if (selected) Modifier.background(activeBrush, RoundedCornerShape(999.dp)) else Modifier)
                                .padding(horizontal = if (scrollTabs) 14.dp else 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (fontScale < 1.5f) {
                                Glyph(
                                    when (item) {
                                        "Calculator" -> "Calculator"
                                        "Currency" -> "Wallet"
                                        else -> "Utilities"
                                    },
                                    modifier = Modifier.size(16.dp),
                                    color = if (selected) Color.White else colors.secondary,
                                )
                            }
                            Text(
                                stringResource(
                                    when (item) {
                                        "Calculator" -> R.string.util_calc
                                        "Currency" -> R.string.util_currency
                                        else -> R.string.util_units
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
private fun CalculatorHeroArt(modifier: Modifier = Modifier.size(64.dp)) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = colors.secondary,
            topLeft = Offset(w * 0.14f, h * 0.08f),
            size = Size(w * 0.72f, h * 0.84f),
            cornerRadius = CornerRadius(w * 0.16f),
        )
        drawRoundRect(
            color = colors.primaryContainer,
            topLeft = Offset(w * 0.24f, h * 0.18f),
            size = Size(w * 0.52f, h * 0.18f),
            cornerRadius = CornerRadius(w * 0.06f),
        )
        for (row in listOf(0.46f, 0.62f, 0.76f)) {
            for (col in listOf(0.28f, 0.48f, 0.68f)) {
                drawCircle(
                    color = colors.surface,
                    radius = w * 0.06f,
                    center = Offset(w * col, h * row),
                )
            }
        }
    }
}

@Composable
private fun MeasuringTapeArt(modifier: Modifier = Modifier.size(72.dp)) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Tape ribbon extending left
        drawRoundRect(
            color = Color.White.copy(alpha = 0.85f),
            topLeft = Offset(w * 0.04f, h * 0.52f),
            size = Size(w * 0.48f, h * 0.24f),
            cornerRadius = CornerRadius(w * 0.06f),
        )
        for (i in 1..4) {
            val x = w * (0.08f + i * 0.08f)
            drawLine(colors.primary, Offset(x, h * 0.52f), Offset(x, h * 0.63f), w * 0.03f, StrokeCap.Round)
        }
        // Tape housing circle
        drawCircle(
            color = colors.primaryContainer,
            radius = w * 0.28f,
            center = Offset(w * 0.68f, h * 0.50f),
        )
        drawCircle(
            color = colors.secondary,
            radius = w * 0.15f,
            center = Offset(w * 0.68f, h * 0.50f),
            style = Stroke(w * 0.05f),
        )
    }
}

@Composable
private fun RulerGlyph(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val sw = size.width * 0.09f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.12f, size.height * 0.30f),
            size = Size(size.width * 0.76f, size.height * 0.40f),
            cornerRadius = CornerRadius(size.width * 0.08f),
            style = Stroke(sw),
        )
        for (x in listOf(0.30f, 0.50f, 0.70f)) {
            drawLine(color, Offset(size.width * x, size.height * 0.30f), Offset(size.width * x, size.height * 0.50f), sw, StrokeCap.Round)
        }
    }
}

@Composable
private fun ResultDisplay(
    label: String,
    amount: String,
    valueTag: String? = null,
    copyable: Boolean = true,
    isCalculator: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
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

    if (isCalculator) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CalculatorHeroArt()
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            label,
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                        if (canCopy) {
                            Surface(
                                onClick = {
                                    scope.launch {
                                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("amount", amount)))
                                        copied = true
                                    }
                                },
                                modifier = Modifier
                                    .widthIn(min = 48.dp)
                                    .heightIn(min = 48.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite }
                                    .testTag("calc_copy_result"),
                                shape = RoundedCornerShape(999.dp),
                                color = colors.primaryContainer,
                            ) {
                                Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                                    Text(if (copied) stringResource(R.string.ui_copied) else stringResource(R.string.ui_copy), style = MaterialTheme.typography.labelSmall, color = colors.primary)
                                }
                            }
                        }
                        if (onDelete != null) {
                            TextButton(onClick = onDelete, modifier = Modifier.testTag("calc_key_DEL")) {
                                val back = stringResource(R.string.util_back)
                                Text("⌫", Modifier.semantics { contentDescription = back }, color = colors.primary, fontSize = 18.sp)
                            }
                        }
                    }
                    Text(
                        amount,
                        modifier = (if (valueTag != null) Modifier.testTag(valueTag) else Modifier).horizontalScroll(scrollState),
                        maxLines = 1,
                        softWrap = false,
                        fontFamily = MaterialTheme.typography.headlineLarge.fontFamily,
                        fontSize = if (amount.length > 10) 28.sp else 42.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                }
            }
        }
    } else {
        val gradient = ActionGradient
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
            shadowElevation = 3.dp,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(gradient, RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            label.uppercase(locale),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        if (canCopy) {
                            Surface(
                                onClick = {
                                    scope.launch {
                                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("amount", amount)))
                                        copied = true
                                    }
                                },
                                modifier = Modifier
                                    .widthIn(min = 48.dp)
                                    .heightIn(min = 48.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite }
                                    .testTag("calc_copy_result"),
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.18f),
                            ) {
                                Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                                    Text(if (copied) stringResource(R.string.ui_copied) else stringResource(R.string.ui_copy), style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                        }
                    }
                    Text(
                        amount,
                        modifier = (if (valueTag != null) Modifier.testTag(valueTag) else Modifier).horizontalScroll(scrollState),
                        maxLines = 1,
                        softWrap = false,
                        fontFamily = MaterialTheme.typography.headlineLarge.fontFamily,
                        fontSize = if (amount.length > 10) 26.sp else 36.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                MeasuringTapeArt()
            }
        }
    }
}

@Composable
private fun Keypad() {
    var state by rememberSaveable(stateSaver = calculationSaver) { mutableStateOf(Calculation()) }
    val locale = LocalConfiguration.current.locales[0]
    val decimalSeparator = remember(locale) { DecimalFormatSymbols.getInstance(locale).decimalSeparator.toString() }
    val displayAmount = if (state.display == "Error") {
        stringResource(R.string.util_error)
    } else {
        formatLocalizedCalcOutput(state.display, locale, preserveTrailing = !state.fresh)
    }
    val localizedExpression = remember(state.expression, locale) {
        if (state.expression.isEmpty()) ""
        else state.expression.split(" ").joinToString(" ") { token ->
            if (token.toDoubleOrNull() != null) formatLocalizedCalcOutput(token, locale, preserveTrailing = false)
            else token
        }
    }
    ResultDisplay(
        label = localizedExpression.ifEmpty { stringResource(R.string.util_standard) },
        amount = displayAmount,
        valueTag = "calc_display",
        isCalculator = true,
        onDelete = { state = state.press("DEL") },
    )
    val colors = MaterialTheme.colorScheme
    val equalsBrush = ActionGradient
    val clearDesc = stringResource(R.string.util_clear)
    val toggleSignDesc = stringResource(R.string.util_toggle_sign)
    for (row in listOf("AC ± % ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "0 . =")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (key in row.split(" ")) {
                val active = state.left != null && key == state.operator
                val isEquals = key == "="
                val isOperator = key in setOf("+", "−", "÷", "×")
                val keyLabel = if (key == ".") decimalSeparator else key
                val keyDescription = when (key) {
                    "AC" -> clearDesc
                    "±" -> toggleSignDesc
                    "−" -> "Minus"
                    "×" -> "Multiply"
                    "÷" -> "Divide"
                    else -> null
                }
                Surface(
                    onClick = { state = state.press(key) },
                    modifier = Modifier.weight(if (key == "0") 2f else 1f).heightIn(min = 50.dp).testTag("calc_key_$key"),
                    shape = RoundedCornerShape(18.dp),
                    color = when {
                        isEquals -> Color.Transparent
                        isOperator -> colors.primaryContainer
                        else -> colors.surfaceContainer
                    },
                    contentColor = when {
                        isEquals -> Color.White
                        isOperator -> colors.primary
                        else -> colors.onSurface
                    },
                    border = when {
                        active -> BorderStroke(2.dp, colors.secondary)
                        isEquals -> null
                        else -> BorderStroke(1.dp, colors.outlineVariant)
                    },
                    shadowElevation = if (isEquals) 2.dp else 0.dp,
                ) {
                    Box(
                        modifier = if (isEquals) Modifier.background(equalsBrush, RoundedCornerShape(18.dp)) else Modifier,
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            keyLabel,
                            modifier = if (keyDescription != null) {
                                Modifier.semantics { contentDescription = keyDescription }
                            } else Modifier,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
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
                val signLabel = stringResource(R.string.util_toggle_sign)
                TextButton(
                    onClick = {
                        val toggled = if (value.startsWith("-")) value.drop(1) else "-$value"
                        onChange(toggled.take(24))
                    },
                    modifier = Modifier.testTag("${testTag}_sign").semantics { contentDescription = signLabel },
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
                        CatalogIcon(PingMeeIcons.Expand, null, Modifier.size(20.dp), colors.onSurfaceVariant)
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

private fun converterCategoryLabel(category: String): Int = when (category) {
    "Length" -> R.string.util_length
    "Area" -> R.string.util_area
    "Volume" -> R.string.util_volume
    "Mass" -> R.string.util_mass
    "Temperature" -> R.string.util_temperature
    "Speed" -> R.string.util_speed
    "Time" -> R.string.util_time
    "Data" -> R.string.util_data
    else -> error("Unknown converter category: $category")
}

@Composable
private fun UnitConverter() {
    var category by rememberSaveable { mutableStateOf("Length") }
    var from by rememberSaveable { mutableStateOf("cm") }
    var to by rememberSaveable { mutableStateOf("in") }
    var amount by rememberSaveable { mutableStateOf("100") }
    val colors = MaterialTheme.colorScheme

    var catOpen by rememberSaveable { mutableStateOf(false) }
    var fromOpen by rememberSaveable { mutableStateOf(false) }
    var toOpen by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.pm_category), style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
        Box(Modifier.fillMaxWidth()) {
            Surface(
                onClick = { catOpen = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainer,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RulerGlyph(color = colors.secondary)
                    Text(
                        stringResource(converterCategoryLabel(category)),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    CatalogIcon(PingMeeIcons.Expand, null, Modifier.size(20.dp), colors.onSurfaceVariant)
                }
            }
            DropdownMenu(expanded = catOpen, onDismissRequest = { catOpen = false }) {
                converterUnits.forEach { (name, units) ->
                    DropdownMenuItem(
                        modifier = Modifier.testTag("unit_category_$name"),
                        text = { Text(stringResource(converterCategoryLabel(name))) },
                        onClick = {
                            catOpen = false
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
        }

        val locale = LocalConfiguration.current.locales[0]
        val narrowLayout = (LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale) < 360f
        val unitOptions = converterUnits.getValue(category).keys.toList()
        Text(stringResource(R.string.util_from), style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
        val fromDropdown: @Composable (Modifier) -> Unit = { boxModifier ->
            Box(boxModifier) {
                Surface(
                    onClick = { fromOpen = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainer,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(from, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        CatalogIcon(PingMeeIcons.Expand, null, Modifier.size(20.dp), colors.onSurfaceVariant)
                    }
                }
                DropdownMenu(expanded = fromOpen, onDismissRequest = { fromOpen = false }) {
                    unitOptions.forEach { opt ->
                        DropdownMenuItem(text = { Text(opt) }, onClick = { fromOpen = false; from = opt })
                    }
                }
            }
        }
        val amountField: @Composable (Modifier) -> Unit = { boxModifier ->
            Box(boxModifier) {
                DecimalField(stringResource(R.string.util_amount), amount, "unit_amount_input", allowNegative = category == "Temperature") { amount = it }
            }
        }
        if (narrowLayout) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                fromDropdown(Modifier.fillMaxWidth())
                amountField(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                fromDropdown(Modifier.weight(1f))
                amountField(Modifier.weight(0.75f))
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HorizontalDivider(Modifier.weight(1f), color = colors.outlineVariant)
            val swapLabel = stringResource(R.string.util_swap)
            Surface(
                onClick = {
                    val old = from
                    from = to
                    to = old
                },
                modifier = Modifier.size(48.dp).testTag("unit_swap_button").semantics { contentDescription = swapLabel },
                shape = RoundedCornerShape(14.dp),
                color = colors.primaryContainer,
                contentColor = colors.primary,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("⇅", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            HorizontalDivider(Modifier.weight(1f), color = colors.outlineVariant)
        }

        Text(stringResource(R.string.util_to), style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
        Box(Modifier.fillMaxWidth()) {
            Surface(
                onClick = { toOpen = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainer,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(to, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    CatalogIcon(PingMeeIcons.Expand, null, Modifier.size(20.dp), colors.onSurfaceVariant)
                }
            }
            DropdownMenu(expanded = toOpen, onDismissRequest = { toOpen = false }) {
                unitOptions.forEach { opt ->
                    DropdownMenuItem(text = { Text(opt) }, onClick = { toOpen = false; to = opt })
                }
            }
        }

        val parsedAmount = parseDecimalInput(amount)
        val result = convertUnit(parsedAmount ?: Double.NaN, category, from, to)
        val overflow = (parsedAmount != null && parsedAmount >= 0.0 && !result.isFinite()) ||
            (parsedAmount == null && isDecimalSyntax(amount) && !amount.trim().startsWith("-"))
        val unitFormatted = if (result.isFinite()) {
            "${formatLocalizedCalcOutput(displayNumber(result), locale, preserveTrailing = false)} $to"
        } else "—"
        ResultDisplay(stringResource(R.string.util_result), unitFormatted, "unit_result_display")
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
                    if (from == quote.base && to == quote.quote) {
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
                date = null
                fromCache = false
                rateStale = false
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

    val locale = LocalConfiguration.current.locales[0]
    val value = parseDecimalInput(amount)?.takeIf { it >= 0.0 }
    val amountOverflow = value == null && isDecimalSyntax(amount) && !amount.trim().startsWith("-")
    val result = if (value != null && convertedRate != null) value * convertedRate else Double.NaN
    val resultOverflow = value != null && convertedRate != null && !result.isFinite()
    val currencyFormatted = if (result.isFinite()) {
        "${formatLocalizedCalcOutput(displayNumber(result), locale, preserveTrailing = false)} $to"
    } else "—"
    ResultDisplay(stringResource(R.string.util_result), currencyFormatted, "currency_result_display")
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
    val prettyDate = remember(date, locale) { formatQuoteDate(date, locale) }
    Text(
        when {
            from == to -> stringResource(R.string.util_same)
            manual.isNotBlank() -> if (convertedRate != null) stringResource(R.string.util_offline) else stringResource(R.string.util_rate_error)
            convertedRate != null -> {
                val formattedRate = formatLocalizedCalcOutput(displayNumber(convertedRate), locale, preserveTrailing = false)
                val pairRate = "1 $from = $formattedRate $to"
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

private fun formatQuoteDate(rawIsoDate: String?, locale: Locale): String? {
    val clean = rawIsoDate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withDecimalStyle(DecimalStyle.of(locale))
            .format(LocalDate.parse(clean))
    }.getOrDefault(clean)
}
