# SpiralDine Owner — Production ProGuard / R8 Rules

# Keep Activities and Application entry points
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application

# Domain, Data Transfer Models & Repositories
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod
-keep class com.spiraldine.owner.data.model.** { *; }
-keepclassmembers class com.spiraldine.owner.data.model.** { *; }
-keep class com.spiraldine.owner.data.repository.** { *; }
-keep class com.spiraldine.owner.ui.** { *; }

# Kotlin Coroutines & Serialization
-dontwarn kotlinx.coroutines.**
-keep class kotlinx.coroutines.** { *; }
-keepattributes *Annotation*,Signature
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-dontwarn kotlinx.serialization.**
-keep class kotlinx.serialization.** { *; }
-dontwarn org.json.**
-keep class org.json.** { *; }

# Firebase Auth & Firestore
-dontwarn com.google.android.gms.**
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**
-keep class com.google.firebase.** { *; }
-keepattributes SourceFile,LineNumberTable

# ZXing & Coil
-dontwarn com.google.zxing.**
-keep class com.google.zxing.** { *; }
-dontwarn coil.**
-keep class coil.** { *; }

# Jetpack Compose & Material 3
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**
-keep class androidx.lifecycle.** { *; }
