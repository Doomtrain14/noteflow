package com.noteflow.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.noteflow.app.data.*
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.LocalShellHaze
import com.noteflow.app.ui.components.noteflowGlass
import com.noteflow.app.ui.navigation.LocalBottomBarClearance
import com.noteflow.app.ui.theme.NoteFlowColors
import java.util.UUID

@Composable
fun NotesListScreen(
    state: NoteFlowUiState,
    vm: NoteFlowViewModel,
    darkTheme: Boolean,
    onSelectNote: (String) -> Unit
) {
    val bottomClearance = LocalBottomBarClearance.current
    val activeSection = state.sections.firstOrNull { it.id == state.activeSectionId }
    val heading = activeSection?.name ?: state.activeTag?.let { "#$it" } ?: "Notes"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(heading, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (activeSection != null || state.activeTag != null) {
                    Text(
                        "Clear filter",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { vm.clearFilter() }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.isOffline || state.pendingOpsCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFF59E0B).copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(14.dp))
                            Text(
                                if (state.pendingOpsCount > 0) "${state.pendingOpsCount}" else "Offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFF59E0B)
                            )
                        }
                    }
                }
                IconButton(onClick = { vm.cycleSortOrder() }) {
                    Icon(Icons.Rounded.SwapVert, contentDescription = "Sort notes")
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { vm.setSearchQuery(it) },
            singleLine = true,
            placeholder = { Text("Search notes, checklists, tags…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { vm.setSearchQuery("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickFilter.entries.forEach { filter ->
                val active = state.quickFilter == filter
                Surface(
                    onClick = { vm.setQuickFilter(filter) },
                    shape = CircleShape,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (filter == QuickFilter.TRASH && state.trashedNotes.isNotEmpty()) "Trash (${state.trashedNotes.size})" else filter.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        val items = state.filteredNotes
        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(bottom = bottomClearance),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Rounded.StickyNote2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        if (state.quickFilter == QuickFilter.TRASH) "Trash is empty" else "No notes yet",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (state.quickFilter != QuickFilter.TRASH) {
                        Button(onClick = { vm.createNote() }, shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Note")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomClearance + 76.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.id }) { note ->
                    NoteCardItem(
                        note = note,
                        section = state.sections.firstOrNull { it.id == note.sectionId },
                        selected = note.id == state.activeNoteId,
                        darkTheme = darkTheme,
                        vaultUnlocked = state.pinUnlocked,
                        isTrash = state.quickFilter == QuickFilter.TRASH,
                        resolveUrl = vm.api::resolveFileUrl,
                        onSelect = { if (state.quickFilter != QuickFilter.TRASH) onSelectNote(note.id) },
                        onRestore = { vm.restoreNote(note.id) },
                        onPermanentDelete = { vm.permanentlyDeleteNote(note.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun NoteCardItem(
    note: Note,
    section: Section?,
    selected: Boolean,
    darkTheme: Boolean,
    vaultUnlocked: Boolean,
    isTrash: Boolean = false,
    resolveUrl: (String?) -> String,
    onSelect: () -> Unit,
    onRestore: () -> Unit = {},
    onPermanentDelete: () -> Unit = {}
) {
    val lockedHidden = note.isLocked && !vaultUnlocked
    val (bg, border) = NoteFlowColors.noteTint(note.color, darkTheme)
    val (done, total) = if (lockedHidden) 0 to 0 else note.checklistProgress()
    val firstPhoto = if (lockedHidden) null else note.firstPhotoUrl()
    val excerpt = if (lockedHidden) "" else note.plainTextSummary()

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else border,
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (note.isPinned) {
                            Icon(Icons.Rounded.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                        }
                        if (note.isLocked) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(15.dp))
                        }
                        Text(
                            note.title.ifBlank { "Untitled Note" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (section != null) {
                        Text(section.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!firstPhoto.isNullOrBlank()) {
                    AsyncImage(
                        model = resolveUrl(firstPhoto),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
                    )
                }
            }

            if (lockedHidden) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(14.dp))
                    Text("Locked note — enter PIN to view", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (excerpt.isNotBlank()) {
                Text(
                    excerpt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!lockedHidden && (total > 0 || note.tags.isNotEmpty())) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (total > 0) {
                        Surface(
                            shape = CircleShape,
                            color = (if (done == total) NoteFlowColors.SuccessGreen else MaterialTheme.colorScheme.primary).copy(alpha = 0.14f)
                        ) {
                            Text(
                                "$done/$total done",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (done == total) NoteFlowColors.SuccessGreen else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    note.tags.take(4).forEach { tag ->
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text(
                                "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            if (isTrash) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRestore, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                        Text("Restore")
                    }
                    Button(
                        onClick = onPermanentDelete,
                        colors = ButtonDefaults.buttonColors(containerColor = NoteFlowColors.DangerRed),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Delete")
                    }
                }
            }
        }
    }
}

@Composable
fun NoteEditorScreen(
    note: Note,
    state: NoteFlowUiState,
    vm: NoteFlowViewModel,
    darkTheme: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onRequestUnlock: () -> Unit,
    onRequestPinSetup: (() -> Unit) -> Unit,
    onPickPhoto: (String) -> Unit,
    onPickFile: (String) -> Unit
) {
    if (note.isLocked && !state.pinUnlocked) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(), contentAlignment = Alignment.Center) {
            if (showBackButton) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(48.dp))
                Text(note.title.ifBlank { "Locked Note" }, style = MaterialTheme.typography.titleLarge)
                Text("Enter your Vault PIN or use biometrics to view.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onRequestUnlock, shape = RoundedCornerShape(12.dp)) {
                    Text("Unlock Note")
                }
            }
        }
        return
    }

    var title by remember(note.id) { mutableStateOf(note.title) }
    var blocks by remember(note.id) {
        mutableStateOf(note.blocks.ifEmpty { listOf(NoteBlock(id = UUID.randomUUID().toString(), type = "text", content = "")) })
    }
    var tagInput by remember(note.id) { mutableStateOf("") }
    var showColorRow by remember(note.id) { mutableStateOf(false) }
    var showFolderMenu by remember(note.id) { mutableStateOf(false) }

    // Keep photo/file blocks added asynchronously in sync
    LaunchedEffect(note.blocks.size) {
        if (note.blocks.size > blocks.size) blocks = note.blocks
    }

    val (tintBg, _) = NoteFlowColors.noteTint(note.color, darkTheme)
    val bgColor = if (note.color == "default") MaterialTheme.colorScheme.background else tintBg
    val primary = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onBackground

    fun commit(nextTitle: String = title, nextBlocks: List<NoteBlock> = blocks, debounce: Boolean = true) {
        title = nextTitle
        blocks = nextBlocks
        vm.updateNote(note.copy(title = nextTitle, blocks = nextBlocks), debounce = debounce)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (darkTheme) NoteFlowColors.ChromeDark else NoteFlowColors.SurfaceLight)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showBackButton) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(
                            text = when {
                                state.isSyncing -> "Saving…"
                                state.isOffline -> "Offline"
                                else -> "Saved"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                Row {
                    IconButton(onClick = { vm.updateNote(note.copy(isPinned = !note.isPinned), debounce = false) }) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = "Pin",
                            tint = if (note.isPinned) primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = {
                        if (!note.isLocked && !state.hasPinCode) {
                            onRequestPinSetup { vm.updateNote(note.copy(isLocked = true), debounce = false) }
                        } else {
                            vm.updateNote(note.copy(isLocked = !note.isLocked), debounce = false)
                        }
                    }) {
                        Icon(
                            if (note.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = "Lock",
                            tint = if (note.isLocked) NoteFlowColors.VaultViolet else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showColorRow = !showColorRow }) {
                        Icon(Icons.Rounded.Palette, contentDescription = "Tint")
                    }
                    IconButton(onClick = {
                        vm.trashNote(note.id)
                        if (showBackButton) onBack()
                    }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Trash", tint = NoteFlowColors.DangerRed)
                    }
                }
            }

            if (showColorRow) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NoteFlowColors.noteColorSwatches.forEach { (key, swatch) ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(2.dp, if (note.color == key) ink else Color.Transparent, CircleShape)
                                .clickable {
                                    vm.updateNote(note.copy(color = key), debounce = false)
                                    showColorRow = false
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (note.color == key) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Scrollable Editor Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .padding(bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BasicTextField(
                    value = title,
                    onValueChange = { commit(nextTitle = it) },
                    textStyle = MaterialTheme.typography.headlineSmall.copy(color = ink, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(primary),
                    decorationBox = { inner ->
                        if (title.isEmpty()) Text("Note title…", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        inner()
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // Folder & Tag strip
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        val currentSec = state.sections.firstOrNull { it.id == note.sectionId }
                        Surface(
                            onClick = { showFolderMenu = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = primary, modifier = Modifier.size(15.dp))
                                Text(currentSec?.name ?: "Unfiled", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        DropdownMenu(expanded = showFolderMenu, onDismissRequest = { showFolderMenu = false }) {
                            DropdownMenuItem(text = { Text("Unfiled") }, onClick = {
                                vm.updateNote(note.copy(sectionId = null), debounce = false)
                                showFolderMenu = false
                            })
                            state.sections.forEach { sec ->
                                DropdownMenuItem(text = { Text(sec.name) }, onClick = {
                                    vm.updateNote(note.copy(sectionId = sec.id), debounce = false)
                                    showFolderMenu = false
                                })
                            }
                        }
                    }

                    note.tags.forEach { tag ->
                        Surface(
                            onClick = { vm.updateNote(note.copy(tags = note.tags - tag), debounce = false) },
                            shape = CircleShape,
                            color = primary.copy(alpha = 0.14f)
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("#$tag", style = MaterialTheme.typography.labelMedium, color = primary)
                                Icon(Icons.Rounded.Close, contentDescription = "Remove tag", tint = primary, modifier = Modifier.size(13.dp))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = tagInput,
                            onValueChange = { tagInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium.copy(color = ink),
                            cursorBrush = SolidColor(primary),
                            decorationBox = { inner ->
                                if (tagInput.isEmpty()) Text("+ tag", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                inner()
                            },
                            modifier = Modifier.widthIn(min = 52.dp, max = 110.dp)
                        )
                        if (tagInput.isNotBlank()) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = "Add tag",
                                tint = primary,
                                modifier = Modifier.size(16.dp).clickable {
                                    val clean = tagInput.trim().removePrefix("#")
                                    if (clean.isNotEmpty() && clean !in note.tags) {
                                        vm.updateNote(note.copy(tags = note.tags + clean), debounce = false)
                                    }
                                    tagInput = ""
                                }
                            )
                        }
                    }
                }

                // Ordered Blocks
                blocks.forEach { block ->
                    when (block.type) {
                        "text" -> {
                            BasicTextField(
                                value = block.content.orEmpty(),
                                onValueChange = { txt ->
                                    commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(content = txt) else it })
                                },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink),
                                cursorBrush = SolidColor(primary),
                                decorationBox = { inner ->
                                    if (block.content.isNullOrEmpty()) {
                                        Text("Start writing Markdown or thoughts…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                    }
                                    inner()
                                },
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 72.dp)
                            )
                        }
                        "checklist" -> {
                            val listItems = block.items.orEmpty()
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Checklist · ${listItems.count { it.checked }}/${listItems.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(18.dp).clickable {
                                            commit(nextBlocks = blocks.filterNot { it.id == block.id }, debounce = false)
                                        })
                                    }
                                    listItems.forEach { item ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Checkbox(
                                                checked = item.checked,
                                                onCheckedChange = { checked ->
                                                    val updatedItems = listItems.map { if (it.id == item.id) it.copy(checked = checked) else it }
                                                    commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(items = updatedItems) else it }, debounce = false)
                                                }
                                            )
                                            BasicTextField(
                                                value = item.text,
                                                onValueChange = { txt ->
                                                    val updatedItems = listItems.map { if (it.id == item.id) it.copy(text = txt) else it }
                                                    commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(items = updatedItems) else it })
                                                },
                                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                                    color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else ink,
                                                    textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
                                                ),
                                                cursorBrush = SolidColor(primary),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    TextButton(onClick = {
                                        val nextItems = listItems + ChecklistItem(UUID.randomUUID().toString(), "", false)
                                        commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(items = nextItems) else it }, debounce = false)
                                    }) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Add item")
                                    }
                                }
                            }
                        }
                        "bullet" -> {
                            val listItems = block.bulletItems.orEmpty()
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Bullet List", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(18.dp).clickable {
                                            commit(nextBlocks = blocks.filterNot { it.id == block.id }, debounce = false)
                                        })
                                    }
                                    listItems.forEach { item ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(Modifier.size(6.dp).clip(CircleShape).background(primary))
                                            BasicTextField(
                                                value = item.text,
                                                onValueChange = { txt ->
                                                    val nextItems = listItems.map { if (it.id == item.id) it.copy(text = txt) else it }
                                                    commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(bulletItems = nextItems) else it })
                                                },
                                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink),
                                                cursorBrush = SolidColor(primary),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    TextButton(onClick = {
                                        val nextItems = listItems + BulletItem(UUID.randomUUID().toString(), "")
                                        commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(bulletItems = nextItems) else it }, debounce = false)
                                    }) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Add bullet")
                                    }
                                }
                            }
                        }
                        "code" -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(block.language ?: "code", style = MaterialTheme.typography.labelMedium, color = primary)
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(18.dp).clickable {
                                            commit(nextBlocks = blocks.filterNot { it.id == block.id }, debounce = false)
                                        })
                                    }
                                    BasicTextField(
                                        value = block.code.orEmpty(),
                                        onValueChange = { codeTxt ->
                                            commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(code = codeTxt) else it })
                                        },
                                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, color = ink),
                                        cursorBrush = SolidColor(primary),
                                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp)
                                    )
                                }
                            }
                        }
                        "photo" -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                            ) {
                                Column {
                                    Box {
                                        AsyncImage(
                                            model = vm.api.resolveFileUrl(block.url),
                                            contentDescription = block.caption,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)
                                        )
                                        IconButton(
                                            onClick = { commit(nextBlocks = blocks.filterNot { it.id == block.id }, debounce = false) },
                                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove photo", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    BasicTextField(
                                        value = block.caption.orEmpty(),
                                        onValueChange = { cap ->
                                            commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(caption = cap) else it })
                                        },
                                        textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                                        decorationBox = { inner ->
                                            if (block.caption.isNullOrEmpty()) Text("Add caption…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                            inner()
                                        },
                                        modifier = Modifier.fillMaxWidth().padding(10.dp)
                                    )
                                }
                            }
                        }
                        "file" -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Description, contentDescription = null, tint = primary)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(block.filename ?: "Attachment", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${((block.size ?: 0L) / 1024L).coerceAtLeast(1)} KB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { commit(nextBlocks = blocks.filterNot { it.id == block.id }, debounce = false) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Glass Quick-Format & Block Insertion Toolbar (identical to Web & iOS)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .noteflowGlass(LocalShellHaze.current, CircleShape, darkTheme)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                val target = blocks.lastOrNull { it.type == "text" }
                if (target != null) {
                    val updated = (target.content.orEmpty()) + "\n## "
                    commit(nextBlocks = blocks.map { if (it.id == target.id) it.copy(content = updated) else it }, debounce = false)
                }
            }) { Icon(Icons.Rounded.Title, contentDescription = "Heading") }

            IconButton(onClick = {
                val target = blocks.lastOrNull { it.type == "text" }
                if (target != null) {
                    val updated = (target.content.orEmpty()) + "**bold**"
                    commit(nextBlocks = blocks.map { if (it.id == target.id) it.copy(content = updated) else it }, debounce = false)
                }
            }) { Icon(Icons.Rounded.FormatBold, contentDescription = "Bold") }

            IconButton(onClick = {
                commit(
                    nextBlocks = blocks + NoteBlock(
                        id = UUID.randomUUID().toString(),
                        type = "checklist",
                        items = listOf(ChecklistItem(UUID.randomUUID().toString(), "", false))
                    ),
                    debounce = false
                )
            }) { Icon(Icons.Rounded.CheckBox, contentDescription = "Add Checklist", tint = primary) }

            IconButton(onClick = {
                commit(
                    nextBlocks = blocks + NoteBlock(
                        id = UUID.randomUUID().toString(),
                        type = "bullet",
                        bulletItems = listOf(BulletItem(UUID.randomUUID().toString(), ""))
                    ),
                    debounce = false
                )
            }) { Icon(Icons.Rounded.FormatListBulleted, contentDescription = "Add Bullets", tint = primary) }

            IconButton(onClick = {
                commit(
                    nextBlocks = blocks + NoteBlock(
                        id = UUID.randomUUID().toString(),
                        type = "code",
                        code = "",
                        language = "kotlin"
                    ),
                    debounce = false
                )
            }) { Icon(Icons.Rounded.Code, contentDescription = "Add Code", tint = primary) }

            IconButton(onClick = { onPickPhoto(note.id) }) {
                Icon(Icons.Rounded.Image, contentDescription = "Add Photo", tint = primary)
            }

            IconButton(onClick = { onPickFile(note.id) }) {
                Icon(Icons.Rounded.AttachFile, contentDescription = "Add File", tint = primary)
            }
        }
    }
}
