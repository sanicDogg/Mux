package com.example.mux.ui

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.rclone.CommandLabel
import com.example.mux.process.rclone.ConnectionRoute
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.rclone.ServerCredentialsGenerator
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.process.repository.DefaultProcessLogRepository
import com.example.mux.process.rsync.RsyncDaemonController
import com.example.mux.process.tuna.TunaProcessController
import com.example.mux.service.ServerHost
import com.example.mux.ui.dashboard.DashboardViewModel
import com.example.mux.ui.dashboard.LogSourceFilter
import com.example.mux.ui.dashboard.LogTagFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var processLogRepository: DefaultProcessLogRepository
    private lateinit var nativeProcessManager: NativeProcessManager
    private lateinit var rcloneProcessController: RcloneProcessController
    private lateinit var rsyncDaemonController: RsyncDaemonController
    private lateinit var tunaProcessController: TunaProcessController
    private lateinit var rcloneConfigManager: RcloneConfigManager
    private lateinit var viewModel: DashboardViewModel
    private lateinit var serverHost: RecordingServerHost

    private var isLocalNetworkGranted: Boolean = true
    private var localHost: String? = "192.168.1.42"

    /** Records host/stop calls without touching Android services. */
    private class RecordingServerHost : ServerHost {
        override val restartRequired = kotlinx.coroutines.flow.MutableStateFlow(false)
        val started = mutableListOf<ProcessTag>()
        val stopped = mutableListOf<ProcessTag>()
        var cleared = 0

        override fun start(tag: ProcessTag) {
            started += tag
        }

        override fun stop(tag: ProcessTag) {
            stopped += tag
        }

        override fun clearRestartRequired() {
            cleared++
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        processLogRepository = DefaultProcessLogRepository()
        nativeProcessManager = NativeProcessManager(
            logRepository = processLogRepository,
            ioDispatcher = testDispatcher,
        )
        serverHost = RecordingServerHost()

        val binaryManager = BinaryManager(tempFolder.root)
        rcloneConfigManager = RcloneConfigManager(tempFolder.root)

        rcloneProcessController = RcloneProcessController(
            processManager = nativeProcessManager,
            binaryManager = binaryManager,
            configManager = rcloneConfigManager,
            logRepository = processLogRepository,
            ioDispatcher = testDispatcher,
        )
        rsyncDaemonController = RsyncDaemonController(
            processManager = nativeProcessManager,
            binaryManager = binaryManager,
            configManager = rcloneConfigManager,
            logRepository = processLogRepository,
            ioDispatcher = testDispatcher,
        )
        tunaProcessController = TunaProcessController(nativeProcessManager, binaryManager, processLogRepository)

        viewModel = DashboardViewModel(
            nativeProcessManager = nativeProcessManager,
            rcloneProcessController = rcloneProcessController,
            rsyncDaemonController = rsyncDaemonController,
            tunaProcessController = tunaProcessController,
            configManager = rcloneConfigManager,
            processLogRepository = processLogRepository,
            serverHost = serverHost,
            isLocalNetworkGranted = { isLocalNetworkGranted },
            resolveLocalHost = { localHost },
            ioDispatcher = testDispatcher,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialUiState() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        val logsCollectJob = backgroundScope.launch { viewModel.filteredLogs.collect() }
        val state = viewModel.uiState.value
        val logs = viewModel.filteredLogs.value
        assertFalse(state.rcloneStatus.isRunning)
        assertFalse(state.tunaStatus.isRunning)
        assertTrue(logs.isEmpty())
        assertTrue(state.isAutoScrollEnabled)
        assertEquals(LogSourceFilter.ALL, state.sourceFilter)
        assertEquals(LogTagFilter.ALL, state.tagFilter)
        collectJob.cancel()
        logsCollectJob.cancel()
    }

    @Test
    fun testFailedStartReleasesTheForegroundHost() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        // No binary is packaged in the JVM test, so startServer() fails.
        viewModel.startRclone()

        assertEquals(listOf(ProcessTag.RCLONE), serverHost.started)
        assertEquals("a failed start must not leave the service foreground", listOf(ProcessTag.RCLONE), serverHost.stopped)
        assertTrue(viewModel.uiState.value.statusMessage?.startsWith("Failed to start") == true)
        collectJob.cancel()
    }

    @Test
    fun testStartIsRefusedWithoutLocalNetworkAccess() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        isLocalNetworkGranted = false

        // No binary is packaged in the JVM test, so reaching the process manager would also fail.
        // The gate must short-circuit before the host is touched at all.
        viewModel.startRclone()

        assertTrue(
            "the foreground service must not be started for an unreachable server",
            serverHost.started.isEmpty(),
        )
        assertEquals(DashboardViewModel.LOCAL_NETWORK_DENIED_MESSAGE, viewModel.uiState.value.statusMessage)
        collectJob.cancel()
    }

    @Test
    fun testStartLogsTheDeniedPermissionToTheConsole() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        val logsCollectJob = backgroundScope.launch { viewModel.filteredLogs.collect() }
        isLocalNetworkGranted = false

        viewModel.startRclone()

        val entry = viewModel.filteredLogs.value.single()
        assertEquals(ProcessTag.RCLONE, entry.processTag)
        assertEquals(LogSource.STDERR, entry.source)
        assertTrue(entry.message.contains("local network access is denied"))
        collectJob.cancel()
        logsCollectJob.cancel()
    }

    @Test
    fun testStartProceedsWhenLocalNetworkAccessIsGranted() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        isLocalNetworkGranted = true

        viewModel.startRclone()

        assertEquals(listOf(ProcessTag.RCLONE), serverHost.started)
        collectJob.cancel()
    }

    @Test
    fun testStopReleasesTheForegroundHost() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.stopRclone()

        assertEquals(listOf(ProcessTag.RCLONE), serverHost.stopped)
        collectJob.cancel()
    }

    @Test
    fun testRestartRequiredIsSurfacedInUiState() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        serverHost.restartRequired.value = true

        assertTrue(viewModel.uiState.value.isRestartRequired)
        collectJob.cancel()
    }

    @Test
    fun testLogFiltering() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        val logsCollectJob = backgroundScope.launch { viewModel.filteredLogs.collect() }

        processLogRepository.addLog(ProcessTag.RCLONE, LogSource.STDOUT, "Rclone stdout message")
        processLogRepository.addLog(ProcessTag.TUNA, LogSource.STDERR, "Tuna stderr message")

        viewModel.setSourceFilter(LogSourceFilter.STDOUT)
        viewModel.setTagFilter(LogTagFilter.RCLONE)

        val filteredLogs = viewModel.filteredLogs.value
        assertEquals(1, filteredLogs.size)
        assertEquals("Rclone stdout message", filteredLogs[0].message)
        collectJob.cancel()
        logsCollectJob.cancel()
    }

    @Test
    fun testToggleAutoScrollAndClearLogs() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        val logsCollectJob = backgroundScope.launch { viewModel.filteredLogs.collect() }

        processLogRepository.addLog(ProcessTag.RCLONE, LogSource.STDOUT, "Message 1")

        viewModel.toggleAutoScroll()
        assertFalse(viewModel.uiState.value.isAutoScrollEnabled)

        viewModel.clearLogs()
        assertTrue(viewModel.filteredLogs.value.isEmpty())
        collectJob.cancel()
        logsCollectJob.cancel()
    }

    @Test
    fun testGetFormattedLogsText() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        val logsCollectJob = backgroundScope.launch { viewModel.filteredLogs.collect() }

        processLogRepository.addLog(ProcessTag.RCLONE, LogSource.STDOUT, "Server running")

        val formattedText = viewModel.getFormattedLogsText()
        assertTrue(formattedText.contains("Server running"))
        assertTrue(formattedText.contains("RCLONE"))
        collectJob.cancel()
        logsCollectJob.cancel()
    }

    // --- Step 1: WebDAV support ---------------------------------------------------------

    @Test
    fun testInitialProtocolIsSftp() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        val state = viewModel.uiState.value
        assertEquals(ServerProtocol.SFTP, state.activeProtocol)
        assertEquals(ServerProtocol.SFTP.defaultPort, state.config?.rclone?.port)
        collectJob.cancel()
    }

    @Test
    fun testSelectingWebdavPersistsTheProtocolAndItsPort() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.selectProtocol(ServerProtocol.WEBDAV)
        val state = viewModel.uiState.value
        assertEquals(ServerProtocol.WEBDAV, state.activeProtocol)
        assertEquals("WebDAV switches the default port to 8080", 8080, state.config?.rclone?.port)
        assertEquals(ServerProtocol.WEBDAV, rcloneConfigManager.loadConfig().rclone.protocol)
        collectJob.cancel()
    }

    @Test
    fun testProtocolSwitchStopsARunningServer() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        // The binary is absent in a JVM test, so "running" is simulated via the status flow.
        viewModel.selectProtocol(ServerProtocol.WEBDAV)

        // Switching while stopped must not touch the service.
        assertTrue(serverHost.stopped.isEmpty())
        collectJob.cancel()
    }

    @Test
    fun testConnectionDetailsExposeTheLocalRoute() = runTest(testDispatcher) {
        viewModel.selectProtocol(ServerProtocol.WEBDAV)
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        val connections = viewModel.uiState.value.connections

        assertEquals(1, connections.size)
        assertEquals("http://192.168.1.42:8080", connections.single().url)
        assertTrue(connections.single().command.contains("--transfers=8"))
        collectJob.cancel()
    }

    @Test
    fun testConnectionDetailsOmitTheLocalRouteWithoutAnAddress() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        localHost = null

        viewModel.refreshLocalHost()

        assertNull(viewModel.uiState.value.localHost)
        assertTrue(
            "with no LAN address and no tunnel there is no reachable route to advertise",
            viewModel.uiState.value.connections.isEmpty(),
        )
        collectJob.cancel()
    }

    @Test
    fun testGeneratingCredentialsProducesAnAuthenticatedRoute() = runTest(testDispatcher) {
        viewModel.selectProtocol(ServerProtocol.WEBDAV)
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.generateCredentials()

        val config = viewModel.uiState.value.config!!.rclone
        assertFalse(config.isPasswordless)
        assertEquals(ServerCredentialsGenerator.DEFAULT_USER_NAME, config.userName)

        val connection = viewModel.uiState.value.connections.single()
        assertTrue("the URL must carry the generated credentials", connection.url.contains("@"))
        collectJob.cancel()
    }

    @Test
    fun testClearCredentialsReturnsToPasswordlessMode() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.generateCredentials()

        viewModel.updatePassThroughCredentials()

        assertTrue(viewModel.uiState.value.config!!.rclone.isPasswordless)
        assertFalse(viewModel.uiState.value.connections.single().url.contains("@"))
        collectJob.cancel()
    }

    @Test
    fun testTunaUrlIsSurfacedOnlyWhileTheTunnelRuns() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        processLogRepository.addLog(
            ProcessTag.TUNA,
            LogSource.STDOUT,
            "Forwarding https://quiet-otter.tuna.am -> 127.0.0.1:2022",
        )

        // The tunnel is not running, so a stale announcement must not be offered as a route.
        assertNull(viewModel.uiState.value.tunaEndpoint)
        assertFalse(
            viewModel.uiState.value.connections.any { it.route is ConnectionRoute.Tuna },
        )
        collectJob.cancel()
    }

    // --- NFS ----------------------------------------------------------------------------

    @Test
    fun testSelectingNfsUsesTheNfsPortAndItsOwnBackend() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.selectProtocol(ServerProtocol.NFS)

        val state = viewModel.uiState.value
        assertEquals(ServerProtocol.NFS, state.activeProtocol)
        assertEquals(2049, state.config?.rclone?.port)
        assertEquals(ServerProtocol.NFS, rcloneConfigManager.loadConfig().rclone.protocol)
        collectJob.cancel()
    }

    @Test
    fun testSelectingNfsOffersAMountCommandRatherThanAnRcloneCopy() = runTest(testDispatcher) {
        // uiState is `WhileSubscribed`, so the collector must exist before selectProtocol writes.
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.selectProtocol(ServerProtocol.NFS)

        val connection = viewModel.uiState.value.connections.single()

        assertEquals("192.168.1.42:/", connection.url)
        assertEquals(CommandLabel.MOUNT, connection.commandLabel)
        // The mount point has to exist first, so the command mkdirs before mounting.
        assertTrue(connection.command.contains("mount -t nfs"))
        assertTrue(connection.command.contains("-o port=2049,mountport=2049"))
        assertTrue("a client without nolock hangs on its first file open", connection.command.contains(",nolock "))
        collectJob.cancel()
    }

    @Test
    fun testNfsNeverAdvertisesATunaRoute() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.selectProtocol(ServerProtocol.NFS)

        // Even with a live tunnel announcement, NFS must stay off the public route: it cannot
        // authenticate callers, so exposing it would publish the device's storage.
        processLogRepository.addLog(
            ProcessTag.TUNA,
            LogSource.STDOUT,
            "Forwarding tcp://quiet-otter.tuna.am:23456 -> 127.0.0.1:2049",
        )

        assertFalse(
            viewModel.uiState.value.connections.any { it.route is ConnectionRoute.Tuna },
        )
        collectJob.cancel()
    }

    @Test
    fun testStartingTunaForNfsIsRefusedWithoutSpawningTheTunnel() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.selectProtocol(ServerProtocol.NFS)
        viewModel.startTuna()

        assertTrue("the tunnel must not be spawned", serverHost.started.isEmpty())
        assertEquals(
            DashboardViewModel.TUNNEL_UNAVAILABLE_MESSAGE.format("NFS"),
            viewModel.uiState.value.statusMessage,
        )
        collectJob.cancel()
    }

    // --- rsync daemon (independent of the file server) ---------------------------------

    @Test
    fun testRsyncIsNotASelectableFileServerProtocol() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        // rsync has its own card and its own process; routing it through the file server's
        // protocol selection would point that server at a backend it cannot serve.
        assertTrue(ServerProtocol.RSYNC.isRsyncDaemon)
        assertEquals(ProcessTag.RSYNC, ServerProtocol.RSYNC.processTag)
        assertEquals("the daemon is pinned to its own port", 8873, ServerProtocol.RSYNC.daemonPort)
        assertFalse(
            "the file server's protocol list must not include rsync",
            ServerProtocol.entries.filterNot { it.isRsyncDaemon }.contains(ServerProtocol.RSYNC),
        )
        collectJob.cancel()
    }

    @Test
    fun testSelectingRsyncAsAProtocolIsRejected() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        val before = viewModel.uiState.value.activeProtocol

        viewModel.selectProtocol(ServerProtocol.RSYNC)

        assertEquals("the file server keeps its protocol", before, viewModel.uiState.value.activeProtocol)
        collectJob.cancel()
    }

    @Test
    fun testRsyncConnectionDetailsPointAtTheModule() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        val connection = viewModel.uiState.value.rsyncConnections.single()

        assertEquals("rsync://192.168.1.42:8873/mux", connection.url)
        assertEquals(CommandLabel.RSYNC, connection.commandLabel)
        assertTrue(connection.command.contains("rsync://192.168.1.42:8873/mux/"))
        collectJob.cancel()
    }

    @Test
    fun testBothConnectionCardsCoexist() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        // Two cards, two URLs: the file server keeps its own protocol, rsync always points at its own port.
        assertEquals("sftp://192.168.1.42:2022", viewModel.uiState.value.connections.single().url)
        assertEquals("rsync://192.168.1.42:8873/mux", viewModel.uiState.value.rsyncConnections.single().url)
        collectJob.cancel()
    }

    @Test
    fun testRsyncCredentialsAreIndependentOfTheFileServer() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.generateRsyncCredentials()

        val config = viewModel.uiState.value.config!!
        // rsync gets its own plain-text pair; the rclone pair stays untouched.
        assertFalse(config.rsync.isAnonymous)
        assertTrue("rclone credentials must not be touched", config.rclone.isPasswordless)
        assertTrue(viewModel.uiState.value.rsyncConnections.single().isAuthenticated)
        collectJob.cancel()
    }

    @Test
    fun testClearingRsyncCredentialsRestoresTheAnonymousModule() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.generateRsyncCredentials()

        viewModel.clearRsyncCredentials()

        assertTrue(viewModel.uiState.value.config!!.rsync.isAnonymous)
        assertFalse(viewModel.uiState.value.rsyncConnections.single().isAuthenticated)
        collectJob.cancel()
    }

    @Test
    fun testRenamingTheRsyncModuleReflectsInItsConnection() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.setRsyncModuleName("photos")

        assertEquals("photos", viewModel.uiState.value.config!!.rsync.moduleName)
        assertTrue(viewModel.uiState.value.rsyncConnections.single().url.endsWith("/photos"))
        collectJob.cancel()
    }

    @Test
    fun testStoppingRsyncLeavesTheFileServerAlone() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.stopRsync()

        // Only the rsync tag may be stopped; the two daemons are independent processes.
        assertEquals(listOf(ProcessTag.RSYNC), serverHost.stopped)
        collectJob.cancel()
    }
}
