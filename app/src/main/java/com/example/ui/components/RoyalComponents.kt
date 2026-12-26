package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppPublicConfig
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldDeep
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MutedGoldText
import com.example.ui.theme.OnGoldDark
import com.example.ui.theme.RoyalSurface
import com.example.ui.theme.RoyalSurfaceBorder

@Composable
fun TamimBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 108.dp,
    showGlowRing: Boolean = true,
) {
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (showGlowRing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(
                        Brush.sweepGradient(
                            colors = listOf(GoldBright, CrimsonPrimary, EmeraldPrimary, GoldBright),
                        ),
                    )
                    .padding(3.5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0A120E)),
            )
        }
        Image(
            painter = painterResource(id = R.drawable.tamim_logo),
            contentDescription = "TAMIM AUTO EDIT AI Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .padding(if (showGlowRing) 6.dp else 0.dp)
                .clip(CircleShape)
                .border(1.5.dp, GoldPrimary.copy(alpha = 0.7f), CircleShape),
        )
    }
}

@Composable
fun RoyalStatusPill(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accentColor.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                color = accentColor,
                fontWeight = FontWeight.Bold,
            ),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun TelegramSupportFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = EmeraldDeep,
        contentColor = GoldBright,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
        modifier = modifier
            .size(54.dp)
            .border(1.5.dp, GoldPrimary, CircleShape)
            .testTag("telegram_help_fab"),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Send,
            contentDescription = "Telegram Help & Developer Contact",
            modifier = Modifier.size(22.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramHelpSheet(
    config: AppPublicConfig,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val effectiveUrl = config.telegramUrl.ifBlank { AppPublicConfig.DEFAULT_TELEGRAM_URL }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = RoyalSurface,
        contentColor = IvoryText,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(EmeraldPrimary.copy(alpha = 0.25f))
                    .border(1.5.dp, GoldPrimary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SupportAgent,
                    contentDescription = "Developer Support",
                    tint = GoldBright,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Developer Contact • হেল্প",
                style = MaterialTheme.typography.headlineSmall,
                color = GoldBright,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = config.supportMessage.ifBlank { AppPublicConfig.DEFAULT_SUPPORT_MESSAGE },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MutedGoldText,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0A120E),
                border = BorderStroke(1.dp, RoyalSurfaceBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = effectiveUrl,
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldBright,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(14.dp),
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = { copyTextToClipboard(context, effectiveUrl, "টেলিগ্রাম লিংক কপি হয়েছে!") },
                    border = BorderStroke(1.dp, GoldPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("copy_telegram_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy", color = GoldBright)
                }
                Button(
                    onClick = {
                        openExternalLink(context, effectiveUrl)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldPrimary,
                        contentColor = OnGoldDark,
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("open_telegram_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Telegram")
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
fun GoldenAiScanOverlay(
    label: String,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "ai_scan")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scan_line",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xA6050B08)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val y = size.height * progress
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, GoldBright.copy(alpha = 0.25f), Color.Transparent),
                    startY = (y - 60f).coerceAtLeast(0f),
                    endY = (y + 60f).coerceAtMost(size.height),
                ),
            )
            drawLine(
                color = GoldBright,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 4f,
            )
            drawLine(
                color = CrimsonBright.copy(alpha = 0.7f),
                start = Offset(0f, y + 6f),
                end = Offset(size.width, y + 6f),
                strokeWidth = 2f,
            )
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xE60B1510),
            border = BorderStroke(1.2.dp, GoldPrimary),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = GoldBright,
                    fontWeight = FontWeight.Bold,
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}

fun copyTextToClipboard(context: Context, text: String, toastMessage: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("tamim_auto_edit_ai", text))
    Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
}

fun sharePlainText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share Access Key"))
}

fun openExternalLink(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "লিংকটি খোলা যায়নি — কপি করে ব্রাউজারে দিন।", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun RoyalDividerAccent(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, CrimsonPrimary, GoldPrimary, EmeraldPrimary, Color.Transparent),
                ),
            ),
    )
}
