package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.ai.EditPresets
import com.example.ai.VideoPreset
import com.example.media.MediaEditEngine
import com.example.ui.components.GoldenAiScanOverlay
import com.example.ui.components.RoyalStatusPill
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MutedGoldText
import com.example.ui.theme.OnGoldDark
import com.example.ui.theme.RoyalSurface
import com.example.ui.theme.RoyalSurfaceBorder
import com.example.ui.viewmodel.VideoEditorUiState
import com.example.ui.viewmodel.formatTimeMs

@Composable
fun VideoEditorScreen(
    state: VideoEditorUiState,
    onSelectVideo: (Uri) -> Unit,
    onRunAutoEdit: () -> Unit,
    onSelectPreset: (VideoPreset) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onExportVideo: () -> Unit,
    onCancelExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onSelectVideo(uri)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Video Preview Player / Unclipped Empty Upload Card
        item {
            val isLoadedState = state.sourceUri != null || state.isInspecting
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF0A110E),
                border = BorderStroke(1.2.dp, GoldPrimary.copy(alpha = 0.55f)),
                modifier = if (isLoadedState) {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 11f)
                } else {
                    Modifier.fillMaxWidth()
                },
            ) {
                Box(
                    modifier = if (isLoadedState) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        state.isInspecting -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = GoldPrimary)
                                Spacer(Modifier.height(10.dp))
                                Text("ভিডিও ফ্রেম ও মেটাডাটা বিশ্লেষণ হচ্ছে...", color = MutedGoldText)
                            }
                        }
                        state.sourceUri == null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(CrimsonContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VideoLibrary,
                                        contentDescription = "Upload Video",
                                        tint = GoldBright,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "AI সিনেমাটিক ভিডিও এডিটর",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = GoldBright,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "১০ সেকেন্ড থেকে ৫+ মিনিটের ভিডিও দিন — অফলাইনেই কাট, স্লো-মো, ও Cinema LUT কালার গ্রেডিং সাজিয়ে MP4 এক্সপোর্ট করবে।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    color = MutedGoldText,
                                )
                                Spacer(Modifier.height(22.dp))
                                Button(
                                    onClick = {
                                        videoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GoldPrimary,
                                        contentColor = OnGoldDark,
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("upload_video_empty_button"),
                                ) {
                                    Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Upload Video • ভিডিও দিন",
                                        maxLines = 1,
                                        softWrap = false,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        else -> {
                            GradedVideoPlayerPreview(
                                uri = state.sourceUri,
                                state = state,
                            )
                        }
                    }

                    if (state.isAnalyzing) {
                        GoldenAiScanOverlay(
                            label = "AI ভিডিও বিশ্লেষণ চলছে...\nSlow-Mo • Smart Cut • Cinema Color Grade",
                        )
                    }
                }
            }
        }

        // Extracted Keyframes Strip
        if (state.keyframes.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Timeline Keyframes (${formatTimeMs(state.durationMs)} • ${state.width}×${state.height})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MutedGoldText,
                        )
                        if (state.plan != null) {
                            RoyalStatusPill(text = "COLOR GRADED", accentColor = EmeraldBright)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.keyframes.forEachIndexed { idx, frame ->
                            Image(
                                bitmap = frame.asImageBitmap(),
                                contentDescription = "Keyframe ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 76.dp, height = 52.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                    }
                }
            }
        }

        // Primary Actions
        if (state.sourceUri != null && state.keyframes.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            videoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                            )
                        },
                        border = BorderStroke(1.dp, RoyalSurfaceBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(50.dp)
                            .testTag("change_video_button"),
                    ) {
                        Text("Change", color = IvoryText, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = onRunAutoEdit,
                        enabled = !state.isAnalyzing && !state.isExporting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGoldDark,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1.45f)
                            .height(50.dp)
                            .testTag("auto_edit_video_button"),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.plan == null) "Auto Edit Video" else "Re-Edit AI",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // LUT Presets, Speed Controls & Export Progress / Button
        if (state.plan != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Cinema LUT Preset",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedGoldText,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EditPresets.videoPresets.forEach { preset ->
                            val selected = state.activePresetId == preset.id
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectPreset(preset) },
                                label = { Text(preset.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GoldPrimary,
                                    selectedLabelColor = OnGoldDark,
                                    containerColor = RoyalSurface,
                                    labelColor = MutedGoldText,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = RoyalSurfaceBorder,
                                    selectedBorderColor = GoldBright,
                                ),
                                modifier = Modifier.testTag("video_preset_${preset.id}"),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Speed:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedGoldText,
                        )
                        listOf(0.5f, 0.75f, 1.0f, 1.25f).forEach { speed ->
                            val selected = kotlin.math.abs(state.plan.suggestedGlobalSpeed - speed) < 0.05f
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectSpeed(speed) },
                                label = { Text("${speed}x") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EmeraldPrimary,
                                    selectedLabelColor = IvoryText,
                                    containerColor = RoyalSurface,
                                    labelColor = MutedGoldText,
                                ),
                                modifier = Modifier.testTag("video_speed_${speed}"),
                            )
                        }
                    }
                }
            }
            item {
                if (state.isExporting) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EmeraldContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, EmeraldBright),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "MP4 এক্সপোর্ট হচ্ছে... ${(state.exportProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = IvoryText,
                                )
                                OutlinedButton(
                                    onClick = onCancelExport,
                                    border = BorderStroke(1.dp, CrimsonBright),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, tint = CrimsonBright, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cancel", color = CrimsonBright)
                                }
                            }
                            LinearProgressIndicator(
                                progress = { state.exportProgress.coerceIn(0f, 1f) },
                                color = GoldBright,
                                trackColor = Color(0xFF0A1410),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = onExportVideo,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = IvoryText,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("export_video_button"),
                    ) {
                        Icon(
                            if (state.savedUri != null) Icons.Rounded.CheckCircle else Icons.Rounded.SaveAlt,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (state.savedUri != null) "Downloaded via API!" else "Export & Download (API)",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // Error banner
        state.errorMessage?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CrimsonContainer,
                    border = BorderStroke(1.dp, CrimsonBright),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = err,
                        color = Color(0xFFFFD6DC),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        // AI Video Blueprint Card
        state.plan?.let { plan ->
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = RoyalSurface,
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = plan.styleName,
                                style = MaterialTheme.typography.titleLarge.copy(color = GoldBright),
                            )
                            RoyalStatusPill(
                                text = "${"%.2f".format(plan.suggestedGlobalSpeed)}x",
                                accentColor = GoldPrimary,
                            )
                        }
                        Text(text = plan.summaryBn, style = MaterialTheme.typography.bodyLarge)
                        Text(text = plan.summaryEn, style = MaterialTheme.typography.labelSmall)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF0A1410),
                                border = BorderStroke(1.dp, RoyalSurfaceBorder),
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.ContentCut, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Column {
                                        Text("Smart Trim", style = MaterialTheme.typography.labelSmall)
                                        Text(
                                            "${formatTimeMs(plan.trimStartMs)} – ${formatTimeMs(plan.trimEndMs)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = IvoryText,
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF0A1410),
                                border = BorderStroke(1.dp, RoyalSurfaceBorder),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("Color Grade", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        "C:${"%.1f".format(plan.contrast)} S:${"%.1f".format(plan.saturation)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GoldBright,
                                    )
                                }
                            }
                        }

                        if (plan.slowMoSegments.isNotEmpty()) {
                            Text(
                                text = "Slow-Mo Cues • স্লো-মোশন টাইমিং",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = GoldBright,
                            )
                            plan.slowMoSegments.forEach { seg ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = EmeraldContainer.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.SlowMotionVideo, contentDescription = null, tint = EmeraldBright)
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                "${formatTimeMs(seg.startMs)} – ${formatTimeMs(seg.endMs)}  (${"%.2f".format(seg.speed)}x)",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = IvoryText,
                                            )
                                            Text(seg.reasonBn, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = "ব্যাকগ্রাউন্ড ও আলো: ${plan.backgroundAdviceBn}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFB5F4D8),
                        )

                        plan.cutNotes.forEach { note ->
                            Text("• $note", style = MaterialTheme.typography.bodyMedium, color = MutedGoldText)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun GradedVideoPlayerPreview(
    uri: Uri,
    state: VideoEditorUiState,
) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            playWhenReady = false
        }
    }

    LaunchedEffect(uri, state.plan) {
        val plan = state.plan
        val mediaItem = if (plan != null) {
            MediaItem.Builder()
                .setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(plan.trimStartMs.coerceAtLeast(0L))
                        .setEndPositionMs(plan.trimEndMs.coerceAtLeast(plan.trimStartMs + 500L))
                        .build(),
                )
                .build()
        } else {
            MediaItem.fromUri(uri)
        }
        player.setMediaItem(mediaItem)
        if (plan != null) {
            val effects = MediaEditEngine.buildVideoColorEffects(
                brightness = plan.brightness,
                contrast = plan.contrast,
                saturation = plan.saturation,
                warmth = plan.warmth,
                fade = plan.fade,
            )
            player.setVideoEffects(effects)
            player.setPlaybackSpeed(plan.suggestedGlobalSpeed.coerceIn(0.5f, 1.5f))
        } else {
            player.setVideoEffects(emptyList())
            player.setPlaybackSpeed(1f)
        }
        player.prepare()
    }

    DisposableEffect(player) {
        onDispose {
            player.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        update = { view ->
            view.player = player
        },
        modifier = Modifier.fillMaxSize(),
    )
}
