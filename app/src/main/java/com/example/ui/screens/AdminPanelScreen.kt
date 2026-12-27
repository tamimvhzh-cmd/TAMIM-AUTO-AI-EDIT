package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AccessKeyStatusValues
import com.example.data.IssuedKeyEntity
import com.example.data.formatShortTimestamp
import com.example.ui.components.ApiDownloadSheet
import com.example.ui.components.RoyalStatusPill
import com.example.ui.components.copyTextToClipboard
import com.example.ui.components.sharePlainText
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MutedGoldText
import com.example.ui.theme.OnGoldDark
import com.example.ui.theme.RoyalSurface
import com.example.ui.theme.RoyalSurfaceBorder
import com.example.ui.theme.StatusActive
import com.example.ui.theme.StatusBanned
import com.example.ui.theme.royalCinemaBackground
import com.example.ui.viewmodel.AdminViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    viewModel: AdminViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val issuedKeys by viewModel.issuedKeys.collectAsStateWithLifecycle()
    val publicConfig by viewModel.publicConfig.collectAsStateWithLifecycle()
    val apiDownloadUrl by viewModel.apiDownloadUrl.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val lastGeneratedKey by viewModel.lastGeneratedKey.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showApiTestSheet by remember { mutableStateOf(false) }

    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .royalCinemaBackground(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "ADMIN CONTROL PANEL",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = GoldBright,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                        Text(
                            text = "Offline Device-Locked Key Manager",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldBright,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = GoldBright,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xCC0A110E)),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xB809120E),
                contentColor = GoldBright,
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Create Key") },
                    icon = { Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("admin_tab_create"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Keys (${issuedKeys.size})") },
                    icon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("admin_tab_keys"),
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Settings") },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("admin_tab_settings"),
                )
            }

            when (selectedTab) {
                0 -> CreateKeyTab(
                    thisDeviceCode = viewModel.thisDeviceCode,
                    isBusy = isBusy,
                    lastGeneratedKey = lastGeneratedKey,
                    onGenerate = viewModel::generateKey,
                    onCopy = { copyTextToClipboard(context, it, "পাসওয়ার্ড কপি হয়েছে!") },
                    onShare = { sharePlainText(context, it) },
                )

                1 -> KeysRegistryTab(
                    keys = issuedKeys,
                    onToggleBan = viewModel::setKeyBanned,
                    onDelete = viewModel::deleteKey,
                    onCopy = { copyTextToClipboard(context, it, "পাসওয়ার্ড কপি হয়েছে!") },
                    onShare = { sharePlainText(context, it) },
                )

                2 -> AdminSettingsTab(
                    currentTelegramUrl = publicConfig.telegramUrl,
                    currentSupportMessage = publicConfig.supportMessage,
                    currentApiUrl = apiDownloadUrl,
                    onSaveApiUrl = viewModel::saveApiDownloadUrl,
                    onResetApiUrl = viewModel::resetApiDownloadUrl,
                    onTestApiPage = { showApiTestSheet = true },
                    onSaveSupport = viewModel::saveSupportConfig,
                    onChangePin = viewModel::changeAdminPin,
                )
            }
        }
    }

    if (showApiTestSheet) {
        ApiDownloadSheet(
            apiUrl = apiDownloadUrl,
            payload = null,
            onDismiss = { showApiTestSheet = false },
        )
    }
}

