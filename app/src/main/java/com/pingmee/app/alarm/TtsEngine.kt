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
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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

internal data class AnnouncementProfile(val rate: Float, val pitch: Float, val repeats: Int)
internal data class AnnouncementScript(val tone: String?, val segments: List<String>)
internal data class AlarmSpeechStep(val id: String, val text: String? = null, val silenceMs: Long = 0L)

private val defaultAnnouncementProfile = AnnouncementProfile(0.88f, 0.98f, 1)
private val toneProfiles = mapOf(
    "calm" to AnnouncementProfile(0.85f, 0.96f, 1),
    "urgent" to AnnouncementProfile(0.93f, 1.03f, 2),
    "happy" to AnnouncementProfile(0.90f, 1.05f, 1),
    "firm" to AnnouncementProfile(0.90f, 0.98f, 1),
)
private val leadingAnnouncementTag = Regex("^\\s*\\[([a-z]+)\\]", RegexOption.IGNORE_CASE)
private val announcementPauseTag = Regex("\\[pause\\]", RegexOption.IGNORE_CASE)
private val completeAnnouncementTag = Regex("\\[[^\\[\\]\\r\\n]*\\]")
private val incompleteAnnouncementTag = Regex("\\[\\s*[^\\s\\[\\]]*")

internal fun parseAnnouncement(text: String): AnnouncementScript {
    val tone = leadingAnnouncementTag.find(text)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
        ?.takeIf { it in toneProfiles }
    val segments = announcementPauseTag.split(text).map { part ->
        part.replace(completeAnnouncementTag, " ").replace(incompleteAnnouncementTag, " ")
            .replace("[", "").replace("]", "").trim()
    }.filter { it.isNotEmpty() }
    return AnnouncementScript(tone, segments)
}

private val displaySpeechWhitespace = Regex("[\\s\\p{Z}]+")
internal fun stripSpeechTags(text: String): String = parseAnnouncement(text).segments.joinToString(" ")
    .replace(displaySpeechWhitespace, " ").trim()

internal fun announcementForEditorSave(originalText: String?, originalTitle: String?, edited: String, title: String): String {
    val custom = originalText?.takeUnless { it.isBlank() || it == originalTitle }
    if (custom != null && edited == stripSpeechTags(custom)) return custom
    return stripSpeechTags(edited).ifBlank { title }
}

internal fun announcementProfile(tone: String?, category: String?, priority: String?, generic: Boolean): AnnouncementProfile {
    if (generic) return defaultAnnouncementProfile
    tone?.let { toneProfiles[it] }?.let { return it }
    if (priority.equals("Urgent", true) || priority.equals("High", true)) return AnnouncementProfile(0.92f, 1.02f, 2)
    return when (category?.lowercase(Locale.ROOT)) {
        "health" -> AnnouncementProfile(0.85f, 0.97f, 1)
        "fitness", "study" -> AnnouncementProfile(0.93f, 1.04f, 1)
        "birthday", "anniversary" -> AnnouncementProfile(0.86f, 1.03f, 1)
        "work", "bills" -> AnnouncementProfile(0.90f, 0.98f, 1)
        else -> defaultAnnouncementProfile
    }
}

/** All generated IDs are attempt-scoped; only the final spoken segment completes an attempt. */
internal fun planAlarmSpeechSteps(id: String, segments: List<String>, repeats: Int): List<AlarmSpeechStep> {
    if (segments.isEmpty()) return emptyList()
    val steps = mutableListOf(AlarmSpeechStep("$id:leadin", silenceMs = 350L))
    repeat(repeats.coerceIn(1, 2)) { copy ->
        if (copy > 0) steps.add(AlarmSpeechStep("$id:repeat:$copy", silenceMs = 1200L))
        segments.forEachIndexed { index, text ->
            if (index > 0) steps.add(AlarmSpeechStep("$id:pause:$copy:$index", silenceMs = 400L))
            val isFinal = copy == repeats.coerceIn(1, 2) - 1 && index == segments.lastIndex
            steps.add(AlarmSpeechStep(if (isFinal) id else "$id:segment:$copy:$index", text = text))
        }
    }
    return steps
}

