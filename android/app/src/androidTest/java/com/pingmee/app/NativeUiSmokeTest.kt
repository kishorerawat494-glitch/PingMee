package com.pingmee.app

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pingmee.app.feature.home.MainActivity
import com.pingmee.app.ui.AppLocale
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Run against the native debug APK in a clean test device/profile, without cloud configuration.
 * This suite does not clear app data, sign in, or exercise hosted voice, sync or FCM.
 */
@RunWith(AndroidJUnit4::class)
class NativeUiSmokeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val target: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var scenario: ActivityScenario<MainActivity>? = null
    private val activity get() = checkNotNull(scenario)

    @Before
    fun launchNative() {
        assertFalse(
            "Use a disposable debug checkout without the supabase.properties asset.",
            "supabase.properties" in target.assets.list("").orEmpty(),
        )
        // Keep the new Android notification permission dialog out of navigation smoke tests.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                target.packageName, android.Manifest.permission.POST_NOTIFICATIONS
            )
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun closeActivity() {
        scenario?.close()
    }

    @Test
    fun launchesComposeWithoutWebViewOrBundledInterface() {
        tab("today").assertIsDisplayed().assertIsSelected()
        assertFalse(
            "Native APK contains the legacy HTML entrypoint.",
            "interface.html" in target.assets.list("").orEmpty(),
        )
        activity.onActivity { host ->
            assertFalse("A WebView was attached to the native Activity.", hasWebView(host.window.decorView))
        }
    }

    @Test
    fun bellOpensNotificationInboxWithoutLeavingTheApp() {
        compose.onNodeWithTag("pingmee:inbox:open").assertIsDisplayed().performClick()
        assertTitle(R.string.pm_home_notifications)
        back()
        tab("today").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun navigatesNativeTabsPlannerUtilitiesAndSettings() {
        tab("today").assertIsDisplayed().assertIsSelected()
        listOf(
            "tasks" to R.string.pm_nav_tasks,
            "planner" to R.string.pm_planner,
            "events" to R.string.pm_events_birthdays_and_events
        ).forEach { (route, title) ->
            tab(route).assertIsDisplayed().performClick()
            tab(route).assertIsDisplayed().assertIsSelected()
            assertTitle(title)
        }
        tab("today").performClick()
        tab("today").assertIsSelected()
        openUtilities()
        compose.onNodeWithTag("pingmee:utilities:close").performClick()
        compose.onNodeWithTag("pingmee:utilities:dialog").assertDoesNotExist()
        tab("today").assertIsSelected()

        val modules = listOf(
            "todos" to R.string.pm_todo_list,
            "notes" to R.string.pm_notes_module,
            "expenses" to R.string.pm_exp_title,
            "habits" to R.string.pm_habits_title,
            "focus" to R.string.pm_focus_title,
        )
        modules.forEach { (route, title) ->
            openUtilities()
            compose.onNodeWithTag("pingmee:utility:$route").performScrollTo().assertIsDisplayed().performClick()
            assertTitle(title)
            compose.onNodeWithTag("pingmee:utilities:dialog").assertDoesNotExist()
            back()
            tab("today").assertIsSelected()
        }

        tab("today").performClick()
        openHomeAction(R.string.pm_settings)
        assertTitle(R.string.pm_profile_title)
        compose.onNodeWithTag("pingmee:settings:language").assertIsDisplayed()
    }

    @Test
    fun arabicSettingMirrorsComposeAndSurvivesActivityRecreation() {
        var original = ""
        activity.onActivity { original = AppCompatDelegate.getApplicationLocales().toLanguageTags() }
        // AppLocale.set only accepts a single supported app locale or System Default.
        assertTrue("Use a clean test profile with a supported app language.", original in RESTORABLE)
        try {
            activity.onActivity { AppLocale.set(it, "en") }
            waitForLocale("en", View.LAYOUT_DIRECTION_LTR)
            assertTabOrder(rtl = false)

            openHomeAction(R.string.pm_settings)
            compose.onNodeWithTag("pingmee:settings:language").performScrollTo().performClick()
            compose.onNodeWithTag("pingmee:language:ar").performScrollTo().assertIsDisplayed().performClick()
            waitForLocale("ar", View.LAYOUT_DIRECTION_RTL)
            returnFromSettings()
            tab("today").assertIsDisplayed().assertIsSelected()
            assertTabOrder(rtl = true)

            activity.recreate()
            waitForLocale("ar", View.LAYOUT_DIRECTION_RTL)
            returnFromSettings()
            tab("today").assertIsSelected()
            assertTabOrder(rtl = true)
        } finally {
            activity.onActivity { AppLocale.set(it, original) }
            compose.waitForIdle()
        }
    }

    private fun openUtilities() {
        compose.onNodeWithTag("pingmee:home:list").performScrollToNode(hasTestTag("pingmee:tab:utilities"))
        tab("utilities").assertIsDisplayed().performClick()
        compose.onNodeWithTag("pingmee:utilities:dialog").assertIsDisplayed()
        assertTitle(R.string.pm_utility_home)
    }

    private fun tab(route: String) = compose.onNodeWithTag("pingmee:tab:$route")

    private fun assertTitle(@StringRes id: Int) {
        compose.onNode(hasText(label(id)) and !hasClickAction()).assertIsDisplayed()
    }

    private fun openHomeAction(@StringRes id: Int) {
        compose.onNodeWithContentDescription(label(id)).assertIsDisplayed().performClick()
    }

    private fun label(@StringRes id: Int): String {
        var name = ""
        activity.onActivity { name = it.getString(id) }
        return name
    }

    private fun back() = activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }

    private fun returnFromSettings() {
        // Navigation may restore Settings after locale-driven or explicit recreation.
        if (compose.onAllNodes(hasTestTag("pingmee:settings:language")).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText(label(R.string.pm_back)).performClick()
        }
    }

    private fun waitForLocale(language: String, layout: Int) {
        compose.waitUntil(timeoutMillis = 15_000) {
            var matches = false
            // During locale-driven recreation, there may briefly be no resumed Activity.
            try {
                activity.onActivity {
                    val config = it.resources.configuration
                    matches = config.locales[0].language == language && config.layoutDirection == layout &&
                        AppCompatDelegate.getApplicationLocales().get(0)?.language == language
                }
            } catch (_: IllegalStateException) {
                return@waitUntil false
            }
            matches
        }
        compose.waitForIdle()
    }

    private fun assertTabOrder(rtl: Boolean) {
        val today = tab("today").fetchSemanticsNode().boundsInRoot.center.x
        val events = tab("events").fetchSemanticsNode().boundsInRoot.center.x
        assertTrue("Compose bottom tabs did not mirror for the current locale.",
            if (rtl) today > events else today < events)
    }

    private fun hasWebView(view: View): Boolean =
        view is WebView || view is ViewGroup && (0 until view.childCount).any { hasWebView(view.getChildAt(it)) }

    private companion object {
        val RESTORABLE = setOf("", "en", "hi", "ru", "fr", "it", "pt", "es", "de", "ar", "ja", "ko", "id")
    }
}
