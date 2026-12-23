package com.pingmee.app.alarm

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.pingmee.app.PingMeeApp
import com.pingmee.app.R
import com.pingmee.app.data.FamilyAlarm
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.localizedFamilyRelation
import com.pingmee.app.util.AppLog
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TtsEngine : Service() {
    private data class Speech(
        val id: String,
        val revision: Long,
        val text: String,
        val language: String,
        val family: FamilyOccurrence?,
    ) {
        val utteranceId get() = family?.uri()?.toString() ?: "$id:$revision"
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val waiting = ArrayDeque<Speech>()
    private val alarmAudio = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audio get() = requireNotNull(getSystemService(AudioManager::class.java))
    private val notifications get() = requireNotNull(getSystemService(NotificationManager::class.java))
    private var tts: TextToSpeech? = null
    private var ready = false
    private var destroyed = false
    private var lastStartId = 0
    private var current: Speech? = null
    private var checking: Speech? = null
    private var request: AudioFocusRequest? = null
    private val timeout = Runnable { stopCurrent() }
    private val startupTimeout = Runnable { stopSelfSafely() }
    private val playbackGuard = object : Runnable {
        override fun run() {
            val item = current ?: return
            val guard = this
            scope.launch {
                try {
                    val settings = (application as PingMeeApp).prefs.settings.first()
                    if (current !== item) return@launch
                    if (!settings.spokenAlertsEnabled || !speechAllowed(settings.privateOnLockScreen)) stopCurrent()
                    else main.postDelayed(guard, 500L)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    AppLog.w("TtsEngine", "playbackGuard", failure)
                    if (current === item) stopCurrent()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        active = this
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.spoken_reminders), NotificationManager.IMPORTANCE_LOW),
        )
        tts = TextToSpeech(this) { result ->
            main.post {
                if (destroyed) return@post
                if (result == TextToSpeech.SUCCESS) {
                    tts?.setAudioAttributes(alarmAudio)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) = ended(utteranceId)
                        override fun onError(utteranceId: String?, errorCode: Int) = ended(utteranceId)
                        override fun onStop(utteranceId: String?, interrupted: Boolean) = ended(utteranceId)
                        @Deprecated("Required by the Android TTS listener")
                        override fun onError(utteranceId: String?) = ended(utteranceId)
                    })
                    ready = true
                    main.removeCallbacks(startupTimeout)
                    playNext()
                } else {
                    stopSelfSafely()
                }
            }
        }
        main.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val localized = alarmLanguage(intent?.getStringExtra("app_language").orEmpty())
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, localized.getString(R.string.spoken_reminders), NotificationManager.IMPORTANCE_LOW),
        )
        val foregroundNotice = Notification.Builder(localized, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pingmee)
            .setContentTitle(localized.getString(R.string.reminder_alerts))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(FOREGROUND_ID, foregroundNotice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(FOREGROUND_ID, foregroundNotice)
            }
        } catch (failure: SecurityException) {
            AppLog.w("TtsEngine", "startForeground", failure)
            stopSelf(startId)
            return START_NOT_STICKY
        } catch (failure: IllegalStateException) {
            AppLog.w("TtsEngine", "startForeground", failure)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (!ready) {
            main.removeCallbacks(startupTimeout)
            main.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
        }

        val id = intent?.getStringExtra("id")
        val text = intent?.getStringExtra("text")
        val language = intent?.getStringExtra("language")
        if (intent != null && id != null && !text.isNullOrBlank() && language != null && waiting.size < 20) {
            val speech = Speech(id, intent.getLongExtra("revision", -1L), text, language, FamilyOccurrence.parse(intent.data))
            if (current?.utteranceId != speech.utteranceId && waiting.none { it.utteranceId == speech.utteranceId }) {
                waiting.addLast(speech)
            }
        }
        playNext()
        return START_NOT_STICKY
    }

    private fun stopSelfSafely() {
        if (lastStartId > 0) stopSelf(lastStartId) else stopSelf()
    }

    private fun playNext() {
        if (!ready || current != null || checking != null) return
        val item = waiting.removeFirstOrNull()
        if (item == null) {
            stopSelfSafely()
            return
        }
        checking = item
        scope.launch {
            try {
                val app = application as PingMeeApp
                val valid = item.family?.let { family ->
                    app.familyAlarms.hasActiveAlert(family.owner, family.id, family.revision, family.fireAt)
                } ?: app.reminders.hasActiveAlert(item.id, item.revision)
                val settings = app.prefs.settings.first()
                if (checking !== item) return@launch
                checking = null
                if (!valid || !settings.spokenAlertsEnabled || !speechAllowed(settings.privateOnLockScreen)) {
                    playNext()
                } else if (!speak(item)) {
                    playNext()
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("TtsEngine", "checkSpeak", failure)
                if (checking === item) {
                    checking = null
                    playNext()
                }
            }
        }
    }

    private fun speechAllowed(privateOnLockScreen: Boolean): Boolean {
        val locked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        return (!locked || !privateOnLockScreen) && NotificationHelper.ttsAudioAllowed(this)
    }

    private fun selectOfflineVoice(engine: TextToSpeech, locale: Locale): Voice? {
        val offlineVoices = engine.voices.orEmpty().filter {
            !it.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }
        val exactOrScript = offlineVoices
            .filter {
                it.locale.language == locale.language &&
                    (locale.script.isEmpty() || locale.script == it.locale.script)
            }
            .maxWithOrNull(compareBy<Voice>({ it.locale == locale }, { it.quality }))
        if (exactOrScript != null) return exactOrScript

        return offlineVoices
            .filter { it.locale.language == locale.language }
            .maxByOrNull { it.quality }
    }

    private fun speak(item: Speech): Boolean {
        val engine = tts ?: return false
        val locale = Locale.forLanguageTag(item.language)
        val voice = selectOfflineVoice(engine, locale)
        if (voice != null) {
            if (engine.setVoice(voice) != TextToSpeech.SUCCESS) return false
        } else {
            val langStatus = engine.setLanguage(locale)
            if (langStatus == TextToSpeech.LANG_MISSING_DATA || langStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
                return false
            }
        }
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAudio)
            .setOnAudioFocusChangeListener({ if (shouldStopOnAudioFocus(it) && current === item) stopCurrent() }, main)
            .build()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        request = focus
        current = item
        if (engine.speak(item.text, TextToSpeech.QUEUE_FLUSH, null, item.utteranceId) != TextToSpeech.SUCCESS) {
            clearCurrent()
            return false
        }
        main.postDelayed(timeout, 45_000L)
        main.postDelayed(playbackGuard, 500L)
        return true
    }

    private fun ended(utteranceId: String?) {
        main.post {
            val item = current ?: return@post
            if (utteranceId == item.utteranceId) {
                clearCurrent()
                playNext()
            }
        }
    }

    private fun stopCurrent() {
        tts?.stop()
        clearCurrent()
        playNext()
    }

    private fun clearCurrent() {
        main.removeCallbacks(playbackGuard)
        main.removeCallbacks(timeout)
        request?.let { audio.abandonAudioFocusRequest(it) }
        request = null
        current = null
    }

    override fun onDestroy() {
        destroyed = true
        if (active === this) active = null
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        clearCurrent()
        tts?.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "reminder-speech"
        private const val FOREGROUND_ID = 27
        private const val STARTUP_TIMEOUT_MS = 10_000L
        @Volatile private var active: TtsEngine? = null

        internal fun shouldStopOnAudioFocus(focusChange: Int): Boolean =
            focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT

        internal fun resolveFamilySpeechLanguage(reminderLanguage: String?, fallbackLanguage: String): String =
            reminderLanguage?.ifBlank { null } ?: fallbackLanguage

        suspend fun enqueue(context: Context, reminder: Reminder) {
            val settings = (context.applicationContext as PingMeeApp).prefs.settings.first()
            if ((settings.activeAuthId ?: GUEST_OWNER) != reminder.owner) return
            val language = reminder.languageTag.ifBlank { settings.languageTag }
            val strings = context.alarmLanguage(language)
            val name = settings.displayName?.trim()?.takeIf { it.isNotBlank() && reminder.owner != GUEST_OWNER }
            val sentence = reminder.announcementText.takeUnless { it.isBlank() || it == reminder.title }
                ?: strings.getString(R.string.personal_speech, reminder.title)
            val text = if (name == null || sentence.startsWith(name, ignoreCase = true)) sentence
            else strings.getString(R.string.personal_speech_named, name, sentence)
            enqueue(context, reminder.id, reminder.revision, language, text, appLanguage = settings.languageTag)
        }

        fun enqueueFamily(context: Context, reminder: FamilyAlarm, language: String) {
            val spokenLanguage = resolveFamilySpeechLanguage(reminder.announcementLanguage, language)
            val sentence = reminder.announcementText ?: reminder.title
            val strings = context.alarmLanguage(spokenLanguage)
            val sender = reminder.senderName?.trim()?.takeIf { it.isNotBlank() }
            val relation = localizedFamilyRelation(strings, reminder.senderRelation)
            val text = when {
                sender == null -> strings.getString(R.string.family_speech, sentence)
                relation == null -> strings.getString(R.string.family_speech_sender, sender, sentence)
                else -> strings.getString(R.string.family_speech_relation, sender, relation, sentence)
            }
            enqueue(context, reminder.id, reminder.revision, spokenLanguage, text, FamilyOccurrence.of(reminder).uri(), appLanguage = language)
        }

        private fun enqueue(
            context: Context, id: String, revision: Long, language: String, text: String, target: Uri? = null, appLanguage: String = "",
        ) {
            try {
                context.startForegroundService(
                    Intent(context, TtsEngine::class.java)
                        .setData(target)
                        .putExtra("id", id)
                        .putExtra("revision", revision)
                        .putExtra("language", language)
                        .putExtra("app_language", appLanguage)
                        .putExtra("text", text),
                )
            } catch (failure: IllegalStateException) {
                AppLog.w("TtsEngine", "enqueue", failure)
                // Android can deny foreground service starts from inexact alarms.
            } catch (failure: SecurityException) {
                AppLog.w("TtsEngine", "enqueue", failure)
                // The already-posted alarm notification remains available.
            }
        }

        fun cancel(id: String, revision: Long) =
            cancelWhere { it.family == null && it.id == id && it.revision == revision }

        internal fun cancelFamily(occurrence: FamilyOccurrence) = cancelWhere { it.family == occurrence }

        private fun cancelWhere(matches: (Speech) -> Boolean) {
            val service = active ?: return
            service.main.post {
                service.waiting.removeAll(matches)
                if (service.checking?.let(matches) == true) {
                    service.checking = null
                    service.playNext()
                }
                if (service.current?.let(matches) == true) service.stopCurrent()
            }
        }
    }
}
