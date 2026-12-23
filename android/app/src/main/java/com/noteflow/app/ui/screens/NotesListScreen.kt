package com.noteflow.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LabelOff
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.noteflow.app.data.*
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.*
import com.noteflow.app.ui.navigation.LocalBottomBarClearance
import com.noteflow.app.ui.theme.NoteFlowColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

private val AMBER = Color(0xFFF59E0B)

private enum class LayoutKind { LIST, GRID, TIMELINE }

private fun NotesLayout.kind(): LayoutKind = when (this) {
    NotesLayout.LIST -> LayoutKind.LIST
    NotesLayout.GRID2, NotesLayout.GRID3 -> LayoutKind.GRID
    NotesLayout.TIMELINE -> LayoutKind.TIMELINE
}

fun NotesLayout.icon(): ImageVector = when (this) {
    NotesLayout.LIST -> Icons.AutoMirrored.Rounded.ViewList
    NotesLayout.GRID2 -> Icons.Rounded.GridView
    NotesLayout.GRID3 -> Icons.Rounded.Apps
    NotesLayout.TIMELINE -> Icons.Rounded.Timeline
}

private fun NoteGrouping.icon(): ImageVector = when (this) {
    NoteGrouping.NONE -> Icons.Rounded.ViewStream
    NoteGrouping.FOLDER -> Icons.Rounded.Folder
    NoteGrouping.TAG -> Icons.Rounded.Tag
    NoteGrouping.MONTH -> Icons.Rounded.CalendarMonth
}

private fun sortLabel(order: SortOrder) = when (order) {
    SortOrder.UPDATED_AT -> "Last updated"
    SortOrder.CREATED_AT -> "Date created"
    SortOrder.TITLE -> "Title"
}

/**
 * Collapses the header after ~40 px of continuous finger scrolling into the list and expands it
 * after the same amount the other way. Flings and programmatic scrolls are ignored.
 */
private class HeaderCollapseConnection(
    private val onCollapse: (Boolean) -> Unit,
    private val onUserScroll: () -> Unit
) : NestedScrollConnection {
    private var accumulated = 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
        onUserScroll()
        if ((available.y < 0f) != (accumulated < 0f)) accumulated = 0f
        accumulated += available.y
        if (accumulated < -THRESHOLD) {
            onCollapse(true)
            accumulated = 0f
        } else if (accumulated > THRESHOLD) {
            onCollapse(false)
            accumulated = 0f
        }
        return Offset.Zero
    }

    private companion object {
        const val THRESHOLD = 40f
    }
}

