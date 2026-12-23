package com.pingmee.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** One non-interactive static layer behind every main activity route, outside scrolling content. */
@Composable
internal fun PingMeeBackdrop() {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            Modifier.fillMaxWidth().height(320.dp)
                .drawWithCache {
                    val end = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width
                    val origin = Offset(end, 0f)
                    val halo = Brush.radialGradient(
                        listOf(colors.secondary.copy(alpha = 0.13f), colors.secondary.copy(alpha = 0f)),
                        origin, 310.dp.toPx(),
                    )
                    val stroke = Stroke(1.dp.toPx())
                    onDrawBehind {
                        drawRect(halo)
                        for (i in 1..3) {
                            drawCircle(colors.secondary.copy(alpha = 0.065f / i), (72 * i).dp.toPx(), origin, style = stroke)
                        }
                    }
                },
        )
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
