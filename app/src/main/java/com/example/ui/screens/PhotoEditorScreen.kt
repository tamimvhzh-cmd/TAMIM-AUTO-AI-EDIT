package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ai.EditPresets
import com.example.ai.PhotoPreset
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
import com.example.ui.viewmodel.PhotoEditorUiState
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun PhotoEditorScreen(
    state: PhotoEditorUiState,
    onSelectPhoto: (android.net.Uri) -> Unit,
    onRunAutoEdit: () -> Unit,
    onSavePhoto: () -> Unit,
    onSelectPreset: (PhotoPreset) -> Unit,
    onAdjustFaceLift: (Float) -> Unit,
    onAdjustBlur: (Float) -> Unit,
    onAdjustSharpness: (Float) -> Unit,
    onAdjustContrast: (Float) -> Unit,
    onAdjustWarmth: (Float) -> Unit,
    onAdjustSaturation: (Float) -> Unit,
    onAdjustVignette: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onSelectPhoto(uri)
    }

    var splitFraction by remember { mutableFloatStateOf(0.50f) }
    var showFineTune by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Clean BEFORE / AFTER strip outside the image so it never covers face or watermark
        if (state.editedBitmap != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoyalStatusPill(text = "◀ BEFORE", accentColor = MutedGoldText)
                    RoyalStatusPill(
                        text = if (state.hasPersonCutout) "AI SKY & GREEN" else "CRISP HD",
                        accentColor = GoldPrimary,
                    )
                    RoyalStatusPill(text = "AFTER ▶", accentColor = EmeraldBright)
                }
            }
        }

        // Canvas / Preview Area
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF0A110E),
                border = BorderStroke(1.2.dp, GoldPrimary.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 4.4f),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when {
                        state.isLoadingImage -> {
                            CircularProgressIndicator(color = GoldPrimary)
                        }
                        state.originalBitmap == null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(28.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(EmeraldContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddPhotoAlternate,
                                        contentDescription = "Upload Photo",
                                        tint = GoldBright,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "এক ক্লিকে অটো ফটো এডিট",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = GoldBright,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "যেকোনো ছবি আপলোড দিন — AI নিজে থেকেই মুখ উজ্জ্বল, ব্যাকগ্রাউন্ড ব্লার ও সিনেমাটিক কালার গ্রেড করে দেবে।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(18.dp))
                                Button(
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GoldPrimary,
                                        contentColor = OnGoldDark,
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(50.dp)
                                        .testTag("upload_photo_empty_button"),
                                ) {
                                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Upload Photo • ছবি দিন")
                                }
                            }
                        }
                        state.editedBitmap != null -> {
                            BeforeAfterPhotoView(
                                original = state.originalBitmap,
                                edited = state.editedBitmap,
                                splitFraction = splitFraction,
                                onSplitChange = { splitFraction = it },
                            )
                        }
                        else -> {
                            Image(
                                bitmap = state.originalBitmap.asImageBitmap(),
                                contentDescription = "Selected photo preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    if (state.isAnalyzing || state.isRendering) {
                        GoldenAiScanOverlay(
                            label = if (state.isAnalyzing) {
                                "AI স্ক্যান চলছে...\nআলো • ফেস লাইট • ব্যাকগ্রাউন্ড • কালার"
                            } else {
                                "হাই-রেজোলিউশন এডিট রেন্ডার হচ্ছে..."
                            },
                        )
                    }
                }
            }
        }

        // Action Row (single-line, zero wrapping)
        if (state.originalBitmap != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        border = BorderStroke(1.dp, RoyalSurfaceBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .weight(1f)
                            .testTag("change_photo_button"),
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, tint = IvoryText, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Change", color = IvoryText, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = onRunAutoEdit,
                        enabled = !state.isAnalyzing && !state.isRendering,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGoldDark,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .weight(1.4f)
                            .testTag("auto_edit_photo_button"),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.editedBitmap == null) "AI Auto Edit" else "Re-Edit AI",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // Error or Status banner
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

        // Style Preset Chips & Save to Gallery Button
        if (state.editedBitmap != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EditPresets.photoPresets.forEach { preset ->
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
                            modifier = Modifier.testTag("photo_preset_${preset.id}"),
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onSavePhoto,
                        enabled = !state.isSaving && !state.isRendering,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = IvoryText,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1.45f)
                            .height(50.dp)
                            .testTag("save_photo_button"),
                    ) {
                        if (state.isSaving) {
                            CircularProgressIndicator(Modifier.size(20.dp), IvoryText, strokeWidth = 2.dp)
                        } else {
                            Icon(
                                if (state.savedUri != null) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.savedUri != null) "Downloaded!" else "Download (API)",
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showFineTune = !showFineTune },
                        border = BorderStroke(1.dp, GoldPrimary),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .height(50.dp)
                            .testTag("toggle_photo_tune_button"),
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = GoldBright, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tune", color = GoldBright, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Manual Fine-Tune Sliders
        item {
            AnimatedVisibility(visible = showFineTune && state.recipe != null) {
                state.recipe?.let { recipe ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = RoyalSurface,
                        border = BorderStroke(1.dp, RoyalSurfaceBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Fine-Tune • কাস্টম অ্যাডজাস্ট", color = GoldBright, style = MaterialTheme.typography.titleSmall)
                            if (state.hasPersonCutout) {
                                EditSlider("Background Blur (ব্যাকগ্রাউন্ড ব্লার)", recipe.backgroundBlur, 0f..1f, onAdjustBlur)
                            }
                            EditSlider("Clarity / Sharpness (HD ক্লিয়ার)", recipe.sharpness, 0f..1f, onAdjustSharpness)
                            EditSlider("Face Light (মুখের আলো)", recipe.faceLift, 0f..0.45f, onAdjustFaceLift)
                            EditSlider("Contrast (কনট্রাস্ট)", recipe.contrast, 0.90f..1.32f, onAdjustContrast)
                            EditSlider("Saturation (রঙ)", recipe.saturation, 0.80f..1.35f, onAdjustSaturation)
                            EditSlider("Warmth (ওয়ার্মথ / লালচে কমান)", recipe.warmth, -0.18f..0.18f, onAdjustWarmth)
                            EditSlider("Vignette (ভিনেট)", recipe.vignette, 0f..0.60f, onAdjustVignette)
                        }
                    }
                }
            }
        }

        // AI Edit Breakdown Card
        state.recipe?.let { recipe ->
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = RoyalSurface,
                    border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = recipe.styleName,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = GoldBright,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            RoyalStatusPill(text = "AI EDITED", accentColor = EmeraldBright)
                        }
                        Text(text = recipe.summaryBn, style = MaterialTheme.typography.bodyLarge)
                        Text(text = recipe.summaryEn, style = MaterialTheme.typography.labelSmall, color = MutedGoldText)
                        Spacer(modifier = Modifier.height(4.dp))
                        recipe.appliedSteps.forEach { step ->
                            Text(
                                text = "• $step",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFB5F4D8),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BeforeAfterPhotoView(
    original: Bitmap,
    edited: Bitmap,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
) {
    val origImg = remember(original) { original.asImageBitmap() }
    val editImg = remember(edited) { edited.asImageBitmap() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val fraction = (change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f)
                    onSplitChange(fraction)
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scale = min(size.width / origImg.width, size.height / origImg.height)
            val dstW = (origImg.width * scale).roundToInt()
            val dstH = (origImg.height * scale).roundToInt()
            val dstOffset = IntOffset(
                ((size.width - dstW) / 2f).roundToInt(),
                ((size.height - dstH) / 2f).roundToInt(),
            )
            val dstSize = IntSize(dstW, dstH)

            // Draw Edited full background
            drawImage(
                image = editImg,
                dstOffset = dstOffset,
                dstSize = dstSize,
            )

            // Draw Before clipped to splitFraction
            val splitX = size.width * splitFraction
            clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                drawImage(
                    image = origImg,
                    dstOffset = dstOffset,
                    dstSize = dstSize,
                )
            }

            // Golden split divider line
            drawLine(
                color = GoldBright,
                start = Offset(splitX, 0f),
                end = Offset(splitX, size.height),
                strokeWidth = 4f,
            )
            drawCircle(
                color = Color(0xFF0A1410),
                radius = 22f,
                center = Offset(splitX, size.height / 2f),
            )
            drawCircle(
                color = GoldBright,
                radius = 22f,
                center = Offset(splitX, size.height / 2f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f),
            )
        }
    }
}

@Composable
private fun EditSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = IvoryText)
            Text(text = "%.2f".format(value), style = MaterialTheme.typography.labelMedium, color = GoldBright)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = GoldBright,
                activeTrackColor = GoldPrimary,
                inactiveTrackColor = RoyalSurfaceBorder,
            ),
        )
    }
}
