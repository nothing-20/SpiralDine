# SpiralDine Waiter — Production ProGuard / R8 Rules

# Keep Activities, Application entry points and Device Admin
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.admin.DeviceAdminReceiver
-keep class com.spiraldine.waiter.receiver.** { *; }

# Domain, Data Transfer Models & Repositories
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod
-keep class com.spiraldine.waiter.data.model.** { *; }
-keepclassmembers class com.spiraldine.waiter.data.model.** { *; }
-keep class com.spiraldine.waiter.data.session.** { *; }
-keepclassmembers class com.spiraldine.waiter.data.session.** { *; }
-keep class com.spiraldine.waiter.data.tenant.** { *; }
-keep class com.spiraldine.waiter.data.auth.** { *; }
-keep class com.spiraldine.waiter.data.config.** { *; }
-keep class com.spiraldine.waiter.data.api.** { *; }
-keep class com.spiraldine.waiter.data.datasource.** { *; }
-keep class com.spiraldine.waiter.data.repository.** { *; }
-keep class com.spiraldine.waiter.audio.** { *; }
-keep class com.spiraldine.waiter.util.** { *; }
-keep class com.spiraldine.waiter.ui.** { *; }

# Room Database, Entities, TypeConverters & DAOs
-dontwarn androidx.room.**
-keep class androidx.room.** { *; }
-keep class com.spiraldine.waiter.data.local.** { *; }
-keepclassmembers class com.spiraldine.waiter.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Entity class * { *; }

# Kotlin Coroutines and Reflection
-dontwarn kotlinx.coroutines.**
-keep class kotlinx.coroutines.** { *; }

# Kotlin Serialization & JSON
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keepattributes *Annotation*,Signature
-dontwarn kotlinx.serialization.**
-keep class kotlinx.serialization.** { *; }
-dontwarn org.json.**
-keep class org.json.** { *; }

# Firebase Auth and Firestore
-dontwarn com.google.firebase.**
-keep class com.google.firebase.** { *; }
-keepattributes SourceFile,LineNumberTable

# Jetpack Compose & Material 3
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**
-keep class androidx.lifecycle.** { *; }

# Coil Image Loader
-dontwarn coil.**
-keep class coil.** { *; }
