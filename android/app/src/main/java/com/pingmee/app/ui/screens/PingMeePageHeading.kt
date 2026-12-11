package com.pingmee.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** One title size across pages. Section headings and count badges keep their own hierarchy. */
@Composable
internal fun PingMeePageHeading(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Text(
        text, modifier.semantics { heading() }, color = color,
        style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold,
        ),
    )
}
