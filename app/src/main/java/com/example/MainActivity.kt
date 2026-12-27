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
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.clearLastCrash
import com.example.core.installCrashRecorder
import com.example.core.readLastCrash
import com.example.data.ApiDownloadConfigStore
import com.example.data.LocalAccessRepository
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashRecorder(this)
        enableEdgeToEdge()

        setContent {
            TamimAutoEditTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent,
                ) {
                    TamimOfflineAppRoot()
                }
            }
        }
    }
}

@Composable
private fun TamimOfflineAppRoot() {
    val context = LocalContext.current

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

    val repository = remember(context) { LocalAccessRepository(context.applicationContext) }
    val apiConfigStore = remember(context) { ApiDownloadConfigStore(context.applicationContext) }
    val apiDownloadUrl by apiConfigStore.apiUrl.collectAsStateWithLifecycle()

    val sessionViewModel: SessionViewModel = viewModel(
        factory = viewModelFactory { initializer { SessionViewModel(repository) } },
    )
    val adminViewModel: AdminViewModel = viewModel(
        factory = viewModelFactory { initializer { AdminViewModel(repository, apiConfigStore) } },
    )
    val editorViewModel: EditorViewModel = viewModel(
        factory = viewModelFactory { initializer { EditorViewModel() } },
    )

    val accessState by sessionViewModel.accessState.collectAsStateWithLifecycle()
    val isAdminUnlocked by sessionViewModel.isAdminUnlocked.collectAsStateWithLifecycle()
    val adminPinError by sessionViewModel.adminPinError.collectAsStateWithLifecycle()
    val redeemLoading by sessionViewModel.redeemLoading.collectAsStateWithLifecycle()
    val redeemError by sessionViewModel.redeemError.collectAsStateWithLifecycle()
    val redeemSuccess by sessionViewModel.redeemMessage.collectAsStateWithLifecycle()
    val publicConfig by sessionViewModel.publicConfig.collectAsStateWithLifecycle()

    if (isAdminUnlocked) {
        AdminPanelScreen(
            viewModel = adminViewModel,
            onBack = sessionViewModel::lockAdmin,
        )
        return
    }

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

        is AccessUiState.Ready -> {
            if (state.hasAccess) {
                StudioHomeScreen(
                    editorViewModel = editorViewModel,
                    expiresAtMillis = state.expiresAtMillis,
                    publicConfig = publicConfig,
                    apiDownloadUrl = apiDownloadUrl,
                    adminPinError = adminPinError,
                    onSubmitAdminPin = { pin -> sessionViewModel.unlockAdminWithPin(pin) {} },
                    onClearAdminPinError = sessionViewModel::clearAdminPinError,
                    onLockSession = sessionViewModel::lockStudioSession,
                )
            } else {
                AccessGateScreen(
                    deviceCode = state.deviceCode,
                    isExpired = state.isExpired,
                    isRedeeming = redeemLoading,
                    redeemError = redeemError,
                    redeemSuccess = redeemSuccess,
                    adminPinError = adminPinError,
                    publicConfig = publicConfig,
                    onRedeemKey = sessionViewModel::redeemKey,
                    onSubmitAdminPin = { pin -> sessionViewModel.unlockAdminWithPin(pin) {} },
                    onClearAdminPinError = sessionViewModel::clearAdminPinError,
                )
            }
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
            .windowInsetsPadding(WindowInsets.safeDrawing)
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
