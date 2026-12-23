package com.noteflow.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.noteflow.app.data.*
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.*
import com.noteflow.app.ui.navigation.LocalBottomBarClearance
import com.noteflow.app.ui.theme.NoteFlowColors
import java.util.UUID

private val CODE_LANGUAGES = listOf("plaintext", "typescript", "javascript", "python", "swift", "kotlin", "go", "sql", "bash", "json", "html", "css")

private fun sortLabel(order: SortOrder) = when (order) {
    SortOrder.UPDATED_AT -> "Updated"
    SortOrder.CREATED_AT -> "Created"
    SortOrder.TITLE -> "Title"
}

@Composable
internal fun ScreenHeader(title: String, subtitle: String?, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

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
    val total = if (state.quickFilter == QuickFilter.TRASH) state.trashedNotes.size else state.activeNotes.size
    val items = state.filteredNotes

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(12.dp))
            ScreenHeader(
                title = heading,
                subtitle = if (activeSection != null || state.activeTag != null) null else "${items.size} of $total notes"
            ) {
                if (state.isOffline || state.pendingOpsCount > 0) {
                    NfChip(
                        text = if (state.pendingOpsCount > 0) "${state.pendingOpsCount}" else "Offline",
                        icon = Icons.Rounded.CloudOff,
                        tint = Color(0xFFF59E0B)
                    )
                }
                NfChip(text = sortLabel(state.sortOrder), icon = Icons.Rounded.SwapVert, onClick = { vm.cycleSortOrder() })
            }
            if (activeSection != null || state.activeTag != null) {
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NfChip(text = "Clear filter", icon = Icons.Rounded.Close, tint = MaterialTheme.colorScheme.primary, onClick = { vm.clearFilter() })
                }
            }

            Spacer(Modifier.height(12.dp))
            NfTextField(
                value = state.searchQuery,
                onValueChange = { vm.setSearchQuery(it) },
                placeholder = "Search notes, checklists, tags…",
                leadingIcon = Icons.Rounded.Search,
                height = 42.dp,
                modifier = Modifier.fillMaxWidth(),
                trailing = if (state.searchQuery.isNotEmpty()) {
                    { NfIconButton(icon = Icons.Rounded.Close, contentDescription = "Clear search", onClick = { vm.setSearchQuery("") }, size = 34.dp) }
                } else {
                    null
                }
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            QuickFilter.entries.forEach { filter ->
                val icon = when (filter) {
                    QuickFilter.PINNED -> Icons.Rounded.PushPin
                    QuickFilter.CHECKLISTS -> Icons.Rounded.CheckBox
                    QuickFilter.ATTACHMENTS -> Icons.Rounded.AttachFile
                    QuickFilter.TRASH -> Icons.Rounded.DeleteOutline
                    QuickFilter.ALL -> null
                }
                NfChip(
                    text = if (filter == QuickFilter.TRASH && state.trashedNotes.isNotEmpty()) "Trash ${state.trashedNotes.size}" else filter.label,
                    icon = icon,
                    selected = state.quickFilter == filter,
                    onClick = { vm.setQuickFilter(filter) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = bottomClearance)
            ) {
                NfEmptyState(
                    icon = if (state.quickFilter == QuickFilter.TRASH) Icons.Rounded.DeleteOutline else Icons.AutoMirrored.Rounded.StickyNote2,
                    title = if (state.quickFilter == QuickFilter.TRASH) "Trash is empty" else "No notes here yet",
                    body = if (state.quickFilter == QuickFilter.TRASH) "Deleted notes stay here for 30 days." else "Tap + to capture a quick thought, checklist, or markdown note.",
                    actionLabel = if (state.quickFilter == QuickFilter.TRASH) null else "New note",
                    onAction = { vm.createNote() }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomClearance + 76.dp),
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
                        onPermanentDelete = { vm.permanentlyDeleteNote(note.id) },
                        modifier = Modifier.animateItem()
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
    onPermanentDelete: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val lockedHidden = note.isLocked && !vaultUnlocked
    val (bg, border) = NoteFlowColors.noteTint(note.color, darkTheme)
    val (done, total) = if (lockedHidden) 0 to 0 else note.checklistProgress()
    val firstPhoto = if (lockedHidden) null else note.firstPhotoUrl()
    val excerpt = if (lockedHidden) "" else note.plainTextSummary()

    NfCard(
        modifier = modifier.fillMaxWidth(),
        background = bg,
        borderColor = if (selected) scheme.primary else border,
        borderWidth = if (selected) 1.5.dp else 1.dp,
        stripe = if (note.color != "default") border else null,
        onClick = onSelect
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (note.isPinned) Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = scheme.primary, modifier = Modifier.size(15.dp))
                        if (note.isLocked) Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(15.dp))
                        Text(
                            note.title.ifBlank { "Untitled Note" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val updatedLabel = relativeTime(note.updatedAt)
                    if (updatedLabel.isNotEmpty()) {
                        Text(updatedLabel, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                }
                if (!firstPhoto.isNullOrBlank()) {
                    AsyncImage(
                        model = resolveUrl(firstPhoto),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(NfRadius.sm))
                    )
                }
            }

            if (lockedHidden) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NfRadius.sm))
                        .background(scheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(14.dp))
                    Text("Locked note — enter PIN to view", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            } else if (excerpt.isNotBlank()) {
                Text(excerpt, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }

            if (!lockedHidden && (total > 0 || note.tags.isNotEmpty() || section != null)) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (total > 0) {
                        NfChip(
                            text = "$done/$total",
                            icon = Icons.Rounded.CheckBox,
                            tint = if (done == total) NoteFlowColors.SuccessGreen else scheme.primary
                        )
                    }
                    if (section != null) NfChip(text = section.name, icon = Icons.Rounded.Folder)
                    note.tags.take(3).forEach { tag -> NfChip(text = "#$tag") }
                }
            }

            if (isTrash) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NfButton(text = "Restore", onClick = onRestore, style = NfButtonStyle.Secondary, icon = Icons.Rounded.Restore, height = 36.dp, modifier = Modifier.weight(1f))
                    NfButton(text = "Delete", onClick = onPermanentDelete, style = NfButtonStyle.Danger, icon = Icons.Rounded.DeleteForever, height = 36.dp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun relativeTime(iso: String): String {
    val ts = runCatching { java.time.Instant.parse(iso.replace(" ", "T").let { if (it.endsWith("Z")) it else "${it}Z" }) }.getOrNull()
        ?: return ""
    val secs = java.time.Duration.between(ts, java.time.Instant.now()).seconds.coerceAtLeast(0)
    return when {
        secs < 45 -> "Just now"
        secs < 3600 -> "${secs / 60}m ago"
        secs < 86400 -> "${secs / 3600}h ago"
        secs < 86400 * 7 -> "${secs / 86400}d ago"
        else -> java.time.format.DateTimeFormatter.ofPattern("MMM d").withZone(java.time.ZoneId.systemDefault()).format(ts)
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
    val scheme = MaterialTheme.colorScheme

    if (note.isLocked && !state.pinUnlocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background)
                .statusBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (showBackButton) {
                NfIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    tint = scheme.onSurface,
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }
            NfEmptyState(
                icon = Icons.Rounded.Lock,
                tint = NoteFlowColors.VaultViolet,
                title = note.title.ifBlank { "Locked note" },
                body = "Enter your Vault PIN or use biometrics to view this note.",
                actionLabel = "Unlock note",
                onAction = onRequestUnlock,
                modifier = Modifier.widthIn(max = 420.dp)
            )
        }
        return
    }

    var title by remember(note.id) { mutableStateOf(note.title) }
    var blocks by remember(note.id) {
        mutableStateOf(note.blocks.ifEmpty { listOf(NoteBlock(id = UUID.randomUUID().toString(), type = "text", content = "")) })
    }
    var tagInput by remember(note.id) { mutableStateOf("") }
    var showColorRow by remember(note.id) { mutableStateOf(false) }
    var showFolderPicker by remember(note.id) { mutableStateOf(false) }
    var languagePickerFor by remember(note.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(note.blocks.size) {
        if (note.blocks.size > blocks.size) blocks = note.blocks
    }

    val (tintBg, _) = NoteFlowColors.noteTint(note.color, darkTheme)
    val bgColor = if (note.color == "default") scheme.background else tintBg
    val primary = scheme.primary
    val ink = scheme.onBackground

    fun commit(nextTitle: String = title, nextBlocks: List<NoteBlock> = blocks, debounce: Boolean = true) {
        title = nextTitle
        blocks = nextBlocks
        vm.updateNote(note.copy(title = nextTitle, blocks = nextBlocks), debounce = debounce)
    }

    fun addTag() {
        val clean = tagInput.trim().removePrefix("#")
        if (clean.isNotEmpty() && clean !in note.tags) vm.updateNote(note.copy(tags = note.tags + clean), debounce = false)
        tagInput = ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .background(bgColor)
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.background(if (darkTheme) NoteFlowColors.ChromeDark else NoteFlowColors.SurfaceLight).statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showBackButton) {
                        NfIconButton(icon = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", onClick = onBack, tint = ink)
                        Spacer(Modifier.width(4.dp))
                    }
                    NfChip(
                        text = when {
                            state.isSyncing -> "Saving…"
                            state.isOffline -> if (state.pendingOpsCount > 0) "Offline · ${state.pendingOpsCount}" else "Offline"
                            else -> "Saved"
                        },
                        icon = if (state.isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                        tint = if (state.isOffline) Color(0xFFF59E0B) else null
                    )
                    Spacer(Modifier.weight(1f))
                    NfIconButton(
                        icon = Icons.Rounded.PushPin,
                        contentDescription = "Pin",
                        active = note.isPinned,
                        onClick = { vm.updateNote(note.copy(isPinned = !note.isPinned), debounce = false) }
                    )
                    NfIconButton(
                        icon = if (note.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = "Lock",
                        active = note.isLocked,
                        activeTint = NoteFlowColors.VaultViolet,
                        onClick = {
                            if (!note.isLocked && !state.hasPinCode) {
                                onRequestPinSetup { vm.updateNote(note.copy(isLocked = true), debounce = false) }
                            } else {
                                vm.updateNote(note.copy(isLocked = !note.isLocked), debounce = false)
                            }
                        }
                    )
                    NfIconButton(icon = Icons.Rounded.Palette, contentDescription = "Tint", active = showColorRow, onClick = { showColorRow = !showColorRow })
                    NfIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "Move to trash",
                        tint = NoteFlowColors.DangerRed,
                        onClick = {
                            vm.trashNote(note.id)
                            if (showBackButton) onBack()
                        }
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outline))
            }

            AnimatedVisibility(visible = showColorRow, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(scheme.surface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tint", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    NoteFlowColors.noteColorSwatches.forEach { (key, swatch) ->
                        val active = note.color == key
                        Box(
                            modifier = Modifier
                                .nfClickable(pressedScale = 0.88f) { vm.updateNote(note.copy(color = key), debounce = false) }
                                .size(28.dp)
                                .clip(RoundedCornerShape(NfRadius.sm))
                                .background(swatch)
                                .border(2.dp, if (active) ink else Color.Transparent, RoundedCornerShape(NfRadius.sm)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .padding(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BasicTextField(
                    value = title,
                    onValueChange = { commit(nextTitle = it) },
                    textStyle = MaterialTheme.typography.headlineSmall.copy(color = ink, fontWeight = FontWeight.Bold, fontSize = 24.sp),
                    cursorBrush = SolidColor(primary),
                    decorationBox = { inner ->
                        if (title.isEmpty()) Text("Note title…", style = MaterialTheme.typography.headlineSmall, fontSize = 24.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.55f))
                        inner()
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val currentSection = state.sections.firstOrNull { it.id == note.sectionId }
                    NfChip(text = currentSection?.name ?: "Unfiled", icon = Icons.Rounded.Folder, outlined = true, onClick = { showFolderPicker = true })
                    note.tags.forEach { tag ->
                        NfChip(
                            text = "#$tag  ×",
                            tint = primary,
                            onClick = { vm.updateNote(note.copy(tags = note.tags - tag), debounce = false) }
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(NfRadius.sm))
                            .border(1.dp, nfBorderStrong(), RoundedCornerShape(NfRadius.sm))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Tag, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        BasicTextField(
                            value = tagInput,
                            onValueChange = { tagInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium.copy(color = ink),
                            cursorBrush = SolidColor(primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { addTag() }),
                            decorationBox = { inner ->
                                if (tagInput.isEmpty()) Text("Add tag", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                                inner()
                            },
                            modifier = Modifier.widthIn(min = 52.dp, max = 120.dp)
                        )
                        if (tagInput.isNotBlank()) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.Add, contentDescription = "Add tag", tint = primary, modifier = Modifier.size(16.dp).nfClickable { addTag() })
                        }
                    }
                }

                blocks.forEach { block ->
                    key(block.id) {
                        EditorBlock(
                            block = block,
                            ink = ink,
                            resolveUrl = vm.api::resolveFileUrl,
                            onChange = { updated, immediate ->
                                commit(nextBlocks = blocks.map { if (it.id == block.id) updated else it }, debounce = !immediate)
                            },
                            onRemove = {
                                val next = blocks.filterNot { it.id == block.id }
                                commit(nextBlocks = next.ifEmpty { listOf(NoteBlock(id = UUID.randomUUID().toString(), type = "text", content = "")) }, debounce = false)
                            },
                            onPickLanguage = { languagePickerFor = block.id }
                        )
                    }
                }
            }
        }

        // Floating glass block/format bar (matches web and iOS)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .noteflowGlass(LocalShellHaze.current, RoundedCornerShape(NfRadius.xl), darkTheme)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            fun appendToText(snippet: String) {
                val target = blocks.lastOrNull { it.type == "text" }
                if (target != null) {
                    commit(nextBlocks = blocks.map { if (it.id == target.id) it.copy(content = target.content.orEmpty() + snippet) else it }, debounce = false)
                } else {
                    commit(nextBlocks = blocks + NoteBlock(id = UUID.randomUUID().toString(), type = "text", content = snippet), debounce = false)
                }
            }
            NfIconButton(icon = Icons.Rounded.Title, contentDescription = "Heading", tint = ink, onClick = { appendToText("\n## ") })
            NfIconButton(icon = Icons.Rounded.FormatBold, contentDescription = "Bold", tint = ink, onClick = { appendToText("**bold**") })
            NfIconButton(icon = Icons.Rounded.FormatItalic, contentDescription = "Italic", tint = ink, onClick = { appendToText("*italic*") })
            NfIconButton(icon = Icons.Rounded.FormatQuote, contentDescription = "Quote", tint = ink, onClick = { appendToText("\n> ") })
            Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(20.dp).background(nfBorderStrong()))
            NfIconButton(icon = Icons.Rounded.CheckBox, contentDescription = "Add checklist", tint = primary, onClick = {
                commit(
                    nextBlocks = blocks + NoteBlock(id = UUID.randomUUID().toString(), type = "checklist", items = listOf(ChecklistItem(UUID.randomUUID().toString(), "", false))),
                    debounce = false
                )
            })
            NfIconButton(icon = Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "Add bullets", tint = primary, onClick = {
                commit(
                    nextBlocks = blocks + NoteBlock(id = UUID.randomUUID().toString(), type = "bullet", bulletItems = listOf(BulletItem(UUID.randomUUID().toString(), ""))),
                    debounce = false
                )
            })
            NfIconButton(icon = Icons.Rounded.Code, contentDescription = "Add code", tint = primary, onClick = {
                commit(nextBlocks = blocks + NoteBlock(id = UUID.randomUUID().toString(), type = "code", code = "", language = "kotlin"), debounce = false)
            })
            NfIconButton(icon = Icons.Rounded.Image, contentDescription = "Add photo", tint = primary, onClick = { onPickPhoto(note.id) })
            NfIconButton(icon = Icons.Rounded.AttachFile, contentDescription = "Add file", tint = primary, onClick = { onPickFile(note.id) })
        }
    }

    if (showFolderPicker) {
        NfSelectDialog(
            title = "Move to folder",
            options = listOf<Pair<String?, String>>(null to "Unfiled") + state.sections.map { it.id to it.name },
            selected = note.sectionId,
            onSelect = { vm.updateNote(note.copy(sectionId = it), debounce = false) },
            onDismiss = { showFolderPicker = false }
        )
    }

    val languageBlock = blocks.firstOrNull { it.id == languagePickerFor }
    if (languageBlock != null) {
        NfSelectDialog(
            title = "Code language",
            options = CODE_LANGUAGES.map { it to it },
            selected = languageBlock.language ?: "plaintext",
            onSelect = { lang -> commit(nextBlocks = blocks.map { if (it.id == languageBlock.id) it.copy(language = lang) else it }, debounce = false) },
            onDismiss = { languagePickerFor = null }
        )
    }
}

