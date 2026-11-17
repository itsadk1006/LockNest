package com.lockee.myapplication

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.BiometricAuthManager
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.components.MasterPinVerificationView
import com.lockee.myapplication.ui.components.PinDots
import com.lockee.myapplication.ui.components.PinKeypad
import com.lockee.myapplication.ui.screens.auth.LockoutScreen
import com.lockee.myapplication.ui.screens.resetpin.ResetPinActivity
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import kotlinx.coroutines.delay

class LockScreenActivity : FragmentActivity() {

    private val currentLockedPackage = mutableStateOf<String?>(null)
    private val pinRecoverySignal = mutableStateOf(0)
    private var wasUnlocked = false
    private var loggedOnStop = false
    private var isBiometricPromptActive = false
    private var lastToastTimestamp = 0L

    private fun notifyPinRecovered() {
        val now = System.currentTimeMillis()
        if (now - lastToastTimestamp > 1500L) {
            lastToastTimestamp = now
            pinRecoverySignal.value += 1
            Toast.makeText(this, "Master PIN updated. Please enter your new PIN to unlock.", Toast.LENGTH_LONG).show()
        }
    }

    private val recoveryLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            notifyPinRecovered()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        onBackPressedDispatcher.addCallback(this) {
            logAttempt(successful = false)
            exitLockScreen()
        }

        handleIntent(intent)

