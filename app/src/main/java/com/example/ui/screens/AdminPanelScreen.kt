package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.People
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AccessKeyRecord
import com.example.data.AccessKeyStatus
import com.example.data.UserProfileRecord
import com.example.data.formatRemainingDuration
import com.example.data.toShortDateLabel
import com.example.ui.components.RoyalStatusPill
import com.example.ui.components.copyTextToClipboard
import com.example.ui.components.sharePlainText
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonPrimary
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
import com.example.ui.theme.StatusExpired
import com.example.ui.theme.royalCinemaBackground
import com.example.ui.viewmodel.AdminListState
import com.example.ui.viewmodel.AdminViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    viewModel: AdminViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val keysState by viewModel.keysState.collectAsStateWithLifecycle()
    val usersState by viewModel.usersState.collectAsStateWithLifecycle()
    val publicConfig by viewModel.publicConfig.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val lastGeneratedKey by viewModel.lastGeneratedKey.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeFeedback()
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
                            text = "Admin Panel",
                            style = MaterialTheme.typography.titleLarge,
                            color = GoldBright,
                        )
                        Text(
                            text = "পাসওয়ার্ড ও ইউজার ম্যানেজমেন্ট",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedGoldText,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_back_button"),
                    ) {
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
                containerColor = Color(0xCC0B1410),
                contentColor = GoldBright,
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Create Key") },
                    icon = { Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("admin_tab_generate"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Users & Keys") },
                    icon = { Icon(Icons.Rounded.People, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("admin_tab_manage"),
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Support") },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("admin_tab_settings"),
                )
            }

            when (selectedTab) {
                0 -> GenerateKeyTab(
                    isBusy = isBusy,
                    lastGeneratedKey = lastGeneratedKey,
                    onGenerate = viewModel::generateKey,
                    onCopy = { code -> copyTextToClipboard(context, code, "কপি হয়েছে: $code") },
                    onShare = { code ->
                        sharePlainText(
                            context,
                            "TAMIM AUTO EDIT AI Access Password:\n$code\n\nঅ্যাপে লগইন করে আনলক করুন।",
                        )
                    },
                )

                1 -> ManageKeysAndUsersTab(
                    keysState = keysState,
                    usersState = usersState,
                    onToggleKeyBan = viewModel::toggleKeyBan,
                    onDeleteKey = viewModel::deleteKey,
                    onToggleUserBan = viewModel::toggleUserBan,
                    onCopyKey = { code -> copyTextToClipboard(context, code, "কপি হয়েছে: $code") },
                )

                2 -> SupportSettingsTab(
                    initialUrl = publicConfig.telegramUrl,
                    initialMessage = publicConfig.supportMessage,
                    isBusy = isBusy,
                    onSave = viewModel::saveTelegramConfig,
                )
            }
        }
    }
}

