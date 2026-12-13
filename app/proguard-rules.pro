# The WebSocket client and org.json call sites use direct references. SLF4J is
# bundled as its API only (no reflectively loaded logging provider).
# The optional Firebase overlay registers both push services in its manifest,
# so AGP supplies the component keep rules. FamilyPushSettings also addresses
# FamilyTokenJob by its original fully-qualified ComponentName (base source set).
-keepnames class com.pingmee.app.feature.family.push.FamilyTokenJob

# Hide internal package structure by flattening obfuscated classes
-repackageclasses 'o'
-allowaccessmodification

# Strip debug/verbose/info logs from Release APK (keeps Log.e / Log.w)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}