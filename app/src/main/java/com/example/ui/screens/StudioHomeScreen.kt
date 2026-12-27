package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppPublicConfig
import com.example.data.formatRemainingDuration
import com.example.ui.components.ApiDownloadSheet
import com.example.ui.components.TamimBrandLogo
import com.example.ui.components.TelegramHelpSheet
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MutedGoldText
import com.example.ui.theme.RoyalSurface
import com.example.ui.theme.royalCinemaBackground
import com.example.ui.viewmodel.EditorViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioHomeScreen(
    editorViewModel: EditorViewModel,
    expiresAtMillis: Long?,
    publicConfig: AppPublicConfig,
    apiDownloadUrl: String,
    adminPinError: String?,
    onSubmitAdminPin: (String) -> Unit,
    onClearAdminPinError: () -> Unit,
    onLockSession: () -> Unit,
) {
    val context = LocalContext.current
    val photoState by editorViewModel.photoState.collectAsStateWithLifecycle()
    val videoState by editorViewModel.videoState.collectAsStateWithLifecycle()
    val pendingApiMedia by editorViewModel.pendingApiMedia.collectAsStateWithLifecycle()
    val isApiSheetOpen by editorViewModel.isApiSheetOpen.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showTelegramSheet by remember { mutableStateOf(false) }
    var showAdminPinDialog by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    val validityText = remember(expiresAtMillis) {
        formatRemainingDuration(expiresAtMillis)
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .royalCinemaBackground(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TamimBrandLogo(size = 34.dp, showGlowRing = false)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "TAMIM AUTO EDIT AI",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = GoldBright,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    letterSpacing = 0.3.sp,
                                ),
                            )
                            Text(
                                text = "$validityText • Offline AI",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = EmeraldBright,
                                ),
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showTelegramSheet = true },
                        modifier = Modifier.testTag("studio_telegram_help_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SupportAgent,
                            contentDescription = "Telegram Help",
                            tint = EmeraldBright,
                        )
                    }
                    IconButton(
                        onClick = {
                            onClearAdminPinError()
                            showAdminPinDialog = true
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(CrimsonContainer.copy(alpha = 0.85f))
                            .border(1.dp, GoldPrimary.copy(alpha = 0.75f), CircleShape)
                            .testTag("studio_admin_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = "Admin Panel",
                            tint = GoldBright,
                        )
                    }
                    IconButton(
                        onClick = { showLogoutConfirm = true },
                        modifier = Modifier.testTag("studio_sign_out_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Lock App",
                            tint = MutedGoldText,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xCC0A110E),
                ),
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xEB09120E),
                contentColor = GoldBright,
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null) },
                    label = { Text("Photo AI") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = GoldBright,
                        selectedTextColor = GoldBright,
                        indicatorColor = EmeraldContainer,
                        unselectedIconColor = MutedGoldText,
                        unselectedTextColor = MutedGoldText,
                    ),
                    modifier = Modifier.testTag("nav_photo_ai_tab"),
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.MovieFilter, contentDescription = null) },
                    label = { Text("Video AI") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = GoldBright,
                        selectedTextColor = GoldBright,
                        indicatorColor = CrimsonContainer,
                        unselectedIconColor = MutedGoldText,
                        unselectedTextColor = MutedGoldText,
                    ),
                    modifier = Modifier.testTag("nav_video_ai_tab"),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (selectedTab == 0) {
                PhotoEditorScreen(
                    state = photoState,
                    onSelectPhoto = { uri -> editorViewModel.selectPhoto(context, uri) },
                    onRunAutoEdit = editorViewModel::runPhotoAutoEdit,
                    onSavePhoto = { editorViewModel.saveEditedPhoto(context) },
                    onSelectPreset = editorViewModel::applyPhotoPreset,
                    onAdjustFaceLift = { v -> editorViewModel.tweakPhotoRecipe { it.copy(faceLift = v) } },
                    onAdjustBlur = { v -> editorViewModel.tweakPhotoRecipe { it.copy(backgroundBlur = v) } },
                    onAdjustSharpness = { v -> editorViewModel.tweakPhotoRecipe { it.copy(sharpness = v) } },
                    onAdjustContrast = { v -> editorViewModel.tweakPhotoRecipe { it.copy(contrast = v) } },
                    onAdjustWarmth = { v -> editorViewModel.tweakPhotoRecipe { it.copy(warmth = v) } },
                    onAdjustSaturation = { v -> editorViewModel.tweakPhotoRecipe { it.copy(saturation = v) } },
                    onAdjustVignette = { v -> editorViewModel.tweakPhotoRecipe { it.copy(vignette = v) } },
                )
            } else {
                VideoEditorScreen(
                    state = videoState,
                    onSelectVideo = { uri -> editorViewModel.selectVideo(context, uri) },
                    onRunAutoEdit = editorViewModel::runVideoAutoEdit,
                    onSelectPreset = editorViewModel::applyVideoPreset,
                    onSelectSpeed = editorViewModel::setVideoSpeed,
                    onExportVideo = { editorViewModel.exportEditedVideo(context) },
                    onCancelExport = editorViewModel::cancelVideoExport,
                )
            }
        }
    }

    if (showTelegramSheet) {
        TelegramHelpSheet(
            config = publicConfig,
            onDismiss = { showTelegramSheet = false },
        )
    }

    if (isApiSheetOpen) {
        ApiDownloadSheet(
            apiUrl = apiDownloadUrl,
            payload = pendingApiMedia,
            onDismiss = editorViewModel::dismissApiDownloadSheet,
        )
    }

    if (showAdminPinDialog) {
        AdminPinDialog(
            errorMessage = adminPinError,
            onDismiss = {
                showAdminPinDialog = false
                onClearAdminPinError()
            },
            onSubmit = { pin -> onSubmitAdminPin(pin) },
        )
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = RoyalSurface,
            titleContentColor = GoldBright,
            textContentColor = IvoryText,
            title = { Text("অ্যাপ লক করবেন?") },
            text = {
                Text(
                    text = "লগআউট করলে বর্তমান পাসওয়ার্ডটি আর দ্বিতীয়বার ব্যবহার করা যাবে না। নতুন পাসওয়ার্ড লাগবে।",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedGoldText,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirm = false
                        onLockSession()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonBright,
                        contentColor = IvoryText,
                    ),
                ) {
                    Text("Lock Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text("Cancel", color = MutedGoldText)
                }
            },
        )
    }
}
