package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOutUser
import com.example.core.clearLastCrash
import com.example.core.configureAppCheck
import com.example.core.installCrashRecorder
import com.example.core.isFirebaseReady
import com.example.core.readLastCrash
import com.example.data.AccessRepository
import com.example.data.AppPublicConfig
import com.example.ui.components.copyTextToClipboard
import com.example.ui.screens.AccessGateScreen
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.StudioHomeScreen
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MutedGoldText
import com.example.ui.theme.OnGoldDark
import com.example.ui.theme.RoyalSurface
import com.example.ui.theme.TamimAutoEditTheme
import com.example.ui.theme.royalCinemaBackground
import com.example.ui.viewmodel.AccessUiState
import com.example.ui.viewmodel.AdminViewModel
import com.example.ui.viewmodel.EditorViewModel
import com.example.ui.viewmodel.SessionViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Capture any unexpected startup crash so users can see/copy the exact cause next launch
        installCrashRecorder(this)

        // CRITICAL: Initialize Firebase App Check with launch intent BEFORE Compose UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            TamimAutoEditTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent,
                ) {
                    TamimAppRoot()
                }
            }
        }
    }
}

private enum class AppDestination {
    GATE,
    STUDIO,
    ADMIN,
}

@Composable
private fun TamimAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var lastCrash by remember { mutableStateOf(readLastCrash(context)) }
    if (lastCrash != null) {
        CrashDiagnosticScreen(
            trace = lastCrash.orEmpty(),
            onCopy = { copyTextToClipboard(context, lastCrash.orEmpty(), "এরর লগ কপি হয়েছে!") },
            onContinue = {
                clearLastCrash(context)
                lastCrash = null
            },
        )
        return
    }

    val firebaseReady = remember(context) { isFirebaseReady(context) }
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    if (!firebaseReady) {
        AccessGateScreen(
            isSignedIn = false,
            userEmail = null,
            isAdmin = false,
            isBanned = false,
            isExpired = false,
            isRedeeming = false,
            redeemError = "এই APK বিল্ডে Firebase কনফিগারেশন (app/google-services.json) পাওয়া যায়নি। GitHub রিপোজিটরিতে app/google-services.json যোগ করে নতুন APK বিল্ড করুন অথবা টেলিগ্রামে যোগাযোগ করুন।",
            redeemSuccess = null,
            publicConfig = AppPublicConfig(),
            onGoogleAuthSuccess = {},
            onRedeemKey = {},
            onOpenAdmin = {},
            onSignOut = {},
        )
        return
    }

    var currentUser by remember {
        mutableStateOf<FirebaseUser?>(runCatching { Firebase.auth.currentUser }.getOrNull())
    }
    var autoCheckAttempted by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        runCatching { Firebase.auth.addAuthStateListener(listener) }
        onDispose { runCatching { Firebase.auth.removeAuthStateListener(listener) } }
    }

    LaunchedEffect(Unit) {
        if (!autoCheckAttempted && currentUser == null) {
            autoCheckAttempted = true
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = runCatching { Firebase.auth.currentUser }.getOrNull() },
                onUnauthenticated = {},
                scope = scope,
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AccessGateScreen(
            isSignedIn = false,
            userEmail = null,
            isAdmin = false,
            isBanned = false,
            isExpired = false,
            isRedeeming = false,
            redeemError = null,
            redeemSuccess = null,
            publicConfig = AppPublicConfig(),
            onGoogleAuthSuccess = { currentUser = runCatching { Firebase.auth.currentUser }.getOrNull() },
            onRedeemKey = {},
            onOpenAdmin = {},
            onSignOut = {},
        )
    } else {
        val uid = user.uid
        key(uid) {
            val repository = remember(context) { AccessRepository(context.applicationContext) }
            val sessionViewModel: SessionViewModel = viewModel(
                key = "session_$uid",
                factory = viewModelFactory {
                    initializer { SessionViewModel(repository) }
                },
            )
            val editorViewModel: EditorViewModel = viewModel(
                key = "editor_$uid",
                factory = viewModelFactory {
                    initializer { EditorViewModel() }
                },
            )
            val adminViewModel: AdminViewModel = viewModel(
                key = "admin_$uid",
                factory = viewModelFactory {
                    initializer { AdminViewModel(repository) }
                },
            )

            AuthenticatedAppShell(
                userEmail = user.email,
                sessionViewModel = sessionViewModel,
                editorViewModel = editorViewModel,
                adminViewModel = adminViewModel,
                onSignOut = {
                    signOutUser(
                        credentialManager = credentialManager,
                        scope = scope,
                        onSignOutComplete = { currentUser = null },
                    )
                },
            )
        }
    }
}

