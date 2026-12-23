package com.noteflow.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.noteflow.app.R
import com.noteflow.app.data.Note
import com.noteflow.app.data.NoteFlowTab
import com.noteflow.app.data.NotesLayout
import com.noteflow.app.data.ViewerPhoto
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.LocalShellHaze
import com.noteflow.app.ui.components.NfEmptyState
import com.noteflow.app.ui.components.NfMotion
import com.noteflow.app.ui.components.NfSnackbarHost
import com.noteflow.app.ui.components.nfPressFeedback
import com.noteflow.app.ui.screens.*
import com.noteflow.app.ui.theme.NoteFlowColors
import com.noteflow.app.ui.theme.ThemeMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlin.math.roundToInt

@Composable
fun NoteFlowAppShell(
    state: NoteFlowUiState,
    vm: NoteFlowViewModel,
    widthSizeClass: WindowWidthSizeClass,
    onRequestBiometric: () -> Unit,
    onPickPhoto: (String) -> Unit,
    onPickFile: (String) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val darkTheme = when (state.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val chromeBg = if (darkTheme) NoteFlowColors.ChromeDark else NoteFlowColors.SurfaceLight

    LaunchedEffect(state.errorMessage, state.bannerMessage, state.isAuthenticated) {
        val msg = state.errorMessage ?: state.bannerMessage
        // Signed-out screens show messages inline; only the signed-in shell has a snackbar host.
        if (!msg.isNullOrBlank() && state.isAuthenticated) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            vm.clearMessages()
        }
    }

    // Sign-in: the auth screen fades and scales down to 0.98 while the shell fades in; sign-out reverses.
    AnimatedContent(
        targetState = state.isAuthenticated,
        transitionSpec = {
            val fadeInSpec = tween<Float>(280, delayMillis = 60, easing = FastOutSlowInEasing)
            if (targetState) {
                fadeIn(fadeInSpec) togetherWith (fadeOut(tween(200)) + scaleOut(tween(220), targetScale = 0.98f))
            } else {
                (fadeIn(fadeInSpec) + scaleIn(tween(280, delayMillis = 60, easing = FastOutSlowInEasing), initialScale = 0.98f)) togetherWith fadeOut(tween(200))
            }
        },
        label = "authToShell"
    ) { authenticated ->
        if (!authenticated) {
            AuthScreen(
                state = state,
                onLogin = { u, p -> vm.login(u, p) },
                onRegister = { u, e, p -> vm.register(u, e, p) },
                onUseCloud = { vm.useCloudServer() },
                onConnectCustom = { vm.connectCustomServer(it) },
                onClearServerCheck = { vm.clearServerCheck() }
            )
        } else {
            SignedInShell(
                state = state,
                vm = vm,
                widthSizeClass = widthSizeClass,
                darkTheme = darkTheme,
                chromeBg = chromeBg,
                snackbarHostState = snackbarHostState,
                onRequestBiometric = onRequestBiometric,
                onPickPhoto = onPickPhoto,
                onPickFile = onPickFile
            )
        }
    }
}