class TtsEngine : Service() {
    private data class Speech(
        val id: String,
        val revision: Long,
        val text: String,
        val language: String,
        val family: FamilyOccurrence?,
        val owner: String,
        val appLanguage: String,
        val category: String?,
        val priority: String?,
        val tone: String?,
    ) {
        val tag get() = family?.tag ?: id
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
    private var initializationFailed = false
    private var drainingFailures = false
    private var lastStartId = 0
    private var current: Speech? = null
    private var checking: Speech? = null
    private var request: AudioFocusRequest? = null
    private var currentNetwork = false
    private var currentGeneric = false
    private var attemptSequence = 0L
    private var attemptId: String? = null
    private var attemptUtterances: Set<String> = emptySet()
    private val timeout = Runnable { failCurrent() }
    private val startupTimeout = Runnable { failWaiting() }
    private val playbackGuard = object : Runnable {
        override fun run() {
            val item = current ?: return
            val guard = this
            scope.launch {
                try {
                    val settings = (application as PingMeeApp).prefs.settings.first()
                    if (current !== item) return@launch
                    if (!stillActive(item, settings.activeAuthId ?: GUEST_OWNER)) stopCurrent()
                    else if (!NotificationHelper.shouldSpeak(this@TtsEngine, settings.spokenAlertsEnabled)) failCurrent(retryLocal = false)
                    else if (!currentGeneric && privateLocked(settings.privateOnLockScreen)) {
                        // Stop detailed playback immediately when privacy becomes active.
                        failCurrent(forceGeneric = true)
                    } else if (currentNetwork && !validatedNetwork()) failCurrent()
                    else main.postDelayed(guard, 250L)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    AppLog.w("TtsEngine", "playbackGuard", failure)
                    if (current === item) failCurrent(retryLocal = false)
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
        val googleInstalled = runCatching {
            packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
                .setPackage(GOOGLE_TTS), 0).isNotEmpty()
        }.getOrDefault(false)
        initializeEngine(if (googleInstalled) GOOGLE_TTS else null)
        main.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
    }

    private fun initializeEngine(preferred: String?) {
        val listener = TextToSpeech.OnInitListener { result ->
            main.post {
                if (destroyed || initializationFailed) return@post
                if (result == TextToSpeech.SUCCESS) {
                    tts?.setAudioAttributes(alarmAudio)
                    tts?.setSpeechRate(0.88f)
                    tts?.setPitch(0.98f)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) = ended(utteranceId, false)
                        override fun onError(utteranceId: String?, errorCode: Int) = ended(utteranceId, true)
                        override fun onStop(utteranceId: String?, interrupted: Boolean) = ended(utteranceId, true)
                        @Deprecated("Required by the Android TTS listener")
                        override fun onError(utteranceId: String?) = ended(utteranceId, true)
                    })
                    ready = true
                    main.removeCallbacks(startupTimeout)
                    playNext()
                } else if (preferred != null) {
                    tts?.shutdown()
                    initializeEngine(null)
                } else {
                    failWaiting()
                }
            }
        }
        tts = if (preferred == null) TextToSpeech(this, listener) else TextToSpeech(this, listener, preferred)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val id = intent?.getStringExtra("id")
        val text = intent?.getStringExtra("text")
        val language = intent?.getStringExtra("language")
        val owner = intent?.getStringExtra("owner")
        val speech = if (intent != null && id != null && !text.isNullOrBlank() && language != null && owner != null)
            Speech(id, intent.getLongExtra("revision", -1L), text, language, FamilyOccurrence.parse(intent.data), owner,
                intent.getStringExtra("app_language").orEmpty(), intent.getStringExtra("category"),
                intent.getStringExtra("priority"), intent.getStringExtra("tone")) else null
        if (speech != null && current?.utteranceId != speech.utteranceId &&
            checking?.utteranceId != speech.utteranceId && waiting.none { it.utteranceId == speech.utteranceId }) {
            if (waiting.size < 20) waiting.addLast(speech) else scope.launch { fallback(speech) }
        }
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
            failWaiting()
            return START_NOT_STICKY
        } catch (failure: IllegalStateException) {
            AppLog.w("TtsEngine", "startForeground", failure)
            failWaiting()
            return START_NOT_STICKY
        }

