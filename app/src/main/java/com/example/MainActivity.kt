package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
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
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOutUser
import com.example.core.configureAppCheck
import com.example.data.AccessRepository
import com.example.data.AppPublicConfig
import com.example.ui.screens.AccessGateScreen
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.StudioHomeScreen
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.TamimAutoEditTheme
import com.example.ui.theme.royalCinemaBackground
import com.example.ui.viewmodel.AccessUiState
import com.example.ui.viewmodel.AdminViewModel
import com.example.ui.viewmodel.EditorViewModel
import com.example.ui.viewmodel.SessionViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var autoCheckAttempted by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (!autoCheckAttempted && currentUser == null) {
            autoCheckAttempted = true
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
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
            onGoogleAuthSuccess = { currentUser = Firebase.auth.currentUser },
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
