package com.lockee.myapplication

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import kotlinx.coroutines.delay
import java.util.concurrent.Executor

class LockScreenActivity : FragmentActivity() {

    private val currentLockedPackage = mutableStateOf<String?>(null)
    private lateinit var biometricPrompt: BiometricPrompt
    private lateinit var promptInfo: BiometricPrompt.PromptInfo
    private var wasUnlocked = false
    private var loggedOnStop = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overridePendingTransition(0, 0)
        onBackPressedDispatcher.addCallback(this) {
            logAttempt(successful = false)
            exitLockScreen()
        }

        handleIntent(intent)
        setupBiometrics()

        setContent {
            val pkgName by currentLockedPackage

            LockScreenUI(
                lockedAppPackage = pkgName,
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
                onRequestBiometric = { showBiometricPrompt() }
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

    private fun setupBiometrics() {
        val executor: Executor = ContextCompat.getMainExecutor(this)

        biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    RateLimitManager.reset(applicationContext)
                    wasUnlocked = true
                    logAttempt(successful = true)
                    val pkgName = currentLockedPackage.value
                    unlockApp(pkgName)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        Toast.makeText(applicationContext, "Auth Error: $errString", Toast.LENGTH_SHORT).show()
                        logAttempt(successful = false)
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    logAttempt(successful = false)
                }
            })

        promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock App")
            .setSubtitle("Verify your identity")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
    }

    private fun showBiometricPrompt() {
        if (RateLimitManager.isLockedOut(this)) return

        val biometricManager = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL

        if (biometricManager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS) {
            try {
                biometricPrompt.authenticate(promptInfo)
            } catch (e: Exception) { }
        }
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
        handleIntent(intent)
    }
    override fun finish() {
        super.finish()
        overridePendingTransition(0, 0)
    }
    private fun handleIntent(intent: Intent?) {
        val pkg = intent?.getStringExtra("LOCKED_APP_PACKAGE")
        currentLockedPackage.value = pkg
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
    onUnlock: () -> Unit,
    onWrongPin: () -> Unit,
    onExit: () -> Unit,
    onRequestBiometric: () -> Unit
) {
    val context = LocalContext.current
    val isPinSet by remember { mutableStateOf(PinManager.isPinSet(context)) }

    var enteredPin by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }

    var lockoutTimeRemaining by remember { mutableStateOf(RateLimitManager.getRemainingLockoutTime(context)) }
    val isLockedOut = lockoutTimeRemaining > 0

    val isSelfLock = lockedAppPackage == null || lockedAppPackage == context.packageName
    var adminMode by remember(lockedAppPackage) { mutableStateOf(isSelfLock) }

    LaunchedEffect(lockoutTimeRemaining) {
        if (lockoutTimeRemaining > 0) {
            delay(1000L)
            lockoutTimeRemaining = RateLimitManager.getRemainingLockoutTime(context)
        }
    }

    LaunchedEffect(adminMode, isLockedOut) {
        if (adminMode && isPinSet && !isLockedOut) {
            onRequestBiometric()
        }
    }

    val gradientBrush = Brush.radialGradient(
        colors = listOf(Color(0xFF3700FF), Color(0xFF001D43)),
        center = androidx.compose.ui.geometry.Offset.Zero,
        radius = 1000f
    )

    val appIcon = remember(lockedAppPackage) {
        try {
            if (lockedAppPackage != null) context.packageManager.getApplicationIcon(lockedAppPackage) else null
        } catch (e: Exception) {
            ContextCompat.getDrawable(context, R.drawable.lockee_logo)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(gradientBrush),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
        ) {

            if (adminMode) {

                Image(
                    painter = painterResource(id = R.drawable.lockee_logo),
                    contentDescription = "App Logo",
                    modifier = Modifier.size(80.dp)
                )

                if (isLockedOut) {
                    Text(
                        text = "Too many attempts",
                        color = Color.Red,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Try again in ${lockoutTimeRemaining / 1000}s",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 16.sp
                    )
                } else {
                    Text(
                        text = if (isPinSet) "Enter Passcode" else "Set New Passcode",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (!isLockedOut) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(6) { index ->
                            val filled = index < enteredPin.length
                            Box(modifier = Modifier.size(18.dp).clip(CircleShape)
                                .background(if (filled) Color.White else Color.White.copy(alpha = 0.3f)))
                        }
                    }
                }

                if (showError && !isLockedOut) {
                    Text("Incorrect Passcode", color = Color.Red, fontSize = 14.sp)
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    val digits = listOf(
                        listOf("1", "2", "3"), listOf("4", "5", "6"),
                        listOf("7", "8", "9"), listOf("", "0", "←")
                    )

                    digits.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                            row.forEach { key ->
                                if (key == "") Spacer(modifier = Modifier.size(70.dp))
                                else if (key == "←") {
                                    Box(modifier = Modifier.size(70.dp).clip(CircleShape)
                                        .background(if (isLockedOut) Color.Gray else Color(0x336AA141))
                                        .clickable(enabled = !isLockedOut) {
                                            if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1)
                                        }, contentAlignment = Alignment.Center) {
                                        Text("⌫", color = Color.White, fontSize = 26.sp)
                                    }
                                } else {
                                    Box(modifier = Modifier.size(70.dp).clip(CircleShape)
                                        .background(if (isLockedOut) Color.Gray else Color(0xFF6AA141))
                                        .clickable(enabled = !isLockedOut) {
                                            if (enteredPin.length < 6) enteredPin += key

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
                                        }, contentAlignment = Alignment.Center) {
                                        Text(key, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (isPinSet && !isLockedOut) {
                    TextButton(onClick = { onRequestBiometric() }) {
                        Text(
                            text = "Forgot PIN?",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(0.85f).wrapContentHeight().padding(16.dp),
                    color = Color.White.copy(alpha = 0.07f),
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
                                modifier = Modifier.size(80.dp).clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.2f)).padding(10.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))
                        Text("Oops!", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6AA141))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Sorry, you are not allowed to access this app",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(28.dp))

                        Button(
                            onClick = onExit,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6AA141)),
                            shape = CircleShape
                        ) {
                            Text("Go Back", fontSize = 17.sp, color = Color.White)
                        }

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