@Composable
private fun GenerateKeyTab(
    isBusy: Boolean,
    lastGeneratedKey: String?,
    onGenerate: (Int, String) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    val presetDays = listOf(1, 2, 3, 4, 5, 7, 15, 30)
    var selectedDaysText by remember { mutableStateOf("1") }
    var noteText by remember { mutableStateOf("") }
    val parsedDays = selectedDaysText.toIntOrNull()?.coerceIn(1, 365) ?: 1

    LazyColumn(
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = RoyalSurface,
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "কাস্টম মেয়াদের পাসওয়ার্ড তৈরি করুন",
                        style = MaterialTheme.typography.headlineSmall,
                        color = GoldBright,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "প্রিভিউ ফরম্যাট: TAMIM-EDIT-${parsedDays}DAY-XXXXX",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldBright,
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        presetDays.forEach { day ->
                            val isSelected = selectedDaysText == day.toString()
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedDaysText = day.toString() },
                                label = { Text("${day}D") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GoldPrimary,
                                    selectedLabelColor = OnGoldDark,
                                    containerColor = Color(0xFF0A120E),
                                    labelColor = IvoryText,
                                ),
                                modifier = Modifier.testTag("day_chip_$day"),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = selectedDaysText,
                        onValueChange = { value ->
                            selectedDaysText = value.filter { it.isDigit() }.take(3)
                        },
                        label = { Text("Custom Days (১–৩৬৫ দিন)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = adminFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_days_input"),
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it.take(150) },
                        label = { Text("Customer / Note (ঐচ্ছিক)") },
                        singleLine = true,
                        colors = adminFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("key_note_input"),
                    )

                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = {
                            onGenerate(parsedDays, noteText)
                            noteText = ""
                        },
                        enabled = !isBusy && selectedDaysText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGoldDark,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("generate_key_button"),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = OnGoldDark,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generate Password ($parsedDays DAY)")
                        }
                    }
                }
            }
        }

        if (lastGeneratedKey != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = EmeraldContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.2.dp, EmeraldBright),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "সর্বশেষ তৈরি পাসওয়ার্ড",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA9F5D3),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = lastGeneratedKey,
                            style = MaterialTheme.typography.titleLarge.copy(color = GoldBright),
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onCopy(lastGeneratedKey) },
                                border = BorderStroke(1.dp, GoldPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("copy_generated_key_button"),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy", color = GoldBright)
                            }
                            Button(
                                onClick = { onShare(lastGeneratedKey) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldPrimary,
                                    contentColor = IvoryText,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_generated_key_button"),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManageKeysAndUsersTab(
    keysState: AdminListState<AccessKeyRecord>,
    usersState: AdminListState<UserProfileRecord>,
    onToggleKeyBan: (AccessKeyRecord) -> Unit,
    onDeleteKey: (String) -> Unit,
    onToggleUserBan: (UserProfileRecord) -> Unit,
    onCopyKey: (String) -> Unit,
) {
    var showUsers by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilterChip(
                selected = !showUsers,
                onClick = { showUsers = false },
                label = { Text("Access Keys") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = GoldPrimary,
                    selectedLabelColor = OnGoldDark,
                ),
                modifier = Modifier.testTag("filter_keys_chip"),
            )
            FilterChip(
                selected = showUsers,
                onClick = { showUsers = true },
                label = { Text("Registered Users") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CrimsonPrimary,
                    selectedLabelColor = IvoryText,
                ),
                modifier = Modifier.testTag("filter_users_chip"),
            )
        }

        if (!showUsers) {
            when (keysState) {
                AdminListState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator(color = GoldPrimary)
                }
                is AdminListState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                    Text(keysState.message, color = CrimsonBright)
                }
                is AdminListState.Success -> {
                    if (keysState.items.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                            Text("কোনো পাসওয়ার্ড তৈরি করা হয়নি। 'Create Key' ট্যাব থেকে বানান।", color = MutedGoldText)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(keysState.items, key = { it.code }) { keyRecord ->
                                AdminKeyCard(
                                    record = keyRecord,
                                    onCopy = { onCopyKey(keyRecord.code) },
                                    onToggleBan = { onToggleKeyBan(keyRecord) },
                                    onDelete = { onDeleteKey(keyRecord.code) },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            when (usersState) {
                AdminListState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator(color = GoldPrimary)
                }
                is AdminListState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                    Text(usersState.message, color = CrimsonBright)
                }
                is AdminListState.Success -> {
                    if (usersState.items.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                            Text("এখনো কোনো ইউজার সাইন-ইন করেননি।", color = MutedGoldText)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(usersState.items, key = { it.userId }) { user ->
                                AdminUserCard(
                                    user = user,
                                    onToggleBan = { onToggleUserBan(user) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminKeyCard(
    record: AccessKeyRecord,
    onCopy: () -> Unit,
    onToggleBan: () -> Unit,
    onDelete: () -> Unit,
) {
    val expired = record.isExpired()
    val statusLabel = when {
        record.parsedStatus == AccessKeyStatus.BANNED -> "BANNED"
        record.parsedStatus == AccessKeyStatus.REVOKED -> "REVOKED"
        expired -> "EXPIRED"
        record.isClaimed -> "ACTIVE"
        else -> "UNUSED"
    }
    val statusColor = when (statusLabel) {
        "BANNED", "REVOKED" -> StatusBanned
        "EXPIRED" -> StatusExpired
        "ACTIVE" -> StatusActive
        else -> GoldBright
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = RoyalSurface,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = record.code,
                    style = MaterialTheme.typography.labelMedium.copy(color = GoldBright),
                    modifier = Modifier.weight(1f),
                )
                RoyalStatusPill(text = statusLabel, accentColor = statusColor)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "মেয়াদ: ${record.durationDays} দিন • তৈরি: ${record.createdAt.toShortDateLabel()}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!record.boundUserEmail.isNullOrBlank()) {
                Text(
                    text = "ইউজার: ${record.boundUserName ?: ""} (${record.boundUserEmail}) • ${formatRemainingDuration(record.expiresAtMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldBright,
                )
            }
            if (!record.note.isNullOrBlank()) {
                Text(
                    text = "নোট: ${record.note}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedGoldText,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCopy) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Key", tint = GoldBright)
                }
                Spacer(modifier = Modifier.width(4.dp))
                OutlinedButton(
                    onClick = onToggleBan,
                    border = BorderStroke(
                        1.dp,
                        if (record.parsedStatus == AccessKeyStatus.BANNED) EmeraldBright else CrimsonBright,
                    ),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(
                        imageVector = if (record.parsedStatus == AccessKeyStatus.BANNED) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                        contentDescription = null,
                        tint = if (record.parsedStatus == AccessKeyStatus.BANNED) EmeraldBright else CrimsonBright,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (record.parsedStatus == AccessKeyStatus.BANNED) "Unban" else "Ban",
                        color = if (record.parsedStatus == AccessKeyStatus.BANNED) EmeraldBright else CrimsonBright,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Key", tint = MutedGoldText)
                }
            }
        }
    }
}

@Composable
private fun AdminUserCard(
    user: UserProfileRecord,
    onToggleBan: () -> Unit,
) {
    val accent = if (user.banned) StatusBanned else StatusActive
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (user.banned) CrimsonContainer.copy(alpha = 0.65f) else RoyalSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = user.displayName.ifBlank { "User" },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = IvoryText,
                    )
                    RoyalStatusPill(
                        text = if (user.banned) "BANNED" else "ACTIVE",
                        accentColor = accent,
                    )
                }
                Text(text = user.email, style = MaterialTheme.typography.bodyMedium)
                if (!user.activeKeyCode.isNullOrBlank()) {
                    Text(
                        text = "${user.activeKeyCode} • ${formatRemainingDuration(user.expiresAtMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldBright,
                    )
                }
            }
            Button(
                onClick = onToggleBan,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (user.banned) EmeraldPrimary else CrimsonPrimary,
                    contentColor = IvoryText,
                ),
                modifier = Modifier.height(48.dp),
            ) {
                Text(if (user.banned) "Unban" else "Ban")
            }
        }
    }
}

