package com.pingmee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.R
import com.pingmee.app.feature.family.alarm.FamilyPushSettings.Status
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.AppData
import com.pingmee.app.ui.data.ProfileDetails
import java.util.Locale
import java.time.ZoneId

private enum class ProfilePanel { Photo, Edit, Account, Privacy, Appearance, Language, Voice, SignIn, Create }
private enum class ProfileConfirm { RemovePhoto, DeleteAccount, Logout, CloudVoice, FamilyPush }
private val heroShape = RoundedCornerShape(23.dp)
private val panelShape = RoundedCornerShape(18.dp)
private val heroText = Color(0xFFFDF3FF)
private val heroMuted = Color(0xFFEBD8F2)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    data: AppData?, prefs: NativeRoot.Prefs, message: NativeRoot.AccountMessage,
    model: NativeRoot.Model, back: () -> Unit
) {
    val context = LocalContext.current
    val displayLocale = LocalConfiguration.current.locales[0]
    val localeTags = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val palette = pingMeePalette(prefs.dark)
    val canvas = if (prefs.dark) Color(0xFF1D1425) else Color(0xFFFAF8FC)
    val outline = if (prefs.dark) Color(0xFF493450) else Color(0xFFE9DFEE)
    val account = data?.takeIf { it.signedIn }
    val photo = LocalProfilePhoto.current
    var panel by rememberSaveable { mutableStateOf<ProfilePanel?>(null) }
    var confirm by remember(data?.scope) { mutableStateOf<ProfileConfirm?>(null) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var draft by remember(account?.scope) { mutableStateOf(ProfileDetails(languageTag = "en")) }
    var code by remember { mutableStateOf("") }
    val authPanel = panel == ProfilePanel.Account || panel == ProfilePanel.SignIn || panel == ProfilePanel.Create
    val isCreating = panel == ProfilePanel.Create
    val signingIn = panel == ProfilePanel.SignIn && message.signingIn
    LaunchedEffect(message.signingIn) {
        if (!message.signingIn && panel == ProfilePanel.SignIn) password = ""
    }
    val profileTitle = stringResource(R.string.pm_profile_title)

    LaunchedEffect(account?.scope) {
        if (account != null && (panel == ProfilePanel.Account || panel == ProfilePanel.SignIn || panel == ProfilePanel.Create)) {
            val requested = account.profile.languageTag.takeIf { tag -> appLanguageChoices.any { it.first == tag } }
                ?: draft.languageTag.takeIf { isCreating && appLanguageChoices.any { option -> option.first == it } }
            panel = null
            email = ""
            password = ""
            code = ""
            if (requested != null) AppLocale.set(context, requested)
        }
        if (account == null && (panel == ProfilePanel.Photo || panel == ProfilePanel.Privacy || panel == ProfilePanel.Edit)) panel = null
    }
    fun changeAuth(next: ProfilePanel) {
        model.dismissWrongCredentials()
        password = ""
        confirmation = ""
        code = ""
        panel = next
    }

    Column(Modifier.fillMaxSize().background(canvas)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
        Box(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Surface(Modifier.align(Alignment.CenterStart), shape = RoundedCornerShape(14.dp),
                color = palette.paper, border = BorderStroke(1.dp, outline)) {
                IconButton(onClick = back) {
                    Icon(painterResource(R.drawable.pm_profile_back), stringResource(R.string.pm_back), tint = palette.ink)
                }
            }
            PingMeePageHeading(profileTitle, Modifier.padding(horizontal = 62.dp), palette.ink)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.fillMaxWidth().clip(heroShape).background(Brush.linearGradient(
                listOf(Color(0xFF281538), Color(0xFF4A246B), Color(0xFF6C359D))))) {
                Box(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 6.dp)
                    .size(54.dp).background(Color(0xFFBC86DD).copy(alpha = .19f), CircleShape))
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val changePhoto = stringResource(R.string.pm_profile_change_photo)
                        val avatarAction = if (account != null) Modifier.clip(CircleShape).clickable(
                            onClickLabel = changePhoto,
                            role = androidx.compose.ui.semantics.Role.Button,
                            onClick = { panel = ProfilePanel.Photo }
                        ) else Modifier
                        Box(avatarAction) {
                            ProfileAvatar(account?.let { it.profile.displayName.ifBlank { it.email } }.orEmpty(), 60.dp, Color(0xFFE9C9F8), Color(0xFF42205C))
                            if (account != null) {
                                Surface(Modifier.align(Alignment.BottomEnd).size(24.dp),
                                    shape = CircleShape, color = heroText) {
                                    Icon(painterResource(R.drawable.pm_profile_camera), null, Modifier.padding(5.dp), tint = Color(0xFF42205C))
                                }
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(account?.profile?.displayName?.takeIf(String::isNotBlank) ?: stringResource(if (account == null) R.string.pm_profile_make_it_yours else R.string.pm_profile_your_account),
                                color = heroText, fontFamily = homeTitle, fontSize = 17.sp)
                            Text(
                                account?.email?.takeIf(String::isNotBlank) ?: when {
                                    account != null -> stringResource(R.string.pm_signed_in)
                                    data == null -> stringResource(R.string.pm_working)
                                    !data.configured -> stringResource(R.string.pm_cloud_account_is_not_configured_in_this_build_local_re)
                                    else -> stringResource(R.string.pm_sign_in_to_use_family)
                                }, color = heroMuted, style = MaterialTheme.typography.bodySmall
                            )
                            if (account != null) Surface(shape = CircleShape, color = Color(0xFF794FA0)) {
                                Text(stringResource(R.string.pm_signed_in), Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    color = heroText, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (account != null) {
                        Button(onClick = { draft = account.profile; panel = ProfilePanel.Edit }, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(
                                containerColor = heroText.copy(alpha = .17f), contentColor = heroText)) {
                            Icon(painterResource(R.drawable.pm_profile_camera), null, Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.pm_profile_edit), fontWeight = FontWeight.Bold)
                        }
                        if (photo.pending) LinearProgressIndicator(Modifier.fillMaxWidth(), color = heroText, trackColor = heroMuted.copy(alpha = .25f))
                    } else if (data?.configured == true) {
                        Button(onClick = { changeAuth(ProfilePanel.Account) }, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(
                                containerColor = heroText, contentColor = Color(0xFF42205C))) {
                            Text(stringResource(R.string.pm_sign_in), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (message.text.isNotBlank() && panel == null) Text(message.text, color = palette.violet)
            if (account != null) {
                val country = account.profile.country.takeIf { it in Locale.getISOCountries() }?.let {
                    Locale.Builder().setRegion(it).build().getDisplayCountry(displayLocale)
                }.orEmpty()
                Surface(Modifier.fillMaxWidth(), shape = panelShape, color = palette.paper, border = BorderStroke(1.dp, outline)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.pm_profile_personal_details), fontFamily = homeTitle,
                            style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            ProfileDetailCell(R.string.pm_profile_phone_optional, account.profile.phone, Modifier.weight(1f))
                            ProfileDetailCell(R.string.pm_email, account.profile.contactEmail.ifBlank { account.email }, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            ProfileDetailCell(R.string.pm_profile_region, account.profile.region, Modifier.weight(1f))
                            ProfileDetailCell(R.string.pm_profile_country, country, Modifier.weight(1f))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProfileShortcut(R.drawable.pm_nav_family, R.string.pm_family, R.string.pm_profile_family_caption,
                        palette, outline, Modifier.weight(1f)) { model.openRoute("family") }
                    ProfileShortcut(R.drawable.pm_profile_privacy, R.string.pm_profile_account_privacy,
                        R.string.pm_profile_privacy_caption, palette, outline, Modifier.weight(1f)) { panel = ProfilePanel.Privacy }
                }
            }
            Text(stringResource(R.string.pm_profile_app_settings), color = palette.ink, fontFamily = homeTitle,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
            AlarmAccessWarnings(data, palette)
            Surface(Modifier.fillMaxWidth(), shape = panelShape, color = palette.paper, border = BorderStroke(1.dp, outline)) {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                    ProfileLine(R.drawable.pm_home_moon, R.string.pm_profile_appearance,
                        stringResource(if (prefs.dark) R.string.pm_profile_dark else R.string.pm_profile_light), palette) { panel = ProfilePanel.Appearance }
                    HorizontalDivider(Modifier.padding(start = 54.dp, end = 12.dp), color = outline)
                    ProfileLine(R.drawable.pm_profile_language, R.string.pm_app_language,
                        appLanguageName(localeTags) ?: stringResource(R.string.pm_system_default), palette,
                        modifier = Modifier.testTag("pingmee:settings:language")) { panel = ProfilePanel.Language }
                    HorizontalDivider(Modifier.padding(start = 54.dp, end = 12.dp), color = outline)
                    if (data?.notifications == false) {
                        ProfileLine(R.drawable.pm_nav_tasks_approved, R.string.pm_home_notifications,
                            stringResource(R.string.pm_enable), palette) { model.permissions() }
                        HorizontalDivider(Modifier.padding(start = 54.dp, end = 12.dp), color = outline)
                    }
                    ProfileLine(R.drawable.ic_pingmee_mic, R.string.pm_voice,
                        stringResource(R.string.pm_profile_voice_caption), palette) { panel = ProfilePanel.Voice }
                    HorizontalDivider(Modifier.padding(start = 54.dp, end = 12.dp), color = outline)
                    ProfileLine(R.drawable.pm_nav_notes, R.string.pm_app_tour, null, palette) { model.openRoute("tour") }
                }
            }
        }
    }

    val current = panel
    if (current != null && (!authPanel || (data?.configured == true && account == null))
        && (current != ProfilePanel.Photo && current != ProfilePanel.Privacy && current != ProfilePanel.Edit || account != null)) {
        val title = when (current) {
            ProfilePanel.Edit -> R.string.pm_profile_edit
            ProfilePanel.Account -> R.string.pm_profile_your_account
            ProfilePanel.Photo -> R.string.pm_profile_photo
            ProfilePanel.Privacy -> R.string.pm_profile_account_privacy
            ProfilePanel.Appearance -> R.string.pm_profile_appearance
            ProfilePanel.Language -> R.string.pm_app_language
            ProfilePanel.Voice -> R.string.pm_voice
            ProfilePanel.SignIn -> R.string.pm_sign_in
            ProfilePanel.Create -> R.string.pm_create_account
        }
        ProfileSheet(title, palette, dismiss = { model.dismissWrongCredentials(); panel = null; password = ""; code = "" }) {
            when (current) {
                ProfilePanel.Edit -> account?.let { user ->
                    Text(user.email, color = palette.quiet)
                    TextButton(onClick = { panel = ProfilePanel.Photo }) { Text(stringResource(R.string.pm_profile_change_photo)) }
                    ProfileFields(draft, { draft = it }, signup = false)
                    Button(onClick = { model.updateProfile(user.scope, draft); panel = null },
                        enabled = validProfileDraft(draft), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pm_profile_save))
                    }
                }
                ProfilePanel.Photo -> account?.let { user ->
                    Text(stringResource(R.string.pm_profile_photo_caption), color = palette.quiet)
                    photo.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (photo.pending) LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { model.profilePhoto("pick", user.scope) }, enabled = !photo.pending,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(painterResource(R.drawable.pm_profile_camera), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.pm_photo_choose))
                    }
                    if (photo.hasImage) TextButton(onClick = { confirm = ProfileConfirm.RemovePhoto }, enabled = !photo.pending) {
                        Text(stringResource(R.string.pm_photo_remove))
                    }
                    if (photo.error != null) TextButton(onClick = { model.profilePhoto("load", user.scope) }, enabled = !photo.pending) {
                        Text(stringResource(R.string.pm_retry))
                    }
                    FilledTonalButton(onClick = { panel = null }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pm_cancel)) }
                }
                ProfilePanel.Privacy -> account?.let { user ->
                    if (message.text.isNotBlank()) Text(message.text, color = palette.violet)
                    Text(user.email.ifBlank { stringResource(R.string.pm_signed_in) }, color = palette.quiet)
                    OutlinedButton(onClick = { confirm = ProfileConfirm.Logout }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pm_sign_out))
                    }
                    SettingToggle(stringResource(R.string.pm_family_push_notifications),
                        user.familyPush == Status.REGISTERED || user.familyPush == Status.PENDING,
                        { on -> if (on) confirm = ProfileConfirm.FamilyPush else model.familyPush(false) },
                        user.familyPushAvailable)
                    val status = when (user.familyPush) {
                        Status.OFF -> R.string.pm_push_off
                        Status.REGISTERED -> R.string.pm_push_registered
                        Status.PENDING -> R.string.pm_push_pending
                        Status.UNAVAILABLE -> R.string.pm_push_unavailable
                    }
                    Text(stringResource(R.string.pm_family_push_1_s, stringResource(status)), color = palette.quiet)
                    HorizontalDivider()
                    TextButton(onClick = { model.deletion(false, user.scope) }) { Text(stringResource(R.string.pm_deletion_check)) }
                    TextButton(onClick = { confirm = ProfileConfirm.DeleteAccount }) {
                        Text(stringResource(R.string.pm_deletion_request), color = MaterialTheme.colorScheme.error)
                    }
                }
                ProfilePanel.Appearance -> SettingToggle(stringResource(R.string.pm_dark_appearance), prefs.dark, model::setDark)
                ProfilePanel.Language -> {
                    Text(stringResource(R.string.pm_device_time_zone_1_s, ZoneId.systemDefault().id), color = palette.quiet)
                    Text(stringResource(R.string.pm_device_language_1_s,
                        android.content.res.Resources.getSystem().configuration.locales[0].let { it.getDisplayName(it) }), color = palette.quiet)
                    TextButton(onClick = { panel = null; AppLocale.set(context, "") }) { Text(stringResource(R.string.pm_system_default)) }
                    for ((tag, label) in appLanguageChoices) TextButton(
                        onClick = { panel = null; AppLocale.set(context, tag) },
                        modifier = Modifier.testTag("pingmee:language:$tag")) { Text(label) }
                }
                ProfilePanel.Voice -> {
                    SettingToggle(stringResource(R.string.pm_gemini_live_reminder_audio), prefs.liveConsent,
                        { on -> if (on) confirm = ProfileConfirm.CloudVoice else model.setConsent(false) },
                        account != null)
                    Text(stringResource(R.string.pm_live_mode_streams_microphone_audio_to_google_only_whil), color = palette.quiet)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Auto" to stringResource(R.string.pm_automatic), "Female" to stringResource(R.string.pm_voice_warm), "Male" to stringResource(R.string.pm_voice_clear)).forEach { (key, name) ->
                            FilterChip(selected = prefs.style == key, onClick = { model.setStyle(key) }, label = { Text(name) })
                        }
                    }
                }
                ProfilePanel.Account -> {
                    if (message.text.isNotBlank()) Text(message.text, color = palette.violet)
                    Button(onClick = { model.auth("google") }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pm_continue_with_google))
                    }
                    OutlinedButton(onClick = { changeAuth(ProfilePanel.SignIn) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pm_profile_email_sign_in))
                    }
                    OutlinedButton(onClick = { changeAuth(ProfilePanel.Create) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pm_create_account))
                    }
                }
                ProfilePanel.SignIn, ProfilePanel.Create -> {
                    if (message.text.isNotBlank()) Text(message.text, color = palette.violet)
                    OutlinedTextField(email, { email = it }, label = { Text(stringResource(R.string.pm_email)) },
                        enabled = !signingIn, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    if (message.awaitingCode) {
                        OutlinedTextField(code, { code = it.filter(Char::isDigit).take(8) },
                            label = { Text(stringResource(R.string.pm_email_verification_code)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { model.auth("verify_signup", email, code); code = "" },
                                enabled = email.isNotBlank() && code.isNotBlank()) { Text(stringResource(R.string.pm_verify_code)) }
                            TextButton(onClick = { model.auth("resend_signup", email) }, enabled = email.isNotBlank()) {
                                Text(stringResource(R.string.pm_resend))
                            }
                        }
                    } else {
                        OutlinedTextField(password, { password = it }, label = { Text(stringResource(R.string.pm_password)) },
                            enabled = !signingIn, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        if (isCreating) {
                            OutlinedTextField(confirmation, { confirmation = it },
                                label = { Text(stringResource(R.string.pm_profile_confirm_password)) }, singleLine = true,
                                modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                            if (confirmation.isNotEmpty() && confirmation != password)
                                Text(stringResource(R.string.pm_profile_password_mismatch), color = MaterialTheme.colorScheme.error)
                            ProfileFields(draft, { draft = it }, signup = true)
                        }
                        AccountSubmitButton(
                            signingIn = signingIn, creating = isCreating,
                            valid = email.isNotBlank() && password.isNotBlank() &&
                                (!isCreating || (password.length in 8..128 && password == confirmation && validProfileDraft(draft)))
                        ) {
                            if (isCreating) {
                                model.signUp(email.trim(), password, draft)
                                password = ""; confirmation = ""
                            } else model.auth("signin", email.trim(), password)
                        }
                        TextButton(onClick = { changeAuth(if (isCreating) ProfilePanel.SignIn else ProfilePanel.Create) },
                            enabled = !signingIn) {
                            Text(stringResource(if (isCreating) R.string.pm_use_an_existing_account else R.string.pm_create_an_account))
                        }
                        if (!isCreating) TextButton(onClick = { model.auth("forgot_password", email) }, enabled = !signingIn && email.isNotBlank()) {
                            Text(stringResource(R.string.pm_forgot_password))
                        }
                    }
                }
            }
        }
    }

    if (panel == ProfilePanel.SignIn && message.wrongCredentials && account == null) {
        WrongCredentialsDialog(model::dismissWrongCredentials)
    }
    confirm?.let { action ->
        val (title, prompt, button) = when (action) {
            ProfileConfirm.RemovePhoto -> Triple(R.string.pm_photo_remove, R.string.pm_photo_remove_help, R.string.pm_photo_remove)
            ProfileConfirm.DeleteAccount -> Triple(R.string.pm_deletion_request, R.string.pm_deletion_explain, R.string.pm_deletion_request)
            ProfileConfirm.Logout -> Triple(R.string.pm_sign_out_183, R.string.pm_sign_out_of_pingmee_on_this_device, R.string.pm_sign_out)
            ProfileConfirm.CloudVoice -> Triple(R.string.pm_use_cloud_voice, R.string.pm_live_mode_streams_microphone_audio_to_google_only_whil, R.string.pm_enable)
            ProfileConfirm.FamilyPush -> Triple(R.string.pm_enable_family_push, R.string.pm_register_this_device_to_receive_family_reminders_while, R.string.pm_enable)
        }
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(stringResource(title)) }, text = { Text(stringResource(prompt)) },
            confirmButton = { TextButton(onClick = {
                confirm = null
                when (action) {
                    ProfileConfirm.RemovePhoto -> account?.let { model.profilePhoto("remove", it.scope) }
                    ProfileConfirm.DeleteAccount -> account?.let { model.deletion(true, it.scope) }
                    ProfileConfirm.Logout -> { panel = null; model.auth("logout") }
                    ProfileConfirm.CloudVoice -> model.setConsent(true)
                    ProfileConfirm.FamilyPush -> model.familyPush(true)
                }
            }) { Text(stringResource(button)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.pm_cancel)) } })
    }
}

