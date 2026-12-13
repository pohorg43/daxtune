# Preserve libsu RootService entrypoint and reflection targets
-keep class com.daxtune.core.root.DaxRootService { *; }
-dontwarn com.topjohnwu.superuser.**

# Aggressive DEX size optimization (R8 full mode)
-repackageclasses ''
-allowaccessmodification

# Drop source-file names from DEX and remove Kotlin null-check metadata
-renamesourcefileattribute ""
-processkotlinnullchecks remove

# Strip debug/info logs and Kotlin parameter null-check string metadata in release
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
}
