package com.lockee.myapplication.ui.screens.activitylogs

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.ui.screens.menu.MenuActivity
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityLogsScreen(activity: Activity) {
    val context = LocalContext.current
    var logs by remember { mutableStateOf<List<ActivityLogEntry>>(emptyList()) }

    LaunchedEffect(Unit) {
        logs = ActivityLogManager.getLogs(context)
    }

    val primaryTextColor = MaterialTheme.colorScheme.onBackground
    val gradientBrush = Brush.radialGradient(
        colors = listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background),
        radius = 1200f
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradientBrush)
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {
                            val intent = Intent(activity, MenuActivity::class.java)
                            intent.putExtra("selected", 2)
                            activity.startActivity(intent)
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
                            text = "Activity Logs",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            }
        ) { padding ->
            if (logs.isEmpty()) {
                EmptyLogsState(
                    modifier = Modifier.padding(padding),
                    color = primaryTextColor
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(logs) { log ->
                        LogEntryCard(log)
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyLogsState(
    modifier: Modifier = Modifier,
    color: Color
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(100.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = color.copy(alpha = 0.6f),
                modifier = Modifier.size(48.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "No Activity Yet",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Attempts to open locked apps will appear here.",
            fontSize = 15.sp,
            color = color.copy(alpha = 0.7f),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun LogEntryCard(entry: ActivityLogEntry) {
    val backgroundColor = if (entry.successful) Color(0xFFC8E6C9) else Color(0xFFFFCDD2)
    val sdfDate = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    val sdfTime = SimpleDateFormat("hh:mm a", Locale.getDefault())

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = backgroundColor)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.appName, fontWeight = FontWeight.Bold, color = Color.Black.copy(alpha = 0.8f))
                Text(
                    "Profile: ${entry.profileName ?: "None"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Black.copy(alpha = 0.6f)
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    sdfDate.format(Date(entry.timestamp)),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Black.copy(alpha = 0.6f)
                )
                Text(
                    sdfTime.format(Date(entry.timestamp)),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Black.copy(alpha = 0.6f)
                )
            }
        }
    }
}