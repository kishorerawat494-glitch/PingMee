package com.pingmee.app.ui.auth

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.data.AccountDeletionState
import com.pingmee.app.data.AccountDeletionStatus
import com.pingmee.app.data.AuthManager
import com.pingmee.app.data.FamilyGroup
import com.pingmee.app.data.FamilyMember
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeChevron
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PROFILE_PHONE_STRIP_REGEX = Regex("[\\s\\-()]")
private val PROFILE_E164_PHONE_REGEX = Regex("\\+[1-9][0-9]{6,14}")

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
    onLoadProfilePhoto: (suspend () -> ByteArray?)? = null,
    onUploadProfilePhoto: (suspend (ByteArray) -> Unit)? = null,
    onDeleteProfilePhoto: (suspend () -> Unit)? = null,
    languageTag: String = "en",
    onLanguageChanged: (String) -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val validCountries = remember { Locale.getISOCountries().toSet() }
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
    var menuOpen by rememberSaveable(profile.userId) { mutableStateOf(false) }
    var showLanguagePicker by rememberSaveable(profile.userId) { mutableStateOf(false) }
    var showAccountInfo by rememberSaveable(profile.userId) { mutableStateOf(false) }

    val resolver = LocalContext.current.contentResolver
    var profilePhoto by remember(profile.userId) { mutableStateOf<Bitmap?>(null) }
    var photoBusy by remember(profile.userId) { mutableStateOf(false) }
    var photoError by remember(profile.userId) { mutableStateOf<String?>(null) }
    var photoRetry by remember(profile.userId) { mutableIntStateOf(0) }
    var confirmPhotoRemoval by remember(profile.userId) { mutableStateOf(false) }

    LaunchedEffect(profile.userId, photoRetry) {
        val loader = onLoadProfilePhoto ?: return@LaunchedEffect
        photoBusy = true
        photoError = null
        try {
            val bytes = loader()
            profilePhoto = if (bytes != null && bytes.isNotEmpty()) {
                withContext(Dispatchers.Default) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    require(bounds.outMimeType == "image/webp" && bounds.outWidth in 1..2048 && bounds.outHeight in 1..2048)
                    requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                }
            } else {
                null
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            photoError = "Couldn't load your profile photo."
        } finally {
            photoBusy = false
        }
    }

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

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val uploader = onUploadProfilePhoto ?: return@rememberLauncherForActivityResult
        if (uri != null) scope.launch {
            photoBusy = true
            photoError = null
            try {
                val (bitmap, bytes) = withContext(Dispatchers.IO) { prepareProfilePhoto(resolver, uri) }
                uploader(bytes)
                profilePhoto = bitmap
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: IllegalStateException) {
                photoError = failure.message ?: "This photo is too large. Please pick a smaller image."
            } catch (_: Exception) {
                photoError = "Couldn't upload your profile photo. Please try again."
            } finally {
                photoBusy = false
            }
        }
    }

    fun startEdit() {
        name = current.displayName
        country = current.countryCode.orEmpty().uppercase(Locale.ROOT)
        phone = current.phoneNumber.orEmpty()
        profileMessage = null
        editing = true
    }

    BackHandler { back() }
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PingMeeBrandBar(
                trailing = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.open_settings),
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (profilePhoto != null && onDeleteProfilePhoto != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.profile_remove_photo)) },
                                    enabled = !photoBusy,
                                    onClick = {
                                        menuOpen = false
                                        confirmPhotoRemoval = true
                                    },
                                )
                            }
                            if (onOpenSettings != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.open_settings)) },
                                    onClick = {
                                        menuOpen = false
                                        onOpenSettings()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.settings_privacy_delete_account),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    confirmDeletion = true
                                },
                            )
                        }
                    }
                },
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = { if (!saving) back() }, enabled = !saving) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.auth_back),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    if (editing) stringResource(R.string.account_ui_edit) else stringResource(R.string.account_ui_profile),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (editing) {
                val countryValid = country.length == 2 && country in validCountries
                val countryError = country.length == 2 && !countryValid
                val countryName = remember(country) {
                    if (countryValid) Locale("", country).displayCountry.takeIf { it.isNotBlank() } else null
                }
                val cleanedPhone = phone.replace(PROFILE_PHONE_STRIP_REGEX, "").trim()
                val phoneValid = cleanedPhone.isEmpty() || PROFILE_E164_PHONE_REGEX.matches(cleanedPhone)

                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(60) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !saving,
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            label = { Text(stringResource(R.string.auth_name)) },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        )
                        OutlinedTextField(
                            value = country,
                            onValueChange = { value ->
                                country = value.filter { it in 'A'..'Z' || it in 'a'..'z' }
                                    .take(2).uppercase(Locale.ROOT)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !saving,
                            singleLine = true,
                            isError = countryError,
                            shape = RoundedCornerShape(14.dp),
                            label = { Text(stringResource(R.string.auth_country)) },
                            supportingText = { Text(countryName ?: stringResource(R.string.auth_country_hint)) },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it.take(20) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !saving,
                            singleLine = true,
                            isError = cleanedPhone.isNotEmpty() && !phoneValid,
                            shape = RoundedCornerShape(14.dp),
                            label = { Text(stringResource(R.string.auth_phone)) },
                            supportingText = { Text(stringResource(R.string.auth_phone_hint)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                        )
                        PingMeeGradientPillButton(
                            text = if (saving) stringResource(R.string.pm_saving) else stringResource(R.string.pm_save),
                            enabled = !saving && name.isNotBlank() && countryValid && phoneValid,
                            onClick = {
                                saving = true
                                profileMessage = null
                                scope.launch {
                                    try {
                                        current = onSaveProfile(name.trim(), country, cleanedPhone.ifEmpty { null })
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
                        )
                        PingMeeSoftPillButton(
                            text = stringResource(R.string.pm_cancel),
                            enabled = !saving,
                            onClick = {
                                editing = false
                                profileMessage = null
                            },
                        )
                    }
                }
            } else {
                val colors = MaterialTheme.colorScheme
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.padding(bottom = 16.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Surface(
                            modifier = Modifier.size(126.dp),
                            shape = CircleShape,
                            color = colors.primaryContainer,
                            border = BorderStroke(2.dp, colors.surface),
                            shadowElevation = 2.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (profilePhoto != null) {
                                    Image(
                                        bitmap = checkNotNull(profilePhoto).asImageBitmap(),
                                        contentDescription = current.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = current.displayName,
                                        modifier = Modifier.size(60.dp),
                                        tint = colors.primary,
                                    )
                                }
                            }
                        }
                        if (onUploadProfilePhoto != null) {
                            Surface(
                                onClick = {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                enabled = !photoBusy,
                                modifier = Modifier.offset(y = 14.dp),
                                shape = RoundedCornerShape(999.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                shadowElevation = 3.dp,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CameraGlyph(colors.primary)
                                    Text(
                                        text = stringResource(
                                            if (profilePhoto != null) R.string.profile_change_photo
                                            else R.string.profile_add_photo,
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = current.displayName,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                    )
                }

                if (photoBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                photoError?.let { msg ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = msg,
                            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                            color = colors.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = { photoRetry++ }, enabled = !photoBusy) { Text(stringResource(R.string.voice_retry)) }
                    }
                }

                if (confirmPhotoRemoval && onDeleteProfilePhoto != null) {
                    AlertDialog(
                        onDismissRequest = { confirmPhotoRemoval = false },
                        title = {
                            Text(stringResource(R.string.fam_photo) + " · " + reminderLabel("Delete") + "?")
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !photoBusy,
                                onClick = {
                                    confirmPhotoRemoval = false
                                    photoBusy = true
                                    photoError = null
                                    scope.launch {
                                        try {
                                            onDeleteProfilePhoto()
                                            profilePhoto = null
                                        } catch (failure: CancellationException) {
                                            throw failure
                                        } catch (_: Exception) {
                                            photoError = "Couldn't delete your profile photo. Please try again."
                                        } finally {
                                            photoBusy = false
                                        }
                                    }
                                },
                            ) { Text(reminderLabel("Delete"), color = colors.error) }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmPhotoRemoval = false }) {
                                Text(stringResource(R.string.pm_cancel))
                            }
                        },
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
                    shadowElevation = 2.dp,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        ProfileInfoRow(
                            label = stringResource(R.string.profile_email),
                            value = email?.takeIf { it.isNotBlank() } ?: stringResource(R.string.account_ui_pingmee_id, current.userId),
                            muted = false,
                            onClick = { showAccountInfo = true },
                            icon = {
                                Icon(Icons.Default.Email, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                            },
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                        ProfileInfoRow(
                            label = stringResource(R.string.profile_phone),
                            value = current.phoneNumber?.takeIf { it.isNotBlank() } ?: stringResource(R.string.profile_phone_optional),
                            muted = current.phoneNumber.isNullOrBlank(),
                            onClick = ::startEdit,
                            icon = {
                                Icon(Icons.Default.Phone, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                            },
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                        ProfileInfoRow(
                            label = stringResource(R.string.profile_country),
                            value = formatCountryDisplay(current.countryCode) ?: stringResource(R.string.account_ui_unset),
                            muted = current.countryCode.isNullOrBlank(),
                            onClick = ::startEdit,
                            icon = {
                                Icon(Icons.Default.LocationOn, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                            },
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                        ProfileInfoRow(
                            label = stringResource(R.string.settings_language),
                            value = languageName(languageTag),
                            muted = false,
                            onClick = { showLanguagePicker = true },
                            icon = {
                                Text(
                                    "A",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary,
                                )
                            },
                        )
                    }
                }

                PingMeeGradientPillButton(
                    text = stringResource(R.string.profile_edit_cta),
                    onClick = ::startEdit,
                    leadingContent = {
                        Icon(Icons.Default.Edit, null, modifier = Modifier.size(18.dp), tint = Color.White)
                    },
                )

                if (loading || statusFailed || receipt != null) {
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.account_ui_deletion),
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            when {
                                loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                statusFailed -> Text(
                                    stringResource(R.string.account_ui_status_error),
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    color = colors.error,
                                )
                                else -> receipt?.let { DeletionReceipt(it) }
                            }
                            if (!loading && (statusFailed || receipt != null)) {
                                TextButton(onClick = { refresh++ }) { Text(stringResource(R.string.account_ui_refresh)) }
                            }
                        }
                    }
                }
            }
            profileMessage?.let {
                Text(
                    stringResource(it),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (editing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (showAccountInfo) {
        AlertDialog(
            onDismissRequest = { showAccountInfo = false },
            title = { Text(current.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    email?.takeIf { it.isNotBlank() }?.let {
                        Text("${stringResource(R.string.profile_email)}: $it")
                    }
                    Text(stringResource(R.string.account_ui_pingmee_id, current.userId))
                }
            },
            confirmButton = {
                TextButton(onClick = { showAccountInfo = false }) { Text(stringResource(R.string.ok)) }
            },
        )
    }
    if (showLanguagePicker) {
        AlertDialog(
            onDismissRequest = { showLanguagePicker = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OnboardingLanguageTags.forEach { tag ->
                        val selected = tag.equals(languageTag, ignoreCase = true)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = {
                                    showLanguagePicker = false
                                    onLanguageChanged(tag)
                                },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(languageName(tag), Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguagePicker = false }) { Text(stringResource(R.string.pm_cancel)) }
            },
        )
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
private fun ProfileInfoRow(
    label: String,
    value: String,
    muted: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.size(34.dp),
            shape = RoundedCornerShape(10.dp),
            color = colors.primaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) { icon() }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            color = if (muted) colors.onSurfaceVariant else colors.onSurface,
        )
        PingMeeChevron()
    }
}

@Composable
private fun CameraGlyph(color: Color) {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val sw = 1.6.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.08f, h * 0.25f),
            size = Size(w * 0.84f, h * 0.62f),
            cornerRadius = CornerRadius(w * 0.14f),
            style = Stroke(sw),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.34f, h * 0.12f),
            size = Size(w * 0.32f, h * 0.15f),
            cornerRadius = CornerRadius(w * 0.06f),
            style = Stroke(sw),
        )
        drawCircle(
            color = color,
            radius = w * 0.16f,
            center = Offset(w * 0.5f, h * 0.56f),
            style = Stroke(sw),
        )
    }
}

private fun formatCountryDisplay(code: String?): String? {
    val normalized = code?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
    val displayName = Locale("", normalized).displayCountry.takeIf { it.isNotBlank() && !it.equals(normalized, ignoreCase = true) }
    return displayName ?: normalized
}

@Composable
internal fun AccountSummary(
    name: String,
    detail: String,
    photo: Bitmap? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = colors.primary,
        contentColor = colors.onPrimary,
    ) {
        Row(
            Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(Modifier.size(64.dp), shape = CircleShape, color = colors.primaryContainer) {
                Box(contentAlignment = Alignment.Center) {
                    if (photo != null) {
                        Image(
                            bitmap = photo.asImageBitmap(),
                            contentDescription = name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val initial = name.trim().firstOrNull()?.takeIf { it.isLetterOrDigit() }?.uppercase() ?: "P"
                        Text(
                            initial,
                            style = MaterialTheme.typography.headlineMedium,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            color = colors.onPrimaryContainer,
                        )
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = colors.onPrimary,
                )
                if (actionLabel != null && onAction != null) {
                    Surface(
                        onClick = onAction,
                        shape = RoundedCornerShape(999.dp),
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    ) {
                        Text(
                            actionLabel,
                            Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onPrimary.copy(alpha = 0.85f))
                }
            }
        }
    }
}

@Composable
private fun ProfileDetail(label: String, value: String?) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            color = colors.onSurface,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Text(
                value?.takeIf(String::isNotBlank) ?: stringResource(R.string.account_ui_unset),
                Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = if (value.isNullOrBlank()) colors.onSurfaceVariant else colors.onSurface,
            )
        }
    }
}

@Composable
private fun DeletionReceipt(receipt: AccountDeletionStatus) {
    val formatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val date = formatter.format(receipt.requestedAt.atZone(ZoneId.systemDefault()))
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            when (receipt.state) {
                AccountDeletionState.PENDING -> stringResource(R.string.account_ui_submitted)
                AccountDeletionState.IN_REVIEW -> stringResource(R.string.account_ui_reviewing)
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.account_ui_requested, date),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        try {
            groups = loadOwnedFamilies()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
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
                    val options = members.map { it.id to stringResource(R.string.account_ui_transfer, it.displayName) } +
                        ("dissolve" to stringResource(R.string.account_ui_remove))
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
                                RadioButton(plan[group.id] == id, onClick = null)
                                Text(label, Modifier.padding(10.dp))
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(accepted, enabled = ready && !working, role = Role.Checkbox) { accepted = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = accepted, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                    Text(stringResource(R.string.account_ui_accept))
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it.take(128) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = accepted && !working,
                    singleLine = true,
                    label = { Text(stringResource(R.string.account_ui_password)) },
                    trailingIcon = {
                        TextButton(onClick = { passwordVisible = !passwordVisible }, enabled = accepted && !working) {
                            Text(if (passwordVisible) stringResource(R.string.auth_hide) else stringResource(R.string.auth_show))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                )
                TextButton(onClick = { onGoogle(plan) }, enabled = accepted && ready && !working) {
                    Text(stringResource(R.string.account_ui_google))
                }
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

@Suppress("DEPRECATION")
private fun prepareProfilePhoto(resolver: ContentResolver, uri: Uri): Pair<Bitmap, ByteArray> {
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = maxOf(info.size.width, info.size.height) / 512.0
            if (scale > 1) {
                decoder.setTargetSize(
                    (info.size.width / scale).toInt().coerceAtLeast(1),
                    (info.size.height / scale).toInt().coerceAtLeast(1),
                )
            }
        }
    } else {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0)
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 512) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        options.inJustDecodeBounds = false
        requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) })
    }
    val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    val output = ByteArrayOutputStream()
    for (quality in listOf(86, 72, 55, 38)) {
        output.reset()
        if (bitmap.compress(format, quality, output) && output.size() in 1..262_144) {
            return bitmap to output.toByteArray()
        }
    }
    error("This photo is too large. Please pick a smaller image.")
}
