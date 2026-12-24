package com.pingmee.app.speak

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import com.pingmee.app.util.AppLog
import com.pingmee.app.R
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.data.SpeakDraft
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.UserPrefs
import com.pingmee.app.speak.SpeakTransportBudget.INPUT_RATE
import com.pingmee.app.ui.navigation.resolveReminder24Hour
import java.io.IOException
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject

// OkHttp upgrades HTTP/1.1 only. Use the same pool and protocol for both calls.
internal fun OkHttpClient.liveTransport() = newBuilder()
    .protocols(listOf(Protocol.HTTP_1_1))
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .pingInterval(15, TimeUnit.SECONDS)
    .build()

internal fun OkHttpClient.warmLiveConnection(endpoint: String): Call {
    val origin = Request.Builder().url(endpoint).build().url.resolve("/")!!
    // Only DNS/TCP/TLS matter. Never attach credentials or wait for a status.
    return newCall(Request.Builder().url(origin).head().build()).apply {
        timeout().timeout(3, TimeUnit.SECONDS)
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = Unit
            override fun onResponse(call: Call, response: Response) = response.close()
        })
    }
}

class GeminiLiveSession(
    context: Context,
    http: OkHttpClient,
    private val tokens: LiveTokenClient,
    private val repository: ReminderRepository,
    private val auth: com.pingmee.app.data.AuthManager,
    private val rpc: com.pingmee.app.data.SupabaseRpc,
) {
    private val transport = http.liveTransport()

    enum class State {
        Idle,
        Starting,
        Buffering,
        Listening,
        BufferFull,
        MicUnavailable,
        ManualOnly,
        SignInRequired,
        TrialExpired,
        GuestSignInUnavailable,
        QuotaReached,
        GuestDailyLimit,
        ServiceDisabled,
        ClockChanged,
    }
    data class SpeakReceipt(
        val badge: String,
        val headline: String,
        val items: List<String>,
        val note: String? = null,
        val isFamily: Boolean = false,
        val committed: Boolean = false,
    )
    data class ResultRow(val id: String, val title: String, val alert: AlarmScheduleReceipt?, val dueAt: Long? = null, val action: String = "create")
    data class BatchResult(
        val owner: String,
        val saved: List<ResultRow> = emptyList(),
        val unsaved: List<Pair<String, String?>> = emptyList(),
        val unverified: Boolean = false,
    )
    private val mutableResult = MutableStateFlow<BatchResult?>(null)
    val batchResult = mutableResult.asStateFlow()

    private fun savedRow(owner: String, row: ResultRow) {
        val current = mutableResult.value?.takeIf { it.owner == owner } ?: BatchResult(owner)
        mutableResult.value = current.copy(
            saved = current.saved.filterNot { it.id == row.id } + row,
            unsaved = current.unsaved.filterNot { it.first == row.id },
        )
    }

    private fun unsavedRow(owner: String, id: String, title: String?) {
        val current = mutableResult.value?.takeIf { it.owner == owner } ?: BatchResult(owner)
        if (current.saved.none { it.id == id }) mutableResult.value =
            current.copy(unsaved = current.unsaved.filterNot { it.first == id } + (id to title))
    }

    private class BufferFull : IOException()
    private class MicUnavailable : IOException()
    private class AudioInterrupted : IOException()
    private class ClockChanged : IOException()
    private class GuestSignInUnavailable : IOException()
    private class PlaybackPacket(val pcm: ByteArray, val epoch: Int)
    private class PendingToolBatch(val calls: JSONArray)

    private val app = context.applicationContext
    private val consentPrefs = UserPrefs(app)
    private val consentActive = AtomicBoolean(true)
    private val sessionHadActivity = AtomicBoolean(false)
    private val mutableState = MutableStateFlow(State.Idle)
    val state = mutableState.asStateFlow()
    private val mutableLevel = MutableStateFlow(0f)
    val level = mutableLevel.asStateFlow()
    private val mutableNotice = MutableStateFlow<String?>(null)
    val notice = mutableNotice.asStateFlow()
    private val mutableResultOwner = MutableStateFlow<String?>(null)
    val resultOwner = mutableResultOwner.asStateFlow()
    private val mutableReceipt = MutableStateFlow<SpeakReceipt?>(null)
    val receipt = mutableReceipt.asStateFlow()
    // A later tool result may replace the receipt. Keep unsaved batch items visible
    // until dismissal or the next session, without persisting uncommitted speech.
    private val mutableGuestUnsaved = MutableStateFlow<List<String>>(emptyList())
    val guestUnsaved = mutableGuestUnsaved.asStateFlow()
    class ShiftConfirmation(val preview: String) {
        internal val answer = CompletableDeferred<Boolean>()
        fun respond(accept: Boolean) { answer.complete(accept) }
    }
    private val mutableShift = MutableStateFlow<ShiftConfirmation?>(null)
    val shift = mutableShift.asStateFlow()

    // Ownership transfers on Main, so setup cannot race a tap or start a second socket.
    // Owned by the session (not SpeakScreen) so navigating across in-app screens keeps Speak live.
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var active: Job? = null
    private val mutableRunning = MutableStateFlow(false)
    val isRunning = mutableRunning.asStateFlow()
    private val mutableStartupFailed = MutableStateFlow(false)
    val startupFailed = mutableStartupFailed.asStateFlow()
    private var lastWarmAt = 0L

    fun warmConnection() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastWarmAt < 30_000L) return
        lastWarmAt = now
        transport.warmLiveConnection(ENDPOINT)
    }

    fun start(
        owner: String,
        languageTag: String,
        currentIdentity: suspend () -> LiveTokenClient.Identity?,
        timeFormatMode: String = "12h",
    ) {
        if (active != null || mutableRunning.value) return
        mutableStartupFailed.value = false
        sessionScope.launch {
            try {
                listen(owner, languageTag, currentIdentity, timeFormatMode)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AppLog.w(TAG, "start", failure)
                mutableStartupFailed.value = true
            }
        }
    }

    fun requestStop() {
        active?.cancel()
    }

    private inner class Connection(
        scope: CoroutineScope,
        val owner: String,
        val locale: Locale,
        timeFormatMode: String = "12h",
        currentIdentity: suspend () -> LiveTokenClient.Identity?,
    ) {
        val zone: ZoneId = ZoneId.systemDefault()
        val use24HourClock: Boolean = resolveReminder24Hour(app, timeFormatMode)
        private val started = SystemClock.elapsedRealtime()
        private val clock = ZonedDateTime.now(zone)
        private var identity: LiveTokenClient.Identity? = null
        val incoming = Channel<String>(24)
        var socket: WebSocket? = null
            private set

        fun contextIssue(): String? {
            if (!consentActive.get() ||
                app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) return "permission_revoked"
            if (identity?.isCurrent?.invoke() == false) return "identity_changed"
            if (zone != ZoneId.systemDefault()) return "clock_changed"
            val now = ZonedDateTime.now(zone)
            val elapsed = SystemClock.elapsedRealtime() - started
            val drift = now.toInstant().toEpochMilli() - clock.toInstant().toEpochMilli() - elapsed
            if (now.toLocalDate() != clock.toLocalDate() || now.offset != clock.offset || abs(drift) >= 30_000) {
                return "clock_changed"
            }
            return null
        }

        fun validContext(): Boolean = contextIssue() == null


        var failureState: State? = null
            private set

        val ready = scope.async {
            try {
                val prefs = consentPrefs.settings.first()
                consentActive.set(prefs.voiceConsentGranted && prefs.speakEnabled)
                if (!consentActive.get()) return@async null
                val user = currentIdentity()?.takeIf { it.owner == owner } ?: return@async null
                identity = user
                if (repository.activeOwner.first() != owner || !validContext()) return@async null
                // Overlap the cold handshake with the one allowed token request.
                val warmup = transport.warmLiveConnection(ENDPOINT)
                val token = try {
                    tokens.take(user, zone, locale, use24HourClock)
                } finally {
                    warmup.cancel()
                }
                speakDiagnostic("token_received")
                ensureActive()
                if (repository.activeOwner.first() != owner || !validContext()) return@async null
                socket = connect(token, incoming)
                val setupReady = withTimeoutOrNull(12_000L) {
                    var complete = false
                    while (!complete) {
                        val message = incoming.receiveCatching().getOrNull()
                        if (message == null) {
                            speakDiagnostic("socket_closed_before_setup")
                            return@withTimeoutOrNull false
                        }
                        val event = JSONObject(message)
                        if (event.has("error") || event.has("goAway")) {
                            speakDiagnostic("provider_setup_rejected")
                            return@withTimeoutOrNull false
                        }
                        complete = event.has("setupComplete")
                    }
                    true
                }
                if (setupReady == null) speakDiagnostic("setup_timeout")
                if (setupReady == true && validContext()) {
                    speakDiagnostic("setup_complete")
                    user
                } else null
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w(TAG, "connect", failure)
                speakDiagnostic("connection_failed")
                failureState = when (failure) {
                    is com.pingmee.app.data.GuestSignInDisabled -> State.GuestSignInUnavailable
                    is LiveTokenClient.SignInRequired -> State.SignInRequired
                    is LiveTokenClient.TrialExpired -> State.TrialExpired
                    is LiveTokenClient.QuotaReached -> State.QuotaReached
                    is LiveTokenClient.ServiceDisabled -> State.ServiceDisabled
                    else -> null
                }
                null
            }
        }

        fun close() {
            ready.cancel()
            socket?.cancel()
            incoming.cancel()
        }
    }


    suspend fun stop() = withContext(Dispatchers.Main.immediate) {
        active?.cancelAndJoin()
        clearNotice()
        mutableState.value = State.Idle
    }

    fun clearNotice() {
        mutableNotice.value = null
        mutableReceipt.value = null
        mutableGuestUnsaved.value = emptyList()
        mutableResult.value = null
    }

    suspend fun listen(
        owner: String,
        languageTag: String,
        currentIdentity: suspend () -> LiveTokenClient.Identity?,
        timeFormatMode: String = "12h",
    ) = withContext(Dispatchers.Main.immediate) {
        if (active != null) return@withContext
        active = coroutineContext.job
        mutableRunning.value = true
        mutableStartupFailed.value = false
        sessionHadActivity.set(false)
        consentActive.set(true)
        mutableState.value = State.Starting
        try {
            clearNotice()
            mutableResultOwner.value = owner
            if (owner == GUEST_OWNER && repository.guestVoiceFull()) {
                mutableState.value = State.GuestDailyLimit
                return@withContext
            }
            if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                throw MicUnavailable()
            }
            stream(owner, Locale.forLanguageTag(languageTag), currentIdentity, timeFormatMode)
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: GuestSignInUnavailable) {
            mutableState.value = State.GuestSignInUnavailable
        } catch (_: LiveTokenClient.SignInRequired) {
            mutableState.value = State.SignInRequired
        } catch (_: LiveTokenClient.TrialExpired) {
            mutableState.value = State.TrialExpired
        } catch (_: LiveTokenClient.QuotaReached) {
            mutableState.value = State.QuotaReached
        } catch (_: LiveTokenClient.ServiceDisabled) {
            mutableState.value = State.ServiceDisabled
        } catch (_: BufferFull) {
            speakDiagnostic("audio_buffer_full")
            mutableState.value = State.BufferFull
        } catch (error: ClockChanged) {
            AppLog.w(TAG, "clockChanged", error)
            if (mutableResult.value?.let { it.owner == owner && it.saved.isNotEmpty() } != true) {
                mutableState.value = State.ClockChanged
            }
        } catch (_: AudioInterrupted) {
            speakDiagnostic("audio_interrupted")
            // Audio focus loss is not a network error; keep verified receipts.
            try {
                if (sessionHadActivity.get() &&
                    mutableResult.value?.owner != owner &&
                    repository.activeOwner.first() == owner
                ) {
                    unsavedRow(owner, "interrupted", null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AppLog.w(TAG, "interruptionResult", failure)
            }
            if (mutableResult.value?.saved.isNullOrEmpty() && mutableReceipt.value == null) {
                mutableState.value = State.ManualOnly
            }
        } catch (_: MicUnavailable) {
            speakDiagnostic("microphone_unavailable")
            mutableState.value = State.MicUnavailable
        } catch (failure: Exception) {
            AppLog.w(TAG, "listen", failure)
            speakDiagnostic("session_failed")
            mutableState.value = State.ManualOnly
        } finally {
            active = null
            mutableRunning.value = false
            mutableLevel.value = 0f
            if (mutableState.value in setOf(State.Starting, State.Listening, State.Buffering)) mutableState.value = State.Idle
        }
    }

    private suspend fun stream(
        owner: String,
        locale: Locale,
        currentIdentity: suspend () -> LiveTokenClient.Identity?,
        timeFormatMode: String = "12h",
    ): Unit = coroutineScope {
        // Bounded, in-memory first words: cover the complete token + socket setup budget.
        // Never evict the opening or persist raw audio. Cancellation wipes queued frames.
        val mic = Channel<ShortArray>(SpeakTransportBudget.MIC_BUFFER_FRAMES, onUndeliveredElement = { it.fill(0) })
        val playback = Channel<PlaybackPacket>(32, onUndeliveredElement = { it.pcm.fill(0) })
        val playbackEpoch = AtomicInteger()
        val silence = SpeakSilence()
        val capture = launch(Dispatchers.IO) { record(mic, silence) }
        val connection = Connection(this, owner, locale, timeFormatMode, currentIdentity)
        try {
            val identity = withTimeoutOrNull(SpeakTransportBudget.CONNECT_TIMEOUT_MS) {
                connection.ready.await()
            } ?: when (connection.failureState) {
                State.GuestSignInUnavailable -> throw GuestSignInUnavailable()
                State.SignInRequired -> throw LiveTokenClient.SignInRequired()
                State.TrialExpired -> throw LiveTokenClient.TrialExpired()
                State.QuotaReached -> throw LiveTokenClient.QuotaReached()
                State.ServiceDisabled -> throw LiveTokenClient.ServiceDisabled()
                else -> throw IOException("Speak setup unavailable")
            }
            val issue = connection.contextIssue()
            if (issue == "clock_changed") throw ClockChanged()
            if (issue != null || repository.activeOwner.first() != owner) throw IOException("Speak context changed")
            val consentWatcher = launch {
                consentPrefs.settings.collect { prefs ->
                    val allowed = prefs.voiceConsentGranted && prefs.speakEnabled
                    consentActive.set(allowed)
                    if (!allowed) connection.incoming.close()
                }
            }
            val webSocket = requireNotNull(connection.socket)
            val incoming = connection.incoming
            val strings = app.createConfigurationContext(
                Configuration(app.resources.configuration).apply { setLocale(connection.locale) }
            )
            val tools = SpeakToolHandler(strings, repository, connection.zone, owner, connection::validContext, auth, rpc,
                connection.use24HourClock) { preview ->
                val request = ShiftConfirmation(preview)
                mutableShift.value = request
                try {
                    withTimeoutOrNull(60_000L) { request.answer.await() } == true
                } finally {
                    mutableShift.value = null
                }
            }
            val hasCommittedMutation = AtomicBoolean(false)
            tools.onBatchSaved = { task, alarm ->
                hasCommittedMutation.set(true)
                sessionHadActivity.set(true)
                savedRow(owner, ResultRow(task.id, task.title, alarm, task.dueAt))
            }
            tools.onMutationResult = { task, alarm, action ->
                hasCommittedMutation.set(true)
                sessionHadActivity.set(true)
                savedRow(owner, ResultRow(task.id, task.title, alarm, task.dueAt, action))
            }
            tools.onBatchUnresolved = recover@ { id, title, notes, tag ->
                if (repository.activeOwner.first() != owner) return@recover
                val committed = try {
                    repository.hasCommittedSpeakReminder(owner, id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    val current = mutableResult.value?.takeIf { it.owner == owner } ?: BatchResult(owner)
                    mutableResult.value = current.copy(unverified = true)
                    return@recover
                }
                if (committed && title != null) {
                    if (mutableResult.value?.saved?.none { it.id == id } != false) {
                        savedRow(owner, ResultRow(id, title, null))
                    }
                    return@recover
                }
                val retained = try {
                    title != null && repository.keepSpeakDraft(SpeakDraft(
                        id, owner, title, notes, tag ?: locale.toLanguageTag(),
                        System.currentTimeMillis(),
                    ))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                if (repository.activeOwner.first() == owner) {
                    if (retained) {
                        if (mutableResult.value?.owner != owner) mutableResult.value = BatchResult(owner)
                    } else unsavedRow(owner, id, title)
                }
            }
            // Treat focus loss as a recoverable interruption rather than a bare
            // coroutine cancellation that silently loses the unsaved result.
            val audioFocusLost = CompletableDeferred<Unit>()
            val focusWatcher = launch {
                audioFocusLost.await()
                throw AudioInterrupted()
            }
            val player = launch(Dispatchers.IO) {
                try {
                    play(playback, playbackEpoch) { audioFocusLost.complete(Unit) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (interrupted: AudioInterrupted) {
                    throw interrupted
                } catch (failure: Exception) {
                    AppLog.w(TAG, "playback", failure)
                    throw AudioInterrupted()
                }
            }
            val displayedBatches = mutableSetOf<String>()
            val connectedAt = SystemClock.elapsedRealtime()
            val closingAfterTurn = AtomicBoolean(false)
            val receiptCloseStarted = AtomicLong(-1L)
            val endedCleanly = AtomicBoolean(false)
            val toolsInFlight = AtomicInteger(0)
            val audioAllowed = AtomicBoolean(true)
            val toolQueue = Channel<PendingToolBatch>(8)
            val sending = launch(Dispatchers.IO) {
                for (frame in mic) {
                    try {
                        ensureActive()
                        // Buffered opening words may briefly exceed the socket high-water mark.
                        // Wait for a bounded drain instead of rejecting a recoverable backlog.
                        if (!SpeakTransportBudget.awaitSocketDrain(webSocket::queueSize, identity.isCurrent)) {
                            if (!identity.isCurrent()) throw IOException("Speak context changed")
                            throw BufferFull()
                        }
                        val sendIssue = connection.contextIssue()
                        if (sendIssue == "clock_changed") {
                            if (hasCommittedMutation.get()) {
                                // Stop capturing new frames without aborting an already-committed receipt turn.
                                break
                            }
                            throw ClockChanged()
                        }
                        if (sendIssue != null || !webSocket.send(audioFrame(frame))) {
                            throw IOException("Speak stream interrupted")
                        }
                        mutableState.compareAndSet(State.Buffering, State.Listening)
                    } finally {
                        frame.fill(0)
                    }
                }
            }
            val inactivityWatcher = launch {
                while (true) {
                    delay(250L)
                    val receiptClosingAt = receiptCloseStarted.get()
                    if (receiptClosingAt >= 0L && toolsInFlight.get() == 0 && mutableShift.value == null &&
                        SystemClock.elapsedRealtime() - receiptClosingAt >= 6_000L
                    ) {
                        // A committed result must not wait indefinitely for a missing model turn-end.
                        endedCleanly.set(true)
                        incoming.close()
                        break
                    }
                    if (mutableState.value != State.Listening ||
                        mutableShift.value != null ||
                        toolsInFlight.get() > 0 ||
                        closingAfterTurn.get()
                    ) continue
                    when (silence.next(SystemClock.elapsedRealtime(), connectedAt)) {
                        SpeakSilence.Action.WAIT -> Unit
                        SpeakSilence.Action.WELCOME -> {
                            val welcomeIssue = connection.contextIssue()
                            if (welcomeIssue == "clock_changed") throw ClockChanged()
                            if (welcomeIssue != null) throw IOException("Speak context changed")
                            val greeting = strings.getString(R.string.setup_welcome_title) + ". " +
                                strings.getString(R.string.voice_prompt)
                            val part = JSONObject().put("text", "Say only this welcome aloud, without calling tools: $greeting")
                            val turn = JSONObject().put("role", "user").put("parts", JSONArray().put(part))
                            val input = JSONObject().put("turns", JSONArray().put(turn)).put("turnComplete", true)
                            if (!webSocket.send(JSONObject().put("clientContent", input).toString())) {
                                throw IOException("Speak welcome unavailable")
                            }
                        }
                        SpeakSilence.Action.STOP -> {
                            endedCleanly.set(true)
                            incoming.close()
                            break
                        }
                    }
                }
            }
            val toolWorker = launch {
                for (batch in toolQueue) {
                    toolsInFlight.incrementAndGet()
                    try {
                        val calls = batch.calls
                        val responses = JSONArray()
                        var safeResponse = calls.length() in 1..8
                        var committedMutation = false
                        var awaitingClarification = false
                        for (index in 0 until calls.length().coerceAtMost(8)) {
                            val call = calls.optJSONObject(index) ?: continue
                            val id = (call.opt("id") as? String)?.takeIf { it.isNotBlank() && it.length <= 128 } ?: continue
                            val name = call.optString("name").takeIf { it.length in 1..64 } ?: continue
                            val response = tools.execute(name, id, call.optJSONObject("args") ?: JSONObject())
                            val status = response.optString("status")
                            if (status == "committed") hasCommittedMutation.set(true)
                            if (name == "end_session" && status == "closing") {
                                closingAfterTurn.set(true)
                            }
                            safeResponse = safeResponse && (
                                status == "committed" ||
                                    status == "needs_review" ||
                                    status == "declined" ||
                                    (name == "end_session" && status == "closing") ||
                                    (name == "ask_clarification" && status == "awaiting_user") ||
                                    (name == "get_upcoming_tasks" && status == "schedule") ||
                                    (name == "get_family_members" && status == "matches")
                                )
                            val saved = response.optJSONArray("tasks")?.length() ?: 0
                            committedMutation = committedMutation || shouldFinishSpeakAfterMutation(name, status, saved)
                            awaitingClarification = awaitingClarification || status in setOf("awaiting_user", "schedule", "matches")
                            val unresolved = response.optJSONArray("unresolved_items")?.length() ?: 0
                            val failed = response.optJSONArray("failed_items")?.length() ?: 0
                            awaitingClarification = awaitingClarification || unresolved > 0 || failed > 0 || status == "needs_review"
                            val limited = response.optJSONArray("guest_limit_items")
                            val limitedCount = limited?.length() ?: 0
                            if (limitedCount > 0) {
                                safeResponse = false
                                if (displayedBatches.add(id)) {
                                    val unsaved = requireNotNull(limited)
                                    mutableGuestUnsaved.value += List(unsaved.length()) { i ->
                                        val item = unsaved.getJSONObject(i)
                                        val title = item.getString("title")
                                        "#" + item.getInt("index") + if (title.isBlank()) "" else " · $title"
                                    }
                                }
                            }
                            if (status == "committed" || limitedCount > 0) {
                                val alarms = response.optJSONArray("tasks")
                                val signals = (0 until saved).map { alarms?.optJSONObject(it)?.optString("alarm_delivery") }
                                val actionKind = response.optString("action")
                                val limitOnly = limitedCount > 0 && saved == 0
                                val assignedCount = response.optInt("assigned_count", 1).coerceAtLeast(1)
                                val notifiedCount = response.optInt("notified_count", 0).coerceAtLeast(0)
                                val headline = if (limitOnly) strings.getString(R.string.speak_limit) else when (actionKind) {
                                    "cancel" -> strings.getString(R.string.voice_receipt_cancelled)
                                    "complete" -> strings.getString(R.string.voice_receipt_completed)
                                    "assign_family" -> {
                                        val base = strings.getString(R.string.voice_receipt_family)
                                        when {
                                            assignedCount > 1 && notifiedCount > 0 -> "$base ($assignedCount + $notifiedCount)"
                                            assignedCount > 1 -> "$base ($assignedCount)"
                                            notifiedCount > 0 -> "$base (+$notifiedCount)"
                                            else -> base
                                        }
                                    }
                                    "update" -> strings.getString(R.string.voice_receipt_updated)
                                    "shift" -> strings.getString(R.string.voice_receipt_moved, saved)
                                    else -> strings.getString(R.string.voice_receipt_saved, saved)
                                }
                                val items = buildList {
                                    if (saved == 0 && response.has("title")) add(response.optString("title"))
                                    if (actionKind == "assign_family") {
                                        val due = runCatching {
                                            java.time.OffsetDateTime.parse(response.optString("scheduled_local_datetime"))
                                        }.getOrNull()
                                        due?.let {
                                            add(it.toLocalDate().format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(connection.locale)) +
                                                " · " + formatSpeakClockTime(it.toLocalTime().toString().take(5), connection.locale, connection.use24HourClock))
                                        }
                                    }
                                    for (position in 0 until saved) {
                                        val task = alarms?.optJSONObject(position) ?: continue
                                        val title = task.optString("title")
                                        val detail = when (signals[position]) {
                                            "inexact_fallback", "inexact_fallback_permission_missing" ->
                                                "$title · " + strings.getString(R.string.alarm_inexact)
                                            "schedule_pending" ->
                                                "$title · " + strings.getString(R.string.alarm_failure)
                                            else -> title
                                        }
                                        add(if (task.has("linked_note")) "$detail · " + strings.getString(R.string.voice_receipt_linked) else detail)
                                    }
                                }
                                val extraNote = buildList {
                                    if (unresolved > 0) add(strings.getString(R.string.voice_receipt_more))
                                    if (failed > limitedCount) add(strings.getString(R.string.voice_receipt_failed))
                                }.joinToString("\n").ifBlank { null }
                                mutableReceipt.value = SpeakReceipt(
                                    badge = when {
                                        limitOnly -> strings.getString(R.string.speak_limit)
                                        actionKind == "assign_family" -> strings.getString(R.string.pm_family)
                                        actionKind == "cancel" -> strings.getString(R.string.speak_badge_cancelled)
                                        actionKind == "complete" -> strings.getString(R.string.voice_receipt_completed)
                                        actionKind == "update" -> strings.getString(R.string.voice_receipt_updated)
                                        actionKind == "shift" -> strings.getString(R.string.voice_receipt_moved, saved)
                                        else -> strings.getString(R.string.speak_badge_saved)
                                    },
                                    headline = headline,
                                    items = items,
                                    note = extraNote,
                                    isFamily = actionKind == "assign_family",
                                    committed = status == "committed",
                                )
                                mutableNotice.value = (listOf(headline) + items + listOfNotNull(extraNote)).joinToString("\n")
                            } else if (status == "awaiting_user") {
                                val question = call.optJSONObject("args")?.optString("question")?.take(300).orEmpty()
                                val headline = strings.getString(R.string.voice_receipt_review)
                                mutableReceipt.value = SpeakReceipt(strings.getString(R.string.speak_badge_review), headline, listOfNotNull(question.takeIf { it.isNotBlank() }))
                                mutableNotice.value = question.ifBlank { headline }
                            } else if (status == "schedule") {
                                val entries = response.getJSONArray("entries")
                                val rawDate = response.getString("date")
                                val formattedDate = runCatching {
                                    java.time.LocalDate.parse(rawDate).format(
                                        java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                                            .withLocale(connection.locale)
                                            .withDecimalStyle(java.time.format.DecimalStyle.of(connection.locale)),
                                    )
                                }.getOrElse { rawDate }
                                val headline = formattedDate + " · " +
                                    strings.getString(R.string.voice_receipt_upcoming, response.getInt("count"))
                                val items = buildList {
                                    for (i in 0 until entries.length()) {
                                        val item = entries.getJSONObject(i)
                                        val formattedTime = formatSpeakClockTime(
                                            item.getString("time"),
                                            connection.locale,
                                            connection.use24HourClock,
                                        )
                                        add("$formattedTime  ${item.getString("title")}")
                                    }
                                }
                                val extraNote = if (entries.length() < response.getInt("count")) strings.getString(R.string.voice_receipt_limit) else null
                                mutableReceipt.value = SpeakReceipt(
                                    badge = strings.getString(R.string.speak_badge_schedule),
                                    headline = headline,
                                    items = items,
                                    note = extraNote,
                                )
                                mutableNotice.value = (listOf(headline) + items + listOfNotNull(extraNote)).joinToString("\n")
                            } else if (status == "declined") {
                                val text = strings.getString(R.string.voice_receipt_declined)
                                mutableReceipt.value = SpeakReceipt(badge = strings.getString(R.string.speak_badge_cancelled), headline = text, items = emptyList())
                                mutableNotice.value = text
                            } else if (status in setOf("needs_review", "rejected", "busy")) {
                                val text = strings.getString(R.string.voice_receipt_review)
                                mutableReceipt.value = SpeakReceipt(badge = strings.getString(R.string.speak_badge_review), headline = text, items = emptyList())
                                mutableNotice.value = text
                            }
                            // Keep the local display list out of the Live response and leave the cached receipt intact.
                            val reply = if (limitedCount == 0) response else JSONObject(response.toString()).apply {
                                remove("guest_unsaved_items")
                            }
                            responses.put(JSONObject().put("id", id).put("name", name).put("response", reply))
                        }
                        if (responses.length() == 0 ||
                            !webSocket.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses)).toString())
                        ) throw IOException("Speak tool reply unavailable")
                        if (committedMutation && !awaitingClarification && mutableShift.value == null) {
                            // Deliver the verified result to Gemini before closing after its confirmation turn.
                            receiptCloseStarted.set(SystemClock.elapsedRealtime())
                        } else if (awaitingClarification || mutableShift.value != null) {
                            receiptCloseStarted.set(-1L)
                        }
                        silence.reply(SystemClock.elapsedRealtime())
                        audioAllowed.set(safeResponse && responses.length() == calls.length())
                    } finally {
                        toolsInFlight.decrementAndGet()
                    }
                }
            }
            try {
                for (message in incoming) {
                    val issue = connection.contextIssue()
                    if (issue == "clock_changed") {
                        if (hasCommittedMutation.get()) {
                            endedCleanly.set(true)
                        } else {
                            throw ClockChanged()
                        }
                    } else if (issue != null) {
                        throw IOException("Speak context changed")
                    }
                    val event = JSONObject(message)
                    if (event.has("goAway") || event.has("error")) {
                        speakDiagnostic("provider_stream_ended")
                        throw IOException("Speak connection ended")
                    }
                    val content = event.optJSONObject("serverContent")
                    if (!content?.optJSONObject("inputTranscription")?.optString("text").isNullOrBlank()) {
                        sessionHadActivity.set(true)
                        silence.transcript(SystemClock.elapsedRealtime())
                    }
                    if (content?.has("modelTurn") == true) silence.reply(SystemClock.elapsedRealtime())
                    if (content?.optBoolean("interrupted") == true) {
                        playbackEpoch.incrementAndGet()
                        while (true) (playback.tryReceive().getOrNull() ?: break).pcm.fill(0)
                    }
                    val calls = event.optJSONObject("toolCall")?.optJSONArray("functionCalls")
                    if (calls != null) {
                        // A welcome is never authorization for a reminder action; reject safely without killing the socket.
                        if (silence.waitingForUser) {
                            val ignored = JSONArray()
                            for (index in 0 until calls.length().coerceAtMost(8)) {
                                val call = calls.optJSONObject(index) ?: continue
                                val id = (call.opt("id") as? String)?.takeIf { it.isNotBlank() && it.length <= 128 } ?: continue
                                val name = call.optString("name").takeIf { it.length in 1..64 } ?: continue
                                ignored.put(
                                    JSONObject().put("id", id).put("name", name)
                                        .put("response", JSONObject().put("status", "rejected").put("reason", "welcome_in_flight")),
                                )
                            }
                            if (ignored.length() > 0 &&
                                !webSocket.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", ignored)).toString())
                            ) throw IOException("Speak tool reply unavailable")
                        } else if (mutableState.value !in setOf(State.Buffering, State.Listening)) {
                            throw IOException("Unexpected Speak command")
                        } else {
                            sessionHadActivity.set(true)
                            if (!toolQueue.trySend(PendingToolBatch(calls)).isSuccess) {
                                val busyReplies = JSONArray()
                                for (index in 0 until calls.length().coerceAtMost(8)) {
                                    val call = calls.optJSONObject(index) ?: continue
                                    val id = (call.opt("id") as? String)?.takeIf { it.isNotBlank() && it.length <= 128 } ?: continue
                                    val name = call.optString("name").takeIf { it.length in 1..64 } ?: continue
                                    busyReplies.put(
                                        JSONObject().put("id", id).put("name", name)
                                            .put("response", JSONObject().put("status", "busy")),
                                    )
                                }
                                if (busyReplies.length() > 0) {
                                    webSocket.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", busyReplies)).toString())
                                }
                            }
                        }
                    }
                    if (audioAllowed.get() && toolsInFlight.get() == 0 && content?.optBoolean("interrupted") != true) {
                        val parts = content?.optJSONObject("modelTurn")?.optJSONArray("parts")
                        for (index in 0 until (parts?.length() ?: 0)) {
                            val data = parts?.optJSONObject(index)?.optJSONObject("inlineData") ?: continue
                            val mime = data.optString("mimeType")
                            val encoded = data.optString("data")
                            val normalizedMime = mime.lowercase(Locale.ROOT).replace(" ", "")
                            if (!normalizedMime.startsWith("audio/pcm;") || !normalizedMime.contains("rate=24000") ||
                                encoded.length !in 1..98_304
                            ) continue
                            // Malformed audio must not crash or erase already committed task receipts.
                            val bytes = try {
                                Base64.decode(encoded, Base64.DEFAULT)
                            } catch (_: IllegalArgumentException) {
                                continue
                            }
                            if (bytes.size % 2 != 0 || !playback.trySend(PlaybackPacket(bytes, playbackEpoch.get())).isSuccess) bytes.fill(0)
                        }
                    }
                    if (content?.optBoolean("turnComplete") == true) {
                        if (toolsInFlight.get() == 0) audioAllowed.set(true)
                        silence.turnComplete(SystemClock.elapsedRealtime())
                        val receiptTurnFinished = receiptCloseStarted.get() >= 0L &&
                            toolsInFlight.get() == 0 && mutableShift.value == null
                        if (closingAfterTurn.get() || endedCleanly.get() || receiptTurnFinished) {
                            endedCleanly.set(true)
                            break
                        }
                    }
                }
                if (endedCleanly.get()) {
                    // Let queued goodbye speech finish instead of clipping it immediately.
                    playback.close()
                    withTimeoutOrNull(750L) { player.join() }
                }
                if (!endedCleanly.get()) throw IOException("Speak connection ended")
            } finally {
                consentWatcher.cancel()
                toolQueue.close()
                focusWatcher.cancel()
                inactivityWatcher.cancel()
                sending.cancel()
                toolWorker.cancel()
                player.cancel()
                consentWatcher.cancelAndJoin()
                focusWatcher.cancelAndJoin()
                inactivityWatcher.cancelAndJoin()
                sending.cancelAndJoin()
                toolWorker.cancelAndJoin()
                player.cancelAndJoin()
            }
        } finally {
            connection.close()
            capture.cancel()
            mic.cancel()
            playback.cancel()
            capture.cancelAndJoin()
        }
    }

    private fun connect(token: LiveTokenClient.Token, events: Channel<String>): WebSocket {
        val request = Request.Builder().url(ENDPOINT).header("Authorization", "Token ${token.value}").build()
        return transport
            .newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    speakDiagnostic("socket_open", response.code)
                    try {
                        if (!webSocket.send(JSONObject().put("setup", token.setup).toString())) events.close()
                    } catch (failure: Exception) {
                        AppLog.w(TAG, "socketSetup", failure)
                        events.close()
                        webSocket.cancel()
                    }
                }
                override fun onMessage(webSocket: WebSocket, text: String) = receive(webSocket, text)
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (bytes.size > 262_144) webSocket.cancel() else receive(webSocket, bytes.utf8())
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    events.close()
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    speakDiagnostic("socket_closing", code)
                    webSocket.close(1000, null)
                    events.close()
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    speakDiagnostic("socket_failed", response?.code)
                    AppLog.w(TAG, "socket", t)
                    events.close()
                }
                private fun receive(socket: WebSocket, text: String) {
                    if (text.length > 262_144 || !events.trySend(text).isSuccess) socket.cancel()
                }
            })
    }

    @SuppressLint("MissingPermission")
    private suspend fun record(frames: Channel<ShortArray>, silence: SpeakSilence): Unit = coroutineScope {
        val min = AudioRecord.getMinBufferSize(INPUT_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) {
            speakDiagnostic("microphone_buffer_invalid", min)
            throw MicUnavailable()
        }
        val recorder = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, INPUT_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 1_920))
        } catch (failure: Exception) {
            AppLog.w(TAG, "createMicrophone", failure)
            throw MicUnavailable()
        }
        var aec: AcousticEchoCanceler? = null
        val readBuf = ShortArray(SpeakTransportBudget.FRAME_SAMPLES)
        val frame = ShortArray(SpeakTransportBudget.FRAME_SAMPLES)
        var filled = 0
        val audio = app.getSystemService(AudioManager::class.java)
        fun callActive(): Boolean = audio?.mode in setOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION)
        try {
            if (callActive()) {
                speakDiagnostic("microphone_busy")
                throw MicUnavailable()
            }
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                speakDiagnostic("microphone_not_initialized")
                throw MicUnavailable()
            }
            // OEM echo cancellation is optional. Do not deny a valid microphone
            // merely because an optional hardware effect is unsupported.
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(recorder.audioSessionId)
                    aec?.setEnabled(true)
                }
            } catch (failure: Exception) {
                AppLog.w(TAG, "echoCancellation", failure)
            }
            ensureActive()
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicUnavailable()
            speakDiagnostic("microphone_started")
            while (true) {
                ensureActive()
                val remaining = frame.size - filled
                val count = recorder.read(readBuf, 0, remaining, AudioRecord.READ_BLOCKING)
                ensureActive()
                if (callActive() || (Build.VERSION.SDK_INT >= 29 &&
                    recorder.activeRecordingConfiguration?.isClientSilenced == true)
                ) throw AudioInterrupted()
                if (count <= 0) {
                    speakDiagnostic("microphone_read_failed", count)
                    throw MicUnavailable()
                }
                readBuf.copyInto(frame, destinationOffset = filled, startIndex = 0, endIndex = count)
                filled += count
                if (filled < frame.size) continue
                filled = 0
                val peak = frame.maxOf { abs(it.toInt()) }
                // Suppress meter noise only. Quiet syllables still go to the server.
                mutableLevel.value = if (peak < 280) 0f else peak / 32_768f
                silence.frame(mutableLevel.value, SystemClock.elapsedRealtime())
                if (silence.hasSpeechOrTranscript) sessionHadActivity.set(true)
                mutableState.compareAndSet(State.Starting, State.Buffering)
                val chunk = frame.copyOf()
                if (!frames.trySend(chunk).isSuccess) {
                    chunk.fill(0)
                    ensureActive()
                    throw BufferFull()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            throw failure
        } catch (failure: Exception) {
            AppLog.w(TAG, "capture", failure)
            throw MicUnavailable()
        } finally {
            readBuf.fill(0)
            frame.fill(0)
            // Release failures must never mask the actual microphone/transport error.
            runCatching { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() }
            runCatching { aec?.release() }
            runCatching { recorder.release() }
        }
    }

    private suspend fun play(packets: Channel<PlaybackPacket>, epoch: AtomicInteger,
                             interrupted: () -> Unit): Unit = withContext(Dispatchers.IO) {
        val audio = app.getSystemService(AudioManager::class.java) ?: throw AudioInterrupted()
        // Use USAGE_MEDIA for speech output so Android skips narrowband telecom/VoIP DSP
        // that makes Gemini 24 kHz voices sound metallic or robotic.
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val buffer = AudioTrack.getMinBufferSize(OUTPUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (buffer <= 0) throw AudioInterrupted()
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(OUTPUT_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(buffer * 3, OUTPUT_RATE / 2))
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        // Buffer 80 ms before starting so cellular jitter cannot cause robotic micro-stutters.
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                val frames = OUTPUT_RATE * 80 / 1_000
                track.setStartThresholdInFrames(frames.coerceAtMost(track.bufferSizeInFrames).coerceAtLeast(1))
            } catch (failure: IllegalStateException) {
                AppLog.w(TAG, "playbackThreshold", failure)
            }
        }
        val focusHandler = Handler(Looper.getMainLooper())
        var activeFocus: AudioFocusRequest? = null
        var playbackEpoch = epoch.get()
        fun park(drain: Boolean = false) {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                if (drain) {
                    track.stop()
                } else {
                    track.pause()
                    track.flush()
                }
            }
            activeFocus?.let { audio.abandonAudioFocusRequest(it) }
            activeFocus = null
        }
        try {
            while (true) {
                ensureActive()
                val currentEpoch = epoch.get()
                if (playbackEpoch != currentEpoch) {
                    park(drain = false)
                    playbackEpoch = currentEpoch
                }
                val received = if (activeFocus == null) packets.receiveCatching()
                    else withTimeoutOrNull(PLAYBACK_SILENCE_PARK_MS.toLong()) { packets.receiveCatching() }
                val packet = received?.getOrNull()
                if (packet == null) {
                    if (received?.isClosed == true) {
                        if (activeFocus != null) {
                            delay(350L)
                            park(drain = true)
                        }
                        break
                    }
                    park(drain = true)
                    continue
                }
                try {
                    if (packet.epoch != playbackEpoch || playbackEpoch != epoch.get()) continue
                    if (activeFocus == null) {
                        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                            .setAudioAttributes(attributes)
                            .setOnAudioFocusChangeListener({ change ->
                                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                                ) {
                                    epoch.incrementAndGet()
                                    interrupted()
                                }
                            }, focusHandler)
                            .build()
                        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) throw AudioInterrupted()
                        activeFocus = focus
                        track.play()
                    }
                    var offset = 0
                    var zeroWriteMs = 0
                    while (offset < packet.pcm.size && playbackEpoch == epoch.get()) {
                        ensureActive()
                        val written = track.write(packet.pcm, offset, packet.pcm.size - offset, AudioTrack.WRITE_NON_BLOCKING)
                        if (written < 0) throw AudioInterrupted()
                        if (written == 0) {
                            zeroWriteMs += 10
                            if (zeroWriteMs >= 2_000) throw AudioInterrupted()
                            delay(10L)
                        } else {
                            zeroWriteMs = 0
                            offset += written
                        }
                    }
                } finally {
                    packet.pcm.fill(0)
                }
            }
        } finally {
            runCatching { park(drain = false) }
            runCatching { track.release() }
        }
    }

    private fun audioFrame(samples: ShortArray): String {
        val frame = ByteArray(samples.size * 2)
        samples.forEachIndexed { index, sample ->
            frame[index * 2] = sample.toByte()
            frame[index * 2 + 1] = (sample.toInt() shr 8).toByte()
        }
        return try {
            // Unwrapped base64 contains no JSON escapes. Avoid three JSON objects per frame.
            val data = Base64.encodeToString(frame, Base64.NO_WRAP)
            """{"realtimeInput":{"audio":{"mimeType":"audio/pcm;rate=$INPUT_RATE","data":"$data"}}}"""
        } finally {
            frame.fill(0)
        }
    }

    private companion object {
        const val TAG = "PingMeeSpeak"
        const val OUTPUT_RATE = 24_000
        const val PLAYBACK_SILENCE_PARK_MS = 1_200
        const val ENDPOINT =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained"
    }

    // Release-safe diagnostics for physical-device troubleshooting. Only fixed
    // operation labels and numeric protocol status codes; never log audio,
    // token values, IDs, provider payloads, exception messages or transcript text.
    private fun speakDiagnostic(stage: String, code: Int? = null) {
        runCatching { android.util.Log.i(TAG, if (code == null) stage else "$stage ($code)") }
    }
}
