# SpiralDine Kitchen — Production ProGuard / R8 Rules

# Keep Activities and Application entry points
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application

# Room Database Entities, DAOs, OpenHelpers, and SQLite Migrations
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public void <init>();
    public abstract <methods>;
}
-keep class * extends androidx.room.RoomDatabase
-keep class * extends androidx.room.RoomOpenHelper
-keep class com.spiraldine.kitchen.data.local.** { *; }
-dontwarn androidx.room.paging.**

# Domain, Data Transfer Models & Repositories
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod
-keep class com.spiraldine.kitchen.data.model.** { *; }
-keepclassmembers class com.spiraldine.kitchen.data.model.** { *; }
-keep class com.spiraldine.kitchen.data.repository.** { *; }
-keepclassmembers class com.spiraldine.kitchen.data.repository.** { *; }
-keep class com.spiraldine.kitchen.data.tenant.** { *; }
-keep class com.spiraldine.kitchen.data.auth.** { *; }
-keep class com.spiraldine.kitchen.data.util.** { *; }
-keep class com.spiraldine.kitchen.audio.** { *; }
-keep class com.spiraldine.kitchen.ui.** { *; }

# Kotlin Coroutines and Reflection
-dontwarn kotlinx.coroutines.**
-keep class kotlinx.coroutines.** { *; }

# Firebase Auth and Firestore
-dontwarn com.google.firebase.**
-keep class com.google.firebase.** { *; }
-keepattributes SourceFile,LineNumberTable

# Jetpack Compose & Material 3
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**
-keep class androidx.lifecycle.** { *; }
