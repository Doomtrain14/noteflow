package com.noteflow.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.noteflow.app.BuildConfig
import com.noteflow.app.data.Section
import com.noteflow.app.data.ServerConfig
import com.noteflow.app.data.ServerMode
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.*
import com.noteflow.app.ui.navigation.LocalBottomBarClearance
import com.noteflow.app.ui.theme.NOTEFLOW_ACCENT_PRESETS
import com.noteflow.app.ui.theme.NoteFlowColors
import com.noteflow.app.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import java.time.Instant

@Composable
fun FoldersScreen(state: NoteFlowUiState, vm: NoteFlowViewModel) {
    val bottomClearance = LocalBottomBarClearance.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var newName by remember { mutableStateOf("") }
    var pendingDeleteSection by remember { mutableStateOf<Section?>(null) }
    fun add() {
        if (newName.isBlank()) return
        vm.createSection(newName)
        newName = ""
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    Column(modifier = Modifier.fillMaxSize().nfDismissKeyboardOnTapOutside().statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        NfScreenHeader(title = "Folders", subtitle = "${state.sections.size} folders")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NfCompactField(
                value = newName,
                onValueChange = { newName = it },
                placeholder = "New folder name…",
                leadingIcon = Icons.Rounded.CreateNewFolder,
                onImeAction = { add() },
                modifier = Modifier.weight(1f)
            )
            NfPrimaryButton(text = "Add", icon = Icons.Rounded.Add, enabled = newName.isNotBlank(), onClick = { add() })
        }
        Spacer(Modifier.height(14.dp))
        val listState = rememberLazyListState()
        val scrolling = { listState.isScrollInProgress }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomClearance + 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "all") {
                ListRow(
                    icon = Icons.Rounded.Inbox,
                    title = "All notes",
                    subtitle = "${state.activeNotes.count { it.sectionId == null }} unfiled · ${state.activeNotes.size} total",
                    onClick = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        vm.openFolder(null)
                    },
                    modifier = nfAnimateItem().nfBubbleReveal(itemKey = "all", revealKey = Unit, staggerIndex = 0, isScrolling = scrolling)
                )
            }
            itemsIndexed(state.sections.sortedBy { it.name.lowercase() }, key = { _, sec -> sec.id }) { index, sec ->
                val count = state.activeNotes.count { it.sectionId == sec.id }
                ListRow(
                    icon = Icons.Rounded.Folder,
                    title = sec.name,
                    subtitle = "$count ${if (count == 1) "note" else "notes"}",
                    onClick = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        vm.openFolder(sec.id)
                    },
                    modifier = nfAnimateItem().nfBubbleReveal(
                        itemKey = sec.id,
                        revealKey = Unit,
                        staggerIndex = NfReveal.staggerIndex(index + 1),
                        isScrolling = scrolling
                    ),
                    trailing = {
                        NfIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete folder ${sec.name}",
                            tint = MaterialTheme.colorScheme.error,
                            onClick = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                pendingDeleteSection = sec
                            }
                        )
                    }
                )
            }
        }
    }

    pendingDeleteSection?.let { sec ->
        NfConfirmDialog(
            onDismissRequest = { pendingDeleteSection = null },
            title = "Delete folder?",
            message = "Delete \"${sec.name}\"? Notes inside will stay in Unfiled.",
            confirmLabel = "Delete",
            onConfirm = { vm.deleteSection(sec.id) }
        )
    }
}

@Composable
private fun ListRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
) {
    NfCard(modifier = modifier.fillMaxWidth(), padding = 12.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NfTile(icon = icon)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing()
        }
    }
}

