package com.example.mux.fcm

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.repository.DefaultProcessLogRepository
import com.example.mux.process.rsync.RsyncDaemonController
import com.example.mux.process.tuna.TunaProcessController
import com.example.mux.service.ServerHost
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * A remote command must leave the app in the same state a tap on the dashboard would.
 *
 * The bug this guards against: `ProcessServerService` only owns the foreground and the
 * notification, so telling it to "start" promoted the service without ever spawning a child
 * and left an "Starting…" notification behind forever.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteServerCommandsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var logRepository: DefaultProcessLogRepository
    private lateinit var processManager: NativeProcessManager
    private lateinit var configManager: RcloneConfigManager
    private lateinit var rcloneController: RcloneProcessController
    private lateinit var rsyncController: RsyncDaemonController
    private lateinit var tunaController: TunaProcessController
    private lateinit var serverHost: RecordingServerHost
    private lateinit var commands: RemoteServerCommands

    private var isLocalNetworkGranted: Boolean = true

    /** Records the foreground lifecycle without touching Android services. */
    private class RecordingServerHost : ServerHost {
        override val restartRequired = MutableStateFlow(false)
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
        logRepository = DefaultProcessLogRepository(coroutineScope = testScope)
        processManager = NativeProcessManager(
            logRepository = logRepository,
            coroutineScope = testScope,
            ioDispatcher = testDispatcher,
        )
        serverHost = RecordingServerHost()

        // No binary is packaged for the JVM, so every real start fails — which is what lets
        // these tests assert the cleanup path without a device.
        val binaryManager = BinaryManager(tempFolder.root)
        configManager = RcloneConfigManager(tempFolder.root)
        rcloneController = RcloneProcessController(
            processManager = processManager,
            binaryManager = binaryManager,
            configManager = configManager,
            logRepository = logRepository,
            ioDispatcher = testDispatcher,
        )
        rsyncController = RsyncDaemonController(
            processManager = processManager,
            binaryManager = binaryManager,
            configManager = configManager,
            logRepository = logRepository,
            ioDispatcher = testDispatcher,
        )
        tunaController = TunaProcessController(processManager, binaryManager, logRepository)

        commands = RemoteServerCommands(
            serverHost = serverHost,
            rcloneProcessController = rcloneController,
            rsyncDaemonController = rsyncController,
            tunaProcessController = tunaController,
            configManager = configManager,
            logRepository = logRepository,
            isLocalNetworkGranted = { isLocalNetworkGranted },
            ioDispatcher = testDispatcher,
        )
    }

    // --- commands round-trip through WorkManager input data ------------------------------

    @Test
    fun testEveryServerCommandSurvivesTheWorkDataRoundTrip() {
        val commands = listOf(
            RemoteCommand.StartServer(ProcessTag.RSYNC),
            RemoteCommand.StopServer(ProcessTag.RCLONE),
            RemoteCommand.StopAllServers,
        )

        commands.forEach { command ->
            assertEquals(
                "toData/from must be symmetric or the worker acts on a different command",
                command,
                RemoteCommand.from(command.toData()),
            )
        }
    }

    @Test
    fun testOnlyStateCaptureKeepsItsOwnWorker() {
        // Ping is deferred because acknowledging it is an HTTP POST; the server commands are
        // deferred because they spawn processes. Device-state capture has DeviceStateCaptureWorker.
        assertTrue("ping must be acknowledged off the messaging callback",
            RemoteCommand.Ping.isDeferredToWorker)
        assertTrue(!RemoteCommand.CaptureDeviceState.isDeferredToWorker)
        assertTrue(RemoteCommand.StartServer(ProcessTag.RSYNC).isDeferredToWorker)
        assertTrue(RemoteCommand.StopAllServers.isDeferredToWorker)
    }

    // --- unique work keys ----------------------------------------------------------------

    @Test
    fun testEachTagGetsItsOwnUniqueWorkKey() {
        // One shared name would let a stop_server RCLONE REPLACE a start_server RSYNC that was
        // still between the foreground promotion and its spawn.
        val keys = ProcessTag.entries.map { RemoteCommandWorker.uniqueWorkName(it) }

        assertEquals("every tag must map to a distinct key", keys.size, keys.toSet().size)
        assertEquals("fcm_remote_command_RSYNC", RemoteCommandWorker.uniqueWorkName(ProcessTag.RSYNC))
    }

    @Test
    fun testStopAllKeyIsDistinctFromEveryTagKey() {
        val tagKeys = ProcessTag.entries.map { RemoteCommandWorker.uniqueWorkName(it) }

        assertTrue(
            "stop_all must not share a slot with a per-tag chain",
            RemoteCommandWorker.UNIQUE_WORK_NAME_ALL !in tagKeys,
        )
    }

    @Test
    fun testPingKeyIsDistinctFromStopAllAndEveryTag() {
        // A shared slot would let ExistingWorkPolicy.REPLACE have a ping cancel a pending
        // stop_all, or a stop_all cancel a pending acknowledgement.
        val otherKeys = ProcessTag.entries.map { RemoteCommandWorker.uniqueWorkName(it) } +
            RemoteCommandWorker.UNIQUE_WORK_NAME_ALL

        assertTrue(
            "ping must not share a slot with stop_all or a tag",
            RemoteCommandWorker.UNIQUE_WORK_NAME_PING !in otherKeys,
        )
    }

    @Test
    fun testUnknownPayloadDecodesToNull() {
        assertEquals(null, RemoteCommand.from(mapOf("command" to "drop_tables")))
        assertEquals(null, RemoteCommand.from(mapOf("command" to "start_server", "param" to "nope")))
        assertEquals(null, RemoteCommand.from(emptyMap()))
    }

    // --- start ---------------------------------------------------------------------------

    @Test
    fun testStartNeverPromotesTheForegroundFromTheWorker() = runTest(testDispatcher) {
        commands.start(ProcessTag.RSYNC)

        // Promotion belongs to RemoteCommandService, inside the FCM allowlist window: from a
        // worker context startForegroundService throws on Android 12+, so this class must not
        // attempt it. It only spawns and, on failure, releases the promotion already made.
        assertTrue(
            "the worker must not promote the foreground itself",
            serverHost.started.isEmpty(),
        )
    }

    @Test
    fun testStartClearsTheRestartFlag() = runTest(testDispatcher) {
        commands.start(ProcessTag.RSYNC)

        assertEquals(1, serverHost.cleared)
    }

    @Test
    fun testFailedStartReleasesTheForeground() = runTest(testDispatcher) {
        val outcome = commands.start(ProcessTag.RSYNC)

        // No binary in the JVM, so the spawn fails and the host must not stay foreground.
        assertTrue(outcome is ServerCommandResult.TransientFailure)
        assertEquals(
            "a failed start must not leave the notification pinned",
            listOf(ProcessTag.RSYNC),
            serverHost.stopped,
        )
    }

    @Test
    fun testStartIsRefusedWithoutLocalNetworkAccess() = runTest(testDispatcher) {
        isLocalNetworkGranted = false

        val outcome = commands.start(ProcessTag.RSYNC)

        assertTrue(outcome is ServerCommandResult.Rejected)
        assertTrue("the foreground must not be taken for a refused start", serverHost.started.isEmpty())
    }

    @Test
    fun testStartOfACustomTagIsRejectedRatherThanCrashing() = runTest(testDispatcher) {
        // ProcessTag.CUSTOM has no controller behind it; it must not reach the `when`.
        assertTrue(commands.start(ProcessTag.CUSTOM) is ServerCommandResult.Rejected)
        assertTrue(serverHost.started.isEmpty())
    }

    // --- stop ----------------------------------------------------------------------------

    @Test
    fun testStopReleasesTheForegroundEvenWhenNothingWasRunning() = runTest(testDispatcher) {
        val outcome = commands.stop(ProcessTag.RCLONE)

        assertTrue(outcome is ServerCommandResult.Done)
        assertEquals(listOf(ProcessTag.RCLONE), serverHost.stopped)
    }

    @Test
    fun testStopAllStopsEveryServer() = runTest(testDispatcher) {
        val outcome = commands.stopAll()

        assertTrue(outcome is ServerCommandResult.Done)
        // CUSTOM has no controller, so it is skipped; the three real servers are released.
        assertEquals(
            setOf(ProcessTag.RCLONE, ProcessTag.RSYNC, ProcessTag.TUNA),
            serverHost.stopped.toSet(),
        )
    }

    // --- tuna ----------------------------------------------------------------------------

    @Test
    fun testTunaStartWithoutATunnellableServerIsRejected() = runTest(testDispatcher) {
        // The default config is SFTP, which does advertise a tunnel; force NFS, which does not.
        configManager.updateProtocol(com.example.mux.process.rclone.ServerProtocol.NFS)

        val outcome = commands.start(ProcessTag.TUNA)

        assertTrue(outcome is ServerCommandResult.Rejected)
        assertTrue("a tunnel to nothing must not take the foreground", serverHost.started.isEmpty())
    }
}
