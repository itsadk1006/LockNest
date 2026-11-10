package com.lockee.myapplication

import android.app.Activity
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.ui.components.CircularPatternBackground
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class AppListActivity : ComponentActivity() {

    companion object {
        const val EXTRA_SELECTED_APPS = "extra_selected_apps"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialSelection = intent.getStringArrayExtra(EXTRA_SELECTED_APPS)?.toList() ?: emptyList()
        val masterBlockedApps = LockStateManager.getBlockedApps(this).map { it.packageName }.toSet()

        setContent {
            val isDark = ThemeManager.isDarkMode(this)
            LockeeTheme(darkTheme = isDark) {
                var showDiscardDialog by remember { mutableStateOf(false) }

                val onBackPressedCallback = object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        showDiscardDialog = true
                    }
                }
                onBackPressedDispatcher.addCallback(this, onBackPressedCallback)

                if (showDiscardDialog) {
                    DiscardChangesDialog(
                        onConfirm = {
                            showDiscardDialog = false
                            finish()
                        },
                        onDismiss = { showDiscardDialog = false }
                    )
                }

                CircularPatternBackground(isDarkTheme = isDark) {
                    AppListScreen(
                        apps = getInstalledApps(masterBlockedApps),
                        initialSelection = initialSelection,
                        onSave = { selectedApps ->
                            ActivityLogManager.logEvent(
                                this@AppListActivity,
                                ActivityLogEntry(
                                    profileName = null,
                                    appName = "Protected Apps (${selectedApps.size})",
                                    packageName = "SECURITY_APP_PROTECTION",
                                    timestamp = System.currentTimeMillis(),
                                    successful = true
                                )
                            )
                            val resultIntent = Intent()
                            resultIntent.putExtra(EXTRA_SELECTED_APPS, ArrayList(selectedApps))
                            setResult(Activity.RESULT_OK, resultIntent)
                            finish()
                        },
                        onBackPressed = { showDiscardDialog = true }
                    )
                }
            }
        }
    }

    private fun getInstalledApps(masterBlockedApps: Set<String>): List<ResolveInfo> {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(mainIntent, 0)
            .filter {
                val packageName = it.activityInfo.packageName
                packageName != this.packageName && !masterBlockedApps.contains(packageName)
            }
            .sortedBy { it.loadLabel(packageManager).toString() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppListScreen(
    apps: List<ResolveInfo>,
    initialSelection: List<String>,
    onSave: (List<String>) -> Unit,
    onBackPressed: () -> Unit
) {
    val pm = LocalContext.current.packageManager
    var selectedAppPackages by remember { mutableStateOf(initialSelection.toSet()) }
    var searchQuery by remember { mutableStateOf("") }

    val backgroundColor = MaterialTheme.colorScheme.background
    val primaryTextColor = MaterialTheme.colorScheme.onBackground
    val fabColor = MaterialTheme.colorScheme.primary
    val fabContentColor = MaterialTheme.colorScheme.onPrimary

    val filteredApps = if (searchQuery.isEmpty()) {
        apps
    } else {
        apps.filter {
            it.loadLabel(pm).toString().contains(searchQuery, ignoreCase = true)
        }
    }
    val filteredAppPackages = filteredApps.map { it.activityInfo.packageName }.toSet()

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "Select Apps",
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = primaryTextColor
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackPressed) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = primaryTextColor)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onSave(selectedAppPackages.toList()) },
                containerColor = fabColor,
                contentColor = fabContentColor,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                modifier = Modifier.navigationBarsPadding()
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save (${selectedAppPackages.size})", fontWeight = FontWeight.Bold)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search installed apps...", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = primaryTextColor) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                ),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectionActionButton(
                    text = "All",
                    icon = Icons.Default.SelectAll,
                    color = primaryTextColor,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedAppPackages = selectedAppPackages + filteredAppPackages }
                )

                SelectionActionButton(
                    text = "None",
                    icon = Icons.Default.RemoveCircleOutline,
                    color = primaryTextColor,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedAppPackages = selectedAppPackages - filteredAppPackages }
                )

                SelectionActionButton(
                    text = "Invert",
                    icon = Icons.Default.SwapVert,
                    color = primaryTextColor,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val newSelection = selectedAppPackages.toMutableSet()
                        for (appPackage in filteredAppPackages) {
                            if (newSelection.contains(appPackage)) {
                                newSelection.remove(appPackage)
                            } else {
                                newSelection.add(appPackage)
                            }
                        }
                        selectedAppPackages = newSelection
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp, top = 8.dp, start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredApps, key = { it.activityInfo.packageName }) { resolveInfo ->
                    val appName = resolveInfo.loadLabel(pm).toString()
                    val appIcon = resolveInfo.loadIcon(pm)
                    val packageName = resolveInfo.activityInfo.packageName
                    val isChecked = selectedAppPackages.contains(packageName)

                    AppItemCard(
                        appName = appName,
                        appIcon = appIcon,
                        isChecked = isChecked,
                        onCheckedChange = {
                            selectedAppPackages = if (isChecked) {
                                selectedAppPackages - packageName
                            } else {
                                selectedAppPackages + packageName
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun SelectionActionButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = color
        ),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun AppItemCard(
    appName: String,
    appIcon: Drawable,
    isChecked: Boolean,
    onCheckedChange: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = rememberDrawablePainter(drawable = appIcon),
                contentDescription = null,
                modifier = Modifier.size(42.dp)
            )

            Spacer(modifier = Modifier.width(16.dp))

            Text(
                text = appName,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Checkbox(
                checked = isChecked,
                onCheckedChange = { onCheckedChange() },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    checkmarkColor = Color.White,
                    uncheckedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )
            )
        }
    }
}

@Composable
fun DiscardChangesDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("Discard Changes?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        },
        text = {
            Text("You have unsaved changes. Are you sure you want to go back without saving?", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Discard", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    )
}