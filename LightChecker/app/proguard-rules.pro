# LightChecker ProGuard Rules

# Keep line numbers for crash reports (Crashlytics)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Firebase & Glance ship their own consumer ProGuard rules inside AARs
-dontwarn com.google.firebase.**
-dontwarn dagger.hilt.**

# Room entities (data classes used by Room DAOs)
-keep class com.bowlof.lightchecker.data.local.db.*Entity { *; }

# WorkManager workers instantiated via HiltWorkerFactory
-keep class com.bowlof.lightchecker.work.SyncScheduleWorker { *; }
-keep class com.bowlof.lightchecker.work.PeriodicSyncWorker { *; }

# Glance widget receiver & entry point
-keep class com.bowlof.lightchecker.widget.OutageWidgetReceiver { *; }
-keep class com.bowlof.lightchecker.widget.OutageGlanceAppWidget { *; }

# Firestore DTOs
-keep class com.bowlof.lightchecker.data.remote.dto.** { *; }

# Keep enum values (LocationSource, SelectedScheduleDay)
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}