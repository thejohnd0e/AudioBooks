# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# App POJOs, Room Entities, Models & Presenters (prevents Gson/Room stripping)
-keep class link.intertop.audiobooks.pojo.** { *; }
-keep class link.intertop.audiobooks.room.** { *; }
-keep class link.intertop.audiobooks.model.** { *; }
-keep class link.intertop.audiobooks.presenter.** { *; }
-keep class link.intertop.audiobooks.interface_pacatge.** { *; }
# the last search, read back with Gson
-keep class link.intertop.audiobooks.search.SearchSnapshot { *; }
-keep class link.intertop.audiobooks.search.SearchSnapshot$* { *; }
# the cloud sync file, written and read with Gson; its screen, made by name from preferences.xml
-keep class link.intertop.audiobooks.sync.Snapshot { *; }
-keep class link.intertop.audiobooks.sync.Snapshot$* { *; }
-keep class link.intertop.audiobooks.sync.SyncSettingsFragment { public <init>(); }

# Media3 & ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Room Database
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.**

# Gson serialization
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * implements java.io.Serializable { *; }

# Moxy MVP
-keep class com.arellomobile.mvp.** { *; }
-keep class tech.schoolhelper.moxy.** { *; }

# JSoup
-keep class org.jsoup.** { *; }

# Glide (if AppGlideModule is ever added)
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule
-keep class com.bumptech.glide.GeneratedAppGlideModuleImpl { *; }

# Release builds drop debug/verbose logging (search queries, URLs).
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
}

# SMBJ: Kerberos and the expression filters are for desktop Java; its event bus finds @Handler methods by reflection
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
-dontwarn org.slf4j.impl.**
-keep class net.engio.mbassy.** { *; }
-keepclassmembers class com.hierynomus.** { @net.engio.mbassy.listener.Handler *; }

# An error report (util.ReportDraft) names the class and method that failed: the same in every version, so that equal
# errors are one row on the site. Unused code still goes.
-keepnames class link.intertop.audiobooks.** { *; }
