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
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.pingmee.app.R
import com.pingmee.app.data.ReminderRepository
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
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject

class GeminiLiveSession(
    context: Context,
    private val http: OkHttpClient,
    private val tokens: LiveTokenClient,
    private val repository: ReminderRepository,
    private val auth: com.pingmee.app.data.AuthManager,
    private val rpc: com.pingmee.app.data.SupabaseRpc,
) {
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
        ServiceDisabled,
    }
    data class SpeakReceipt(
        val badge: String,
        val headline: String,
        val items: List<String>,
        val note: String? = null,
        val isFamily: Boolean = false,
    )
    private class BufferFull : IOException()
    private class MicUnavailable : IOException()
    private class GuestSignInUnavailable : IOException()
    private class PlaybackPacket(val pcm: ByteArray, val epoch: Int)

    private val app = context.applicationContext
    private val mutableState = MutableStateFlow(State.Idle)
    val state = mutableState.asStateFlow()
    private val mutableLevel = MutableStateFlow(0f)
    val level = mutableLevel.asStateFlow()
    private val mutableNotice = MutableStateFlow<String?>(null)
    val notice = mutableNotice.asStateFlow()
    private val mutableReceipt = MutableStateFlow<SpeakReceipt?>(null)
    val receipt = mutableReceipt.asStateFlow()
    class ShiftConfirmation(val preview: String) {
        internal val answer = CompletableDeferred<Boolean>()
        fun respond(accept: Boolean) { answer.complete(accept) }
    }
    private val mutableShift = MutableStateFlow<ShiftConfirmation?>(null)
    val shift = mutableShift.asStateFlow()

    // Ownership transfers on Main, so setup cannot race a tap or start a second socket.
    private var pending: Connection? = null
    private var active: Job? = null

    private inner class Connection(
        scope: CoroutineScope,
        val owner: String,
        val locale: Locale,
        currentIdentity: suspend () -> LiveTokenClient.Identity?,
    ) {
        val zone: ZoneId = ZoneId.systemDefault()
        val use24HourClock: Boolean = android.text.format.DateFormat.is24HourFormat(app)
        private val started = SystemClock.elapsedRealtime()
        private val clock = ZonedDateTime.now(zone)
        private var identity: LiveTokenClient.Identity? = null
        val incoming = Channel<String>(24)
        var socket: WebSocket? = null
            private set

        fun validContext(): Boolean {
            if (zone != ZoneId.systemDefault() || identity?.isCurrent?.invoke() == false) return false
            val now = ZonedDateTime.now(zone)
            val elapsed = SystemClock.elapsedRealtime() - started
            val drift = now.toInstant().toEpochMilli() - clock.toInstant().toEpochMilli() - elapsed
            return now.toLocalDate() == clock.toLocalDate() && now.offset == clock.offset && abs(drift) < 30_000
        }

        fun reusable(): Boolean {
            if (SystemClock.elapsedRealtime() - started >= 40_000L || !validContext()) return false
            if (use24HourClock != android.text.format.DateFormat.is24HourFormat(app)) return false
            if (!ready.isCompleted) return true
            // Never accept pre-tap tool calls or reuse an already closed socket.
            val event = incoming.tryReceive()
            return socket != null && !event.isClosed && !event.isSuccess
        }

        var failureState: State? = null
            private set

        val ready = scope.async {
            try {
                val user = currentIdentity()?.takeIf { it.owner == owner } ?: return@async null
                identity = user
                if (repository.activeOwner.first() != owner || !validContext()) return@async null
                val token = tokens.take(user, zone, locale, use24HourClock)
                ensureActive()
                if (!validContext()) return@async null
                socket = connect(token, incoming)
                val setup = withTimeoutOrNull(12_000L) { incoming.receive() }
                if (setup != null && JSONObject(setup).has("setupComplete") && validContext()) user else null
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                runCatching { Log.w(TAG, "Speak connection setup failed: ${failure::class.java.simpleName}: ${failure.message}") }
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

    suspend fun standby(
        owner: String,
        languageTag: String,
        currentIdentity: suspend () -> LiveTokenClient.Identity?,
    ) = withContext(Dispatchers.Main.immediate) {
        if (active != null || pending != null) return@withContext
        val connection = Connection(this, owner, Locale.forLanguageTag(languageTag), currentIdentity)
        pending = connection
        try {
            if (connection.ready.await() != null) {
                while (pending === connection && connection.reusable()) delay(500L)
            }
        } finally {
            if (pending === connection) {
                pending = null
                connection.close()
            }
        }
    }

    suspend fun stop() = withContext(Dispatchers.Main.immediate) {
        pending?.close()
        pending = null
        active?.cancel()
        mutableNotice.value = null
        mutableReceipt.value = null
    }

    fun clearNotice() {
        mutableNotice.value = null
        mutableReceipt.value = null
    }

    suspend fun listen(
        owner: String,
        languageTag: String,
        currentIdentity: suspend () -> LiveTokenClient.Identity?,
    ) = withContext(Dispatchers.Main.immediate) {
        if (active != null) return@withContext
        active = coroutineContext.job
        mutableState.value = State.Starting
        mutableNotice.value = null
        mutableReceipt.value = null
        try {
            if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                throw MicUnavailable()
            }
            stream(owner, Locale.forLanguageTag(languageTag), currentIdentity)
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
            mutableState.value = State.BufferFull
        } catch (_: MicUnavailable) {
            mutableState.value = State.MicUnavailable
        } catch (failure: Exception) {
            runCatching { Log.w(TAG, "Speak session failed: ${failure::class.java.simpleName}: ${failure.message}") }
            mutableState.value = State.ManualOnly
        } finally {
            active = null
            mutableLevel.value = 0f
            if (mutableState.value in setOf(State.Starting, State.Listening, State.Buffering)) mutableState.value = State.Idle
        }
    }

    private suspend fun stream(
        owner: String,
        locale: Locale,
        currentIdentity: suspend () -> LiveTokenClient.Identity?,
    ): Unit = coroutineScope {
        // 250 x 30 ms (~7.5 s) of PCM. The opening is never evicted to make room for later words.
        val mic = Channel<ShortArray>(250, onUndeliveredElement = { it.fill(0) })
        val playback = Channel<PlaybackPacket>(32, onUndeliveredElement = { it.pcm.fill(0) })
        val playbackEpoch = AtomicInteger()
        val capture = launch(Dispatchers.IO) { record(mic) }
        val waiting = pending
        pending = null
        val connection = if (waiting != null && waiting.owner == owner && waiting.locale == locale && waiting.reusable()) {
            waiting
        } else {
            waiting?.close()
            Connection(this, owner, locale, currentIdentity)
        }
        try {
            val identity = connection.ready.await() ?: when (connection.failureState) {
                State.GuestSignInUnavailable -> throw GuestSignInUnavailable()
                State.SignInRequired -> throw LiveTokenClient.SignInRequired()
                State.TrialExpired -> throw LiveTokenClient.TrialExpired()
                State.QuotaReached -> throw LiveTokenClient.QuotaReached()
                State.ServiceDisabled -> throw LiveTokenClient.ServiceDisabled()
                else -> throw IOException("Speak setup unavailable")
            }
            if (!connection.validContext() || repository.activeOwner.first() != owner) throw IOException("Speak context changed")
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
            val player = launch(Dispatchers.IO) { play(playback, playbackEpoch) }
            val lastVoiceActivityAt = AtomicLong(SystemClock.elapsedRealtime())
            val lastTurnCompleteAt = AtomicLong(0L)
            val closingAfterTurn = AtomicBoolean(false)
            val endedCleanly = AtomicBoolean(false)
            val sending = launch(Dispatchers.IO) {
                var checkedAt = 0L
                for (frame in mic) {
                    try {
                        ensureActive()
                        if (mutableLevel.value > 0.04f) {
                            lastVoiceActivityAt.set(SystemClock.elapsedRealtime())
                        }
                        val now = SystemClock.elapsedRealtime()
                        if (now - checkedAt >= 1_000L) {
                            if (!connection.validContext()) throw IOException("Speak context changed")
                            checkedAt = now
                        }
                        if (!identity.isCurrent() || webSocket.queueSize() > 192_000L || !webSocket.send(audioFrame(frame))) {
                            throw IOException("Speak stream interrupted")
                        }
                        mutableState.compareAndSet(State.Buffering, State.Listening)
                    } finally {
                        frame.fill(0)
                    }
                }
            }
            val inactivityWatcher = launch(Dispatchers.Default) {
                while (true) {
                    delay(1_000L)
                    val turnDoneAt = lastTurnCompleteAt.get()
                    if (mutableState.value == State.Listening && mutableShift.value == null && turnDoneAt > 0L) {
                        val idleBase = maxOf(lastVoiceActivityAt.get(), turnDoneAt)
                        if (SystemClock.elapsedRealtime() - idleBase >= INACTIVITY_TIMEOUT_MS) {
                            endedCleanly.set(true)
                            connection.close()
                            break
                        }
                    }
                }
            }
            var audioAllowed = true
            try {
                for (message in incoming) {
                    if (!connection.validContext()) throw IOException("Speak context changed")
                    val event = JSONObject(message)
                    if (event.has("goAway") || event.has("error")) {
                        runCatching { Log.w(TAG, "Speak server ended session: goAway=${event.has("goAway")} error=${event.has("error")}") }
                        throw IOException("Speak connection ended")
                    }
                    val content = event.optJSONObject("serverContent")
                    if (content?.optBoolean("interrupted") == true) {
                        playbackEpoch.incrementAndGet()
                        while (true) (playback.tryReceive().getOrNull() ?: break).pcm.fill(0)
                    }
                    val calls = event.optJSONObject("toolCall")?.optJSONArray("functionCalls")
                    if (calls != null) {
                        if (mutableState.value !in setOf(State.Buffering, State.Listening)) throw IOException("Unexpected Speak command")
                        val responses = JSONArray()
                        var safeResponse = calls.length() in 1..8
                        for (index in 0 until calls.length().coerceAtMost(8)) {
                            val call = calls.optJSONObject(index) ?: continue
                            val id = call.optString("id").takeIf { it.length in 1..128 } ?: continue
                            val name = call.optString("name").takeIf { it.length in 1..64 } ?: continue
                            val response = tools.execute(name, id, call.optJSONObject("args") ?: JSONObject())
                            val status = response.optString("status")
                            if (name == "end_session" && status == "closing") {
                                closingAfterTurn.set(true)
                            }
                            safeResponse = safeResponse && (status == "committed" ||
                                name == "end_session" && status == "closing" ||
                                name == "ask_clarification" && status == "awaiting_user" ||
                                name == "get_upcoming_tasks" && status == "schedule" ||
                                name == "get_family_members" && status == "matches")
                            val saved = response.optJSONArray("tasks")?.length() ?: 0
                            val unresolved = response.optJSONArray("unresolved_items")?.length() ?: 0
                            val failed = response.optJSONArray("failed_items")?.length() ?: 0
                            if (status == "committed") {
                                val alarms = response.optJSONArray("tasks")
                                val signals = (0 until saved).map { alarms?.optJSONObject(it)?.optString("alarm_delivery") }
                                val actionKind = response.optString("action")
                                val headline = when (actionKind) {
                                    "cancel" -> strings.getString(R.string.voice_receipt_cancelled)
                                    "complete" -> strings.getString(R.string.voice_receipt_completed)
                                    "assign_family" -> strings.getString(R.string.voice_receipt_family)
                                    "update" -> strings.getString(R.string.voice_receipt_updated)
                                    "shift" -> strings.getString(R.string.voice_receipt_moved, saved)
                                    else -> strings.getString(R.string.voice_receipt_saved, saved)
                                }
                                val items = buildList {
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
                                    if (failed > 0) add(strings.getString(R.string.voice_receipt_failed))
                                }.joinToString(" · ").ifBlank { null }
                                mutableReceipt.value = SpeakReceipt(
                                    badge = if (actionKind == "assign_family") "Family" else "Saved",
                                    headline = headline,
                                    items = items,
                                    note = extraNote,
                                    isFamily = actionKind == "assign_family",
                                )
                                mutableNotice.value = (listOf(headline) + items + listOfNotNull(extraNote)).joinToString("\n")
                            } else if (status == "schedule") {
                                val entries = response.getJSONArray("entries")
                                val rawDate = response.getString("date")
                                val formattedDate = runCatching {
                                    java.time.LocalDate.parse(rawDate).format(
                                        java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                                            .withLocale(connection.locale),
                                    )
                                }.getOrElse { rawDate }
                                val headline = formattedDate + " · " +
                                    strings.getString(R.string.voice_receipt_upcoming, response.getInt("count"))
                                val items = buildList {
                                    for (i in 0 until entries.length()) {
                                        val item = entries.getJSONObject(i)
                                        add("${item.getString("time")}  ${item.getString("title")}")
                                    }
                                }
                                val extraNote = if (entries.length() < response.getInt("count")) strings.getString(R.string.voice_receipt_limit) else null
                                mutableReceipt.value = SpeakReceipt(
                                    badge = "Schedule",
                                    headline = headline,
                                    items = items,
                                    note = extraNote,
                                )
                                mutableNotice.value = (listOf(headline) + items + listOfNotNull(extraNote)).joinToString("\n")
                            } else if (status == "declined") {
                                val text = strings.getString(R.string.voice_receipt_declined)
                                mutableReceipt.value = SpeakReceipt(badge = "Cancelled", headline = text, items = emptyList())
                                mutableNotice.value = text
                            } else if (status in setOf("needs_review", "rejected", "busy")) {
                                val text = strings.getString(R.string.voice_receipt_review)
                                mutableReceipt.value = SpeakReceipt(badge = "Review", headline = text, items = emptyList())
                                mutableNotice.value = text
                            }
                            responses.put(JSONObject().put("id", id).put("name", name).put("response", response))
                        }
                        if (responses.length() == 0 ||
                            !webSocket.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses)).toString())
                        ) throw IOException("Speak tool reply unavailable")
                        audioAllowed = safeResponse && responses.length() == calls.length()
                    }
                    if (audioAllowed && content?.optBoolean("interrupted") != true) {
                        val parts = content?.optJSONObject("modelTurn")?.optJSONArray("parts")
                        for (index in 0 until (parts?.length() ?: 0)) {
                            val data = parts?.optJSONObject(index)?.optJSONObject("inlineData") ?: continue
                            val mime = data.optString("mimeType")
                            val encoded = data.optString("data")
                            val normalizedMime = mime.lowercase(Locale.ROOT).replace(" ", "")
                            if (!normalizedMime.startsWith("audio/pcm;") || !normalizedMime.contains("rate=24000") ||
                                encoded.length !in 1..98_304
                            ) continue
                            val bytes = Base64.decode(encoded, Base64.DEFAULT)
                            if (!playback.trySend(PlaybackPacket(bytes, playbackEpoch.get())).isSuccess) bytes.fill(0)
                        }
                    }
                    if (content?.optBoolean("turnComplete") == true) {
                        audioAllowed = true
                        lastTurnCompleteAt.set(SystemClock.elapsedRealtime())
                        if (closingAfterTurn.get()) {
                            endedCleanly.set(true)
                            delay(400L)
                            break
                        }
                    }
                }
                if (!endedCleanly.get()) throw IOException("Speak connection ended")
            } finally {
                inactivityWatcher.cancelAndJoin()
                sending.cancelAndJoin()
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
        return http.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
            .newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (!webSocket.send(JSONObject().put("setup", token.setup).toString())) events.close()
                }
                override fun onMessage(webSocket: WebSocket, text: String) = receive(webSocket, text)
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (bytes.size > 262_144) webSocket.cancel() else receive(webSocket, bytes.utf8())
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    runCatching { Log.w(TAG, "Speak WebSocket closed: code=$code") }
                    events.close()
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    runCatching { Log.w(TAG, "Speak WebSocket closing: code=$code") }
                    webSocket.close(1000, null)
                    events.close()
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    runCatching { Log.w(TAG, "Speak WebSocket failed: http=${response?.code} error=${t::class.java.simpleName}") }
                    events.close()
                }
                private fun receive(socket: WebSocket, text: String) {
                    if (text.length > 262_144 || !events.trySend(text).isSuccess) socket.cancel()
                }
            })
    }

    @SuppressLint("MissingPermission")
    private suspend fun record(frames: Channel<ShortArray>): Unit = coroutineScope {
        val min = AudioRecord.getMinBufferSize(INPUT_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) throw MicUnavailable()
        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, INPUT_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 1_920))
        var aec: AcousticEchoCanceler? = null
        val frame = ShortArray(480)
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) throw MicUnavailable()
            if (AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(recorder.audioSessionId)
                aec?.setEnabled(true)
            }
            ensureActive()
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicUnavailable()
            while (true) {
                ensureActive()
                val count = recorder.read(frame, 0, frame.size, AudioRecord.READ_BLOCKING)
                ensureActive()
                if (count <= 0) throw MicUnavailable()
                val peak = (0 until count).maxOf { abs(frame[it].toInt()) }
                // Suppress meter noise only. Quiet syllables still go to the server.
                mutableLevel.value = if (peak < 280) 0f else peak / 32_768f
                mutableState.compareAndSet(State.Starting, State.Buffering)
                val chunk = frame.copyOf(count)
                if (!frames.trySend(chunk).isSuccess) {
                    chunk.fill(0)
                    ensureActive()
                    throw BufferFull()
                }
            }
        } finally {
            frame.fill(0)
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) runCatching { recorder.stop() }
            try {
                aec?.release()
            } finally {
                recorder.release()
            }
        }
    }

    private suspend fun play(packets: Channel<PlaybackPacket>, epoch: AtomicInteger): Unit = withContext(Dispatchers.IO) {
        val audio = app.getSystemService(AudioManager::class.java) ?: return@withContext
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val buffer = AudioTrack.getMinBufferSize(OUTPUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (buffer <= 0) return@withContext
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(OUTPUT_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(buffer)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        var activeFocus: AudioFocusRequest? = null
        var playbackEpoch = epoch.get()
        var silenceMs = 0
        fun park() {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
            activeFocus?.let { audio.abandonAudioFocusRequest(it) }
            activeFocus = null
        }
        try {
            while (true) {
                ensureActive()
                val currentEpoch = epoch.get()
                if (playbackEpoch != currentEpoch) {
                    park()
                    playbackEpoch = currentEpoch
                }
                val packet = if (activeFocus == null) packets.receive() else withTimeoutOrNull(40L) { packets.receive() }
                if (packet == null) {
                    silenceMs += 40
                    if (silenceMs >= PLAYBACK_SILENCE_PARK_MS) park()
                    continue
                }
                silenceMs = 0
                try {
                    if (packet.epoch != playbackEpoch || playbackEpoch != epoch.get()) continue
                    if (activeFocus == null) {
                        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                            .setAudioAttributes(attributes)
                            .setOnAudioFocusChangeListener { if (it < 0) epoch.incrementAndGet() }
                            .build()
                        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) continue
                        activeFocus = focus
                        track.play()
                    }
                    var offset = 0
                    while (offset < packet.pcm.size && playbackEpoch == epoch.get()) {
                        ensureActive()
                        val written = track.write(packet.pcm, offset, packet.pcm.size - offset, AudioTrack.WRITE_NON_BLOCKING)
                        if (written < 0) break
                        if (written == 0) delay(10L) else offset += written
                    }
                } finally {
                    packet.pcm.fill(0)
                }
            }
        } finally {
            park()
            track.release()
        }
    }

    private fun audioFrame(samples: ShortArray): String {
        val frame = ByteArray(samples.size * 2)
        samples.forEachIndexed { index, sample ->
            frame[index * 2] = sample.toByte()
            frame[index * 2 + 1] = (sample.toInt() shr 8).toByte()
        }
        return try {
            val data = JSONObject().put("mimeType", "audio/pcm;rate=16000")
                .put("data", Base64.encodeToString(frame, Base64.NO_WRAP))
            JSONObject().put("realtimeInput", JSONObject().put("audio", data)).toString()
        } finally {
            frame.fill(0)
        }
    }

    private companion object {
        const val TAG = "PingMeeSpeak"
        const val INPUT_RATE = 16_000
        const val OUTPUT_RATE = 24_000
        const val PLAYBACK_SILENCE_PARK_MS = 1_200
        const val INACTIVITY_TIMEOUT_MS = 12_000L
        const val ENDPOINT =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained"
    }
}
