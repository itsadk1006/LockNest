package com.lockee.myapplication.ui.screens.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lockee.myapplication.security.CreateProfileResult
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.ProfileNameValidation
import com.lockee.myapplication.security.model.Profile
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.theme.LockeeDarkBorder
import com.lockee.myapplication.ui.theme.LockeeDarkSurface
import com.lockee.myapplication.ui.theme.LockeeDarkSurfaceVariant
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark

/**
 * Polished profile creation screen following the dark navy & blue Hi-Fi design language.
 * Contains a single profile-name field, validates input, persists via ProfileManager,
 * and returns directly to the dashboard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateProfileScreen(
    existingNames: List<String>,
    onBack: () -> Unit,
    onProfileCreated: (Profile) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var profileName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    BackHandler(enabled = !isSaving, onBack = onBack)

    fun submitProfile() {
        if (isSaving) return
        focusManager.clearFocus()

        val validation = ProfileManager.validateProfileName(profileName, existingNames)
        if (validation is ProfileNameValidation.Invalid) {
            errorMessage = validation.errorMessage
            return
        }

        isSaving = true
        when (val result = ProfileManager.createProfile(context, profileName, LockeePrimaryBlue.toArgb())) {
            is CreateProfileResult.Success -> {
                isSaving = false
                onProfileCreated(result.profile)
            }
            is CreateProfileResult.Failure -> {
                isSaving = false
                errorMessage = result.errorMessage
            }
        }
    }

    AuthGradientContainer {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = { if (!isSaving) onBack() },
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "LockNest",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LockeeTextSecondaryDark
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Profile Avatar Icon Badge
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(LockeePrimaryBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .clip(CircleShape)
                            .background(LockeePrimaryBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PersonAdd,
                            contentDescription = "New Profile Icon",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = "Create New Profile",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Organize the apps you want to protect under a dedicated profile name.",
                    fontSize = 14.sp,
                    color = LockeeTextSecondaryDark,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(28.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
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
                            text = "Profile Name",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LockeeTextSecondaryDark
                        )

                        OutlinedTextField(
                            value = profileName,
                            onValueChange = {
                                profileName = it
                                if (errorMessage != null) errorMessage = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = {
                                Text(
                                    text = "e.g., Work, Personal, Focus",
                                    color = LockeeTextSecondaryDark.copy(alpha = 0.6f)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Badge,
                                    contentDescription = null,
                                    tint = if (errorMessage != null) LockeeRed else LockeePrimaryBlue
                                )
                            },
                            singleLine = true,
                            isError = errorMessage != null,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { submitProfile() }
                            ),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = LockeeDarkSurfaceVariant.copy(alpha = 0.6f),
                                unfocusedContainerColor = LockeeDarkSurfaceVariant.copy(alpha = 0.45f),
                                errorContainerColor = LockeeDarkSurfaceVariant.copy(alpha = 0.45f),
                                focusedBorderColor = LockeePrimaryBlue,
                                unfocusedBorderColor = LockeeDarkBorder,
                                errorBorderColor = LockeeRed,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = LockeePrimaryBlue
                            )
                        )

                        if (errorMessage != null) {
                            Text(
                                text = errorMessage ?: "",
                                color = LockeeRed,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        CustomButton(
                            text = "Create Profile",
                            onClick = { submitProfile() },
                            isLoading = isSaving,
                            containerColor = LockeePrimaryBlue,
                            contentColor = Color.White,
                            shape = RoundedCornerShape(14.dp),
                            height = 54.dp
                        )
                    }
                }
            }
        }
    }
}
