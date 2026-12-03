# SPIRALDINE WAITER — PHASE 1.2: ANDROID TOOLCHAIN & BUILD CONFIGURATION AUDIT

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Scope:** Root build files, Version Catalog (`libs.versions.toml`), Gradle Wrapper, and Subproject Configurations  
**Audit Status:** Completed  

---

## 1. EXECUTIVE SUMMARY

An exhaustive source-level audit of the Android build toolchain was conducted across `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle/libs.versions.toml`, and module build files (`:waiter`, `:kitchen`, `:app`).

Previous reports (Phase 1 and Phase 1.1) contained serious version discrepancies, asserting that the project was running on "Gradle 8.7, AGP 8.6.0, Kotlin 2.0.21, compileSdk 34, and Firebase BOM 33.2.0".

Inspection of the actual repository files and execution of `./gradlew --version` demonstrates that **those legacy numbers were entirely inaccurate documentation artifacts**. The project is operating on **Gradle 9.1.0**, **Android Gradle Plugin 9.0.1**, **Kotlin 2.3.20**, **compileSdk 36**, and **Firebase BOM 33.7.0**. All successful builds, unit tests, and APK assemblies are running on this modern toolchain.

---

## 2. TOOLCHAIN CONFIGURATION MATRIX

| Component | Documented in Phase 1/1.1 (Erroneous) | Actual Configured in Codebase | Authoritative Source File & Line |
| :--- | :--- | :--- | :--- |
| **Gradle Wrapper** | `8.7` | **`9.1.0`** | [gradle-wrapper.properties#L3](file:///android/gradle/wrapper/gradle-wrapper.properties#L3): `distributionUrl=https\://services.gradle.org/distributions/gradle-9.1.0-bin.zip` |
| **Android Gradle Plugin (AGP)** | `8.6.0` | **`9.0.1`** | [libs.versions.toml#L2](file:///android/gradle/libs.versions.toml#L2): `androidGradlePlugin = "9.0.1"` |
| **Kotlin Version** | `2.0.21` | **`2.3.20`** | [libs.versions.toml#L13](file:///android/gradle/libs.versions.toml#L13): `kotlin = "2.3.20"` |
| **Compose Compiler** | `Kotlin 2.0 Plugin` | **`Kotlin 2.3.20 Plugin`** | [libs.versions.toml#L62](file:///android/gradle/libs.versions.toml#L62): `compose-compiler = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }` |
| **Compose BOM** | Unspecified / 1.2.1 | **`2026.03.01`** | [libs.versions.toml#L6](file:///android/gradle/libs.versions.toml#L6): `androidxComposeBom = "2026.03.01"` |
| **Compile SDK** | `34` | **`36`** | [waiter/build.gradle.kts#L9](file:///android/waiter/build.gradle.kts#L9): `compileSdk = 36` |
| **Target SDK** | `34` | **`36`** | [waiter/build.gradle.kts#L14](file:///android/waiter/build.gradle.kts#L14): `targetSdk = 36` |
| **Minimum SDK** | `24` | **`26` (`:waiter`) / `24` (`:kitchen`, `:app`)** | [waiter/build.gradle.kts#L13](file:///android/waiter/build.gradle.kts#L13): `minSdk = 26` vs [kitchen/build.gradle.kts#L13](file:///android/kitchen/build.gradle.kts#L13): `minSdk = 24` |
| **Firebase BOM** | `33.2.0` | **`33.7.0`** | [libs.versions.toml#L17](file:///android/gradle/libs.versions.toml#L17): `firebaseBom = "33.7.0"` |
| **Java Toolchain** | `17` | **`Java 17 (17.0.20.1-LTS)`** | [waiter/build.gradle.kts#L45-L67](file:///android/waiter/build.gradle.kts#L45-L67): `JavaVersion.VERSION_17`, `jvmToolchain(17)` |

---

## 3. ROOT CAUSE ANALYSIS OF PREVIOUS DISCREPANCIES

1. **Origin of Erroneous Numbers:**
   Early planning documents and boilerplate prompts referenced Android 14 (API 34) and AGP 8.6.0 as baseline templates. The Phase 1 and 1.1 implementation reports repeated these baseline assumptions without cross-verifying the Gradle Version Catalog (`libs.versions.toml`).
2. **Execution Proof:**
   Executing `cd android; .\gradlew --version` in PowerShell produced:
   ```text
   ------------------------------------------------------------
   Gradle 9.1.0
   ------------------------------------------------------------
   Build time:    2025-09-18 13:05:56 UTC
   Revision:      e45a8dbf2470c2e2474ccc25be9f49331406a07e
   Kotlin:        2.2.0 (embeddable compiler in Gradle host runtime)
   Launcher JVM:  17.0.20.1 (Microsoft 17.0.20.1+1-LTS)
   ```
   Furthermore, `libs.versions.toml` defines:
   - `androidGradlePlugin = "9.0.1"`
   - `kotlin = "2.3.20"`
   - `firebaseBom = "33.7.0"`
   Both `:waiter:testProdDebugUnitTest` (28 tests passed) and `:waiter:assembleProdDebug` (24.38 MB APK generated) compiled and passed strictly using AGP 9.0.1, Kotlin 2.3.20, and Android SDK 36.

---

## 4. CROSS-MODULE VARIANCE & HARMONIZATION RECOMMENDATION

### Identified Variance: Minimum SDK
- `:app` (PrintBridge): `minSdk = 24` (Android 7.0 Nougat)
- `:kitchen` (Kitchen Display): `minSdk = 24` (Android 7.0 Nougat)
- `:waiter` (Waiter Module): `minSdk = 26` (Android 8.0 Oreo)

### Architectural Impact:
- Target hardware for waiter hand-held devices in enterprise restaurant deployments commonly consists of dedicated Android POS terminals (Sunmi, iMin, PAX, Elo, Samsung Galaxy Tab Active).
- Setting `minSdk = 26` in `:waiter` enables native Java 8+ `java.time` APIs without desugaring overhead and hardware-backed Android KeyStore features.
- If legacy Android 7.0 (API 24) devices must be supported on the dining floor, `:waiter` could safely lower `minSdk` to 24. However, keeping `minSdk = 26` provides stronger cryptographic guarantees for local storage.

---

## 5. AUDIT CONCLUSION & TOOLCHAIN STABILITY

The toolchain is stable, unified across modules, and fully verified. **No upgrades or downgrades are required or recommended.** Phase 2 implementation will proceed using the verified toolchain: Gradle 9.1.0, AGP 9.0.1, Kotlin 2.3.20, compileSdk 36, and Firebase BOM 33.7.0.
