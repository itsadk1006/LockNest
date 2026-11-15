package com.lockee.myapplication.ui.screens.profile

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.AppLockService
import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.ProtectionState
import com.lockee.myapplication.R
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.admin.DeviceAdminManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.security.model.Profile
import com.lockee.myapplication.ui.components.CircularPatternBackground
import com.lockee.myapplication.ui.components.MasterPinVerificationView
import com.lockee.myapplication.ui.components.ProfileCard
import com.lockee.myapplication.ui.components.ProfileSwitchAuthDialog
import com.lockee.myapplication.ui.theme.LockeeGreen
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.ThemeManager

enum class SortCriteria {
    RECENTLY_USED,
    ALPHABETICAL
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen() {
    val context = LocalContext.current
    val isDark = ThemeManager.isDarkMode(context)
    var profiles by remember { mutableStateOf(ProfileManager.getProfiles(context)) }
    var activeProfile by remember { mutableStateOf(ProfileManager.getActiveProfile(context)) }
    var showCreateScreen by remember { mutableStateOf(false) }
    var isServiceEnabled by remember {
        mutableStateOf(isAccessibilityServiceEnabled(context, AppLockService::class.java))
    }
    var isDeviceAdminActive by remember {
        mutableStateOf(DeviceAdminManager.isDeviceAdminActive(context))
    }
    var sortCriteria by remember { mutableStateOf(SortCriteria.RECENTLY_USED) }
    var sortAscending by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var pendingProfileToSwitch by remember { mutableStateOf<Profile?>(null) }
    var showPinVerificationForDeviceAdmin by remember { mutableStateOf(false) }

    val deviceAdminLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        Log.d("LockNestDeviceAdmin", "Step 9: Activation screen result received: resultCode=${result.resultCode}")
        LockStateManager.isAwaitingExternalAuth = false
        ProtectionState.isDeviceAdminActivationInProgress = false
        val isActive = DeviceAdminManager.isDeviceAdminActive(context)
        Log.d("LockNestDeviceAdmin", "Step 10: isAdminActive() check: isActive=$isActive")
        isDeviceAdminActive = isActive
        Log.d("LockNestDeviceAdmin", "Step 11: Dashboard refreshed with isDeviceAdminActive=$isActive")
        if (isActive) {
            Toast.makeText(context, "Anti-Tamper Protection Active", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Device Administrator activation cancelled.", Toast.LENGTH_SHORT).show()
        }
    }

    fun refreshData() {
        profiles = ProfileManager.getProfiles(context)
        activeProfile = ProfileManager.getActiveProfile(context)
        isServiceEnabled = isAccessibilityServiceEnabled(context, AppLockService::class.java)
        val active = DeviceAdminManager.isDeviceAdminActive(context)
        isDeviceAdminActive = active
        Log.d("LockNestDeviceAdmin", "refreshData: isDeviceAdminActive=$active, isServiceEnabled=$isServiceEnabled")
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                LockStateManager.isAwaitingExternalAuth = false
                ProtectionState.isDeviceAdminActivationInProgress = false
                refreshData()
                Log.d("LockNestDeviceAdmin", "Step 11: Dashboard resumed, refreshed status: isDeviceAdminActive=$isDeviceAdminActive")
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showPinVerificationForDeviceAdmin) {
        MasterPinVerificationView(
            title = "Master PIN Required",
            subtitle = "Enter your 6-digit Master PIN to activate Device Administrator protection.",
            verifyAndAdvance = { candidatePin ->
                val ok = !RateLimitManager.isLockedOut(context) &&
                    PinManager.verifyPin(context, candidatePin)
                if (ok) {
                    Log.d("LockNestDeviceAdmin", "Step 4: Master PIN verified successfully")
                } else {
                    Log.w("LockNestDeviceAdmin", "Step 4: Master PIN verification failed")
                }
                ok
            },
            onVerified = {
                Log.d("LockNestDeviceAdmin", "Step 5: Activation-flow state changed to in-progress")
                showPinVerificationForDeviceAdmin = false
                LockStateManager.isAwaitingExternalAuth = true
                ProtectionState.isDeviceAdminActivationInProgress = true
                try {
                    val componentName = DeviceAdminManager.getDeviceAdminComponent(context)
                    Log.d("LockNestDeviceAdmin", "Step 6: Device Administrator ComponentName: $componentName")
                    val intent = DeviceAdminManager.createEnableAdminIntent(context)
                    Log.d("LockNestDeviceAdmin", "Step 7: Activation Intent created with action=${intent.action}")
                    Log.d("LockNestDeviceAdmin", "Step 8: Launching Device Administrator activation screen")
                    deviceAdminLauncher.launch(intent)
                } catch (e: Exception) {
                    Log.e("LockNestDeviceAdmin", "Step 8: Failed to launch Device Administrator activation screen", e)
                    LockStateManager.isAwaitingExternalAuth = false
                    ProtectionState.isDeviceAdminActivationInProgress = false
                    Toast.makeText(context, "Failed to launch Device Administrator activation: ${e.localizedMessage ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                }
            },
            onCancel = {
                Log.d("LockNestDeviceAdmin", "Step 4: Master PIN verification cancelled by user")
                showPinVerificationForDeviceAdmin = false
                LockStateManager.isAwaitingExternalAuth = false
                ProtectionState.isDeviceAdminActivationInProgress = false
                Toast.makeText(context, "Device Administrator activation cancelled.", Toast.LENGTH_SHORT).show()
            }
        )
        return
    }

    if (showCreateScreen) {
        CreateProfileScreen(
            existingNames = profiles.map { it.name },
            onBack = { showCreateScreen = false },
            onProfileCreated = {
                refreshData()
                showCreateScreen = false
            }
        )
        return
    }

    val sortedProfiles = remember(profiles, sortCriteria, sortAscending) {
        val comparator: Comparator<Profile> = when (sortCriteria) {
            SortCriteria.RECENTLY_USED -> compareBy { it.lastUsed }
            SortCriteria.ALPHABETICAL -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        if (sortAscending) profiles.sortedWith(comparator) else profiles.sortedWith(comparator.reversed())
    }

    val primaryTextColor = MaterialTheme.colorScheme.onBackground
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val savedProfilesContainerColor = MaterialTheme.colorScheme.surface

    CircularPatternBackground(isDarkTheme = isDark) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {
                            val intent = Intent(context, com.lockee.myapplication.ui.screens.menu.MenuActivity::class.java)
                            intent.putExtra("selected", 1)
                            context.startActivity(intent)
                        }) {
                            Icon(Icons.Default.Menu, "Menu", tint = primaryTextColor, modifier = Modifier.size(26.dp))
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(LockeePrimaryBlue.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = LockeePrimaryBlue,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "LockNest",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryTextColor
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            val intent = Intent(context, com.lockee.myapplication.ui.screens.notifications.NotificationsActivity::class.java)
                            context.startActivity(intent)
                        }) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = "Notifications",
                                tint = primaryTextColor,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent)
                )
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { showCreateScreen = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Create New Profile")
                    Spacer(Modifier.width(8.dp))
                    Text("New Profile", fontWeight = FontWeight.Bold)
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!isServiceEnabled) {
                    item {
                        EnableServiceCard {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    }
                }

                item {
                    AntiTamperCard(
                        isActive = isDeviceAdminActive,
                        onActivateClick = {
                            Log.d("LockNestDeviceAdmin", "Step 1: Activate Protection button clicked")
                            val currentlyActive = DeviceAdminManager.isDeviceAdminActive(context)
                            Log.d("LockNestDeviceAdmin", "Step 2: Current administrator status checked: isActive=$currentlyActive")
                            if (currentlyActive) {
                                isDeviceAdminActive = true
                                Toast.makeText(context, "Anti-Tamper Protection is already active.", Toast.LENGTH_SHORT).show()
                            } else {
                                Log.d("LockNestDeviceAdmin", "Step 3: Launching Master PIN verification view")
                                showPinVerificationForDeviceAdmin = true
                            }
                        }
                    )
                }

                activeProfile?.let { currentActive ->
                    item {
                        ActiveProfileCard(currentActive)
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader("Saved Profiles", primaryTextColor)
                        Spacer(modifier = Modifier.weight(1f))

                        if (profiles.isNotEmpty()) {
                            IconButton(onClick = { sortAscending = !sortAscending }) {
                                Icon(
                                    if (sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                    contentDescription = "Sort Order",
                                    tint = secondaryTextColor
                                )
                            }
                            Box {
                                IconButton(onClick = { showSortMenu = true }) {
                                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort", tint = secondaryTextColor)
                                }
                                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                    DropdownMenuItem(text = { Text("Recently Used") }, onClick = {
                                        sortCriteria = SortCriteria.RECENTLY_USED
                                        showSortMenu = false
                                    })
                                    DropdownMenuItem(text = { Text("Alphabetical") }, onClick = {
                                        sortCriteria = SortCriteria.ALPHABETICAL
                                        showSortMenu = false
                                    })
                                }
                            }
                        }
                    }
                }

                if (sortedProfiles.isEmpty()) {
                    item {
                        EmptyProfilesState(
                            containerColor = savedProfilesContainerColor,
                            contentColor = primaryTextColor,
                            secondaryColor = secondaryTextColor,
                            onCreateClick = { showCreateScreen = true }
                        )
                    }
                } else {
                    items(sortedProfiles, key = { it.name }) { profile ->
                        ProfileCard(
                            profile = profile,
                            isActive = profile.name == activeProfile?.name,
                            onEdit = {
                                val intent = Intent(context, ProfileManagerActivity::class.java)
                                intent.putExtra("profile_name", profile.name)
                                intent.putExtra("PROFILE_ID", profile.name)
                                context.startActivity(intent)
                            },
                            onClick = {
                                if (profile.name == activeProfile?.name) {
                                    ProfileManager.setActiveProfile(context, null)
                                    ActivityLogManager.logEvent(
                                        context,
                                        ActivityLogEntry(
                                            profileName = profile.name,
                                            appName = "Profile Deactivated: ${profile.name}",
                                            packageName = context.packageName,
                                            timestamp = System.currentTimeMillis(),
                                            successful = true
                                        )
                                    )
                                    refreshData()
                                } else {
                                    pendingProfileToSwitch = profile
                                }
                            }
                        )
                    }
                }
            }
        }