        setContent {
            val pkgName by currentLockedPackage
            val recoveryTick by pinRecoverySignal

            LockScreenUI(
                lockedAppPackage = pkgName,
                pinRecoveryTick = recoveryTick,
                onUnlock = {
                    wasUnlocked = true
                    logAttempt(successful = true)
                    unlockApp(pkgName)
                },
                onWrongPin = {
                    logAttempt(successful = false)
                },
                onExit = {
                    logAttempt(successful = false)
                    exitLockScreen()
                },
                onRequestBiometric = { userInitiated -> showBiometricPrompt(userInitiated) },
                onForgotPin = {
                    val intent = Intent(this, ResetPinActivity::class.java).apply {
                        putExtra("IS_RECOVERY", true)
                        putExtra("FROM_LOCK_SCREEN", true)
                        putExtra("LOCKED_APP_PACKAGE", currentLockedPackage.value)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        recoveryLauncher.launch(intent)
                    } catch (e: Exception) {
                        startActivity(intent)
                    }
                }
            )
        }
    }

    override fun onStop() {
        super.onStop()
        if (!wasUnlocked && !isFinishing && !loggedOnStop) {
            logAttempt(successful = false)
            loggedOnStop = true
        }
    }

    private fun logAttempt(successful: Boolean) {
        val pkgName = currentLockedPackage.value ?: return
        val appName = try {
            val appInfo = packageManager.getApplicationInfo(pkgName, 0)
            appInfo.loadLabel(packageManager).toString()
        } catch (e: Exception) {
            pkgName
        }

        val activeProfile = ProfileManager.getActiveProfile(this)

        ActivityLogManager.logEvent(
            this,
            ActivityLogEntry(
                profileName = activeProfile?.name,
                appName = appName,
                packageName = pkgName,
                timestamp = System.currentTimeMillis(),
                successful = successful
            )
        )
    }

    private fun showBiometricPrompt(userInitiated: Boolean) {
        val summary = BiometricAuthManager.inspectAvailability(this)
        if (!summary.isLockNestBiometricEnabled) {
            if (userInitiated) {
                Toast.makeText(
                    this,
                    "Biometric unlock is disabled in LockNest Settings. Please use your Master PIN.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }
        if (!userInitiated && RateLimitManager.isLockedOut(this)) {
            return
        }
        if (!summary.isStrongReady) {
            if (userInitiated) {
                Toast.makeText(this, summary.statusDetail, Toast.LENGTH_LONG).show()
            }
            return
        }
        if (isBiometricPromptActive) return

        isBiometricPromptActive = true
        BiometricAuthManager.authenticateStrongBiometric(
            activity = this,
            title = "Unlock App",
            subtitle = summary.promptSubtitle,
            negativeButtonText = "Use Master PIN",
            onSuccess = {
                isBiometricPromptActive = false
                RateLimitManager.reset(applicationContext)
                wasUnlocked = true
                logAttempt(successful = true)
                unlockApp(currentLockedPackage.value)
            },
            onAuthenticationFailedAttempt = {
                Toast.makeText(
                    applicationContext,
                    "Biometric not recognized. Please try again or use your Master PIN.",
                    Toast.LENGTH_SHORT
                ).show()
                logAttempt(successful = false)
            },
            onCancelled = {
                isBiometricPromptActive = false
                if (userInitiated) {
                    Toast.makeText(applicationContext, "Biometric authentication cancelled.", Toast.LENGTH_SHORT).show()
                }
            },
            onUnavailable = { _, reason ->
                isBiometricPromptActive = false
                if (userInitiated) {
                    Toast.makeText(applicationContext, reason, Toast.LENGTH_LONG).show()
                }
            },
            onError = { errorCode, msg ->
                isBiometricPromptActive = false
                Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
                if (errorCode != BiometricPrompt.ERROR_LOCKOUT &&
                    errorCode != BiometricPrompt.ERROR_LOCKOUT_PERMANENT
                ) {
                    logAttempt(successful = false)
                }
            }
        )
    }

    private fun unlockApp(pkgName: String?) {
        ProtectionState.isAppInfoUnlocked = true

        LockStateManager.setLockeeUnlocked(true)
        if (pkgName != null && pkgName != packageName) {
            LockStateManager.unlockSession(pkgName)
            bringAppToFront(pkgName)
        }
        finish()
    }

    private fun exitLockScreen() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        wasUnlocked = false
        loggedOnStop = false
        isBiometricPromptActive = false
        handleIntent(intent)
    }
    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
    private fun handleIntent(intent: Intent?) {
        val pkg = intent?.getStringExtra("LOCKED_APP_PACKAGE")
        currentLockedPackage.value = pkg
        if (intent?.getBooleanExtra("PIN_RECOVERED", false) == true) {
            intent.removeExtra("PIN_RECOVERED")
            notifyPinRecovered()
        }
    }

    private fun bringAppToFront(packageName: String) {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val tasks = activityManager.appTasks
        for (task in tasks) {
            if (task.taskInfo.baseIntent.component?.packageName == packageName) {
                task.moveToFront()
                return
            }
        }
    }
}

@Composable
fun LockScreenUI(
    lockedAppPackage: String?,
    pinRecoveryTick: Int = 0,
    onUnlock: () -> Unit,
    onWrongPin: () -> Unit,
    onExit: () -> Unit,
    onRequestBiometric: (Boolean) -> Unit,
    onForgotPin: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isPinSet by remember { mutableStateOf(PinManager.isPinSet(context)) }
    var biometricSummary by remember { mutableStateOf(BiometricAuthManager.inspectAvailability(context)) }

    var enteredPin by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }

    var lockoutTimeRemaining by remember { mutableStateOf(RateLimitManager.getRemainingLockoutTime(context)) }
    val isLockedOut = lockoutTimeRemaining > 0

    val isSelfLock = lockedAppPackage == null || lockedAppPackage == context.packageName
    var adminMode by remember(lockedAppPackage) { mutableStateOf(isSelfLock) }
    var showPinVerificationForRecovery by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isPinSet = PinManager.isPinSet(context)
                biometricSummary = BiometricAuthManager.inspectAvailability(context)
                lockoutTimeRemaining = RateLimitManager.getRemainingLockoutTime(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pinRecoveryTick) {
        if (pinRecoveryTick > 0) {
            isPinSet = PinManager.isPinSet(context)
            lockoutTimeRemaining = RateLimitManager.getRemainingLockoutTime(context)
            enteredPin = ""
            showError = false
        }
    }

    LaunchedEffect(lockoutTimeRemaining) {
        if (lockoutTimeRemaining > 0) {
            delay(1000L)
            lockoutTimeRemaining = RateLimitManager.getRemainingLockoutTime(context)
        }
    }

    LaunchedEffect(adminMode, isLockedOut) {
        if (adminMode &&
            isPinSet &&
            !isLockedOut &&
            biometricSummary.isLockNestBiometricEnabled &&
            biometricSummary.isStrongReady
        ) {
            onRequestBiometric(false)
        }
    }

    val appIcon = remember(lockedAppPackage) {
        try {
            if (lockedAppPackage != null) context.packageManager.getApplicationIcon(lockedAppPackage) else null
        } catch (e: Exception) {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)
        }
    }

    if (showPinVerificationForRecovery) {
        MasterPinVerificationView(
            title = "Verify Master PIN",
            subtitle = "Enter your 6-digit Master PIN to access account recovery",
            verifyAndAdvance = { candidatePin ->
                !RateLimitManager.isLockedOut(context) &&
                    PinManager.verifyPin(context, candidatePin)
            },
            onVerified = {
                showPinVerificationForRecovery = false
                onForgotPin()
            },
            onCancel = {
                showPinVerificationForRecovery = false
            }
        )
        return
    }

    if (adminMode && isLockedOut) {
        val canUseEmergencyBio =
            biometricSummary.isLockNestBiometricEnabled && biometricSummary.isStrongReady
        LockoutScreen(
            onLockoutExpired = {
                lockoutTimeRemaining = 0L
                enteredPin = ""
                showError = false
            },
            onEmergencyBiometric = if (canUseEmergencyBio) {
                { onRequestBiometric(true) }
            } else {
                null
            }
        )
        return
    }

    AuthGradientContainer {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (adminMode) {
                    // Lock icon inside circular translucent container
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Master Lock",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    // Header title & subtitle
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isLockedOut) "Too many attempts" else if (isPinSet) "Enter Passcode" else "Set Master PIN",
                            color = if (isLockedOut) LockeeRed else Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isLockedOut) {
                                "Try again in ${lockoutTimeRemaining / 1000}s"
                            } else {
                                "Enter your 6-digit PIN to continue"
                            },
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 14.sp
                        )
                    }

                    // Six PIN indicator dots
                    if (!isLockedOut) {
                        PinDots(
                            pinLength = enteredPin.length,
                            maxDigits = 6,
                            isError = showError,
                            filledColor = Color.White,
                            unfilledColor = Color.White.copy(alpha = 0.35f)
                        )
                    }

                    // Error text
                    if (showError && !isLockedOut) {
                        Text(
                            text = "Incorrect PIN. Please try again.",
                            color = LockeeRed,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Numeric keypad with backspace and biometric shortcut
                    PinKeypad(
                        onDigitClick = { digit ->
                            if (enteredPin.length < 6) {
                                enteredPin += digit
                                showError = false

                                if (enteredPin.length == 6) {
                                    if (isPinSet) {
                                        if (PinManager.verifyPin(context, enteredPin)) {
                                            RateLimitManager.reset(context)
                                            onUnlock()
                                        } else {
                                            onWrongPin()
                                            enteredPin = ""
                                            showError = true
                                            RateLimitManager.incrementFailedAttempt(context)
                                            lockoutTimeRemaining = RateLimitManager.getRemainingLockoutTime(context)
                                        }
                                    } else {
                                        PinManager.savePin(context, enteredPin)
                                        RateLimitManager.reset(context)
                                        onUnlock()
                                    }
                                }
                            }
                        },
                        onDeleteClick = {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                                showError = false
                            }
                        },
                        onExtraActionClick = if (isPinSet && !isLockedOut) { { onRequestBiometric(true) } } else null,
                        extraActionIcon = if (isPinSet && !isLockedOut) Icons.Default.Fingerprint else null,
                        isEnabled = !isLockedOut,
                        keyColor = Color(0x33FFFFFF),
                        textColor = Color.White
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    if (isPinSet && !isLockedOut) {
                        TextButton(onClick = { showPinVerificationForRecovery = true }) {
                            Text(
                                text = "Forgot PIN?",
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                } else {
                    // Barrier Mode
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .wrapContentHeight()
                            .padding(8.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        shape = MaterialTheme.shapes.large,
                        tonalElevation = 6.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 32.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            appIcon?.let {
                                Image(
                                    painter = rememberDrawablePainter(drawable = it),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(80.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.2f))
                                        .padding(10.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = "Oops!",
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Sorry, you are not allowed to access this app",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(28.dp))

                            CustomButton(
                                text = "Go Back",
                                onClick = onExit,
                                containerColor = LockeePrimaryBlue,
                                contentColor = Color.White
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = "Are you admin?",
                                fontSize = 14.sp,
                                color = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.clickable {
                                    adminMode = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}