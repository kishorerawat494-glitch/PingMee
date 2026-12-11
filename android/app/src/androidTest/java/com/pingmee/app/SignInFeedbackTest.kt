package com.pingmee.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pingmee.app.feature.home.MainActivity
import com.pingmee.app.ui.screens.AccountSubmitButton
import com.pingmee.app.ui.screens.WrongCredentialsDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SignInFeedbackTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun submittingBlocksAnotherTapAndCredentialPopupCanBeDismissed() {
        val pending = mutableStateOf(false)
        val invalid = mutableStateOf(false)
        val strings = mutableMapOf<Int, String>()
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val inst = InstrumentationRegistry.getInstrumentation()
            inst.uiAutomation.grantRuntimePermission(inst.targetContext.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                for (id in listOf(R.string.pm_signing_in_progress, R.string.pm_wrong_credentials_title, R.string.pm_retry))
                    strings[id] = host.getString(id)
                host.setContent {
                    Column {
                        AccountSubmitButton(pending.value, creating = false, valid = true) { pending.value = true }
                        if (invalid.value) WrongCredentialsDialog { invalid.value = false }
                    }
                }
            }
            compose.onNodeWithTag("pingmee:auth:submit").performClick().assertIsNotEnabled()
            compose.onNodeWithText(strings.getValue(R.string.pm_signing_in_progress)).assertIsDisplayed()
            compose.runOnIdle { pending.value = false; invalid.value = true }
            compose.onNodeWithText(strings.getValue(R.string.pm_wrong_credentials_title)).assertIsDisplayed()
            compose.onNodeWithText(strings.getValue(R.string.pm_retry)).performClick()
            compose.onNodeWithText(strings.getValue(R.string.pm_wrong_credentials_title)).assertDoesNotExist()
        }
    }
}
