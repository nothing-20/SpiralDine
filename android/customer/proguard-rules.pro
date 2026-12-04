# SpiralDine Customer — Production ProGuard / R8 Rules

# Keep Activities and Application entry points
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application

# Domain, Data Transfer Models & Repositories
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod
-keep class com.spiralworld.spiraldine.data.model.** { *; }
-keepclassmembers class com.spiralworld.spiraldine.data.model.** { *; }
-keep class com.spiralworld.spiraldine.data.repository.** { *; }
-keep class com.spiralworld.spiraldine.ui.** { *; }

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

# Firebase Auth, Firestore & Messaging
-dontwarn com.google.gms.**
-dontwarn com.google.android.gms.**
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**
-keep class com.google.firebase.** { *; }
-keepattributes SourceFile,LineNumberTable

# Razorpay Checkout (if bundled)
-dontwarn com.razorpay.**
-keep class com.razorpay.** { *; }

# CameraX, ML Kit & ZXing
-dontwarn androidx.camera.**
-keep class androidx.camera.** { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.zxing.**
-keep class com.google.zxing.** { *; }

# Jetpack Compose & Material 3
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**
-keep class androidx.lifecycle.** { *; }

# Coil Image Loader
-dontwarn coil.**
-keep class coil.** { *; }
