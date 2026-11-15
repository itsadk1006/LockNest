package com.lockee.myapplication.ui.screens.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.security.BiometricAuthManager
import com.lockee.myapplication.security.BiometricHardwareStatus
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.findFragmentActivity
import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.security.recovery.BackendConfig
import com.lockee.myapplication.security.recovery.BackendResult
import com.lockee.myapplication.security.recovery.EmailValidationResult
import com.lockee.myapplication.security.recovery.LockNestBackendProvider
import com.lockee.myapplication.security.recovery.OtpPurpose
import com.lockee.myapplication.security.recovery.SecuritySetupStep
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.components.CustomOutlinedButton
import com.lockee.myapplication.ui.components.CustomTextField
import com.lockee.myapplication.ui.components.PinDots
import com.lockee.myapplication.ui.components.PinKeypad
import com.lockee.myapplication.ui.theme.LockeeDarkBorder
import com.lockee.myapplication.ui.theme.LockeeDarkSurface
import com.lockee.myapplication.ui.theme.LockeeGreen
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark
import com.lockee.myapplication.ui.theme.LockeeWarningYellow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * First-Time Master PIN and Account Security Setup Wizard (Phase 8, Part 4).
 *
 * Sequence:
 * STEP 1: CREATE MASTER PIN (6-digit PIN with matching confirmation, stored via PBKDF2)
 * STEP 2: REGISTER EMAIL (email validation, backend OTP dispatch, verified before saving)
 * STEP 3: ENABLE BIOMETRIC AUTHENTICATION (AndroidX BiometricPrompt check, strong auth)
 * STEP 4: COMPLETE SETUP (persistent completion state, prevents unnecessary restarts)
 */