@Composable
private fun CrashDiagnosticScreen(
    trace: String,
    onCopy: () -> Unit,
    onContinue: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .royalCinemaBackground()
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = RoyalSurface,
            border = BorderStroke(1.2.dp, CrimsonBright),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "অ্যাপ চালু হতে সমস্যা হয়েছে",
                    style = MaterialTheme.typography.titleLarge,
                    color = CrimsonBright,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "নিচের এরর লগটি কপি করে পাঠালে সাথে সাথে ফিক্স করা যাবে:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedGoldText,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CrimsonContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = trace.take(1200),
                        style = MaterialTheme.typography.labelSmall.copy(color = IvoryText),
                        modifier = Modifier.padding(12.dp),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onCopy,
                        border = BorderStroke(1.dp, GoldPrimary),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_crash_log_button"),
                    ) {
                        Text("Copy Error", color = GoldPrimary)
                    }
                    Button(
                        onClick = onContinue,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGoldDark,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dismiss_crash_log_button"),
                    ) {
                        Text("Continue")
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedAppShell(
    userEmail: String?,
    sessionViewModel: SessionViewModel,
    editorViewModel: EditorViewModel,
    adminViewModel: AdminViewModel,
    onSignOut: () -> Unit,
) {
    val accessState by sessionViewModel.accessState.collectAsStateWithLifecycle()
    val redeemLoading by sessionViewModel.redeemLoading.collectAsStateWithLifecycle()
    val redeemError by sessionViewModel.redeemError.collectAsStateWithLifecycle()
    val redeemSuccess by sessionViewModel.redeemMessage.collectAsStateWithLifecycle()
    val publicConfig by sessionViewModel.publicConfig.collectAsStateWithLifecycle()

    var currentDest by remember { mutableStateOf(AppDestination.GATE) }

    when (val state = accessState) {
        AccessUiState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .royalCinemaBackground(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = GoldPrimary)
            }
        }

        is AccessUiState.Error -> {
            AccessGateScreen(
                isSignedIn = true,
                userEmail = userEmail,
                isAdmin = false,
                isBanned = false,
                isExpired = false,
                isRedeeming = false,
                redeemError = state.message,
                redeemSuccess = null,
                publicConfig = publicConfig,
                onGoogleAuthSuccess = {},
                onRedeemKey = sessionViewModel::redeemKey,
                onOpenAdmin = {},
                onSignOut = onSignOut,
            )
        }

        is AccessUiState.Ready -> {
            val activeDest = when {
                currentDest == AppDestination.ADMIN && state.isAdmin -> AppDestination.ADMIN
                state.hasAccess -> AppDestination.STUDIO
                else -> AppDestination.GATE
            }

            when (activeDest) {
                AppDestination.ADMIN -> AdminPanelScreen(
                    viewModel = adminViewModel,
                    onBack = {
                        currentDest = if (state.hasAccess) AppDestination.STUDIO else AppDestination.GATE
                    },
                )

                AppDestination.STUDIO -> StudioHomeScreen(
                    editorViewModel = editorViewModel,
                    isAdmin = state.isAdmin,
                    expiresAtMillis = state.expiresAtMillis,
                    publicConfig = publicConfig,
                    onOpenAdmin = { currentDest = AppDestination.ADMIN },
                    onSignOut = onSignOut,
                )

                AppDestination.GATE -> AccessGateScreen(
                    isSignedIn = true,
                    userEmail = userEmail,
                    isAdmin = state.isAdmin,
                    isBanned = state.isBanned,
                    isExpired = state.isExpired,
                    isRedeeming = redeemLoading,
                    redeemError = redeemError,
                    redeemSuccess = redeemSuccess,
                    publicConfig = publicConfig,
                    onGoogleAuthSuccess = {},
                    onRedeemKey = sessionViewModel::redeemKey,
                    onOpenAdmin = { currentDest = AppDestination.ADMIN },
                    onSignOut = onSignOut,
                )
            }
        }
    }
}