@Composable
private fun CreateKeyTab(
    thisDeviceCode: String,
    isBusy: Boolean,
    lastGeneratedKey: IssuedKeyEntity?,
    onGenerate: (String, Int, String) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    var targetDevice by remember { mutableStateOf("") }
    var daysInput by remember { mutableStateOf("1") }
    var isLifetime by remember { mutableStateOf(false) }
    var noteInput by remember { mutableStateOf("") }
    val presets = listOf(1, 2, 3, 5, 7, 15, 30)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = RoyalSurface,
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Generate Device-Locked Password",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = GoldBright,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Text(
                        text = "কাস্টমারের Device Code বসালে এমন পাসওয়ার্ড তৈরি হবে যেটা শুধু ওই ফোনেই একবার কাজ করবে।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedGoldText,
                    )

                    OutlinedTextField(
                        value = targetDevice,
                        onValueChange = { targetDevice = it.uppercase() },
                        label = { Text("Customer Device Code") },
                        placeholder = { Text("TM-8K2P-4N9X") },
                        leadingIcon = { Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = EmeraldBright) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        colors = adminFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_device_code_input"),
                    )

                    OutlinedButton(
                        onClick = { targetDevice = thisDeviceCode },
                        border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_use_this_device_button"),
                    ) {
                        Text("Use This Phone ($thisDeviceCode)", color = EmeraldBright)
                    }

                    Text(
                        text = "মেয়াদ (Days বা Lifetime স্থায়ী)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedGoldText,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = isLifetime,
                            onClick = { isLifetime = true },
                            label = { Text("Lifetime • স্থায়ী") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EmeraldPrimary,
                                selectedLabelColor = IvoryText,
                                containerColor = Color(0xFF0A120E),
                                labelColor = GoldBright,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isLifetime,
                                borderColor = GoldPrimary.copy(alpha = 0.65f),
                                selectedBorderColor = EmeraldBright,
                            ),
                            modifier = Modifier.testTag("admin_days_chip_lifetime"),
                        )
                        presets.forEach { d ->
                            val selected = !isLifetime && daysInput == d.toString()
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    isLifetime = false
                                    daysInput = d.toString()
                                },
                                label = { Text("${d}D") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GoldPrimary,
                                    selectedLabelColor = OnGoldDark,
                                    containerColor = Color(0xFF0A120E),
                                    labelColor = MutedGoldText,
                                ),
                                modifier = Modifier.testTag("admin_days_chip_$d"),
                            )
                        }
                    }

                    if (isLifetime) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "সারা জীবনের জন্য (Lifetime) পাসওয়ার্ড — শুধু এই ফোনে একবার ব্যবহার হবে, কখনো মেয়াদ শেষ হবে না।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFBFF7DE),
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = daysInput,
                            onValueChange = { daysInput = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = { Text("Custom Days (1–365)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = adminFieldColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_custom_days_input"),
                        )
                    }

                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it.take(120) },
                        label = { Text("Customer Name / Note (Optional)") },
                        singleLine = true,
                        colors = adminFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_key_note_input"),
                    )

                    Button(
                        onClick = {
                            val d = if (isLifetime) 0 else (daysInput.toIntOrNull()?.coerceIn(1, 365) ?: 1)
                            onGenerate(targetDevice, d, noteInput)
                        },
                        enabled = !isBusy && targetDevice.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGoldDark,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("admin_generate_key_button"),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(Modifier.size(20.dp), OnGoldDark, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (isLifetime) "Generate Lifetime Password" else "Generate Locked Password")
                        }
                    }
                }
            }
        }

        lastGeneratedKey?.let { key ->
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = EmeraldContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.2.dp, EmeraldBright),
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
                            val validityLabel = if (key.durationDays == 0) "LIFETIME" else "${key.durationDays} DAY"
                            Text("Generated Key Ready!", color = EmeraldBright, fontWeight = FontWeight.Bold)
                            RoyalStatusPill(text = validityLabel, accentColor = GoldBright)
                        }
                        Text(
                            text = key.keyCode,
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = GoldBright,
                                fontWeight = FontWeight.Bold,
                            ),
                            modifier = Modifier.testTag("admin_generated_key_text"),
                        )
                        Text(
                            text = "Locked to Device: ${key.targetDeviceCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = IvoryText,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onCopy(key.keyCode) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GoldPrimary,
                                    contentColor = OnGoldDark,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("admin_copy_generated_key_button"),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy")
                            }
                            OutlinedButton(
                                onClick = {
                                    val vText = if (key.durationDays == 0) "Lifetime (স্থায়ী)" else "${key.durationDays} Day(s)"
                                    onShare(
                                        "TAMIM AUTO EDIT AI\nPassword: ${key.keyCode}\nDevice: ${key.targetDeviceCode}\nValidity: $vText",
                                    )
                                },
                                border = BorderStroke(1.dp, GoldBright),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("admin_share_generated_key_button"),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, tint = GoldBright, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share", color = GoldBright)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeysRegistryTab(
    keys: List<IssuedKeyEntity>,
    onToggleBan: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    if (keys.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(24.dp),
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = MutedGoldText, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(10.dp))
                Text("এখনো কোনো পাসওয়ার্ড তৈরি করা হয়নি", color = IvoryText, style = MaterialTheme.typography.titleMedium)
                Text("Create Key ট্যাব থেকে কাস্টমারের Device Code দিয়ে প্রথম কী তৈরি করুন।", color = MutedGoldText, style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(keys, key = { it.keyCode }) { entry ->
            val isBanned = entry.status == AccessKeyStatusValues.BANNED
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = RoyalSurface,
                border = BorderStroke(1.dp, if (isBanned) StatusBanned.copy(alpha = 0.65f) else RoyalSurfaceBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.keyCode,
                            style = MaterialTheme.typography.labelMedium,
                            color = GoldBright,
                        )
                        RoyalStatusPill(
                            text = when {
                                isBanned -> "BANNED"
                                entry.durationDays == 0 -> "LIFETIME"
                                else -> "${entry.durationDays}D ACTIVE"
                            },
                            accentColor = when {
                                isBanned -> StatusBanned
                                entry.durationDays == 0 -> GoldBright
                                else -> StatusActive
                            },
                        )
                    }
                    Text(
                        text = "Device: ${entry.targetDeviceCode} • ${formatShortTimestamp(entry.createdAtMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedGoldText,
                    )
                    if (entry.note.isNotBlank()) {
                        Text(text = entry.note, style = MaterialTheme.typography.bodyMedium, color = IvoryText)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { onCopy(entry.keyCode) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = GoldBright)
                        }
                        IconButton(
                            onClick = {
                                val vText = if (entry.durationDays == 0) "Lifetime" else "${entry.durationDays} Days"
                                onShare("TAMIM AUTO EDIT AI\nPassword: ${entry.keyCode}\nDevice: ${entry.targetDeviceCode}\nValidity: $vText")
                            },
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share", tint = EmeraldBright)
                        }
                        IconButton(onClick = { onToggleBan(entry.keyCode, !isBanned) }) {
                            Icon(
                                imageVector = if (isBanned) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                                contentDescription = if (isBanned) "Unban" else "Ban",
                                tint = if (isBanned) StatusActive else CrimsonBright,
                            )
                        }
                        IconButton(onClick = { onDelete(entry.keyCode) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MutedGoldText)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSettingsTab(
    currentTelegramUrl: String,
    currentSupportMessage: String,
    currentApiUrl: String,
    onSaveApiUrl: (String) -> Unit,
    onResetApiUrl: () -> Unit,
    onTestApiPage: () -> Unit,
    onSaveSupport: (String, String) -> Unit,
    onChangePin: (String, String, String) -> Unit,
) {
    var apiUrlInput by remember(currentApiUrl) { mutableStateOf(currentApiUrl) }
    var telegramUrl by remember(currentTelegramUrl) { mutableStateOf(currentTelegramUrl) }
    var supportMsg by remember(currentSupportMessage) { mutableStateOf(currentSupportMessage) }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = RoyalSurface,
                border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = EmeraldBright)
                        Spacer(Modifier.width(8.dp))
                        Text("API Auto-Download URL", color = EmeraldBright, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "ছবি ও ভিডিও ডাউনলোড বাটনে চাপ দিলে এই API পেজটি অ্যাপের ভেতর অটো ওপেন হবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedGoldText,
                    )
                    OutlinedTextField(
                        value = apiUrlInput,
                        onValueChange = { apiUrlInput = it },
                        label = { Text("HTTPS API Link") },
                        singleLine = true,
                        colors = adminFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_api_url_input"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSaveApiUrl(apiUrlInput) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldPrimary,
                                contentColor = IvoryText,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("admin_save_api_url_button"),
                        ) {
                            Text("Save API", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onTestApiPage,
                            border = BorderStroke(1.dp, GoldBright),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("admin_test_api_url_button"),
                        ) {
                            Text("Test Page", color = GoldBright, maxLines = 1, softWrap = false)
                        }
                    }
                    OutlinedButton(
                        onClick = onResetApiUrl,
                        border = BorderStroke(1.dp, RoyalSurfaceBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_reset_api_url_button"),
                    ) {
                        Text("Reset Default API Link", color = MutedGoldText)
                    }
                }
            }
        }
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = RoyalSurface,
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LockReset, contentDescription = null, tint = GoldBright)
                        Spacer(Modifier.width(8.dp))
                        Text("Change Admin PIN", color = GoldBright, style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { currentPin = it.take(24) },
                        label = { Text("Current PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        colors = adminFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it.take(24) },
                        label = { Text("New PIN (4–24 digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        colors = adminFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it.take(24) },
                        label = { Text("Confirm New PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        colors = adminFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onChangePin(currentPin, newPin, confirmPin)
                            currentPin = ""
                            newPin = ""
                            confirmPin = ""
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGoldDark,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("admin_change_pin_button"),
                    ) {
                        Text("Update Admin PIN")
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = RoyalSurface,
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Telegram Help Contact", color = EmeraldBright, style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = telegramUrl,
                        onValueChange = { telegramUrl = it },
                        label = { Text("Telegram Link (https://t.me/...)") },
                        singleLine = true,
                        colors = adminFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = supportMsg,
                        onValueChange = { supportMsg = it },
                        label = { Text("Help Message") },
                        minLines = 2,
                        colors = adminFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { onSaveSupport(telegramUrl, supportMsg) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = IvoryText,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("admin_save_support_button"),
                    ) {
                        Text("Save Support Info")
                    }
                }
            }
        }
    }
}

@Composable
private fun adminFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GoldBright,
    unfocusedBorderColor = RoyalSurfaceBorder,
    focusedLabelColor = GoldBright,
    unfocusedLabelColor = MutedGoldText,
    cursorColor = GoldBright,
    focusedTextColor = IvoryText,
    unfocusedTextColor = IvoryText,
    focusedContainerColor = Color(0xFF0A120E),
    unfocusedContainerColor = Color(0xFF09110D),
)
