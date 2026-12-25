# TotalCheck R8 / ProGuard configuration

# Keep Room Database, DAOs, and Entities
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }

# Keep Android Manifest entry points (Activity, Widget Providers, BroadcastReceivers, RemoteViewsService)
# Note: AGP also generates overlapping manifest keeps in aapt_rules.txt; retained here explicitly as defense-in-depth.
-keep class com.example.totalcheck.MainActivity { *; }
-keep class com.example.totalcheck.ui.main.SnoozeOverlayActivity { *; }
-keep class com.example.totalcheck.data.widget.TotalCheckWidgetReceiver { *; }
-keep class com.example.totalcheck.data.widget.TotalCheckCounterWidgetReceiver { *; }
-keep class com.example.totalcheck.data.widget.TotalCheckWidgetViewsService { *; }
-keep class com.example.totalcheck.data.reminder.ReminderBroadcastReceiver { *; }
-keep class com.example.totalcheck.data.reminder.ReminderBootReceiver { *; }
-keep class com.example.totalcheck.data.liveupdate.LiveNotificationActionReceiver { *; }

# Keep HyperIsland Kit models and JSON builders for Release R8 builds
-keep class io.github.d4viddf.hyperisland_kit.** { *; }

# Suppress benign Kotlin / Coroutines / Compose warnings during R8 analysis
-dontwarn kotlinx.coroutines.**
