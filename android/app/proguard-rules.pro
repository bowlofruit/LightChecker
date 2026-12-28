# LightChecker R8 / ProGuard Rules

# Keep line numbers for Crashlytics (mapped via mapping.txt, real .kt filenames hidden)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Flatten all obfuscated classes into a single package instead of preserving architecture folders
-repackageclasses 'o'
-allowaccessmodification

# Strip debug/info logs and their format strings from release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

-assumenosideeffects class timber.log.Timber {
    public static void v(...);
    public static void d(...);
    public static void i(...);
}

# Strip Kotlin parameter-name assertion strings ("scheduleRepository", "regionId", etc.)
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
}

# Firebase & Glance ship their own consumer ProGuard rules inside AARs
-dontwarn com.google.firebase.**
-dontwarn dagger.hilt.**

# HiltWorkerFactory looks up @HiltWorker classes by original FQCN string key;
# keep only class names/constructors so internal methods and fields still get obfuscated.
-keep,includedescriptorclasses class com.bowlof.lightchecker.work.SyncScheduleWorker {
    <init>(...);
}
-keep,includedescriptorclasses class com.bowlof.lightchecker.work.PeriodicSyncWorker {
    <init>(...);
}

# Glance ActionCallbackBroadcastReceiver instantiates ActionCallback via reflection (<init>());
# glance-appwidget's consumer rule only keeps the class name, not the no-arg constructor in R8 full mode.
-keep public class com.bowlof.lightchecker.widget.ToggleDayAction {
    public <init>();
}

# Keep enum values() / valueOf(String) for domain enums parsed from strings
-keepclassmembers enum com.bowlof.lightchecker.domain.model.* {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
