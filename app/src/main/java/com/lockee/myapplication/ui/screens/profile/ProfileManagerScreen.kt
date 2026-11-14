package com.lockee.myapplication.ui.screens.profile

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.github.skydoves.colorpicker.compose.BrightnessSlider
import com.github.skydoves.colorpicker.compose.HsvColorPicker
import com.github.skydoves.colorpicker.compose.rememberColorPickerController
import com.lockee.myapplication.AppListActivity
import com.lockee.myapplication.AppListScreen
import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.R
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.RenameProfileResult
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.security.model.LockedApp
import com.lockee.myapplication.security.model.Profile
import com.lockee.myapplication.ui.components.CircularPatternBackground
import com.lockee.myapplication.ui.components.MasterPinVerificationView
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.ThemeManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileManagerScreen(profileName: String) {
    val context = LocalContext.current
    val pm = context.packageManager
    val activity = context as? Activity
    val isDark = ThemeManager.isDarkMode(context)

    var allProfiles by remember { mutableStateOf<List<Profile>>(ProfileManager.getProfiles(context)) }
    var profile by remember { mutableStateOf(allProfiles.find { it.name == profileName }) }
    var apps by remember { mutableStateOf(profile?.lockedApps ?: emptyList()) }
    var name by remember { mutableStateOf(profile?.name ?: profileName) }

    var showColorDialog by remember { mutableStateOf(false) }
    var showNameDialog by remember { mutableStateOf(false) }
    var showSecureDeleteFlow by remember { mutableStateOf(false) }
    var showPinVerificationForEditApps by remember { mutableStateOf(false) }
    var showAppSelection by remember { mutableStateOf(false) }

    var selectedColor by remember {
        mutableStateOf(
            profile?.color?.let { if (it == 0) LockeePrimaryBlue else Color(it) } ?: LockeePrimaryBlue
        )
    }
    val prevColor = remember { mutableStateOf(selectedColor) }

    val appSelectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val selectedPackages = result.data?.getStringArrayListExtra("extra_selected_apps")
                ?: return@rememberLauncherForActivityResult
            val updatedApps = selectedPackages.mapNotNull {
                try {
                    val appInfo = pm.getApplicationInfo(it, 0)
                    LockedApp(
                        packageName = it,
                        appName = appInfo.loadLabel(pm).toString()
                    )
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
            val updatedProfiles = ProfileManager.getProfiles(context).map {
                if (it.name == name) it.copy(lockedApps = updatedApps) else it
            }
            ProfileManager.saveProfiles(context, updatedProfiles)
            allProfiles = updatedProfiles
            profile = updatedProfiles.find { it.name == name }
            val deselectedPackages = apps.map { it.packageName }.toSet() - selectedPackages.toSet()
            if (deselectedPackages.isNotEmpty()) {
                LockStateManager.clearSessions(deselectedPackages)
            }
            apps = updatedApps
        }
    }

    if (showPinVerificationForEditApps) {
        MasterPinVerificationView(
            title = "Master PIN Required",
            subtitle = "Enter your 6-digit Master PIN to edit blocked apps for '$name'",
            verifyAndAdvance = { candidatePin ->
                !RateLimitManager.isLockedOut(context) &&
                    PinManager.verifyPin(context, candidatePin)
            },
            onVerified = {
                showPinVerificationForEditApps = false
                showAppSelection = true
            },
            onCancel = {
                showPinVerificationForEditApps = false
            }
        )
        return
    }

    if (showAppSelection) {
        CircularPatternBackground(isDarkTheme = isDark) {
            AppListScreen(
                apps = remember(context, name) {
                    AppListActivity.getAvailableInstalledApps(
                        context = context,
                        masterBlockedApps = LockStateManager.getBlockedApps(context).map { it.packageName }.toSet(),
                        preselectedPackages = apps.map { it.packageName }.toSet()
                    )
                },
                initialSelection = remember(apps) { apps.map { it.packageName } },
                onSave = { selectedPackages ->
                    val updatedApps = selectedPackages.mapNotNull { pkg ->
                        try {
                            val appInfo = pm.getApplicationInfo(pkg, 0)
                            LockedApp(
                                packageName = pkg,
                                appName = appInfo.loadLabel(pm).toString()
                            )
                        } catch (_: PackageManager.NameNotFoundException) {
                            null
                        }
                    }
                    val currentProfiles = ProfileManager.getProfiles(context)
                    val updatedProfiles = currentProfiles.map {
                        if (it.name == name) it.copy(lockedApps = updatedApps) else it
                    }
                    ProfileManager.saveProfiles(context, updatedProfiles)
                    allProfiles = updatedProfiles
                    profile = updatedProfiles.find { it.name == name }
                    val deselectedPackages = apps.map { it.packageName }.toSet() - selectedPackages.toSet()
                    if (deselectedPackages.isNotEmpty()) {
                        LockStateManager.clearSessions(deselectedPackages)
                    }
                    apps = updatedApps

                    ActivityLogManager.logEvent(
                        context,
                        ActivityLogEntry(
                            profileName = name,
                            appName = "Updated Protected Apps (${updatedApps.size})",
                            packageName = context.packageName,
                            timestamp = System.currentTimeMillis(),
                            successful = true
                        )
                    )

                    showAppSelection = false
                },
                onBackPressed = {
                    showAppSelection = false
                }
            )
        }
        return
    }

    if (showSecureDeleteFlow) {
        SecureDeleteProfileFlow(
            profileName = name,
            appCount = apps.size,
            onCancel = { showSecureDeleteFlow = false },
            onDeletionComplete = {
                activity?.setResult(Activity.RESULT_OK)
                activity?.finish()
            }
        )
        return
    }

    val primaryTextColor = MaterialTheme.colorScheme.onBackground
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val cardColor = MaterialTheme.colorScheme.surface
    val deleteButtonColor = MaterialTheme.colorScheme.error

    CircularPatternBackground(isDarkTheme = isDark) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = "Manage Profile",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = primaryTextColor
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { activity?.finish() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = primaryTextColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent)
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Profile Avatar & Name Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape)
                                .background(selectedColor),
                            contentAlignment = Alignment.Center
                        ) {
                            val iconTint = if (selectedColor.isDark()) Color.White else Color.Black
                            Image(
                                painter = painterResource(id = R.drawable.user_1),
                                contentDescription = "Profile Avatar",
                                colorFilter = ColorFilter.tint(iconTint),
                                modifier = Modifier.size(52.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = name,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ChipButton(
                                text = "Edit Name",
                                icon = Icons.Default.Edit,
                                onClick = { showNameDialog = true }
                            )
                            ChipButton(
                                text = "Edit Color",
                                icon = Icons.Default.Palette,
                                onClick = {
                                    prevColor.value = selectedColor
                                    showColorDialog = true
                                }
                            )
                        }
                    }
                }

                // Blocked Apps Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Blocked Apps",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryTextColor
                            )
                            Text(
                                text = "${apps.size} selected",
                                fontSize = 14.sp,
                                color = secondaryTextColor,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (apps.isEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(120.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "No apps selected for this profile yet",
                                            color = secondaryTextColor,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            } else {
                                items(apps) { app -> AppIcon(app, pm, primaryTextColor) }
                            }
                            item {
                                EditAppsIcon(onClick = {
                                    showPinVerificationForEditApps = true
                                })
                            }
                        }
                    }
                }

                // Delete Profile Button (triggers 4-step authenticated deletion flow)
                Button(
                    onClick = { showSecureDeleteFlow = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = deleteButtonColor)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = Color.White
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Delete Profile",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
    }

    if (showNameDialog) {
        var newName by remember { mutableStateOf(name) }
        var renameError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface,
            onDismissRequest = { showNameDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    "Edit Profile Name",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = {
                            newName = it
                            renameError = null
                        },
                        label = { Text("Profile Name") },
                        isError = renameError != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedLabelColor = MaterialTheme.colorScheme.primary,
                            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            cursorColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    if (renameError != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = renameError ?: "",
                            color = LockeeRed,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (val result = ProfileManager.renameProfile(context, name, newName)) {
                            is RenameProfileResult.Success -> {
                                name = result.updatedProfile.name
                                allProfiles = ProfileManager.getProfiles(context)
                                profile = result.updatedProfile
                                showNameDialog = false
                            }
                            is RenameProfileResult.Failure -> {
                                renameError = result.errorMessage
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        )
    }

    if (showColorDialog) {
        val controller = rememberColorPickerController()
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface,
            onDismissRequest = { selectedColor = prevColor.value; showColorDialog = false },
            title = { Text("Select Profile Color", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    HsvColorPicker(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        controller = controller,
                        initialColor = selectedColor,
                        onColorChanged = { envelope -> selectedColor = envelope.color }
                    )
                    Spacer(Modifier.height(16.dp))
                    BrightnessSlider(
                        controller = controller,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val updatedProfiles = ProfileManager.getProfiles(context).map { p ->
                            if (p.name == name) p.copy(color = selectedColor.toArgb()) else p
                        }
                        ProfileManager.saveProfiles(context, updatedProfiles)
                        allProfiles = updatedProfiles
                        profile = updatedProfiles.find { it.name == name }
                        prevColor.value = selectedColor
                        showColorDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) { Text("Confirm", color = MaterialTheme.colorScheme.onPrimary) }
            },
            dismissButton = {
                TextButton(onClick = { selectedColor = prevColor.value; showColorDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        )
    }
}

fun Color.isDark(): Boolean {
    val red = this.red * 255
    val green = this.green * 255
    val blue = this.blue * 255
    val luminance = (0.299 * red + 0.587 * green + 0.114 * blue)
    return luminance < 128
}

@Composable
private fun ChipButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    }
}

@Composable
fun AppIcon(app: LockedApp, pm: PackageManager, textColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val icon = remember(app.packageName) {
            try { pm.getApplicationIcon(app.packageName).toBitmap().asImageBitmap() } catch (e: Exception) { null }
        }
        val iconSize = 48.dp
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = app.appName,
                modifier = Modifier
                    .size(iconSize)
                    .clip(RoundedCornerShape(12.dp))
            )
        } else {
            Box(
                Modifier
                    .size(iconSize)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.LightGray)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = app.appName,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            color = textColor
        )
    }
}

@Composable
fun EditAppsIcon(onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val iconSize = 48.dp
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Edit,
                contentDescription = "Edit Apps",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Edit",
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
