# SPIRALDINE KITCHEN ANDROID — CORRECTED NATIVE ARCHITECTURE SPECIFICATION

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Target:** Kitchen Display System (KDS) Native Android Application (`:kitchen`)  
**Package Name:** `com.spiraldine.kitchen`  
**Compile SDK:** 36 | **Target SDK:** 36 (Android 16 / Google Play Submission Standard) | **Min SDK:** 24 (Android 7.0)  
**Architecture Pattern:** Clean Architecture + MVI/MVVM with Unidirectional Data Flow (UDF)  
**Primary UI Framework:** 100% Jetpack Compose with Material Design 3  

---

## SECTION 1: SYSTEM & BUILD SPECIFICATION

### 1.1. Module & Workspace Hierarchy
The Kitchen Display System is integrated as an independent, enterprise-grade module within the unified SpiralDine Android Gradle multi-project:

```
android/
├── settings.gradle.kts            <-- Includes :app (PrintBridge), :customer, :owner, :kitchen
├── build.gradle.kts               <-- Root build script & AGP plugin definitions
├── gradle/libs.versions.toml      <-- Centralized version catalog
├── app/                           <-- Existing PrintBridge Thermal Printing daemon
├── customer/                      <-- Existing Customer Ordering App
├── owner/                         <-- Existing Restaurant Owner / Admin Management App
└── kitchen/                       <-- NEW: Dedicated Kitchen Display System (KDS)
    ├── build.gradle.kts           <-- Module dependencies & configuration
    └── src/main/
        ├── AndroidManifest.xml    <-- Kiosk mode, WakeLock, Boot receiver
        └── java/com/spiraldine/kitchen/
            ├── di/                <-- Hilt Dependency Injection modules
            ├── data/              <-- Room DB, Firestore Repositories, DataStore
            ├── domain/            <-- Pure Kotlin Models, Use Cases, Interfaces
            ├── ui/                <-- Jetpack Compose Screens, Components, Theme
            └── service/           <-- Audio Alert Engine, Network Monitor
```

### 1.2. Root `settings.gradle.kts` Integration
```kotlin
rootProject.name = "SpiralDine Multi-App Platform"

include(":app")
include(":customer")
include(":owner")
include(":kitchen")
```

### 1.3. Module `kitchen/build.gradle.kts` Specification
```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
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

        testInstrumentationRunner = "com.spiraldine.kitchen.HiltTestRunner"
        vectorDrawables {
            useSupportLibrary = true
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
            signingConfig = signingConfigs.getByName("debug") // Configured per release profile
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

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    // Jetpack Compose & Material 3
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // AndroidX & Architecture Components
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    // Dependency Injection
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Local Storage: Room & DataStore
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    // Firebase (BOM Managed)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore.ktx)
    implementation(libs.firebase.auth.ktx)

    // Coroutines & Asynchronous Processing
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    // Network & HTTP (for Vercel API calls)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp.logging.interceptor)

    // Media & Audio (SoundPool / TTS)
    implementation(libs.androidx.media3.exoplayer)
}
```

---

## SECTION 2: HARDWARE ENVIRONMENT & KIOSK RELIABILITY

Commercial kitchens present extreme operating environments: high ambient heat (35°C–45°C), high grease/moisture levels, heavy RF interference, and background acoustic noise exceeding 80 dB. The KDS software must run uninterrupted on dedicated 10"–15" wall-mounted tablets (e.g., Sunmi D2s, Elo Touch, Samsung Galaxy Tab Active) for 12 to 16 hours daily.

### 2.1. Screen WakeLock & Keep-Screen-On Protocol
The kitchen tablet screen must never sleep, dim, or display lock screens while an active shift is in progress.
In Compose, this is enforced declaratively at the root window container:

```kotlin
@Composable
fun KeepScreenOnEffect() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
```

