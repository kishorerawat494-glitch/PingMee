package com.pingmee.app.feature.voice;

import java.util.List;

/** Java-native events, also observable from a Kotlin StateFlow adapter. */
public interface LiveVoiceState {
    enum Stage { CONNECTING, LISTENING, PLANNING, IDLE, INTERRUPTED, RECONNECTING, ENDED, ERROR }
    enum Error { SIGN_IN_REQUIRED, CONSENT_REQUIRED, MICROPHONE_PERMISSION, AUDIO_UNAVAILABLE, BUSY, STYLE_UNAVAILABLE, NETWORK, PROTOCOL, SERVICE_UNAVAILABLE }
    default void stage(Stage stage,String message) {}
    default void error(Error error) {}
    default void transcript(boolean input,String text) {}
    default void amplitude(float value) {}
    default void clarification(StructuredVoicePlan.Clarification question) {}
    default void reviewCreate(List<StructuredVoicePlan.Task> tasks,StructuredVoiceActions commands,java.util.function.BooleanSupplier active,Runnable released) {}
    default void reviewChange(StructuredVoiceActions.ChangePreview preview,StructuredVoiceActions commands,java.util.function.BooleanSupplier active,Runnable released) {}
    default void created(List<StructuredVoiceActions.Saved> tasks,StructuredVoiceActions commands) {}
}
