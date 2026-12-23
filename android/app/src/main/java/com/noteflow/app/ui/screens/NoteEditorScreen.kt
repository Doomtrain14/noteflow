package com.noteflow.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.noteflow.app.data.*
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.*
import com.noteflow.app.ui.theme.NoteFlowColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.delay
import java.util.UUID

private val CODE_LANGUAGES = listOf("plaintext", "typescript", "javascript", "python", "swift", "kotlin", "go", "sql", "bash", "json", "html", "css")

@OptIn(ExperimentalLayoutApi::class)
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
    onPickFile: (String) -> Unit,
    onOpenPhotos: (List<ViewerPhoto>, Int) -> Unit = { _, _ -> }
) {
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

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
        mutableStateOf(note.blocks.ifEmpty { listOf(EditorBlocks.newTextBlock()) })
    }
    var tagInput by remember(note.id) { mutableStateOf("") }
    var showColorRow by remember(note.id) { mutableStateOf(false) }
    var showTrashConfirm by remember(note.id) { mutableStateOf(false) }
    var pendingRemoveBlock by remember(note.id) { mutableStateOf<NoteBlock?>(null) }
    var trashing by remember(note.id) { mutableStateOf(false) }

    var activeBlockId by remember(note.id) { mutableStateOf<String?>(null) }
    var pendingFocusKey by remember(note.id) { mutableStateOf<String?>(null) }
    val textFieldValues = remember(note.id) { mutableStateMapOf<String, TextFieldValue>() }
    val focusRequesters = remember(note.id) { mutableMapOf<String, FocusRequester>() }
    fun requesterFor(key: String): FocusRequester = focusRequesters.getOrPut(key) { FocusRequester() }

    // Blocks present when the editor opened appear instantly; later ones expand in.
    val initialBlockIds = remember(note.id) { blocks.map { it.id }.toSet() }
    // Removed blocks stay on screen (at their old position) while they collapse away.
    val exitingBlocks = remember(note.id) { mutableStateListOf<Pair<Int, NoteBlock>>() }

    LaunchedEffect(note.blocks) {
        val localIds = blocks.mapTo(HashSet()) { it.id }
        if (note.blocks.any { it.id !in localIds }) {
            blocks = note.blocks
        }
    }

    val (tintBg, _) = NoteFlowColors.noteTint(note.color, darkTheme)
    val bgColor = if (note.color == "default") scheme.background else tintBg
    val primary = scheme.primary
    val ink = scheme.onBackground
    val imeVisible = WindowInsets.isImeVisible
    // The format bar blurs the editor content scrolling underneath it.
    val editorHaze = remember(note.id) { HazeState() }

    fun commit(nextTitle: String = title, nextBlocks: List<NoteBlock> = blocks, debounce: Boolean = true) {
        if (trashing || note.deletedAt != null) return
        title = nextTitle
        blocks = nextBlocks
        vm.updateNote(note.copy(title = nextTitle, blocks = nextBlocks), debounce = debounce)
    }

    fun syncTextValues(nextBlocks: List<NoteBlock>) {
        val validIds = nextBlocks.mapTo(HashSet()) { it.id }
        textFieldValues.keys.retainAll(validIds)
        nextBlocks.filter { it.type == "text" }.forEach { tb ->
            val content = tb.content.orEmpty()
            val cur = textFieldValues[tb.id]
            if (cur == null || cur.text != content) {
                textFieldValues[tb.id] = TextFieldValue(content, TextRange(content.length))
            }
        }
    }

    fun textValueFor(block: NoteBlock): TextFieldValue {
        val content = block.content.orEmpty()
        val existing = textFieldValues[block.id]
        return if (existing != null && existing.text == content) {
            existing
        } else {
            TextFieldValue(content, TextRange(content.length)).also { textFieldValues[block.id] = it }
        }
    }

    fun currentAnchor(): InsertionAnchor {
        val bid = activeBlockId?.takeIf { id -> blocks.any { it.id == id } }
        val offset = bid?.let { id ->
            val blk = blocks.firstOrNull { it.id == id }
            if (blk?.type == "text") textFieldValues[id]?.selection?.start else null
        }
        return InsertionAnchor(bid, offset)
    }

    fun removeBlockImmediately(block: NoteBlock) {
        val index = blocks.indexOfFirst { it.id == block.id }
        if (index < 0) return
        val next = blocks.filterNot { it.id == block.id }
        if (next.isNotEmpty()) exitingBlocks.add(index to block)
        if (activeBlockId == block.id) activeBlockId = null
        val normalized = next.ifEmpty { listOf(EditorBlocks.newTextBlock()) }
        syncTextValues(normalized)
        commit(nextBlocks = normalized, debounce = false)
    }

    fun insertTextAt(afterIndex: Int) {
        val res = EditorBlocks.ensureTextBetween(blocks, afterIndex)
        syncTextValues(res.blocks)
        activeBlockId = res.textBlockId
        pendingFocusKey = res.textBlockId
        commit(nextBlocks = res.blocks, debounce = false)
    }

    fun insertElement(newBlock: NoteBlock, focusKeyForNew: String? = null) {
        val anchor = currentAnchor()
        val res = EditorBlocks.insertBlockAtCursor(
            blocks = blocks,
            activeBlockId = anchor.blockId,
            cursorOffset = anchor.cursorOffset,
            newBlock = newBlock
        )
        syncTextValues(res.blocks)
        activeBlockId = res.focusTarget
        pendingFocusKey = focusKeyForNew ?: res.focusTarget
        commit(nextBlocks = res.blocks, debounce = false)
    }

    fun applyMarkdown(prefix: String, suffix: String = "", lineStart: Boolean = false) {
        val targetId = activeBlockId?.takeIf { id -> blocks.any { it.id == id && it.type == "text" } }
            ?: blocks.lastOrNull { it.type == "text" }?.id
        val tfv = targetId?.let { textFieldValues[it] }
        val content = targetId?.let { id -> blocks.firstOrNull { it.id == id }?.content.orEmpty() }.orEmpty()
        val selStart = tfv?.selection?.start ?: content.length
        val selEnd = tfv?.selection?.end ?: selStart
        val effectivePrefix = if (lineStart && selStart > 0 && content.getOrNull(selStart - 1) != '\n') "\n$prefix" else prefix
        val res = EditorBlocks.applyMarkdownAtCursor(
            blocks = blocks,
            activeBlockId = targetId,
            selectionStart = selStart,
            selectionEnd = selEnd,
            prefix = effectivePrefix,
            suffix = suffix
        )
        val updatedContent = res.blocks.firstOrNull { it.id == res.targetBlockId }?.content.orEmpty()
        textFieldValues[res.targetBlockId] = TextFieldValue(updatedContent, TextRange(res.newCursorOffset))
        activeBlockId = res.targetBlockId
        pendingFocusKey = res.targetBlockId
        commit(nextBlocks = res.blocks, debounce = false)
    }

    fun exitListToTextBelow(blockId: String, updatedBlock: NoteBlock?) {
        val blockIndex = blocks.indexOfFirst { it.id == blockId }
        if (blockIndex < 0) return
        val baseBlocks = if (updatedBlock != null) {
            blocks.mapIndexed { idx, b -> if (idx == blockIndex) updatedBlock else b }
        } else {
            blocks.filterNot { it.id == blockId }
        }
        val afterIdx = if (updatedBlock != null) blockIndex else blockIndex - 1
        val res = EditorBlocks.ensureTextBetween(baseBlocks, afterIdx)
        syncTextValues(res.blocks)
        activeBlockId = res.textBlockId
        pendingFocusKey = res.textBlockId
        commit(nextBlocks = res.blocks, debounce = false)
    }

    fun addTag() {
        val clean = tagInput.trim().removePrefix("#")
        if (clean.isNotEmpty() && clean !in note.tags) vm.updateNote(note.copy(tags = note.tags + clean), debounce = false)
        tagInput = ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nfDismissKeyboardOnTapOutside()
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
                        NfIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            onClick = {
                                dismissKeyboard()
                                onBack()
                            },
                            tint = ink
                        )
                        Spacer(Modifier.width(2.dp))
                    }
                    AnimatedContent(
                        targetState = when {
                            state.isOffline -> if (state.pendingOpsCount > 0) "Offline · ${state.pendingOpsCount}" else "Offline"
                            state.isSyncing -> "Syncing…"
                            else -> "Saved"
                        },
                        transitionSpec = { fadeIn(NfMotion.quick()) togetherWith fadeOut(NfMotion.quick()) using SizeTransform(clip = false) },
                        label = "editorSyncPill"
                    ) { label ->
                        NfChip(
                            text = label,
                            icon = if (state.isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                            tint = if (state.isOffline) Color(0xFFF59E0B) else null
                        )
                    }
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
                    NfIconButton(
                        icon = Icons.Rounded.Palette,
                        contentDescription = "Tint",
                        active = showColorRow,
                        onClick = {
                            dismissKeyboard()
                            showColorRow = !showColorRow
                        }
                    )
                    NfIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "Move to trash",
                        tint = scheme.error,
                        onClick = {
                            dismissKeyboard()
                            showTrashConfirm = true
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
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .padding(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        onOpen = dismissKeyboard,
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

                Column {
                    if (blocks.firstOrNull()?.type != "text") {
                        TapToInsertTextSlot(onClick = { insertTextAt(-1) })
                    }

                    val shown = if (exitingBlocks.isEmpty()) {
                        blocks
                    } else {
                        blocks.toMutableList().also { list ->
                            exitingBlocks.sortedBy { it.first }.forEach { (index, ghost) ->
                                if (list.none { it.id == ghost.id }) list.add(index.coerceIn(0, list.size), ghost)
                            }
                        }
                    }
                    shown.forEach { block ->
                        val liveIndex = blocks.indexOfFirst { it.id == block.id }
                        key(block.id) {
                            val removing = exitingBlocks.any { it.second.id == block.id }
                            AnimatedBlock(
                                animateEnter = block.id !in initialBlockIds,
                                visible = !removing,
                                onExited = { exitingBlocks.removeAll { it.second.id == block.id } }
                            ) {
                                EditorBlock(
                                    block = block,
                                    ink = ink,
                                    isOnlyBlock = blocks.size == 1,
                                    isLastBlock = liveIndex == blocks.lastIndex,
                                    textValue = if (block.type == "text") textValueFor(block) else null,
                                    onTextValueChange = { tfv ->
                                        textFieldValues[block.id] = tfv
                                        activeBlockId = block.id
                                        if (tfv.text != block.content.orEmpty()) {
                                            commit(nextBlocks = blocks.map { if (it.id == block.id) it.copy(content = tfv.text) else it }, debounce = true)
                                        }
                                    },
                                    requesterFor = ::requesterFor,
                                    pendingFocusKey = pendingFocusKey,
                                    onConsumeFocus = { consumed -> if (pendingFocusKey == consumed) pendingFocusKey = null },
                                    onRequestFocusKey = { key -> pendingFocusKey = key },
                                    onFocused = { activeBlockId = block.id },
                                    resolveUrl = vm.api::resolveFileUrl,
                                    onChange = { updated, immediate ->
                                        commit(nextBlocks = blocks.map { if (it.id == block.id) updated else it }, debounce = !immediate)
                                    },
                                    onExitListToText = { updatedBlock ->
                                        exitListToTextBelow(block.id, updatedBlock)
                                    },
                                    onRemove = {
                                        dismissKeyboard()
                                        if (EditorBlocks.blockNeedsRemoveConfirmation(block)) {
                                            pendingRemoveBlock = block
                                        } else {
                                            removeBlockImmediately(block)
                                        }
                                    },
                                    onOpenPhoto = {
                                        dismissKeyboard()
                                        val photos = photoViewerItems(blocks, vm.api::resolveFileUrl)
                                        onOpenPhotos(photos, photoViewerStartIndex(photos, block.id))
                                    }
                                )
                            }
                        }
                        if (liveIndex >= 0 && block.type != "text" && liveIndex + 1 < blocks.size && blocks[liveIndex + 1].type != "text") {
                            TapToInsertTextSlot(onClick = { insertTextAt(liveIndex) })
                        }
                    }

                    if (blocks.lastOrNull()?.type != "text") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 40.dp)
                                .clickable { insertTextAt(blocks.lastIndex) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                "Write text…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurfaceVariant.copy(alpha = 0.42f)
                            )
                        }
                    }
                }
            }
        }

        // Floating glass block/format bar with a pinned Hide Keyboard action on the trailing edge.
        val formatBarIn = remember(note.id) { Animatable(0f) }
        LaunchedEffect(note.id) {
            delay(80)
            formatBarIn.animateTo(1f, NfMotion.snappy())
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    alpha = formatBarIn.value.coerceIn(0f, 1f)
                    translationY = (1f - formatBarIn.value) * 24.dp.toPx()
                }
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .noteflowGlass(editorHaze, RoundedCornerShape(22.dp), darkTheme)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NfIconButton(icon = Icons.Rounded.Title, contentDescription = "Heading", tint = ink, onClick = { applyMarkdown("## ", lineStart = true) })
                NfIconButton(icon = Icons.Rounded.FormatBold, contentDescription = "Bold", tint = ink, onClick = { applyMarkdown("**", "**") })
                NfIconButton(icon = Icons.Rounded.FormatItalic, contentDescription = "Italic", tint = ink, onClick = { applyMarkdown("*", "*") })
                NfIconButton(icon = Icons.Rounded.FormatQuote, contentDescription = "Quote", tint = ink, onClick = { applyMarkdown("> ", lineStart = true) })
                Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(20.dp).background(nfBorderStrong()))
                NfIconButton(icon = Icons.Rounded.CheckBox, contentDescription = "Add checklist", tint = primary, onClick = {
                    val firstItem = ChecklistItem(UUID.randomUUID().toString(), "", false)
                    val newBlock = NoteBlock(id = UUID.randomUUID().toString(), type = "checklist", items = listOf(firstItem))
                    insertElement(newBlock, focusKeyForNew = "item:${firstItem.id}")
                })
                NfIconButton(icon = Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "Add bullets", tint = primary, onClick = {
                    val firstItem = BulletItem(UUID.randomUUID().toString(), "")
                    val newBlock = NoteBlock(id = UUID.randomUUID().toString(), type = "bullet", bulletItems = listOf(firstItem))
                    insertElement(newBlock, focusKeyForNew = "item:${firstItem.id}")
                })
                NfIconButton(icon = Icons.Rounded.Code, contentDescription = "Add code", tint = primary, onClick = {
                    val newBlock = NoteBlock(id = UUID.randomUUID().toString(), type = "code", code = "", language = "kotlin")
                    insertElement(newBlock, focusKeyForNew = newBlock.id)
                })
                NfIconButton(icon = Icons.Rounded.Image, contentDescription = "Add photo", tint = primary, onClick = {
                    vm.setPendingInsertionAnchor(note.id, currentAnchor())
                    onPickPhoto(note.id)
                })
                NfIconButton(icon = Icons.Rounded.AttachFile, contentDescription = "Add file", tint = primary, onClick = {
                    vm.setPendingInsertionAnchor(note.id, currentAnchor())
                    onPickFile(note.id)
                })
            }
            Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(20.dp).background(nfBorderStrong()))
            NfIconButton(
                icon = Icons.Rounded.KeyboardHide,
                contentDescription = "Hide keyboard",
                tint = if (imeVisible) ink else scheme.onSurfaceVariant.copy(alpha = 0.65f),
                onClick = dismissKeyboard
            )
        }
    }

    if (showTrashConfirm) {
        val label = title.ifBlank { "Untitled" }
        NfConfirmDialog(
            onDismissRequest = { showTrashConfirm = false },
            title = "Move to Trash?",
            message = "Move \"$label\" to Trash? You can restore it from Trash later.",
            confirmLabel = "Move to Trash",
            onConfirm = {
                trashing = true
                vm.trashNote(note.id)
                if (showBackButton) onBack()
            }
        )
    }

    pendingRemoveBlock?.let { blk ->
        val (dlgTitle, dlgMsg) = when (blk.type) {
            "photo" -> "Remove photo?" to "This photo will be removed from the note."
            "file" -> "Remove attachment?" to "Remove \"${blk.filename?.ifBlank { "this file" } ?: "this file"}\" from this note?"
            "checklist" -> "Remove Checklist?" to "This block's content will be removed from the note."
            "bullet" -> "Remove Bullet list?" to "This block's content will be removed from the note."
            else -> "Remove Code block?" to "This block's content will be removed from the note."
        }
        NfConfirmDialog(
            onDismissRequest = { pendingRemoveBlock = null },
            title = dlgTitle,
            message = dlgMsg,
            confirmLabel = "Remove",
            onConfirm = { removeBlockImmediately(blk) }
        )
    }
}