### 2.2. Dedicated Kiosk / Lock Task Mode
To prevent kitchen staff or cleaning crews from accidentally closing the app, switching tasks, or modifying Android system settings, the application implements Android Lock Task Mode:

```kotlin
class KioskManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun startKioskMode(activity: Activity) {
        val devicePolicyManager = activity.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(activity, KitchenDeviceAdminReceiver::class.java)

        if (devicePolicyManager.isDeviceOwnerApp(activity.packageName) ||
            devicePolicyManager.isLockTaskPermitted(activity.packageName)) {
            activity.startLockTask()
        } else {
            // Fallback to Immersive Mode for unmanaged retail tablets
            hideSystemBars(activity)
        }
    }

    fun hideSystemBars(activity: Activity) {
        val windowInsetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
    }
}
```

### 2.3. High-Decibel Acoustic Alert System
In a bustling kitchen, visual alerts are insufficient. Chefs cannot constantly look up at the screen while chopping or manning gas ranges.

The native Android alert engine combines three complementary acoustic mechanisms:
1. **Low-Latency Earcon Chimes (`SoundPool`):** Preloaded uncompressed WAV audio buffers played instantly with `STREAM_ALARM` / `STREAM_MUSIC` routing, bypassing standard notification volume dampening.
2. **Text-To-Speech (TTS) Voice Synthesis:** Announces critical events over the tablet speaker or auxiliary Bluetooth kitchen soundbar:
   - *"Table 4, New Order: 2 Garlic Naan, 1 Butter Chicken."*
   - *"Table 7, Priority Order delayed 15 minutes."*
   - *"Round 2 Supplementary Order, Table 2."*
3. **Repeated Unacknowledged Warning Chimes:** If a ticket remains in `NEW` or `UNACKNOWLEDGED` status for longer than 3 minutes, the alert chime repeats every 45 seconds at increasing pitch.

```kotlin
@Singleton
class KitchenAudioAlertEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : TextToSpeech.OnInitListener {

    private var soundPool: SoundPool? = null
    private var tts: TextToSpeech? = null
    private var bellSoundId: Int = 0
    private var urgentSoundId: Int = 0
    private var isTtsReady = false

    init {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(audioAttributes)
            .build()

        bellSoundId = soundPool?.load(context, R.raw.kds_new_order_chime, 1) ?: 0
        urgentSoundId = soundPool?.load(context, R.raw.kds_urgent_warning, 1) ?: 0
        tts = TextToSpeech(context, this)
    }

    fun playNewOrderAlert(ticket: KotTicket, voiceEnabled: Boolean) {
        soundPool?.play(bellSoundId, 1.0f, 1.0f, 1, 0, 1.0f)
        if (voiceEnabled && isTtsReady) {
            val announcement = "Table ${ticket.tableNumber}. New Order. ${ticket.items.size} items."
            tts?.speak(announcement, TextToSpeech.QUEUE_ADD, null, "KDS_${ticket.ticketId}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.ENGLISH
            isTtsReady = true
        }
    }
}
```

### 2.4. Memory & Thermal Management for 16-Hour Continuous Runtimes
To guarantee zero Out-Of-Memory (OOM) crashes and minimize thermal throttling on fanless Android tablets:
- **Zero Static Context Retention:** ViewModels and Coroutine scopes are strictly tied to Activity/Application lifecycles.
- **LazyVerticalGrid Item Keys:** Every KOT card and item row is keyed by its unique `orderId` or `itemIdentifier`, preventing expensive recompositions during state updates.
- **Room SQLite Cleanups:** Historical completed orders (>24 hours old) are pruned automatically from local cache via a lightweight Room cleanup query on startup.
- **Hardware Bitmap Recycled:** Dish thumbnails in walk-in modals use Coil with explicit memory limits and `RGB_565` color profiles to cut image memory by 50%.

---

## SECTION 3: UNIDIRECTIONAL DATA FLOW & ARCHITECTURE LAYERS