@Composable
private fun rememberNow(): Instant {
    val now by produceState(Instant.now()) {
        while (true) {
            delay(30_000)
            value = Instant.now()
        }
    }
    return now
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesListScreen(
    state: NoteFlowUiState,
    vm: NoteFlowViewModel,
    darkTheme: Boolean,
    onSelectNote: (String) -> Unit,
    onNewNote: () -> Unit
) {
    val bottomClearance = LocalBottomBarClearance.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    val activeSection = state.sections.firstOrNull { it.id == state.activeSectionId }
    val isTrash = state.quickFilter == QuickFilter.TRASH
    val heading = if (isTrash) "Trash" else activeSection?.name ?: state.activeTag?.let { "#$it" } ?: "Notes"
    val notes = state.filteredNotes
    val now = rememberNow()
    val layout = state.notesLayout
    val kind = layout.kind()
    val groups = remember(notes, state.notesGrouping, state.sortOrder, state.sections, kind, now.epochSecond / 60) {
        if (kind == LayoutKind.TIMELINE && state.notesGrouping == NoteGrouping.NONE) {
            NoteOrganizer.timelineDays(notes, state.sortOrder, now)
        } else {
            NoteOrganizer.group(notes, state.notesGrouping, state.sortOrder, state.sections)
        }
    }
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

    val listState = rememberLazyListState()
    val timelineState = rememberLazyListState()
    val gridState = rememberLazyStaggeredGridState()
    var headerCollapsed by remember { mutableStateOf(false) }
    val headerScroll = remember(focusManager, keyboardController) {
        HeaderCollapseConnection(
            onCollapse = { headerCollapsed = it },
            onUserScroll = dismissKeyboard
        )
    }
    val atTop by remember(kind) {
        derivedStateOf {
            when (kind) {
                LayoutKind.LIST -> !listState.canScrollBackward
                LayoutKind.TIMELINE -> !timelineState.canScrollBackward
                LayoutKind.GRID -> !gridState.canScrollBackward
            }
        }
    }
    LaunchedEffect(atTop) { if (atTop) headerCollapsed = false }
    LaunchedEffect(kind) { headerCollapsed = false }

    var pullRequested by remember { mutableStateOf(false) }
    LaunchedEffect(state.isSyncing) { if (!state.isSyncing) pullRequested = false }

    var pendingDeleteNote by remember { mutableStateOf<Note?>(null) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }

    // Replays the card reveal when what the list shows changes (not on sync refreshes or edits).
    val settledQuery by produceState(state.searchQuery, state.searchQuery) {
        delay(300)
        value = state.searchQuery
    }
    val revealKey = listOf(layout, state.notesGrouping, state.sortOrder, state.activeSectionId, state.activeTag, state.quickFilter, settledQuery.trim())
        .joinToString("|")

    // Cards shrink away before Restore / Delete forever actually removes them from the list.
    val reduceMotion = rememberSystemAnimationsDisabled()
    val deletingIds = remember { mutableStateListOf<String>() }
    val removeAnimated: (String, (String) -> Unit) -> Unit = { id, action ->
        if (reduceMotion) {
            action(id)
        } else if (id !in deletingIds) {
            deletingIds += id
            vm.viewModelScope.launch {
                delay(210)
                action(id)
                deletingIds -= id
            }
        }
    }

    val cardActions = NoteCardActions(
        darkTheme = darkTheme,
        sections = state.sections,
        activeNoteId = state.activeNoteId,
        vaultUnlocked = state.pinUnlocked,
        isTrash = isTrash,
        now = now,
        resolveUrl = vm.api::resolveFileUrl,
        onSelect = { id ->
            dismissKeyboard()
            if (!isTrash) onSelectNote(id)
        },
        onRestore = { id -> removeAnimated(id) { vm.restoreNote(it) } },
        onDelete = { id ->
            dismissKeyboard()
            pendingDeleteNote = notes.firstOrNull { it.id == id } ?: state.trashedNotes.firstOrNull { it.id == id }
        },
        deletingIds = deletingIds
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nfDismissKeyboardOnTapOutside()
            .nestedScroll(headerScroll)
    ) {
        NotesHeader(
            state = state,
            heading = heading,
            subtitle = when {
                isTrash -> "${notes.size} in trash"
                notes.size == 1 -> "1 note"
                else -> "${notes.size} notes"
            },
            collapsed = headerCollapsed,
            filterActive = !isTrash && (activeSection != null || state.activeTag != null),
            onNewNote = {
                dismissKeyboard()
                onNewNote()
            },
            onDismissKeyboard = dismissKeyboard,
            vm = vm
        )

        if (isTrash && state.trashedNotes.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(NfRadius.card),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Deleted notes stay here until emptied.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                    NfSecondaryButton(
                        text = "Empty Trash",
                        icon = Icons.Rounded.DeleteSweep,
                        tint = MaterialTheme.colorScheme.error,
                        onClick = {
                            dismissKeyboard()
                            showEmptyTrashConfirm = true
                        },
                        height = 34.dp
                    )
                }
            }
        }

        val refreshState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = pullRequested,
            onRefresh = {
                pullRequested = true
                vm.syncNow()
            },
            state = refreshState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = refreshState,
                    isRefreshing = pullRequested,
                    containerColor = MaterialTheme.colorScheme.surface,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        ) {
            if (notes.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp, bottom = bottomClearance)
                ) {
                    NfEmptyState(
                        icon = if (isTrash) Icons.Rounded.DeleteOutline else Icons.AutoMirrored.Rounded.StickyNote2,
                        title = if (isTrash) "Trash is empty" else "No notes here yet",
                        body = if (isTrash) "Deleted notes stay here for 30 days." else "Tap + to capture a quick thought, checklist, or markdown note.",
                        actionLabel = if (isTrash) null else "New note",
                        onAction = onNewNote
                    )
                }
            } else {
                // Switching layouts cross-fades the container; the new layout then runs the reveal.
                AnimatedContent(
                    targetState = LayoutTarget(kind, revealKey),
                    contentKey = { it.kind },
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
                    label = "notesLayout"
                ) { target ->
                    val toggle: (String) -> Unit = { key -> collapsedGroups[key] = collapsedGroups[key] != true }
                    when (target.kind) {
                        LayoutKind.LIST -> NotesListLayout(listState, groups, collapsedGroups, state.notesGrouping, toggle, cardActions, bottomClearance, target.revealKey)
                        LayoutKind.GRID -> NotesGridLayout(
                            gridState,
                            columns = if (layout == NotesLayout.GRID3) 3 else 2,
                            groups = groups,
                            collapsed = collapsedGroups,
                            grouping = state.notesGrouping,
                            onToggle = toggle,
                            actions = cardActions,
                            bottomClearance = bottomClearance,
                            revealKey = target.revealKey
                        )
                        LayoutKind.TIMELINE -> NotesTimelineLayout(
                            timelineState,
                            groups,
                            collapsedGroups,
                            state.notesGrouping,
                            state.sortOrder,
                            toggle,
                            cardActions,
                            bottomClearance,
                            target.revealKey
                        )
                    }
                }
            }
        }
    }

    pendingDeleteNote?.let { target ->
        val label = target.title.ifBlank { "Untitled" }
        NfConfirmDialog(
            onDismissRequest = { pendingDeleteNote = null },
            title = "Delete note forever?",
            message = "\"$label\" will be permanently deleted. This can't be undone.",
            confirmLabel = "Delete forever",
            onConfirm = { removeAnimated(target.id) { vm.permanentlyDeleteNote(it) } }
        )
    }

    if (showEmptyTrashConfirm) {
        val count = state.trashedNotes.size
        NfConfirmDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            title = "Empty Trash?",
            message = "Permanently delete all $count notes in Trash? This can't be undone.",
            confirmLabel = "Empty Trash",
            onConfirm = { vm.emptyTrash() }
        )
    }
}

