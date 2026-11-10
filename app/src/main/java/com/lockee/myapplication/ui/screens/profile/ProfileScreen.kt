package com.lockee.myapplication.ui.screens.profile

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.lifecycle.lifecycleScope
import com.lockee.myapplication.AppListActivity
import com.lockee.myapplication.AppLockService
import com.lockee.myapplication.R
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.security.model.LockedApp
import com.lockee.myapplication.security.model.Profile
import com.lockee.myapplication.ui.components.CircularPatternBackground
import com.lockee.myapplication.ui.components.ProfileCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SortCriteria {
    RECENTLY_USED,
    ALPHABETICAL
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen() {
    val context = LocalContext.current
    val pm = context.packageManager
    val isDark = com.lockee.myapplication.ui.theme.ThemeManager.isDarkMode(context)
    var profiles by remember { mutableStateOf(ProfileManager.getProfiles(context)) }
    var activeProfile by remember { mutableStateOf(ProfileManager.getActiveProfile(context)) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<Profile?>(null) }
    var isServiceEnabled by remember {
        mutableStateOf(isAccessibilityServiceEnabled(context, AppLockService::class.java))
    }
    var sortCriteria by remember { mutableStateOf(SortCriteria.RECENTLY_USED) }
    var sortAscending by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    fun refreshData() {
        profiles = ProfileManager.getProfiles(context)
        activeProfile = ProfileManager.getActiveProfile(context)
        isServiceEnabled = isAccessibilityServiceEnabled(context, AppLockService::class.java)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                lifecycleOwner.lifecycleScope.launch {
                    delay(500)
                    refreshData()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val appSelectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val selectedPackages = result.data?.getStringArrayListExtra(AppListActivity.EXTRA_SELECTED_APPS)
                ?: return@rememberLauncherForActivityResult
            val lockedApps = selectedPackages.mapNotNull {
                try {
                    val appInfo = pm.getApplicationInfo(it, 0)
                    LockedApp(packageName = it, appName = appInfo.loadLabel(pm).toString())
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
            editingProfile?.let { profile ->
                val updatedProfiles = profiles.map {
                    if (it.name == profile.name) it.copy(lockedApps = lockedApps) else it
                }
                ProfileManager.saveProfiles(context, updatedProfiles)
            }
            refreshData()
            editingProfile = null
        }
    }

    fun launchAppSelector(profile: Profile?) {
        editingProfile = profile
        val intent = Intent(context, AppListActivity::class.java)
        profile?.let {
            intent.putExtra("extra_selected_apps", it.lockedApps.map { app -> app.packageName }.toTypedArray())
        }
        appSelectionLauncher.launch(intent)
    }

    val sortedProfiles = remember(profiles, sortCriteria, sortAscending) {
        val comparator: Comparator<Profile> = when (sortCriteria) {
            SortCriteria.RECENTLY_USED -> compareBy { it.lastUsed }
            SortCriteria.ALPHABETICAL -> compareBy { it.name }
        }
        if (sortAscending) profiles.sortedWith(comparator) else profiles.sortedWith(comparator.reversed())
    }

    val primaryTextColor = MaterialTheme.colorScheme.onBackground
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
                            Icon(Icons.Default.Menu, "Menu", tint = primaryTextColor, modifier = Modifier.size(28.dp))
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "LockNest",
                                fontSize = 22.sp,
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
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent)
                )
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { showCreateDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Add, "Add")
                    Spacer(Modifier.width(8.dp))
                    Text("New Profile", fontWeight = FontWeight.Bold)
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (!isServiceEnabled) {
                    item { EnableServiceCard { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
                }
                item { activeProfile?.let { ActiveProfileCard(it) } }

                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionHeader("Saved Profiles", primaryTextColor)
                        Spacer(modifier = Modifier.weight(1f))

                        if (profiles.isNotEmpty()) {
                            IconButton(onClick = { sortAscending = !sortAscending }) {
                                Icon(
                                    if (sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                    contentDescription = "Sort Order",
                                    tint = primaryTextColor
                                )
                            }
                            Box {
                                IconButton(onClick = { showSortMenu = true }) {
                                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort", tint = primaryTextColor)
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

                item {
                    if (sortedProfiles.isEmpty()) {
                        EmptyProfilesState(
                            containerColor = savedProfilesContainerColor,
                            contentColor = primaryTextColor,
                            onCreateClick = { showCreateDialog = true }
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(savedProfilesContainerColor)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            sortedProfiles.forEach { profile ->
                                ProfileCard(
                                    profile = profile,
                                    isActive = profile.name == activeProfile?.name,
                                    onEdit = {
                                        val intent = Intent(context, ProfileManagerActivity::class.java)
                                        intent.putExtra("profile_name", profile.name)
                                        context.startActivity(intent)
                                    },
                                    onClick = {
                                        ProfileManager.setActiveProfile(context, if (profile.name == activeProfile?.name) null else profile.name)
                                        refreshData()
                                    }
                                )
                            }
                        }
                    }
                }
            }
            if (showCreateDialog) {
                CreateProfileDialog(
                    onDismiss = { showCreateDialog = false },
                    onCreate = { profileName ->
                        showCreateDialog = false
                        val newProfile = Profile(profileName, emptyList())
                        ProfileManager.saveProfiles(context, profiles + newProfile)
                        ActivityLogManager.logEvent(
                            context,
                            ActivityLogEntry(
                                profileName = profileName,
                                appName = "Profile Created",
                                packageName = context.packageName,
                                timestamp = System.currentTimeMillis(),
                                successful = true
                            )
                        )
                        refreshData()
                        launchAppSelector(newProfile)
                    },
                    existingNames = profiles.map { it.name }
                )
            }
        }
    }
}

@Composable
fun EmptyProfilesState(
    containerColor: Color,
    contentColor: Color,
    onCreateClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 40.dp, horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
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
                color = contentColor.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onCreateClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(16.dp),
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
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ACTIVE PROFILE", color = Color(0xFF10B981), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(profile.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text("${profile.lockedApps.size} apps protected", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), fontSize = 14.sp)
            }
            ProfileAvatar(profile, 56.dp)
        }
    }
}

@Composable
private fun SectionHeader(title: String, color: Color) {
    Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = color)
}

@Composable
fun ProfileAvatar(profile: Profile, size: Dp) {
    val profileColor = if (profile.color == 0) MaterialTheme.colorScheme.primary else Color(profile.color)
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(profileColor),
        contentAlignment = Alignment.Center
    ) {
        val iconTint = if (profileColor.luminance() < 0.5f) Color.White else Color.Black
        Icon(painterResource(R.drawable.user_1), "Profile Avatar", tint = iconTint, modifier = Modifier.size(size * 0.6f))
    }
}

@Composable
fun EnableServiceCard(onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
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
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                fontSize = 14.sp
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Go to Settings", color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

private fun isAccessibilityServiceEnabled(context: Context, service: Class<*>): Boolean {
    val serviceId = ComponentName(context, service).flattenToString()
    val enabledServices = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    return enabledServices?.contains(serviceId) == true
}