# SpiralDine Waiter Android App — Physical Device Pilot Execution Guide & Operational Checklist
## Field Pilot Preparation, Cryptographic Signing Protocol, Device Installation, and 11-Stage Operational Verification

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Application (`:waiter`)
- **Package:** `com.spiraldine.waiter`
- **Current Branch:** `feature/waiter-phase-2-10`
- **Verified Commit:** `427cb36bf335d882e36d563a96f70a81dac6a9cf`
- **Execution Date:** November 28, 2026
- **Status:** **REPOSITORY WORK COMPLETE — AWAITING OPERATOR PHYSICAL PILOT**

---

## 1. Executive Summary & Git Verification

All repository-side engineering across all 10 implementation phases (Phase 2.1 through Phase 2.10) is complete, tested, and pushed to the upstream remote:

* **Active Git Branch:** `feature/waiter-phase-2-10`
* **Upstream Remote Tracking:** `origin/feature/waiter-phase-2-10` (Clean working tree, 0 commits ahead / behind).
* **Latest Commit SHA:** `427cb36bf335d882e36d563a96f70a81dac6a9cf` (`feat(waiter): complete Phase 2.10 production release signing pipeline, Android Enterprise MDM kiosk hardening, PrintBridge contract verification, and pilot gate`).
* **Test Matrix Status:** 100% pass rate across Android Gradle unit tests (87 tests), backend serverless regression tests (111 tests), and web production bundle (`npm run build`).

---

## 2. Release Artifact Verification

The minified, production-optimized release binaries assembled during Phase 2.10 are located at:

| Artifact | File Path | File Size | Signature Status |
| :--- | :--- | :---: | :---: |
| **Production Release APK** | [waiter-prod-release-unsigned.apk](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/build/outputs/apk/prod/release/waiter-prod-release-unsigned.apk) | **9,927,380 bytes** (~9.9 MB) | **UNSIGNED** |
| **Production Release AAB** | [waiter-prod-release.aab](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/build/outputs/bundle/prodRelease/waiter-prod-release.aab) | **24,109,766 bytes** (~24.1 MB) | **UNSIGNED** |

### Mathematical Signature Verification:
Running `apksigner verify` confirms that the binary is genuinely unsigned:
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\apksigner.bat" verify --verbose "android\waiter\build\outputs\apk\prod\release\waiter-prod-release-unsigned.apk"
# Result: DOES NOT VERIFY (Missing META-INF/MANIFEST.MF)
```
No placeholder or self-signed fake certificates have been injected into the production build.

---

## 3. Production Signing Configuration & Secure Workflow

The signing pipeline in [build.gradle.kts](file:///android/waiter/build.gradle.kts) and Git rules in [.gitignore](file:///.gitignore) strictly guard against secret leaks:
- Keystore files (`*.jks`, `*.keystore`, `*.p12`, `*.pfx`, `*.bks`) are ignored by Git.
- Property files (`signing*.properties`) are ignored by Git.

### Option A: Direct Command-Line Signing with `apksigner` (Fastest — No rebuild needed)
Using the existing Android SDK Build-Tools (version 36.0.0):

1. **Align the APK** (if not already aligned):
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\zipalign.exe" -v -p 4 `
     "android\waiter\build\outputs\apk\prod\release\waiter-prod-release-unsigned.apk" `
     "android\waiter\build\outputs\apk\prod\release\waiter-prod-release-aligned.apk"
   ```

2. **Sign the APK with your private keystore**:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\apksigner.bat" sign `
     --ks "C:\secure\path\to\spiraldine-waiter-release.jks" `
     --ks-key-alias "spiraldine-waiter" `
     --v1-signing-enabled true `
     --v2-signing-enabled true `
     --v3-signing-enabled true `
     --v4-signing-enabled true `
     --out "android\waiter\build\outputs\apk\prod\release\waiter-prod-release-signed.apk" `
     "android\waiter\build\outputs\apk\prod\release\waiter-prod-release-aligned.apk"
   ```

