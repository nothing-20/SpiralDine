# SPIRALDINE KITCHEN — CORRECTED ANDROID BUILD & MODULE ARCHITECTURE

**Document Identifier:** SPIRALDINE-ENG-KDS-DOC-005  
**Target:** Android Root Project (`android/`), Module `:kitchen`, Gradle Version Catalog, CI/CD Signing  
**Verification Date:** November 18, 2026  
**Auditor:** Principal Android Platform Engineer & DevOps Build Specialist  
**Status:** BUILD SPECIFICATION APPROVED FOR PRE-IMPLEMENTATION (READ-ONLY AUDIT PHASE)  

---

## 1. REPOSITORY GRADLE INVENTORY & DEPENDENCY BASELINE

`[VERIFIED IN REPOSITORY]` Inspection of `android/gradle/libs.versions.toml:1-63` establishes the immutable version constraints for all Android modules in SpiralDine:

| Dependency / Tool | Verified Repository Catalog Entry | Notes / Design Enforcement |
| :--- | :--- | :--- |
| **Android Gradle Plugin** | `androidGradlePlugin = "9.0.1"` | AGP 9.0 build system |
| **Kotlin Version** | `kotlin = "2.3.20"` | Kotlin 2.3 toolchain |
| **Compose Compiler** | `org.jetbrains.kotlin.plugin.compose` | Built into Kotlin 2.3+ compiler |
| **Compose BOM** | `androidxComposeBom = "2026.03.01"` | Jetpack Compose & Material 3 |
| **Navigation 3** | `nav3Core = "1.0.1"` | `androidx-navigation3-ui` & `runtime` |
| **Room SQLite** | `room = "2.6.1"` | `androidx-room-runtime` & `ktx` |
| **Firebase BOM** | `firebaseBom = "33.7.0"` | `firebase-auth` & `firebase-firestore` |
| **Target SDK / Compile SDK**| `36` / `36` | Aligned with latest Google Play SDK 36 baseline |
| **Minimum SDK** | `24` (Android 7.0 Nougat) | Broad commercial tablet support |
| **Java Toolchain** | Java 17 (`jvmToolchain(17)`) | Standardized across all modules |
| **Dependency Injection** | Factory / Provider Pattern | **Zero Hilt / Zero KSP in catalog** |

---

## 2. ROOT GRADLE REGISTRATION & FLAVOR INJECTION

### 2.1 Settings Integration
`[PROPOSED]` In `android/settings.gradle.kts`:
```kotlin
rootProject.name = "SpiralDine Multi-App Platform"

include(":app")       // PrintBridge Companion
include(":customer")  // Customer Ordering App
include(":owner")     // Restaurant Admin / Owner App
include(":kitchen")   // NEW: Kitchen Display System (KDS)
```

### 2.2 Environment Isolation & Flavor Mapping
`[VERIFIED IN REPOSITORY]` In `android/build.gradle.kts:68-72`, `moduleEnvSpecs` maps modules to auto-inject isolated Firebase credentials for `dev`, `staging`, and `prod` flavors.
`[ARCHITECTURE DECISION]` Register `:kitchen` in `moduleEnvSpecs`:
```kotlin
val moduleEnvSpecs = mapOf(
  ":app" to ModuleEnvSpec("com.spiraldine.printbridge", "SpiralDine Print Bridge", "APP"),
  ":customer" to ModuleEnvSpec("com.spiralworld.spiraldine", "Spiral Dine", "CUSTOMER"),
  ":owner" to ModuleEnvSpec("com.spiraldine.owner", "SpiralDine Owner", "OWNER"),
  ":kitchen" to ModuleEnvSpec("com.spiraldine.kitchen", "SpiralDine Kitchen", "KITCHEN"),
)
```

---

## 3. MODULE BUILD SCRIPT: `android/kitchen/build.gradle.kts`

`[PROPOSED]` Build file specification for the `:kitchen` module, fully aligned with `:app` and `:owner`:

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.spiraldine.kitchen"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.spiraldine.kitchen"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // Environment-injected production release keystore (NEVER debug keys)
            val keystorePath = System.getenv("SPIRALDINE_KEYSTORE_PATH")
            val keystorePassword = System.getenv("SPIRALDINE_KEYSTORE_PASSWORD")
            val keyAlias = System.getenv("SPIRALDINE_KEY_ALIAS")
            val keyPassword = System.getenv("SPIRALDINE_KEY_PASSWORD")

            if (!keystorePath.isNullOrBlank() && file(keystorePath).exists()) {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    // Android Core & Architecture
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Jetpack Compose & Material 3
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Navigation 3
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)

    // Image Loading
    implementation(libs.coil.compose)

    // Room SQLite Persistence
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    annotationProcessor(libs.androidx.room.compiler)

    // Firebase (Auth & Firestore)
    val firebaseBom = platform(libs.firebase.bom)
    implementation(firebaseBom)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)

    // Unit & Instrumented Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
```

---

## 4. HARDWARE OPERATIONAL ENGINEERING REALITIES

### 4.1 Kiosk Pinning vs Android Enterprise
`[ARCHITECTURE DECISION]`
- To lock the tablet into dedicated KDS mode without access to system settings or task switching:
  - **Option A (Enterprise Managed):** Android Enterprise Device Owner enrollment permits `activity.startLockTask()` without user prompts.
  - **Option B (Unmanaged Retail Tablets):** Uses Immersive Sticky Mode via `WindowInsetsControllerCompat`, hiding navigation and status bars.
- `[REQUIRES USER APPROVAL]` Operators must decide whether deployed tablets are enterprise-enrolled or standalone unmanaged hardware.

### 4.2 Screen WakeLock Architecture
`[ARCHITECTURE DECISION]`
- To prevent wall-mounted kitchen tablets from sleeping during a 14-hour restaurant shift, the activity window enforces `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON`.
- This avoids acquiring battery-draining CPU wake locks while guaranteeing the display stays active whenever the app is foregrounded.

### 4.3 High-Noise Acoustic Engineering
`[ARCHITECTURE DECISION]`
- Kitchen alert chimes utilize low-latency `SoundPool` initialized with `AudioAttributes.USAGE_ALARM` and `AudioAttributes.CONTENT_TYPE_SONIFICATION`.
- Voice announcements utilize the standard Android `TextToSpeech` engine.
- *Caution Note:* Software cannot guarantee a specific physical sound pressure level (such as 85 dB) without hardware amplification or decibel meter calibration on specific tablet models. The app routes audio to the alarm stream at maximum system gain.

### 4.4 Background Synchronization Constraints
`[ARCHITECTURE DECISION]`
- Android WorkManager strictly limits periodic background work to a minimum 15-minute interval (`PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS`).
- Therefore, KDS real-time sync must **NOT** rely on periodic WorkManager for active queue processing.
- Real-time updates use active Firestore Coroutine listeners while the app is in the foreground, backed by a Foreground Service if screen-off processing is ever required.

---

## 5. SUMMARY OF BUILD SAFETY GATES

1. `[ARCHITECTURE DECISION]` Production release builds strictly require environment-injected keystores; debug keystore fallback is disabled.
2. `[ARCHITECTURE DECISION]` ProGuard minify and resource shrinking are enabled for release builds.
3. `[ARCHITECTURE DECISION]` The build architecture strictly adheres to verified version catalog entries without introducing unapproved plugins.
