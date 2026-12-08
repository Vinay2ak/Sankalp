# SQLCipher: JNI-bound classes must survive R8.
-keep class net.zetetic.database.** { *; }

# Privacy: release builds strip VERBOSE/DEBUG/INFO logging entirely, so nothing about
# notifications, tasks or the contract can reach logcat from a shipped APK. WARN/ERROR remain
# for crash diagnosis and are written to carry no user content.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
