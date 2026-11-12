package com.lockee.myapplication.ui.screens.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.lockee.myapplication.AppListActivity
import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.security.model.LockedApp
import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.security.recovery.BackendConfig
import com.lockee.myapplication.ui.components.CircularPatternBackground
import com.lockee.myapplication.ui.components.CustomTextField
import com.lockee.myapplication.ui.screens.about.AboutActivity
import com.lockee.myapplication.ui.screens.menu.MenuActivity
import com.lockee.myapplication.ui.screens.resetpin.ResetPinActivity
import com.lockee.myapplication.ui.screens.terms.TermsAndConditionsActivity
import com.lockee.myapplication.ui.theme.ThemeManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    isDarkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val pm = context.packageManager

    var blockedApps by remember { mutableStateOf(LockStateManager.getBlockedApps(context)) }

    // Dialog control states
    var showRevokeConfirmDialog by remember { mutableStateOf(false) }
    var showRevokeSuccessDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showUpdateBiometricsFlow by remember { mutableStateOf(false) }
    var showBackendConfigDialog by remember { mutableStateOf(false) }
    var backendUrlInput by remember { mutableStateOf(BackendConfig.getBaseUrl(context)) }

    if (showUpdateBiometricsFlow) {
        UpdateBiometricsFlow(
            onDismiss = { showUpdateBiometricsFlow = false }
        )
        return
    }

    val appSelectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val selectedPackages = result.data?.getStringArrayListExtra("extra_selected_apps")
                ?: return@rememberLauncherForActivityResult
            val updatedApps = selectedPackages.mapNotNull { pkg ->
                try {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    LockedApp(pkg, appInfo.loadLabel(pm).toString())
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
            LockStateManager.saveBlockedApps(context, updatedApps)
            blockedApps = updatedApps
        }
    }

    val primaryTextColor = MaterialTheme.colorScheme.onBackground
    val cardColor = MaterialTheme.colorScheme.surface
    val cardTextColor = MaterialTheme.colorScheme.onSurface
    val deleteButtonColor = MaterialTheme.colorScheme.error

    CircularPatternBackground(isDarkTheme = isDarkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {
                            val intent = Intent(context, MenuActivity::class.java)
                            intent.putExtra("selected", 3)
                            context.startActivity(intent)
                        }) {
                            Icon(
                                Icons.Default.Menu,
                                contentDescription = "Menu",
                                tint = primaryTextColor,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "Settings",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent)
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Dark Mode Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = "Dark Mode",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = cardTextColor
                            )
                        }
                        Switch(
                            checked = isDarkTheme,
                            onCheckedChange = { isDark ->
                                ThemeManager.setDarkMode(context, isDark)
                                onThemeChange(isDark)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            )
                        )
                    }
                }

                // Global Blocked Apps Section
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Global Blocked Apps",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = cardTextColor
                            )
                            Text(
                                text = "${blockedApps.size} apps",
                                fontSize = 13.sp,
                                color = cardTextColor.copy(alpha = 0.6f)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                        ) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(5),
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (blockedApps.isNotEmpty()) {
                                    items(blockedApps) { app ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            val iconBitmap = remember(app.packageName) {
                                                try {
                                                    pm.getApplicationIcon(app.packageName).toBitmap().asImageBitmap()
                                                } catch (_: Exception) { null }
                                            }
                                            if (iconBitmap != null) {
                                                Image(
                                                    bitmap = iconBitmap,
                                                    contentDescription = app.appName,
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(CircleShape)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = app.appName,
                                                fontSize = 10.sp,
                                                color = cardTextColor,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                item {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.clickable {
                                            val intent = Intent(context, AppListActivity::class.java)
                                            intent.putExtra("extra_selected_apps", blockedApps.map { it.packageName }.toTypedArray())
                                            appSelectionLauncher.launch(intent)
                                        }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Edit Apps",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Edit",
                                            fontSize = 10.sp,
                                            color = cardTextColor,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Security & App Options Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsRow(
                            title = "Change PIN",
                            icon = Icons.Default.LockReset,
                            onClick = {
                                val intent = Intent(context, ResetPinActivity::class.java).apply {
                                    putExtra("IS_RECOVERY", false)
                                }
                                context.startActivity(intent)
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingsRow(
                            title = "Forgot PIN / Recovery",
                            icon = Icons.Default.Email,
                            subtitle = "Recover Master PIN via verified email OTP",
                            onClick = {
                                val intent = Intent(context, ResetPinActivity::class.java).apply {
                                    putExtra("IS_RECOVERY", true)
                                    putExtra("FROM_LOCK_SCREEN", false)
                                }
                                context.startActivity(intent)
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        val currentRecoveryEmail = remember { AccountSecurityManager.getRegisteredEmail(context) }
                        val isBackendReady = remember { BackendConfig.isConfigured(context) }
                        SettingsRow(
                            title = "Recovery Backend & Email",
                            icon = Icons.Default.Security,
                            subtitle = if (currentRecoveryEmail != null) {
                                "$currentRecoveryEmail • ${if (isBackendReady) "Backend Ready" else "Backend Unconfigured"}"
                            } else {
                                if (isBackendReady) "Backend Ready (No email registered)" else "No verification backend configured"
                            },
                            onClick = {
                                backendUrlInput = BackendConfig.getBaseUrl(context)
                                showBackendConfigDialog = true
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingsRow(
                            title = "Update Biometrics",
                            icon = Icons.Default.Fingerprint,
                            subtitle = "Verify or manage biometric unlock status",
                            onClick = { showUpdateBiometricsFlow = true }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        SettingsRow(
                            title = "Revoke Permissions",
                            icon = Icons.Default.SecurityUpdateWarning,
                            subtitle = "Remove app-lock from all protected applications",
                            onClick = { showRevokeConfirmDialog = true }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                        SettingsRow(
                            title = "About LockNest",
                            icon = Icons.Default.Info,
                            onClick = {
                                context.startActivity(Intent(context, AboutActivity::class.java))
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                        SettingsRow(
                            title = "Terms & Conditions",
                            icon = Icons.Default.Description,
                            onClick = {
                                context.startActivity(Intent(context, TermsAndConditionsActivity::class.java))
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Destructive Actions: Clear All Data
                Button(
                    onClick = { showClearDataDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = deleteButtonColor),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = Color.White
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Clear All Data",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // --- DIALOG 1: REVOKE PERMISSIONS CONFIRMATION (FIGMA SCREEN 1) ---
    if (showRevokeConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeConfirmDialog = false },
            title = {
                Text(
                    text = "Revoke Permissions",
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to revoke permissions from all apps? All currently protected applications will lose LockNest protection.",
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        try {
                            // 1. Clear global blocked apps
                            LockStateManager.clearAllBlockedApps(context)

                            // 2. Clear profile protected app assignments
                            ProfileManager.revokeAllProfileAppLocks(context)

                            // 3. Log revoke event
                            ActivityLogManager.logEvent(
                                context,
                                ActivityLogEntry(
                                    profileName = null,
                                    appName = "All Protected Apps",
                                    packageName = context.packageName,
                                    timestamp = System.currentTimeMillis(),
                                    successful = true
                                )
                            )

                            // 4. Update local state
                            blockedApps = emptyList()

                            showRevokeConfirmDialog = false
                            showRevokeSuccessDialog = true
                        } catch (e: Exception) {
                            showRevokeConfirmDialog = false
                            Toast.makeText(context, "Failed to revoke protections: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("YES", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showRevokeConfirmDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("GO BACK", fontWeight = FontWeight.SemiBold)
                }
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    // --- DIALOG 2: REVOKE PERMISSIONS SUCCESS (FIGMA SCREEN 2) ---
    if (showRevokeSuccessDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeSuccessDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(44.dp)
                )
            },
            title = {
                Text(
                    text = "Permissions Revoked",
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "All app-lock protections have been revoked from your applications.",
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        lineHeight = 22.sp
                    )
                    Text(
                        text = "To disable LockNest's background accessibility service, you can turn it off in Android Accessibility Settings.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showRevokeSuccessDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("OK", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRevokeSuccessDialog = false
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                ) {
                    Text("Accessibility Settings", fontSize = 13.sp)
                }
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    // --- DIALOG 3: CLEAR ALL DATA CONFIRMATION ---
    if (showClearDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearDataDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = deleteButtonColor,
                    modifier = Modifier.size(40.dp)
                )
            },
            title = {
                Text(
                    text = "Clear All Application Data?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "This will permanently erase all saved profiles, master PIN, blocked app lists, and activity logs. The app will return to its initial setup state.\n\nAre you sure you want to proceed?",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDataDialog = false
                        performSafeDataClear(context, activity)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = deleteButtonColor),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Clear Everything", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showClearDataDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    // --- DIALOG 4: RECOVERY BACKEND CONFIGURATION ---
    if (showBackendConfigDialog) {
        AlertDialog(
            onDismissRequest = { showBackendConfigDialog = false },
            title = {
                Text(
                    text = "Recovery Backend Settings",
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val regEmail = AccountSecurityManager.getRegisteredEmail(context) ?: "None registered"
                    val isVerified = AccountSecurityManager.isEmailVerified(context)
                    Text(
                        text = "Recovery Email: $regEmail (${if (isVerified) "Verified" else "Unverified"})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Configure the base URL of your LockNest verification REST API (e.g. https://api.locknest.app):",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                    CustomTextField(
                        value = backendUrlInput,
                        onValueChange = { backendUrlInput = it },
                        placeholder = "https://your-api.domain.com",
                        singleLine = true,
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        BackendConfig.setBaseUrl(context, backendUrlInput)
                        showBackendConfigDialog = false
                        Toast.makeText(context, "Backend URL saved successfully.", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showBackendConfigDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface
        )
    }
}

@Composable
fun SettingsRow(
    title: String,
    icon: ImageVector,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Safely clears application user data using documented Android SDK APIs without invalid shell calls.
 */
fun performSafeDataClear(context: Context, activity: Activity?) {
    try {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val success = am?.clearApplicationUserData() ?: false
        if (!success) {
            fallbackManualClear(context, activity)
        }
    } catch (e: Exception) {
        fallbackManualClear(context, activity)
    }
}

private fun fallbackManualClear(context: Context, activity: Activity?) {
    listOf(
        "lockee_prefs",
        "lockee_profile_prefs",
        "blocked_apps",
        "rate_limit_prefs",
        "lockee_activity_log_prefs",
        "locknest_security_account_prefs",
        "locknest_backend_prefs"
    ).forEach { prefName ->
        context.getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().clear().commit()
    }
    Toast.makeText(context, "All data reset successfully", Toast.LENGTH_SHORT).show()
    activity?.finishAffinity()
}
