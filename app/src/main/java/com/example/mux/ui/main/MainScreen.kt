package com.example.mux.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.window.core.layout.WindowSizeClass
import com.example.mux.R
import com.example.mux.ui.dashboard.DashboardScreen
import com.example.mux.ui.dashboard.DashboardViewModel
import com.example.mux.ui.dashboard.TerminalInspectorScreen
import com.example.mux.ui.devicestate.DeviceStateScreen
import com.example.mux.ui.devicestate.DeviceStateViewModel
import com.example.mux.ui.notifications.fast.FastNotificationAction
import com.example.mux.ui.notifications.fast.FastNotificationScreen
import com.example.mux.ui.notifications.fast.FastNotificationViewModel
import com.example.mux.ui.settings.SettingsScreen
import com.example.mux.ui.settings.SettingsViewModel
import com.example.mux.ui.theme.spacing
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Minimum accessible touch target for the floating bar's icon tabs. */
private val FloatingBarTabSize = 48.dp

@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val currentDestination = uiState.currentDestination
    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    // The rail is reserved for true tablets: a phone in landscape has a medium width but a
    // compact height (and a small smallestScreenWidthDp), so it keeps the pager + floating bar.
    val configuration = LocalConfiguration.current
    val isTablet = configuration.smallestScreenWidthDp >= 600 &&
        windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) &&
        windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    val isCompact = !isTablet
    val snackbarHostState = remember { SnackbarHostState() }
    val destinations = remember { MuxDestination.primaryEntries }
    val latestOnAction by rememberUpdatedState(onAction)
    val dashboardViewModel: DashboardViewModel = viewModel(factory = DashboardViewModel.Factory())
    val fastNotificationViewModel: FastNotificationViewModel = viewModel(factory = FastNotificationViewModel.Factory())
    val notificationSelection by fastNotificationViewModel.selectedId.collectAsStateWithLifecycle()
    val isTerminalInspectorOpen = currentDestination == MuxDestination.TERMINAL_INSPECTOR
    val isNotificationInspectorOpen =
        currentDestination == MuxDestination.NOTIFICATIONS_FAST && notificationSelection != null

    LaunchedEffect(currentDestination) {
        latestOnAction(MainAction.CheckNotificationListener)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        latestOnAction(MainAction.CheckNotificationListener)
    }
    BackHandler(enabled = isTerminalInspectorOpen) {
        onAction(MainAction.Navigate(MuxDestination.DASHBOARD))
    }

    Row(modifier = modifier.fillMaxSize()) {
        if (!isCompact) {
            AppNavigationRail(destinations, currentDestination) { onAction(MainAction.Navigate(it)) }
        }
        AppScaffold(
            destinations = destinations,
            destination = currentDestination,
            isCompact = isCompact,
            snackbarHostState = snackbarHostState,
            isNotificationListenerGranted = uiState.isNotificationListenerGranted,
            dashboardViewModel = dashboardViewModel,
            fastNotificationViewModel = fastNotificationViewModel,
            isTerminalInspectorOpen = isTerminalInspectorOpen,
            isNotificationInspectorOpen = isNotificationInspectorOpen,
            onNavigate = { onAction(MainAction.Navigate(it)) },
            modifier = if (isCompact) Modifier else Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppScaffold(
    destinations: List<MuxDestination>,
    destination: MuxDestination,
    isCompact: Boolean,
    snackbarHostState: SnackbarHostState,
    isNotificationListenerGranted: Boolean,
    dashboardViewModel: DashboardViewModel,
    fastNotificationViewModel: FastNotificationViewModel,
    isTerminalInspectorOpen: Boolean,
    isNotificationInspectorOpen: Boolean,
    onNavigate: (MuxDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val isDetail = !destination.isPrimary
    val isDetailActive = isTerminalInspectorOpen || isNotificationInspectorOpen
    val notificationSelection by fastNotificationViewModel.selectedId.collectAsStateWithLifecycle()
    val isInspectorOpen = destination == MuxDestination.NOTIFICATIONS_FAST && notificationSelection != null

    val pagerState = rememberPagerState(
        initialPage = destinations.indexOf(destination).coerceAtLeast(0)
    ) { destinations.size }
    val latestDestination by rememberUpdatedState(destination)
    val latestOnNavigate by rememberUpdatedState(onNavigate)
    var programmaticTargetPage by remember { mutableStateOf<Int?>(null) }

    val activeTabIndex = programmaticTargetPage ?: pagerState.currentPage
    val displayedDestination = if (isDetail) destination else destinations[activeTabIndex]

    suspend fun jumpToTab(index: Int) {
        programmaticTargetPage = index
        try {
            pagerState.smartScrollToPage(index)
        } finally {
            programmaticTargetPage = null
        }
    }

    LaunchedEffect(pagerState, destinations) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val settled = destinations[page]
            if (latestDestination.isPrimary && latestDestination != settled) {
                latestOnNavigate(settled)
            }
        }
    }

    LaunchedEffect(destination, pagerState) {
        val index = destinations.indexOf(destination)
        if (index >= 0 && index != pagerState.currentPage) {
            jumpToTab(index)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (isInspectorOpen) R.string.inspector_title else displayedDestination.titleRes
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    when {
                        isInspectorOpen -> IconButton(
                            onClick = { fastNotificationViewModel.onAction(FastNotificationAction.SelectEntry(null)) }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.acc_back))
                        }
                        isDetail -> IconButton(onClick = { onNavigate(MuxDestination.DASHBOARD) }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.acc_back))
                        }
                    }
                },
                actions = {
                    displayedDestination.headerActions.forEach { action ->
                        when (action) {
                            MuxHeaderAction.CLEAR_NOTIFICATION_LOGS -> IconButton(
                                onClick = {
                                    val selectedId = notificationSelection
                                    if (isInspectorOpen && selectedId != null) {
                                        fastNotificationViewModel.onAction(FastNotificationAction.DeleteEntry(selectedId))
                                    } else {
                                        fastNotificationViewModel.onAction(FastNotificationAction.ClearLogs)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isInspectorOpen) Icons.Outlined.Delete
                                    else Icons.Outlined.DeleteSweep,
                                    contentDescription = stringResource(
                                        if (isInspectorOpen) R.string.acc_delete_notification
                                        else action.contentDescriptionRes
                                    )
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            AnimatedVisibility(
                visible = isCompact && !isDetailActive,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    FloatingNavigationBar(
                        destinations = destinations,
                        selectedDestination = destinations[activeTabIndex],
                        onTabSelected = { tab ->
                            scope.launch { jumpToTab(destinations.indexOf(tab)) }
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .consumeWindowInsets(innerPadding)
            .imePadding()
        if (isCompact) {
            Box(contentModifier) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = destinations.size,
                    userScrollEnabled = !isDetailActive,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    MuxScreenContent(
                        destinations[page],
                        isNotificationListenerGranted,
                        snackbarHostState,
                        dashboardViewModel,
                        fastNotificationViewModel,
                        onNavigate
                    )
                }
                AnimatedVisibility(
                    visible = isTerminalInspectorOpen,
                    enter = fadeIn() + slideInHorizontally { it / 4 },
                    exit = fadeOut() + slideOutHorizontally { it / 4 }
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        MuxScreenContent(
                            MuxDestination.TERMINAL_INSPECTOR,
                            isNotificationListenerGranted,
                            snackbarHostState,
                            dashboardViewModel,
                            fastNotificationViewModel,
                            onNavigate
                        )
                    }
                }
            }
        } else {
            Crossfade(
                targetState = destination,
                modifier = contentModifier,
                label = "Screen Transition"
            ) { dest ->
                MuxScreenContent(dest, isNotificationListenerGranted, snackbarHostState, dashboardViewModel, fastNotificationViewModel, onNavigate)
            }
        }
    }
}

@Composable
private fun MuxScreenContent(
    destination: MuxDestination,
    isNotificationListenerGranted: Boolean,
    snackbarHostState: SnackbarHostState,
    dashboardViewModel: DashboardViewModel,
    fastNotificationViewModel: FastNotificationViewModel,
    onNavigate: (MuxDestination) -> Unit
) {
    when (destination) {
        MuxDestination.DASHBOARD -> DashboardScreen(
            viewModel = dashboardViewModel,
            onOpenTerminalInspector = { onNavigate(MuxDestination.TERMINAL_INSPECTOR) },
            snackbarHostState = snackbarHostState
        )
        MuxDestination.TERMINAL_INSPECTOR -> TerminalInspectorScreen(
            viewModel = dashboardViewModel,
            snackbarHostState = snackbarHostState
        )
        MuxDestination.NOTIFICATIONS_FAST -> FastNotificationScreen(viewModel = fastNotificationViewModel, isNotificationListenerGranted = isNotificationListenerGranted, snackbarHostState = snackbarHostState)
        MuxDestination.DEVICE_STATE -> DeviceStateScreen(viewModel(factory = DeviceStateViewModel.Factory()), snackbarHostState = snackbarHostState)
        MuxDestination.SETTINGS -> SettingsScreen(
            viewModel = viewModel(factory = SettingsViewModel.Factory()),
            snackbarHostState = snackbarHostState
        )
    }
}

/**
 * Instagram-style compact floating navigation: a centered pill of icon-only tabs.
 * Each tab keeps a 48dp touch target; selection is shown with a tonal circle
 * instead of a text label so the bar stays as small as possible.
 */
@Composable
private fun FloatingNavigationBar(
    destinations: List<MuxDestination>,
    selectedDestination: MuxDestination,
    onTabSelected: (MuxDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = MaterialTheme.spacing
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.compactPadding, vertical = spacing.microGap),
            horizontalArrangement = Arrangement.spacedBy(spacing.iconGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { destination ->
                val isSelected = destination == selectedDestination
                val label = stringResource(destination.titleRes)
                Box(
                    modifier = Modifier
                        .size(FloatingBarTabSize)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                            else Color.Transparent
                        )
                        .clickable(role = Role.Tab) { onTabSelected(destination) }
                        .semantics {
                            contentDescription = label
                            selected = isSelected
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/**
 * Tab-switch scroll that never flashes intermediate pages: adjacent targets animate
 * normally, while multi-tab jumps snap to the page next to the target first and then
 * animate the final single step, preserving directional slide motion.
 */
private suspend fun PagerState.smartScrollToPage(index: Int) {
    if (abs(index - currentPage) > 1) {
        val preTarget = if (index > currentPage) index - 1 else index + 1
        scrollToPage(preTarget)
    }
    animateScrollToPage(index)
}

@Composable
private fun AppNavigationRail(destinations: List<MuxDestination>, currentDestination: MuxDestination, onNavigate: (MuxDestination) -> Unit) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        destinations.forEach { destination ->
            NavigationRailItem(
                selected = currentDestination == destination,
                onClick = { onNavigate(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(stringResource(destination.titleRes), maxLines = 2) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer
                )
            )
        }
    }
}