@Composable
private fun SupportSettingsTab(
    initialUrl: String,
    initialMessage: String,
    isBusy: Boolean,
    onSave: (String, String) -> Unit,
) {
    var telegramUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var supportMsg by remember(initialMessage) { mutableStateOf(initialMessage) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = RoyalSurface,
            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "টেলিগ্রাম হেল্প বাটন কনফিগারেশন",
                    style = MaterialTheme.typography.headlineSmall,
                    color = GoldBright,
                )
                OutlinedTextField(
                    value = telegramUrl,
                    onValueChange = { telegramUrl = it },
                    label = { Text("Telegram Link (https://t.me/...)") },
                    singleLine = true,
                    colors = adminFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_telegram_url_input"),
                )
                OutlinedTextField(
                    value = supportMsg,
                    onValueChange = { supportMsg = it.take(300) },
                    label = { Text("হেল্প মেসেজ (বাংলা/ইংরেজি)") },
                    minLines = 3,
                    colors = adminFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_support_msg_input"),
                )
                Button(
                    onClick = { onSave(telegramUrl, supportMsg) },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldPrimary,
                        contentColor = OnGoldDark,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("save_telegram_config_button"),
                ) {
                    Text("Save Support Settings")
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
    focusedContainerColor = Color(0xFF0A1410),
    unfocusedContainerColor = Color(0xFF070F0C),
)