@Composable
internal fun AccountSubmitButton(signingIn: Boolean, creating: Boolean, valid: Boolean, submit: () -> Unit) {
    Button(onClick = submit, enabled = valid && !signingIn,
        modifier = Modifier.fillMaxWidth().testTag("pingmee:auth:submit")) {
        if (signingIn) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(stringResource(when {
            signingIn -> R.string.pm_signing_in_progress
            creating -> R.string.pm_create_account
            else -> R.string.pm_sign_in
        }), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
internal fun WrongCredentialsDialog(dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.pm_wrong_credentials_title)) },
        text = { Text(stringResource(R.string.pm_wrong_credentials_help)) },
        confirmButton = {
            TextButton(onClick = dismiss) { Text(stringResource(R.string.pm_retry)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ProfileSheet(title: Int, palette: HomePalette, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.paper, contentColor = palette.ink) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .imePadding().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PingMeePageHeading(stringResource(title), Modifier.weight(1f), palette.ink)
                IconButton(onClick = dismiss) {
                    Icon(painterResource(R.drawable.pm_profile_close), stringResource(R.string.pm_close), tint = palette.ink)
                }
            }
            content()
        }
    }
}

@Composable private fun ProfileShortcut(icon: Int, label: Int, detail: Int, palette: HomePalette, outline: Color,
    modifier: Modifier, action: () -> Unit) {
    Surface(onClick = action, modifier = modifier, shape = panelShape, color = palette.paper, border = BorderStroke(1.dp, outline)) {
        Column(Modifier.heightIn(min = 111.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Surface(shape = RoundedCornerShape(10.dp), color = palette.lilac) {
                    Icon(painterResource(icon), null, Modifier.padding(7.dp).size(20.dp), tint = palette.violet)
                }
                Icon(painterResource(R.drawable.pm_home_chevron), null, Modifier.size(16.dp), tint = palette.quiet)
            }
            Text(stringResource(label), color = palette.ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(detail), color = palette.quiet, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable private fun ProfileLine(icon: Int, label: Int, value: String?, palette: HomePalette,
    modifier: Modifier = Modifier, action: () -> Unit) {
    Surface(onClick = action, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = palette.paper) {
        Row(Modifier.heightIn(min = 54.dp).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(10.dp), color = palette.lilac) {
                Icon(painterResource(icon), null, Modifier.padding(7.dp).size(19.dp), tint = palette.violet)
            }
            Text(stringResource(label), Modifier.weight(1f), color = palette.ink,
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            if (value != null) Text(value, Modifier.widthIn(max = 125.dp), color = palette.quiet,
                style = MaterialTheme.typography.bodySmall)
            Icon(painterResource(R.drawable.pm_home_chevron), null, Modifier.size(15.dp), tint = palette.quiet)
        }
    }
}

@Composable private fun SettingToggle(label: String, value: Boolean, set: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(value, set, enabled = enabled)
    }
}

@Composable
private fun ProfileDetailCell(label: Int, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun validProfileDraft(draft: ProfileDetails) = draft.displayName.isNotBlank() && draft.country.isNotBlank() &&
    (draft.phone.isBlank() || draft.phone.filterNot { it in " ()-" }.matches(Regex("""\+[1-9][0-9]{6,14}"""))) &&
    (draft.contactEmail.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(draft.contactEmail.trim()).matches())

@Composable
private fun ProfileFields(draft: ProfileDetails, change: (ProfileDetails) -> Unit, signup: Boolean) {
    val locale = LocalConfiguration.current.locales[0]
    val countries = remember(locale) {
        val collator = java.text.Collator.getInstance(locale)
        Locale.getISOCountries().map { it to Locale.Builder().setRegion(it).build().getDisplayCountry(locale) }
            .sortedWith { first, second -> collator.compare(first.second, second.second) }
    }
    OutlinedTextField(draft.displayName, { change(draft.copy(displayName = it.take(60))) },
        label = { Text(stringResource(R.string.pm_profile_display_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(draft.phone, { change(draft.copy(phone = it.take(32))) },
        label = { Text(stringResource(R.string.pm_profile_phone_optional)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
    val country = countries.firstOrNull { it.first == draft.country }?.second
    ProfileChoice(R.string.pm_profile_country, country, countries) { change(draft.copy(country = it)) }
    if (signup) {
        ProfileChoice(R.string.pm_app_language, appLanguageName(draft.languageTag), appLanguageChoices) {
            change(draft.copy(languageTag = it))
        }
    } else {
        Text(stringResource(R.string.pm_profile_local_details), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(draft.region, { change(draft.copy(region = it.take(80))) },
            label = { Text(stringResource(R.string.pm_profile_region)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(draft.contactEmail, { change(draft.copy(contactEmail = it.take(320))) },
            label = { Text(stringResource(R.string.pm_profile_contact_email)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
    }
}

@Composable
private fun ProfileChoice(label: Int, value: String?, options: List<Pair<String, String>>, choose: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(label), Modifier.weight(1f))
            if (value != null) Text(value)
        }
        DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 280.dp)) {
            options.forEach { (id, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { expanded = false; choose(id) })
            }
        }
    }
}