@Composable
fun SecuritySetupScreen(
    onSetupComplete: () -> Unit
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { context.findFragmentActivity() }
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Restore interrupted setup step or default to initial step
    var currentStep by remember { mutableStateOf(AccountSecurityManager.getSetupStep(context)) }

    // Step 1: PIN creation states
    var isConfirmingPin by remember { mutableStateOf(false) }
    var enteredPinDigits by remember { mutableStateOf("") }
    var firstEnteredPin by remember { mutableStateOf("") }
    var pinErrorMessage by remember { mutableStateOf<String?>(null) }

    // Step 2: Email registration states
    var enteredEmail by remember {
        mutableStateOf(AccountSecurityManager.getRegisteredEmail(context) ?: "")
    }
    var backendUrlInput by remember { mutableStateOf(BackendConfig.getBaseUrl(context)) }
    var isBackendConfigured by remember { mutableStateOf(BackendConfig.isConfigured(context)) }
    var enteredOtp by remember { mutableStateOf("") }
    var otpSessionToken by remember { mutableStateOf<String?>(null) }
    var otpExpiresAtMs by remember { mutableStateOf(0L) }
    var resendCooldownSeconds by remember { mutableStateOf(0L) }
    var isSendingOtp by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var emailErrorMessage by remember { mutableStateOf<String?>(null) }
    var otpErrorMessage by remember { mutableStateOf<String?>(null) }
    var emailSuccessMessage by remember { mutableStateOf<String?>(null) }

    // Step 3: Biometric states
    var biometricSummary by remember { mutableStateOf(BiometricAuthManager.inspectAvailability(context)) }
    var isBiometricPromptBusy by remember { mutableStateOf(false) }
    var biometricFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var biometricEnabledInSetup by remember { mutableStateOf(biometricSummary.isLockNestBiometricEnabled) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                biometricSummary = BiometricAuthManager.inspectAvailability(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // OTP countdown
    LaunchedEffect(otpExpiresAtMs, resendCooldownSeconds) {
        while (otpExpiresAtMs > System.currentTimeMillis() || resendCooldownSeconds > 0L) {
            delay(1000L)
            if (resendCooldownSeconds > 0L) {
                resendCooldownSeconds -= 1L
            }
        }
    }

    val handleSendRegistrationOtp: () -> Unit = {
        focusManager.clearFocus()
        emailErrorMessage = null
        otpErrorMessage = null
        emailSuccessMessage = null

        val validation = AccountSecurityManager.validateEmailFormat(enteredEmail)
        if (validation !is EmailValidationResult.Valid) {
            emailErrorMessage = (validation as EmailValidationResult.Invalid).reason
        } else {
            val cleanEmail = validation.normalizedEmail
            val deviceId = AccountSecurityManager.getOrCreateDeviceId(context)
            isSendingOtp = true
            coroutineScope.launch {
                val backend = LockNestBackendProvider.getBackend(context)
                // Register email pending verification
                backend.registerEmail(cleanEmail, deviceId)
                when (val result = backend.requestOtp(cleanEmail, OtpPurpose.REGISTRATION, deviceId)) {
                    is BackendResult.Success -> {
                        isSendingOtp = false
                        otpSessionToken = result.data.sessionToken
                        otpExpiresAtMs = result.data.expiresAtMs
                        resendCooldownSeconds = result.data.cooldownSeconds
                        enteredOtp = ""
                        emailSuccessMessage = "Verification code dispatched to $cleanEmail."
                    }
                    is BackendResult.Error -> {
                        isSendingOtp = false
                        emailErrorMessage = result.message
                    }
                }
            }
        }
    }

    val handleVerifyRegistrationOtp: () -> Unit = {
        focusManager.clearFocus()
        otpErrorMessage = null

        val token = otpSessionToken
        val deviceId = AccountSecurityManager.getOrCreateDeviceId(context)
        if (token == null) {
            otpErrorMessage = "Please request a verification code first."
        } else if (System.currentTimeMillis() > otpExpiresAtMs) {
            otpErrorMessage = "Verification code has expired. Please request a new code."
        } else if (enteredOtp.length != 6 || !enteredOtp.all { it.isDigit() }) {
            otpErrorMessage = "Please enter the complete 6-digit code."
        } else {
            isVerifyingOtp = true
            coroutineScope.launch {
                val backend = LockNestBackendProvider.getBackend(context)
                when (val result = backend.verifyOtp(enteredEmail.trim(), enteredOtp.trim(), token, deviceId)) {
                    is BackendResult.Success -> {
                        isVerifyingOtp = false
                        // Save email as verified (ONLY verified email can be saved)
                        AccountSecurityManager.saveRegisteredEmail(context, enteredEmail.trim(), verified = true)
                        // Advance to Step 3
                        currentStep = SecuritySetupStep.ENABLE_BIOMETRIC
                        AccountSecurityManager.setSetupStep(context, SecuritySetupStep.ENABLE_BIOMETRIC)
                    }
                    is BackendResult.Error -> {
                        isVerifyingOtp = false
                        otpErrorMessage = result.message
                    }
                }
            }
        }
    }

    val testAndEnableBiometrics: () -> Unit = {
        val activity = hostActivity
        if (activity == null) {
            biometricFeedbackMessage = "Unable to launch biometrics host activity."
        } else if (!isBiometricPromptBusy) {
            isBiometricPromptBusy = true
            biometricFeedbackMessage = null
            BiometricAuthManager.authenticateStrongBiometric(
                activity = activity,
                title = "Enable Biometrics",
                subtitle = biometricSummary.promptSubtitle,
                negativeButtonText = "Cancel",
                onSuccess = {
                    isBiometricPromptBusy = false
                    BiometricAuthManager.setBiometricEnabled(context, true)
                    biometricEnabledInSetup = true
                    // Advance to Step 4
                    currentStep = SecuritySetupStep.COMPLETED
                    AccountSecurityManager.setSetupStep(context, SecuritySetupStep.COMPLETED)
                },
                onAuthenticationFailedAttempt = { msg ->
                    biometricFeedbackMessage = msg
                },
                onCancelled = { msg ->
                    isBiometricPromptBusy = false
                    biometricFeedbackMessage = msg
                },
                onUnavailable = { _, msg ->
                    isBiometricPromptBusy = false
                    biometricFeedbackMessage = msg
                },
                onError = { _, msg ->
                    isBiometricPromptBusy = false
                    biometricFeedbackMessage = msg
                }
            )
        }
    }

    AuthGradientContainer {
        when (currentStep) {
            // ================================================================
            // STEP 1: CREATE MASTER PIN
            // ================================================================
            SecuritySetupStep.CREATE_PIN -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Spacer(modifier = Modifier.height(24.dp))

                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(LockeePrimaryBlue.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isConfirmingPin) "Confirm Master PIN" else "Create Master PIN",
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (isConfirmingPin) {
                                "Step 1: Re-enter your 6-digit Master PIN to confirm"
                            } else {
                                "Step 1: Create a 6-digit Master PIN to secure your applications"
                            },
                            color = LockeeTextSecondaryDark,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    PinDots(
                        pinLength = enteredPinDigits.length,
                        maxDigits = 6,
                        isError = pinErrorMessage != null,
                        filledColor = Color.White,
                        unfilledColor = Color.White.copy(alpha = 0.30f)
                    )

                    if (pinErrorMessage != null) {
                        Text(
                            text = pinErrorMessage ?: "",
                            color = LockeeRed,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    PinKeypad(
                        onDigitClick = { digit ->
                            if (enteredPinDigits.length < 6) {
                                enteredPinDigits += digit
                                pinErrorMessage = null

                                if (enteredPinDigits.length == 6) {
                                    if (!isConfirmingPin) {
                                        firstEnteredPin = enteredPinDigits
                                        enteredPinDigits = ""
                                        isConfirmingPin = true
                                    } else {
                                        if (enteredPinDigits == firstEnteredPin) {
                                            // Store secure hash using PBKDF2
                                            PinManager.savePin(context, enteredPinDigits)
                                            enteredPinDigits = ""
                                            firstEnteredPin = ""
                                            // Advance to Step 2
                                            currentStep = SecuritySetupStep.REGISTER_EMAIL
                                            AccountSecurityManager.setSetupStep(context, SecuritySetupStep.REGISTER_EMAIL)
                                        } else {
                                            pinErrorMessage = "PINs do not match. Please try again."
                                            enteredPinDigits = ""
                                            firstEnteredPin = ""
                                            isConfirmingPin = false
                                        }
                                    }
                                }
                            }
                        },
                        onDeleteClick = {
                            if (enteredPinDigits.isNotEmpty()) {
                                enteredPinDigits = enteredPinDigits.dropLast(1)
                                pinErrorMessage = null
                            }
                        },
                        isEnabled = true,
                        keyColor = Color(0x33FFFFFF),
                        textColor = Color.White
                    )

                    if (isConfirmingPin) {
                        TextButton(onClick = {
                            isConfirmingPin = false
                            enteredPinDigits = ""
                            firstEnteredPin = ""
                            pinErrorMessage = null
                        }) {
                            Text("Re-enter PIN", color = LockeeTextSecondaryDark, fontSize = 14.sp)
                        }
                    }
                }
            }

            // ================================================================
            // STEP 2: REGISTER EMAIL & VERIFY OTP
            // ================================================================
            SecuritySetupStep.REGISTER_EMAIL -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(24.dp))

                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(LockeePrimaryBlue.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Email,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Text(
                        text = "Register Recovery Email",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Step 2: Add your email address for secure PIN recovery if you ever forget your Master PIN.",
                        fontSize = 14.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(26.dp))

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                        border = BorderStroke(1.dp, LockeeDarkBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = "Your Recovery Email",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LockeeTextSecondaryDark
                            )

                            CustomTextField(
                                value = enteredEmail,
                                onValueChange = {
                                    enteredEmail = it
                                    emailErrorMessage = null
                                },
                                placeholder = "name@example.com",
                                leadingIcon = Icons.Default.Email,
                                singleLine = true,
                                isError = emailErrorMessage != null,
                                errorMessage = emailErrorMessage,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { handleSendRegistrationOtp() }),
                                containerColor = Color(0x22FFFFFF)
                            )

                            CustomButton(
                                text = if (isSendingOtp) "Sending Code..." else if (otpSessionToken != null) "Resend Code" else "Send Verification Code",
                                onClick = handleSendRegistrationOtp,
                                enabled = !isSendingOtp && resendCooldownSeconds == 0L,
                                isLoading = isSendingOtp,
                                containerColor = LockeePrimaryBlue,
                                contentColor = Color.White
                            )

                            if (resendCooldownSeconds > 0L) {
                                Text(
                                    text = "Resend available in ${resendCooldownSeconds}s",
                                    fontSize = 12.sp,
                                    color = LockeeTextSecondaryDark,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    if (otpSessionToken != null) {
                        Spacer(modifier = Modifier.height(18.dp))

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                            border = BorderStroke(1.dp, LockeeDarkBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                    text = "Enter Verification Code",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = LockeeTextSecondaryDark
                                )

                                CustomTextField(
                                    value = enteredOtp,
                                    onValueChange = {
                                        if (it.length <= 6 && it.all { ch -> ch.isDigit() }) {
                                            enteredOtp = it
                                            otpErrorMessage = null
                                        }
                                    },
                                    placeholder = "6-digit OTP",
                                    leadingIcon = Icons.Default.Lock,
                                    singleLine = true,
                                    isError = otpErrorMessage != null,
                                    errorMessage = otpErrorMessage,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(onDone = { handleVerifyRegistrationOtp() }),
                                    containerColor = Color(0x22FFFFFF)
                                )

                                CustomButton(
                                    text = if (isVerifyingOtp) "Verifying..." else "Verify & Continue",
                                    onClick = handleVerifyRegistrationOtp,
                                    enabled = !isVerifyingOtp && enteredOtp.length == 6,
                                    isLoading = isVerifyingOtp,
                                    containerColor = LockeeGreen,
                                    contentColor = Color.White
                                )
                            }
                        }
                    }

                    if (emailSuccessMessage != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = emailSuccessMessage ?: "",
                            fontSize = 13.sp,
                            color = LockeeGreen,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (!BackendConfig.isConfigured(context) && !isBackendConfigured) {
                        Spacer(modifier = Modifier.height(18.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = LockeeDarkSurface,
                            border = BorderStroke(1.dp, LockeeDarkBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = LockeeWarningYellow,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Verification Server Required",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                                Text(
                                    text = "LockNest enforces real email OTP verification. An email cannot be registered without successful verification through your Flask backend.",
                                    fontSize = 12.sp,
                                    color = LockeeTextSecondaryDark,
                                    lineHeight = 17.sp
                                )
                                CustomTextField(
                                    value = backendUrlInput,
                                    onValueChange = { backendUrlInput = it },
                                    placeholder = "http://10.0.2.2:5000 or https://api.domain.com",
                                    singleLine = true,
                                    containerColor = Color(0x22FFFFFF)
                                )
                                CustomButton(
                                    text = "Save Server Endpoint",
                                    onClick = {
                                        if (backendUrlInput.isNotBlank()) {
                                            BackendConfig.setBaseUrl(context, backendUrlInput.trim())
                                            isBackendConfigured = true
                                        }
                                    },
                                    enabled = backendUrlInput.isNotBlank(),
                                    containerColor = LockeePrimaryBlue,
                                    contentColor = Color.White
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }

            // ================================================================
            // STEP 3: ENABLE BIOMETRIC AUTHENTICATION
            // ================================================================
            SecuritySetupStep.ENABLE_BIOMETRIC -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Spacer(modifier = Modifier.height(24.dp))

                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .background(LockeePrimaryBlue.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(CircleShape)
                                .background(LockeePrimaryBlue.copy(alpha = 0.28f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fingerprint,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Enable Biometric Unlock",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "Step 3: Unlock LockNest quickly and securely using Android's system biometric sensor.",
                            fontSize = 14.sp,
                            color = LockeeTextSecondaryDark,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                    }

                    // Explanatory security callout
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LockeeDarkSurface,
                        border = BorderStroke(1.dp, LockeeDarkBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = LockeePrimaryBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Privacy & Security Guarantee",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Text(
                                text = "LockNest uses Android OS BiometricPrompt (BIOMETRIC_STRONG). We never capture, access, or export raw fingerprint or face templates.",
                                fontSize = 12.sp,
                                color = LockeeTextSecondaryDark,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    if (biometricFeedbackMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = LockeeRed.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, LockeeRed.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = biometricFeedbackMessage ?: "",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (biometricSummary.isStrongReady) {
                        CustomButton(
                            text = if (isBiometricPromptBusy) "Testing Sensor..." else "Verify & Enable Biometrics",
                            onClick = testAndEnableBiometrics,
                            enabled = !isBiometricPromptBusy,
                            leadingIcon = Icons.Default.Fingerprint,
                            containerColor = LockeePrimaryBlue,
                            contentColor = Color.White
                        )

                        CustomOutlinedButton(
                            text = "Skip for Now",
                            onClick = {
                                BiometricAuthManager.setBiometricEnabled(context, false)
                                biometricEnabledInSetup = false
                                currentStep = SecuritySetupStep.COMPLETED
                                AccountSecurityManager.setSetupStep(context, SecuritySetupStep.COMPLETED)
                            },
                            borderColor = LockeeDarkBorder,
                            contentColor = Color.White
                        )
                    } else {
                        // Hardware unavailable or none enrolled
                        Text(
                            text = biometricSummary.statusDetail,
                            fontSize = 13.sp,
                            color = LockeeWarningYellow,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        if (biometricSummary.needsOsEnrollment) {
                            OutlinedButton(
                                onClick = { BiometricAuthManager.openBiometricEnrollmentSettings(context) },
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, LockeeDarkBorder),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = LockeePrimaryBlue, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Android Settings", color = Color.White, fontSize = 13.sp)
                            }
                        }

                        CustomButton(
                            text = "Continue with Master PIN Only",
                            onClick = {
                                BiometricAuthManager.setBiometricEnabled(context, false)
                                biometricEnabledInSetup = false
                                currentStep = SecuritySetupStep.COMPLETED
                                AccountSecurityManager.setSetupStep(context, SecuritySetupStep.COMPLETED)
                            },
                            containerColor = LockeePrimaryBlue,
                            contentColor = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }

            // ================================================================
            // STEP 4: COMPLETE SETUP
            // ================================================================
            SecuritySetupStep.COMPLETED -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(LockeeGreen.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = LockeeGreen,
                            modifier = Modifier.size(54.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        text = "Security Setup Complete!",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Your account security and recovery policies are now configured and ready to protect your applications.",
                        fontSize = 14.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    // Summary Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                        border = BorderStroke(1.dp, LockeeDarkBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Security Summary",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Master PIN", fontSize = 13.sp, color = LockeeTextSecondaryDark)
                                Text("Configured (PBKDF2)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = LockeeGreen)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Recovery Email", fontSize = 13.sp, color = LockeeTextSecondaryDark)
                                val email = AccountSecurityManager.getRegisteredEmail(context) ?: "None"
                                Text(email, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Biometric Unlock", fontSize = 13.sp, color = LockeeTextSecondaryDark)
                                val bioEnabled = BiometricAuthManager.isBiometricEnabled(context)
                                Text(if (bioEnabled) "Enabled" else "Disabled", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (bioEnabled) LockeeGreen else LockeeWarningYellow)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(36.dp))

                    CustomButton(
                        text = "Start Protecting Apps",
                        onClick = {
                            // Mark security onboarding completed
                            AccountSecurityManager.setSecuritySetupComplete(context, true)
                            onSetupComplete()
                        },
                        containerColor = LockeePrimaryBlue,
                        contentColor = Color.White
                    )
                }
            }
        }
    }
}

