package com.noteflow.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noteflow.app.R
import com.noteflow.app.data.NoteFlowTab
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.NoteFlowViewModel
import com.noteflow.app.ui.components.LocalShellHaze
import com.noteflow.app.ui.components.NfEmptyState
import com.noteflow.app.ui.components.NfFab
import com.noteflow.app.ui.components.NfRadius
import com.noteflow.app.ui.screens.*
import com.noteflow.app.ui.theme.NoteFlowColors
import com.noteflow.app.ui.theme.ThemeMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.delay

@Composable
fun NoteFlowAppShell(
    state: NoteFlowUiState,
    vm: NoteFlowViewModel,
    widthSizeClass: WindowWidthSizeClass,
    onRequestBiometric: () -> Unit,
    onPickPhoto: (String) -> Unit,
    onPickFile: (String) -> Unit
) {
    val darkTheme = when (state.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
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

    val navState = remember { FloatingNavState() }
    val navScroll = rememberFloatingNavScrollConnection(navState)
    LaunchedEffect(state.activeTab) { navState.minimized = false }

    val primary = MaterialTheme.colorScheme.primary
    val openNote: (String) -> Unit = { id -> vm.setActiveNote(id) }
    val requestPinSetup: ((() -> Unit)?) -> Unit = { cb ->
        pinSetupCallback = cb
        showPinSetup = true
    }

    val contentBody: @Composable (Modifier) -> Unit = { mod ->
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            AnimatedContent(
                targetState = state.activeTab,
                modifier = mod,
                transitionSpec = {
                    val fromIdx = destinations.indexOfFirst { it.tab == initialState }.coerceAtLeast(0)
                    val toIdx = destinations.indexOfFirst { it.tab == targetState }.coerceAtLeast(0)
                    val dir = if (toIdx >= fromIdx) 1 else -1
                    val slide = tween<IntOffset>(260, easing = FastOutSlowInEasing)
                    (slideInHorizontally(slide) { it / 7 * dir } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(slide) { -it / 7 * dir } + fadeOut(tween(140)))
                },
                label = "noteflowTabTransition"
            ) { tab ->
                when (tab) {
                    NoteFlowTab.NOTES -> NotesListScreen(state = state, vm = vm, darkTheme = darkTheme, onSelectNote = openNote)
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

    val editor: @Composable (showBack: Boolean) -> Unit = { showBack ->
        val note = state.activeNote?.takeIf { it.deletedAt == null }
        if (note != null) {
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
                    onPickFile = onPickFile
                )
            }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (isTablet) {
            Row(Modifier.fillMaxSize()) {
                NoteFlowRail(
                    items = destinations,
                    activeTab = state.activeTab,
                    badges = badges,
                    darkTheme = darkTheme,
                    onSelect = { vm.selectTab(it) },
                    onNew = { vm.createNote(locked = state.activeTab == NoteFlowTab.LOCKED && state.pinUnlocked) }
                )
                Box(Modifier.fillMaxHeight().width(1.dp).background(MaterialTheme.colorScheme.outline))
                if (state.activeTab == NoteFlowTab.SETTINGS) {
                    CompositionLocalProvider(LocalBottomBarClearance provides 20.dp) {
                        contentBody(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    CompositionLocalProvider(LocalBottomBarClearance provides 20.dp) {
                        contentBody(Modifier.width(360.dp).fillMaxHeight())
                    }
                    Box(Modifier.fillMaxHeight().width(1.dp).background(MaterialTheme.colorScheme.outline))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (state.activeNote?.takeIf { it.deletedAt == null } != null) {
                            editor(false)
                        } else {
                            Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) {
                                NfEmptyState(
                                    icon = Icons.Rounded.EditNote,
                                    title = "Capture anything instantly",
                                    body = "Pick a note on the left or start a fresh note, checklist, or photo collection.",
                                    actionLabel = "New note",
                                    onAction = { vm.createNote() },
                                    modifier = Modifier.widthIn(max = 420.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val editingNote = state.activeNote?.takeIf { it.deletedAt == null }
            val shellHaze = remember { HazeState() }
            val clearance = navInset + FloatingNavBarHeight + FloatingNavBarBottomMargin + 12.dp
            val fabLift by animateDpAsState(
                targetValue = if (navState.minimized) 62.dp else 76.dp,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                label = "fabLift"
            )

            Box(Modifier.fillMaxSize().nestedScroll(navScroll)) {
                CompositionLocalProvider(
                    LocalFloatingNav provides navState,
                    LocalBottomBarClearance provides clearance
                ) {
                    contentBody(Modifier.fillMaxSize().haze(shellHaze))
                }

                AnimatedVisibility(
                    visible = editingNote == null && state.activeTab != NoteFlowTab.SETTINGS,
                    enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = 500f), initialScale = 0.4f) + fadeIn(),
                    exit = scaleOut(tween(160), targetScale = 0.4f) + fadeOut(tween(120)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 18.dp, bottom = fabLift)
                ) {
                    NfFab(onClick = { vm.createNote(locked = state.activeTab == NoteFlowTab.LOCKED && state.pinUnlocked) })
                }

                AnimatedVisibility(
                    visible = editingNote == null,
                    enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(),
                    exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(160)),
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

                AnimatedVisibility(
                    visible = editingNote != null,
                    enter = slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
                    exit = slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(150))
                ) {
                    BackHandler { vm.setActiveNote(null) }
                    CompositionLocalProvider(LocalShellHaze provides shellHaze) {
                        editor(true)
                    }
                }
            }
        }

        NoteFlowBanner(
            message = state.errorMessage ?: state.bannerMessage,
            isError = state.errorMessage != null,
            onDismiss = { vm.clearMessages() },
            modifier = Modifier.align(Alignment.TopCenter)
        )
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

/** Tablet rail with a spring-sliding active indicator (matches the web desktop rail and iPad shell). */
@Composable
private fun NoteFlowRail(
    items: List<FloatingNavItem>,
    activeTab: NoteFlowTab,
    badges: Map<NoteFlowTab, Int>,
    darkTheme: Boolean,
    onSelect: (NoteFlowTab) -> Unit,
    onNew: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val itemHeight = 58.dp
    val gap = 6.dp
    val index = items.indexOfFirst { it.tab == activeTab }.coerceAtLeast(0)
    val indicatorY by animateDpAsState(
        targetValue = (itemHeight + gap) * index,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "railIndicator"
    )
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(84.dp)
            .background(if (darkTheme) NoteFlowColors.ChromeDark else NoteFlowColors.SurfaceLight)
            .systemBarsPadding()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.noteflow_logo), contentDescription = "NoteFlow", modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(16.dp))
        NfFab(onClick = onNew, size = 44.dp)
        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth().padding(horizontal = 9.dp)) {
            Box(
                Modifier
                    .offset(y = indicatorY)
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clip(RoundedCornerShape(NfRadius.lg))
                    .background(primary.copy(alpha = 0.14f))
            )
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                items.forEach { item ->
                    val selected = item.tab == activeTab
                    val tint by animateColorAsState(if (selected) primary else muted, label = "railTint")
                    val badge = badges[item.tab] ?: 0
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight)
                            .clip(RoundedCornerShape(NfRadius.lg))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(item.tab) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box {
                            Icon(
                                if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(22.dp)
                            )
                            if (badge > 0) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 9.dp, y = (-5).dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(NoteFlowColors.DangerRed)
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text(if (badge > 99) "99+" else "$badge", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            item.label,
                            fontSize = 11.sp,
                            color = tint,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

/** Themed top toast that replaces the Material Snackbar. */
@Composable
private fun NoteFlowBanner(message: String?, isError: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    if (message != null) shown = message to isError
    LaunchedEffect(message) {
        if (message != null) {
            delay(2800)
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = message != null,
        enter = slideInVertically(spring(dampingRatio = 0.7f, stiffness = 500f)) { -it } + fadeIn(),
        exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160)),
        modifier = modifier.statusBarsPadding().padding(top = 8.dp, start = 16.dp, end = 16.dp)
    ) {
        val (text, error) = shown ?: ("" to false)
        val bg = if (error) NoteFlowColors.DangerRed else MaterialTheme.colorScheme.primary
        Row(
            modifier = Modifier
                .shadow(10.dp, RoundedCornerShape(NfRadius.lg), spotColor = bg)
                .clip(RoundedCornerShape(NfRadius.lg))
                .background(bg)
                .clickable { onDismiss() }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(if (error) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}
