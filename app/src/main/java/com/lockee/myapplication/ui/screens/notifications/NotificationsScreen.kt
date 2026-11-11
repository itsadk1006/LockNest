package com.lockee.myapplication.ui.screens.notifications

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SecurityUpdateWarning
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.ui.components.CircularPatternBackground
import com.lockee.myapplication.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

/**
 * Model representing an authentic system notification event.
 * Never invents fake security activity.
 */
data class LockeeNotificationItem(
    val id: String,
    val title: String,
    val message: String,
    val timestamp: Long,
    val isAlert: Boolean,
    val icon: ImageVector
)

private data class NotificationEventMeta(
    val title: String,
    val message: String,
    val isAlert: Boolean,
    val icon: ImageVector
)

/**
 * Notifications screen matching the Figma specifications.
 * Strictly derives all events from real security logs and service statuses:
 * - Activity logs (unauthorized attempts vs authorized unlocks).
 * - Rate limit lockout notices.
 * - Real-time empty state when no notifications exist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf("All") }
    var notificationItems by remember { mutableStateOf<List<LockeeNotificationItem>>(emptyList()) }

    // Load real notification events from actual managers
    LaunchedEffect(Unit) {
        val logs = ActivityLogManager.getLogs(context).sortedByDescending { it.timestamp }
        val items = mutableListOf<LockeeNotificationItem>()

        // Check if there is an active lockout right now
        if (RateLimitManager.isLockedOut(context)) {
            val remainingSec = (RateLimitManager.getRemainingLockoutTime(context) + 999) / 1000
            items.add(
                LockeeNotificationItem(
                    id = "lockout_active",
                    title = "Security Rate Limit Triggered",
                    message = "Too many failed attempts detected. Keypad locked for ${remainingSec}s.",
                    timestamp = System.currentTimeMillis(),
                    isAlert = true,
                    icon = Icons.Default.Warning
                )
            )
        }

        // Map genuine activity logs into notification items
        logs.forEachIndexed { index, entry ->
            val isDenied = !entry.successful
            val (title, message, isAlert, icon) = when {
                entry.appName == "Master PIN Updated" -> {
                    NotificationEventMeta("Master PIN Updated", "The master passcode was securely updated.", false, Icons.Default.LockReset)
                }
                entry.appName == "Master PIN Recovered" -> {
                    NotificationEventMeta("Master PIN Recovered", "Master passcode was reset after device identity verification.", false, Icons.Default.LockReset)
                }
                entry.appName == "Biometrics Updated" -> {
                    NotificationEventMeta("Biometrics Updated", "Biometric unlock was verified and enabled for LockNest.", false, Icons.Default.Fingerprint)
                }
                entry.appName == "Biometrics Disabled" -> {
                    NotificationEventMeta("Biometrics Disabled", "Biometric unlock was turned off in Settings.", false, Icons.Default.Fingerprint)
                }
                entry.appName == "Profile Created" -> {
                    NotificationEventMeta("Profile Created", "Profile '${entry.profileName}' was created.", false, Icons.Default.AddCircle)
                }
                entry.appName == "Profile Deleted" -> {
                    NotificationEventMeta("Profile Deleted", "Profile '${entry.profileName}' was deleted.", false, Icons.Default.Delete)
                }
                entry.appName == "All Protected Apps" -> {
                    NotificationEventMeta("Protections Revoked", "All app-lock protections were revoked from applications.", true, Icons.Default.SecurityUpdateWarning)
                }
                entry.appName.startsWith("Protected Apps") -> {
                    NotificationEventMeta("Protected Apps Updated", "Application lock list was modified.", false, Icons.Default.CheckCircle)
                }
                isDenied -> {
                    NotificationEventMeta(
                        "Unauthorized Access Blocked",
                        "Access denied to ${entry.appName} (${entry.packageName})${if (entry.profileName != null) " under profile '${entry.profileName}'" else ""}.",
                        true,
                        Icons.Default.Security
                    )
                }
                else -> {
                    NotificationEventMeta(
                        "App Unlocked",
                        "Authorized entry verified for ${entry.appName}.",
                        false,
                        Icons.Default.CheckCircle
                    )
                }
            }

            items.add(
                LockeeNotificationItem(
                    id = "log_${entry.timestamp}_$index",
                    title = title,
                    message = message,
                    timestamp = entry.timestamp,
                    isAlert = isAlert,
                    icon = icon
                )
            )
        }

        notificationItems = items
    }

    val filteredItems = remember(notificationItems, selectedFilter) {
        when (selectedFilter) {
            "Alerts" -> notificationItems.filter { it.isAlert }
            "Unlocks" -> notificationItems.filter { !it.isAlert }
            else -> notificationItems
        }
    }

    val isDark = MaterialTheme.colorScheme.background == LockeeDarkBg

    CircularPatternBackground(isDarkTheme = isDark) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Notifications",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }
        ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            // Filter Chips Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("All", "Alerts", "Unlocks").forEach { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = filter,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onBackground
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = LockeePrimaryBlue,
                            containerColor = if (isDark) LockeeDarkSurface else LockeeCardSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) Color.Transparent else if (isDark) LockeeDarkBorder else LockeeCardBorder,
                            enabled = true,
                            selected = isSelected
                        ),
                        shape = RoundedCornerShape(20.dp)
                    )
                }
            }

            if (filteredItems.isEmpty()) {
                // Empty state
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(LockeePrimaryBlue.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsNone,
                                contentDescription = null,
                                tint = LockeePrimaryBlue,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Text(
                            text = "No Notifications",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )

                        Text(
                            text = "Security notifications and app unlock events will appear here.",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        NotificationCard(item = item, isDark = isDark)
                    }
                }
            }
        }
    }
}
}

@Composable
fun NotificationCard(
    item: LockeeNotificationItem,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val containerBg = if (isDark) LockeeDarkSurface else LockeeCardWhite
    val borderColor = if (isDark) LockeeDarkBorder else LockeeCardBorder
    val badgeColor = if (item.isAlert) LockeeRed else LockeeGreen

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Icon Badge
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(24.dp)
                )
            }

            // Notification Details
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Text(
                        text = formatRelativeTime(item.timestamp),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                    )
                }

                Text(
                    text = item.message,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                    lineHeight = 18.sp
                )
            }
        }
    }
}

private fun formatRelativeTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diffMs = now - timestamp

    return when {
        diffMs < 60_000L -> "Just now"
        diffMs < 3600_000L -> "${(diffMs / 60_000L).coerceAtLeast(1)}m ago"
        diffMs < 86400_000L -> "${diffMs / 3600_000L}h ago"
        else -> {
            val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
            sdf.format(Date(timestamp))
        }
    }
}
