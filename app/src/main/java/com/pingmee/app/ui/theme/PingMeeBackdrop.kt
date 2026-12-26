package com.pingmee.app.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Stable visual routes; no user data, localized labels, or network assets. */
internal enum class PageBackdrop {
    BASE, HOME, TASKS, PLANNER, EVENTS, FAMILY, INBOX, PROFILE, SETTINGS,
    UTILITIES, NOTES, TODO, CALCULATOR, HABITS, FOCUS, EXPENSES,
    WELCOME, SETUP, ACCOUNT, VOICE, ALARM, FORM,
}

internal fun backdropForNavigation(screen: String, checklistOnly: Boolean = false): PageBackdrop =
    when (screen) {
        "Home" -> PageBackdrop.HOME
        "Tasks" -> PageBackdrop.TASKS
        "Planner" -> PageBackdrop.PLANNER
        "Occasions", "Events" -> PageBackdrop.EVENTS
        "Inbox" -> PageBackdrop.INBOX
        "Notes" -> if (checklistOnly) PageBackdrop.TODO else PageBackdrop.NOTES
        "Calculator" -> PageBackdrop.CALCULATOR
        "Habits" -> PageBackdrop.HABITS
        "Focus" -> PageBackdrop.FOCUS
        "Expenses" -> PageBackdrop.EXPENSES
        else -> PageBackdrop.HOME
    }

/** Neutral edge-to-edge layer; each actual page owns its decorative viewport layer. */
@Composable
internal fun PingMeeBackdrop() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
}

/**
 * Cached, non-interactive background artwork. Geometry uses viewport fractions,
 * mirrors in RTL, and keeps contours close to the edges. The only background
 * motion is a short entry reveal; ordinary recompositions and scrolls do not
 * restart it. No competing animation on the urgent alarm screen.
 */