@Composable
private fun TapToInsertTextSlot(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClickLabel = "Insert text", onClick = onClick)
            .semanticsLabel("Insert text"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = scheme.outline.copy(alpha = 0.6f))
        Text(
            "+ Text",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant.copy(alpha = 0.55f)
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = scheme.outline.copy(alpha = 0.6f))
    }
}

/** One checklist row: the checkbox pops (1 → 1.18 → 1) when toggled and the text fades to muted with a strike-through. */
@Composable
private fun ChecklistRow(
    item: ChecklistItem,
    ink: Color,
    focusRequester: FocusRequester,
    shouldFocus: Boolean,
    onConsumeFocus: () -> Unit,
    onFocused: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    onTextChange: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val pop = remember { Animatable(1f) }
    var lastChecked by remember { mutableStateOf(item.checked) }
    LaunchedEffect(item.checked) {
        if (item.checked != lastChecked) {
            lastChecked = item.checked
            pop.animateTo(1.18f, tween(90, easing = FastOutSlowInEasing))
            pop.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(shouldFocus) {
        if (shouldFocus) {
            delay(16)
            runCatching { focusRequester.requestFocus() }
            onConsumeFocus()
        }
    }
    val textColor by animateColorAsState(if (item.checked) scheme.onSurfaceVariant else ink, NfMotion.quick(), label = "checklistText")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = item.checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = scheme.primary, uncheckedColor = scheme.onSurfaceVariant),
            modifier = Modifier.graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
        )
        Spacer(Modifier.width(4.dp))
        BasicTextField(
            value = item.text,
            onValueChange = onTextChange,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = textColor,
                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
            ),
            cursorBrush = SolidColor(scheme.primary),
            decorationBox = { inner ->
                if (item.text.isEmpty()) Text("To-do item…", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.55f))
                inner()
            },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .onFocusChanged { if (it.isFocused) onFocused() }
        )
    }
}

