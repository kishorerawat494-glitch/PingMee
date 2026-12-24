package com.pingmee.app.speak

internal fun shouldFinishSpeakAfterMutation(tool: String, status: String, saved: Int): Boolean =
    status == "committed" &&
        (tool in setOf("assign_family_reminder", "update_or_cancel_task", "shift_tasks") ||
            (tool == "create_tasks" && saved > 0))

/** Elapsed time only. Microphone observations include speech buffered before socket setup. */
internal class SpeakSilence {
    enum class Action { WAIT, STOP }

    @Volatile private var lastSpeech = -1L
    private var loudFrames = 0
    @Volatile private var lastReply = -1L
    @Volatile private var lastTranscript = -1L

    // Recorder thread only. Ignore isolated clicks; never filter PCM sent to Gemini.
    // Provider transcription also counts for a speaker below the local meter threshold.
    fun frame(level: Float, now: Long) {
        loudFrames = if (level > 0.015f) loudFrames + 1 else 0
        if (loudFrames >= 3) lastSpeech = now
    }

    // Session thread; never inject a synthetic user turn while the microphone is live.
    fun transcript(now: Long) { lastTranscript = now }
    fun reply(now: Long) { lastReply = now }
    fun turnComplete(now: Long) { lastReply = now }
    val latestReply: Long get() = lastReply
    val hasSpeechOrTranscript: Boolean get() = lastSpeech >= 0 || lastTranscript >= 0

    // Evidence this explicitly opened session has received real user audio/activity.
    // Tool intent is still validated by the provider instructions and tool handler.
    fun allowsToolCall(finishing: Boolean): Boolean = hasSpeechOrTranscript && !finishing

    fun next(now: Long, connectedAt: Long): Action {
        // Unsolicited provider output must not keep an untouched microphone open.
        val activity = if (hasSpeechOrTranscript) maxOf(lastSpeech, lastTranscript, lastReply) else -1L
        return if (now - maxOf(connectedAt, activity) >= 12_000L) Action.STOP else Action.WAIT
    }
}

/** Time limits apply only as fallbacks: normal turnComplete closes immediately. */
internal object SpeakCompletionBudget {
    private const val REPLY_IDLE_MS = 6_000L
    private const val REPLY_HARD_MS = 15_000L
    const val PLAYBACK_DRAIN_MS = 12_000L
    const val AUDIO_TRACK_DRAIN_MS = 2_500L

    fun replyTimedOut(now: Long, started: Long, lastReply: Long): Boolean =
        started >= 0 && (now - started >= REPLY_HARD_MS ||
            now - maxOf(started, lastReply) >= REPLY_IDLE_MS)

    fun confirmationCanFinish(started: Long, audioObserved: Boolean, activeTools: Int, needsConfirmation: Boolean): Boolean =
        started >= 0 && audioObserved && activeTools == 0 && !needsConfirmation

    /** AudioTrack playbackHeadPosition is an unsigned 32-bit frame counter. */
    fun framesPlayed(startHead: Int, currentHead: Int): Long =
        (currentHead.toLong() - startHead.toLong()) and 0xffff_ffffL
}
