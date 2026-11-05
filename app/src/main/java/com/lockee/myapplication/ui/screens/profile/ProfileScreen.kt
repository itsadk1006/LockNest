package com.lockee.myapplication.ui.screens.profile

import ProfileCard
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.model.LockedApp
import com.lockee.myapplication.security.model.Profile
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
    val logoResId = if (isDark) R.drawable.lockee_logo_4 else R.drawable.lockee_logo_3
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

    val backgroundColor = MaterialTheme.colorScheme.background
    val primaryTextColor = MaterialTheme.colorScheme.onBackground
    val savedProfilesContainerColor = MaterialTheme.colorScheme.surface

    Scaffold(
        containerColor = backgroundColor,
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

                title = { Image(painterResource(logoResId), "Lockee Logo", modifier = Modifier.size(100.dp)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp)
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
            verticalArrangement = Arrangement.spacedBy(24.dp)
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
                                Icon(Icons.Default.Sort, contentDescription = "Sort", tint = primaryTextColor)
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
                            .clip(RoundedCornerShape(16.dp))
                            .background(savedProfilesContainerColor)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    refreshData()
                    launchAppSelector(newProfile)
                },
                existingNames = profiles.map { it.name }
            )
        }
    }
}

@Composable
fun EmptyProfilesState(
    containerColor: Color,
    contentColor: Color,
    onCreateClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(containerColor.copy(alpha = 0.5f))
            .padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(70.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.LibraryAdd,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(32.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "No Profiles Yet",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = contentColor
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Create a profile to group your locked apps (e.g., 'Work', 'Sleep').",
            fontSize = 14.sp,
            color = contentColor.copy(alpha = 0.8f),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = onCreateClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = contentColor,
                contentColor = MaterialTheme.colorScheme.background
            ),
            shape = RoundedCornerShape(50)
        ) {
            Text("Create Profile")
        }
    }
}

@Composable
fun ActiveProfileCard(profile: Profile) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(profile.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text("Active", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), fontSize = 16.sp)
            }
            ProfileAvatar(profile, 60.dp)
        }
    }
}

@Composable
private fun SectionHeader(title: String, color: Color) {
    Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = color)
}

@Composable
fun ProfileAvatar(profile: Profile, size: Dp) {
    val profileColor = if (profile.color == 0) Color.DarkGray else Color(profile.color)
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
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(8.dp))
                Text("Action Required", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "To lock apps, enable the 'Lockee Accessibility Services' and 'Lockee Application Protection Services' in your phone's settings.",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                fontSize = 14.sp
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(50),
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