@Composable
private fun BlockHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onRemove: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        trailing()
        NfIconButton(icon = Icons.Rounded.Close, contentDescription = "Remove block", onClick = onRemove, size = 28.dp, iconSize = 16.dp)
    }
}

@Composable
private fun EditorBlock(
    block: NoteBlock,
    ink: Color,
    resolveUrl: (String?) -> String,
    onChange: (NoteBlock, Boolean) -> Unit,
    onRemove: () -> Unit,
    onPickLanguage: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val primary = scheme.primary
    when (block.type) {
        "text" -> BasicTextField(
            value = block.content.orEmpty(),
            onValueChange = { onChange(block.copy(content = it), false) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink, lineHeight = 24.sp),
            cursorBrush = SolidColor(primary),
            decorationBox = { inner ->
                if (block.content.isNullOrEmpty()) {
                    Text("Start writing Markdown or thoughts…", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.55f))
                }
                inner()
            },
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 72.dp)
        )

        "checklist" -> {
            val items = block.items.orEmpty()
            val done = items.count { it.checked }
            NfCard(modifier = Modifier.fillMaxWidth().animateContentSize()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BlockHeader(Icons.Rounded.CheckBox, "Checklist · $done/${items.size}", onRemove) {
                        if (done > 0) {
                            Text(
                                "Clear done",
                                style = MaterialTheme.typography.labelMedium,
                                color = primary,
                                modifier = Modifier.padding(end = 6.dp).nfClickable { onChange(block.copy(items = items.filterNot { it.checked }), true) }
                            )
                        }
                    }
                    NfProgressBar(fraction = if (items.isEmpty()) 0f else done.toFloat() / items.size)
                    items.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            NfCheckbox(
                                checked = item.checked,
                                onCheckedChange = { checked ->
                                    onChange(block.copy(items = items.map { if (it.id == item.id) it.copy(checked = checked) else it }), true)
                                }
                            )
                            BasicTextField(
                                value = item.text,
                                onValueChange = { txt -> onChange(block.copy(items = items.map { if (it.id == item.id) it.copy(text = txt) else it }), false) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = if (item.checked) scheme.onSurfaceVariant else ink,
                                    textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                cursorBrush = SolidColor(primary),
                                decorationBox = { inner ->
                                    if (item.text.isEmpty()) Text("To-do item…", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.55f))
                                    inner()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    NfChip(
                        text = "Add item",
                        icon = Icons.Rounded.Add,
                        tint = primary,
                        onClick = { onChange(block.copy(items = items + ChecklistItem(UUID.randomUUID().toString(), "", false)), true) }
                    )
                }
            }
        }

        "bullet" -> {
            val items = block.bulletItems.orEmpty()
            NfCard(modifier = Modifier.fillMaxWidth().animateContentSize()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BlockHeader(Icons.AutoMirrored.Rounded.FormatListBulleted, "Bullet list", onRemove)
                    items.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(6.dp).clip(RoundedCornerShape(2.dp)).background(primary))
                            BasicTextField(
                                value = item.text,
                                onValueChange = { txt -> onChange(block.copy(bulletItems = items.map { if (it.id == item.id) it.copy(text = txt) else it }), false) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink),
                                cursorBrush = SolidColor(primary),
                                decorationBox = { inner ->
                                    if (item.text.isEmpty()) Text("List item…", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.55f))
                                    inner()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    NfChip(
                        text = "Add bullet",
                        icon = Icons.Rounded.Add,
                        tint = primary,
                        onClick = { onChange(block.copy(bulletItems = items + BulletItem(UUID.randomUUID().toString(), "")), true) }
                    )
                }
            }
        }

        "code" -> NfCard(modifier = Modifier.fillMaxWidth(), background = scheme.surfaceVariant) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BlockHeader(Icons.Rounded.Code, "Code", onRemove) {
                    NfChip(text = block.language ?: "plaintext", icon = Icons.Rounded.ExpandMore, outlined = true, onClick = onPickLanguage)
                    Spacer(Modifier.width(4.dp))
                }
                BasicTextField(
                    value = block.code.orEmpty(),
                    onValueChange = { onChange(block.copy(code = it), false) },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, color = ink, lineHeight = 20.sp),
                    cursorBrush = SolidColor(primary),
                    decorationBox = { inner ->
                        if (block.code.isNullOrEmpty()) Text("// Paste or write code…", fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.55f))
                        inner()
                    },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp)
                )
            }
        }

        "photo" -> NfCard(modifier = Modifier.fillMaxWidth()) {
            Box {
                AsyncImage(
                    model = resolveUrl(block.url),
                    contentDescription = block.caption,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(NfRadius.md))
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    NfIconButton(icon = Icons.Rounded.Close, contentDescription = "Remove photo", tint = Color.White, onClick = onRemove, size = 32.dp, iconSize = 17.dp)
                }
            }
            BasicTextField(
                value = block.caption.orEmpty(),
                onValueChange = { onChange(block.copy(caption = it), false) },
                textStyle = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurfaceVariant),
                cursorBrush = SolidColor(primary),
                decorationBox = { inner ->
                    if (block.caption.isNullOrEmpty()) Text("Add a caption…", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant.copy(alpha = 0.55f))
                    inner()
                },
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            )
        }

        "file" -> NfCard(modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NfTile(icon = Icons.Rounded.Description)
                Column(modifier = Modifier.weight(1f)) {
                    Text(block.filename ?: "Attachment", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${((block.size ?: 0L) / 1024L).coerceAtLeast(1)} KB", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                NfIconButton(icon = Icons.Rounded.Close, contentDescription = "Remove attachment", onClick = onRemove)
            }
        }
    }
}
