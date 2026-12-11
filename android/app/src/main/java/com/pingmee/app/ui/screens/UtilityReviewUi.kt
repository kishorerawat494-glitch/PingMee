package com.pingmee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ColumnScope
import com.pingmee.app.R
import com.pingmee.app.ui.theme.LocalPingMeeLayout
import com.pingmee.app.ui.theme.forCards

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UtilityReviewHeader(title: Int, icon: Int, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    TopAppBar(
        title = { PingMeePageHeading(stringResource(title)) },
        navigationIcon = {
            IconButton(onClick = back) {
                Icon(painterResource(R.drawable.pm_profile_back), stringResource(R.string.pm_back),
                    Modifier.graphicsLayer { scaleX = if (rtl) -1f else 1f })
            }
        },
        actions = {
            UtilityReviewIcon(icon)
            actions()
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    )
}

@Composable
internal fun UtilityReviewIcon(icon: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(35.dp).background(colors.primaryContainer, RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(19.dp), tint = colors.onPrimaryContainer)
    }
}

@Composable
internal fun UtilityReviewCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography.forCards(LocalPingMeeLayout.current.heroTextScale)
    MaterialTheme(typography = type) {
        OutlinedCard(modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
            colors = CardDefaults.outlinedCardColors(containerColor = colors.surface, contentColor = colors.onSurface),
            content = content)
    }
}
