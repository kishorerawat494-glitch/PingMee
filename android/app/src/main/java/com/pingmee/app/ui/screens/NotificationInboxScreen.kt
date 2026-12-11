package com.pingmee.app.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pingmee.app.R
import com.pingmee.app.feature.notification.NotificationInbox
import com.pingmee.app.ui.data.AccountScope
import java.text.NumberFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun NotificationInboxScreen(scope: AccountScope?, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var entries by remember(scope) { mutableStateOf<List<NotificationInbox.Item>?>(null) }
    var checked by remember(scope) { mutableStateOf(false) }
    LaunchedEffect(scope, lifecycle, context) {
        if (scope == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (true) {
                    entries = withContext(Dispatchers.IO) { NotificationInbox.read(context, scope.owner, scope.binding) }
                    checked = true
                    delay(2_000)
                }
            } finally {
                entries = null
                checked = false
            }
        }
    }
    val values = entries
    val locale = LocalConfiguration.current.locales[0]
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.pm_back)) }
        PingMeePageHeading(stringResource(R.string.pm_home_notifications))
        Spacer(Modifier.height(16.dp))
        if (values == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (checked || scope == null) Text(stringResource(R.string.pm_action_unavailable_refresh_and_try_again))
                else CircularProgressIndicator()
            }
        } else {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(NumberFormat.getIntegerInstance(locale).format(values.size.toLong()),
                        style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.pm_inbox_active_on_device),
                        style = MaterialTheme.typography.titleMedium)
                }
            }
            if (values.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.pm_inbox_no_active_notifications),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 16.dp)
                ) {
                    items(values, key = { it.key() }) { item ->
                        OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                if (item.family()) Text(stringResource(R.string.pm_family_reminders_header),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(item.title(), style = MaterialTheme.typography.titleMedium)
                                val date = Date(item.postedAt())
                                Text("${DateFormat.getMediumDateFormat(context).format(date)} · ${DateFormat.getTimeFormat(context).format(date)}",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
