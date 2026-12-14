package com.pingmee.app.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontFamily
import com.pingmee.app.data.AccountDeletionState
import com.pingmee.app.data.AccountDeletionStatus
import com.pingmee.app.data.AuthManager
import com.pingmee.app.data.FamilyGroup
import com.pingmee.app.data.FamilyMember
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    profile: AuthManager.Profile,
    onBack: () -> Unit,
    onSaveProfile: suspend (String, String, String?) -> AuthManager.Profile,
    onLoadDeletionStatus: suspend () -> AccountDeletionStatus?,
    loadOwnedFamilies: suspend () -> Map<FamilyGroup, List<FamilyMember>>,
    onRequestDeletionWithPassword: suspend (String, Map<String, String>) -> AccountDeletionStatus,
    onGoogleReauthenticate: (Map<String, String>) -> Unit,
    modifier: Modifier = Modifier,
    email: String? = null,
    deletionRefreshKey: Int = 0,
) {
    val scope = rememberCoroutineScope()
    var current by remember(profile) { mutableStateOf(profile) }
    var editing by rememberSaveable(profile.userId) { mutableStateOf(false) }
    var name by rememberSaveable(profile.userId) { mutableStateOf("") }
    var country by rememberSaveable(profile.userId) { mutableStateOf("") }
    var phone by rememberSaveable(profile.userId) { mutableStateOf("") }
    var saving by remember(profile.userId) { mutableStateOf(false) }
    var profileMessage by rememberSaveable(profile.userId) { mutableStateOf<Int?>(null) }

    var receipt by remember(profile.userId) { mutableStateOf<AccountDeletionStatus?>(null) }
    var loading by remember(profile.userId) { mutableStateOf(true) }
    var statusFailed by remember(profile.userId) { mutableStateOf(false) }
    var refresh by rememberSaveable(profile.userId) { mutableIntStateOf(0) }
    var confirmDeletion by rememberSaveable(profile.userId) { mutableStateOf(false) }

    LaunchedEffect(profile.userId, refresh, deletionRefreshKey) {
        loading = true
        statusFailed = false
        try {
            receipt = onLoadDeletionStatus()
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            statusFailed = true
        } finally {
            loading = false
        }
    }

    fun back() {
        if (saving) return
        if (editing) {
            editing = false
            profileMessage = null
        } else {
            onBack()
        }
    }

    BackHandler { back() }
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = ::back, enabled = !saving) { Text(stringResource(R.string.auth_back)) }
            Text(if (editing) stringResource(R.string.account_ui_edit) else stringResource(R.string.account_ui_profile), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif)
            if (editing) {
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                OutlinedTextField(
                    name, { name = it.take(60) }, Modifier.fillMaxWidth(), enabled = !saving, singleLine = true,
                    label = { Text(stringResource(R.string.auth_name)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    country, { country = it.filter(Char::isLetter).take(2) }, Modifier.fillMaxWidth(),
                    enabled = !saving, singleLine = true, label = { Text(stringResource(R.string.auth_country)) },
                    supportingText = { Text(stringResource(R.string.auth_country_hint)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    phone, { phone = it.take(20) }, Modifier.fillMaxWidth(), enabled = !saving, singleLine = true,
                    label = { Text(stringResource(R.string.auth_phone)) }, supportingText = { Text(stringResource(R.string.auth_phone_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                )
                Button(
                    onClick = {
                        saving = true
                        profileMessage = null
                        scope.launch {
                            try {
                                current = onSaveProfile(name, country, phone.ifBlank { null })
                                editing = false
                                profileMessage = R.string.account_ui_saved
                            } catch (failure: CancellationException) {
                                throw failure
                            } catch (_: IllegalArgumentException) {
                                profileMessage = R.string.account_ui_check
                            } catch (_: Exception) {
                                profileMessage = R.string.account_ui_failed
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = !saving && name.isNotBlank() && country.length == 2,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (saving) stringResource(R.string.pm_saving) else stringResource(R.string.pm_save)) }
            } else {
                AccountSummary(current.displayName, email ?: stringResource(R.string.account_ui_pingmee_id, current.userId))
                Text(stringResource(R.string.account_ui_details), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                ProfileDetail(stringResource(R.string.account_ui_country), current.countryCode)
                ProfileDetail(stringResource(R.string.account_ui_phone), current.phoneNumber)
                TextButton(onClick = {
                    name = current.displayName
                    country = current.countryCode.orEmpty()
                    phone = current.phoneNumber.orEmpty()
                    profileMessage = null
                    editing = true
                }) { Text(stringResource(R.string.account_ui_edit)) }
            }
            profileMessage?.let {
                Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (editing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (!editing) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.account_ui_deletion), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                when {
                    loading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(R.string.account_ui_checking))
                    }
                    statusFailed -> Text(
                        stringResource(R.string.account_ui_status_error),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                    )
                    receipt == null -> Text(
                        stringResource(R.string.account_ui_deletion_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> DeletionReceipt(checkNotNull(receipt))
                }
                if (!loading && !statusFailed && receipt?.state != AccountDeletionState.IN_REVIEW) {
                    TextButton(onClick = { confirmDeletion = true }) {
                        Text(if (receipt == null) stringResource(R.string.account_ui_request) else stringResource(R.string.account_ui_review), color = MaterialTheme.colorScheme.error)
                    }
                }
                if (!loading && (statusFailed || receipt != null)) {
                    TextButton(onClick = { refresh++ }) { Text(stringResource(R.string.account_ui_refresh)) }
                }
            }
        }
    }
    if (confirmDeletion) {
        ConfirmDeletionDialog(
            loadOwnedFamilies = loadOwnedFamilies,
            onCancel = { confirmDeletion = false },
            onRequest = { password, plan ->
                receipt = onRequestDeletionWithPassword(password, plan)
                confirmDeletion = false
            },
            onGoogle = {
                confirmDeletion = false
                onGoogleReauthenticate(it)
            },
        )
    }
}

@Composable
internal fun AccountSummary(name: String, detail: String) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.size(56.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                Box(contentAlignment = Alignment.Center) {
                    val initial = name.trim().firstOrNull()?.takeIf { it.isLetterOrDigit() }?.uppercase() ?: "P"
                    Text(initial, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.titleLarge)
                Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ProfileDetail(label: String, value: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text(value?.takeIf(String::isNotBlank) ?: stringResource(R.string.account_ui_unset), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DeletionReceipt(receipt: AccountDeletionStatus) {
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .format(receipt.requestedAt.atZone(ZoneId.systemDefault()))
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            when (receipt.state) {
                AccountDeletionState.PENDING -> stringResource(R.string.account_ui_submitted)
                AccountDeletionState.IN_REVIEW -> stringResource(R.string.account_ui_reviewing)
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(stringResource(R.string.account_ui_requested, date),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val deletionPlanSaver = listSaver<Map<String, String>, String>(
    save = { map -> map.entries.flatMap { listOf(it.key, it.value) } },
    restore = { flat -> flat.chunked(2).associate { it[0] to it[1] } },
)

@Composable
private fun ConfirmDeletionDialog(
    loadOwnedFamilies: suspend () -> Map<FamilyGroup, List<FamilyMember>>,
    onCancel: () -> Unit,
    onRequest: suspend (String, Map<String, String>) -> Unit,
    onGoogle: (Map<String, String>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var accepted by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var groups by remember { mutableStateOf<Map<FamilyGroup, List<FamilyMember>>?>(null) }
    var reloadKey by rememberSaveable { mutableIntStateOf(0) }
    var plan by rememberSaveable(stateSaver = deletionPlanSaver) { mutableStateOf(emptyMap()) }
    LaunchedEffect(reloadKey) {
        failed = false
        try { groups = loadOwnedFamilies() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    val ready = groups?.keys?.all { it.id in plan } == true

    AlertDialog(
        onDismissRequest = { if (!working) onCancel() },
        title = { Text(stringResource(R.string.account_ui_confirm)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.account_ui_verify))
                if ((groups == null && !failed) || working) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (groups == null && !failed) Text(stringResource(R.string.account_ui_ownership))
                groups?.forEach { (group, members) ->
                    Text(group.label, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.account_ui_options))
                    val options = members.map { it.id to stringResource(R.string.account_ui_transfer, it.displayName) } + ("dissolve" to stringResource(R.string.account_ui_remove))
                    Column(Modifier.selectableGroup()) {
                        options.forEach { (id, label) ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                    selected = plan[group.id] == id,
                                    enabled = !working,
                                    role = Role.RadioButton,
                                ) {
                                    plan = plan + (group.id to id)
                                    accepted = false
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.RadioButton(plan[group.id] == id, onClick = null)
                                Text(label, Modifier.padding(10.dp))
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(accepted, enabled = ready && !working, role = Role.Checkbox) { accepted = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = accepted, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                    Text(stringResource(R.string.account_ui_accept))
                }
                OutlinedTextField(
                    password, { password = it.take(128) }, Modifier.fillMaxWidth(),
                    enabled = accepted && !working, singleLine = true, label = { Text(stringResource(R.string.account_ui_password)) },
                    trailingIcon = {
                        TextButton(onClick = { passwordVisible = !passwordVisible }, enabled = accepted && !working) {
                            Text(if (passwordVisible) stringResource(R.string.auth_hide) else stringResource(R.string.auth_show))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                )
                TextButton(onClick = { onGoogle(plan) }, enabled = accepted && ready && !working) { Text(stringResource(R.string.account_ui_google)) }
                if (failed) {
                    Text(
                        stringResource(R.string.account_ui_error),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (groups == null) {
                        TextButton(onClick = { reloadKey++ }, enabled = !working) {
                            Text(stringResource(R.string.voice_retry))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    working = true
                    failed = false
                    val secret = password
                    password = ""
                    scope.launch {
                        try {
                            onRequest(secret, plan)
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            working = false
                        }
                    }
                },
                enabled = accepted && ready && password.isNotEmpty() && !working,
            ) { Text(if (working) stringResource(R.string.account_ui_sending) else stringResource(R.string.account_ui_send)) }
        },
        dismissButton = { TextButton(onClick = onCancel, enabled = !working) { Text(stringResource(R.string.pm_cancel)) } },
    )
}
