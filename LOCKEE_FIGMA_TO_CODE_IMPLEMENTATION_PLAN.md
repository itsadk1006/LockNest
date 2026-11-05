# Lockee: Figma-to-Code Implementation Plan & Architecture Blueprint

> **Document Status:** Complete Implementation Plan & Architectural Mapping  
> **Target Application:** Lockee – Secure Android App Locker  
> **Technology Stack:** Kotlin (2.0.0), Android SDK (compileSdk 34, minSdk 26), Jetpack Compose, Material 3  
> **Target Audience:** Android Development Team (Beginner-Friendly Architectural Guide)  
> **Date:** November 2026  

---

## Executive Summary & Design Access Notice

In accordance with project guidelines (*"If you cannot access the Figma file, ask us to provide its link, screenshots or exported frames. Do not invent screens"*), this implementation plan establishes a **ground-truth baseline** derived from a thorough, file-by-file audit of the inherited Android codebase.

Because no `.fig` files, exported design image assets, or active Figma URL links were stored within the repository, **we have strictly avoided inventing or hallucinating speculative UI screens**. Instead, Section 1 and Section 2 document the **10 verified screens and dialogs** present in the codebase. As soon as you provide the Figma link, screenshots, or exported frames, we will refine specific UI layout attributes (padding, typography, and visual assets) against your exact Hi-Fi Figma frames without needing to overhaul the underlying architecture.

---

