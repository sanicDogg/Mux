package com.example.mux.process

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.rclone.ClientConnectionHelper
import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.process.rclone.ServerSettings
import com.example.mux.process.rclone.VfsCacheMode
import com.example.mux.process.repository.DefaultProcessLogRepository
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

@OptIn(ExperimentalCoroutinesApi::class)
class RcloneProcessControllerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var logRepository: DefaultProcessLogRepository
    private lateinit var processManager: NativeProcessManager
    private lateinit var binaryManager: BinaryManager
    private lateinit var configManager: RcloneConfigManager
    private lateinit var rcloneController: RcloneProcessController

    @Before
    fun setup() {
        tempFolder.create()
        logRepository = DefaultProcessLogRepository(coroutineScope = testScope)
        processManager = NativeProcessManager(logRepository, coroutineScope = testScope)
        binaryManager = BinaryManager(nativeLibraryDir = null)
        configManager = RcloneConfigManager(tempFolder.root)
        rcloneController = RcloneProcessController(
            processManager = processManager,
            binaryManager = binaryManager,
            configManager = configManager,
            logRepository = logRepository,
        )
    }

    /** Every factory below wraps the rclone half in a snapshot, as production callers do. */
    private fun webdavConfig(
        userName: String? = null,
        password: String? = null,
        port: Int = ServerProtocol.WEBDAV.defaultPort,
        extraFlags: List<String> = emptyList(),
    ) = settings(
        RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            protocol = ServerProtocol.WEBDAV,
            port = port,
            userName = userName,
            password = password,
            extraFlags = extraFlags,
        )
    )

    private fun settings(rclone: RcloneConfig) = ServerSettings(rclone = rclone)

    private fun valueOf(command: List<String>, flag: String): String? =
        command.indexOf(flag).takeIf { it >= 0 }?.let { command.getOrNull(it + 1) }

    private fun httpConfig(
        userName: String? = null,
        password: String? = null,
        port: Int = ServerProtocol.HTTP.defaultPort,
        extraFlags: List<String> = emptyList(),
    ) = settings(
        RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            protocol = ServerProtocol.HTTP,
            port = port,
            userName = userName,
            password = password,
            extraFlags = extraFlags,
        )
    )

    private fun nfsConfig(
        userName: String? = null,
        password: String? = null,
        port: Int = ServerProtocol.NFS.defaultPort,
        extraFlags: List<String> = emptyList(),
    ) = settings(
        RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            protocol = ServerProtocol.NFS,
            port = port,
            userName = userName,
            password = password,
            extraFlags = extraFlags,
        )
    )

    /** The default SFTP server used by the regression tests. */
    private fun sftpConfig() = settings(RcloneConfig(rootPath = tempFolder.root.absolutePath))

    private fun withCacheMode(settings: ServerSettings, mode: VfsCacheMode) =
        settings.copy(rclone = settings.rclone.copy(vfsCacheMode = mode))

    private fun withSubdomain(settings: ServerSettings) =
        settings.copy(rclone = settings.rclone.copy(tunnelSubdomain = "my-mux"))

    // --- NFS backend --------------------------------------------------------------------

    @Test
    fun `buildCommand produces rclone serve nfs invocation`() {
        val command = rcloneController.buildCommand(nfsConfig())

        assertEquals("serve", command[1])
        assertEquals("nfs", command[2])
        assertEquals(tempFolder.root.absolutePath, command[3])
        assertEquals(":2049", valueOf(command, "--addr"))
    }

    @Test
    fun `buildCommand never emits credential flags for NFS`() {
        // serve nfs defines no --user/--pass; emitting one aborts before the port is bound.
        val command = rcloneController.buildCommand(
            nfsConfig(userName = "mux", password = "plain-secret")
        )

        assertFalse(command.contains("--user"))
        assertFalse(command.contains("--pass"))
        assertFalse("serve nfs has no --no-auth flag either", command.contains("--no-auth"))
    }

    @Test
    fun `buildCommand only emits flags serve nfs actually defines`() {
        val command = rcloneController.buildCommand(nfsConfig())

        // VFS/cache flags are shared with every serve backend, so they must still be present.
        // The value is `writes`, not the configured `off`, because NFS cannot write without a
        // cache — see the cache-mode tests above.
        assertEquals("writes", valueOf(command, "--vfs-cache-mode"))
        assertEquals(configManager.vfsCacheDir.absolutePath, valueOf(command, "--cache-dir"))
        assertTrue(command.contains("--no-modtime"))
        assertTrue(command.contains("-v"))
    }

    @Test
    fun `NFS lifts the default off cache mode to writes`() {
        // rclone logs "NFS writes don't work without a cache, the filesystem will be served
        // read-only" and wraps the export read-only unless HaveWrites() — writes or full.
        val command = rcloneController.buildCommand(withCacheMode(nfsConfig(), VfsCacheMode.OFF))

        assertEquals("writes", valueOf(command, "--vfs-cache-mode"))
    }

    @Test
    fun `NFS lifts the minimal cache mode too`() {
        val command = rcloneController.buildCommand(withCacheMode(nfsConfig(), VfsCacheMode.MINIMAL))

        assertEquals("writes", valueOf(command, "--vfs-cache-mode"))
    }

    @Test
    fun `NFS keeps an explicit full cache mode`() {
        val command = rcloneController.buildCommand(withCacheMode(nfsConfig(), VfsCacheMode.FULL))

        assertEquals("full", valueOf(command, "--vfs-cache-mode"))
    }

    @Test
    fun `other backends keep the configured cache mode`() {
        // The constraint is NFS-only; SFTP and WebDAV have real write paths without a cache.
        assertEquals(
            "off",
            valueOf(
                rcloneController.buildCommand(withCacheMode(webdavConfig(), VfsCacheMode.OFF)),
                "--vfs-cache-mode",
            ),
        )
        assertEquals(
            "off",
            valueOf(
                rcloneController.buildCommand(
                    settings(
                        RcloneConfig(
                            rootPath = tempFolder.root.absolutePath,
                            vfsCacheMode = VfsCacheMode.OFF,
                        )
                    )
                ),
                "--vfs-cache-mode",
            ),
        )
    }

    @Test
    fun `buildCommand never emits read-only for any protocol`() {
        // Read-only serving was removed: every protocol is served writable.
        listOf(nfsConfig(), webdavConfig(), httpConfig()).forEach { config ->
            assertFalse(
                "${config.rclone.protocol.label} must not be served read-only",
                rcloneController.buildCommand(config).contains("--read-only"),
            )
        }
    }

    @Test
    fun `NFS has no tunnel because it cannot authenticate callers`() {
        assertNull(
            "a public URL for an unauthenticated read-write export is a storage leak",
            rcloneController.tunnelConfig(nfsConfig()),
        )
    }

    @Test
    fun `connection hint renders a mount command for NFS`() {
        assertEquals(
            "mount -t nfs -o " +
                "port=2049,mountport=2049,nfsvers=3,tcp,resvport,nolock " +
                "<device-ip>:/ ~/nfs_share",
            ClientConnectionHelper.buildConnectionHint(nfsConfig().rclone),
        )
    }

    // --- HTTP backend -------------------------------------------------------------------

    @Test
    fun `buildCommand produces rclone serve http invocation`() {
        val command = rcloneController.buildCommand(httpConfig())

        assertEquals("serve", command[1])
        assertEquals("http", command[2])
        assertEquals(tempFolder.root.absolutePath, command[3])
        assertEquals(":8080", valueOf(command, "--addr"))
    }

    @Test
    fun `buildCommand optimises HTTP the same way as WebDAV`() {
        val command = rcloneController.buildCommand(httpConfig())

        assertEquals("64M", valueOf(command, "--buffer-size"))
        assertTrue("--no-modtime must be present", command.contains("--no-modtime"))
        assertEquals("off", valueOf(command, "--vfs-cache-mode"))
        assertEquals(configManager.vfsCacheDir.absolutePath, valueOf(command, "--cache-dir"))
        assertTrue(command.contains("-v"))
    }

    @Test
    fun `buildCommand never emits no-auth for HTTP`() {
        // serve http serves anonymously without --user, and has no --no-auth flag to begin with.
        assertFalse(rcloneController.buildCommand(httpConfig()).contains("--no-auth"))
    }

    @Test
    fun `buildCommand emits plain text credentials for HTTP`() {
        val command = rcloneController.buildCommand(
            httpConfig(userName = "mux", password = "plain-secret")
        )

        assertEquals("mux", valueOf(command, "--user"))
        assertEquals("plain-secret", valueOf(command, "--pass"))
    }

    @Test
    fun `buildCommand omits credentials for HTTP when only one half is configured`() {
        assertFalse(rcloneController.buildCommand(httpConfig(userName = "mux")).contains("--user"))
        assertFalse(
            rcloneController.buildCommand(httpConfig(password = "plain-secret")).contains("--pass")
        )
    }

    @Test
    fun `HTTP tunnel forwards port 8080 over HTTP`() {
        val tunnel = rcloneController.tunnelConfig(httpConfig())!!

        assertEquals(TunnelProtocol.HTTP, tunnel.protocol)
        assertEquals(8080, tunnel.localPort)
    }

    @Test
    fun `connection hint renders a browser url for HTTP`() {
        assertEquals(
            "http://<device-ip>:8080",
            ClientConnectionHelper.buildConnectionHint(httpConfig().rclone),
        )
    }

    // --- WebDAV backend -----------------------------------------------------------------

    @Test
    fun `buildCommand produces rclone serve webdav invocation`() {
        val command = rcloneController.buildCommand(webdavConfig())

        assertEquals("serve", command[1])
        assertEquals("webdav", command[2])
        assertEquals(tempFolder.root.absolutePath, command[3])
        assertEquals(":8080", valueOf(command, "--addr"))
    }

    @Test
    fun `buildCommand optimises WebDAV for large sequential transfers`() {
        val command = rcloneController.buildCommand(webdavConfig())

        assertEquals("64M", valueOf(command, "--buffer-size"))
        assertTrue("--no-modtime must be present", command.contains("--no-modtime"))
        assertEquals("off", valueOf(command, "--vfs-cache-mode"))
        assertEquals(configManager.vfsCacheDir.absolutePath, valueOf(command, "--cache-dir"))
    }

    @Test
    fun `buildCommand never emits no-auth for WebDAV`() {
        // WebDAV serves anonymously without --user; --no-auth only exists on the sftp backend.
        assertFalse(rcloneController.buildCommand(webdavConfig()).contains("--no-auth"))
    }

    @Test
    fun `buildCommand emits plain text credentials for WebDAV`() {
        val command = rcloneController.buildCommand(
            webdavConfig(userName = "mux", password = "plain-secret")
        )

        assertEquals("mux", valueOf(command, "--user"))
        assertEquals("plain-secret", valueOf(command, "--pass"))
    }

    @Test
    fun `buildCommand omits credentials when only one half is configured`() {
        // rclone would silently serve without auth if just --user were passed.
        val onlyUser = rcloneController.buildCommand(webdavConfig(userName = "mux"))
        val onlyPass = rcloneController.buildCommand(webdavConfig(password = "plain-secret"))

        assertFalse(onlyUser.contains("--user"))
        assertFalse(onlyPass.contains("--pass"))
    }

    @Test
    fun `buildCommand respects an explicit buffer size`() {
        val command = rcloneController.buildCommand(
            webdavConfig(extraFlags = listOf("--buffer-size", "16M"))
        )

        assertEquals(1, command.count { it == "--buffer-size" })
        assertEquals("16M", valueOf(command, "--buffer-size"))
    }

    @Test
    fun `buildCommand adds verbose logging by default`() {
        assertTrue(rcloneController.buildCommand(webdavConfig()).contains("-v"))
    }

    @Test
    fun `buildCommand does not duplicate verbosity when a log level is supplied`() {
        val command = rcloneController.buildCommand(
            webdavConfig(extraFlags = listOf("--log-level", "DEBUG"))
        )

        assertEquals(1, command.count { it == "--log-level" })
        assertFalse(command.contains("-v"))
    }

    @Test
    fun `buildCommand appends extra flags last`() {
        val command = rcloneController.buildCommand(
            webdavConfig(extraFlags = listOf("--log-level", "DEBUG"))
        )

        assertEquals(listOf("--log-level", "DEBUG"), command.takeLast(2))
    }

    // --- SFTP backend (regression) ------------------------------------------------------

    @Test
    fun `buildCommand produces rclone serve sftp invocation`() {
        val command = rcloneController.buildCommand(sftpConfig())

        assertEquals("serve", command[1])
        assertEquals("sftp", command[2])
        assertEquals(":2022", valueOf(command, "--addr"))
    }

    @Test
    fun `buildCommand adds no-auth for SFTP when no credentials are configured`() {
        val command = rcloneController.buildCommand(sftpConfig())

        assertTrue(command.contains("--no-auth"))
        // --buffer-size is a WebDAV-only tuning flag here; SFTP keeps its previous argv.
        assertFalse(command.contains("--buffer-size"))
    }

    @Test
    fun `buildCommand omits no-auth for SFTP when authorized-keys is supplied`() {
        val command = rcloneController.buildCommand(
            settings(
                RcloneConfig(
                    rootPath = tempFolder.root.absolutePath,
                    extraFlags = listOf("--authorized-keys", "/data/keys/authorized_keys"),
                )
            )
        )

        assertFalse(command.contains("--no-auth"))
        assertTrue(command.contains("--authorized-keys"))
    }

    @Test
    fun `buildCommand includes SFTP credentials and cache flags`() {
        val command = rcloneController.buildCommand(
            settings(
                RcloneConfig(
                    rootPath = tempFolder.root.absolutePath,
                    port = 2222,
                    userName = "muxuser",
                    password = "obscured-secret",
                    vfsCacheMode = VfsCacheMode.WRITES,
                )
            )
        )

        assertEquals("muxuser", valueOf(command, "--user"))
        assertEquals("obscured-secret", valueOf(command, "--pass"))
        assertFalse(command.contains("--no-auth"))
        assertFalse(command.contains("--read-only"))
        assertEquals("writes", valueOf(command, "--vfs-cache-mode"))
    }

    // --- Tunnel alignment ---------------------------------------------------------------

    @Test
    fun `tunnelConfig forwards the WebDAV port over HTTP`() {
        val tunnel = rcloneController.tunnelConfig(webdavConfig())!!

        assertEquals(TunnelProtocol.HTTP, tunnel.protocol)
        assertEquals(8080, tunnel.localPort)
        assertEquals("http", tunnel.protocol.value)
    }

    @Test
    fun `tunnelConfig forwards the SFTP port over TCP`() {
        val tunnel = rcloneController.tunnelConfig(sftpConfig())!!

        assertEquals(TunnelProtocol.TCP, tunnel.protocol)
        assertEquals(2022, tunnel.localPort)
    }

    @Test
    fun `tunnelConfig follows a custom port and subdomain`() {
        val tunnel = rcloneController.tunnelConfig(
            withSubdomain(webdavConfig(port = 9000))
        )!!

        assertEquals(9000, tunnel.localPort)
        assertEquals("my-mux", tunnel.subdomain)
    }

    // --- Lifecycle ----------------------------------------------------------------------

    @Test
    fun `startServer rejects an invalid port without spawning a process`() = testScope.runTest {
        val result = rcloneController.startServer(webdavConfig(port = 22))

        assertTrue(result.isFailure)
        assertFalse(rcloneController.isServerRunning())
    }

    @Test
    fun `startServer fails when the binary is not packaged for this ABI`() = testScope.runTest {
        val result = rcloneController.startServer(webdavConfig())

        assertTrue(result.isFailure)
        assertFalse(rcloneController.isServerRunning())
    }

    @Test
    fun `isServerRunning returns false initially`() {
        assertFalse(rcloneController.isServerRunning())
    }

    @Test
    fun `buildConnectionHint is owned by the connection helper`() {
        // The hint is generated next to the real connection strings, so the placeholder shape and
        // the copyable one cannot drift apart.
        assertEquals(
            "sftp -P 2022 muxuser@<device-ip>",
            ClientConnectionHelper.buildConnectionHint(
                RcloneConfig(rootPath = "/tmp", userName = "muxuser")
            ),
        )
        assertEquals(
            "http://<device-ip>:8080",
            ClientConnectionHelper.buildConnectionHint(webdavConfig().rclone),
        )
    }
}
