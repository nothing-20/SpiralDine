# SpiralDine Waiter — Production ProGuard / R8 Rules

# Keep Activities and Application entry points
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application

# Domain, Data Transfer Models & Repositories
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod
-keep class com.spiraldine.waiter.data.model.** { *; }
-keepclassmembers class com.spiraldine.waiter.data.model.** { *; }
-keep class com.spiraldine.waiter.data.session.** { *; }
-keepclassmembers class com.spiraldine.waiter.data.session.** { *; }
-keep class com.spiraldine.waiter.data.tenant.** { *; }
-keep class com.spiraldine.waiter.data.auth.** { *; }
-keep class com.spiraldine.waiter.data.config.** { *; }
-keep class com.spiraldine.waiter.ui.** { *; }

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
