package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppPublicConfig
import com.example.data.formatRemainingDuration
import com.example.ui.components.RoyalStatusPill
import com.example.ui.components.TamimBrandLogo
import com.example.ui.components.TelegramHelpSheet
import com.example.ui.components.TelegramSupportFab
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MutedGoldText
import com.example.ui.theme.royalCinemaBackground
import com.example.ui.viewmodel.EditorViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioHomeScreen(
    editorViewModel: EditorViewModel,
    isAdmin: Boolean,
    expiresAtMillis: Long?,
    publicConfig: AppPublicConfig,
    onOpenAdmin: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val photoState by editorViewModel.photoState.collectAsStateWithLifecycle()
    val videoState by editorViewModel.videoState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showTelegramSheet by remember { mutableStateOf(false) }

    val validityText = remember(isAdmin, expiresAtMillis) {
        if (isAdmin) "ADMIN VIP" else formatRemainingDuration(expiresAtMillis)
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
                        TamimBrandLogo(size = 36.dp, showGlowRing = false)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "TAMIM AUTO EDIT AI",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = GoldBright,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = validityText,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if (isAdmin) GoldPrimary else EmeraldBright,
                                    ),
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (isAdmin) {
                        IconButton(
                            onClick = onOpenAdmin,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(CrimsonContainer.copy(alpha = 0.8f))
                                .border(1.dp, GoldPrimary.copy(alpha = 0.7f), CircleShape)
                                .testTag("studio_admin_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = "Admin Panel",
                                tint = GoldBright,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    IconButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("studio_sign_out_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Sign Out",
                            tint = MutedGoldText,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xCC0A110E),
                ),
            )
        },
        floatingActionButton = {
            TelegramSupportFab(onClick = { showTelegramSheet = true })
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
                    onAdjustFaceLift = { v -> editorViewModel.tweakPhotoRecipe { it.copy(faceLift = v) } },
                    onAdjustBlur = { v -> editorViewModel.tweakPhotoRecipe { it.copy(backgroundBlur = v) } },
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
}