3. **Verify the signature**:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\apksigner.bat" verify --verbose --print-certs `
     "android\waiter\build\outputs\apk\prod\release\waiter-prod-release-signed.apk"
   ```
   *Expected Output:* `Verified using v2 scheme (APK Signature Scheme v2): true`, `Verified using v3 scheme: true`.

---

### Option B: Automated Build & Sign via Environment Variables
Set the following environment variables in your terminal session before compiling:
```powershell
$env:SPIRALDINE_WAITER_KEYSTORE_PATH = "C:\secure\path\to\spiraldine-waiter-release.jks"
$env:SPIRALDINE_WAITER_KEYSTORE_PASSWORD = "YourSecurePassword"
$env:SPIRALDINE_WAITER_KEY_ALIAS = "spiraldine-waiter"
$env:SPIRALDINE_WAITER_KEY_PASSWORD = "YourKeyPassword"

.\android\gradlew.bat -p android :waiter:assembleProdRelease :waiter:bundleProdRelease
```
Gradle will automatically sign the APK and AAB outputs directly.

---

### Option C: Local Properties File
Copy [signing-waiter.properties.example](file:///android/config/signing-waiter.properties.example) to `android/config/signing-waiter.properties` (which is excluded from Git):
```properties
KEYSTORE_PATH=C:/secure/path/to/spiraldine-waiter-release.jks
KEYSTORE_PASSWORD=YourSecurePassword
KEY_ALIAS=spiraldine-waiter
KEY_PASSWORD=YourKeyPassword
```

---

## 4. Dedicated Pilot Device Installation & MDM Kiosk Setup

### Step 1: Connect Pilot Device & Verify ADB Connection
1. Enable **Developer Options** and **USB Debugging** on your target Android device (Sunmi V2, iMin, Samsung Galaxy Tab A9, or smartphone).
2. Connect via USB cable.
3. Verify connection:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices
   ```
   *Verify that your device serial number appears with status `device`.*

### Step 2: Install the Application
Install the signed APK:
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r -d `
  "android\waiter\build\outputs\apk\prod\release\waiter-prod-release-signed.apk"
```
*(If testing on a staging device before keystore generation, you may temporarily install `android/waiter/build/outputs/apk/prod/debug/waiter-prod-debug.apk`)*.

### Step 3: Configure Dedicated Kiosk Mode (Optional for Dedicated Hardware)
If setting up a dedicated handheld terminal where staff should not be able to exit the app:
1. Ensure no personal accounts (Google, email) are registered on the device.
2. Provision Device Owner status via ADB:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell dpm set-device-owner `
     com.spiraldine.waiter/.receiver.WaiterDeviceAdminReceiver
   ```
