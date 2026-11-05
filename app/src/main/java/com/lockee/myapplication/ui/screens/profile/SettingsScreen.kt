package com.lockee.myapplication.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.lockee.myapplication.AppListActivity
import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.security.model.LockedApp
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

    val appSelectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val selectedPackages = result.data?.getStringArrayListExtra("extra_selected_apps") ?: return@rememberLauncherForActivityResult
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

    val bgColor = MaterialTheme.colorScheme.background
    val textColor = MaterialTheme.colorScheme.onBackground
    val cardColor = MaterialTheme.colorScheme.surface
    val cardTextColor = MaterialTheme.colorScheme.onSurface
    val iconTint = MaterialTheme.colorScheme.secondary
    val buttonColor = MaterialTheme.colorScheme.error

    val gradientBrush = Brush.radialGradient(
        colors = listOf(bgColor, bgColor),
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
                            val intent = Intent(
                                context,
                                com.lockee.myapplication.ui.screens.menu.MenuActivity::class.java
                            )
                            intent.putExtra("selected", 3)
                            context.startActivity(intent)
                        }) {
                            Icon(
                                Icons.Default.Menu,
                                contentDescription = "Menu",
                                tint = textColor,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "Settings",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.padding(start = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if(isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Dark Mode",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                        }
                        Switch(
                            checked = isDarkTheme,
                            onCheckedChange = { isDark ->
                                ThemeManager.setDarkMode(context, isDark)
                                onThemeChange(isDark)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.primary,
                                checkedTrackColor = MaterialTheme.colorScheme.surface,
                                uncheckedThumbColor = Color.Gray,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surface
                            )
                        )
                    }

                    Divider(color = textColor, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Blocked Apps",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp),
                        colors = CardDefaults.cardColors(containerColor = cardColor),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(5),
                            modifier = Modifier
                                .padding(16.dp)
                                .fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                                                modifier = Modifier.size(42.dp).clip(CircleShape)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = app.appName,
                                            fontSize = 11.sp,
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
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(textColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Edit Apps",
                                            tint = bgColor,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Edit",
                                        fontSize = 11.sp,
                                        color = cardTextColor,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(30.dp))

                    SettingsItem("About", textColor) {
                        val intent = Intent(context, com.lockee.myapplication.ui.screens.about.AboutActivity::class.java)
                        context.startActivity(intent)
                    }

                    SettingsItem("Change PIN", textColor) {
                        val intent = Intent(context, com.lockee.myapplication.ui.screens.resetpin.ResetPinActivity::class.java)
                        context.startActivity(intent)
                        if (context is Activity) (context as Activity).finish()
                    }

                    SettingsItem("Terms & Conditions", textColor) {
                        val intent = Intent(context, com.lockee.myapplication.ui.screens.terms.TermsAndConditionsActivity::class.java)
                        context.startActivity(intent)
                    }
                }

                Button(
                    onClick = {
                        resetAppData(context)
                        activity?.finishAffinity()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = buttonColor),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(55.dp)
                ) {
                    Text("Clear All Data", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

@Composable
fun SettingsItem(text: String, color: Color, onClick: () -> Unit) {
    Column {
        Divider(color = color, thickness = 2.dp)
        Text(
            text = text,
            color = color,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(vertical = 12.dp)
        )
    }
}

fun resetAppData(context: Context) {
    try {
        val packageName = context.packageName
        Runtime.getRuntime().exec("pm clear $packageName")
    } catch (e: Exception) {
        e.printStackTrace()
    }
}