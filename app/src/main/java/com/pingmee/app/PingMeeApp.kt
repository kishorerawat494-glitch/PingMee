package com.pingmee.app

import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.os.Bundle
import android.os.PowerManager
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pingmee.app.alarm.AlarmScheduler
import com.pingmee.app.alarm.AlarmReceiver
import com.pingmee.app.alarm.FamilyOccurrence
import com.pingmee.app.alarm.NotificationHelper
import com.pingmee.app.alarm.TtsEngine
import com.pingmee.app.data.PingMeeDatabase
import com.pingmee.app.data.PersonalSyncWorker
import com.pingmee.app.data.AuthManager
import com.pingmee.app.data.CurrencyRateClient
import com.pingmee.app.data.FamilyAlarm
import com.pingmee.app.data.FamilyAlarmCallbacks
import com.pingmee.app.data.FamilySyncWorker
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.GuestAccess
import com.pingmee.app.data.RoomFamilyAlarmStore
import com.pingmee.app.data.SyncManager
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.SupabaseClient
import com.pingmee.app.data.SupabaseRpc
import com.pingmee.app.data.UserPrefs
import com.pingmee.app.speak.GeminiLiveSession
import com.pingmee.app.speak.LiveTokenClient
import com.pingmee.app.ui.utilities.FocusTimerStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlinx.coroutines.flow.first

class PingMeeApp : Application() {
    val prefs by lazy { UserPrefs(this) }
    val currencyRates by lazy { CurrencyRateClient(this) }
    private val database by lazy {
        Room.databaseBuilder(this, PingMeeDatabase::class.java, "pingmee-room.db")
            .addMigrations(object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE family_alarms ADD COLUMN announcementText TEXT")
                    db.execSQL("ALTER TABLE family_alarms ADD COLUMN announcementLanguage TEXT")
                }
            }, object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """CREATE TABLE IF NOT EXISTS speak_drafts (
                            id TEXT NOT NULL PRIMARY KEY,
                            owner_id TEXT NOT NULL,
                            title TEXT NOT NULL,
                            notes TEXT NOT NULL,
                            language_tag TEXT NOT NULL,
                            created_at INTEGER NOT NULL
                        )""".trimIndent(),
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_speak_drafts_owner_id ON speak_drafts (owner_id)")
                }
            }).build()
    }

    internal val scheduler by lazy {
        val alarms = requireNotNull(getSystemService(AlarmManager::class.java))
        AlarmScheduler(alarms)
    }
    val reminders by lazy { ReminderRepository(this, database, prefs, scheduler) }
    val familyAlarms by lazy {
        RoomFamilyAlarmStore(database.familyAlarms(), { prefs.settings.first().activeAuthId },
            object : FamilyAlarmCallbacks {
                override fun schedule(alarm: FamilyAlarm) = scheduler.schedule(
                    alarm.fireAt,
                    AlarmReceiver.familyIntent(this@PingMeeApp, alarm, AlarmReceiver.FIRE),
                    NotificationHelper.allowed(this@PingMeeApp),
                    showAlarm = AlarmScheduler.showAlarmIntent(this@PingMeeApp, FamilyOccurrence.of(alarm).uri()),
                )

                override fun repeatAlert(alarm: FamilyAlarm) {
                    scheduler.repeatAlert(
                        AlarmReceiver.familyIntent(this@PingMeeApp, alarm, AlarmReceiver.REPEAT_ALERT),
                        alertsAllowed = NotificationHelper.allowed(this@PingMeeApp),
                        showAlarm = AlarmScheduler.showAlarmIntent(this@PingMeeApp, FamilyOccurrence.of(alarm).uri()),
                    )
                }

                override fun cancel(alarm: FamilyAlarm) {
                    scheduler.cancel(AlarmReceiver.familyIntent(this@PingMeeApp, alarm, AlarmReceiver.FIRE))
                    scheduler.cancel(AlarmReceiver.familyIntent(this@PingMeeApp, alarm, AlarmReceiver.REPEAT_ALERT))
                    val occurrence = FamilyOccurrence.of(alarm)
                    NotificationHelper.dismiss(this@PingMeeApp, occurrence.tag)
                    TtsEngine.cancelFamily(occurrence)
                }
            },
        )
    }
    val notes get() = database.quickNotes()
    val backend by lazy {
        if (BuildConfig.PINGMEE_SUPABASE_URL.isBlank()) null else Backend(this, reminders)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val focusLifecycleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var startedActivities = 0

    internal fun scheduleTestNotification(delayMs: Long, languageTag: String) {
        appScope.launch {
            kotlinx.coroutines.delay(delayMs)
            NotificationHelper.showTestNotification(this@PingMeeApp, languageTag)
        }
    }

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannel(this)
        // Zero-permission app-level foreground/background tracking for active Focus away-time.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                val returning = startedActivities == 0
                startedActivities++
                if (returning && !activity.isChangingConfigurations) {
                    val now = System.currentTimeMillis()
                    focusLifecycleScope.launch {
                        val owner = prefs.settings.first().activeAuthId ?: GUEST_OWNER
                        FocusTimerStore.onAppForeground(this@PingMeeApp, owner, now)
                    }
                }
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0 && !activity.isChangingConfigurations) {
                    val interactive = getSystemService(PowerManager::class.java)?.isInteractive ?: true
                    val now = System.currentTimeMillis()
                    focusLifecycleScope.launch {
                        val owner = prefs.settings.first().activeAuthId ?: GUEST_OWNER
                        FocusTimerStore.onAppBackground(this@PingMeeApp, owner, now, interactive)
                    }
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    fun queueFamilySync(owner: String) {
        if (backend != null) FamilySyncWorker.enqueue(this, owner)
    }

    suspend fun restoreAlarms() {
        familyAlarms.restore { owner, familyMissed -> reminders.restore(owner ?: GUEST_OWNER, familyMissed) }
    }

    class Backend(app: PingMeeApp, repository: ReminderRepository) {
        private val client = SupabaseClient(BuildConfig.PINGMEE_SUPABASE_URL, BuildConfig.PINGMEE_SUPABASE_KEY)
        val auth = AuthManager(app, client, app.prefs)
        val rpc = SupabaseRpc(client, auth).apply {
            onSenderMutation = { check, pending ->
                com.pingmee.app.alarm.FamilySenderChecks.mutation(app, check, pending)
                app.queueFamilySync(check.owner)
            }
        }
        val sync = SyncManager(auth, rpc, app.familyAlarms, app)
        private val http = OkHttpClient()
        private val realtime = http.newBuilder().followRedirects(false).followSslRedirects(false)
            .pingInterval(25, java.util.concurrent.TimeUnit.SECONDS).build()
        suspend fun observeChanges(owner: String) = sync.observeChanges(owner, realtime)
        private val liveTokens = LiveTokenClient(BuildConfig.PINGMEE_SUPABASE_URL, BuildConfig.PINGMEE_SUPABASE_KEY, http) { identity ->
            val settings = app.prefs.settings.first()
            val owner = settings.activeAuthId ?: GUEST_OWNER
            identity.owner == owner && (owner == GUEST_OWNER || identity.userId == owner) &&
                settings.speakEnabled && settings.voiceConsentGranted &&
                GuestAccess.canCreate(owner, settings.guestTrialEndsAt, System.currentTimeMillis()) &&
                app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        val speak = GeminiLiveSession(app, http, liveTokens, repository, auth, rpc, app.prefs)
    }
}