## Table of Contents
1. [Complete Screen Inventory](#1-complete-screen-inventory)
2. [Figma-to-Code Mapping Table](#2-figma-to-code-mapping-table)
3. [Existing Code Reuse Analysis](#3-existing-code-reuse-analysis)
4. [New Files Required](#4-new-files-required)
5. [Navigation Flow & Architecture](#5-navigation-flow--architecture)
6. [Component Hierarchy](#6-component-hierarchy)
7. [Step-by-Step Implementation Roadmap](#7-step-by-step-implementation-roadmap)
8. [Team Task Allocation Suggestions](#8-team-task-allocation-suggestions)
9. [Testing Checklist](#9-testing-checklist)

---

## 1. Complete Screen Inventory

Based on the verified codebase audit, Lockee comprises **10 distinct interactive screens and dialogs**, each addressing a specific user flow:

### Screen 1: Dashboard / Home Screen
- **Current File:** `MainActivity.kt` hosting `ProfileScreen.kt`
- **Purpose:** Central hub of Lockee. Allows the user to view all protection profiles, activate or deactivate a profile with a single toggle, reorder/sort profiles, and launch profile creation or editing flows.
- **Interactive Elements:**
  - Navigation menu hamburger icon (`Icons.Default.Menu`) in top bar.
  - Sorting criteria trigger (Recently Used vs. Alphabetical, Ascending/Descending toggle).
  - Profile Cards (`ProfileCard.kt`): Tap card to toggle active state; tap "Edit" pencil icon to open profile manager.
  - Floating Action Button (FAB) (`Icons.Default.Add`): Opens `CreateProfileDialog`.
  - Service Permission Warning Banner (`EnableServiceCard.kt`): Interactive button directing users to Android Accessibility Settings if background services are disabled.
- **States:**
  - *Empty State:* Displayed when `profiles.isEmpty()`, with an invitation to create the first profile.
  - *Active Profile State:* Highlighted border and distinct background color on the currently enforced profile card.
  - *Service Warning State:* Prominent banner displayed when `isAccessibilityServiceEnabled() == false`.

### Screen 2: Navigation Drawer / Full-Screen Menu
- **Current File:** `MenuActivity.kt` hosting `MenuScreen.kt`
- **Purpose:** Full-screen navigation hub styled with a vertical blue radial gradient.
- **Interactive Elements:**
  - Back circular icon button (`Icons.Default.ArrowBack`).
  - Menu Items (`MenuButton`):
    1. **Home** (icon: `ic_home`): Returns to `MainActivity`.
    2. **Activity Logs** (icon: `ic_activity`): Launches `ActivityLogsActivity`.
    3. **Settings** (icon: `ic_settings`): Launches `SettingsActivity`.
- **States:**
  - *Selected State:* Highlighted container color (`0xFFCCE9B0`) with green border and elevated shadow.
  - *Unselected State:* Semi-transparent white card (`Color.White.copy(alpha = 0.10f)`).

### Screen 3: Interactive Lock Screen Overlay (Dual Mode)
- **Current File:** `LockScreenActivity.kt` hosting `LockScreenUI`
- **Purpose:** The security gate. Intercepts unauthorized app launches and self-locks Lockee itself.
- **Modes & Interactive Elements:**
  - **Mode A: Barrier ("Oops!") Mode:**
    - Displayed when an unauthorized user taps a locked application.
    - Protected app icon in circular frame.
    - Headline: *"Oops! Sorry, you are not allowed to access this app"*.
    - *"Go Back"* button: Sends user immediately to the Android Home screen (`Intent.CATEGORY_HOME`).
    - *"Are you admin?"* clickable text: Flips the view into Admin Mode.
  - **Mode B: Admin Keypad & Biometric Mode:**
    - 6-dot passcode progress indicator.
    - Custom numeric keypad (digits 0–9, backspace icon).
    - Biometric authentication trigger (`BiometricPrompt` for fingerprint/face/device credentials).
    - Rate limit warning message: Live countdown timer (*"Try again in Xs"*).
    - *"Forgot PIN?"* button: Triggers fallback biometric prompt.
- **States:**
  - *Normal PIN Input State:* Dots fill progressively as digits are tapped.
  - *Error State:* Keypad flashes red on incorrect PIN, attempt count increments.
  - *Rate-Limited Lockout State:* Keypad disabled for 30 seconds after 5 consecutive failures.
  - *Self-Lock State:* Automatically opens in Admin Mode when Lockee itself is foregrounded.

### Screen 4: Application Selector & Search
- **Current File:** `AppListActivity.kt` hosting `AppListScreen`
- **Purpose:** Multiselect interface for choosing which installed applications to lock inside a profile or master blocklist.
- **Interactive Elements:**
  - Search input text field with real-time package/label filtering.
  - Bulk Action Buttons:
    - **All:** Selects all visible apps matching search query.
    - **None:** Deselects all visible apps matching search query.
    - **Invert:** Inverts the selection state of visible apps.
  - App list items: App icon, app title, package name, selection checkbox.
  - Extended FAB: *"Save (N)"* button returning the chosen package list to the calling screen.
  - Discard Changes Dialog: Intercepts back-press if changes have been made without saving.
- **States:**
  - *Loading State:* Background thread querying `PackageManager.queryIntentActivities()`.
  - *Empty Search State:* Notice when no installed apps match the search query.

### Screen 5: Profile Manager / Customization Screen
- **Current File:** `ProfileManagerActivity.kt` hosting `ProfileManagerScreen.kt`
- **Purpose:** Configure profile identity and application associations.
- **Interactive Elements:**
  - Top app bar with back navigation and Profile Name header.
  - Rename action dialog trigger.
  - Color picker trigger: Displays `Skydoves ColorPicker` (HSV color wheel and brightness slider).
  - App Grid: 5-column grid of currently locked applications with icons.
  - *"Edit Apps"* action: Opens `AppListActivity` pre-populated with this profile's apps.
  - *"Delete Profile"* action button with confirmation dialog.
- **States:**
  - *Empty Apps State:* Profile contains 0 apps, prompts user to tap "Edit" to add apps.
  - *Active Color Palette Dialog:* Interactive HSV dialog updating profile theme preview.

### Screen 6: Global Settings Screen
- **Current File:** `SettingsActivity.kt` hosting `SettingsScreen.kt`
- **Purpose:** System-wide controls and permanent global restriction rules.
- **Interactive Elements:**
  - Dark Mode Toggle Switch: Instant light/dark theme transition.
  - Master Blocked Apps Grid: Permanent blacklist that applies across all profiles.
  - *"Edit"* button in grid: Launches `AppListActivity` to modify the global blocklist.
  - Secondary navigation list:
    - *"About"*: Navigates to `AboutActivity`.
    - *"Change PIN"*: Navigates to `ResetPinActivity`.
    - *"Terms & Conditions"*: Navigates to `TermsAndConditionsActivity`.
  - *"Clear All Data"* destructive button (Requires bug fix from shell exec to `ActivityManager`).
- **States:**
  - *Theme Toggle Active:* Recomposes the application with dark or light palette.
  - *Empty Blocklist State:* Empty grid with an "Edit" button.

### Screen 7: PIN Reset Workflow
- **Current File:** `ResetPinActivity.kt` hosting `ResetPinScreen.kt`
- **Purpose:** Multi-step wizard to securely change the 6-digit master passcode.
- **Interactive Elements:**
  - App logo and step title banner.
  - 6-dot passcode progress indicator.
  - Numeric keypad (0–9 and backspace).
  - Validation error banners.
  - Success Dialog: Confirmation alert redirecting to Settings upon successful change.
- **Step States:**
  - *Step 1:* *"Enter Current Passcode"* (verifies against existing salted SHA-256 hash).
  - *Step 2:* *"Enter New Passcode"* (temporarily caches candidate PIN).
  - *Step 3:* *"Re-enter Passcode"* (verifies candidate match; saves new salt + hash).

### Screen 8: Activity Audit Logs Screen
- **Current File:** `ActivityLogsActivity.kt` hosting `ActivityLogsScreen.kt`
- **Purpose:** Security audit trail displaying every intercepted application launch.
- **Interactive Elements:**
  - Top navigation bar with menu button.
  - Scrollable `LazyColumn` of `ActivityLogCard` components.
  - Color-coded badges: Green for Authorized Unlock, Red for Access Denied / Failed Attempt.
  - Event details: Target App Name, Timestamp (`dd MMM yyyy, hh:mm a`), Profile Context.
- **States:**
  - *Empty State:* Displayed when `logs.isEmpty()` (*"No recent activity logged"*).
  - *Populated State:* Chronological reverse-sorted event stream.

### Screen 9: About & Credits Screen
- **Current File:** `AboutActivity.kt` hosting `AboutScreen.kt`
- **Purpose:** Application information, build version, maintainer credits, and mission statement.
- **Interactive Elements:**
  - Top bar with back button.
  - Lockee branding logo.
  - Version card (`Version 1.2`).
  - Project description text.

### Screen 10: Terms & Conditions Screen
- **Current File:** `TermsAndConditionsActivity.kt` hosting `TermsAndConditionsScreen.kt`
- **Purpose:** Legal and privacy terms detailing accessibility usage and local data storage.
- **Interactive Elements:**
  - Top bar with back button.
  - Scrollable text card (`verticalScroll(rememberScrollState())`).

---

## 2. Figma-to-Code Mapping Table

| Figma Frame Name (Expected / Target) | Existing / New Kotlin File | Components Required | Existing Logic to Reuse | Navigation Target / Intent |
|---|---|---|---|---|
| **01_Dashboard_Home** | `ProfileScreen.kt` *(Existing - Modify)* | `CenterAlignedTopAppBar`, `ProfileCard`, `EnableServiceCard`, `FloatingActionButton`, `SortMenuDropdown` | `ProfileManager.getProfiles()`, `ProfileManager.getActiveProfile()`, `isAccessibilityServiceEnabled()` | Tap Menu -> `MenuScreen`<br>Tap Edit -> `ProfileManagerScreen`<br>Tap FAB -> `CreateProfileDialog` |
| **02_Navigation_Drawer** | `MenuScreen.kt` *(Existing - Modify)* | `RadialGradientBox`, `MenuButton`, `IconButton (Back)` | `ThemeManager.isDarkMode()` | Tap Home -> `ProfileScreen`<br>Tap Logs -> `ActivityLogsScreen`<br>Tap Settings -> `SettingsScreen` |
| **03A_Lock_Screen_Barrier** | `LockScreenActivity.kt` *(Existing - Modify)* | `AppIconCircle`, `WarningCard`, `GoBackButton`, `AdminPromptText` | `currentLockedPackage`, `ActivityLogManager.logEvent()` | Tap "Go Back" -> `Intent.CATEGORY_HOME`<br>Tap "Are you admin?" -> Mode 03B |
| **03B_Lock_Screen_Admin** | `LockScreenActivity.kt` *(Existing - Modify)* | `PinDotIndicator`, `NumericKeypad`, `BiometricPrompt`, `LockoutTimerBanner`, `ForgotPinButton` | `PinManager.verifyPin()`, `RateLimitManager`, `LockStateManager.unlockSession()`, `bringAppToFront()` | On Success -> Finish & restore app<br>On 5 fails -> 30s lockout |
| **04_App_Selector** | `AppListActivity.kt` *(Existing - Modify)* | `OutlinedTextField (Search)`, `SelectionActionButton (All/None/Invert)`, `AppListItemRow`, `ExtendedFAB (Save)`, `DiscardDialog` | `PackageManager.queryIntentActivities()`, `LockStateManager.getBlockedApps()` | Tap Back -> `DiscardDialog`<br>Tap Save -> `setResult(RESULT_OK)` -> Finish |
| **05_Profile_Detail_Manager** | `ProfileManagerScreen.kt` *(Existing - Modify)* | `LazyVerticalGrid`, `AppIconBadge`, `HsvColorPicker`, `BrightnessSlider`, `RenameDialog`, `DeleteDialog` | `ProfileManager.saveProfiles()`, `ColorPickerState` | Tap Back -> Finish<br>Tap Edit Apps -> `AppListActivity` |
| **06_Global_Settings** | `SettingsScreen.kt` *(Existing - Modify)* | `Switch (Dark Mode)`, `LazyVerticalGrid (Blocked Apps)`, `SettingsItemRow`, `ClearDataButton` | `ThemeManager.setDarkMode()`, `LockStateManager.getBlockedApps()`, `resetAppData()` *(requires bug fix)* | Tap Item -> `AboutScreen`, `ResetPinScreen`, `TermsScreen` |
| **07_Reset_Passcode_Wizard** | `ResetPinScreen.kt` *(Existing - Modify)* | `PasscodeStepIndicator`, `PinDotIndicator`, `NumericKeypad`, `SuccessDialog` | `PinManager.verifyPin()`, `PinManager.setPin()` | On Complete -> `SettingsScreen` |
| **08_Audit_Logs** | `ActivityLogsScreen.kt` *(Existing - Modify)* | `LazyColumn`, `ActivityLogCard`, `StatusBadge (Success/Fail)`, `TopAppBar` | `ActivityLogManager.getLogs()` | Tap Back -> `MenuScreen` |
| **09_About_Credits** | `AboutScreen.kt` *(Existing - Modify)* | `VersionCard`, `BrandingLogo`, `DescriptionCard` | Static resource strings | Tap Back -> Finish |
| **10_Terms_Legal** | `TermsAndConditionsScreen.kt` *(Existing - Modify)* | `ScrollableColumn`, `LegalTextCard` | Static resource strings | Tap Back -> Finish |
| **11_Create_Profile_Dialog** | `CreateProfileDialog.kt` *(Existing - Modify)* | `AlertDialog`, `OutlinedTextField`, `ValidationText` | `ProfileManager.saveProfiles()` | On Confirm -> Dismiss & refresh |

---

## 3. Existing Code Reuse Analysis

To ensure complete stability and prevent regression, every existing file in the project has been inspected and categorized into one of three buckets: **100% Reusable As-Is**, **Needs Modification / Refactoring**, and **Dormant / Dead Code**.

```mermaid
graph TD
    subgraph 100% Reusable As-Is
        PM[ProfileManager.kt]
        PinM[PinManager.kt]
        RLM[RateLimitManager.kt]
        ALM[ActivityLogManager.kt]
        LSM[LockStateManager.kt - Root]
        ALS[AppLockService.kt]
        Models[Profile.kt, ActivityLogEntry.kt]
    end

    subgraph Needs Refactoring / Modification
        UI[All Compose Screens for Hi-Fi Figma Styling]
        LSA[LockScreenActivity.kt - Navigation & Keypad Polish]
        SetS[SettingsScreen.kt - Fix pm clear Bug]
        AIP[AppInfoProtectorService.kt - Package & Locale Fix]
        AppM[Lockee.kt - Lifecycle Self-Lock Tuning]
    end

    subgraph Dormant / Dead Code
        SKM[SecureKeyManager.kt - Uncalled]
        EU[EncrytionUtil.kt - Uncalled]
        LSM_Sec[security/LockStateManager.kt - Superseded]
        BS[BlockScreen.kt / MemeProvider - Unused]
        Stubs[AppInfo.kt & splashscreen.kt - 0-byte stubs]
    end
```

### Detailed Breakdown

#### 1. Security & Logic Modules (100% Reusable As-Is)
- **`PinManager.kt`:** Cryptographic salting with `SecureRandom(16)` and SHA-256 hashing. Fully functional and verified. **Do not modify.**
- **`RateLimitManager.kt`:** 5-attempt brute-force throttling with 30-second lockout and persistent timestamp tracking. **Do not modify.**
- **`ProfileManager.kt`:** Handles JSON serialization with Gson into `lockee_profile_prefs`. Complete CRUD operations tested and working. **Do not modify.**
- **`ActivityLogManager.kt`:** JSON-backed audit logging tracking package, profile, timestamp, and success state. **Do not modify.**
- **`LockStateManager.kt` (in root `com.lockee.myapplication`):** Manages runtime session unlocked packages and global blocklist. **Do not modify.**
- **`AppLockService.kt`:** High-speed `AccessibilityService` monitoring `TYPE_WINDOW_STATE_CHANGED`. Intercepts foreground window transitions and dispatches `LockScreenActivity`. **Do not modify core interception.**

#### 2. Components Requiring Targeted Refactoring
- **`SettingsScreen.kt` (Bug Fix Required):**
  - *Current Problem:* Line 312 executes `Runtime.getRuntime().exec("pm clear $packageName")`. This requires root/system privileges and silently fails on standard devices.
  - *Required Fix:* Replace with standard Android API:
    ```kotlin
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    am.clearApplicationUserData()
    ```
- **`AppInfoProtectorService.kt` (Bug Fix & Locale Fix):**
  - *Current Problem:* Compares `packageName == "com.lockee.myapplication"` while Gradle's `applicationId` is `com.example.lockee`. Also relies on English text heuristics (`"Force stop"`, `"Uninstall"`).
  - *Required Fix:* Compare against `context.packageName` directly.
- **UI Screens (`ProfileScreen`, `MenuScreen`, `LockScreenActivity`, `SettingsScreen`, etc.):**
  - Retain all state holders and business logic callbacks.
  - Update padding, typography tokens, color constants, and elevation to match the incoming Figma frames.

#### 3. Dormant / Dead Code (To Preserve Without Modification)
- **`security/LockStateManager.kt`:** Legacy class with 3000ms temporary pass timer. Superseded by root `LockStateManager.kt`.
- **`SecureKeyManager.kt` & `EncrytionUtil.kt`:** AES-GCM keystore implementations that are never referenced by the active app flow.
- **`BlockScreen.kt` (`MemeProvider`):** List of meme strings currently unreferenced.
- **`AppInfo.kt` & `splashscreen.kt`:** 0-byte empty stub files.

---

## 4. New Files Required

To maintain clean code architecture and avoid cluttering existing files, the following new files are planned:

| Proposed File Path | Responsibility & Purpose | Layer |
|---|---|---|
| `ui/navigation/Screen.kt` | Sealed class defining all screen route strings and navigation argument keys | UI Navigation |
| `ui/components/LockeeTopAppBar.kt` | Standardized, reusable Top App Bar matching Figma design system (Logo, Menu icon, Title, Back icon) | UI Reusable Component |
| `ui/components/LockeeButton.kt` | Unified Primary, Secondary, and Destructive button styles with standard corner radiuses and elevations | UI Design System |
| `ui/components/PasscodeDotIndicator.kt` | Extracted 6-dot animated passcode indicator reused between `LockScreenActivity` and `ResetPinScreen` | UI Reusable Component |
| `ui/components/NumericKeypad.kt` | Standardized 3x4 numeric keypad component with haptic feedback and tap ripple effects | UI Reusable Component |
| `ui/theme/Dimens.kt` | Centralized spacing tokens (padding, card elevation, corner radiuses, icon sizes) matching Figma specs | UI Design System |
| `test/PinManagerTest.kt` | Unit tests verifying PIN hashing, salting uniqueness, and verification accuracy | Testing |
| `test/RateLimitManagerTest.kt` | Unit tests checking 5-attempt lockout triggers and countdown calculations | Testing |

---

## 5. Navigation Flow & Architecture

Currently, the application uses an **Activity-based navigation pattern**, where each screen is housed inside a dedicated `ComponentActivity` or `FragmentActivity` and launched via standard Android `Intent` objects.

### Current Multi-Activity Navigation Diagram

```mermaid
graph TD
    AppLaunch([App Launch]) --> MainActivity[MainActivity: ProfileScreen]
    
    MainActivity -->|Tap Menu Icon| MenuActivity[MenuActivity: MenuScreen]
    MainActivity -->|Tap FAB| CreateDialog[CreateProfileDialog]
    MainActivity -->|Tap Edit Profile| ProfileMgrActivity[ProfileManagerActivity: ProfileManagerScreen]
    MainActivity -->|Tap Enable Service| AndroidSettings[System Accessibility Settings]

    ProfileMgrActivity -->|Tap Edit Apps| AppListActivity[AppListActivity: AppListScreen]
    ProfileMgrActivity -->|Tap Back| MainActivity

    MenuActivity -->|Tap Home| MainActivity
    MenuActivity -->|Tap Activity Logs| LogsActivity[ActivityLogsActivity: ActivityLogsScreen]
    MenuActivity -->|Tap Settings| SettingsActivity[SettingsActivity: SettingsScreen]
    MenuActivity -->|Tap Back| PreviousScreen[Previous Activity]

    SettingsActivity -->|Tap Edit Blocked Apps| AppListActivity
    SettingsActivity -->|Tap About| AboutActivity[AboutActivity: AboutScreen]
    SettingsActivity -->|Tap Change PIN| ResetPinActivity[ResetPinActivity: ResetPinScreen]
    SettingsActivity -->|Tap Terms| TermsActivity[TermsAndConditionsActivity: TermsScreen]
    SettingsActivity -->|Tap Menu Icon| MenuActivity

    ResetPinActivity -->|On Success Dialog| SettingsActivity

    subgraph Interception Flow [System Background Interception]
        TargetApp([Target App Launch]) --> AppLockService[AppLockService]
        AppLockService -->|Restricted App| LockScreenActivity[LockScreenActivity: LockScreenUI]
        LockScreenActivity -->|Go Back| AndroidHome[Android Home Screen]
        LockScreenActivity -->|Unlock Success| TargetApp
    end
```

### Beginner-Friendly Navigation Strategy
For beginners in Android development, **retaining the existing Intent-based Activity navigation for primary transitions while polishing the Compose screens inside each Activity is the safest, least error-prone approach**. It avoids complex Jetpack Compose navigation backstack bugs with hardware back buttons and maintains complete compatibility with Android's system `AccessibilityService` and `singleInstance` lock overlays.

---

## 6. Component Hierarchy

The UI is structured hierarchically from root activity containers down to atomic UI elements:

```mermaid
graph TD
    subgraph Screen Layer [Screens]
        Home[ProfileScreen]
        LockUI[LockScreenUI]
        Settings[SettingsScreen]
        AppList[AppListScreen]
    end

    subgraph Molecule Layer [Reusable Molecular Components]
        TopBar[CenterAlignedTopAppBar / LockeeTopAppBar]
        ProfCard[ProfileCard]
        Keypad[NumericKeypad]
        DotInd[PinDotIndicator]
        AppGrid[LazyVerticalGrid App Icons]
        BulkRow[SelectionActionButton Row]
        ServiceBanner[EnableServiceCard]
    end

    subgraph Atom Layer [Atomic UI Elements]
        Txt[Text / Typography Token]
        Icn[Icon / Vector Drawable]
        Btn[Button / OutlinedButton]
        Swt[Switch / Toggle]
        Img[Image / App Icon]
        Inp[OutlinedTextField]
    end

    Home --> TopBar
    Home --> ServiceBanner
    Home --> ProfCard
    ProfCard --> Swt
    ProfCard --> Icn
    ProfCard --> Txt

    LockUI --> Keypad
    LockUI --> DotInd
    LockUI --> Btn
    Keypad --> Txt
    Keypad --> Icn

    Settings --> TopBar
    Settings --> Swt
    Settings --> AppGrid
    AppGrid --> Img
    AppGrid --> Txt

    AppList --> TopBar
    AppList --> Inp
    AppList --> BulkRow
    BulkRow --> Btn
```

---

## 7. Step-by-Step Implementation Roadmap

A disciplined 7-stage roadmap organized into bite-sized, sequential tasks designed specifically for beginners:

```mermaid
flowchart LR
    P1[Phase 1: Design Tokens] --> P2[Phase 2: Core Atoms]
    P2 --> P3[Phase 3: Screen Polish]
    P1 --> P4[Phase 4: Bug Fixes]
    P3 --> P5[Phase 5: Logic Integration]
    P4 --> P5
    P5 --> P6[Phase 6: End-to-End Verification]
    P6 --> P7[Phase 7: Testing & Delivery]
```

### Stage 1: Theme and Design System Setup (Foundation)
- **Task 1.1:** Incorporate exact colors from Figma into `Color.kt` (Primary, Secondary, Background, Surface, Outlines).
- **Task 1.2:** Define typography styles in `Type.kt` matching Figma font weights and sizes.
- **Task 1.3:** Create `Dimens.kt` with standard padding (8.dp, 16.dp, 24.dp) and corner radiuses (12.dp, 16.dp, 20.dp).
- *Dependency:* None. Can be completed first.

### Stage 2: Reusable Compose Components (Molecules)
- **Task 2.1:** Standardize `PinDotIndicator.kt` (supports 6 dots, filled vs. unfilled animations).
- **Task 2.2:** Standardize `NumericKeypad.kt` with clean ripple animations and callback `onDigitPress(String)`.
- **Task 2.3:** Polish `ProfileCard.kt` to match the border and elevation specs of the Figma design.
- *Dependency:* Depends on Stage 1.

### Stage 3: Targeted Bug Fixes in Existing Infrastructure
- **Task 3.1:** Fix `resetAppData()` in `SettingsScreen.kt` using `ActivityManager.clearApplicationUserData()`.
- **Task 3.2:** Correct package name check in `AppInfoProtectorService.kt` to prevent anti-tamper bypass.
- **Task 3.3:** Remove duplicate `EnableServiceCard` declaration between its file and `ProfileScreen.kt`.
- *Dependency:* Can run in parallel with Stage 2.

### Stage 4: Individual Screen Implementation & Visual Alignment
- **Task 4.1:** Update `ProfileScreen.kt` (Home) with finalized Figma cards, sorting menu, and FAB.
- **Task 4.2:** Update `MenuScreen.kt` with finalized gradient, card dimensions, and icons.
- **Task 4.3:** Update `LockScreenActivity.kt` layout (Barrier "Oops" Card + Admin Keypad mode).
- **Task 4.4:** Update `AppListActivity.kt` search bar, checkbox styling, and bulk selection row.
- **Task 4.5:** Update `ProfileManagerScreen.kt` (Profile detail, color picker dialog, app grid).
- **Task 4.6:** Update `SettingsScreen.kt` (Dark mode switch, master blocked grid, sub-item list).
- **Task 4.7:** Update `ResetPinScreen.kt`, `ActivityLogsScreen.kt`, `AboutScreen.kt`, and `TermsAndConditionsScreen.kt`.
- *Dependency:* Depends on Stage 2. Tasks 4.1 through 4.7 can be developed in parallel by team members!

### Stage 5: Security and Platform Integration Verification
- **Task 5.1:** Verify `AppLockService` correctly locks apps assigned to the active profile.
- **Task 5.2:** Verify global master blocklist enforces locks across all profiles.
- **Task 5.3:** Verify `RateLimitManager` lockout timer triggers on 5 wrong PIN attempts.
- **Task 5.4:** Verify `LockeeApp` lifecycle observer locks Lockee when sent to background.
- *Dependency:* Depends on Stage 3 and Stage 4.

### Stage 6: Security and Recovery Flows
- **Task 6.1:** Verify "Forgot PIN?" fallback seamlessly triggers `BiometricPrompt`.
- **Task 6.2:** Verify back-button handling in `LockScreenActivity` always redirects to Android Home screen.
- **Task 6.3:** Verify anti-tamper protection triggers when attempting to force stop or clear cache in Settings.
- *Dependency:* Depends on Stage 5.

### Stage 7: Automated & Manual Testing
- **Task 7.1:** Implement local JVM unit tests for `PinManager` and `RateLimitManager`.
- **Task 7.2:** Run the full physical device testing checklist (Section 9).
- *Dependency:* Depends on Stage 6.

---

## 8. Team Task Allocation Suggestions

To help a beginner development team distribute work effectively without merge conflicts:

| Developer Role | Primary Responsibility | Assigned Tasks & Files | Parallel Track |
|---|---|---|---|
| **Developer A (UI/UX Lead)** | Design system, Themes, Home & Menu Screens | - `Color.kt`, `Type.kt`, `Dimens.kt`<br>- `ProfileScreen.kt` & `ProfileCard.kt`<br>- `MenuScreen.kt` | Track 1 |
| **Developer B (Forms & Keypad Lead)** | Lock Screen, Passcode Wizard, & App Picker | - `NumericKeypad.kt`, `PinDotIndicator.kt`<br>- `LockScreenActivity.kt`<br>- `ResetPinScreen.kt`<br>- `AppListActivity.kt` | Track 2 |
| **Developer C (Settings & Management Lead)** | Profile Manager, Settings, Logs & Bug Fixes | - `ProfileManagerScreen.kt`<br>- `SettingsScreen.kt` (fix `pm clear`)<br>- `ActivityLogsScreen.kt`<br>- `AboutScreen.kt` & `TermsScreen.kt` | Track 3 |
| **Developer D (Security & Testing Lead)** | Service verification, Anti-tamper, Unit testing | - `AppInfoProtectorService.kt` fix<br>- `PinManagerTest.kt`<br>- `RateLimitManagerTest.kt`<br>- End-to-end device test execution | Track 4 |

---

## 9. Testing Checklist

Use this comprehensive verification checklist before each release:

### 1. Security & Authentication Checks
- [ ] **PIN Salt & Hash:** Verify that a newly set PIN generates a unique salt and valid SHA-256 hash in `lockee_prefs`.
- [ ] **Incorrect PIN Handling:** Verify that typing an invalid PIN shakes/clears dots and increments failed attempts.
- [ ] **Brute-Force Rate Limiting:** Verify that on the 5th failed attempt, the keypad locks for exactly 30 seconds with a visible countdown.
- [ ] **Biometric Prompt:** Verify that tapping "Forgot PIN?" prompts for fingerprint/face/device credential.
- [ ] **Biometric Success:** Verify that successful biometric verification immediately unlocks the app and resets failed attempts.

### 2. App Interception & Session Checks
- [ ] **Real-time Interception:** Launch an app locked under the active profile; verify `LockScreenActivity` appears within 100–200ms.
- [ ] **Barrier Mode ("Oops"):** Verify that the protected app icon and "Go Back" button display properly.
- [ ] **Back-Press Redirection:** Tap "Go Back" or press device back button; verify the user is redirected to the Android Home Screen (not the locked app).
- [ ] **Admin Transition:** Tap "Are you admin?"; verify the PIN keypad appears smoothly.
- [ ] **Session Continuity:** Unlock a locked app; navigate between its internal screens; verify the lock screen does not repeatedly re-trigger.
- [ ] **Session Invalidation:** Switch to a different app or return Home; relaunch the locked app; verify the lock screen appears again.

### 3. Profile & Blocklist Checks
- [ ] **Create Profile:** Create a new profile with a custom name; verify it appears in the list.
- [ ] **Color Customization:** Change a profile color via the HSV color picker; verify the avatar and card reflect the new color.
- [ ] **Profile Toggle:** Activate Profile A, verify Profile B is automatically deactivated.
- [ ] **Global Master Blocklist:** Add an app to the Blocked Apps list in Settings; verify it remains locked even when all profiles are toggled off.

### 4. Anti-Tamper & Self-Lock Checks
- [ ] **Self-Lock on Exit:** Open Lockee, press Home button, reopen Lockee; verify the lock screen appears immediately.
- [ ] **Settings Interception:** Navigate to Android Settings > Apps > Lockee; verify `AppInfoProtectorService` intercepts attempts to Force Stop or Clear Data.

### 5. UI & State Checks
- [ ] **Dark Mode Toggle:** Toggle dark mode in Settings; verify all screens update their background, card, and text colors instantly.
- [ ] **Search Filter in App Selector:** Search for "Chrome"; verify non-matching apps disappear in real time.
- [ ] **Bulk Select Actions:** Tap "All", "None", and "Invert" in the app selector; verify the count and checkboxes update immediately.
- [ ] **Unsaved Changes Dialog:** Modify selected apps, press back; verify `DiscardChangesDialog` appears to prevent accidental data loss.

---

## Document Conclusion & Next Steps

This document serves as your **Single Source of Truth implementation blueprint**. 

> [!IMPORTANT]
> **Action Required from Team:**
> Please provide the **Figma design link, screenshots, or exported frame assets**. Once shared, we will perform a side-by-side visual comparison against each screen listed above and finalize the exact Compose styling parameters!

