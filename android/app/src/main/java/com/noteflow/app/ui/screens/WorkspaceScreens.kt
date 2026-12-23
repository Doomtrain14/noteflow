package com.noteflow.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.noteflow.app.BuildConfig
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.*
import com.noteflow.app.ui.navigation.LocalBottomBarClearance
import com.noteflow.app.ui.theme.NOTEFLOW_ACCENT_PRESETS
import com.noteflow.app.ui.theme.NoteFlowColors
import com.noteflow.app.ui.theme.ThemeMode

@Composable
fun FoldersScreen(state: NoteFlowUiState, vm: NoteFlowViewModel) {
    val bottomClearance = LocalBottomBarClearance.current
    var newName by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        ScreenHeader(title = "Folders", subtitle = "${state.sections.size} folders")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NfTextField(value = newName, onValueChange = { newName = it }, placeholder = "New folder name…", modifier = Modifier.weight(1f), height = 44.dp)
            NfButton(
                text = "Add",
                icon = Icons.Rounded.CreateNewFolder,
                enabled = newName.isNotBlank(),
                onClick = {
                    vm.createSection(newName)
                    newName = ""
                }
            )
        }
        Spacer(Modifier.height(14.dp))
        LazyColumn(
            contentPadding = PaddingValues(bottom = bottomClearance + 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "all") {
                ListRow(
                    icon = Icons.Rounded.Inbox,
                    title = "All notes",
                    subtitle = "${state.activeNotes.count { it.sectionId == null }} unfiled · ${state.activeNotes.size} total",
                    onClick = { vm.openFolder(null) }
                )
            }
            items(state.sections, key = { it.id }) { sec ->
                val count = state.activeNotes.count { it.sectionId == sec.id }
                ListRow(
                    icon = Icons.Rounded.Folder,
                    title = sec.name,
                    subtitle = "$count ${if (count == 1) "note" else "notes"}",
                    onClick = { vm.openFolder(sec.id) },
                    modifier = Modifier.animateItem(),
                    trailing = {
                        NfIconButton(icon = Icons.Rounded.DeleteOutline, contentDescription = "Delete folder", tint = NoteFlowColors.DangerRed, onClick = { vm.deleteSection(sec.id) })
                    }
                )
            }
        }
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
    NfCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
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

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        ScreenHeader(title = "Tags", subtitle = "${tags.size} tags")
        Spacer(Modifier.height(14.dp))
        if (tags.isEmpty()) {
            NfEmptyState(icon = Icons.Rounded.Tag, title = "No tags yet", body = "Add tags inside any note to group ideas across folders.")
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = bottomClearance + 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tags, key = { it.first }) { (tag, count) ->
                    NfCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .drawBehind { drawRect(primary.copy(alpha = 0.06f), size = Size(size.width * (count.toFloat() / max).coerceAtLeast(0.08f), size.height)) },
                        onClick = { vm.openTag(tag) }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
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

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        ScreenHeader(title = "Locked Vault", subtitle = "${state.lockedNotes.size} protected")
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

            !state.pinUnlocked -> NfCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(26.dp),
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
                        NfButton(text = "Unlock with PIN", onClick = onRequestUnlock, height = 40.dp)
                        if (state.biometricEnabled) {
                            NfButton(text = "Biometric", icon = Icons.Rounded.Fingerprint, style = NfButtonStyle.Secondary, onClick = onRequestBiometric, height = 40.dp)
                        }
                    }
                }
            }

            else -> {
                NfCard(modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = NoteFlowColors.SuccessGreen, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Vault unlocked · ${state.lockedNotes.size} notes",
                            style = MaterialTheme.typography.labelLarge,
                            color = NoteFlowColors.SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                        NfButton(text = "Lock", icon = Icons.Rounded.Lock, style = NfButtonStyle.Secondary, onClick = { vm.lockVault() }, height = 34.dp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(contentPadding = PaddingValues(bottom = bottomClearance + 76.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.lockedNotes, key = { it.id }) { note ->
                        NoteCardItem(
                            note = note,
                            section = state.sections.firstOrNull { it.id == note.sectionId },
                            selected = note.id == state.activeNoteId,
                            darkTheme = darkTheme,
                            vaultUnlocked = true,
                            resolveUrl = vm.api::resolveFileUrl,
                            onSelect = { onSelectNote(note.id) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(icon: ImageVector, title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    NfCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NfTile(icon = icon, size = 32.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            content()
        }
    }
}

@Composable
fun SettingsScreen(state: NoteFlowUiState, vm: NoteFlowViewModel, onRequestPinSetup: () -> Unit) {
    val bottomClearance = LocalBottomBarClearance.current
    val scheme = MaterialTheme.colorScheme
    var serverDraft by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = bottomClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Spacer(Modifier.height(2.dp))
        ScreenHeader(title = "Settings", subtitle = null)

        NfCard(modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(NfRadius.lg)).background(scheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text((state.user?.username ?: "U").take(2).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.user?.username.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    Text(state.user?.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                NfButton(text = "Sign out", icon = Icons.AutoMirrored.Rounded.Logout, style = NfButtonStyle.Danger, onClick = { vm.logout() }, height = 36.dp)
            }
        }

        SettingsSection(Icons.Rounded.Palette, "Appearance", "Gallery Daylight and One Dark Pro with 9 accents.") {
            NfSegmented(
                options = listOf(ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark", ThemeMode.SYSTEM to "System"),
                selected = state.themeMode,
                onSelect = { vm.setThemeMode(it) }
            )
            Text("Accent color", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NOTEFLOW_ACCENT_PRESETS.forEach { preset ->
                    val selected = state.accentHex.equals(preset.hex, ignoreCase = true)
                    val color = NoteFlowColors.parseHex(preset.hex)
                    val scale by animateFloatAsState(if (selected) 1f else 0.92f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "accentScale")
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .nfClickable(pressedScale = 0.88f) { vm.setAccentHex(preset.hex) }
                            .border(if (selected) 2.dp else 0.dp, if (selected) scheme.onSurface else Color.Transparent, RoundedCornerShape(NfRadius.md))
                            .padding(if (selected) 3.dp else 0.dp)
                            .clip(RoundedCornerShape(if (selected) 5.dp else NfRadius.md))
                            .background(color),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) Icon(Icons.Rounded.Check, contentDescription = preset.name, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        SettingsSection(
            Icons.Rounded.Lock,
            "Note lock & biometrics",
            if (state.hasPinCode) "Your vault PIN is active and synced across devices." else "No vault PIN configured yet."
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NfButton(
                    text = if (state.hasPinCode) "Change PIN" else "Set vault PIN",
                    icon = Icons.Rounded.Key,
                    style = NfButtonStyle.Secondary,
                    onClick = onRequestPinSetup,
                    height = 38.dp
                )
                if (state.hasPinCode) {
                    NfButton(text = "Remove PIN", style = NfButtonStyle.Danger, onClick = { vm.removePinCode() }, height = 38.dp)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outline))
            NfSwitchRow(title = "Fingerprint / face unlock", subtitle = "Open the vault with device biometrics.", checked = state.biometricEnabled, onCheckedChange = { vm.setBiometricEnabled(it) })
            NfSwitchRow(title = "Auto-relock vault", subtitle = "Lock protected notes when you leave the app.", checked = state.user?.autoRelock == true, onCheckedChange = { vm.setAutoRelock(it) })
        }

        SettingsSection(Icons.Rounded.Dns, "Server & offline sync") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NfChip(
                    text = if (state.isOffline) "Offline" else "Connected",
                    icon = if (state.isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                    tint = if (state.isOffline) Color(0xFFF59E0B) else NoteFlowColors.SuccessGreen
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (state.pendingOpsCount > 0) "${state.pendingOpsCount} change(s) queued" else "All notes synced",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NfTextField(value = serverDraft, onValueChange = { serverDraft = it }, placeholder = "https://notes.yourdomain.com", modifier = Modifier.weight(1f), height = 42.dp)
                NfButton(text = "Save", style = NfButtonStyle.Secondary, onClick = { vm.updateServerUrl(serverDraft) }, height = 42.dp)
            }
            NfButton(text = if (state.isSyncing) "Syncing…" else "Sync now", icon = Icons.Rounded.Sync, loading = state.isSyncing, onClick = { vm.syncNow() }, modifier = Modifier.fillMaxWidth(), height = 40.dp)
        }

        Text(
            "NoteFlow v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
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

    fun press(key: String) {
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
            onSubmit(next) -> onDismiss()
            else -> fail("Incorrect PIN")
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(NfRadius.xl))
                .background(scheme.surface)
                .border(1.dp, scheme.outline, RoundedCornerShape(NfRadius.xl))
                .padding(22.dp),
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
                NfSegmented(
                    options = listOf(4 to "4-digit", 6 to "6-digit"),
                    selected = targetLen,
                    onSelect = {
                        targetLen = it
                        pin = ""
                    },
                    modifier = Modifier.width(200.dp)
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
                            .rotate(if (filled) 45f else 0f)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (filled) scheme.primary else scheme.surfaceVariant)
                            .border(1.5.dp, if (filled) scheme.primary else nfBorderStrong(), RoundedCornerShape(3.dp))
                    )
                }
            }
            Text(error.orEmpty(), color = NoteFlowColors.DangerRed, style = MaterialTheme.typography.labelMedium, modifier = Modifier.height(18.dp))

            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "DEL"))
            rows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { key ->
                        if (key.isEmpty()) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .nfClickable(pressedScale = 0.92f) { press(key) }
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(NfRadius.md))
                                    .background(scheme.surfaceVariant)
                                    .border(1.dp, scheme.outline, RoundedCornerShape(NfRadius.md)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (key == "DEL") {
                                    Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete", tint = scheme.onSurfaceVariant)
                                } else {
                                    Text(key, style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
            NfButton(text = "Cancel", style = NfButtonStyle.Ghost, onClick = onDismiss, height = 38.dp)
        }
    }
}