@Composable
private fun NotesHeader(
    state: NoteFlowUiState,
    heading: String,
    subtitle: String,
    collapsed: Boolean,
    filterActive: Boolean,
    onNewNote: () -> Unit,
    onDismissKeyboard: () -> Unit,
    vm: NoteFlowViewModel
) {
    val scheme = MaterialTheme.colorScheme
    val chrome = if (isDarkCanvas()) NoteFlowColors.ChromeDark else NoteFlowColors.SurfaceLight
    val headerBg by animateColorAsState(if (collapsed) chrome else scheme.background, tween(250), label = "headerBg")
    val hairline by animateColorAsState(if (collapsed) scheme.outline else Color.Transparent, tween(250), label = "headerLine")
    val collapseSpec = spring<androidx.compose.ui.unit.IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    val slideSpec = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(headerBg)
            .statusBarsPadding()
            .drawBehind {
                drawRect(hairline, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
            }
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = !collapsed,
            enter = expandVertically(collapseSpec) + fadeIn(tween(220)) + slideInVertically(slideSpec) { -it / 3 },
            exit = shrinkVertically(collapseSpec) + fadeOut(tween(160)) + slideOutVertically(slideSpec) { -it / 3 }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(heading, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
                val offlineLabel = when {
                    state.isOffline && state.pendingOpsCount > 0 -> "Offline · ${state.pendingOpsCount}"
                    state.isOffline -> "Offline"
                    state.pendingOpsCount > 0 -> "${state.pendingOpsCount} pending"
                    else -> null
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = offlineLabel != null,
                    enter = fadeIn(NfMotion.quick()) + slideInHorizontally(NfMotion.snappy()) { it / 2 },
                    exit = fadeOut(NfMotion.quick()) + slideOutHorizontally(tween(180)) { it / 2 }
                ) {
                    var lastLabel by remember { mutableStateOf(offlineLabel.orEmpty()) }
                    if (offlineLabel != null) lastLabel = offlineLabel
                    NfChip(
                        text = lastLabel,
                        icon = if (state.isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudUpload,
                        tint = AMBER,
                        onClick = { vm.syncNow() }
                    )
                }
                LayoutMenuButton(
                    layout = state.notesLayout,
                    grouping = state.notesGrouping,
                    onOpen = onDismissKeyboard,
                    onLayout = { vm.setNotesLayout(it) },
                    onGrouping = { vm.setNotesGrouping(it) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NfSquareButton(icon = Icons.Rounded.Add, contentDescription = "New note", onClick = onNewNote, primary = true)
            NfSearchField(
                value = state.searchQuery,
                onValueChange = { vm.setSearchQuery(it) },
                placeholder = "Search notes, tags…",
                modifier = Modifier.weight(1f)
            )
            SortMenuButton(order = state.sortOrder, onOpen = onDismissKeyboard, onSelect = { vm.setSortOrder(it) })
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !collapsed,
            enter = expandVertically(collapseSpec) + fadeIn(tween(220)) + slideInVertically(slideSpec) { -it / 3 },
            exit = shrinkVertically(collapseSpec) + fadeOut(tween(160)) + slideOutVertically(slideSpec) { -it / 3 }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filterActive) {
                    AssistChip(
                        onClick = {
                            onDismissKeyboard()
                            vm.clearFilter()
                        },
                        label = { Text("Clear filter") },
                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        shape = RoundedCornerShape(NfRadius.chip),
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = scheme.primary.copy(alpha = 0.14f),
                            labelColor = scheme.primary,
                            leadingIconContentColor = scheme.primary
                        ),
                        border = null
                    )
                }
                QuickFilter.entries.forEach { filter ->
                    val icon = when (filter) {
                        QuickFilter.PINNED -> Icons.Rounded.PushPin
                        QuickFilter.CHECKLISTS -> Icons.Rounded.CheckBox
                        QuickFilter.ATTACHMENTS -> Icons.Rounded.AttachFile
                        QuickFilter.TRASH -> Icons.Rounded.DeleteOutline
                        QuickFilter.ALL -> null
                    }
                    val chipInteraction = remember { MutableInteractionSource() }
                    val chipSelected = state.quickFilter == filter
                    FilterChip(
                        selected = chipSelected,
                        onClick = {
                            onDismissKeyboard()
                            vm.setQuickFilter(filter)
                        },
                        label = {
                            Text(if (filter == QuickFilter.TRASH && state.trashedNotes.isNotEmpty()) "Trash ${state.trashedNotes.size}" else filter.label)
                        },
                        leadingIcon = icon?.let { ic -> { Icon(ic, contentDescription = null, modifier = Modifier.size(16.dp)) } },
                        shape = RoundedCornerShape(NfRadius.chip),
                        colors = nfFilterChipColors(chipSelected),
                        interactionSource = chipInteraction,
                        modifier = Modifier.nfPressFeedback(chipInteraction, pressedScale = 0.96f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LayoutMenuButton(
    layout: NotesLayout,
    grouping: NoteGrouping,
    onOpen: () -> Unit,
    onLayout: (NotesLayout) -> Unit,
    onGrouping: (NoteGrouping) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        NfSquareButton(icon = layout.icon(), contentDescription = "Layout and grouping", onClick = {
            onOpen()
            open = true
        }, size = 40.dp)
        NfDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            NfMenuHeader("Layout")
            NotesLayout.entries.forEach { option ->
                NfMenuItem(option.label, selected = option == layout, icon = option.icon(), onClick = {
                    onLayout(option)
                    open = false
                })
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline)
            NfMenuHeader("Group by")
            NoteGrouping.entries.forEach { option ->
                NfMenuItem(option.label, selected = option == grouping, icon = option.icon(), onClick = {
                    onGrouping(option)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun SortMenuButton(order: SortOrder, onOpen: () -> Unit, onSelect: (SortOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        NfSquareButton(icon = Icons.Rounded.SwapVert, contentDescription = "Sort: ${sortLabel(order)}", onClick = {
            onOpen()
            open = true
        })
        NfDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            NfMenuHeader("Sort by")
            SortOrder.entries.forEach { option ->
                NfMenuItem(
                    sortLabel(option),
                    selected = option == order,
                    icon = when (option) {
                        SortOrder.UPDATED_AT -> Icons.Rounded.Update
                        SortOrder.CREATED_AT -> Icons.Rounded.Event
                        SortOrder.TITLE -> Icons.Rounded.SortByAlpha
                    },
                    onClick = {
                        onSelect(option)
                        open = false
                    }
                )
            }
        }
    }
}

/** Everything a note card needs besides the note itself. */
class NoteCardActions(
    val darkTheme: Boolean,
    val sections: List<Section>,
    val activeNoteId: String?,
    val vaultUnlocked: Boolean,
    val isTrash: Boolean,
    val now: Instant,
    val resolveUrl: (String?) -> String,
    val onSelect: (String) -> Unit,
    val onRestore: (String) -> Unit,
    val onDelete: (String) -> Unit,
    /** Notes playing their shrink-away exit before being removed. */
    val deletingIds: List<String> = emptyList()
)

private data class LayoutTarget(val kind: LayoutKind, val revealKey: String)

@Composable
private fun NotesListLayout(
    state: LazyListState,
    groups: List<NoteGroup>,
    collapsed: Map<String, Boolean>,
    grouping: NoteGrouping,
    onToggle: (String) -> Unit,
    actions: NoteCardActions,
    bottomClearance: androidx.compose.ui.unit.Dp,
    revealKey: String
) {
    val scrolling = { state.isScrollInProgress }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomClearance + 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        var cardsBefore = 0
        groups.forEach { group ->
            val firstCard = cardsBefore
            val isCollapsed = collapsed[group.key] == true
            if (group.title.isNotEmpty()) {
                val key = "header:${group.key}"
                item(key = key, contentType = "header") {
                    GroupHeader(
                        group,
                        grouping,
                        isCollapsed,
                        onToggle = { onToggle(group.key) },
                        modifier = nfAnimateItem().nfHeaderReveal(key, revealKey, NfReveal.staggerIndex(firstCard), scrolling)
                    )
                }
            }
            if (!isCollapsed) {
                itemsIndexed(group.notes, key = { _, note -> "${group.key}/${note.id}" }, contentType = { _, _ -> "note" }) { i, note ->
                    NoteListCard(
                        note,
                        actions,
                        modifier = nfAnimateItem().nfBubbleReveal(
                            itemKey = "${group.key}/${note.id}",
                            revealKey = revealKey,
                            staggerIndex = NfReveal.staggerIndex(firstCard + i),
                            isScrolling = scrolling,
                            isDeleting = note.id in actions.deletingIds
                        )
                    )
                }
                cardsBefore += group.notes.size
            }
        }
    }
}

@Composable
private fun NotesGridLayout(
    state: LazyStaggeredGridState,
    columns: Int,
    groups: List<NoteGroup>,
    collapsed: Map<String, Boolean>,
    grouping: NoteGrouping,
    onToggle: (String) -> Unit,
    actions: NoteCardActions,
    bottomClearance: androidx.compose.ui.unit.Dp,
    revealKey: String
) {
    val scrolling = { state.isScrollInProgress }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomClearance + 16.dp),
        verticalItemSpacing = 10.dp,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        var cardsBefore = 0
        groups.forEach { group ->
            val firstCard = cardsBefore
            val isCollapsed = collapsed[group.key] == true
            if (group.title.isNotEmpty()) {
                val key = "header:${group.key}"
                item(key = key, contentType = "header", span = StaggeredGridItemSpan.FullLine) {
                    GroupHeader(
                        group,
                        grouping,
                        isCollapsed,
                        onToggle = { onToggle(group.key) },
                        modifier = nfAnimateItem().nfHeaderReveal(key, revealKey, NfReveal.staggerIndex(firstCard), scrolling)
                    )
                }
            }
            if (!isCollapsed) {
                itemsIndexed(group.notes, key = { _, note -> "${group.key}/${note.id}" }, contentType = { _, _ -> "note" }) { i, note ->
                    NoteGridCard(
                        note,
                        columns,
                        actions,
                        modifier = nfAnimateItem().nfBubbleReveal(
                            itemKey = "${group.key}/${note.id}",
                            revealKey = revealKey,
                            staggerIndex = NfReveal.staggerIndex(firstCard + i),
                            isScrolling = scrolling,
                            isDeleting = note.id in actions.deletingIds
                        )
                    )
                }
                cardsBefore += group.notes.size
            }
        }
    }
}

@Composable
private fun NotesTimelineLayout(
    state: LazyListState,
    groups: List<NoteGroup>,
    collapsed: Map<String, Boolean>,
    grouping: NoteGrouping,
    order: SortOrder,
    onToggle: (String) -> Unit,
    actions: NoteCardActions,
    bottomClearance: androidx.compose.ui.unit.Dp,
    revealKey: String
) {
    val railColor = MaterialTheme.colorScheme.outline
    val collapsible = grouping != NoteGrouping.NONE
    val scrolling = { state.isScrollInProgress }
    // The rail starts at the first pill/node instead of the top edge of the list.
    val firstKey = groups.firstOrNull()?.let { g -> if (g.title.isNotEmpty()) "header:${g.key}" else g.notes.firstOrNull()?.let { "${g.key}/${it.id}" } }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 4.dp, bottom = bottomClearance + 16.dp)
    ) {
        var cardsBefore = 0
        groups.forEach { group ->
            val firstCard = cardsBefore
            val isCollapsed = collapsible && collapsed[group.key] == true
            if (group.title.isNotEmpty()) {
                val key = "header:${group.key}"
                item(key = key, contentType = "header") {
                    TimelineGroupPill(
                        group = group,
                        grouping = grouping,
                        collapsible = collapsible,
                        collapsed = isCollapsed,
                        railColor = railColor,
                        first = key == firstKey,
                        onToggle = { onToggle(group.key) },
                        modifier = nfAnimateItem(),
                        pillModifier = Modifier.nfHeaderReveal(key, revealKey, NfReveal.staggerIndex(firstCard), scrolling)
                    )
                }
            }
            if (!isCollapsed) {
                itemsIndexed(group.notes, key = { _, note -> "${group.key}/${note.id}" }, contentType = { _, _ -> "note" }) { i, note ->
                    val key = "${group.key}/${note.id}"
                    TimelineRow(
                        note,
                        order,
                        railColor,
                        actions,
                        first = key == firstKey,
                        modifier = nfAnimateItem(),
                        contentModifier = Modifier.nfBubbleReveal(
                            itemKey = key,
                            revealKey = revealKey,
                            staggerIndex = NfReveal.staggerIndex(firstCard + i),
                            isScrolling = scrolling,
                            isDeleting = note.id in actions.deletingIds
                        )
                    )
                }
                cardsBefore += group.notes.size
            }
        }
    }
}

/** Folder glyph for folders, calendar for months; tags use their `#` prefix instead of an icon. */
private fun groupIcon(group: NoteGroup): ImageVector? = when (group.kind) {
    GroupKind.FOLDER -> if (group.key == "folder:none") Icons.Rounded.FolderOff else Icons.Rounded.Folder
    GroupKind.TAG -> if (group.key == "tag:none") Icons.AutoMirrored.Rounded.LabelOff else null
    GroupKind.MONTH -> if (group.key == "month:none") Icons.Rounded.EventBusy else Icons.Rounded.CalendarMonth
    GroupKind.PINNED -> Icons.Rounded.PushPin
    GroupKind.DAY -> Icons.Rounded.Today
    GroupKind.UNDATED -> Icons.Rounded.EventBusy
    GroupKind.ALL -> Icons.Rounded.ViewStream
}

private fun groupTitle(group: NoteGroup): String =
    if (group.kind == GroupKind.TAG && group.key != "tag:none") "#${group.title}" else group.title

@Composable
private fun CountBadge(count: Int) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(NfRadius.chip))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text("$count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GroupHeader(
    group: NoteGroup,
    grouping: NoteGrouping,
    collapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val rotation by animateFloatAsState(if (collapsed) -90f else 0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "groupChevron")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NfRadius.button))
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            groupIcon(group)?.let { Icon(it, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp)) }
            Text(
                groupTitle(group),
                style = MaterialTheme.typography.titleSmall,
                color = if (group.kind == GroupKind.TAG && group.key != "tag:none") scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            CountBadge(group.notes.size)
        }
        Icon(
            Icons.Rounded.ExpandMore,
            contentDescription = if (collapsed) "Expand $grouping group" else "Collapse group",
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp).rotate(rotation)
        )
    }
}

