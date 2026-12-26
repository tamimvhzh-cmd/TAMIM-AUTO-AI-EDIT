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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.auth.onGoogleSignInClicked
import com.example.data.AppPublicConfig
import com.example.ui.components.RoyalDividerAccent
import com.example.ui.components.RoyalStatusPill
import com.example.ui.components.TamimBrandLogo
import com.example.ui.components.TelegramHelpSheet
import com.example.ui.components.TelegramSupportFab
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
    isSignedIn: Boolean,
    userEmail: String?,
    isAdmin: Boolean,
    isBanned: Boolean,
    isExpired: Boolean,
    isRedeeming: Boolean,
    redeemError: String?,
    redeemSuccess: String?,
    publicConfig: AppPublicConfig,
    onGoogleAuthSuccess: () -> Unit,
    onRedeemKey: (String) -> Unit,
    onOpenAdmin: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    var passwordInput by remember { mutableStateOf("") }
    var isGoogleSigningIn by remember { mutableStateOf(false) }
    var googleAuthError by remember { mutableStateOf<String?>(null) }
    var showTelegramSheet by remember { mutableStateOf(false) }
    var showAdminHint by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .royalCinemaBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Top Bar: subtle brand tag on left, Admin Panel icon on top-right corner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoyalStatusPill(
                text = if (isSignedIn) "SECURE CLOUD" else "ACCESS LOCKED",
                accentColor = if (isSignedIn) EmeraldBright else GoldPrimary,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isSignedIn) {
                    IconButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("gate_sign_out_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Sign Out",
                            tint = MutedGoldText,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        if (isSignedIn && isAdmin) {
                            onOpenAdmin()
                        } else {
                            showAdminHint = true
                        }
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(CrimsonContainer.copy(alpha = 0.85f))
                        .border(1.2.dp, GoldPrimary.copy(alpha = 0.8f), CircleShape)
                        .testTag("admin_panel_corner_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = "Admin Panel",
                        tint = GoldBright,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }

        // Centered Logo + Password Entry Card
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TamimBrandLogo(size = 118.dp, showGlowRing = true)
            Spacer(modifier = Modifier.height(18.dp))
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
            Spacer(modifier = Modifier.height(16.dp))
            RoyalDividerAccent(modifier = Modifier.widthIn(max = 260.dp))
            Spacer(modifier = Modifier.height(22.dp))

            // Main Access Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = RoyalSurface.copy(alpha = 0.94f),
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
                            imageVector = if (isBanned) Icons.Rounded.Block else Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = if (isBanned) CrimsonBright else GoldBright,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (!isSignedIn) "Google দিয়ে যুক্ত হোন" else "Enter Access Password",
                            style = MaterialTheme.typography.titleLarge,
                            color = IvoryText,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (!isSignedIn) {
                        Text(
                            text = "পাসওয়ার্ড ও মেয়াদ নিরাপদে যাচাই করতে প্রথমে আপনার Google অ্যাকাউন্ট দিয়ে সাইন-ইন করুন।",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MutedGoldText,
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = {
                                googleAuthError = null
                                isGoogleSigningIn = true
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = {
                                        isGoogleSigningIn = false
                                        onGoogleAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isGoogleSigningIn = false
                                        googleAuthError = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = {
                                        isGoogleSigningIn = false
                                    },
                                )
                            },
                            enabled = !isGoogleSigningIn,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldPrimary,
                                contentColor = OnGoldDark,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("google_sign_in_button"),
                        ) {
                            if (isGoogleSigningIn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = OnGoldDark,
                                    strokeWidth = 2.5.dp,
                                )
                            } else {
                                Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Sign in with Google",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }

                        val visibleAuthError = googleAuthError ?: redeemError
                        visibleAuthError?.let { err ->
                            Spacer(modifier = Modifier.height(14.dp))
                            InlineAlertBanner(text = err, isError = true)
                        }
                    } else {
                        if (!userEmail.isNullOrBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldBright,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        if (isBanned) {
                            InlineAlertBanner(
                                text = "আপনার অ্যাকাউন্ট অথবা পাসওয়ার্ড অ্যাডমিন কর্তৃক ব্যান করা হয়েছে (BANNED)। আনব্যানের জন্য টেলিগ্রামে যোগাযোগ করুন।",
                                isError = true,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                        } else if (isExpired) {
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

                        if (isAdmin) {
                            OutlinedButton(
                                onClick = onOpenAdmin,
                                border = BorderStroke(1.2.dp, EmeraldBright),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = EmeraldContainer.copy(alpha = 0.55f),
                                    contentColor = EmeraldBright,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("open_admin_banner_button"),
                            ) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Admin Verified • প্যানেল খুলুন")
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        }

                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it.uppercase().replace(" ", "") },
                            label = { Text("পাসওয়ার্ড / Access Key") },
                            placeholder = {
                                Text(
                                    text = "TAMIM-EDIT-1DAY-A7K9P",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MutedGoldText.copy(alpha = 0.5f),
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
                            enabled = !isRedeeming && passwordInput.isNotBlank() && !isBanned,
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
                            text = "ফরম্যাট: TAMIM-EDIT-(মেয়াদ যেমন 1DAY)-(র‍্যান্ডম কোড)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedGoldText,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showAdminHint) {
                Column {
                    Spacer(modifier = Modifier.height(14.dp))
                    InlineAlertBanner(
                        text = "অ্যাডমিন প্যানেলে ঢুকতে আপনার অ্যাডমিন Google অ্যাকাউন্ট (tamimvhzh@gmail.com অথবা biddutsheikh500@gmail.com) দিয়ে সাইন-ইন করুন।",
                        isError = false,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoyalStatusPill(text = "AI PHOTO", accentColor = EmeraldBright)
                RoyalStatusPill(text = "AI VIDEO", accentColor = GoldPrimary)
                RoyalStatusPill(text = "CINEMA LUT", accentColor = CrimsonBright)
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