        if (initializationFailed) {
            failWaiting()
            return START_NOT_STICKY
        }
        if (!ready) {
            main.removeCallbacks(startupTimeout)
            main.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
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
                val settings = app.prefs.settings.first()
                val valid = stillActive(item, settings.activeAuthId ?: GUEST_OWNER)
                if (checking !== item) return@launch
                checking = null
                if (!valid || !NotificationHelper.isSpokenPending(this@TtsEngine, item.tag, item.utteranceId)) {
                    playNext()
                } else if (!settings.spokenAlertsEnabled || !NotificationHelper.ttsAudioAllowed(this@TtsEngine)) {
                    fallback(item)
                    playNext()
                } else if (!speak(item, privateLocked(settings.privateOnLockScreen))) {
                    fallback(item)
                    playNext()
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("TtsEngine", "checkSpeak", failure)
                if (checking === item || current === item || checking == null) {
                    checking = null
                    if (current === item) { clearCurrent(); tts?.stop() }
                    fallback(item)
                    playNext()
                }
            }
        }
    }

    private suspend fun stillActive(item: Speech, owner: String): Boolean {
        if (owner != item.owner) return false
        val app = application as PingMeeApp
        return item.family?.let { family ->
            app.familyAlarms.hasActiveAlert(family.owner, family.id, family.revision, family.fireAt)
        } ?: app.reminders.hasActiveAlert(item.id, item.revision)
    }

    private suspend fun fallback(item: Speech) {
        try {
            val app = application as PingMeeApp
            val settings = app.prefs.settings.first()
            if (!stillActive(item, settings.activeAuthId ?: GUEST_OWNER)) return
            if (item.family == null) app.reminders.fallbackSpokenAlert(item.owner, item.id, item.revision)
            else NotificationHelper.fallbackSpoken(this, item.tag, item.utteranceId, settings.privateOnLockScreen, item.appLanguage)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            AppLog.w("TtsEngine", "fallback", failure)
        }
    }

    private fun failWaiting() {
        initializationFailed = true
        ready = false
        main.removeCallbacks(startupTimeout)
        if (drainingFailures) return
        drainingFailures = true
        scope.launch {
            val interrupted = current
            if (interrupted != null) {
                clearCurrent()
                tts?.stop()
                fallback(interrupted)
            }
            val pendingCheck = checking
            checking = null
            if (pendingCheck != null) fallback(pendingCheck)
            while (waiting.isNotEmpty()) fallback(waiting.removeFirst())
            drainingFailures = false
            stopSelfSafely()
        }
    }

    private fun privateLocked(privateOnLockScreen: Boolean): Boolean =
        privateAlarmSpeech(privateOnLockScreen, getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false)

    private fun validatedNetwork(): Boolean = runCatching {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(false)

    private fun selectVoice(engine: TextToSpeech, locale: Locale, online: Boolean): Voice? =
        engine.voices.orEmpty().filter {
            voiceEligible(locale, it.locale, online, it.isNetworkConnectionRequired,
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty())
        }.maxWithOrNull(Comparator { a, b ->
            compareVoiceRank(locale, online, a.locale, a.isNetworkConnectionRequired, a.quality, a.latency,
                b.locale, b.isNetworkConnectionRequired, b.quality, b.latency)
        })

    private fun speak(item: Speech, generic: Boolean, offlineOnly: Boolean = false): Boolean {
        val engine = tts ?: return false
        val script = parseAnnouncement(item.text)
        val useGeneric = generic || script.segments.isEmpty()
        val language = if (useGeneric) item.appLanguage.ifBlank { item.language } else item.language
        val locale = Locale.forLanguageTag(language)
        val online = !offlineOnly && validatedNetwork()
        val voice = selectVoice(engine, locale, online)
        if (voice != null) {
            if (engine.setVoice(voice) != TextToSpeech.SUCCESS) {
                return if (voice.isNetworkConnectionRequired && online) speak(item, generic, offlineOnly = true) else false
            }
        } else {
            val langStatus = engine.setLanguage(locale)
            if (langStatus == TextToSpeech.LANG_MISSING_DATA || langStatus == TextToSpeech.LANG_NOT_SUPPORTED) return false
            // An engine may silently select a default-language or network voice after setLanguage.
            val fallbackVoice = engine.voice ?: return false
            if (!voiceEligible(locale, fallbackVoice.locale, online, fallbackVoice.isNetworkConnectionRequired,
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in fallbackVoice.features.orEmpty())) return false
        }
        val focusSequence = ++attemptSequence
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAudio)
            .setOnAudioFocusChangeListener({
                if (shouldStopOnAudioFocus(it) && current === item && attemptSequence == focusSequence)
                    failCurrent(retryLocal = false)
            }, main)
            .build()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        request = focus
        current = item
        currentNetwork = engine.voice?.isNetworkConnectionRequired == true
        currentGeneric = useGeneric
        val id = "${item.utteranceId}:$focusSequence"
        attemptId = id
        val profile = announcementProfile(item.tone ?: script.tone, item.category, item.priority, useGeneric)
        engine.setSpeechRate(profile.rate)
        engine.setPitch(profile.pitch)
        val text = resolveAlarmSpeechText(useGeneric, item.text, alarmLanguage(language).getString(R.string.reminder_due))
        val segments = if (useGeneric) listOf(text) else script.segments
        val steps = planAlarmSpeechSteps(id, segments, profile.repeats)
        attemptUtterances = steps.mapTo(mutableSetOf()) { it.id }
        val queued = steps.withIndex().all { (index, step) ->
            if (step.text == null) engine.playSilentUtterance(step.silenceMs,
                if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, step.id) == TextToSpeech.SUCCESS
            else engine.speak(step.text, TextToSpeech.QUEUE_ADD, null, step.id) == TextToSpeech.SUCCESS
        }
        if (!queued) {
            val retry = currentNetwork && online
            clearCurrent()
            engine.stop()
            return if (retry) speak(item, generic, offlineOnly = true) else false
        }
        main.postDelayed(timeout, if (profile.repeats > 1 || segments.size > 1) 90_000L else 45_000L)
        main.postDelayed(playbackGuard, 250L)
        return true
    }

    private fun ended(utteranceId: String?, failed: Boolean) {
        main.post {
            val id = attemptId ?: return@post
            if (utteranceId == null || utteranceId !in attemptUtterances) return@post
            if (failed) failCurrent()
            else if (utteranceId == id) {
                clearCurrent()
                playNext()
            }
        }
    }

    private fun failCurrent(retryLocal: Boolean = true, forceGeneric: Boolean = false) {
        val item = current ?: return
        val retry = retryLocal && currentNetwork
        val generic = currentGeneric || forceGeneric
        clearCurrent()
        tts?.stop()
        checking = item
        scope.launch {
            try {
                val settings = (application as PingMeeApp).prefs.settings.first()
                val valid = stillActive(item, settings.activeAuthId ?: GUEST_OWNER)
                if (checking !== item) return@launch
                checking = null
                if (valid && NotificationHelper.isSpokenPending(this@TtsEngine, item.tag, item.utteranceId)) {
                    if ((retry || forceGeneric) && NotificationHelper.shouldSpeak(this@TtsEngine, settings.spokenAlertsEnabled) &&
                        speak(item, generic || privateLocked(settings.privateOnLockScreen), offlineOnly = retry)) return@launch
                    fallback(item)
                }
                playNext()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                if (checking === item) checking = null
                fallback(item)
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
        attemptId = null
        attemptUtterances = emptySet()
        currentNetwork = false
        currentGeneric = false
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
        internal fun privateAlarmSpeech(privateOnLockScreen: Boolean, locked: Boolean): Boolean =
            privateOnLockScreen && locked

        internal fun resolveAlarmSpeechText(generic: Boolean, detailed: String, localizedGeneric: String): String =
            if (generic) localizedGeneric else detailed

        internal fun voiceEligible(requested: Locale, available: Locale, online: Boolean, network: Boolean, installed: Boolean): Boolean =
            installed && requested.language == available.language && (online || !network)

        internal fun compareVoiceRank(requested: Locale, online: Boolean,
            aLocale: Locale, aNetwork: Boolean, aQuality: Int, aLatency: Int,
            bLocale: Locale, bNetwork: Boolean, bQuality: Int, bLatency: Int): Int {
            val a = listOf(
                if (requested.country.isNotBlank() && requested.country == aLocale.country) 1 else 0,
                if (requested.script.isNotBlank() && requested.script == aLocale.script) 1 else 0,
                if (online && aNetwork) 1 else 0, aQuality, -aLatency)
            val b = listOf(
                if (requested.country.isNotBlank() && requested.country == bLocale.country) 1 else 0,
                if (requested.script.isNotBlank() && requested.script == bLocale.script) 1 else 0,
                if (online && bNetwork) 1 else 0, bQuality, -bLatency)
            for (i in a.indices) if (a[i] != b[i]) return a[i].compareTo(b[i])
            return 0
        }
        private const val GOOGLE_TTS = "com.google.android.tts"
        private const val CHANNEL = "reminder-speech"
        private const val FOREGROUND_ID = 27
        private const val STARTUP_TIMEOUT_MS = 10_000L
        @Volatile private var active: TtsEngine? = null

        internal fun shouldStopOnAudioFocus(focusChange: Int): Boolean =
            focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT

        internal fun resolveFamilySpeechLanguage(reminderLanguage: String?, fallbackLanguage: String): String =
            reminderLanguage?.ifBlank { null } ?: fallbackLanguage

        suspend fun enqueue(context: Context, reminder: Reminder): Boolean {
            val settings = (context.applicationContext as PingMeeApp).prefs.settings.first()
            if ((settings.activeAuthId ?: GUEST_OWNER) != reminder.owner) return false
            val language = reminder.languageTag.ifBlank { settings.languageTag }
            val strings = context.alarmLanguage(language)
            val name = settings.displayName?.trim()?.takeIf { it.isNotBlank() && reminder.owner != GUEST_OWNER }
            val custom = reminder.announcementText.takeUnless { it.isBlank() || it == reminder.title }
            val tone = custom?.let { parseAnnouncement(it).tone }
            val text = if (custom != null && stripSpeechTags(custom).isNotBlank()) custom else {
                val sentence = strings.getString(R.string.personal_speech, reminder.title)
                if (name == null || sentence.startsWith(name, ignoreCase = true)) sentence
                else strings.getString(R.string.personal_speech_named, name, sentence)
            }
            return enqueue(context, reminder.id, reminder.revision, language, text, owner = reminder.owner,
                appLanguage = settings.languageTag, category = reminder.category, priority = reminder.priority, tone = tone)
        }

        fun enqueueFamily(context: Context, reminder: FamilyAlarm, language: String): Boolean {
            val spokenLanguage = resolveFamilySpeechLanguage(reminder.announcementLanguage, language)
            val tone = reminder.announcementText?.let { parseAnnouncement(it).tone }
            val sentence = reminder.announcementText?.takeIf { stripSpeechTags(it).isNotBlank() } ?: reminder.title
            val strings = context.alarmLanguage(spokenLanguage)
            val sender = reminder.senderName?.trim()?.takeIf { it.isNotBlank() }
            val relation = localizedFamilyRelation(strings, reminder.senderRelation)
            val text = when {
                sender == null -> strings.getString(R.string.family_speech, sentence)
                relation == null -> strings.getString(R.string.family_speech_sender, sender, sentence)
                else -> strings.getString(R.string.family_speech_relation, sender, relation, sentence)
            }
            return enqueue(context, reminder.id, reminder.revision, spokenLanguage, text, FamilyOccurrence.of(reminder).uri(),
                owner = reminder.owner, appLanguage = language, tone = tone)
        }

        private fun enqueue(
            context: Context, id: String, revision: Long, language: String, text: String, target: Uri? = null, owner: String, appLanguage: String = "",
            category: String? = null, priority: String? = null, tone: String? = null,
        ): Boolean {
            return try {
                context.startForegroundService(
                    Intent(context, TtsEngine::class.java)
                        .setData(target)
                        .putExtra("id", id)
                        .putExtra("owner", owner)
                        .putExtra("revision", revision)
                        .putExtra("language", language)
                        .putExtra("app_language", appLanguage)
                        .putExtra("text", text)
                        .putExtra("category", category)
                        .putExtra("priority", priority)
                        .putExtra("tone", tone),
                )
                true
            } catch (failure: IllegalStateException) {
                AppLog.w("TtsEngine", "enqueue", failure)
                // Android can deny foreground service starts from inexact alarms.
                false
            } catch (failure: SecurityException) {
                AppLog.w("TtsEngine", "enqueue", failure)
                // The caller replaces the existing quiet notification if still active.
                false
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