3. When the app launches, tap the **Fullscreen / Kiosk Pin** icon in the top app bar. Because `WaiterDeviceAdminReceiver` is Device Owner, the app will pin to Lock Task mode silently without user confirmation prompts.
4. **Administrative Exit Protocol:** To exit kiosk mode for maintenance:
   - Call `activity.stopKioskMode()` from manager settings or run:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell am task lock stop
   ```

---

## 5. Eleven-Stage Manual Pilot Execution Checklist

Execute this checklist sequentially on the physical pilot device in your test/staging restaurant environment. Record `PASS` / `FAIL` and notes for each verification item:

| Stage | Operational Workflow | Verification Action | Expected Behavior | Status |
| :---: | :--- | :--- | :--- | :---: |
| **1** | **Login & Session** | Enter waiter credentials on `LoginScreen`. | Authenticates via Firebase; profile resolves tenant & branch; routes to `FloorPlanScreen`. | `[ ]` |
| **1b**| **Inactivity PIN** | Leave terminal untouched for 60 seconds. | 4-digit PIN overlay appears. Session is locked. Entering PIN unlocks immediately. | `[ ]` |
| **2** | **Floor Plan Grid** | View tables in Ground, Patio, VIP sections. | Color-coded cards show occupancy, capacity, waiter assignment, and dining timer. | `[ ]` |
| **2b**| **Table Claiming** | Tap an available table and select "Claim Table". | Precondition lock executes. Table assigns to you. Other tablets show claimed status. | `[ ]` |
| **3** | **Menu Browsing** | Open Order Pad. Browse categories & dietary tags. | Instant search filters dishes. Veg / Non-Veg badges and 86-ed badges render cleanly. | `[ ]` |
| **4** | **Cart & Notes** | Add items with variants, add-ons, & custom notes. | Notes ("Extra crispy", "No onion") attach to items. Steppers increment/decrement. | `[ ]` |
| **5** | **Order Submission** | Tap "Submit Order" (KOT Round 1). | Order submits in < 1.5s. KOT ticket created in `/kitchenTickets/`. PrintBridge job fires. | `[ ]` |
| **6** | **Kitchen Alert** | Mark dish `READY` in Kitchen Display / Web KDS. | Waiter device emits high-decibel SoundPool chime, hardware haptic buzz, and banner. | `[ ]` |
| **6b**| **Food Serving** | Tap "Mark Served" on pickup banner or hub. | Item status updates to `SERVED` on both waiter app and kitchen ticket document. | `[ ]` |
| **7** | **Tableside Requests**| Trigger "Call Waiter" or "Water" from Customer QR. | Alert appears in Service Alerts Hub. Tap to claim, then tap to resolve. | `[ ]` |
| **8** | **Table Billing** | Open Bill sheet for table with multiple rounds. | Consolidated bill reflects all starter/main rounds, GST breakdown, and correct sum. | `[ ]` |
| **8b**| **Split Billing** | Test Equal Split (3 guests) & Custom Amount split. | Cents/paise calculate cleanly. Over-allocation and under-allocation are rejected. | `[ ]` |
| **8c**| **Settlement** | Settle bill via Cash (change keypad) or UPI QR. | Table transitions to `Cleaning`. Order marks `COMPLETED`. Receipt number returned. | `[ ]` |
| **9** | **Shift Clocker** | Tap "Start Break" and "End Break" in Shift menu. | Shift status toggles cleanly. Shift history logs timestamps in Room & backend. | `[ ]` |
| **9b**| **Table Handover** | Initiate handover of assigned table to colleague. | Colleague receives pending handover. Accepting reassigns table ownership atomically. | `[ ]` |
| **9c**| **Shift Closure** | Reconcile cash drawer and tap "Clock Out". | Shift summary generated. Clock out succeeds only after all tables are cleared. | `[ ]` |
| **10**| **Offline Drop** | Toggle Airplane Mode ON on the handheld. | Sticky offline banner appears immediately. Table browsing continues from cache. | `[ ]` |
| **10b**| **Offline Submit** | Add item to cart and submit while offline. | Action enqueues safely in Room queue without error crash. | `[ ]` |
| **10c**| **Reconnect Sync**| Toggle Airplane Mode OFF. | Queue automatically drains in FIFO order. Order appears on backend without duplicates. | `[ ]` |
| **11**| **Kiosk & Display** | Verify screen stays awake during active duty. | `FLAG_KEEP_SCREEN_ON` keeps display bright. System bars remain hidden. | `[ ]` |
| **11b**| **Thermal Print** | Inspect physical printed slips from PrintBridge. | Kitchen KOT prints to station printer. Bill receipt prints with clear UPI QR. | `[ ]` |

---

## 6. What Requires Your Physical Hardware, Keystore, or Personal Action

The agent cannot physically plug in hardware or access private keys. You need to provide:

1. **Production Signing Keystore:**
   - Supply `spiraldine-waiter-release.jks` with password and alias to sign the release APK using the commands in Section 3.
2. **Physical Android Device:**
   - Connect your test handheld (Sunmi, iMin, PAX, or Samsung Galaxy tablet) via USB and run `adb install`.
3. **Physical ESC/POS Thermal Printer:**
   - Ensure your 80mm/58mm thermal printer is powered on and connected via USB, LAN, or Bluetooth to the PrintBridge terminal.
4. **Physical AP Roaming Walk-Through:**
   - Walk between restaurant rooms to confirm Wi-Fi signal drops gracefully switch to local Room cache and reconnect smoothly.
5. **Operational Sign-Off:**
   - Review the completed 11-stage checklist and confirm the app is ready for full dining floor deployment.
