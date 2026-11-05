# Lockee (Android App Locker) - Technical Architecture & Codebase Documentation

> **Status:** Single Source of Truth Technical Reference  
> **Target Version:** Version 1.2 (Version Code 3)  
> **Package Namespace:** `com.lockee.myapplication`  
> **Application ID:** `com.example.lockee`  
> **SDK Compatibility:** Min SDK 26 (Android 8.0 Oreo), Target SDK 34 (Android 14)  
> **Author / Maintainer Context:** Damera Corp / Team (Base alias reference: `abhinithwoona`)  
> **Document Generation Date:** October 2026

---

## Table of Contents
1. [Project Overview](#1-project-overview)
2. [Problem Statement and Objectives](#2-problem-statement-and-objectives)
3. [Features and Functionalities](#3-features-and-functionalities)
4. [Technology Stack](#4-technology-stack)
5. [Repository and File Structure](#5-repository-and-file-structure)
6. [System Architecture](#6-system-architecture)
7. [Detailed Module-by-Module Explanation](#7-detailed-module-by-module-explanation)
8. [Application Execution Flow](#8-application-execution-flow)
9. [Data Flow and API Interactions](#9-data-flow-and-api-interactions)
10. [Database and Data Models](#10-database-and-data-models)
11. [Original Base Code vs. Our Improvements](#11-original-base-code-vs-our-improvements)
12. [New Features and Enhancements](#12-new-features-and-enhancements)
13. [Bugs Fixed and Optimizations](#13-bugs-fixed-and-optimizations)
14. [Current Implementation Status](#14-current-implementation-status)
15. [Known Issues and Technical Limitations](#15-known-issues-and-technical-limitations)
16. [Testing and Verification](#16-testing-and-verification)
17. [Installation and Setup Instructions](#17-installation-and-setup-instructions)
18. [How to Run the Project](#18-how-to-run-the-project)
19. [Important Configuration and Environment Variables](#19-important-configuration-and-environment-variables)
20. [Dependencies and Integrations](#20-dependencies-and-integrations)
21. [Security and Performance Considerations](#21-security-and-performance-considerations)
22. [Risks, Limitations, and Future Improvements](#22-risks-limitations-and-future-improvements)
23. [Glossary of Important Technical Terms](#23-glossary-of-important-technical-terms)
24. [Key Files to Read Before Contributing](#24-key-files-to-read-before-contributing)
25. [Evidence and Confidence Notes](#25-evidence-and-confidence-notes)

---

## 1. Project Overview

**Lockee** is a native Android application locker and privacy protection system built with Kotlin and modern Jetpack Compose. Its primary purpose is to safeguard user privacy on mobile devices by intercepting and restricting access to sensitive applications through customizable profile groupings, a master blocklist, self-lock protections, and anti-tamper mechanisms.

### Core Value Proposition
- **Dynamic Profile-Based Locking:** Users can define contextual profiles (e.g., *Work*, *Night/Sleep*, *Personal*, *Kids*) with specific sets of restricted apps and assign custom profile colors.
- **Global Master Blocklist:** Permanent app restriction configured in Settings that applies across all profiles.
- **Dual Verification Gate (PIN + Biometrics):** Secure 6-digit numeric passcodes protected with salted SHA-256 hashing and rate-limiting lockout, paired with hardware-backed Android `BiometricPrompt` (Fingerprint/Face/Device Credential).
- **Self-Protection & Anti-Tamper Guard:** Background monitoring prevents unauthorized users from force-stopping, disabling, clearing cache/storage, or uninstalling Lockee through Android Device Settings or the system Package Installer.
- **Access Audit Logs:** Detailed event logging of every lock screen encounter, recording timestamp, target app, profile name, and authentication outcome.

---

## 2. Problem Statement and Objectives

### Problem Statement
Standard smartphone usage involves loaning devices to friends, family, or colleagues for brief tasks (making a phone call, viewing a photo, navigation). During these moments, personal conversations, banking portals, photos, and corporate emails remain vulnerable to inspection. Furthermore, curious or unauthorized users can bypass conventional locker apps by opening Android's system Settings to "Force Stop", clear data, or uninstall the locker application.

### Objectives
1. **Real-Time App Interception:** Detect when a restricted application is brought to the foreground and overlay a non-bypassable lock screen within milliseconds.
2. **Context-Aware Privacy:** Allow flexible toggling of profiles rather than forcing the user to lock/unlock each app individually every day.
3. **Anti-Tamper Resilience:** Actively defend Lockee against administrative sabotage in Android Settings.
4. **Brute-Force Defense:** Throttle malicious passcode guessing through exponential or threshold lockout timers.
5. **Session Management:** Prevent repetitive prompts during continuous use of an authorized app, but immediately re-arm protection once the user switches away or returns home.

---

## 3. Features and Functionalities

| Feature Area | Capabilities | Primary Components |
|---|---|---|
| **App Locking Engine** | Real-time window state detection via Android Accessibility APIs, immediate interception of foreground launch, intent redirection to LockScreenActivity. | [AppLockService.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppLockService.kt) |
| **Profile Management** | Create, edit, rename, color-code, and delete custom profiles. Toggle active profile on/off. Profiles persist across device reboots. | [ProfileManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/ProfileManager.kt), [ProfileScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ProfileScreen.kt) |
| **Global Blocklist** | Dedicated system blocklist independent of active profiles. | [SettingsScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/SettingsScreen.kt), [LockStateManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockStateManager.kt) |
| **Anti-Tampering** | Intercepts system settings window actions targeting Lockee (Uninstall, Force Stop, Clear Data, Storage & Cache). | [AppInfoProtectorService.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppInfoProtectorService.kt) |
| **Self-Lock Protection** | Automatic application lifecycle observer locks Lockee's own UI when sent to the background. | [Lockee.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/Lockee.kt) |
| **Authentication Screen** | Dual-mode screen: "Blocked" barrier mode for casual snooper and "Admin" mode with 6-digit custom PIN keypad and Biometric prompt. | [LockScreenActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockScreenActivity.kt) |
| **Rate Limiting** | Locks keypad after 5 failed authentication attempts for 30 seconds with live countdown timer. | [RateLimitManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/RateLimitManager.kt) |
| **PIN Management** | Set, verify, and reset 6-digit PIN with multi-step confirmation and cryptographic salting. | [PinManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/PinManager.kt), [ResetPinScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ResetPinScreen.kt) |
| **App Selector & Search** | Query installed applications, filter out system/master-blocked apps, full search bar, bulk select (All, None, Invert). | [AppListActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppListActivity.kt) |
| **Activity Logging** | Audit log tracking access attempts, success/failure status, timestamps, and active profile context. | [ActivityLogManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/ActivityLogManager.kt), [ActivityLogsScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ActivityLogsScreen.kt) |
| **Theming & Color Picker** | Integrated Dark/Light mode theme switching and full HSV Color Wheel + Brightness slider for custom profile colors. | [Theme.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/theme/Theme.kt), `colorpicker-compose` |

---

## 4. Technology Stack

| Technology / Library | Version | Project Layer / File Reference | Technical Rationale & Usage |
|---|---|---|---|
| **Kotlin** | `2.0.0` | Whole Project | Core modern JVM language offering null safety, coroutines, and first-class Compose support. |
| **Android Gradle Plugin (AGP)** | `8.13.1` | Build System ([build.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/build.gradle.kts)) | Standard Android build automation system for compilation, resource packaging, and APK creation. |
| **Jetpack Compose BOM** | `2024.06.00` | UI Presentation Layer | Declarative UI framework used across all screens (`Material3`, `Foundation`, `UI`). |
| **Material 3** | `1.2.0` | UI Theming & Controls | Contemporary Material Design components (`Scaffold`, `Cards`, `Switch`, `TopAppBar`, `FloatingActionButton`). |
| **Material Icons Extended** | Compose BOM | UI Components ([app/build.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/build.gradle.kts#L54)) | Extended iconography for bulk selection (`SelectAll`, `SwapVert`), dark mode, and profile tools. |
| **AndroidX Core KTX** | `1.12.0` | Foundation Extensions | Idiomatic Kotlin extensions for Android OS APIs and package manager utilities. |
| **AndroidX Biometric** | `1.2.0-alpha05` | Security Layer ([LockScreenActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockScreenActivity.kt#L10-L12)) | Secure biometric authentication dialog interface supporting Fingerprint, Face, and Device Credential. |
| **AndroidX Security Crypto** | `1.1.0-alpha06` | Security Layer Manifest | Android Keystore cryptographic integrations and security utilities. |
| **AndroidX Core SplashScreen** | `1.0.1` | App Startup ([MainActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/MainActivity.kt#L8)) | Android 12+ backward-compatible splash screen presentation via `installSplashScreen()`. |
| **Accompanist DrawablePainter**| `0.32.0` | App List UI ([AppListActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppListActivity.kt#L31)) | Renders Android system application `Drawable` icons into Compose canvases smoothly. |
| **Google Gson** | `2.10.1` | Serialization & Storage | Serializes profiles and audit logs to JSON strings stored in Android `SharedPreferences`. |
| **Skydoves ColorPicker Compose** | `1.0.6` | Profile Customization ([ProfileManagerScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ProfileManagerScreen.kt#L39-L41)) | HSV color palette and brightness slider for assigning customized theme colors to profiles. |
| **Room Runtime / Compiler** | `2.6.1` (declared) | Build Manifest ([app/build.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/build.gradle.kts#L71-L72)) | Declared database dependencies (dormant/unintegrated in active application flow). |
| **SQLCipher (Zetetic)** | `4.5.4` (declared) | Build Manifest ([app/build.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/build.gradle.kts#L69)) | 256-bit AES encrypted SQLite database dependency (dormant/unintegrated in active application flow). |

---

## 5. Repository and File Structure

```
LockeeApp-master/
├── .idea/                                # Android Studio workspace metadata
│   ├── deploymentTargetSelector.xml      # Physical device debugging metadata
│   └── vcs.xml                           # IDE Git version control mappings
├── app/                                  # Main Android Application module
│   ├── build.gradle.kts                  # Module-level Gradle dependencies and build configuration
│   ├── proguard-rules.pro                # R8 code shrinking and obfuscation rules
│   └── src/
│       ├── androidTest/                  # Instrumented UI & device tests
│       │   └── java/com/lockee/myapplication/ExampleInstrumentedTest.kt
│       ├── test/                         # Local JVM unit tests
│       │   └── java/com/lockee/myapplication/ExampleUnitTest.kt
│       └── main/
│           ├── AndroidManifest.xml       # Android application manifest, services, & activities
│           ├── res/                      # Resource bundles
│           │   ├── drawable/             # Vector XMLs and PNG logos (lockee_logo, ic_home, etc.)
│           │   ├── mipmap-*/             # Application launcher icons
│           │   ├── values/               # strings.xml, colors.xml, themes.xml
│           │   └── xml/                  # Accessibility service configs and backup rules
│           └── java/com/lockee/myapplication/
│               ├── Lockee.kt             # Application class tracking lifecycle for self-lock
│               ├── MainActivity.kt       # Application entry activity (Profile Screen host)
│               ├── AppLockService.kt     # Accessibility service monitoring window transitions
│               ├── AppInfoProtectorService.kt # Accessibility service protecting settings/uninstall
│               ├── LockScreenActivity.kt # Authentication overlay (PIN keypad & Biometrics)
│               ├── AppListActivity.kt    # Multi-selection app picker with search & bulk toggles
│               ├── LockStateManager.kt   # Runtime unlock session cache & master blocked app state
│               ├── ProtectionState.kt    # Runtime transient flag for app info unlock state
│               ├── security/             # Security, cryptography, and persistence managers
│               │   ├── ActivityLogManager.kt # Audit logging manager (JSON via Gson)
│               │   ├── EncrytionUtil.kt  # AES-256 GCM encryption utility (Dormant/Experimental)
│               │   ├── LockStateManager.kt  # Legacy 3-second grace pass manager (Superseded)
│               │   ├── PinManager.kt     # Salted SHA-256 PIN hashing and verification
│               │   ├── ProfileManager.kt # Profile CRUD operations (JSON via Gson)
│               │   ├── RateLimitManager.kt  # 5-attempt brute-force protection with 30s lockout
│               │   ├── SecureKeyManager.kt  # AndroidKeyStore AES key generator (Dormant)
│               │   └── model/
│               │       ├── ActivityLogEntry.kt # Audit log data record
│               │       ├── AppInfo.kt          # 0-byte vestigial model
│               │       ├── EncryptedBlob.kt    # Ciphertext + IV data container
│               │       └── Profile.kt          # Profile and LockedApp definitions
│               └── ui/                   # Jetpack Compose UI presentation layer
│                   ├── splash/
│                   │   └── splashscreen.kt # Empty stub file (0 bytes content)
│                   ├── theme/
│                   │   ├── Color.kt      # Olive/Navy theme color tokens
│                   │   ├── Theme.kt      # LockeeTheme Composable & ThemeManager dark mode
│                   │   └── Type.kt       # Material 3 typography specifications
│                   └── screens/profile/  # Screen UI Composables & secondary Activities
│                       ├── AboutActivity.kt & AboutScreen.kt       # About dialog and credits
│                       ├── ActivityLogsActivity.kt & ActivityLogsScreen.kt # Audit log history
│                       ├── BlockScreen.kt                          # MemeProvider humor strings
│                       ├── CreateProfileDialog.kt                  # New profile name input dialog
│                       ├── EnableServiceCard.kt                    # Accessibility permission prompt
│                       ├── MenuActivity.kt & MenuScreen.kt         # Navigation drawer replacement
│                       ├── ProfileCardScreen.kt                    # Profile item card with toggle
│                       ├── ProfileManagerActivity.kt & ProfileManagerScreen.kt # Profile editing & HSV color picker
│                       ├── ProfileScreen.kt                        # Main home dashboard
│                       ├── ResetPinActivity.kt & ResetPinScreen.kt # 3-step PIN reset workflow
│                       ├── SettingsActivity.kt & SettingsScreen.kt # Global settings & master block
│                       └── TermsAndConditionsActivity.kt & TermsAndConditionsScreen.kt # Terms
├── gradle/
│   ├── libs.versions.toml                # Version Catalog defining dependencies and plugins
│   └── wrapper/                          # Gradle wrapper binaries (Gradle 8.13)
├── build.gradle.kts                      # Root project-level Gradle build configuration
├── gradle.properties                     # Gradle daemon and JVM memory settings
├── gradlew & gradlew.bat                 # Unix/Windows CLI build wrapper scripts
└── settings.gradle.kts                   # Repository declarations (Google, MavenCentral, Zetetic, JitPack)
```

---

## 6. System Architecture

Lockee operates as an event-driven system leveraging Android's `AccessibilityService` subsystem to monitor window state changes without requiring persistent root access or deprecated `UsageStatsManager` polling delays.

### Architecture Diagram (Mermaid)

```mermaid
graph TD
    subgraph Android OS Framework
        AccEngine[Android Accessibility Subsystem]
        PkgMgr[Package Manager / Launcher]
        KeyStore[Android KeyStore & Biometric API]
    end

    subgraph Lockee Application Process
        App[LockeeApp Application Lifecycle]
        MainAct[MainActivity]
        LockScreen[LockScreenActivity Overlay]
        Menu[MenuActivity / Nav Controller]
        
        subgraph Background Guardians
            LockService[AppLockService AccessibilityService]
            ProtectorService[AppInfoProtectorService AccessibilityService]
        end

        subgraph State & Coordination
            LSM[LockStateManager Runtime Cache]
            ProtState[ProtectionState Transient Flag]
        end

        subgraph Security & Data Layer
            PM[ProfileManager]
            PinMgr[PinManager]
            RateLimit[RateLimitManager]
            LogMgr[ActivityLogManager]
            Prefs[SharedPreferences Storage]
        end
    end

    AccEngine -->|TYPE_WINDOW_STATE_CHANGED| LockService
    AccEngine -->|Settings / PackageInstaller Events| ProtectorService
    
    LockService -->|Query Blocked / Active Profile| PM
    LockService -->|Check Global Blocklist| LSM
    LockService -->|Check Session Status| LSM
    LockService -->|Trigger If Locked| LockScreen
    LockService -->|Asynchronous Log Event| LogMgr

    ProtectorService -->|Inspect UI Node: Force stop / Uninstall| ProtState
    ProtectorService -->|Trigger Intercept| LockScreen

    App -->|Activity Lifecycle Callbacks| LSM

    LockScreen -->|Authenticate PIN| PinMgr
    LockScreen -->|Hardware Auth| KeyStore
    LockScreen -->|Check Lockout Status| RateLimit
    LockScreen -->|On Unlock| LSM
    LockScreen -->|Unlock AppInfo| ProtState
    LockScreen -->|Bring Task To Front| PkgMgr

    PM -->|Read / Write Profiles| Prefs
    PinMgr -->|Salted SHA-256| Prefs
    RateLimit -->|Failure Counts & Timestamps| Prefs
    LogMgr -->|JSON Event Stream| Prefs
```

---

## 7. Detailed Module-by-Module Explanation

### 7.1. Application Entry & Self-Lock: [Lockee.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/Lockee.kt)
- **Class:** `LockeeApp : Application()`
- **Responsibility:** Implements `ActivityLifecycleCallbacks` across the application.
- **Key Logic:**
  - Maintains `startedActivities: Int`.
  - In `onActivityStarted`, increments `startedActivities`.
  - In `onActivityStopped`, decrements `startedActivities`. When `startedActivities == 0` (entire Lockee app went into the background), calls `LockStateManager.setLockeeUnlocked(false)`.
  - In `onActivityResumed`, if the resuming activity is not `LockScreenActivity` and `!LockStateManager.isLockeeUnlocked()`, immediately starts `LockScreenActivity` with `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_CLEAR_TOP`, enforcing self-lock protection.

### 7.2. Core App Locking Service: [AppLockService.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppLockService.kt)
- **Class:** `AppLockService : AccessibilityService()`
- **Config:** [app_lock_service_config.xml](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/res/xml/app_lock_service_config.xml) (`typeWindowStateChanged`, `notificationTimeout="100"`).
- **Execution Flow:**
  1. Inspects `AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED`.
  2. Detects foreground package transitions (`lastForegroundPackage != currentPackage`). When exiting an app (and not entering Lockee), it calls `LockStateManager.clearSession(lastForegroundPackage)` to re-lock the app for future visits.
  3. Ignores home screens (`isHomeScreen(currentPackage)`) and Lockee itself.
  4. Checks if the app was previously unlocked in the current session (`LockStateManager.isSessionUnlocked(currentPackage)`).
  5. Evaluates whether the app is contained within `ProfileManager.getActiveProfile(this).lockedApps` OR `LockStateManager.isAppGloballyBlocked(this, currentPackage)`.
  6. If locked, launches [LockScreenActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockScreenActivity.kt) with flags (`FLAG_ACTIVITY_NEW_TASK | SINGLE_TOP | CLEAR_TOP | NO_ANIMATION | REORDER_TO_FRONT`).
  7. Spawns an asynchronous coroutine (`Dispatchers.IO`) to log an unauthorized access attempt via `ActivityLogManager.logEvent`.

### 7.3. Anti-Tamper Service: [AppInfoProtectorService.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppInfoProtectorService.kt)
- **Class:** `AppInfoProtectorService : AccessibilityService()`
- **Config:** [accessibility_service_config.xml](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/res/xml/accessibility_service_config.xml) (`typeWindowStateChanged|typeWindowContentChanged`, `canRetrieveWindowContent="true"`).
- **Responsibility:** Prevents malicious or unauthorized uninstallation, data wiping, or force-stopping.
- **Key Logic:**
  - Detects if `packageName` contains `"settings"` or `"packageinstaller"`.
  - Traverses `rootInActiveWindow` via `findAccessibilityNodeInfosByText("Lockee")`.
  - Scans for sensitive action triggers: `"Force stop"`, `"Uninstall"`, `"Disable"`, `"Clear storage"`, `"Clear cache"`, `"Clear data"`, `"Manage space"`, `"Permissions"`, etc.
  - If a trigger is present and `!ProtectionState.isAppInfoUnlocked`, it launches `LockScreenActivity`.
  - When the user navigates away from settings, `ProtectionState.isAppInfoUnlocked` resets to `false`.

### 7.4. Interactive Lock Overlay: [LockScreenActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockScreenActivity.kt)
- **Class:** `LockScreenActivity : FragmentActivity()`
- **Window Configuration:** `launchMode="singleInstance"`, `excludeFromRecents="true"`, `taskAffinity=""`.
- **Modes:**
  - **Barrier / Oops Mode:** Default view when an unauthorized user launches a locked app. Shows app icon, "Oops! Sorry, you are not allowed to access this app", a "Go Back" button (redirects to the Android Home Screen), and an "Are you admin?" prompt.
  - **Admin Mode:** Triggered by tapping "Are you admin?" or automatically when self-locking Lockee. Presents a 6-pin dot indicator, custom numeric keypad, biometric prompt, rate-limiting lockout message, and "Forgot PIN?" fallback.
- **Unlocking Mechanism:**
  - Verifies entered PIN with `PinManager.verifyPin`.
  - On success: resets `RateLimitManager.reset()`, marks `LockStateManager.unlockSession(pkgName)`, sets `ProtectionState.isAppInfoUnlocked = true`, calls `bringAppToFront(pkgName)`, and calls `finish()`.
  - On failure: increments `RateLimitManager.incrementFailedAttempt()`, logs failed attempt, resets PIN input, and displays lockout if attempts exceed 5.

### 7.5. Lock State & Session Manager: [LockStateManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockStateManager.kt)
- **Object:** `com.lockee.myapplication.LockStateManager`
- **Fields:**
  - `sessionUnlocked: MutableSet<String>`: Holds packages unlocked during current foreground sessions.
  - `lockeeUnlocked: Boolean`: Tracks whether Lockee's own admin UI is unlocked.
  - `PREFS_NAME = "blocked_apps"`: Persists globally blocked apps configured in Settings.
- **Methods:** `unlockSession()`, `isSessionUnlocked()`, `clearSession()`, `clearAllSessions()`, `getBlockedApps()`, `saveBlockedApps()`, `isAppGloballyBlocked()`.

### 7.6. Security Subsystem Modules
- **[PinManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/PinManager.kt):** Generates 16-byte random salts via `SecureRandom().generateSeed(16)`. Computes `SHA-256(salt + pin)`. Persists hex-encoded hash and salt in SharedPreferences (`lockee_prefs`).
- **[RateLimitManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/RateLimitManager.kt):** Enforces a limit of 5 consecutive failed PIN attempts. When exceeded, sets `lockout_end_timestamp` to `now + 30,000ms` (30 seconds lockout). Provides `getRemainingLockoutTime()` for live countdown.
- **[ProfileManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/ProfileManager.kt):** Manages profiles and active profile state. Serializes `List<Profile>` using Gson to `lockee_profile_prefs`. Updates `lastUsed` timestamp whenever a profile is activated.
- **[ActivityLogManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/ActivityLogManager.kt):** Prepends new `ActivityLogEntry` records to the top of the event list and stores them as JSON strings in `lockee_activity_log_prefs`.
- **[SecureKeyManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/SecureKeyManager.kt):** Generates or retrieves an AES-256 GCM key in the hardware-backed `AndroidKeyStore` with alias `"abhinithwoona"`. *(Dormant/Experimental)*.
- **[EncrytionUtil.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/EncrytionUtil.kt):** Provides `encrypt(ByteArray, SecretKey): EncryptedBlob` and `decrypt(EncryptedBlob, SecretKey): ByteArray`. *(Dormant/Experimental)*.
- **[security/LockStateManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/LockStateManager.kt):** Legacy implementation with 3-second grace period (`TEMP_PASS_DURATION = 3000L`). *(Superseded by root LockStateManager)*.

---

## 8. Application Execution Flow

### 8.1. App Startup & Initialization Flow
1. **OS Initialization:** Android launches process `com.example.lockee`.
2. **Application Class:** [LockeeApp](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/Lockee.kt) initializes and registers global `ActivityLifecycleCallbacks`.
3. **Main Activity Launch:** [MainActivity](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/MainActivity.kt) executes `installSplashScreen()`.
4. **Theme Evaluation:** Reads `ThemeManager.isDarkMode(this)` to configure `LockeeTheme`.
5. **Dashboard Rendering:** Renders [ProfileScreen](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ProfileScreen.kt).
6. **Permission Check:** Inspects `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`. If either service is disabled, renders the warning card prompting the user to enable Accessibility in Android Settings.

### 8.2. Target Application Interception Flow

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant TargetApp as Target Application (e.g. WhatsApp)
    participant AndroidOS as Android Window Manager
    participant AppLockSvc as AppLockService
    participant LSM as LockStateManager
    participant PM as ProfileManager
    participant LockScreen as LockScreenActivity
    participant LogMgr as ActivityLogManager

    User->>TargetApp: Launch App
    TargetApp->>AndroidOS: Window State Changes to Foreground
    AndroidOS->>AppLockSvc: onAccessibilityEvent(TYPE_WINDOW_STATE_CHANGED)
    AppLockSvc->>LSM: isSessionUnlocked(targetPackage)?
    alt Session is already unlocked
        LSM-->>AppLockSvc: true
        AppLockSvc-->>TargetApp: Allow execution (no intervention)
    else Session is locked
        LSM-->>AppLockSvc: false
        AppLockSvc->>PM: getActiveProfile()
        AppLockSvc->>LSM: isAppGloballyBlocked(targetPackage)
        alt App is restricted in Profile or Master Blocklist
            AppLockSvc->>LockScreen: startActivity(LOCKED_APP_PACKAGE, Flags)
            AppLockSvc->>LogMgr: logEvent(successful = false)
            LockScreen->>User: Display "Oops! Access Denied"
            alt User presses "Go Back"
                User->>LockScreen: Tap "Go Back"
                LockScreen->>AndroidOS: startActivity(Intent.CATEGORY_HOME)
                LockScreen->>LockScreen: finish()
            else User authenticates as Admin
                User->>LockScreen: Tap "Are you admin?"
                LockScreen->>User: Show PIN Keypad / BiometricPrompt
                User->>LockScreen: Enter 6-digit PIN / Fingerprint
                LockScreen->>LSM: unlockSession(targetPackage)
                LockScreen->>LogMgr: logEvent(successful = true)
                LockScreen->>AndroidOS: bringAppToFront(targetPackage)
                LockScreen->>LockScreen: finish()
                TargetApp-->>User: Display Target Application
            end
        else App is not restricted
            AppLockSvc-->>TargetApp: Allow execution (no intervention)
        end
    end
```

---

## 9. Data Flow and API Interactions

### 9.1. Internal Data Flow Architecture
The application does not depend on an external remote web backend or cloud REST API. All data flows locally through Android IPC, intent extras, SharedPreferences, and internal managers.

```mermaid
graph LR
    UI[Jetpack Compose UI Screens] <-->|Domain Objects| Managers[ProfileManager / PinManager / ActivityLogManager]
    Managers <-->|JSON Serialization| Gson[Gson Converter]
    Gson <-->|Key-Value Strings| SharedPrefs[(Android SharedPreferences)]
    
    Services[Accessibility Services] -->|Background Log Events| LogMgr[ActivityLogManager]
    Services <-->|Query Rules| LSM[LockStateManager]
```

### 9.2. SharedPreferences Storage Schema

| Preference File Name | Key Name | Data Type | Payload Schema / Value |
|---|---|---|---|
| `lockee_prefs` | `pin_hash` | String | Hex-encoded SHA-256 hash of `salt + pin`. |
| `lockee_prefs` | `pin_salt` | String | Hex-encoded 16-byte random salt. |
| `lockee_prefs` | `is_dark_mode` | Boolean | `true` for dark theme, `false` for light theme. |
| `lockee_profile_prefs` | `profiles_list` | String (JSON) | `[{"name":"Work","lockedApps":[{"packageName":"...","appName":"..."}],"color":-16777216,"lastUsed":1710000000000}]` |
| `lockee_profile_prefs` | `active_profile_name`| String | Name of the currently active profile (or null if disabled). |
| `blocked_apps` | `apps` | String (JSON) | `[{"packageName":"...","appName":"..."}]` |
| `rate_limit_prefs` | `failed_attempts` | Int | Number of consecutive invalid PIN attempts (0-5). |
| `rate_limit_prefs` | `lockout_end_timestamp` | Long | Epoch timestamp (ms) indicating when lockout expires. |
| `lockee_activity_log_prefs`| `activity_log_list` | String (JSON) | `[{"profileName":"Work","appName":"WhatsApp","packageName":"com.whatsapp","timestamp":1710000000000,"successful":false}]` |

---

## 10. Database and Data Models

### 10.1. Active In-Memory & Serialized Models

#### 1. Profile Model ([Profile.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/model/Profile.kt))
```kotlin
data class Profile(
    val name: String,
    var lockedApps: List<LockedApp>,
    val color: Int = Color.Black.toArgb(),
    var lastUsed: Long = System.currentTimeMillis()
)

data class LockedApp(
    val packageName: String,
    val appName: String
)
```

#### 2. Activity Log Entry Model ([ActivityLogEntry.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/model/ActivityLogEntry.kt))
```kotlin
data class ActivityLogEntry(
    val profileName: String?,
    val appName: String,
    val packageName: String,
    val timestamp: Long,
    val successful: Boolean
)
```

#### 3. Protection State ([ProtectionState.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ProtectionState.kt))
```kotlin
object ProtectionState {
    var isAppInfoUnlocked: Boolean = false
}
```

#### 4. Cryptographic Blob ([EncryptedBlob.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/model/EncryptedBlob.kt))
```kotlin
data class EncryptedBlob(
    val ciphertext: ByteArray,
    val iv: ByteArray
)
```

### 10.2. Database Configuration (Room & SQLCipher Status)
In `app/build.gradle.kts`, Room `2.6.1` and SQLCipher `4.5.4` dependencies are included:
```kotlin
implementation("net.zetetic:android-database-sqlcipher:4.5.4")
implementation("androidx.sqlite:sqlite:2.2.0")
implementation("androidx.room:room-runtime:2.6.1")
kapt("androidx.room:room-compiler:2.6.1")
```
**Status:** Inapplicable in active runtime. There are no `@Entity`, `@Dao`, or `@Database` classes declared in the codebase. All persistence is currently handled via the SharedPreferences schemas defined above.

---

## 11. Original Base Code vs. Our Improvements

The table below documents the architectural evolution of the codebase from the initial base project to the current implementation, based on code comments, structural differences, manifest definitions, and unused artifacts.

| Component/File | Original Behavior | Current Behavior | Modification Type | Evidence | Impact |
|---|---|---|---|---|---|
| **Lock State Architecture** ([LockStateManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockStateManager.kt)) | Stored in `security/LockStateManager.kt` with a fixed 3-second grace period (`TEMP_PASS_DURATION = 3000L`). | Redesigned in root package with dynamic session management (`unlockSession`, `clearSession`), self-lock tracking (`lockeeUnlocked`), and global blocklist. | **Refactored / Optimized** | Dual classes exist; active classes import root `LockStateManager`; old version remains unreferenced in `security/`. | Eliminates app lock flickering; ensures session persists until user switches away. |
| **Terms & Conditions UI** ([TermsAndConditionsScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/TermsAndConditionsScreen.kt)) | Static non-scrollable column that overflowed on standard and compact screen dimensions. | Made column scrollable with vertical scrolling and balanced bottom spacer padding. | **Fixed** | Explicit comment: `// FIX 1: Make Column scrollable` (line 105) and `// Added space for padding` (line 136). | Prevents UI clipping and allows users to read complete legal terms. |
| **Material Icons Dependency** ([app/build.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/build.gradle.kts)) | Standard core icons only; lacked extended vector icons. | Integrated `androidx.compose.material:material-icons-extended`. | **Added** | Explicit comment: `// ADDED THIS LINE` (line 54). | Enabled icons: `SelectAll`, `SwapVert`, `DarkMode`, `LightMode`, `Palette`, `LibraryAdd`. |
| **Color Picker Integration** ([settings.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/settings.gradle.kts), [ProfileManagerScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ProfileManagerScreen.kt)) | Fixed color palettes or default dark gray. | Added JitPack repository and `skydoves:colorpicker-compose` for interactive HSV color wheel + brightness slider. | **Added** | Explicit comment: `//added the below part may remove` in `settings.gradle.kts` (line 16); imports in `ProfileManagerScreen.kt`. | Gives users complete freedom to customize profile identity colors. |
| **Application Splash Screen** ([MainActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/MainActivity.kt), [app/build.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/build.gradle.kts)) | Stub file `splashscreen.kt` existed without implementation. | Integrated `androidx.core:core-splashscreen:1.0.1` and invoked `installSplashScreen()` in `MainActivity`. | **Added** | `splashscreen.kt` is empty (3 lines); dependency added to gradle; `installSplashScreen()` in `MainActivity`. | Clean Android 12+ standard cold-start experience. |
| **Theming & Dark Mode** ([Theme.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/theme/Theme.kt)) | Light theme only. | Added full dark theme (`DarkColorScheme`) with dynamic runtime switching and SharedPreferences persistence (`ThemeManager`). | **Modified / Added** | Comment: `// 1. Light Scheme (Your Perfect Original)` (line 10); added `DarkColorScheme` and `ThemeManager`. | System-wide dark mode support with instant toggle in Settings. |
| **Self-Lock Mechanism** ([Lockee.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/Lockee.kt)) | App had no self-locking; closing and reopening bypassed authentication. | Added `LockeeApp : Application` with `ActivityLifecycleCallbacks` enforcing lock screen on resume. | **Added** | Dedicated application class registered in `AndroidManifest.xml` with active activity counter. | Prevents unauthorized modification of locked apps if device is handed over unlocked. |
| **Anti-Tampering Protection** ([AppInfoProtectorService.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppInfoProtectorService.kt)) | No protection against uninstallation or force-stop in Settings. | Added dedicated `AppInfoProtectorService` to intercept Android Settings app-info pages for "Lockee". | **Added** | Registered in `AndroidManifest.xml`; accessibility config in `res/xml/accessibility_service_config.xml`. | Stops bypass attacks via Settings > Apps > Lockee > Uninstall/Force Stop. |
| **Biometric & Rate Limiting** ([RateLimitManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/RateLimitManager.kt), [LockScreenActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockScreenActivity.kt)) | Simple PIN verification without rate limiting or biometric fallback. | Added 5-attempt threshold with 30s lockout and AndroidX BiometricPrompt integration. | **Added / Optimized** | Dedicated `RateLimitManager`; BiometricPrompt callbacks in `LockScreenActivity`. | Protects against brute-force attacks and offers convenient biometric unlock. |
| **Bulk App Selection** ([AppListActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppListActivity.kt)) | Manual single-item checkbox toggling. | Added "All", "None", and "Invert" buttons, real-time search filter, and discard confirmation dialog. | **Added** | Implementations in `AppListActivity.kt` lines 182-221; `DiscardChangesDialog` composable. | Improves UX when managing large numbers of installed apps. |
| **Activity Audit Logging** ([ActivityLogManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/ActivityLogManager.kt), [ActivityLogsScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ActivityLogsScreen.kt)) | No record of access attempts. | Full event logging with app name, timestamp, active profile, and success/failure cards. | **Added** | Dedicated manager, model, activity, and screen; coroutine dispatch from `AppLockService`. | Full audit trail of snooping attempts. |
| **Cryptographic Storage (Room / SQLCipher / Keystore)** | Dependencies included in Gradle; `SecureKeyManager.kt` and `EncrytionUtil.kt` created. | Never integrated into the runtime storage layer; models stored as plain JSON in SharedPreferences. | **Uncertain / Dormant** | Dependencies in `build.gradle.kts`; `SecureKeyManager` references alias `"abhinithwoona"`, never called. | Code dead weight; security opportunity for future encrypted SQLite migration. |

---

## 12. New Features and Enhancements

1. **Dual-Mode Lock Screen Barrier:** Casual snooper sees an impenetrable "Oops! Access Denied" card, while the administrator can tap "Are you admin?" to reveal the PIN keypad and biometric prompt.
2. **Dynamic Profile Switching:** One-click toggle switch between profiles, updating locking rules in real time.
3. **HSV Color Wheel Customization:** Complete color picker for custom profile styling.
4. **App Selector Search & Filter:** Real-time search across installed applications with bulk selection actions.
5. **Brute-Force Rate Limiting:** 5-attempt limit with a 30-second lockout timer.
6. **Activity Log Viewer:** Visual audit history with color-coded success/failure cards.
7. **System Anti-Tamper Service:** Node tree inspection preventing force-stop and uninstallation.

---

## 13. Bugs Fixed and Optimizations

1. **Terms & Conditions Overflow Bug:** The terms screen was originally static, cutting off content on smaller screens. Fixed by adding `.verticalScroll(rememberScrollState())` and bottom padding.
2. **Session Flickering Fix:** The original lock manager used a fragile 3-second grace window (`TEMP_PASS_DURATION = 3000L`). When an app took longer than 3 seconds to launch or open a dialog, it would re-trigger the lock screen. Replacing it with session-based tracking (`LockStateManager.isSessionUnlocked`) resolved the issue.
3. **Self-Lock Re-entrance Guard:** Added an explicit check (`activity !is LockScreenActivity`) in `LockeeApp` lifecycle callbacks to prevent the lock screen from infinitely launching itself.
4. **Unsaved App Changes Alert:** Added `DiscardChangesDialog` in `AppListActivity` to prevent accidental loss of selection changes on hardware back-press.
5. **Back-Button Security Loophole:** Handled `onBackPressedDispatcher` in `LockScreenActivity` to redirect users directly to the Android Home screen rather than returning to the protected app.

---

## 14. Current Implementation Status

| Feature / Area | Status | Notes |
|---|---|---|
| Core App Locking via Accessibility | **Production Ready** | Responsive foreground window detection and overlay. |
| PIN Authentication & Hashing | **Production Ready** | Salted SHA-256 with rate limiting. |
| Biometric Authentication | **Production Ready** | AndroidX `BiometricPrompt` with device credential fallback. |
| Profile Creation & Management | **Production Ready** | Full CRUD with HSV color customization. |
| Global Master Blocklist | **Production Ready** | Configurable via Settings screen. |
| Self-Lock Mechanism | **Production Ready** | Managed via `LockeeApp` application lifecycle callbacks. |
| Anti-Tamper Service | **Working (Heuristic)** | String-matching heuristic based on accessibility node text. |
| Activity Logging | **Production Ready** | JSON-backed audit log history. |
| Dark/Light Theme Switching | **Production Ready** | Custom theme manager with instant UI updates. |
| Clear App Data (Settings) | **Non-Functional** | Uses root shell command `pm clear` which fails on non-rooted devices. |
| SQLCipher / Room DB | **Dormant** | Libraries declared in Gradle but unused in source code. |
| Unit & Integration Tests | **Incomplete** | Only default sample test templates exist. |

---

## 15. Known Issues and Technical Limitations

### 15.1. Critical Functional Issues
1. **Unprivileged Shell Execution in `resetAppData()`:**
   - **Location:** [SettingsScreen.kt:L309-L316](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/SettingsScreen.kt#L309-L316)
   - **Code:** `Runtime.getRuntime().exec("pm clear $packageName")`
   - **Problem:** Normal Android apps do not have permission to execute `pm clear`. The call silently fails or throws a `SecurityException`.
   - **Recommended Fix:** Use `(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).clearApplicationUserData()`.

2. **Package Name Mismatch in Anti-Tamper Service:**
   - **Location:** [AppInfoProtectorService.kt:L19](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppInfoProtectorService.kt#L19)
   - **Code:** `if (packageName == "com.lockee.myapplication") return`
   - **Problem:** The app's `applicationId` defined in `build.gradle.kts` is `com.example.lockee`. If the accessibility event reports the application ID rather than the source namespace, this check will fail to match.
   - **Recommended Fix:** Compare against `applicationContext.packageName`.

3. **Hardcoded String Heuristic for Anti-Tampering:**
   - **Location:** [AppInfoProtectorService.kt:L45-L49](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppInfoProtectorService.kt#L45-L49)
   - **Problem:** Scans for English strings like `"Uninstall"`, `"Force stop"`, and `"Clear data"`. If the device language is set to Spanish, Hindi, French, or another language, the protection will not trigger.

### 15.2. Architecture & Code Quality Flaws
1. **Directory vs. Package Structure Disconnect:**
   All 19 UI screen and activity files are stored in `app/src/main/java/com/lockee/myapplication/ui/screens/profile/` on disk, but declare disparate packages (`.ui.screens.about`, `.ui.screens.menu`, `.ui.screens.settings`, `.ui.screens.activitylogs`, `.ui.screens.terms`, `.ui.screens.resetpin`). While legal in Kotlin, this causes confusion in file navigation.
2. **Dead / Superseded Code:**
   - [security/LockStateManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/LockStateManager.kt): Superseded by the root manager.
   - [SecureKeyManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/SecureKeyManager.kt) & [EncrytionUtil.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/EncrytionUtil.kt): AES GCM utilities never called.
   - [BlockScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/BlockScreen.kt): `MemeProvider` object never referenced.
   - [AppInfo.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/model/AppInfo.kt) & [splashscreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/splash/splashscreen.kt): 0-byte stub files.
3. **Duplicate Composable Implementation:**
   `EnableServiceCard` is declared in [EnableServiceCard.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/EnableServiceCard.kt) and re-declared with different styling in [ProfileScreen.kt:L361-L390](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ProfileScreen.kt#L361-L390).

---

## 16. Testing and Verification

### 16.1. Current Test Suite State
- **Unit Tests:** [ExampleUnitTest.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/test/java/com/lockee/myapplication/ExampleUnitTest.kt) contains only `assertEquals(4, 2 + 2)`.
- **Instrumented Tests:** [ExampleInstrumentedTest.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/androidTest/java/com/lockee/myapplication/ExampleInstrumentedTest.kt) contains only the default package name verification test.

### 16.2. How to Run Existing Tests
Execute via Gradle wrapper from the project root:

```bash
# Run local JVM unit tests
./gradlew test

# Run instrumented tests on an attached device or emulator
./gradlew connectedAndroidTest
```

### 16.3. Recommended Test Suite Additions
1. **`PinManagerTest`:** Validate salting entropy, SHA-256 hash generation, and negative verification on incorrect inputs.
2. **`RateLimitManagerTest`:** Verify failed-attempt increments, lockout threshold triggers at 5 attempts, and timer calculation accuracy.
3. **`LockStateManagerTest`:** Test session lifecycle (`unlockSession`, `clearSession`, `clearAllSessions`) and self-lock state toggles.
4. **`ProfileManagerTest`:** Test profile CRUD operations and JSON serialization consistency.

---

## 17. Installation and Setup Instructions

### Prerequisites
1. **JDK:** Java Development Kit version 17 or 21 (configured for Gradle compatibility).
2. **Android Studio:** Android Studio Hedgehog (2023.1.1) or Ladybug (2024.2+) recommended.
3. **Android SDK:**
   - Android SDK Platform 34 (API Level 34).
   - Android SDK Build-Tools 34.0.0.

### Environment Setup
1. Clone or extract the project to your local directory.
2. Ensure `local.properties` exists in the project root with the path to your Android SDK:
   ```properties
   sdk.dir=C\:\\Users\\<YourUser>\\AppData\\Local\\Android\\Sdk
   ```
3. Sync Gradle dependencies:
   ```bash
   ./gradlew --refresh-dependencies
   ```

---

## 18. How to Run the Project

### Building from Command Line
```bash
# Assemble Debug APK
./gradlew assembleDebug

# Output APK path:
# app/build/outputs/apk/debug/app-debug.apk
```

### Installing onto a Device / Emulator
```bash
# Ensure device is connected via ADB
adb devices

# Install APK
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Required Device Permissions Setup
After installing Lockee on a physical device or emulator, grant the required system accessibility permissions:
1. Open Android **Settings > Accessibility**.
2. Locate and toggle **ON**:
   - **Lockee Accessibility Services** (powers `AppLockService`).
   - **Lockee Application Protection Services** (powers `AppInfoProtectorService`).
3. If on Android 13+, navigate to **App Info > Lockee > Three dots (top right) > Allow restricted settings** before enabling accessibility services.

---

## 19. Important Configuration and Environment Variables

### Build Configurations ([app/build.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/build.gradle.kts))
- **`compileSdk = 34`**: Target compilation against Android 14 APIs.
- **`minSdk = 26`**: Supports Android 8.0 Oreo and above (ensuring modern Java 8+ / crypto API compatibility).
- **`targetSdk = 34`**: Adheres to modern Android background execution constraints.
- **`versionCode = 3`**, **`versionName = "1.2"`**: Current application release identifiers.
- **`jvmTarget = "17"`**: Kotlin JVM target compilation level.

### Maven Repositories ([settings.gradle.kts](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/settings.gradle.kts))
- `google()`: Android Jetpack, Compose, and core libraries.
- `mavenCentral()`: Gson and open-source JVM components.
- `https://www.zetetic.net/maven`: SQLCipher library repository.
- `https://jitpack.io`: Skydoves ColorPicker Compose repository.

---

## 20. Dependencies and Integrations

```mermaid
graph TD
    App[Lockee Application Module] --> Compose[Jetpack Compose & Material 3]
    App --> Biometric[AndroidX Biometric]
    App --> SecurityCrypto[AndroidX Security Crypto]
    App --> SplashScreen[AndroidX Core SplashScreen]
    App --> Gson[Google Gson]
    App --> ColorPicker[Skydoves ColorPicker Compose]
    App --> Accompanist[Accompanist DrawablePainter]
    App -.->|Dormant| Room[AndroidX Room]
    App -.->|Dormant| SQLCipher[Zetetic SQLCipher]
```

---

## 21. Security and Performance Considerations

### Security Strengths
- **Cryptographic PIN Storage:** Uses salted SHA-256 (`SecureRandom` + `MessageDigest`) rather than storing passcodes in plaintext.
- **Hardware-Backed Biometrics:** Interfaces with Android's secure hardware keystore (`BiometricPrompt`) without handling raw biometric templates.
- **Brute-Force Rate Limiting:** Enforces progressive lockout delays after 5 failed attempts.
- **Overlay Window Flags:** Uses `FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS` and `FLAG_ACTIVITY_CLEAR_TOP` to prevent lock screen snapshots from leaking in Android's recent apps switcher.

### Performance Profile
- **Event-Driven vs. Polling:** Uses `AccessibilityService` events rather than a polling background loop, keeping CPU wakeups and battery consumption minimal.
- **Asynchronous Disk I/O:** Audit log writes run on `Dispatchers.IO` in a coroutine to avoid blocking the main UI thread during window transitions.
- **Drawables & Bitmaps:** Uses Accompanist `DrawablePainter` and cached bitmaps for rendering installed application icons, avoiding repetitive IPC queries to `PackageManager`.

---

## 22. Risks, Limitations, and Future Improvements

### Technical Risks
- **Accessibility Service Revocation:** If the user disables Accessibility permissions in Settings or OS battery optimizations kill the background service, app interception stops functioning.
- **Anti-Tampering Localization:** String-matching in `AppInfoProtectorService` only matches English labels. Non-English device configurations bypass the anti-tamper check.

### Recommended Future Improvements
1. **Migrate to Encrypted SQLite (Room + SQLCipher):** Activate the included SQLCipher dependency to encrypt profiles and activity logs at rest.
2. **Fix `resetAppData()`:** Replace `Runtime.getRuntime().exec("pm clear ...")` with `ActivityManager.clearApplicationUserData()`.
3. **Clean Up Dead Code:** Remove unused `security/LockStateManager.kt`, `SecureKeyManager.kt`, `EncrytionUtil.kt`, and `MemeProvider`.
4. **Organize Directory Structure:** Move activities into subdirectories that match their declared package names.
5. **Localization for Anti-Tampering:** Match view element IDs (e.g., `com.android.settings:id/button1_negative`) rather than localized text strings to protect across all device languages.

---

## 23. Glossary of Important Technical Terms

- **AccessibilityService:** An Android framework service intended to assist users with disabilities, utilized here for real-time window state inspection.
- **BOM (Bill of Materials):** A Maven/Gradle convention that maps library versions across an entire dependency family (e.g., Compose BOM) to ensure compatibility.
- **BiometricPrompt:** Android system UI dialog that authenticates users via fingerprint, face unlock, or device PIN/pattern.
- **Salted SHA-256:** A one-way cryptographic hash function combined with a unique random byte sequence (salt) to prevent rainbow table attacks.
- **Task Affinity:** An Android manifest attribute determining which task an activity belongs to; clearing it prevents the lock screen from attaching to the locked app's back stack.
- **Window State Changed (`TYPE_WINDOW_STATE_CHANGED`):** An accessibility event triggered whenever a window or activity moves to the foreground.

---

## 24. Key Files to Read Before Contributing

To quickly understand the project before making code changes, read these files in order:

1. **[app/src/main/AndroidManifest.xml](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/AndroidManifest.xml):** Declares all activities, background accessibility services, and intent filters.
2. **[Lockee.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/Lockee.kt):** Application lifecycle observer enforcing self-lock protection.
3. **[AppLockService.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/AppLockService.kt):** Core app locking engine that intercepts foreground application transitions.
4. **[LockStateManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockStateManager.kt):** Coordinates session unlock state and global blocklist data.
5. **[LockScreenActivity.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/LockScreenActivity.kt):** Lock screen overlay handling PIN input, biometric authentication, and app restoration.
6. **[ProfileManager.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/security/ProfileManager.kt):** Profile persistence engine.
7. **[ProfileScreen.kt](file:///c:/Users/ADITYA%20KUMAR/OneDrive/Desktop/LockeeApp-master/app/src/main/java/com/lockee/myapplication/ui/screens/profile/ProfileScreen.kt):** Primary dashboard UI for creating and activating profiles.

---

## 25. Evidence and Confidence Notes

### Methodology & Evidence Chain
- **Git Metadata:** The project folder is named `LockeeApp-master` and does not contain a `.git` metadata folder (`fatal: not a git repository`). All base-vs-improvement analysis is derived directly from internal source code evidence, inline comments, package discrepancies, and unused artifacts.
- **Code Comments as Direct Evidence:**
  - `settings.gradle.kts:L16`: `//added the below part may remove` (JitPack repository addition).
  - `app/build.gradle.kts:L54`: `// ADDED THIS LINE` (Material Icons Extended addition).
  - `TermsAndConditionsScreen.kt:L105`: `// FIX 1: Make Column scrollable` and `// Added space for padding` (L136).
  - `Theme.kt:L10`: `// 1. Light Scheme (Your Perfect Original)` (Dark scheme added).
- **Structural Duplication as Refactoring Evidence:**
  - `LockStateManager.kt` exists both in `com.lockee.myapplication` and `com.lockee.myapplication.security`. Cross-referencing imports confirmed all active code uses the root package version, proving that the security package version was the superseded original implementation.
  - `EnableServiceCard` exists as an independent file and as an inline composable in `ProfileScreen.kt`.
- **Dormant Code Identified:**
  - Room and SQLCipher libraries are declared in Gradle but never imported or utilized in source code.
  - `SecureKeyManager.kt` and `EncrytionUtil.kt` are fully defined but have 0 call sites across the project.
  - `AppInfo.kt` and `splashscreen.kt` are 0-byte stub files.
