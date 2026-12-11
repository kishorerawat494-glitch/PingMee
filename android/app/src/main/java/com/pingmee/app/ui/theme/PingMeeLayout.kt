package com.pingmee.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/** Responsive sizing in dp; Android still owns the density and font scale. */
internal data class PingMeeLayout(
    val contentMax: Float,
    val homeGutter: Float,
    val bottomBarMax: Float,
    val reminderMinHeight: Float,
    val emptyReminderMinHeight: Float,
    val reminderArtwork: Float,
    val summaryMinHeight: Float,
    val shortcutMinHeight: Float,
    val eventCardMinHeight: Float,
    val heroTextScale: Float,
    val summaryTextScale: Float,
    val shortcutTextScale: Float,
    val eventCardTextScale: Float,
    val summaryColumns: Int = 2,
) {
    companion object {
        private fun typeScale(cardWidth: Float, referenceWidth: Float): Float =
            (cardWidth / referenceWidth).coerceIn(.94f, 1.24f)

        fun forWidth(width: Float): PingMeeLayout {
            val available = width.takeIf { it.isFinite() && it > 0f } ?: 390f
            val contentCap = when {
                available >= 840f -> 640f
                available >= 600f -> 560f
                else -> 540f
            }
            val content = available.coerceAtMost(contentCap)
            val gutter = (content * .027f).coerceIn(9f, 18f)
            val heroWidth = content - 2f * gutter
            val twoColumnWidth = (heroWidth - 8f) / 2f
            val threeColumnWidth = (heroWidth - 12f) / 3f
            return PingMeeLayout(
                contentMax = contentCap,
                homeGutter = gutter,
                bottomBarMax = if (available >= 600f) 440f else 374f,
                reminderMinHeight = (heroWidth * .46f).coerceIn(158f, 216f),
                emptyReminderMinHeight = (heroWidth * .33f).coerceIn(112f, 154f),
                reminderArtwork = (heroWidth * .228f).coerceIn(66f, 104f),
                summaryMinHeight = (twoColumnWidth * .49f).coerceIn(74f, 112f),
                shortcutMinHeight = (threeColumnWidth * .68f).coerceIn(74f, 112f),
                eventCardMinHeight = (twoColumnWidth * .41f).coerceIn(65f, 107f),
                heroTextScale = typeScale(heroWidth, 367f),
                summaryTextScale = typeScale(twoColumnWidth, 180f),
                shortcutTextScale = typeScale(threeColumnWidth, 118f),
                eventCardTextScale = typeScale(twoColumnWidth, 177f),
            )
        }
    }
}

internal val LocalPingMeeLayout = staticCompositionLocalOf { PingMeeLayout.forWidth(390f) }