/** Colored-note background, hairline (accent when selected) and 3 dp left stripe for colored notes. */
@Composable
private fun NoteSurface(
    note: Note,
    actions: NoteCardActions,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val (bg, border) = NoteFlowColors.noteTint(note.color, actions.darkTheme)
    val stripe = NoteFlowColors.noteColorSwatches.firstOrNull { it.first == note.color && note.color != "default" }?.second
    val selected = note.id == actions.activeNoteId
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = { actions.onSelect(note.id) },
        modifier = modifier.nfPressFeedback(interaction).fillMaxWidth(),
        shape = RoundedCornerShape(NfRadius.card),
        color = bg,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) scheme.primary else border),
        interactionSource = interaction
    ) {
        Column(
            modifier = if (stripe != null) Modifier.drawBehind { drawRect(stripe, size = Size(3.dp.toPx(), size.height)) } else Modifier,
            content = content
        )
    }
}

@Composable
private fun NoteFlags(note: Note) {
    if (note.isPinned) Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
    if (note.isLocked) Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(15.dp))
}

@Composable
private fun UpdatedLabel(note: Note, now: Instant) {
    val label = PbTime.relativeLabel(note.updatedAt, now) ?: return
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

@Composable
private fun LockedHint(compact: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NfRadius.chip))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(Icons.Rounded.Lock, contentDescription = null, tint = NoteFlowColors.VaultViolet, modifier = Modifier.size(14.dp))
        Text(
            if (compact) "Locked note" else "Locked note — enter PIN to view",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )
    }
}

