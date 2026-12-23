package com.noteflow.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.noteflow.app.ui.theme.NoteFlowColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.util.UUID

private val CODE_LANGUAGES = listOf("plaintext", "typescript", "javascript", "python", "swift", "kotlin", "go", "sql", "bash", "json", "html", "css")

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

    LaunchedEffect(note.blocks.size) {
        if (note.blocks.size > blocks.size) blocks = note.blocks
    }

    val (tintBg, _) = NoteFlowColors.noteTint(note.color, darkTheme)
    val bgColor = if (note.color == "default") scheme.background else tintBg
    val primary = scheme.primary
    val ink = scheme.onBackground
    // The format bar blurs the editor content scrolling underneath it.
    val editorHaze = remember(note.id) { HazeState() }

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
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize().haze(editorHaze).background(bgColor)) {
            Column(Modifier.background(if (darkTheme) NoteFlowColors.ChromeDark else NoteFlowColors.SurfaceLight).statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showBackButton) {
                        NfIconButton(icon = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", onClick = onBack, tint = ink)
                        Spacer(Modifier.width(2.dp))
                    }
                    NfChip(
                        text = when {
                            state.isOffline -> if (state.pendingOpsCount > 0) "Offline · ${state.pendingOpsCount}" else "Offline"
                            state.isSyncing -> "Syncing…"
                            else -> "Saved"
                        },
                        icon = if (state.isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                        tint = if (state.isOffline) Color(0xFFF59E0B) else null
                    )
                    Spacer(Modifier.weight(1f))
                    NfIconButton(
                        icon = Icons.Rounded.PushPin,
                        contentDescription = if (note.isPinned) "Unpin" else "Pin",
                        active = note.isPinned,
                        onClick = { vm.updateNote(note.copy(isPinned = !note.isPinned), debounce = false) }
                    )
                    NfIconButton(
                        icon = if (note.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = if (note.isLocked) "Unlock note" else "Lock note",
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
                        tint = scheme.error,
                        onClick = {
                            vm.trashNote(note.id)
                            if (showBackButton) onBack()
                        }
                    )
                }
                HorizontalDivider(color = scheme.outline)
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
                                .clip(CircleShape)
                                .background(swatch)
                                .border(if (active) 2.5.dp else 0.dp, if (active) ink else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) Icon(Icons.Rounded.Check, contentDescription = key, tint = Color.White, modifier = Modifier.size(15.dp))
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
                    FolderPickerChip(
                        sections = state.sections,
                        selectedId = note.sectionId,
                        onSelect = { vm.updateNote(note.copy(sectionId = it), debounce = false) }
                    )
                    note.tags.forEach { tag ->
                        InputChip(
                            selected = false,
                            onClick = { vm.updateNote(note.copy(tags = note.tags - tag), debounce = false) },
                            label = { Text("#$tag") },
                            trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Remove tag $tag", modifier = Modifier.size(16.dp)) },
                            shape = RoundedCornerShape(NfRadius.chip),
                            colors = InputChipDefaults.inputChipColors(
                                containerColor = primary.copy(alpha = 0.12f),
                                labelColor = primary,
                                trailingIconColor = primary
                            ),
                            border = null
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(NfRadius.chip))
                            .border(1.dp, nfBorderStrong(), RoundedCornerShape(NfRadius.chip))
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Tag, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        BasicTextField(
                            value = tagInput,
                            onValueChange = { tagInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelLarge.copy(color = ink),
                            cursorBrush = SolidColor(primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { addTag() }),
                            decorationBox = { inner ->
                                if (tagInput.isEmpty()) Text("Add tag", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                                inner()
                            },
                            modifier = Modifier.widthIn(min = 56.dp, max = 120.dp)
                        )
                        if (tagInput.isNotBlank()) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.Add, contentDescription = "Add tag", tint = primary, modifier = Modifier.size(18.dp).nfClickable { addTag() })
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
                            }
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
                .noteflowGlass(editorHaze, RoundedCornerShape(22.dp), darkTheme)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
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
}

/** Folder chip with an anchored Material dropdown (Unfiled + every folder, checkmark on current). */
@Composable
private fun FolderPickerChip(sections: List<Section>, selectedId: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = sections.firstOrNull { it.id == selectedId }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(current?.name ?: "Unfiled", maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
            shape = RoundedCornerShape(NfRadius.chip),
            border = BorderStroke(1.dp, nfBorderStrong()),
            colors = AssistChipDefaults.assistChipColors(
                labelColor = MaterialTheme.colorScheme.onSurface,
                leadingIconContentColor = MaterialTheme.colorScheme.primary,
                trailingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.semanticsLabel("Folder: ${current?.name ?: "Unfiled"}")
        )
        NfDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            NfMenuHeader("Move to folder")
            NfMenuItem("Unfiled", selected = selectedId == null || current == null, icon = Icons.Rounded.FolderOff, onClick = {
                onSelect(null)
                open = false
            })
            sections.sortedBy { it.name.lowercase() }.forEach { sec ->
                NfMenuItem(sec.name, selected = sec.id == selectedId, icon = Icons.Rounded.Folder, onClick = {
                    onSelect(sec.id)
                    open = false
                })
            }
        }
    }
}

private fun Modifier.semanticsLabel(label: String): Modifier =
    this.then(Modifier.semantics(mergeDescendants = false) { contentDescription = label })

@Composable
private fun CodeLanguageChip(language: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(language) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
            shape = RoundedCornerShape(NfRadius.chip),
            border = BorderStroke(1.dp, nfBorderStrong()),
            colors = AssistChipDefaults.assistChipColors(labelColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.height(30.dp)
        )
        NfDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            NfMenuHeader("Code language")
            CODE_LANGUAGES.forEach { lang ->
                NfMenuItem(lang, selected = lang == language, onClick = {
                    onSelect(lang)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun BlockHeader(icon: ImageVector, label: String, onRemove: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        trailing()
        NfIconButton(icon = Icons.Rounded.Close, contentDescription = "Remove block", onClick = onRemove, size = 30.dp, iconSize = 16.dp)
    }
}

@Composable
private fun EditorBlock(
    block: NoteBlock,
    ink: Color,
    resolveUrl: (String?) -> String,
    onChange: (NoteBlock, Boolean) -> Unit,
    onRemove: () -> Unit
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
            NfCard(modifier = Modifier.fillMaxWidth().animateContentSize(), padding = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BlockHeader(Icons.Rounded.CheckBox, "Checklist · $done/${items.size}", onRemove) {
                        if (done > 0) {
                            TextButton(onClick = { onChange(block.copy(items = items.filterNot { it.checked }), true) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("Clear done", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    NfProgressBar(fraction = if (items.isEmpty()) 0f else done.toFloat() / items.size, modifier = Modifier.padding(bottom = 4.dp))
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                        items.forEach { item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = item.checked,
                                    onCheckedChange = { checked ->
                                        onChange(block.copy(items = items.map { if (it.id == item.id) it.copy(checked = checked) else it }), true)
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = primary, uncheckedColor = scheme.onSurfaceVariant)
                                )
                                Spacer(Modifier.width(4.dp))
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
                    }
                    TextButton(
                        onClick = { onChange(block.copy(items = items + ChecklistItem(UUID.randomUUID().toString(), "", false)), true) },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add item", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        "bullet" -> {
            val items = block.bulletItems.orEmpty()
            NfCard(modifier = Modifier.fillMaxWidth().animateContentSize(), padding = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BlockHeader(Icons.AutoMirrored.Rounded.FormatListBulleted, "Bullet list", onRemove)
                    items.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.padding(start = 6.dp).size(6.dp).clip(CircleShape).background(primary))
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
                    TextButton(
                        onClick = { onChange(block.copy(bulletItems = items + BulletItem(UUID.randomUUID().toString(), "")), true) },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add bullet", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        "code" -> NfCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BlockHeader(Icons.Rounded.Code, "Code", onRemove) {
                    CodeLanguageChip(language = block.language ?: "plaintext") { lang -> onChange(block.copy(language = lang), true) }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NfRadius.chip))
                        .background(scheme.surfaceVariant)
                        .padding(10.dp)
                        .defaultMinSize(minHeight = 64.dp)
                )
            }
        }

        "photo" -> NfCard(modifier = Modifier.fillMaxWidth(), padding = 0.dp) {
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
                        .clip(CircleShape)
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

        "file" -> NfCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
