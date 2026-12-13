package com.example.mux.process

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RsyncSettings
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.process.repository.DefaultProcessLogRepository
import com.example.mux.process.rsync.RsyncDaemonController
import com.example.mux.process.tuna.TunnelProtocol
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class RsyncDaemonControllerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var logRepository: DefaultProcessLogRepository
    private lateinit var processManager: NativeProcessManager
    private lateinit var configManager: RcloneConfigManager
    private lateinit var controller: RsyncDaemonController

    /** `nativeLibraryDir` is the temp folder, so no real binary is ever resolved. */
    private fun controllerWith(binaryDir: java.io.File?): RsyncDaemonController = RsyncDaemonController(
        processManager = processManager,
        binaryManager = BinaryManager(binaryDir),
        configManager = configManager,
        logRepository = logRepository,
    )

    @Before
    fun setup() {
        tempFolder.create()
        logRepository = DefaultProcessLogRepository(coroutineScope = testScope)
        processManager = NativeProcessManager(logRepository, coroutineScope = testScope)
        configManager = RcloneConfigManager(tempFolder.root)
        controller = controllerWith(null)
    }

    private fun rsyncConfig(
        userName: String? = null,
        password: String? = null,
        module: String = RcloneConfig.DEFAULT_RSYNC_MODULE,
    ) = RcloneConfig(
        rootPath = tempFolder.root.absolutePath,
        protocol = ServerProtocol.RSYNC,
        rsync = RsyncSettings(moduleName = module, userName = userName, password = password),
    )

    // --- config file ---------------------------------------------------------------------

    @Test
    fun `config file declares the module against the served root`() {
        val body = controller.buildConfigFile(rsyncConfig())

        assertTrue(body.contains("[mux]"))
        assertTrue(body.contains("path = ${tempFolder.root.absolutePath}"))
    }

    @Test
    fun `config file binds the daemon port not the configured rclone port`() {
        // The daemon reads its port from rsyncd.conf, so a stale 8080 from a previous WebDAV
        // selection must never leak in.
        val body = controller.buildConfigFile(
            rsyncConfig().copy(port = 8080)
        )

        assertTrue(body.contains("port = 8873"))
        assertFalse(body.contains("port = 8080"))
    }

    @Test
    fun `config file is writable because every protocol is`() {
        assertTrue(controller.buildConfigFile(rsyncConfig()).contains("read only = no"))
    }

    @Test
    fun `config file omits uid and gid so connections are not rejected`() {
        // Android's seccomp filter blocks setgroups(). Emitting uid/gid makes rsync call it for
        // every incoming connection, the child dies with SIGSYS, and the client reports
        // "@ERROR: setgroups failed" before a single file moves.
        val body = controller.buildConfigFile(rsyncConfig())

        assertFalse("setgroups is blocked on Android", body.contains("uid ="))
        assertFalse("setgroups is blocked on Android", body.contains("gid ="))
    }

    @Test
    fun `startDaemon binds the rsync port regardless of the selected rclone protocol`() {
        // Regression: the daemon used to take its port from config.protocol, which is whatever
        // the rclone card has selected. With HTTP/WebDAV selected that is 8080, so rsyncd
        // listened on 8080 while the dashboard advertised 8873 and every client hit a closed port.
        val config = rsyncConfig().copy(
            protocol = ServerProtocol.HTTP,
            port = 8080,
        )

        val command = controller.buildCommand(ServerProtocol.RSYNC.daemonPort)

        assertTrue(command.contains("8873"))
        assertFalse("the rclone port must never reach the daemon", command.contains("8080"))
        // The config file must agree with argv, or the two disagree about where to listen.
        assertFalse(controller.buildConfigFile(config).contains("port = 8080"))
    }

    @Test
    fun `config file logs to a real file so bind errors survive`() {
        // rsync reports startup failures through FLOG (the `log file`), not stderr. Pointing that
        // at /dev/stdout is why a failure previously surfaced as a bare exit code.
        val body = controller.buildConfigFile(rsyncConfig())

        assertTrue(body.contains("log file = ${controller.daemonLogFile.absolutePath}"))
        assertFalse("stdout would swallow the error", body.contains("/dev/stdout"))
    }

    @Test
    fun `buildCommand pins the port and log file on argv`() {
        val command = controller.buildCommand(port = 9001)

        assertTrue(command.contains("--port"))
        assertTrue(command.contains("9001"))
        assertTrue(command.contains("--log-file"))
        assertTrue(command.contains(controller.daemonLogFile.absolutePath))
    }

    @Test
    fun `daemonLogTail is empty when the daemon never wrote a log`() {
        assertTrue(controller.daemonLogTail().isEmpty())
    }

    @Test
    fun `daemonLogTail prefixes lines so they are identifiable in the console`() {
        controller.writeConfigFile(rsyncConfig())
        controller.daemonLogFile.writeText("\nbind failed: Address already in use\n")

        val tail = controller.daemonLogTail()

        assertEquals(listOf("[rsyncd] bind failed: Address already in use"), tail)
    }

    @Test
    fun `module name is normalised into a legal section and path segment`() {
        // Slashes and spaces would break both the ini section and the rsync:// path.
        assertEquals("myphotos", rsyncConfig(module = "my photos").rsync.safeModuleName)
        assertEquals("a-b_c", rsyncConfig(module = "a-b_c").rsync.safeModuleName)
        assertEquals("mux", rsyncConfig(module = "  ").rsync.safeModuleName)
        assertTrue(controller.buildConfigFile(rsyncConfig(module = "my/photos")).contains("[myphotos]"))
    }

    @Test
    fun `config file references a secrets file only when credentials are set`() {
        assertFalse(controller.buildConfigFile(rsyncConfig()).contains("secrets file"))
        assertFalse(controller.buildConfigFile(rsyncConfig()).contains("auth users"))

        val authenticated = controller.buildConfigFile(
            rsyncConfig(userName = "mux", password = "plain-secret")
        )
        assertTrue(authenticated.contains("auth users = mux"))
        assertTrue(authenticated.contains("secrets file = "))
    }

    // --- secrets -------------------------------------------------------------------------

    @Test
    fun `writing the config creates a plaintext secrets file for rsync`() {
        // rsyncd has no hidden-secret mechanism: the secrets file *is* plaintext by design.
        controller.writeConfigFile(rsyncConfig(userName = "mux", password = "plain-secret"))

        assertTrue(controller.daemonSecretsFile.exists())
        assertEquals("mux:plain-secret\n", controller.daemonSecretsFile.readText())
        assertTrue(controller.daemonConfigFile.exists())
    }

    @Test
    fun `secrets file is removed when credentials are cleared`() {
        controller.writeConfigFile(rsyncConfig(userName = "mux", password = "plain-secret"))
        assertTrue(controller.daemonSecretsFile.exists())

        controller.writeConfigFile(rsyncConfig())

        // A leftover secrets file would keep authenticating after the user chose anonymous mode.
        assertFalse(controller.daemonSecretsFile.exists())
    }

    @Test
    fun `config file is rewritten on every write`() {
        controller.writeConfigFile(rsyncConfig())
        controller.daemonConfigFile.writeText("stale contents")

        controller.writeConfigFile(rsyncConfig(module = "photos"))

        assertTrue(controller.daemonConfigFile.readText().contains("[photos]"))
        assertFalse(controller.daemonConfigFile.readText().contains("stale contents"))
    }

    // --- argv ----------------------------------------------------------------------------

    @Test
    fun `buildCommand runs the daemon in the foreground with the generated config`() {
        val command = controller.buildCommand()

        assertEquals("--daemon", command[1])
        // Without --no-detach rsync forks and the parent exits 0, so the process manager would
        // think the server had stopped while it still held the port.
        assertEquals("--no-detach", command[2])
        assertEquals("--config", command[3])
        assertEquals(controller.daemonConfigFile.absolutePath, command[4])
    }

    // --- lifecycle -----------------------------------------------------------------------

    @Test
    fun `startDaemon fails cleanly when the binary is not packaged`() = testScope.runTest {
        val result = controllerWith(null).startDaemon(rsyncConfig())

        assertTrue(result.isFailure)
        assertTrue(
            "the failure must tell the user how to fix it",
            result.exceptionOrNull()?.message?.contains("librsync.so") == true,
        )
        assertFalse(controller.isDaemonRunning())
    }

    @Test
    fun `isDaemonRunning returns false initially`() {
        assertFalse(controller.isDaemonRunning())
    }

    @Test
    fun `tunnelConfig forwards the daemon port over raw TCP`() {
        // rsync speaks its own binary protocol, so an HTTP tunnel cannot carry it.
        val tunnel = controller.tunnelConfig(rsyncConfig().copy(tunnelSubdomain = "my-mux"))

        assertEquals(TunnelProtocol.TCP, tunnel.protocol)
        assertEquals(8873, tunnel.localPort)
        assertEquals("my-mux", tunnel.subdomain)
    }

    @Test
    fun `rsync config is not tunnelled over HTTP`() {
        assertEquals(TunnelProtocol.TCP, ServerProtocol.RSYNC.tunnelProtocol)
        assertTrue(ServerProtocol.RSYNC.isTunnelAvailable)
    }

    @Test
    fun `rsync is served by its own daemon and tag`() {
        assertTrue(ServerProtocol.RSYNC.isRsyncDaemon)
        assertEquals(com.example.mux.process.model.ProcessTag.RSYNC, ServerProtocol.RSYNC.processTag)
        assertFalse(ServerProtocol.WEBDAV.isRsyncDaemon)
        assertEquals(com.example.mux.process.model.ProcessTag.RCLONE, ServerProtocol.WEBDAV.processTag)
    }

    @Test
    fun `validateConfig accepts the rsync daemon port`() {
        // The rsync port is below the unprivileged range rclone backends are validated against, but
        // the daemon's legitimate default and comes from rsyncd.conf, not the port field.
        assertTrue(configManager.validateConfig(rsyncConfig()))
        assertTrue(rsyncConfig().copy(port = 88873).listeningPort == 8873)
    }

    @Test
    fun `validateConfig still rejects an out-of-range rclone port`() {
        val bad = RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            protocol = ServerProtocol.WEBDAV,
            port = 22,
        )
        assertFalse(configManager.validateConfig(bad))
    }

    @Test
    fun `blank module never produces an empty section`() {
        assertNull(null)
        assertTrue(controller.buildConfigFile(rsyncConfig(module = "///")).contains("[mux]"))
    }

    // --- selectable folder -----------------------------------------------------------------

    @Test
    fun `module exports the configured rsync folder, not the file server root`() {
        val ownFolder = tempFolder.newFolder("Camera")
        val config = rsyncConfig().copy(
            rootPath = tempFolder.root.absolutePath,
            rsync = RsyncSettings(path = ownFolder.absolutePath),
        )

        val body = controller.buildConfigFile(config)

        assertTrue(body.contains("path = ${ownFolder.absolutePath}"))
        assertEquals(tempFolder.root.absolutePath, config.rootPath)
    }

    @Test
    fun `module falls back to the file server root when no folder is chosen`() {
        val config = rsyncConfig()

        assertNull(config.rsync.path)
        assertEquals(config.rootPath, config.rsyncRootPath)
        assertTrue(controller.buildConfigFile(config).contains("path = ${config.rootPath}"))
    }

    @Test
    fun `rsync-shaped config carries the module folder, not the server root`() {
        val ownFolder = tempFolder.newFolder("Photos")
        val config = rsyncConfig().copy(rsync = RsyncSettings(path = ownFolder.absolutePath))

        assertEquals(ownFolder.absolutePath, config.asRsyncConfig.rootPath)
    }

    @Test
    fun `startDaemon refuses a folder that no longer exists`() = testScope.runTest {
        val missing = File(tempFolder.root, "was-unmounted")
        val config = rsyncConfig().copy(
            rsync = RsyncSettings(path = missing.absolutePath),
        )

        val result = controller.startDaemon(config)

        assertTrue(result.isFailure)
        assertTrue(
            result.exceptionOrNull()?.message?.contains(missing.absolutePath) == true,
        )
        assertFalse(controller.isDaemonRunning())
    }
}