@Composable
private fun ProgressChip(note: Note) {
    val (done, total) = note.checklistProgress()
    if (total == 0) return
    NfChip(
        text = "$done/$total",
        icon = Icons.Rounded.CheckBox,
        tint = if (done == total) NoteFlowColors.SuccessGreen else MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun TrashActions(note: Note, actions: NoteCardActions, compact: Boolean) {
    if (!actions.isTrash) return
    if (compact) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            NfIconButton(icon = Icons.Rounded.Restore, contentDescription = "Restore", onClick = { actions.onRestore(note.id) }, size = 34.dp, iconSize = 18.dp)
            NfIconButton(icon = Icons.Rounded.DeleteForever, contentDescription = "Delete forever", tint = MaterialTheme.colorScheme.error, onClick = { actions.onDelete(note.id) }, size = 34.dp, iconSize = 18.dp)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NfSecondaryButton(text = "Restore", icon = Icons.Rounded.Restore, onClick = { actions.onRestore(note.id) }, height = 36.dp, modifier = Modifier.weight(1f))
            NfSecondaryButton(
                text = "Delete",
                icon = Icons.Rounded.DeleteForever,
                tint = MaterialTheme.colorScheme.error,
                onClick = { actions.onDelete(note.id) },
                height = 36.dp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun NoteListCard(note: Note, actions: NoteCardActions, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val lockedHidden = note.isLocked && !actions.vaultUnlocked
    val section = actions.sections.firstOrNull { it.id == note.sectionId }
    val firstPhoto = if (lockedHidden) null else note.firstPhotoUrl()
    val excerpt = if (lockedHidden) "" else note.plainTextSummary()
    val (_, total) = if (lockedHidden) 0 to 0 else note.checklistProgress()

    NoteSurface(note, actions, modifier) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        NoteFlags(note)
                        Text(note.title.ifBlank { "Untitled Note" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    UpdatedLabel(note, actions.now)
                }
                if (!firstPhoto.isNullOrBlank()) {
                    AsyncImage(
                        model = actions.resolveUrl(firstPhoto),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(NfRadius.chip))
                    )
                }
            }
            if (lockedHidden) {
                LockedHint(compact = false)
            } else if (excerpt.isNotBlank()) {
                Text(excerpt, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!lockedHidden && (total > 0 || note.tags.isNotEmpty() || section != null)) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProgressChip(note)
                    if (section != null) NfChip(text = section.name, icon = Icons.Rounded.Folder)
                    note.tags.take(3).forEach { tag -> NfChip(text = "#$tag") }
                }
            }
            TrashActions(note, actions, compact = false)
        }
    }
}

