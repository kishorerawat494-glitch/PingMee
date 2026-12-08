# Java-WebSocket & slf4j
-keep class org.java_websocket.** { *; }
-dontwarn org.java_websocket.**
-keep class org.slf4j.** { *; }
-dontwarn org.slf4j.**

# Firebase Messaging
-keep class com.google.firebase.messaging.** { *; }
-keep class com.pingmee.app.feature.family.push.FamilyMessagingService { *; }
-dontwarn com.google.firebase.messaging.**


# Hide internal package structure by flattening obfuscated classes
-repackageclasses 'o'
-allowaccessmodification

# Strip debug/verbose/info logs from Release APK (keeps Log.e / Log.w)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}