@Composable
internal fun Modifier.pingMeePageBackdrop(
    style: PageBackdrop,
    base: Color = MaterialTheme.colorScheme.background,
): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val reducedMotion = !ValueAnimator.areAnimatorsEnabled()
    val animate = !reducedMotion && style != PageBackdrop.BASE && style != PageBackdrop.ALARM
    val reveal = remember(style, animate) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(style, animate) {
        if (animate) reveal.animateTo(1f, tween(400, easing = FastOutSlowInEasing))
        else reveal.snapTo(1f)
    }
    // Use contrast-safe matte shades rather than layering translucent saturated
    // primary colors behind text. Even fully overlapping decorative paths
    // remain readable against the theme's onSurfaceVariant color.
    val ink = if (style == PageBackdrop.ALARM) Color(0xFFE1B9CF)
        else if (dark) Color(0xFF574273) else Color(0xFFE7D9F1)
    val accent = if (style == PageBackdrop.ALARM) Color(0xFFFFD9AE) else colors.primary
    val warmMotif = if (dark) Color(0xFF58452E) else Color(0xFFFFF0DB)
    val tint = if (dark) 0.32f else 0.38f
    return drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val rtl = layoutDirection == LayoutDirection.Rtl
        fun x(f: Float) = (if (rtl) 1f - f else f) * w
        fun y(f: Float) = f * h
        fun p(xf: Float, yf: Float) = Offset(x(xf), y(yf))
        fun path(block: Path.() -> Unit) = Path().apply(block)
        // Large top corner curves, fine contour lines, and quiet bottom wave.
        fun corner(i: Int) = path {
            val o = i * 0.085f
            moveTo(x(0.28f + o), y(0f))
            cubicTo(x(0.58f + o), y(0.025f), x(0.70f + o), y(0.16f), x(1f), y(0.20f + o))
            lineTo(x(1f), y(0f))
            close()
        }
        fun wave(i: Int) = path {
            val o = i * 0.034f
            moveTo(x(0f), y(0.88f + o))
            cubicTo(x(0.23f), y(0.82f + o), x(0.46f), y(0.99f - o), x(0.72f), y(0.93f + o))
            cubicTo(x(0.82f), y(0.90f + o), x(0.92f), y(0.83f + o), x(1f), y(0.86f + o))
            lineTo(x(1f), y(1f)); lineTo(x(0f), y(1f)); close()
        }
        fun contour(i: Int) = path {
            val t = i * 0.029f
            moveTo(x(0.84f + t), y(0f))
            cubicTo(x(0.54f + t), y(0.13f), x(1.04f + t), y(0.25f), x(0.89f + t), y(0.41f))
        }
        fun oppositeContour(i: Int) = path {
            val t = i * 0.027f
            moveTo(x(0.10f - t), y(1f))
            cubicTo(x(0.38f - t), y(0.94f), x(-0.08f - t), y(0.79f), x(0.09f - t), y(0.63f))
        }
        fun inboxRipple(i: Int) = path {
            val t = i * 0.025f
            moveTo(x(0f), y(0.035f + t))
            cubicTo(x(0.31f), y(0.16f + t), x(0.68f), y(0.015f + t), x(1f), y(0.09f + t))
        }
        fun paperLine(i: Int) = path {
            val t = i * 0.028f
            moveTo(x(0.66f), y(0.15f + t))
            lineTo(x(1f), y(0.01f + t))
        }
        fun arch(i: Int) = path {
            val t = i * 0.075f
            moveTo(x(0.12f - t), y(0.26f))
            cubicTo(x(0.12f - t), y(0.0f - t), x(0.88f + t), y(0.0f - t), x(0.88f + t), y(0.26f))
        }
        fun topography(i: Int) = path {
            val t = i * 0.024f
            moveTo(x(0.52f + t), 0f)
            cubicTo(x(0.64f + t), y(0.14f), x(0.70f + t), y(0.03f), x(0.80f + t), y(0.105f))
            cubicTo(x(0.90f + t), y(0.16f), x(0.95f + t), y(0.12f), x(1f), y(0.24f + t))
        }
        val corners = (0..2).map(::corner)
        val waves = (0..2).map(::wave)
        val contours = (0..5).map(::contour)
        val opposite = (0..4).map(::oppositeContour)
        val ripples = (0..4).map(::inboxRipple)
        val paper = (0..5).map(::paperLine)
        val arches = (0..2).map(::arch)
        val topology = (0..5).map(::topography)
        val stroke = Stroke(1.dp.toPx())
        val wideStroke = Stroke(2.dp.toPx())
        val shortEdge = minOf(w, h)
        val mainBrush = if (style == PageBackdrop.ALARM) {
            Brush.verticalGradient(listOf(Color(0xFF361A45), Color(0xFF251136), Color(0xFF18072C)))
        } else if (dark) {
            Brush.verticalGradient(listOf(colors.surfaceContainerLow, base, base))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFFFFBF9), base, colors.primaryContainer.copy(alpha = 1f)))
        }
        val glow = Brush.radialGradient(
            listOf(ink.copy(alpha = if (style == PageBackdrop.ALARM) 0.22f else tint),
                ink.copy(alpha = 0f)),
            center = if (style == PageBackdrop.ALARM) p(0.5f, 0.40f) else p(0.98f, 0.06f),
            radius = (if (style == PageBackdrop.ALARM) shortEdge * 0.78f else shortEdge * 0.72f).coerceAtLeast(1f),
        )
        onDrawBehind {
            drawRect(mainBrush)
            val amount = reveal.value.coerceIn(0f, 1f)
            val a = 0.55f + 0.45f * amount
            fun toned(alpha: Float) = ink.copy(alpha = (alpha * a * (if (style == PageBackdrop.ALARM) 1f else 3.2f)).coerceIn(0f, 0.65f))
            drawRect(glow, alpha = a)
            // A few dp of settling rather than perpetual motion. Cached shapes
            // remain static and the readable base stays in place.
            translate(top = (1f - amount) * 6.dp.toPx()) {
                when (style) {
                    PageBackdrop.BASE -> Unit
                    PageBackdrop.HOME -> {
                        corners.forEachIndexed { i, it -> drawPath(it, toned(0.07f + i * 0.035f)) }
                    }
                    PageBackdrop.TASKS -> {
                        contours.forEach { drawPath(it, toned(0.13f), style = stroke) }
                        opposite.forEach { drawPath(it, toned(0.10f), style = stroke) }
                    }
                    PageBackdrop.PLANNER, PageBackdrop.CALCULATOR -> {
                        // Only the corner of the page carries the precision grid.
                        for (i in 0..5) {
                            val gx = 0.65f + i * 0.07f
                            drawLine(toned(0.10f), p(gx, 0f), p(gx, 0.15f), 1.dp.toPx())
                            val gy = i * 0.027f
                            drawLine(toned(0.10f), p(0.65f, gy), p(1f, gy), 1.dp.toPx())
                        }
                        if (style == PageBackdrop.CALCULATOR) {
                            drawCircle(toned(0.13f), shortEdge * 0.19f, p(0.91f, 0.075f), style = stroke)
                        } else {
                            for (i in 0..4) drawCircle(toned(0.16f), 1.25.dp.toPx(), p(0.65f + i * 0.07f, 0.054f))
                        }
                    }
                    PageBackdrop.EVENTS -> {
                        for (i in 1..5) {
                            drawCircle(toned(0.085f), shortEdge * (0.14f + i * 0.095f), p(1f, 0f), style = wideStroke)
                        }
                        drawCircle(warmMotif.copy(alpha = 0.10f * a), shortEdge * 0.20f, p(1f, 0f))
                    }
                    PageBackdrop.FAMILY -> {
                        arches.forEachIndexed { i, it -> drawPath(it, toned(0.11f - i * 0.02f), style = wideStroke) }
                        corners.take(2).forEach { drawPath(it, toned(0.085f)) }
                    }
                    PageBackdrop.INBOX -> ripples.forEach { drawPath(it, toned(0.12f), style = stroke) }
                    PageBackdrop.PROFILE -> {
                        arches.forEach { drawPath(it, toned(0.12f), style = Stroke(8.dp.toPx())) }
                    }
                    PageBackdrop.SETTINGS, PageBackdrop.FORM, PageBackdrop.ACCOUNT -> {
                        corners.take(2).forEachIndexed { i, it -> drawPath(it, toned(0.07f + i * 0.035f)) }
                    }
                    PageBackdrop.UTILITIES -> corners.forEach { drawPath(it, toned(0.085f)) }
                    PageBackdrop.NOTES, PageBackdrop.TODO -> {
                        paper.forEach { drawPath(it, toned(0.10f), style = stroke) }
                        if (style == PageBackdrop.TODO) for (i in 0..3) {
                            drawCircle(toned(0.13f), 2.dp.toPx(), p(0.93f, 0.08f + i * 0.034f))
                        }
                    }
                    PageBackdrop.HABITS -> for (row in 0..4) for (col in 0..4) {
                        drawCircle(toned(0.08f + row * 0.02f), 2.dp.toPx(),
                            p(0.74f + col * 0.055f, 0.035f + row * 0.026f))
                    }
                    PageBackdrop.FOCUS -> for (i in 1..6) {
                        drawCircle(toned(0.055f + i * 0.008f), shortEdge * (0.17f + i * 0.09f),
                            p(0.5f, 0.40f), style = wideStroke)
                    }
                    PageBackdrop.EXPENSES -> topology.forEach { drawPath(it, toned(0.13f), style = stroke) }
                    PageBackdrop.WELCOME -> {
                        drawCircle(warmMotif.copy(alpha = if (dark) 0.12f else 0.09f), shortEdge * 0.27f, p(0.5f, 0.69f))
                        arches.forEach { drawPath(it, toned(0.08f), style = wideStroke) }
                    }
                    PageBackdrop.SETUP -> arches.take(2).forEach { drawPath(it, toned(0.075f), style = Stroke(6.dp.toPx())) }
                    PageBackdrop.VOICE -> {
                        // No animated decoration competes with real audio waveform.
                        corners.take(2).forEach { drawPath(it, toned(0.065f)) }
                    }
                    PageBackdrop.ALARM -> {
                        for (i in 1..4) drawCircle(accent.copy(alpha = 0.045f), shortEdge * (0.16f + i * 0.115f),
                            p(0.5f, 0.40f), style = wideStroke)
                    }
                }
                if (style != PageBackdrop.BASE) waves.forEachIndexed { i, it ->
                    drawPath(it, toned(if (style == PageBackdrop.ALARM) 0.055f + i * 0.025f else 0.065f + i * 0.025f))
                }
            }
        }
    }
}

/** Static echo of the background rings on the high-contrast reminder surface. */
internal fun Modifier.reminderBackdrop() = background(ActionGradient).drawWithCache {
    val origin = Offset(if (layoutDirection == LayoutDirection.Rtl) 0f else size.width, size.height)
    val stroke = Stroke(1.dp.toPx())
    onDrawBehind {
        for (i in 1..4) {
            drawCircle(Color.White.copy(alpha = 0.09f), (36 * i).dp.toPx(), origin, style = stroke)
        }
    }
}
