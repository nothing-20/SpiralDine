# SpiralDine PrintBridge — Production ProGuard / R8 Rules

# Room Database Entities and DAOs
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public void <init>();
    public abstract <methods>;
}
-keep class * extends androidx.room.RoomDatabase
-keep class com.spiraldine.printbridge.data.local.** { *; }
-dontwarn androidx.room.paging.**

# Domain Models and Json Serialization
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod
-keepclassmembers class com.spiraldine.printbridge.model.** { *; }

# Hardware Transports (Bluetooth / Sockets)
-keep class com.spiraldine.printbridge.transport.** { *; }

# Firebase Auth and Firestore
-dontwarn com.google.firebase.**
-keep class com.google.firebase.** { *; }