@Composable
private fun NoteGridCard(note: Note, columns: Int, actions: NoteCardActions, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val compact = columns >= 3
    val lockedHidden = note.isLocked && !actions.vaultUnlocked
    val photo = if (lockedHidden) null else note.firstPhotoUrl()
    val excerpt = if (lockedHidden) "" else note.plainTextSummary()

    NoteSurface(note, actions, modifier) {
        if (!photo.isNullOrBlank()) {
            AsyncImage(
                model = actions.resolveUrl(photo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
            )
        }
        Column(modifier = Modifier.padding(if (compact) 10.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (note.isPinned || note.isLocked) {
                    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) { NoteFlags(note) }
                }
                Text(
                    note.title.ifBlank { "Untitled Note" },
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (lockedHidden) {
                LockedHint(compact = compact)
            } else if (excerpt.isNotBlank()) {
                Text(
                    excerpt,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = if (compact) 3 else 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!lockedHidden) {
                val firstTag = note.tags.firstOrNull()
                val (_, total) = note.checklistProgress()
                if (total > 0 || (!compact && firstTag != null)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        ProgressChip(note)
                        if (!compact && firstTag != null) NfChip(text = "#$firstTag", modifier = Modifier.weight(1f, fill = false))
                    }
                }
            }
            UpdatedLabel(note, actions.now)
            TrashActions(note, actions, compact = true)
        }
    }
}

private const val RAIL_CENTER_DP = 14

@Composable
private fun TimelineRow(
    note: Note,
    order: SortOrder,
    railColor: Color,
    actions: NoteCardActions,
    first: Boolean,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val canvas = scheme.background
    val swatch = NoteFlowColors.noteColorSwatches.firstOrNull { it.first == note.color && note.color != "default" }?.second ?: scheme.primary
    val caption = PbTime.timelineCaption(if (order == SortOrder.CREATED_AT) note.createdAt else note.updatedAt, actions.now)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val x = RAIL_CENTER_DP.dp.toPx()
                val top = if (first) 12.dp.toPx() else 0f
                drawLine(railColor, Offset(x, top), Offset(x, size.height), strokeWidth = 2.dp.toPx())
            }
    ) {
        // The rail stays put; only the node and the card take part in the reveal.
        Box(modifier = contentModifier.width((RAIL_CENTER_DP * 2).dp).padding(top = 2.dp), contentAlignment = Alignment.TopCenter) {
            if (note.isPinned) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(canvas),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = scheme.primary, modifier = Modifier.size(14.dp))
                }
            } else {
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(canvas)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(swatch)
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .then(contentModifier)
                .padding(start = 6.dp, bottom = 14.dp)
        ) {
            if (caption != null) {
                Text(caption, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
            }
            TimelineCard(note, actions)
        }
    }
}