/** Editor block wrapper: new blocks expand + fade in, removed blocks collapse + fade out before [onExited]. */
@Composable
private fun AnimatedBlock(
    animateEnter: Boolean,
    visible: Boolean,
    onExited: () -> Unit,
    content: @Composable () -> Unit
) {
    val state = remember { MutableTransitionState(!animateEnter) }
    state.targetState = visible
    val exited = state.isIdle && !state.currentState && !state.targetState
    LaunchedEffect(exited) { if (exited) onExited() }
    AnimatedVisibility(
        visibleState = state,
        enter = expandVertically(tween(200, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) + fadeIn(tween(200)),
        exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(160))
    ) {
        Box(Modifier.padding(bottom = 6.dp)) { content() }
    }
}

/** Folder chip with an anchored Material dropdown (Unfiled + every folder, checkmark on current). */
@Composable
private fun FolderPickerChip(sections: List<Section>, selectedId: String?, onOpen: () -> Unit, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = sections.firstOrNull { it.id == selectedId }
    Box {
        AssistChip(
            onClick = {
                onOpen()
                open = true
            },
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
    isOnlyBlock: Boolean,
    isLastBlock: Boolean,
    textValue: TextFieldValue?,
    onTextValueChange: (TextFieldValue) -> Unit,
    requesterFor: (String) -> FocusRequester,
    pendingFocusKey: String?,
    onConsumeFocus: (String) -> Unit,
    onRequestFocusKey: (String) -> Unit,
    onFocused: () -> Unit,
    resolveUrl: (String?) -> String,
    onChange: (NoteBlock, Boolean) -> Unit,
    onExitListToText: (NoteBlock?) -> Unit,
    onRemove: () -> Unit,
    onOpenPhoto: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val primary = scheme.primary
    when (block.type) {
        "text" -> {
            val requester = requesterFor(block.id)
            var isFocused by remember(block.id) { mutableStateOf(false) }
            LaunchedEffect(pendingFocusKey) {
                if (pendingFocusKey == block.id) {
                    delay(16)
                    runCatching { requester.requestFocus() }
                    onConsumeFocus(block.id)
                }
            }
            val tfv = textValue ?: TextFieldValue(block.content.orEmpty())
            BasicTextField(
                value = tfv,
                onValueChange = onTextValueChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink, lineHeight = 24.sp),
                cursorBrush = SolidColor(primary),
                decorationBox = { inner ->
                    if (tfv.text.isEmpty()) {
                        val hint = when {
                            isOnlyBlock -> "Start writing…"
                            isFocused || isLastBlock -> "Write text…"
                            else -> null
                        }
                        if (hint != null) {
                            Text(
                                hint,
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurfaceVariant.copy(alpha = if (isOnlyBlock) 0.55f else 0.42f)
                            )
                        }
                    }
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 28.dp)
                    .padding(vertical = 2.dp)
                    .focusRequester(requester)
                    .onFocusChanged { fs ->
                        isFocused = fs.isFocused
                        if (fs.isFocused) onFocused()
                    }
            )
        }

        "checklist" -> {
            val items = block.items.orEmpty()
            val done = items.count { it.checked }
            val initialItemIds = remember(block.id) { items.map { it.id }.toSet() }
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
                        items.forEachIndexed { itemIdx, item ->
                            val itemKey = "item:${item.id}"
                            key(item.id) {
                                val appear = remember { MutableTransitionState(item.id in initialItemIds) }
                                appear.targetState = true
                                AnimatedVisibility(
                                    visibleState = appear,
                                    enter = expandVertically(tween(200, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) + fadeIn(tween(200))
                                ) {
                                    ChecklistRow(
                                        item = item,
                                        ink = ink,
                                        focusRequester = requesterFor(itemKey),
                                        shouldFocus = pendingFocusKey == itemKey,
                                        onConsumeFocus = { onConsumeFocus(itemKey) },
                                        onFocused = onFocused,
                                        onCheckedChange = { checked ->
                                            onChange(block.copy(items = items.map { if (it.id == item.id) it.copy(checked = checked) else it }), true)
                                        },
                                        onTextChange = { txt ->
                                            if (txt.contains('\n')) {
                                                val isLastItem = itemIdx == items.lastIndex
                                                if (item.text.isEmpty() && isLastItem) {
                                                    val remaining = items.dropLast(1)
                                                    onExitListToText(if (remaining.isEmpty()) null else block.copy(items = remaining))
                                                } else {
                                                    val before = txt.substringBefore('\n')
                                                    val after = txt.substringAfter('\n').replace("\n", " ")
                                                    val nextItem = ChecklistItem(UUID.randomUUID().toString(), after, false)
                                                    val nextItems = items.toMutableList().apply {
                                                        this[itemIdx] = item.copy(text = before)
                                                        add(itemIdx + 1, nextItem)
                                                    }
                                                    onRequestFocusKey("item:${nextItem.id}")
                                                    onChange(block.copy(items = nextItems), true)
                                                }
                                            } else {
                                                onChange(block.copy(items = items.map { if (it.id == item.id) it.copy(text = txt) else it }), false)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            val nextItem = ChecklistItem(UUID.randomUUID().toString(), "", false)
                            onRequestFocusKey("item:${nextItem.id}")
                            onChange(block.copy(items = items + nextItem), true)
                        },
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
                    items.forEachIndexed { itemIdx, item ->
                        val itemKey = "item:${item.id}"
                        val itemRequester = requesterFor(itemKey)
                        LaunchedEffect(pendingFocusKey) {
                            if (pendingFocusKey == itemKey) {
                                delay(16)
                                runCatching { itemRequester.requestFocus() }
                                onConsumeFocus(itemKey)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.padding(start = 6.dp).size(6.dp).clip(CircleShape).background(primary))
                            BasicTextField(
                                value = item.text,
                                onValueChange = { txt ->
                                    if (txt.contains('\n')) {
                                        val isLastItem = itemIdx == items.lastIndex
                                        if (item.text.isEmpty() && isLastItem) {
                                            val remaining = items.dropLast(1)
                                            onExitListToText(if (remaining.isEmpty()) null else block.copy(bulletItems = remaining))
                                        } else {
                                            val before = txt.substringBefore('\n')
                                            val after = txt.substringAfter('\n').replace("\n", " ")
                                            val nextItem = BulletItem(UUID.randomUUID().toString(), after)
                                            val nextItems = items.toMutableList().apply {
                                                this[itemIdx] = item.copy(text = before)
                                                add(itemIdx + 1, nextItem)
                                            }
                                            onRequestFocusKey("item:${nextItem.id}")
                                            onChange(block.copy(bulletItems = nextItems), true)
                                        }
                                    } else {
                                        onChange(block.copy(bulletItems = items.map { if (it.id == item.id) it.copy(text = txt) else it }), false)
                                    }
                                },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink),
                                cursorBrush = SolidColor(primary),
                                decorationBox = { inner ->
                                    if (item.text.isEmpty()) Text("List item…", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.55f))
                                    inner()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(itemRequester)
                                    .onFocusChanged { if (it.isFocused) onFocused() }
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            val nextItem = BulletItem(UUID.randomUUID().toString(), "")
                            onRequestFocusKey("item:${nextItem.id}")
                            onChange(block.copy(bulletItems = items + nextItem), true)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add bullet", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        "code" -> {
            val codeRequester = requesterFor(block.id)
            LaunchedEffect(pendingFocusKey) {
                if (pendingFocusKey == block.id) {
                    delay(16)
                    runCatching { codeRequester.requestFocus() }
                    onConsumeFocus(block.id)
                }
            }
            NfCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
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
                            .focusRequester(codeRequester)
                            .onFocusChanged { if (it.isFocused) onFocused() }
                    )
                }
            }
        }

        "photo" -> NfCard(modifier = Modifier.fillMaxWidth(), padding = 0.dp) {
            val context = LocalContext.current
            val url = resolveUrl(block.url)
            val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(180).build() }
            Box {
                AsyncImage(
                    model = request,
                    contentDescription = block.caption,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .clickable(enabled = !block.url.isNullOrBlank(), onClickLabel = "View photo", onClick = onOpenPhoto)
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .onFocusChanged { if (it.isFocused) onFocused() }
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