```
┌────────────────────────────────────────────────────────┐
│                   PRESENTATION LAYER                   │
│   Jetpack Compose UI (KDSBoard, KOTCard, OrderItemRow) │
│                           ▲                            │
│                           │ StateFlow<KdsUiState>      │
│                           ▼                            │
│                      KdsViewModel                      │
└───────────────────────────┬────────────────────────────┘
                            │ Dispatches User Intents (Actions)
                            ▼
┌────────────────────────────────────────────────────────┐
│                      DOMAIN LAYER                      │
│   Use Cases: UpdateItemStatusUseCase, AssignChefUseCase │
│   Domain Models: KdsOrder, KotTicket, StationConfig   │
└───────────────────────────┬────────────────────────────┘
                            │ Calls Repositories
                            ▼
┌────────────────────────────────────────────────────────┐
│                       DATA LAYER                       │
│  KdsRepositoryImpl (Offline-First Single Source of Truth)│
│       ┌───────────────────┴───────────────────┐        │
│       ▼                                       ▼        │
│  Room SQLite Database                Cloud Firestore   │
│  (Local Cache & Queue)            (Realtime Listeners) │
└────────────────────────────────────────────────────────┘
```

### 3.1. Unified Presentation UI State
```kotlin
data class KdsUiState(
    val orders: List<KdsOrder> = emptyList(),
    val filteredOrders: List<KdsOrder> = emptyList(),
    val activeStations: List<String> = emptyList(),
    val selectedStation: String = "All",
    val searchQuery: String = "",
    val sortMode: SortMode = SortMode.FIFO,
    val viewDensity: ViewDensity = ViewDensity.NORMAL,
    val viewMode: ViewMode = ViewMode.GRID,
    val activeChefs: List<KitchenStaff> = emptyList(),
    val announcements: List<KitchenAnnouncement> = emptyList(),
    val activeShifts: List<ShiftRecord> = emptyList(),
    val activeMetrics: KitchenMetrics = KitchenMetrics(),
    val isAudioMuted: Boolean = false,
    val isOnline: Boolean = true,
    val isSyncing: Boolean = false,
    val errorMessage: String? = null
)
```

---

## SECTION 4: ROBUST OFFLINE SYNCHRONIZATION PIPELINE

Even with stable restaurant Wi-Fi, microwaves and heavy kitchen appliances cause intermittent packet drops.

1. **Local Room Database as Single Source of Truth:**
   The UI always observes `kdsRepository.observeActiveOrders()`, which returns a Room Flow. The app displays cached orders with zero latency upon launch.
2. **Firestore Realtime Synchronization:**
   A background Coroutine listener on `restaurants/{tenantId}/orders` streams updates into Room using `RoomDatabase.withTransaction`, updating the local cache atomically.
3. **Pending Outbound Action Queue:**
   If a chef taps *Ready* while offline:
   - The status change is committed immediately to Room with `syncStatus = PENDING_SYNC`.
   - The UI reflects the green *Ready* checkmark instantly (optimistic UI).
   - Once network connectivity is restored, the `KdsSyncWorker` replays the update using the atomic Firestore transaction, setting `syncStatus = SYNCED`.

---

## SECTION 5: SUMMARY OF ARCHITECTURAL ADVANTAGES

1. **Target SDK 36 Compliance:** Fully aligned with the latest Google Play distribution policies and forward-compatible with Android 16 features.
2. **Zero IPC Fragility:** No local inter-process communication is required to synchronize with PrintBridge; both apps utilize the canonical Cloud Firestore `kitchenTickets` collection.
3. **Optimistic Concurrency:** Multiple chefs across distinct stations can tap items simultaneously without overwriting or losing progress.
4. **Hardware Optimized:** Custom-built for wall-mounted 10"–15" horizontal tablets with Lock Task kiosk pinning, WakeLocks, and acoustic alert systems.