        if (pendingProfileToSwitch != null) {
            val target = pendingProfileToSwitch!!
            ProfileSwitchAuthDialog(
                targetProfile = target,
                onAuthenticated = {
                    ProfileManager.setActiveProfile(context, target.name)
                    ActivityLogManager.logEvent(
                        context,
                        ActivityLogEntry(
                            profileName = target.name,
                            appName = "Profile Switched to ${target.name}",
                            packageName = context.packageName,
                            timestamp = System.currentTimeMillis(),
                            successful = true
                        )
                    )
                    pendingProfileToSwitch = null
                    refreshData()
                },
                onDismiss = {
                    ActivityLogManager.logEvent(
                        context,
                        ActivityLogEntry(
                            profileName = target.name,
                            appName = "Profile Switch Cancelled: ${target.name}",
                            packageName = context.packageName,
                            timestamp = System.currentTimeMillis(),
                            successful = false
                        )
                    )
                    pendingProfileToSwitch = null
                }
            )
        }
    }
}

@Composable
fun EmptyProfilesState(
    containerColor: Color,
    contentColor: Color,
    secondaryColor: Color,
    onCreateClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 36.dp, horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "No Profiles Created",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Create a profile to group and lock your applications (e.g. 'Work', 'Social', 'Personal').",
                fontSize = 14.sp,
                color = secondaryColor,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onCreateClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Create Profile", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun ActiveProfileCard(profile: Profile) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(LockeeGreen)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ACTIVE PROFILE",
                        color = LockeeGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = profile.name,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                val count = profile.lockedApps.size
                val label = if (count == 1) "1 app protected" else "$count apps protected"
                Text(
                    text = label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
            ProfileAvatar(profile, 54.dp)
        }
    }
}

@Composable
private fun SectionHeader(title: String, color: Color) {
    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color)
}

@Composable
fun ProfileAvatar(profile: Profile, size: Dp) {
    val profileColor = if (profile.color == 0) MaterialTheme.colorScheme.primary else Color(profile.color)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(profileColor),
        contentAlignment = Alignment.Center
    ) {
        val iconTint = if (profileColor.luminance() < 0.5f) Color.White else Color.Black
        Icon(painterResource(R.drawable.user_1), "Profile Avatar", tint = iconTint, modifier = Modifier.size(size * 0.58f))
    }
}

@Composable
fun EnableServiceCard(onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = Color(0xFFF59E0B))
                Spacer(Modifier.width(8.dp))
                Text("Action Required", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "To lock apps, enable the 'LockNest Accessibility Services' and 'LockNest Application Protection Services' in your phone's settings.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                )
            ) {
                Text("Go to Settings", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun isAccessibilityServiceEnabled(context: Context, service: Class<*>): Boolean {
    val serviceId = ComponentName(context, service).flattenToString()
    val enabledServices = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    return enabledServices?.contains(serviceId) == true
}
