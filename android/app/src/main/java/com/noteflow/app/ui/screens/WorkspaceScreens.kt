package com.noteflow.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.noteflow.app.BuildConfig
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.navigation.LocalBottomBarClearance
import com.noteflow.app.ui.theme.NOTEFLOW_ACCENT_PRESETS
import com.noteflow.app.ui.theme.NoteFlowColors
import com.noteflow.app.ui.theme.ThemeMode

@Composable
fun FoldersScreen(state: NoteFlowUiState, vm: NoteFlowViewModel) {
    val bottomClearance = LocalBottomBarClearance.current
    var newName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Folders", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                singleLine = true,
                placeholder = { Text("New folder name…") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    vm.createSection(newName)
                    newName = ""
                },
                enabled = newName.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(52.dp)
            ) {
                Text("Add")
            }
        }

        Spacer(Modifier.height(14.dp))
        LazyColumn(
            contentPadding = PaddingValues(bottom = bottomClearance + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Surface(
                    onClick = { vm.openFolder(null) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Inbox, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("All Notes", style = MaterialTheme.typography.titleMedium)
                            Text("${state.activeNotes.size} total notes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            items(state.sections, key = { it.id }) { sec ->
                val count = state.activeNotes.count { it.sectionId == sec.id }
                Surface(
                    onClick = { vm.openFolder(sec.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sec.name, style = MaterialTheme.typography.titleMedium)
                            Text("$count ${if (count == 1) "note" else "notes"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.deleteSection(sec.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete folder", tint = NoteFlowColors.DangerRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TagsScreen(state: NoteFlowUiState, vm: NoteFlowViewModel) {
    val bottomClearance = LocalBottomBarClearance.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Tags", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        val tags = state.allTags
        if (tags.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                Text("Add #tags inside any note to group ideas here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = bottomClearance + 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(tags, key = { it.first }) { (tag, count) ->
                    Surface(
                        onClick = { vm.openTag(tag) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Tag, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("#$tag", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                                Text("$count", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Locked Vault", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))

        if (!state.hasPinCode) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(44.dp))
                    Text("Set up your Vault PIN", style = MaterialTheme.typography.titleLarge)
                    Text("Protect sensitive notes with a 4 or 6-digit PIN synced across iOS, Android, and Web.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = onRequestPinSetup, shape = RoundedCornerShape(12.dp)) {
                        Text("Create Vault PIN")
                    }
                }
            }
        } else if (!state.pinUnlocked) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(44.dp))
                    Text("Vault is Locked", style = MaterialTheme.typography.titleLarge)
                    Text("${state.lockedNotes.size} protected notes hidden.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onRequestUnlock, shape = RoundedCornerShape(12.dp)) {
                            Text("Unlock with PIN")
                        }
                        if (state.biometricEnabled) {
                            OutlinedButton(onClick = onRequestBiometric, shape = RoundedCornerShape(12.dp)) {
                                Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Biometric")
                            }
                        }
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Vault unlocked · ${state.lockedNotes.size} notes", style = MaterialTheme.typography.labelLarge, color = NoteFlowColors.SuccessGreen)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.lockVault() }, shape = RoundedCornerShape(10.dp)) { Text("Lock") }
                    Button(onClick = { vm.createNote(locked = true) }, shape = RoundedCornerShape(10.dp)) { Text("New") }
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                contentPadding = PaddingValues(bottom = bottomClearance + 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.lockedNotes, key = { it.id }) { note ->
                    NoteCardItem(
                        note = note,
                        section = state.sections.firstOrNull { it.id == note.sectionId },
                        selected = note.id == state.activeNoteId,
                        darkTheme = darkTheme,
                        vaultUnlocked = true,
                        resolveUrl = vm.api::resolveFileUrl,
                        onSelect = { onSelectNote(note.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    state: NoteFlowUiState,
    vm: NoteFlowViewModel,
    onRequestPinSetup: () -> Unit
) {
    val bottomClearance = LocalBottomBarClearance.current
    var serverDraft by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = bottomClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        // Account Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        (state.user?.username ?: "U").take(2).uppercase(),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(state.user?.username.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    Text(state.user?.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { vm.logout() }) {
                    Text("Sign Out", color = NoteFlowColors.DangerRed)
                }
            }
        }

        // Appearance: Sanka Theme + 9 Accent Presets
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEach { mode ->
                        val active = state.themeMode == mode
                        Surface(
                            onClick = { vm.setThemeMode(mode) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(modifier = Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    mode.name.lowercase().replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    NOTEFLOW_ACCENT_PRESETS.forEach { preset ->
                        val selected = state.accentHex.equals(preset.hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(NoteFlowColors.parseHex(preset.hex))
                                .border(2.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                .clickable { vm.setAccentHex(preset.hex) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) Icon(Icons.Rounded.Check, contentDescription = preset.name, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Security & Vault PIN
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Note Lock & Biometrics", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRequestPinSetup, shape = RoundedCornerShape(10.dp)) {
                        Text(if (state.hasPinCode) "Change PIN" else "Set Vault PIN")
                    }
                    if (state.hasPinCode) {
                        TextButton(onClick = { vm.removePinCode() }) {
                            Text("Remove PIN", color = NoteFlowColors.DangerRed)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Unlock vault with Fingerprint / Face", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = state.biometricEnabled, onCheckedChange = { vm.setBiometricEnabled(it) })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Auto-relock when leaving app", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = state.user?.autoRelock == true, onCheckedChange = { vm.setAutoRelock(it) })
                }
            }
        }

        // Server & Offline Sync
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Server & Offline Sync", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = serverDraft,
                        onValueChange = { serverDraft = it },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { vm.updateServerUrl(serverDraft) }, shape = RoundedCornerShape(12.dp)) {
                        Text("Save")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (state.pendingOpsCount > 0) "${state.pendingOpsCount} offline change(s) pending" else "All notes synced",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { vm.syncNow() }, shape = RoundedCornerShape(10.dp)) {
                        Text("Sync Now")
                    }
                }
            }
        }

        Text(
            "NoteFlow v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    var targetLen by remember { mutableIntStateOf(if (expectedLength == 6) 6 else 4) }
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val activeLen = if (isSetup) targetLen else if (expectedLength == 6) 6 else 4

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                Text(
                    when {
                        !isSetup -> "Unlock Vault"
                        firstPin == null -> "Create Vault PIN"
                        else -> "Confirm Vault PIN"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                if (isSetup && firstPin == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(4, 6).forEach { len ->
                            FilterChip(
                                selected = targetLen == len,
                                onClick = { targetLen = len; pin = "" },
                                label = { Text("$len-digit") }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(activeLen) { idx ->
                        val filled = idx < pin.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                }
                if (error != null) Text(error!!, color = NoteFlowColors.DangerRed, style = MaterialTheme.typography.bodySmall)

                val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "DEL"))
                rows.forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { key ->
                            if (key.isEmpty()) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                Surface(
                                    onClick = {
                                        if (key == "DEL") {
                                            if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                        } else if (pin.length < activeLen) {
                                            val next = pin + key
                                            pin = next
                                            error = null
                                            if (next.length == activeLen) {
                                                if (isSetup && firstPin == null) {
                                                    firstPin = next
                                                    pin = ""
                                                } else if (isSetup && firstPin != next) {
                                                    error = "PINs do not match"
                                                    firstPin = null
                                                    pin = ""
                                                } else {
                                                    if (onSubmit(next)) onDismiss()
                                                    else {
                                                        error = "Incorrect PIN"
                                                        pin = ""
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.weight(1f).height(52.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (key == "DEL") Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete")
                                        else Text(key, style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    }
}
