package com.pingmee.app.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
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
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.data.AuthManager
import com.pingmee.app.data.SupabaseHttpException
import java.io.IOException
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
    showWelcome: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val validCountries = remember { Locale.getISOCountries().toSet() }
    val offerWelcome = showWelcome && !resetPassword && onContinueAsGuest != null
    var welcome by rememberSaveable(offerWelcome) { mutableStateOf(offerWelcome) }
    var step by rememberSaveable(resetPassword) {
        mutableStateOf(if (resetPassword) AuthStep.SetPassword else AuthStep.SignIn)
    }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable {
        mutableStateOf(Locale.getDefault().country.uppercase(Locale.ROOT).take(2))
    }
    var phone by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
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
        welcome = false
        step = next
        password = ""
        confirmation = ""
        code = ""
        status = null
        hasError = false
    }

    fun back() {
        if (disabled) return
        if (welcome) return onBack()
        when (step) {
            AuthStep.SignIn -> if (offerWelcome) welcome = true else onBack()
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
            password.length >= 8 && confirmation.isNotEmpty() && countryValid && phoneValid
        AuthStep.VerifyEmail -> code.length == 6
        AuthStep.RecoverEmail -> emailReady
        AuthStep.SetPassword -> password.length >= 8 && confirmation.isNotEmpty()
    }
    val submit: (() -> Unit)? = if (!disabled && complete) { { request() } } else null
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .verticalScroll(key(step, welcome) { rememberScrollState() })
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (welcome) Arrangement.Center else Arrangement.SpaceBetween,
            ) {
                if (!welcome) TextButton(onClick = ::back, enabled = !disabled) { Text(stringResource(R.string.auth_back)) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Image(painterResource(R.drawable.pingmee_auth_mark), null, Modifier.size(36.dp))
                    Text(stringResource(R.string.app_name), fontFamily = FontFamily.Serif, style = MaterialTheme.typography.headlineSmall)
                }
            }
            if (disabled) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (welcome && onContinueAsGuest != null) {
                AuthHeader(stringResource(R.string.auth_intro), stringResource(R.string.auth_intro_subtitle), true)
                Button(
                    { goTo(AuthStep.SignIn) },
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(999.dp),
                    enabled = !disabled,
                ) {
                    Text(stringResource(R.string.auth_login))
                }
                OutlinedButton(
                    { goTo(AuthStep.CreateAccount) },
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(999.dp),
                    enabled = !disabled,
                ) {
                    Text(stringResource(R.string.auth_signup))
                }
                TextButton(
                    onContinueAsGuest,
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("auth_continue_guest"),
                    enabled = !disabled,
                ) { Text(stringResource(R.string.auth_trial)) }
                Text(
                    stringResource(R.string.auth_trial_duration),
                    Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            AuthHeader(
                stringResource(step.title),
                when (step) {
                    AuthStep.SignIn -> stringResource(R.string.auth_login_hint)
                    AuthStep.CreateAccount -> stringResource(R.string.auth_create_hint)
                    AuthStep.VerifyEmail -> stringResource(R.string.auth_code_hint, email.trim())
                    AuthStep.RecoverEmail -> stringResource(R.string.auth_reset_hint)
                    AuthStep.SetPassword -> stringResource(R.string.auth_minimum)
                },
                false,
            )
            if (step == AuthStep.CreateAccount) {
                OutlinedButton(
                    onClick = onGoogleSignIn,
                    enabled = !disabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(stringResource(R.string.auth_google))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(Modifier.weight(1f))
                    Text(stringResource(R.string.auth_email_signup), style = MaterialTheme.typography.labelMedium)
                    HorizontalDivider(Modifier.weight(1f))
                }
            }
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (step) {
                        AuthStep.VerifyEmail -> AuthField(
                            stringResource(R.string.auth_code),
                            code,
                            { code = it.filter { character -> character in '0'..'9' }.take(6) },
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
                                supportingText = stringResource(R.string.auth_length),
                                isError = passwordTooShort,
                            )
                            AuthField(
                                stringResource(R.string.auth_confirm_new),
                                confirmation,
                                { confirmation = it.take(128) },
                                disabled,
                                KeyboardType.Password,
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
                            )
                            val passwordTooShort = step == AuthStep.CreateAccount && password.isNotEmpty() && password.length < 8
                            AuthField(
                                stringResource(R.string.auth_password),
                                password,
                                { password = it.take(128) },
                                disabled,
                                KeyboardType.Password,
                                supportingText = if (step == AuthStep.CreateAccount) stringResource(R.string.auth_length) else null,
                                isError = passwordTooShort,
                                last = step == AuthStep.SignIn,
                                onSubmit = submit,
                            )
                            if (step == AuthStep.SignIn) {
                                TextButton(
                                    onClick = { goTo(AuthStep.RecoverEmail) },
                                    enabled = !disabled,
                                    modifier = Modifier.align(Alignment.End),
                                ) { Text(stringResource(R.string.auth_forgot)) }
                            } else {
                                val mismatch = confirmation.isNotEmpty() && confirmation != password
                                val countryError = country.length == 2 && !countryValid
                                val countryLabel = remember(country) {
                                    if (country.length == 2 && country in validCountries) {
                                        Locale("", country).displayCountry.takeIf { it.isNotBlank() }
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
                    Button(
                        onClick = { request() },
                        enabled = !disabled && complete,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    ) {
                        Text(if (waiting) stringResource(R.string.auth_waiting) else when (step) {
                            AuthStep.SignIn -> stringResource(R.string.auth_login)
                            AuthStep.CreateAccount -> stringResource(R.string.auth_signup)
                            AuthStep.VerifyEmail -> stringResource(R.string.auth_verify_code)
                            AuthStep.RecoverEmail -> stringResource(R.string.auth_send_reset)
                            AuthStep.SetPassword -> stringResource(R.string.auth_update)
                        })
                    }
                }
            }
            if (step == AuthStep.SignIn) {
                OutlinedButton(
                    onClick = onGoogleSignIn,
                    enabled = !disabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(stringResource(R.string.auth_google))
                }
            }
            when (step) {
                AuthStep.SignIn -> {
                    TextButton(
                        onClick = { goTo(AuthStep.CreateAccount) },
                        enabled = !disabled,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.auth_new_user), fontWeight = FontWeight.SemiBold) }
                }
                AuthStep.CreateAccount, AuthStep.RecoverEmail -> TextButton(
                    onClick = { goTo(AuthStep.SignIn) },
                    enabled = !disabled,
                ) { Text(stringResource(R.string.auth_back_login)) }
                AuthStep.VerifyEmail -> TextButton(
                    onClick = { request(resend = true) },
                    enabled = !disabled && resendCooldown == 0,
                ) {
                    val label = stringResource(R.string.auth_resend)
                    Text(if (resendCooldown > 0) "$label (${resendCooldown}s)" else label)
                }
                AuthStep.SetPassword -> Unit
            }
            if (onContinueAsGuest != null && (step == AuthStep.SignIn || step == AuthStep.CreateAccount)) {
                OutlinedButton(
                    onContinueAsGuest,
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("auth_continue_guest"),
                    shape = RoundedCornerShape(999.dp),
                    enabled = !disabled,
                ) {
                    Text(stringResource(R.string.auth_guest))
                }
            }
        }
    }
}

@Composable
private fun AuthHeader(title: String, description: String, showMark: Boolean) {
    if (showMark) {
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(painterResource(R.drawable.pingmee_auth_mark), null, Modifier.size(90.dp))
                Text(
                    title,
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
                Text(description, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
    } else {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
            )
            if (description.isNotBlank()) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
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
    last: Boolean = false,
    onSubmit: (() -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = if (supportingText == null) null else { { Text(supportingText) } },
        isError = isError,
        trailingIcon = if (keyboard != KeyboardType.Password) null else { {
            TextButton(onClick = { visible = !visible }, enabled = !waiting) {
                Text(if (visible) stringResource(R.string.auth_hide) else stringResource(R.string.auth_show))
            }
        } },
        enabled = !waiting,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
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