@Composable
fun TagsScreen(state: NoteFlowUiState, vm: NoteFlowViewModel) {
    val bottomClearance = LocalBottomBarClearance.current
    val tags = state.allTags
    val max = tags.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    val primary = MaterialTheme.colorScheme.primary

    Column(modifier = Modifier.fillMaxSize().nfDismissKeyboardOnTapOutside().statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        NfScreenHeader(title = "Tags", subtitle = "${tags.size} tags")
        Spacer(Modifier.height(14.dp))
        if (tags.isEmpty()) {
            NfEmptyState(icon = Icons.Rounded.Tag, title = "No tags yet", body = "Add tags inside any note to group ideas across folders.")
        } else {
            val listState = rememberLazyListState()
            val scrolling = { listState.isScrollInProgress }
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = bottomClearance + 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(tags, key = { _, entry -> entry.first }) { index, (tag, count) ->
                    NfCard(
                        modifier = nfAnimateItem()
                            .nfBubbleReveal(itemKey = tag, revealKey = Unit, staggerIndex = NfReveal.staggerIndex(index), isScrolling = scrolling)
                            .fillMaxWidth(),
                        padding = 0.dp,
                        onClick = { vm.openTag(tag) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawBehind { drawRect(primary.copy(alpha = 0.06f), size = Size(size.width * (count.toFloat() / max).coerceAtLeast(0.08f), size.height)) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NfTile(icon = Icons.Rounded.Tag, size = 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(tag, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            NfChip(text = "$count")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LockedVaultScreen(
    state: NoteFlowUiState,
    vm: NoteFlowViewModel,
    darkTheme: Boolean,
    onSelectNote: (String) -> Unit,
    onRequestUnlock: () -> Unit,
    onRequestPinSetup: () -> Unit,
    onRequestBiometric: () -> Unit
) {
    val bottomClearance = LocalBottomBarClearance.current
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = Instant.now()
        }
    }

    Column(modifier = Modifier.fillMaxSize().nfDismissKeyboardOnTapOutside().statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        NfScreenHeader(title = "Locked Vault", subtitle = "${state.lockedNotes.size} protected") {
            if (state.hasPinCode && state.pinUnlocked) {
                NfSquareButton(icon = Icons.Rounded.Add, contentDescription = "New locked note", onClick = { vm.createNote(locked = true) }, primary = true)
            }
        }
        Spacer(Modifier.height(14.dp))

        when {
            !state.hasPinCode -> NfEmptyState(
                icon = Icons.Rounded.Shield,
                tint = NoteFlowColors.VaultViolet,
                title = "Set up your Vault PIN",
                body = "Protect sensitive notes with a 4 or 6-digit PIN synced across iOS, Android, and Web.",
                actionLabel = "Create Vault PIN",
                onAction = onRequestPinSetup
            )

            !state.pinUnlocked -> NfCard(padding = 24.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NfTile(icon = Icons.Rounded.Lock, tint = NoteFlowColors.VaultViolet, size = 52.dp)
                    Text("Vault is locked", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${state.lockedNotes.size} protected notes hidden until unlocked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NfPrimaryButton(text = "Unlock with PIN", icon = Icons.Rounded.Pin, onClick = onRequestUnlock)
                        if (state.biometricEnabled) {
                            NfSecondaryButton(text = "Biometric", icon = Icons.Rounded.Fingerprint, onClick = onRequestBiometric)
                        }
                    }
                }
            }

            else -> {
                NfCard(padding = 0.dp) {
                    Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = NoteFlowColors.SuccessGreen, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Vault unlocked · ${state.lockedNotes.size} notes",
                            style = MaterialTheme.typography.labelLarge,
                            color = NoteFlowColors.SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                        NfSecondaryButton(text = "Lock", icon = Icons.Rounded.Lock, onClick = { vm.lockVault() }, height = 36.dp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                val actions = NoteCardActions(
                    darkTheme = darkTheme,
                    sections = state.sections,
                    activeNoteId = state.activeNoteId,
                    vaultUnlocked = true,
                    isTrash = false,
                    now = now,
                    resolveUrl = vm.api::resolveFileUrl,
                    onSelect = onSelectNote,
                    onRestore = {},
                    onDelete = {}
                )
                val listState = rememberLazyListState()
                val scrolling = { listState.isScrollInProgress }
                LazyColumn(state = listState, contentPadding = PaddingValues(bottom = bottomClearance + 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(state.lockedNotes.sortedByDescending { com.noteflow.app.data.PbTime.parse(it.updatedAt) ?: Instant.MIN }, key = { _, note -> note.id }) { index, note ->
                        NoteListCard(
                            note = note,
                            actions = actions,
                            modifier = nfAnimateItem().nfBubbleReveal(
                                itemKey = note.id,
                                revealKey = Unit,
                                staggerIndex = NfReveal.staggerIndex(index),
                                isScrolling = scrolling
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(icon: ImageVector, title: String, subtitle: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    NfCard(modifier = modifier, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NfTile(icon = icon, size = 32.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NfRadius.button))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = nfSwitchColors())
    }
}

@Composable
fun SettingsScreen(state: NoteFlowUiState, vm: NoteFlowViewModel, onRequestPinSetup: () -> Unit) {
    val bottomClearance = LocalBottomBarClearance.current
    val scheme = MaterialTheme.colorScheme
    var draftMode by remember(state.serverMode) { mutableStateOf(state.serverMode) }
    var draftUrl by remember(state.customServerUrl) { mutableStateOf(state.customServerUrl) }
    var pendingSwitch by remember { mutableStateOf<Pair<ServerMode, String>?>(null) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showRemovePinConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nfDismissKeyboardOnTapOutside()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = bottomClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        NfScreenHeader(title = "Settings", subtitle = null)

        NfCard(modifier = Modifier.nfSubtleReveal(0), padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(46.dp).clip(CircleShape).background(scheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text((state.user?.username ?: "U").take(2).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.user?.username.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.user?.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                NfSecondaryButton(
                    text = "Sign out",
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    tint = scheme.error,
                    onClick = { showSignOutConfirm = true },
                    height = 36.dp
                )
            }
        }

        SettingsCard(Icons.Rounded.Palette, "Appearance", "Gallery Daylight and One Dark Pro with 9 accents.", Modifier.nfSubtleReveal(1)) {
            NfChoiceChips(
                options = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"),
                selected = state.themeMode,
                onSelect = { vm.setThemeMode(it) }
            )
            Spacer(Modifier.height(12.dp))
            Text("Accent color", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NOTEFLOW_ACCENT_PRESETS.forEach { preset ->
                    val selected = state.accentHex.equals(preset.hex, ignoreCase = true)
                    val scale by animateFloatAsState(if (selected) 1.08f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "accentScale")
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(NoteFlowColors.parseHex(preset.hex))
                            .border(if (selected) 2.5.dp else 0.dp, scheme.onSurface, CircleShape)
                            .nfClickable(pressedScale = 0.88f) { vm.setAccentHex(preset.hex) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) Icon(Icons.Rounded.Check, contentDescription = preset.name, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        SettingsCard(
            Icons.Rounded.Lock,
            "Note lock & biometrics",
            if (state.hasPinCode) "Your vault PIN is active and synced across devices." else "No vault PIN configured yet.",
            Modifier.nfSubtleReveal(2)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NfSecondaryButton(
                    text = if (state.hasPinCode) "Change PIN" else "Set vault PIN",
                    icon = Icons.Rounded.Key,
                    onClick = onRequestPinSetup,
                    modifier = Modifier.weight(1f)
                )
                if (state.hasPinCode) {
                    NfSecondaryButton(
                        text = "Remove PIN",
                        icon = Icons.Rounded.DeleteOutline,
                        tint = scheme.error,
                        onClick = { showRemovePinConfirm = true },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = scheme.outline)
            SwitchRow(
                title = "Fingerprint / face unlock",
                subtitle = "Open the vault with device biometrics.",
                checked = state.biometricEnabled,
                onCheckedChange = { vm.setBiometricEnabled(it) }
            )
            SwitchRow(
                title = "Auto-relock vault",
                subtitle = "Lock protected notes when you leave the app.",
                checked = state.user?.autoRelock == true,
                onCheckedChange = { vm.setAutoRelock(it) }
            )
        }

        SettingsCard(Icons.Rounded.Dns, "Server & sync", "Signed in to ${state.serverLabel}", Modifier.nfSubtleReveal(3)) {
            ServerModeDropdown(
                mode = draftMode,
                onSelect = { mode ->
                    vm.clearServerCheck()
                    if (mode == ServerMode.CLOUD && state.serverMode != ServerMode.CLOUD) {
                        pendingSwitch = ServerMode.CLOUD to ""
                    } else {
                        draftMode = mode
                    }
                }
            )
            AnimatedVisibility(
                visible = draftMode == ServerMode.CUSTOM,
                enter = expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut()
            ) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it },
                        placeholder = { Text(ServerConfig.PLACEHOLDER) },
                        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                        singleLine = true,
                        shape = NfFieldShape,
                        colors = nfOutlinedFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ServerCheckStatus(
                            isChecking = state.isCheckingServer,
                            result = state.serverCheck,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        NfSecondaryButton(
                            text = "Connect",
                            icon = Icons.Rounded.Link,
                            height = 40.dp,
                            onClick = {
                                val url = draftUrl
                                vm.checkServer(ServerMode.CUSTOM, url) { ok ->
                                    if (ok && !vm.isCurrentServer(ServerMode.CUSTOM, url)) pendingSwitch = ServerMode.CUSTOM to url
                                }
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                NfChip(
                    text = if (state.isOffline) "Offline" else "Connected",
                    icon = if (state.isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                    tint = if (state.isOffline) Color(0xFFF59E0B) else NoteFlowColors.SuccessGreen
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.pendingOpsCount > 0) "${state.pendingOpsCount} change(s) waiting to sync" else "All notes synced",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))
            NfPrimaryButton(
                text = if (state.isSyncing) "Syncing…" else "Sync now",
                icon = Icons.Rounded.Sync,
                loading = state.isSyncing,
                onClick = { vm.syncNow() },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Text(
            "NoteFlow v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally).nfSubtleReveal(4)
        )
    }

    pendingSwitch?.let { (mode, url) ->
        val target = ServerConfig.displayName(mode, ServerConfig.normalize(url))
        NfAlertDialog(
            onDismissRequest = { pendingSwitch = null },
            icon = Icons.Rounded.SwapHoriz,
            title = "Switch to $target?",
            text = buildString {
                append("You'll be signed out of ${state.serverLabel} and can sign in to $target.")
                if (state.pendingOpsCount > 0) append(" ${state.pendingOpsCount} unsynced change(s) on this device will be discarded.")
            },
            confirmLabel = "Switch & sign out",
            onConfirm = { vm.switchServer(mode, url) }
        )
    }

    if (showSignOutConfirm) {
        NfConfirmDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = "Sign out?",
            message = "Are you sure you want to sign out of NoteFlow?",
            confirmLabel = "Sign out",
            onConfirm = { vm.logout() }
        )
    }

    if (showRemovePinConfirm) {
        NfConfirmDialog(
            onDismissRequest = { showRemovePinConfirm = false },
            title = "Remove Vault PIN?",
            message = "Locked notes will require setting a new PIN before locking again.",
            confirmLabel = "Remove PIN",
            onConfirm = { vm.removePinCode() }
        )
    }
}

@Composable
fun PinDialog(
    isSetup: Boolean,
    expectedLength: Int,
    onSubmit: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var targetLen by remember { mutableIntStateOf(if (expectedLength == 6) 6 else 4) }
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var shakeKey by remember { mutableIntStateOf(0) }
    val activeLen = if (isSetup) targetLen else if (expectedLength == 6) 6 else 4

    val shake by animateFloatAsState(
        targetValue = if (shakeKey % 2 == 0) 0f else 0.001f,
        animationSpec = keyframes {
            durationMillis = 360
            0f at 0
            -10f at 60
            9f at 130
            -6f at 200
            3f at 270
            0f at 360
        },
        label = "pinShake"
    )

    fun fail(message: String) {
        error = message
        pin = ""
        shakeKey++
    }

    fun press(key: String, done: () -> Unit) {
        if (key == "DEL") {
            if (pin.isNotEmpty()) pin = pin.dropLast(1)
            return
        }
        if (pin.length >= activeLen) return
        val next = pin + key
        pin = next
        error = null
        if (next.length != activeLen) return
        when {
            isSetup && firstPin == null -> {
                firstPin = next
                pin = ""
            }
            isSetup && firstPin != next -> {
                firstPin = null
                fail("PINs do not match")
            }
            onSubmit(next) -> done()
            else -> fail("Incorrect PIN")
        }
    }

    NfDialog(onDismissRequest = onDismiss) { dismiss ->
        Surface(
            shape = RoundedCornerShape(NfRadius.sheet),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NfTile(icon = if (isSetup) Icons.Rounded.Shield else Icons.Rounded.Lock, tint = NoteFlowColors.VaultViolet, size = 48.dp)
                Text(
                    when {
                        !isSetup -> "Unlock vault"
                        firstPin == null -> "Create vault PIN"
                        else -> "Confirm vault PIN"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface
                )
                Text(
                    if (isSetup && firstPin == null) "Protect private notes with a PIN synced across devices." else "Enter your $activeLen-digit PIN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (isSetup && firstPin == null) {
                    NfChoiceChips(
                        options = listOf(4 to "4-digit", 6 to "6-digit"),
                        selected = targetLen,
                        onSelect = {
                            targetLen = it
                            pin = ""
                        },
                        modifier = Modifier.width(220.dp)
                    )
                }
                Row(
                    modifier = Modifier.padding(vertical = 6.dp).graphicsLayer { translationX = if (shakeKey == 0) 0f else shake * density },
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    repeat(activeLen) { idx ->
                        val filled = idx < pin.length
                        val dotScale by animateFloatAsState(if (filled) 1.15f else 1f, spring(dampingRatio = 0.45f, stiffness = 700f), label = "pinDot")
                        Box(
                            Modifier
                                .size(14.dp)
                                .graphicsLayer {
                                    scaleX = dotScale
                                    scaleY = dotScale
                                }
                                .clip(CircleShape)
                                .background(if (filled) scheme.primary else scheme.surfaceVariant)
                                .border(1.5.dp, if (filled) scheme.primary else nfBorderStrong(), CircleShape)
                        )
                    }
                }
                Text(error.orEmpty(), color = scheme.error, style = MaterialTheme.typography.labelMedium, modifier = Modifier.height(18.dp))

                val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "DEL"))
                rows.forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { key ->
                            if (key.isEmpty()) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                val keyInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    onClick = { press(key, dismiss) },
                                    shape = RoundedCornerShape(NfRadius.button),
                                    color = scheme.surfaceVariant,
                                    border = BorderStroke(1.dp, scheme.outline),
                                    interactionSource = keyInteraction,
                                    modifier = Modifier.weight(1f).height(52.dp).nfPressFeedback(keyInteraction, pressedScale = 0.96f)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (key == "DEL") {
                                            Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete", tint = scheme.onSurfaceVariant)
                                        } else {
                                            Text(key, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = dismiss) { Text("Cancel") }
            }
        }
    }
}
