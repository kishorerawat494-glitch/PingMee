package com.pingmee.app

import android.app.AlarmManager
import android.app.Application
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
import com.pingmee.app.data.RoomFamilyAlarmStore
import com.pingmee.app.data.SyncManager
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.SupabaseClient
import com.pingmee.app.data.SupabaseRpc
import com.pingmee.app.data.UserPrefs
import com.pingmee.app.speak.GeminiLiveSession
import com.pingmee.app.speak.LiveTokenClient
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
            }).build().also { db ->
            db.quickNotes().onLocalChange = { owner -> PersonalSyncWorker.enqueue(this, owner) }
        }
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
                )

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

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannel(this)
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
        val rpc = SupabaseRpc(client, auth)
        val sync = SyncManager(auth, rpc, app.familyAlarms, app)
        private val http = OkHttpClient()
        private val realtime = http.newBuilder().followRedirects(false).followSslRedirects(false)
            .pingInterval(25, java.util.concurrent.TimeUnit.SECONDS).build()
        suspend fun observeChanges(owner: String) = sync.observeChanges(owner, realtime)
        val liveTokens = LiveTokenClient(BuildConfig.PINGMEE_SUPABASE_URL, BuildConfig.PINGMEE_SUPABASE_KEY, http)
        val speak = GeminiLiveSession(app, http, liveTokens, repository, auth, rpc)
    }
}
