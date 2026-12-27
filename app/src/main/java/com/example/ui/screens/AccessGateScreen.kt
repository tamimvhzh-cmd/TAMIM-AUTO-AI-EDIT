package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AppPublicConfig
import com.example.ui.components.RoyalDividerAccent
import com.example.ui.components.RoyalStatusPill
import com.example.ui.components.TamimBrandLogo
import com.example.ui.components.TelegramHelpSheet
import com.example.ui.components.TelegramSupportFab
import com.example.ui.components.copyTextToClipboard
import com.example.ui.components.sharePlainText
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MutedGoldText
import com.example.ui.theme.OnGoldDark
import com.example.ui.theme.RoyalSurface
import com.example.ui.theme.RoyalSurfaceBorder
import com.example.ui.theme.royalCinemaBackground

@Composable
fun AccessGateScreen(
    deviceCode: String,
    isExpired: Boolean,
    isRedeeming: Boolean,
    redeemError: String?,
    redeemSuccess: String?,
    adminPinError: String?,
    publicConfig: AppPublicConfig,
    onRedeemKey: (String) -> Unit,
    onSubmitAdminPin: (String) -> Unit,
    onClearAdminPinError: () -> Unit,
) {
    val context = LocalContext.current
    var passwordInput by remember { mutableStateOf("") }
    var showTelegramSheet by remember { mutableStateOf(false) }
    var showAdminPinDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .royalCinemaBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Centered Logo + Device Code + Password Entry Card (drawn first so overlay controls stay clickable)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 22.dp, end = 22.dp, top = 76.dp, bottom = 108.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TamimBrandLogo(size = 114.dp, showGlowRing = true)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "TAMIM AUTO EDIT AI",
                style = MaterialTheme.typography.displaySmall,
                textAlign = TextAlign.Center,
                color = GoldBright,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "এক ক্লিকে প্রফেশনাল ফটো ও ভিডিও অটো এডিট স্টুডিও",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MutedGoldText,
            )
            Spacer(modifier = Modifier.height(14.dp))
            RoyalDividerAccent(modifier = Modifier.widthIn(max = 260.dp))
            Spacer(modifier = Modifier.height(20.dp))

            // Main Access Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = RoyalSurface.copy(alpha = 0.95f),
                border = BorderStroke(
                    1.2.dp,
                    Brush.linearGradient(listOf(GoldPrimary, EmeraldPrimary, CrimsonPrimary)),
                ),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = GoldBright,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Enter Secret Password",
                            style = MaterialTheme.typography.titleLarge,
                            color = IvoryText,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Unique Hardware-Bound Device Code Box
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF09130E),
                        border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = EmeraldBright,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "আপনার Device Code (শুধু এই ফোনের জন্য)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldBright,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = deviceCode,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        color = GoldBright,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    modifier = Modifier.testTag("device_code_label"),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                IconButton(
                                    onClick = {
                                        copyTextToClipboard(
                                            context,
                                            deviceCode,
                                            "Device Code কপি হয়েছে! টেলিগ্রামে পাঠান।",
                                        )
                                    },
                                    modifier = Modifier.testTag("copy_device_code_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy Device Code",
                                        tint = GoldBright,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        sharePlainText(
                                            context,
                                            "TAMIM AUTO EDIT AI — আমার Device Code: $deviceCode\nআমাকে একটি অ্যাক্সেস পাসওয়ার্ড দিন।",
                                        )
                                    },
                                    modifier = Modifier.testTag("share_device_code_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Share Device Code",
                                        tint = EmeraldBright,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    if (isExpired) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CrimsonContainer)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.TimerOff, contentDescription = null, tint = GoldBright)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "আগের পাসওয়ার্ডের মেয়াদ শেষ হয়েছে। নতুন পাসওয়ার্ড দিন।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = IvoryText,
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it.uppercase().replace(" ", "") },
                        label = { Text("পাসওয়ার্ড / Access Key") },
                        placeholder = {
                            Text(
                                text = "TAMIM-EDIT-1DAY-A7K9P2M",
                                style = MaterialTheme.typography.labelMedium,
                                color = MutedGoldText.copy(alpha = 0.45f),
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = GoldPrimary)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelMedium.copy(color = IvoryText),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (passwordInput.isNotBlank()) onRedeemKey(passwordInput)
                            },
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = GoldBright,
                            unfocusedBorderColor = RoyalSurfaceBorder,
                            focusedLabelColor = GoldBright,
                            unfocusedLabelColor = MutedGoldText,
                            cursorColor = GoldBright,
                            focusedContainerColor = EmeraldDeep.copy(alpha = 0.35f),
                            unfocusedContainerColor = Color(0xFF09110D),
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("access_password_input"),
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = { onRedeemKey(passwordInput) },
                        enabled = !isRedeeming && passwordInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGoldDark,
                            disabledContainerColor = GoldPrimary.copy(alpha = 0.35f),
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("unlock_studio_button"),
                    ) {
                        if (isRedeeming) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = OnGoldDark,
                                strokeWidth = 2.5.dp,
                            )
                        } else {
                            Text(
                                text = "Unlock Studio • প্রবেশ করুন",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }

                    AnimatedVisibility(visible = redeemError != null) {
                        redeemError?.let {
                            Column {
                                Spacer(modifier = Modifier.height(14.dp))
                                InlineAlertBanner(text = it, isError = true)
                            }
                        }
                    }
                    AnimatedVisibility(visible = redeemSuccess != null) {
                        redeemSuccess?.let {
                            Column {
                                Spacer(modifier = Modifier.height(14.dp))
                                InlineAlertBanner(text = it, isError = false)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "এক পাসওয়ার্ড শুধু একবার এবং শুধু এই ফোনেই কাজ করবে। মেয়াদ শেষ না হওয়া পর্যন্ত আর পাসওয়ার্ড লাগবে না।",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedGoldText,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoyalStatusPill(text = "OFFLINE AI", accentColor = EmeraldBright)
                RoyalStatusPill(text = "1-DEVICE LOCK", accentColor = GoldPrimary)
                RoyalStatusPill(text = "CINEMA LUT", accentColor = CrimsonBright)
            }
        }

        // Top Bar rendered AFTER scrollable Column so the Admin button always receives touches
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoyalStatusPill(
                text = "DEVICE LOCKED",
                accentColor = GoldPrimary,
            )

            Surface(
                onClick = {
                    onClearAdminPinError()
                    showAdminPinDialog = true
                },
                shape = RoundedCornerShape(50),
                color = CrimsonContainer.copy(alpha = 0.94f),
                border = BorderStroke(1.2.dp, GoldPrimary.copy(alpha = 0.9f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("admin_panel_corner_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = "Admin Panel",
                        tint = GoldBright,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Admin",
                        style = MaterialTheme.typography.labelLarge,
                        color = GoldBright,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Bottom-right round Developer Contact / Help Telegram button
        TelegramSupportFab(
            onClick = { showTelegramSheet = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 20.dp),
        )
    }

    if (showTelegramSheet) {
        TelegramHelpSheet(
            config = publicConfig,
            onDismiss = { showTelegramSheet = false },
        )
    }

    if (showAdminPinDialog) {
        AdminPinDialog(
            errorMessage = adminPinError,
            onDismiss = {
                showAdminPinDialog = false
                onClearAdminPinError()
            },
            onSubmit = { pin ->
                onSubmitAdminPin(pin)
            },
        )
    }
}

@Composable
fun AdminPinDialog(
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var pinInput by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RoyalSurface,
        titleContentColor = GoldBright,
        textContentColor = IvoryText,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AdminPanelSettings,
                contentDescription = null,
                tint = GoldBright,
            )
        },
        title = { Text("Admin Panel Login") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "অ্যাডমিন প্যানেল খুলতে আপনার গোপন Master PIN দিন।",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedGoldText,
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it.filter { ch -> ch.isLetterOrDigit() }.take(24) },
                    label = { Text("Admin PIN") },
                    singleLine = true,
                    visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPin = !showPin }) {
                            Icon(
                                imageVector = if (showPin) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPin) "Hide PIN" else "Show PIN",
                                tint = MutedGoldText,
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (pinInput.isNotBlank()) onSubmit(pinInput)
                        },
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldBright,
                        unfocusedBorderColor = RoyalSurfaceBorder,
                        focusedLabelColor = GoldBright,
                        unfocusedLabelColor = MutedGoldText,
                        cursorColor = GoldBright,
                        focusedTextColor = IvoryText,
                        unfocusedTextColor = IvoryText,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_pin_input"),
                )
                errorMessage?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonBright,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(pinInput) },
                enabled = pinInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoldPrimary,
                    contentColor = OnGoldDark,
                ),
                modifier = Modifier.testTag("admin_pin_submit_button"),
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MutedGoldText)
            }
        },
    )
}

@Composable
private fun InlineAlertBanner(text: String, isError: Boolean) {
    val bg = if (isError) CrimsonContainer else EmeraldContainer
    val border = if (isError) CrimsonBright.copy(alpha = 0.7f) else EmeraldBright.copy(alpha = 0.7f)
    val fg = if (isError) Color(0xFFFFD6DC) else Color(0xFFBFF7DE)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(color = fg),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}
