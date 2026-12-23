package com.pingmee.app.ui.auth

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.data.AuthManager
import com.pingmee.app.data.SupabaseHttpException
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import java.io.IOException
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val OTP_RESEND_COOLDOWN_SEC = 30
private val AUTH_PHONE_STRIP_REGEX = Regex("[\\s\\-()]")
private val AUTH_E164_PHONE_REGEX = Regex("\\+[1-9][0-9]{6,14}")

private enum class AuthStep(val title: Int) {
    SignIn(R.string.auth_welcome),
    CreateAccount(R.string.auth_create),
    VerifyEmail(R.string.auth_verify),
    RecoverEmail(R.string.auth_reset),
    SetPassword(R.string.auth_choose),
}

@Composable
fun AuthScreen(
    auth: AuthManager,
    onSignedIn: () -> Unit,
    onBack: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onPasswordReset: () -> Unit,
    onContinueAsGuest: (() -> Unit)?,
    resetPassword: Boolean = false,
    externalBusy: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val validCountries = remember { Locale.getISOCountries().toSet() }
    var step by rememberSaveable(resetPassword) {
        mutableStateOf(if (resetPassword) AuthStep.SetPassword else AuthStep.SignIn)
    }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable {
        mutableStateOf(locale.country.uppercase(Locale.ROOT).take(2))
    }
    var phone by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    // DPDP / GDPR Art 7: explicit consent must start un-ticked on account registration.
    var legalAccepted by rememberSaveable { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<Int?>(null) }
    var hasError by rememberSaveable { mutableStateOf(false) }
    var resendCooldown by rememberSaveable { mutableIntStateOf(0) }
    val disabled = waiting || externalBusy

    LaunchedEffect(resendCooldown) {
        if (resendCooldown > 0) {
            delay(1_000L)
            resendCooldown -= 1
        }
    }

    fun goTo(next: AuthStep) {
        step = next
        password = ""
        confirmation = ""
        code = ""
        legalAccepted = false
        status = null
        hasError = false
    }

    fun back() {
        if (disabled) return
        when (step) {
            AuthStep.SignIn -> onBack()
            AuthStep.VerifyEmail -> goTo(AuthStep.CreateAccount)
            AuthStep.SetPassword -> scope.launch {
                auth.abandonPasswordRecovery()
                onBack()
            }
            AuthStep.CreateAccount, AuthStep.RecoverEmail -> goTo(AuthStep.SignIn)
        }
    }

    val cleanedPhone = phone.replace(AUTH_PHONE_STRIP_REGEX, "").trim()
    val phoneValid = cleanedPhone.isEmpty() || AUTH_E164_PHONE_REGEX.matches(cleanedPhone)
    val countryValid = country.length == 2 && country in validCountries

    fun request(resend: Boolean = false) {
        if (disabled) return
        if (resend && resendCooldown > 0) return
        if ((step == AuthStep.CreateAccount || step == AuthStep.SetPassword) && !resend && password != confirmation) {
            status = R.string.auth_mismatch
            hasError = true
            return
        }
        waiting = true
        status = null
        hasError = false
        scope.launch {
            try {
                if (resend) {
                    auth.resendSignupCode(email.trim())
                    resendCooldown = OTP_RESEND_COOLDOWN_SEC
                    status = R.string.auth_code_requested
                } else {
                    when (step) {
                        AuthStep.RecoverEmail -> {
                            auth.requestPasswordReset(email.trim())
                            status = R.string.auth_link_requested
                        }
                        AuthStep.SetPassword -> {
                            auth.resetPassword(password, confirmation)
                            password = ""
                            confirmation = ""
                            onPasswordReset()
                        }
                        AuthStep.SignIn -> {
                            auth.signIn(email.trim(), password)
                            password = ""
                            onSignedIn()
                        }
                        AuthStep.CreateAccount -> {
                            val result = auth.signUp(
                                name.trim(),
                                email.trim(),
                                password,
                                confirmation,
                                country,
                                cleanedPhone.ifEmpty { null },
                            )
                            if (result == AuthManager.SignupResult.SIGNED_IN) {
                                password = ""
                                confirmation = ""
                                onSignedIn()
                            } else {
                                resendCooldown = OTP_RESEND_COOLDOWN_SEC
                                goTo(AuthStep.VerifyEmail)
                            }
                        }
                        AuthStep.VerifyEmail -> {
                            auth.verifySignupCode(email.trim(), code)
                            code = ""
                            onSignedIn()
                        }
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: SupabaseHttpException) {
                hasError = true
                status = when {
                    failure.status == 429 -> R.string.auth_attempts
                    failure.status >= 500 -> R.string.auth_unavailable
                    step == AuthStep.SignIn -> R.string.auth_credentials
                    step == AuthStep.VerifyEmail -> R.string.auth_code_error
                    step == AuthStep.RecoverEmail -> R.string.auth_reset_error
                    step == AuthStep.SetPassword -> R.string.auth_update_error
                    else -> R.string.auth_details
                }
            } catch (_: IllegalArgumentException) {
                hasError = true
                status = if (step == AuthStep.CreateAccount) {
                    R.string.auth_signup_error
                } else R.string.auth_invalid
            } catch (_: IOException) {
                hasError = true
                status = R.string.auth_offline
            } catch (_: Exception) {
                hasError = true
                status = R.string.auth_failed
            } finally {
                waiting = false
            }
        }
    }

    BackHandler { back() }
    val emailReady = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val complete = when (step) {
        AuthStep.SignIn -> emailReady && password.isNotEmpty()
        AuthStep.CreateAccount -> name.isNotBlank() && emailReady &&
            password.length >= 8 && confirmation.isNotEmpty() && countryValid && phoneValid && legalAccepted
        AuthStep.VerifyEmail -> code.length == 6
        AuthStep.RecoverEmail -> emailReady
        AuthStep.SetPassword -> password.length >= 8 && confirmation.isNotEmpty()
    }
    val submit: (() -> Unit)? = if (!disabled && complete) { { request() } } else null
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .verticalScroll(key(step) { rememberScrollState() })
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PingMeeBrandBar(
                onBack = if (step == AuthStep.SignIn) null else ::back,
                centered = step == AuthStep.SignIn,
            )
            if (disabled) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                text = stringResource(step.title),
                modifier = Modifier.fillMaxWidth().semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (step == AuthStep.SignIn) {
                AccountWelcomeIllustration(Modifier.padding(vertical = 4.dp))
            } else {
                val subtitle = when (step) {
                    AuthStep.CreateAccount -> stringResource(R.string.auth_create_hint)
                    AuthStep.VerifyEmail -> stringResource(R.string.auth_code_hint, email.trim())
                    AuthStep.RecoverEmail -> stringResource(R.string.auth_reset_hint)
                    AuthStep.SetPassword -> stringResource(R.string.auth_minimum)
                    AuthStep.SignIn -> ""
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (step == AuthStep.CreateAccount) {
                SignupLegalConsentCard(
                    checked = legalAccepted,
                    enabled = !disabled,
                    onCheckedChange = { legalAccepted = it },
                    onOpenPrivacy = { runCatching { uriHandler.openUri("https://www.pingmeeapp.in/privacy/") } },
                    onOpenTerms = { runCatching { uriHandler.openUri("https://www.pingmeeapp.in/terms/") } },
                    onOpenRefund = { runCatching { uriHandler.openUri("https://www.pingmeeapp.in/refund/") } },
                )
                PingMeeSoftPillButton(
                    text = stringResource(R.string.auth_google),
                    onClick = onGoogleSignIn,
                    enabled = !disabled && legalAccepted,
                    leadingContent = { GoogleMark() },
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(Modifier.weight(1f))
                    Text(
                        stringResource(R.string.auth_email_signup),
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                    )
                    HorizontalDivider(Modifier.weight(1f))
                }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (step) {
                    AuthStep.VerifyEmail -> AuthField(
                        stringResource(R.string.auth_code),
                        code,
                        { code = it.mapNotNull { ch -> ch.digitToIntOrNull()?.digitToChar() }.take(6).joinToString("") },
                        disabled,
                        KeyboardType.Number,
                        last = true,
                        onSubmit = submit,
                    )
                    AuthStep.RecoverEmail -> AuthField(
                        stringResource(R.string.auth_email),
                        email,
                        { email = it.take(254) },
                        disabled,
                        KeyboardType.Email,
                        leadingIcon = { CatalogIcon(PingMeeIcons.Email, null, tint = MaterialTheme.colorScheme.primary) },
                        last = true,
                        onSubmit = submit,
                    )
                    AuthStep.SetPassword -> {
                        val passwordTooShort = password.isNotEmpty() && password.length < 8
                        val mismatch = confirmation.isNotEmpty() && confirmation != password
                        AuthField(
                            stringResource(R.string.auth_new_password),
                            password,
                            { password = it.take(128) },
                            disabled,
                            KeyboardType.Password,
                            leadingIcon = { CatalogIcon(PingMeeIcons.Lock, null, tint = MaterialTheme.colorScheme.primary) },
                            supportingText = stringResource(R.string.auth_length),
                            isError = passwordTooShort,
                        )
                        AuthField(
                            stringResource(R.string.auth_confirm_new),
                            confirmation,
                            { confirmation = it.take(128) },
                            disabled,
                            KeyboardType.Password,
                            leadingIcon = { CatalogIcon(PingMeeIcons.Lock, null, tint = MaterialTheme.colorScheme.primary) },
                            supportingText = if (mismatch) stringResource(R.string.auth_mismatch) else null,
                            isError = mismatch,
                            last = true,
                            onSubmit = submit,
                        )
                    }
                    AuthStep.SignIn, AuthStep.CreateAccount -> {
                        if (step == AuthStep.CreateAccount) {
                            AuthField(
                                stringResource(R.string.auth_name),
                                name,
                                { name = it.take(60) },
                                disabled,
                                capitalization = KeyboardCapitalization.Words,
                            )
                        }
                        AuthField(
                            stringResource(R.string.auth_email),
                            email,
                            { email = it.take(254) },
                            disabled,
                            KeyboardType.Email,
                            leadingIcon = { CatalogIcon(PingMeeIcons.Email, null, tint = MaterialTheme.colorScheme.primary) },
                        )
                        val passwordTooShort = step == AuthStep.CreateAccount && password.isNotEmpty() && password.length < 8
                        AuthField(
                            stringResource(R.string.auth_password),
                            password,
                            { password = it.take(128) },
                            disabled,
                            KeyboardType.Password,
                            leadingIcon = { CatalogIcon(PingMeeIcons.Lock, null, tint = MaterialTheme.colorScheme.primary) },
                            supportingText = if (step == AuthStep.CreateAccount) stringResource(R.string.auth_length) else null,
                            isError = passwordTooShort,
                            last = step == AuthStep.SignIn,
                            onSubmit = submit,
                        )
                        if (step == AuthStep.SignIn) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(
                                    onClick = { goTo(AuthStep.RecoverEmail) },
                                    enabled = !disabled,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.auth_forgot),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        } else {
                            val mismatch = confirmation.isNotEmpty() && confirmation != password
                            val countryError = country.length == 2 && !countryValid
                            val countryLabel = remember(country, locale) {
                                if (country.length == 2 && country in validCountries) {
                                    Locale.Builder().setRegion(country).build().getDisplayCountry(locale).takeIf { it.isNotBlank() }
                                } else {
                                    null
                                }
                            }
                            AuthField(
                                stringResource(R.string.auth_confirm),
                                confirmation,
                                { confirmation = it.take(128) },
                                disabled,
                                KeyboardType.Password,
                                leadingIcon = { CatalogIcon(PingMeeIcons.Lock, null, tint = MaterialTheme.colorScheme.primary) },
                                supportingText = if (mismatch) stringResource(R.string.auth_mismatch) else null,
                                isError = mismatch,
                            )
                            AuthField(
                                stringResource(R.string.auth_country),
                                country,
                                { value ->
                                    country = value.filter { it in 'A'..'Z' || it in 'a'..'z' }
                                        .take(2).uppercase(Locale.ROOT)
                                },
                                disabled,
                                capitalization = KeyboardCapitalization.Characters,
                                supportingText = countryLabel ?: stringResource(R.string.auth_country_hint),
                                isError = countryError,
                            )
                            AuthField(
                                stringResource(R.string.auth_phone),
                                phone,
                                { phone = it.take(20) },
                                disabled,
                                KeyboardType.Phone,
                                supportingText = stringResource(R.string.auth_phone_hint),
                                isError = cleanedPhone.isNotEmpty() && !phoneValid,
                                last = true,
                                onSubmit = submit,
                            )
                        }
                    }
                }
                status?.let {
                    Surface(
                        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (hasError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (hasError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(it), Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium) }
                }
                PingMeeGradientPillButton(
                    text = if (waiting) stringResource(R.string.auth_waiting) else when (step) {
                        AuthStep.SignIn -> stringResource(R.string.auth_login)
                        AuthStep.CreateAccount -> stringResource(R.string.auth_signup)
                        AuthStep.VerifyEmail -> stringResource(R.string.auth_verify_code)
                        AuthStep.RecoverEmail -> stringResource(R.string.auth_send_reset)
                        AuthStep.SetPassword -> stringResource(R.string.auth_update)
                    },
                    onClick = { request() },
                    enabled = !disabled && complete,
                )
            }
            if (step == AuthStep.SignIn) {
                PingMeeSoftPillButton(
                    text = stringResource(R.string.auth_google),
                    onClick = onGoogleSignIn,
                    enabled = !disabled,
                    leadingContent = { GoogleMark() },
                )
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        stringResource(R.string.auth_or),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                }
                PingMeeSoftPillButton(
                    text = stringResource(R.string.auth_signup),
                    onClick = { goTo(AuthStep.CreateAccount) },
                    enabled = !disabled,
                    outlined = true,
                )
            }
            when (step) {
                AuthStep.SignIn -> Unit
                AuthStep.CreateAccount, AuthStep.RecoverEmail -> TextButton(
                    onClick = { goTo(AuthStep.SignIn) },
                    enabled = !disabled,
                ) { Text(stringResource(R.string.auth_back_login)) }
                AuthStep.VerifyEmail -> TextButton(
                    onClick = { request(resend = true) },
                    enabled = !disabled && resendCooldown == 0,
                ) {
                    val label = stringResource(R.string.auth_resend)
                    Text(
                        if (resendCooldown > 0) {
                            val seconds = stringResource(R.string.util_duration_sec, numbers.format(resendCooldown))
                            "$label ($seconds)"
                        } else label,
                    )
                }
                AuthStep.SetPassword -> Unit
            }
            if (onContinueAsGuest != null && (step == AuthStep.SignIn || step == AuthStep.CreateAccount)) {
                TextButton(
                    onClick = onContinueAsGuest,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("auth_continue_guest"),
                    enabled = !disabled,
                ) {
                    Text(
                        stringResource(R.string.auth_guest),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountWelcomeIllustration(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.size(width = 138.dp, height = 94.dp)) {
        val w = size.width
        val h = size.height
        val cardLeft = w * 0.12f
        val cardTop = h * 0.18f
        val cardW = w * 0.66f
        val cardH = h * 0.64f
        // ID card shadow + soft lavender surface
        drawRoundRect(
            color = colors.primary.copy(alpha = 0.14f),
            topLeft = Offset(cardLeft, cardTop + h * 0.04f),
            size = Size(cardW, cardH),
            cornerRadius = CornerRadius(w * 0.09f),
        )
        drawRoundRect(
            color = colors.primaryContainer,
            topLeft = Offset(cardLeft, cardTop),
            size = Size(cardW, cardH),
            cornerRadius = CornerRadius(w * 0.09f),
        )
        drawRoundRect(
            color = colors.outlineVariant,
            topLeft = Offset(cardLeft, cardTop),
            size = Size(cardW, cardH),
            cornerRadius = CornerRadius(w * 0.09f),
            style = Stroke(width = 1.5.dp.toPx()),
        )
        // Avatar bust inside ID card
        drawCircle(
            color = colors.secondary,
            radius = w * 0.065f,
            center = Offset(cardLeft + cardW * 0.28f, cardTop + cardH * 0.38f),
        )
        drawRoundRect(
            color = colors.secondary,
            topLeft = Offset(cardLeft + cardW * 0.14f, cardTop + cardH * 0.52f),
            size = Size(cardW * 0.28f, cardH * 0.28f),
            cornerRadius = CornerRadius(w * 0.06f),
        )
        // Profile lines inside ID card
        drawRoundRect(
            color = colors.secondary.copy(alpha = 0.45f),
            topLeft = Offset(cardLeft + cardW * 0.52f, cardTop + cardH * 0.34f),
            size = Size(cardW * 0.34f, h * 0.07f),
            cornerRadius = CornerRadius(h * 0.035f),
        )
        drawRoundRect(
            color = colors.secondary.copy(alpha = 0.35f),
            topLeft = Offset(cardLeft + cardW * 0.52f, cardTop + cardH * 0.52f),
            size = Size(cardW * 0.28f, h * 0.07f),
            cornerRadius = CornerRadius(h * 0.035f),
        )
        // Accent rays top-right
        val rayColor = colors.secondary.copy(alpha = 0.7f)
        drawLine(rayColor, Offset(w * 0.78f, h * 0.14f), Offset(w * 0.82f, h * 0.04f), 2.5.dp.toPx(), StrokeCap.Round)
        drawLine(rayColor, Offset(w * 0.85f, h * 0.21f), Offset(w * 0.94f, h * 0.14f), 2.5.dp.toPx(), StrokeCap.Round)
        drawLine(rayColor, Offset(w * 0.87f, h * 0.30f), Offset(w * 0.96f, h * 0.29f), 2.5.dp.toPx(), StrokeCap.Round)
        // Padlock overlapping bottom-right
        val lockX = w * 0.64f
        val lockY = h * 0.44f
        val lockW = w * 0.24f
        val lockH = h * 0.40f
        drawArc(
            color = colors.primary,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(lockX + lockW * 0.18f, lockY - lockH * 0.34f),
            size = Size(lockW * 0.64f, lockH * 0.72f),
            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
        )
        drawRoundRect(
            color = colors.secondary,
            topLeft = Offset(lockX, lockY),
            size = Size(lockW, lockH),
            cornerRadius = CornerRadius(w * 0.055f),
        )
        drawCircle(
            color = colors.surface,
            radius = w * 0.025f,
            center = Offset(lockX + lockW * 0.5f, lockY + lockH * 0.44f),
        )
        drawLine(
            color = colors.surface,
            start = Offset(lockX + lockW * 0.5f, lockY + lockH * 0.46f),
            end = Offset(lockX + lockW * 0.5f, lockY + lockH * 0.72f),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun GoogleMark() {
    Canvas(Modifier.size(18.dp)) {
        val stroke = 3.2.dp.toPx()
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(Color(0xFFEA4335), 205f, 115f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFFFBBC05), 140f, 70f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFF34A853), 40f, 105f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFF4285F4), -10f, 55f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.52f, size.height * 0.50f),
            end = Offset(size.width * 0.94f, size.height * 0.50f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun AuthField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    waiting: Boolean,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    supportingText: String? = null,
    isError: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    last: Boolean = false,
    onSubmit: (() -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        leadingIcon = leadingIcon,
        supportingText = if (supportingText == null) null else { { Text(supportingText) } },
        isError = isError,
        trailingIcon = if (keyboard != KeyboardType.Password) null else { {
            TextButton(onClick = { visible = !visible }, enabled = !waiting) {
                Text(if (visible) stringResource(R.string.auth_hide) else stringResource(R.string.auth_show))
            }
        } },
        enabled = !waiting,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization,
            autoCorrectEnabled = false,
            keyboardType = keyboard,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = if (last) KeyboardActions(onDone = { onSubmit?.invoke() }) else KeyboardActions.Default,
        visualTransformation = if (keyboard == KeyboardType.Password && !visible) PasswordVisualTransformation()
        else VisualTransformation.None,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SignupLegalConsentCard(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenRefund: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Checkbox,
                        onValueChange = onCheckedChange,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(checked = checked, onCheckedChange = null)
                Text(
                    text = stringResource(R.string.auth_signup_legal_agree),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
            }
            if (!checked) {
                Text(
                    text = stringResource(R.string.auth_signup_legal_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = onOpenPrivacy,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.setup_notice_open),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(
                    onClick = onOpenTerms,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.setup_terms_open),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(
                    onClick = onOpenRefund,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_privacy_refund_open),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