@Composable
private fun SignedInShell(
    state: NoteFlowUiState,
    vm: NoteFlowViewModel,
    widthSizeClass: WindowWidthSizeClass,
    darkTheme: Boolean,
    chromeBg: androidx.compose.ui.graphics.Color,
    snackbarHostState: SnackbarHostState,
    onRequestBiometric: () -> Unit,
    onPickPhoto: (String) -> Unit,
    onPickFile: (String) -> Unit
) {
    val isTablet = widthSizeClass != WindowWidthSizeClass.Compact
    val destinations = remember {
        listOf(
            FloatingNavItem(NoteFlowTab.NOTES, "Notes", Icons.AutoMirrored.Rounded.StickyNote2, Icons.AutoMirrored.Outlined.StickyNote2),
            FloatingNavItem(NoteFlowTab.FOLDERS, "Folders", Icons.Rounded.Folder, Icons.Outlined.Folder),
            FloatingNavItem(NoteFlowTab.TAGS, "Tags", Icons.Rounded.Tag, Icons.Outlined.Tag),
            FloatingNavItem(NoteFlowTab.LOCKED, "Locked", Icons.Rounded.Lock, Icons.Outlined.Lock),
            FloatingNavItem(NoteFlowTab.SETTINGS, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
        )
    }
    val badges = mapOf(
        NoteFlowTab.LOCKED to if (!state.pinUnlocked && state.lockedNotes.isNotEmpty()) state.lockedNotes.size else 0
    )

    var showPinUnlock by remember { mutableStateOf(false) }
    var pinSetupCallback by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showPinSetup by remember { mutableStateOf(false) }

    var viewerRequest by remember { mutableStateOf<PhotoViewerRequest?>(null) }
    val openPhotos: (List<ViewerPhoto>, Int) -> Unit = { photos, index ->
        if (photos.isNotEmpty()) viewerRequest = PhotoViewerRequest(photos, index)
    }

    val navState = remember { FloatingNavState() }
    val navScroll = rememberFloatingNavScrollConnection(navState)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.activeTab) {
        navState.minimized = false
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    val openNote: (String) -> Unit = { id -> vm.setActiveNote(id) }
    val newNote: () -> Unit = { vm.createNote(locked = state.activeTab == NoteFlowTab.LOCKED && state.pinUnlocked) }
    val requestPinSetup: ((() -> Unit)?) -> Unit = { cb ->
        pinSetupCallback = cb
        showPinSetup = true
    }

    val tabShiftPx = with(LocalDensity.current) { 24.dp.roundToPx() }
    val paneLiftPx = with(LocalDensity.current) { 12.dp.roundToPx() }

    // The incoming tab fades in and slides 24 dp from the side of the tapped tab; the outgoing one just fades.
    val contentBody: @Composable (Modifier) -> Unit = { mod ->
        // Text outside a Surface would otherwise default to black, which is unreadable in dark mode.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            AnimatedContent(
                targetState = state.activeTab,
                modifier = mod,
                transitionSpec = {
                    val fromIdx = destinations.indexOfFirst { it.tab == initialState }.coerceAtLeast(0)
                    val toIdx = destinations.indexOfFirst { it.tab == targetState }.coerceAtLeast(0)
                    val dir = if (toIdx >= fromIdx) 1 else -1
                    (slideInHorizontally(NfMotion.snappy(IntOffset.VisibilityThreshold)) { tabShiftPx * dir } + fadeIn(tween(240, easing = FastOutSlowInEasing))) togetherWith
                        fadeOut(tween(NfMotion.EXIT_MS))
                },
                label = "noteflowTabTransition"
            ) { tab ->
                when (tab) {
                    NoteFlowTab.NOTES -> NotesListScreen(state = state, vm = vm, darkTheme = darkTheme, onSelectNote = openNote, onNewNote = { vm.createNote() })
                    NoteFlowTab.FOLDERS -> FoldersScreen(state = state, vm = vm)
                    NoteFlowTab.TAGS -> TagsScreen(state = state, vm = vm)
                    NoteFlowTab.LOCKED -> LockedVaultScreen(
                        state = state,
                        vm = vm,
                        darkTheme = darkTheme,
                        onSelectNote = openNote,
                        onRequestUnlock = { showPinUnlock = true },
                        onRequestPinSetup = { requestPinSetup(null) },
                        onRequestBiometric = onRequestBiometric
                    )
                    NoteFlowTab.SETTINGS -> SettingsScreen(state = state, vm = vm, onRequestPinSetup = { requestPinSetup(null) })
                }
            }
        }
    }

    val editor: @Composable (note: Note, showBack: Boolean) -> Unit = { note, showBack ->
        key(note.id) {
            NoteEditorScreen(
                note = note,
                state = state,
                vm = vm,
                darkTheme = darkTheme,
                showBackButton = showBack,
                onBack = { vm.setActiveNote(null) },
                onRequestUnlock = { showPinUnlock = true },
                onRequestPinSetup = { cb -> requestPinSetup(cb) },
                onPickPhoto = onPickPhoto,
                onPickFile = onPickFile,
                onOpenPhotos = openPhotos
            )
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant
    val snackbar: @Composable (Modifier) -> Unit = { mod ->
        NfSnackbarHost(snackbarHostState, modifier = mod) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(14.dp),
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface
            )
        }
    }
    val editingNote = state.activeNote?.takeIf { it.deletedAt == null }
    // Exiting editors keep rendering their (possibly just trashed) note while they animate away.
    val noteById: (String?) -> Note? = { id -> id?.let { nid -> state.notes.firstOrNull { it.id == nid } } }

    Box(Modifier.fillMaxSize()) {
        if (isTablet) {
            // The list pane widens for the grid layouts so cards keep a comfortable width.
            val listPaneWidth by animateDpAsState(
                targetValue = when {
                    state.activeTab != NoteFlowTab.NOTES -> 360.dp
                    state.notesLayout == NotesLayout.GRID2 -> 480.dp
                    state.notesLayout == NotesLayout.GRID3 -> 600.dp
                    else -> 360.dp
                },
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "listPaneWidth"
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                NavigationRail(
                    containerColor = chromeBg,
                    modifier = Modifier.fillMaxHeight().systemBarsPadding(),
                    header = {
                        Image(
                            painter = painterResource(R.drawable.noteflow_logo),
                            contentDescription = "NoteFlow",
                            modifier = Modifier.padding(top = 8.dp).size(36.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        FloatingActionButton(
                            onClick = newNote,
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = RoundedCornerShape(14.dp),
                            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "New note")
                        }
                    }
                ) {
                    Spacer(Modifier.weight(1f))
                    destinations.forEach { dest ->
                        val active = state.activeTab == dest.tab
                        val badge = badges[dest.tab] ?: 0
                        val railInteraction = remember { MutableInteractionSource() }
                        NavigationRailItem(
                            selected = active,
                            onClick = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                vm.selectTab(dest.tab)
                            },
                            interactionSource = railInteraction,
                            modifier = Modifier.nfPressFeedback(railInteraction, pressedScale = 0.96f),
                            icon = {
                                BadgedBox(badge = {
                                    if (badge > 0) Badge(containerColor = NoteFlowColors.DangerRed) { Text(if (badge > 99) "99+" else badge.toString()) }
                                }) {
                                    Icon(if (active) dest.selectedIcon else dest.unselectedIcon, contentDescription = dest.label)
                                }
                            },
                            label = {
                                Text(
                                    dest.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = primary,
                                selectedTextColor = primary,
                                indicatorColor = primary.copy(alpha = 0.14f),
                                unselectedIconColor = subtle,
                                unselectedTextColor = subtle
                            )
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    CompositionLocalProvider(
                        LocalBottomBarClearance provides WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp
                    ) {
                        if (state.activeTab == NoteFlowTab.SETTINGS) {
                            contentBody(Modifier.fillMaxSize())
                        } else {
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                // Keep room for the editor on medium widths.
                                val paneWidth = minOf(listPaneWidth, maxOf(320.dp, maxWidth * 0.6f))
                                Row(Modifier.fillMaxSize()) {
                                    contentBody(Modifier.width(paneWidth).fillMaxHeight())
                                    VerticalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp)
                                    Box(Modifier.weight(1f).fillMaxHeight()) {
                                        // Selecting another note cross-fades the pane and lifts the new editor 12 dp.
                                        AnimatedContent(
                                            targetState = editingNote?.id,
                                            transitionSpec = {
                                                (fadeIn(tween(220, easing = FastOutSlowInEasing)) + slideInVertically(NfMotion.snappy(IntOffset.VisibilityThreshold)) { paneLiftPx }) togetherWith
                                                    fadeOut(tween(NfMotion.EXIT_MS)) using null
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                            label = "editorPane"
                                        ) { noteId ->
                                            val note = noteById(noteId)
                                            if (note != null) {
                                                editor(note, false)
                                            } else {
                                                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                                                    NfEmptyState(
                                                        icon = Icons.Rounded.EditNote,
                                                        title = "Capture anything instantly",
                                                        body = "Pick a note on the left or start a fresh note, checklist, or photo collection.",
                                                        actionLabel = "New note",
                                                        onAction = newNote,
                                                        modifier = Modifier.widthIn(max = 420.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    snackbar(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
                }
            }
        } else {
            // Floating glass tab bar that minimizes on scroll down and restores on scroll up.
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val shellHaze = remember { HazeState() }
            val clearance = navInset + FloatingNavBarHeight + FloatingNavBarBottomMargin + 12.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .nestedScroll(navScroll)
            ) {
                CompositionLocalProvider(
                    LocalFloatingNav provides navState,
                    LocalBottomBarClearance provides clearance
                ) {
                    contentBody(Modifier.fillMaxSize().haze(shellHaze))
                }
                AnimatedVisibility(
                    visible = editingNote == null,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    CompositionLocalProvider(LocalShellHaze provides shellHaze) {
                        NoteFlowFloatingNavBar(
                            items = destinations,
                            badges = badges,
                            activeTab = state.activeTab,
                            minimized = navState.minimized,
                            darkTheme = darkTheme,
                            onSelect = { tab ->
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                if (tab == state.activeTab) navState.minimized = false else vm.selectTab(tab)
                            },
                            onExpand = { navState.minimized = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = FloatingNavBarBottomMargin)
                        )
                    }
                }
                // Push: the editor slides in 30 % from the right while fading in; pop reverses it.
                AnimatedContent(
                    targetState = editingNote?.id,
                    transitionSpec = {
                        val slide = tween<IntOffset>(280, easing = FastOutSlowInEasing)
                        val enter = if (targetState != null) {
                            slideInHorizontally(slide) { (it * 0.3f).roundToInt() } + fadeIn(tween(280, easing = FastOutSlowInEasing))
                        } else {
                            EnterTransition.None
                        }
                        val exit = if (initialState != null) {
                            slideOutHorizontally(slide) { (it * 0.3f).roundToInt() } + fadeOut(tween(240, easing = FastOutSlowInEasing))
                        } else {
                            ExitTransition.None
                        }
                        enter togetherWith exit using null
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "editorPush"
                ) { noteId ->
                    val note = noteById(noteId)
                    if (note != null) {
                        BackHandler(enabled = noteId == editingNote?.id) { vm.setActiveNote(null) }
                        CompositionLocalProvider(LocalShellHaze provides shellHaze) {
                            editor(note, true)
                        }
                    }
                }
                snackbar(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
            }
        }

        viewerRequest?.let { request ->
            PhotoViewerOverlay(request = request, onDismiss = { viewerRequest = null })
        }
    }

    if (showPinUnlock) {
        PinDialog(
            isSetup = false,
            expectedLength = state.pinCodeLength ?: 4,
            onSubmit = { pin -> vm.unlockWithPin(pin) },
            onDismiss = { showPinUnlock = false }
        )
    }

    if (showPinSetup) {
        PinDialog(
            isSetup = true,
            expectedLength = state.pinCodeLength ?: 4,
            onSubmit = { pin ->
                val cb = pinSetupCallback
                vm.setPinCode(pin) { cb?.invoke() }
                true
            },
            onDismiss = { showPinSetup = false }
        )
    }
}
