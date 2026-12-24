package com.pingmee.app.speak

internal fun shouldFinishSpeakAfterMutation(tool: String, status: String, saved: Int): Boolean =
    status == "committed" &&
        (tool in setOf("assign_family_reminder", "update_or_cancel_task", "shift_tasks") ||
            (tool == "create_tasks" && saved > 0))

/** Elapsed time only. Microphone observations include speech buffered before socket setup. */
internal class SpeakSilence {
    enum class Action { WAIT, WELCOME, STOP }

    @Volatile private var lastSpeech = -1L
    private var loudFrames = 0
    @Volatile private var lastReply = -1L
    @Volatile private var welcomed = false
    @Volatile private var welcomeInFlight = false

    // Recorder thread only. Ignore isolated clicks; never filter the audio sent to Gemini.
    fun frame(level: Float, now: Long) {
        // MIC capture may have a much lower peak than VOICE_COMMUNICATION.
        // Three consecutive frames still reject a single transient, while quiet
        // speech must prevent the automatic welcome from interrupting the user.
        loudFrames = if (level > 0.015f) loudFrames + 1 else 0
        if (loudFrames >= 3) lastSpeech = now
    }

    // Session thread. A transcript also counts for speakers below the local meter threshold.
    @Volatile private var lastTranscript = -1L
    fun transcript(now: Long) {
        lastTranscript = now
        welcomeInFlight = false
    }
    fun reply(now: Long) { lastReply = now }
    fun turnComplete(now: Long) {
        lastReply = now
        welcomeInFlight = false
    }
    val waitingForUser: Boolean get() = welcomeInFlight && lastSpeech < 0 && lastTranscript < 0
    val hasSpeechOrTranscript: Boolean get() = lastSpeech >= 0 || lastTranscript >= 0

    fun next(now: Long, connectedAt: Long): Action {
        val activity = maxOf(lastSpeech, lastTranscript, lastReply)
        if (now - maxOf(connectedAt, activity) >= 12_000L) return Action.STOP
        if (!welcomed && activity < 0 && now - connectedAt >= 2_000L) {
            welcomed = true
            welcomeInFlight = true
            return Action.WELCOME
        }
        return Action.WAIT
    }
}
