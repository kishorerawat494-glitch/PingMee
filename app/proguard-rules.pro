# WebSocket client and org.json call sites use direct references.
# SLF4J is bundled as its API only (no reflectively loaded logging provider).
# Android components (Activities, Services, Receivers) are kept automatically by AGP.

# Hide internal package structure by flattening obfuscated classes
-repackageclasses 'o'
-allowaccessmodification

# Strip debug/verbose/info logs from Release APK (keeps Log.e / Log.w)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
