package com.example.mux.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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

@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val currentDestination = uiState.currentDestination
    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    val isCompact = !windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val destinations = remember { MuxDestination.primaryEntries }
    val latestOnAction by rememberUpdatedState(onAction)
    val dashboardViewModel: DashboardViewModel = viewModel(factory = DashboardViewModel.Factory())
    val fastNotificationViewModel: FastNotificationViewModel = viewModel(factory = FastNotificationViewModel.Factory())
    val isTerminalInspectorOpen = currentDestination == MuxDestination.TERMINAL_INSPECTOR

    LaunchedEffect(currentDestination) {
        latestOnAction(MainAction.CheckNotificationListener)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        latestOnAction(MainAction.CheckNotificationListener)
    }
    BackHandler(enabled = isTerminalInspectorOpen) {
        onAction(MainAction.Navigate(MuxDestination.DASHBOARD))
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = isCompact && !isTerminalInspectorOpen,
        drawerContent = {
            if (isCompact) {
                AppDrawerContent(destinations, currentDestination) { destination ->
                    onAction(MainAction.Navigate(destination))
                    scope.launch { drawerState.close() }
                }
            }
        }
    ) {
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
                onOpenMenu = { scope.launch { drawerState.open() } },
                onNavigate = { onAction(MainAction.Navigate(it)) },
                modifier = if (isCompact) Modifier else Modifier.weight(1f)
            )
        }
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
    onOpenMenu: () -> Unit,
    onNavigate: (MuxDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDetail = !destination.isPrimary
    val notificationSelection by fastNotificationViewModel.selectedId.collectAsStateWithLifecycle()
    val isInspectorOpen = destination == MuxDestination.NOTIFICATIONS_FAST && (notificationSelection != null)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (isInspectorOpen) R.string.inspector_title else destination.titleRes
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
                        isCompact -> IconButton(onClick = onOpenMenu) {
                            Icon(Icons.Rounded.Menu, contentDescription = stringResource(R.string.acc_open_menu))
                        }
                    }
                },
                actions = {
                    destination.headerActions.forEach { action ->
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
            // Detail destinations reclaim the bottom bar height on compact devices.
            if (isCompact && !isDetail) AppNavigationBar(destinations, destination, onNavigate)
        }
    ) { innerPadding ->
        // The shell is the single owner of scaffold and IME insets for every screen.
        Crossfade(
            targetState = destination,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            label = "Screen Transition"
        ) { dest ->
            MuxScreenContent(dest, isNotificationListenerGranted, snackbarHostState, dashboardViewModel, fastNotificationViewModel, onNavigate)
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

@Composable
private fun AppDrawerContent(destinations: List<MuxDestination>, currentDestination: MuxDestination, onNavigate: (MuxDestination) -> Unit) {
    val spacing = MaterialTheme.spacing
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text(
            text = stringResource(R.string.mux_control_hub),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(spacing.contentPadding)
        )
        Spacer(Modifier.height(spacing.compactPadding))
        destinations.forEach { destination ->
            NavigationDrawerItem(
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(stringResource(destination.titleRes)) },
                selected = currentDestination == destination,
                onClick = { onNavigate(destination) },
                colors = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier.padding(horizontal = spacing.itemGap, vertical = spacing.microGap)
            )
        }
    }
}

@Composable
private fun AppNavigationBar(destinations: List<MuxDestination>, currentDestination: MuxDestination, onNavigate: (MuxDestination) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        destinations.forEach { destination ->
            NavigationBarItem(
                selected = currentDestination == destination,
                onClick = { onNavigate(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(stringResource(destination.titleRes), maxLines = 2) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer
                )
            )
        }
    }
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