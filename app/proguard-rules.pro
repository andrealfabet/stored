# REQ-8.4 / REQ-8.5: release builds must not log. R8 removes every android.util.Log call whose
# result is unused, in app code and in libraries alike.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static int println(...);
    public static boolean isLoggable(java.lang.String, int);
}
