package com.noteflow.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.noteflow.app.data.NoteFlowTab
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.LocalShellHaze
import com.noteflow.app.ui.screens.*
import com.noteflow.app.ui.theme.NoteFlowColors
import com.noteflow.app.ui.theme.ThemeMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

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
        if (!msg.isNullOrBlank() && state.isAuthenticated) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            vm.clearMessages()
        }
    }

    if (!state.isAuthenticated) {
        AuthScreen(
            state = state,
            onLogin = { u, p -> vm.login(u, p) },
            onRegister = { u, e, p -> vm.register(u, e, p) },
            onUpdateServer = { vm.updateServerUrl(it) }
        )
        return
    }

    val isTablet = widthSizeClass != WindowWidthSizeClass.Compact
    val destinations = remember {
        listOf(
            FloatingNavItem(NoteFlowTab.NOTES, "Notes", Icons.Rounded.StickyNote2, Icons.Outlined.StickyNote2),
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

    val navState = remember { FloatingNavState() }
    val navScroll = rememberFloatingNavScrollConnection(navState)
    LaunchedEffect(state.activeTab) { navState.minimized = false }

    val primary = MaterialTheme.colorScheme.primary
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant

    val openNoteForEdit: (String) -> Unit = { id -> vm.setActiveNote(id) }

    val contentBody: @Composable (Modifier) -> Unit = { mod ->
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            AnimatedContent(
                targetState = state.activeTab,
                modifier = mod,
                transitionSpec = {
                    val fromIdx = destinations.indexOfFirst { it.tab == initialState }.coerceAtLeast(0)
                    val toIdx = destinations.indexOfFirst { it.tab == targetState }.coerceAtLeast(0)
                    val dir = if (toIdx >= fromIdx) 1 else -1
                    val specInt = tween<androidx.compose.ui.unit.IntOffset>(240, easing = FastOutSlowInEasing)
                    (slideInHorizontally(specInt) { it / 6 * dir } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(specInt) { -it / 6 * dir } + fadeOut(tween(150)))
                },
                label = "noteflowTabTransition"
            ) { tab ->
                when (tab) {
                    NoteFlowTab.NOTES -> NotesListScreen(state = state, vm = vm, darkTheme = darkTheme, onSelectNote = openNoteForEdit)
                    NoteFlowTab.FOLDERS -> FoldersScreen(state = state, vm = vm)
                    NoteFlowTab.TAGS -> TagsScreen(state = state, vm = vm)
                    NoteFlowTab.LOCKED -> LockedVaultScreen(
                        state = state,
                        vm = vm,
                        darkTheme = darkTheme,
                        onSelectNote = openNoteForEdit,
                        onRequestUnlock = { showPinUnlock = true },
                        onRequestPinSetup = { pinSetupCallback = null; showPinSetup = true },
                        onRequestBiometric = onRequestBiometric
                    )
                    NoteFlowTab.SETTINGS -> SettingsScreen(
                        state = state,
                        vm = vm,
                        onRequestPinSetup = { pinSetupCallback = null; showPinSetup = true }
                    )
                }
            }
        }
    }

    val snackbar: @Composable (Modifier) -> Unit = { mod ->
        SnackbarHost(snackbarHostState, modifier = mod) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(14.dp),
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface
            )
        }
    }

    if (isTablet) {
        Row(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            NavigationRail(
                containerColor = chromeBg,
                modifier = Modifier.fillMaxHeight().systemBarsPadding()
            ) {
                Spacer(Modifier.height(12.dp))
                FloatingActionButton(
                    onClick = { vm.createNote() },
                    containerColor = primary,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "New note")
                }
                Spacer(Modifier.weight(1f))
                destinations.forEach { dest ->
                    val active = state.activeTab == dest.tab
                    val badge = badges[dest.tab] ?: 0
                    NavigationRailItem(
                        selected = active,
                        onClick = { vm.selectTab(dest.tab) },
                        icon = {
                            BadgedBox(badge = {
                                if (badge > 0) Badge(containerColor = NoteFlowColors.DangerRed) { Text("$badge") }
                            }) {
                                Icon(if (active) dest.selectedIcon else dest.unselectedIcon, contentDescription = dest.label)
                            }
                        },
                        label = {
                            Text(dest.label, style = MaterialTheme.typography.labelSmall, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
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

            if (state.activeTab == NoteFlowTab.SETTINGS) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    CompositionLocalProvider(LocalBottomBarClearance provides 20.dp) {
                        contentBody(Modifier.fillMaxSize())
                    }
                    snackbar(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
                }
            } else {
                Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                    CompositionLocalProvider(LocalBottomBarClearance provides 20.dp) {
                        contentBody(Modifier.fillMaxSize())
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val active = state.activeNote
                    if (active != null && active.deletedAt == null) {
                        NoteEditorScreen(
                            note = active,
                            state = state,
                            vm = vm,
                            darkTheme = darkTheme,
                            showBackButton = false,
                            onBack = {},
                            onRequestUnlock = { showPinUnlock = true },
                            onRequestPinSetup = { cb -> pinSetupCallback = cb; showPinSetup = true },
                            onPickPhoto = onPickPhoto,
                            onPickFile = onPickFile
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.EditNote, contentDescription = null, tint = primary, modifier = Modifier.size(48.dp))
                                Text("Select a note or tap + to write", style = MaterialTheme.typography.titleMedium, color = subtle)
                            }
                        }
                    }
                    snackbar(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
                }
            }
        }
    } else {
        // Phone shell with Sanka Haze frosted glass FloatingNavBar
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val editingNote = state.activeNote?.takeIf { it.deletedAt == null }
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

            // Quick-Add Floating Action Button above the glass tab bar
            AnimatedVisibility(
                visible = editingNote == null && state.activeTab != NoteFlowTab.SETTINGS,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 18.dp, bottom = FloatingNavBarHeight + FloatingNavBarBottomMargin + 16.dp)
            ) {
                FloatingActionButton(
                    onClick = { vm.createNote(locked = state.activeTab == NoteFlowTab.LOCKED) },
                    shape = CircleShape,
                    containerColor = primary,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "New note")
                }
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

            // Full-screen Note Editor overlay on phones
            AnimatedVisibility(
                visible = editingNote != null,
                enter = slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
                exit = slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(150))
            ) {
                editingNote?.let { note ->
                    BackHandler { vm.setActiveNote(null) }
                    CompositionLocalProvider(LocalShellHaze provides shellHaze) {
                        NoteEditorScreen(
                            note = note,
                            state = state,
                            vm = vm,
                            darkTheme = darkTheme,
                            showBackButton = true,
                            onBack = { vm.setActiveNote(null) },
                            onRequestUnlock = { showPinUnlock = true },
                            onRequestPinSetup = { cb -> pinSetupCallback = cb; showPinSetup = true },
                            onPickPhoto = onPickPhoto,
                            onPickFile = onPickFile
                        )
                    }
                }
            }

            snackbar(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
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