@Composable
private fun TimelineCard(note: Note, actions: NoteCardActions) {
    val scheme = MaterialTheme.colorScheme
    val lockedHidden = note.isLocked && !actions.vaultUnlocked
    val photo = if (lockedHidden) null else note.firstPhotoUrl()
    val excerpt = if (lockedHidden) "" else note.plainTextSummary()
    NoteSurface(note, actions) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        NoteFlags(note)
                        Text(note.title.ifBlank { "Untitled Note" }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (lockedHidden) {
                        LockedHint(compact = false)
                    } else if (excerpt.isNotBlank()) {
                        Text(excerpt, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!photo.isNullOrBlank()) {
                    AsyncImage(
                        model = actions.resolveUrl(photo),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(NfRadius.chip))
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!lockedHidden) {
                        ProgressChip(note)
                        note.tags.take(2).forEach { tag -> NfChip(text = "#$tag") }
                    }
                }
                UpdatedLabel(note, actions.now)
            }
            TrashActions(note, actions, compact = false)
        }
    }
}

/** Group header / day separator rendered as a pill sitting on the timeline rail. */
@Composable
private fun TimelineGroupPill(
    group: NoteGroup,
    grouping: NoteGrouping,
    collapsible: Boolean,
    collapsed: Boolean,
    railColor: Color,
    first: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    pillModifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val rotation by animateFloatAsState(if (collapsed) -90f else 0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "pillChevron")
    val isDay = group.kind == GroupKind.DAY || group.kind == GroupKind.PINNED || group.kind == GroupKind.UNDATED
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val x = RAIL_CENTER_DP.dp.toPx()
                val top = if (first) (size.height - 6.dp.toPx()) / 2f else 0f
                drawLine(railColor, Offset(x, top), Offset(x, size.height), strokeWidth = 2.dp.toPx())
            }
            .padding(top = 4.dp, bottom = 10.dp)
    ) {
        Surface(
            onClick = onToggle,
            enabled = collapsible,
            shape = RoundedCornerShape(50),
            color = if (isDay) scheme.primary.copy(alpha = 0.12f).compositeOverCanvas(scheme.background) else scheme.surface,
            border = BorderStroke(1.dp, if (isDay) scheme.primary.copy(alpha = 0.25f) else scheme.outline),
            modifier = pillModifier.padding(start = 2.dp)
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = if (collapsible) 8.dp else 12.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                groupIcon(group)?.let { Icon(it, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(15.dp)) }
                Text(
                    groupTitle(group),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isDay || group.kind == GroupKind.TAG && group.key != "tag:none") scheme.primary else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isDay) CountBadge(group.notes.size)
                if (collapsible) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = if (collapsed) "Expand $grouping group" else "Collapse group",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp).rotate(rotation)
                    )
                }
            }
        }
    }
}

/** Opaque version of a translucent tint so the rail line doesn't show through the pill. */
private fun Color.compositeOverCanvas(canvas: Color): Color {
    val a = alpha
    return Color(
        red = red * a + canvas.red * (1 - a),
        green = green * a + canvas.green * (1 - a),
        blue = blue * a + canvas.blue * (1 - a),
        alpha = 1f
    )
}
