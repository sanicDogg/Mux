package com.example.mux.process

import com.example.mux.process.rclone.ClientAddress
import com.example.mux.process.rclone.ClientConnectionHelper
import com.example.mux.process.rclone.CommandLabel
import com.example.mux.process.rclone.ConnectionRoute
import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RsyncSettings
import com.example.mux.process.rclone.ServerCredentialsGenerator
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.process.tuna.TunaPublicUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientConnectionHelperTest {

    private val webdavConfig = RcloneConfig(
        rootPath = "/storage/emulated/0",
        protocol = ServerProtocol.WEBDAV,
        userName = "mux",
        password = "plain-secret",
    )

    private val httpConfig = RcloneConfig(
        rootPath = "/storage/emulated/0",
        protocol = ServerProtocol.HTTP,
        userName = "mux",
        password = "plain-secret",
    )

    private val nfsConfig = RcloneConfig(
        rootPath = "/storage/emulated/0",
        protocol = ServerProtocol.NFS,
    )

    private val rsyncSettings = RsyncSettings()

    private val tunaEndpoint = TunaPublicUrl(
        url = "https://quiet-otter.tuna.am",
        scheme = "https",
        host = "quiet-otter.tuna.am",
    )

    /**
     * The address the helper itself resolves for [host], so the CLI tests exercise the real
     * host/port/URL hand-off rather than a hand-written string.
     */
    private fun localAddress(protocol: ServerProtocol, host: String = "192.168.1.42"): ClientAddress {
        val scheme = requireNotNull(protocol.clientUrlScheme) { "${protocol.label} has no scheme" }
        return ClientAddress(
            host = host,
            port = protocol.defaultPort,
            url = "$scheme://$host:${protocol.defaultPort}",
        )
    }

    @Test
    fun `local WebDAV url points at the device on the server port`() {
        val details = ClientConnectionHelper.forLocal(webdavConfig, "192.168.1.42")!!

        assertEquals(ConnectionRoute.Local("192.168.1.42"), details.route)
        assertEquals("http://mux:plain-secret@192.168.1.42:8080", details.url)
        assertEquals("WebDAV · Local Wi-Fi · port 8080", details.summary)
        assertTrue(details.isAuthenticated)
    }

    @Test
    fun `local url omits userinfo in passwordless mode`() {
        val details = ClientConnectionHelper.forLocal(
            webdavConfig.copy(userName = null, password = null),
            "192.168.1.42",
        )!!

        assertEquals("http://192.168.1.42:8080", details.url)
        assertFalse(details.isAuthenticated)
        assertNull(details.userName)
    }

    @Test
    fun `local route is null when the device has no LAN address`() {
        assertNull(ClientConnectionHelper.forLocal(webdavConfig, null))
        assertNull(ClientConnectionHelper.forLocal(webdavConfig, "  "))
        assertNull(ClientConnectionHelper.forLocal(rsyncSettings, null))
    }

    @Test
    fun `tuna WebDAV url is used verbatim because the tunnel terminates TLS`() {
        val details = ClientConnectionHelper.forTuna(webdavConfig, tunaEndpoint)!!

        assertEquals("https://mux:plain-secret@quiet-otter.tuna.am", details.url)
        assertEquals("WebDAV · Tuna · port 8080", details.summary)
    }

    @Test
    fun `tuna route is null until the tunnel announces itself`() {
        assertNull(ClientConnectionHelper.forTuna(webdavConfig, null))
    }

    @Test
    fun `preferred returns the local route first and falls back to Tuna`() {
        assertEquals(
            ConnectionRoute.Local("10.0.0.5"),
            ClientConnectionHelper.preferred(webdavConfig, "10.0.0.5", tunaEndpoint)!!.route,
        )
        assertEquals(
            ConnectionRoute.Tuna(tunaEndpoint),
            ClientConnectionHelper.preferred(webdavConfig, null, tunaEndpoint)!!.route,
        )
        assertNull(ClientConnectionHelper.preferred(webdavConfig, null, null))
    }

    @Test
    fun `SFTP local url uses the sftp scheme`() {
        val details = ClientConnectionHelper.forLocal(
            RcloneConfig(
                rootPath = "/tmp",
                userName = "mux",
                password = ServerCredentialsGenerator.obscure("plain-secret"),
            ),
            "192.168.1.42",
        )!!

        // The obscured password is recovered so the URL carries something a client can use.
        assertEquals("sftp://mux:plain-secret@192.168.1.42:2022", details.url)
    }

    @Test
    fun `SFTP over a TCP tunnel rebuilds the scheme around the public authority`() {
        val details = ClientConnectionHelper.forTuna(
            RcloneConfig(rootPath = "/tmp"),
            TunaPublicUrl(
                url = "tcp://quiet-otter.tuna.am:23456",
                scheme = "tcp",
                host = "quiet-otter.tuna.am",
                port = 23456,
            ),
        )!!

        assertEquals("sftp://quiet-otter.tuna.am:23456", details.url)
    }

    @Test
    fun `rclone command targets the webdav backend with transfers and modify-window`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            localAddress(ServerProtocol.WEBDAV),
        )

        assertEquals(
            "rclone copy ./PhoneBackup \":webdav,url='http://192.168.1.42:8080',vendor=other," +
                "user='mux',pass='<obscured>':\" --transfers=8 --modify-window=1s -P",
            command.replace(obscuredOf(command), "<obscured>"),
        )
    }

    @Test
    fun `rclone command takes the address from the structured route`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            ClientAddress(host = "192.168.1.42", port = 8080, url = "http://192.168.1.42:8080"),
        )

        assertTrue(
            "--webdav-url takes a full URL, so the scheme belongs in the value",
            command.contains("url='http://192.168.1.42:8080'"),
        )
    }

    @Test
    fun `rclone command keeps the https scheme for a Tuna route`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            ClientAddress(
                host = "quiet-otter.tuna.am",
                port = 443,
                url = "https://quiet-otter.tuna.am",
                authority = "quiet-otter.tuna.am",
            ),
        )

        assertTrue(command.contains("url='https://quiet-otter.tuna.am'"))
    }

    @Test
    fun `rclone command double-quotes the destination so zsh does not split it`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            localAddress(ServerProtocol.WEBDAV),
        )

        // The connection string is full of ':' and ','; unquoted it is shell syntax, not a token.
        assertTrue(
            "the destination must be a single double-quoted shell word",
            command.contains(" \":webdav,"),
        )
        assertTrue(
            "the destination must be closed before the flags",
            command.contains(":\" --transfers=8"),
        )
    }

    @Test
    fun `rclone command ends with progress reporting`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            localAddress(ServerProtocol.WEBDAV),
        )

        assertTrue(command.endsWith("-P"))
    }

    @Test
    fun `rclone command passes the obscured password rather than the plain one`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            localAddress(ServerProtocol.WEBDAV),
        )

        val obscured = obscuredOf(command)
        assertTrue("a backend pass option must be present", obscured.isNotEmpty())
        assertEquals(
            "the obscured value must decrypt back to the configured password",
            "plain-secret",
            ServerCredentialsGenerator.reveal(obscured),
        )
        assertFalse(
            "the plain password must never be handed to a backend option",
            command.contains("plain-secret"),
        )
    }

    @Test
    fun `rclone command reuses the stored obscured password for SFTP`() {
        val obscured = ServerCredentialsGenerator.obscure("plain-secret")
        val command = ClientConnectionHelper.buildRcloneCommand(
            RcloneConfig(rootPath = "/tmp", userName = "mux", password = obscured),
            localAddress(ServerProtocol.SFTP),
        )

        assertTrue(command.contains("pass='$obscured'"))
    }

    @Test
    fun `rclone command omits auth options in passwordless mode`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig.copy(userName = null, password = null),
            localAddress(ServerProtocol.WEBDAV),
        )

        assertFalse(command.contains("user="))
        assertFalse(command.contains("pass="))
        assertTrue(command.contains("url='http://192.168.1.42:8080'"))
    }

    @Test
    fun `rclone command builds an sftp connection string for the SFTP protocol`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            RcloneConfig(rootPath = "/tmp", userName = "mux"),
            localAddress(ServerProtocol.SFTP),
        )

        assertTrue(command.startsWith("rclone copy ./PhoneBackup \":sftp,"))
        // The sftp backend has no `url` option, so the scheme is not part of the value.
        assertFalse(command.contains("url="))
        assertTrue(command.contains("host='192.168.1.42'"))
        assertTrue(command.contains("port=2022"))
        assertTrue(command.contains("user='mux'"))
    }

    @Test
    fun `credentials with a comma stay inside the quoted value`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig.copy(userName = "mux,admin"),
            localAddress(ServerProtocol.WEBDAV),
        )

        // rclone's parser treats ',' as a separator unless the value is quoted, and documents no
        // backslash escape — so the comma must be carried verbatim inside the single quotes.
        assertTrue(command.contains("user='mux,admin'"))
        assertFalse(command.contains("mux\\,admin"))
    }

    @Test
    fun `credentials with a quote are doubled, not backslash-escaped`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig.copy(userName = "mux'admin"),
            localAddress(ServerProtocol.WEBDAV),
        )

        assertTrue(command.contains("user='mux''admin'"))
    }

    // --- HTTP (read-only) ----------------------------------------------------------------

    @Test
    fun `local HTTP url points at the device on the server port`() {
        val details = ClientConnectionHelper.forLocal(httpConfig, "192.168.31.157")!!

        assertEquals("http://mux:plain-secret@192.168.31.157:8080", details.url)
        assertEquals("HTTP · Local Wi-Fi · port 8080", details.summary)
        assertTrue(details.isAuthenticated)
    }

    @Test
    fun `tuna HTTP url is the browser url the tunnel announced`() {
        val details = ClientConnectionHelper.forTuna(httpConfig, tunaEndpoint)!!

        assertEquals("https://mux:plain-secret@quiet-otter.tuna.am", details.url)
    }

    @Test
    fun `HTTP url is passwordless when no credentials are set`() {
        val details = ClientConnectionHelper.forLocal(
            httpConfig.copy(userName = null, password = null),
            "192.168.31.157",
        )!!

        assertEquals("http://192.168.31.157:8080", details.url)
        assertFalse(details.isAuthenticated)
    }

    @Test
    fun `HTTP rclone command pulls from the device instead of pushing to it`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            httpConfig,
            localAddress(ServerProtocol.HTTP, host = "192.168.31.157"),
        )

        // The http backend is read-only, so the remote must be the SOURCE argument.
        assertEquals(
            "rclone copy \":http,url='http://192.168.31.157:8080'," +
                "user='mux',pass='${obscuredOf(command)}':\" ./PhoneBackup --transfers=8 -P",
            command,
        )
        assertTrue(
            "the remote must come before the local path",
            command.indexOf(":http,") < command.indexOf("./PhoneBackup"),
        )
    }

    @Test
    fun `HTTP rclone command omits modify-window because it never writes`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            httpConfig,
            localAddress(ServerProtocol.HTTP, host = "192.168.31.157"),
        )

        assertFalse("--modify-window" in command)
    }

    @Test
    fun `HTTP rclone command passes the obscured password`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            httpConfig,
            localAddress(ServerProtocol.HTTP, host = "192.168.31.157"),
        )

        assertEquals("plain-secret", ServerCredentialsGenerator.reveal(obscuredOf(command)))
        assertFalse(command.contains("pass='plain-secret'"))
    }

    @Test
    fun `HTTP rclone command omits auth options in passwordless mode`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            httpConfig.copy(userName = null, password = null),
            localAddress(ServerProtocol.HTTP, host = "192.168.31.157"),
        )

        assertFalse(command.contains("user="))
        assertFalse(command.contains("pass="))
        assertTrue(command.contains("url='http://192.168.31.157:8080'"))
    }

    @Test
    fun `HTTP rclone command carries the https scheme for a Tuna route`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            httpConfig,
            ClientAddress(
                host = "quiet-otter.tuna.am",
                port = 443,
                url = "https://quiet-otter.tuna.am",
                authority = "quiet-otter.tuna.am",
            ),
        )

        assertTrue(command.contains("url='https://quiet-otter.tuna.am'"))
    }

    @Test
    fun `writable protocols still push local files to the device`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            localAddress(ServerProtocol.WEBDAV),
        )

        assertTrue(
            "a writable backend keeps the local folder as the source",
            command.indexOf("./PhoneBackup") < command.indexOf(":webdav,"),
        )
    }

    // --- NFS -----------------------------------------------------------------------------

    @Test
    fun `local NFS url is the export path the client mounts`() {
        val details = ClientConnectionHelper.forLocal(nfsConfig, "192.168.1.42")!!

        // An NFS export is addressed as host:/ — the port rides in the mount options instead.
        assertEquals("192.168.1.42:/", details.url)
        assertEquals("NFS · Local Wi-Fi · port 2049", details.summary)
    }

    @Test
    fun `local NFS details carry a mount command rather than an rclone copy`() {
        val details = ClientConnectionHelper.forLocal(nfsConfig, "192.168.1.42")!!

        assertEquals(
            "mkdir -p ~/nfs_share\n" +
                "mount -t nfs " +
                "-o port=2049,mountport=2049,nfsvers=3,tcp,resvport,nolock " +
                "192.168.1.42:/ ~/nfs_share",
            details.command,
        )
        assertEquals(
            "the card must label this a mount, not an rclone command",
            CommandLabel.MOUNT,
            details.commandLabel,
        )
    }

    @Test
    fun `NFS mount command pins both port and mountport`() {
        val command = ClientConnectionHelper.buildNfsMountCommand("10.0.0.9", port = 12049)

        // rclone serves NFS and MOUNT on one port, so a client that fell back to rpcbind on 111
        // would find nothing listening. Both options must therefore track --addr.
        assertTrue(command.contains("port=12049"))
        assertTrue(command.contains("mountport=12049"))
        assertTrue(command.contains("nfsvers=3"))
        assertFalse("NFSv4 cannot express an out-of-band port", command.contains("nfsvers=4"))
        assertTrue("the mount point must be created first", command.startsWith("mkdir -p"))
    }

    @Test
    fun `NFS mount always passes nolock`() {
        // rclone's NFS server has no NLM lock manager. A client that negotiates locking stalls on
        // the first open, so this option is load-bearing rather than cosmetic.
        assertTrue("nolock", "nolock" in ClientConnectionHelper.nfsMountOptions())
    }

    @Test
    fun `NFS mount never passes ro because every protocol is served writable`() {
        assertFalse(ClientConnectionHelper.nfsMountOptions().split(",").contains("ro"))
    }

    @Test
    fun `NFS mount point lives under the home directory so no root is needed`() {
        // /mnt is root-only on several distros and absent on ostree systems; $HOME always works
        // and keeps the mount removable by the same unprivileged user.
        assertEquals("~/nfs_share", ClientConnectionHelper.NFS_MOUNT_POINT)
        assertFalse(ClientConnectionHelper.buildNfsMountCommand("10.0.0.9").contains("sudo"))
    }

    @Test
    fun `NFS never advertises a password even when one is configured`() {
        // Switching protocols clears the password, but a stale value must never leak into a
        // protocol that has no way to enforce it.
        val details = ClientConnectionHelper.forLocal(
            nfsConfig.copy(userName = "mux", password = "plain-secret"),
            "192.168.1.42",
        )!!

        assertEquals("192.168.1.42:/", details.url)
        assertNull(details.userName)
        assertNull(details.password)
        assertFalse(details.isAuthenticated)
    }

    @Test
    fun `NFS is never tunnelled because it has no authentication`() {
        // A public URL for an unauthenticated read-write export would expose the whole device.
        assertNull(ClientConnectionHelper.forTuna(nfsConfig, tunaEndpoint))
        assertNull(ClientConnectionHelper.preferred(nfsConfig, null, tunaEndpoint))
    }

    @Test
    fun `NFS still exposes the local route when no tunnel exists`() {
        val details = ClientConnectionHelper.preferred(nfsConfig, "10.0.0.5", tunaEndpoint)!!

        assertEquals(ConnectionRoute.Local("10.0.0.5"), details.route)
    }

    @Test
    fun `other protocols keep the rclone command label`() {
        val details = ClientConnectionHelper.forLocal(webdavConfig, "192.168.1.42")!!

        assertEquals(CommandLabel.RCLONE, details.commandLabel)
        assertTrue(details.command.startsWith("rclone copy"))
    }

    // --- rsync daemon ---------------------------------------------------------------------

    @Test
    fun `local rsync url points at the daemon port and module`() {
        val details = ClientConnectionHelper.forLocal(rsyncSettings, "192.168.1.42")!!

        assertEquals("rsync://192.168.1.42:8873/mux", details.url)
        assertEquals("rsync · Local Wi-Fi · port 8873", details.summary)
        assertEquals(CommandLabel.RSYNC, details.commandLabel)
    }

    @Test
    fun `rsync url uses the daemon port even when a stale rclone port is configured`() {
        // 8080 would be left over from a previous WebDAV selection; the daemon ignores it.
        val details = ClientConnectionHelper.forLocal(
            rsyncSettings.copy(port = 9001),
            "192.168.1.42",
        )!!

        assertEquals("rsync://192.168.1.42:8873/mux", details.url)
    }

    @Test
    fun `rsync command pushes to the module and resumes partial transfers`() {
        val details = ClientConnectionHelper.forLocal(rsyncSettings, "192.168.1.42")!!

        assertEquals(
            "rsync -avh --partial --info=progress2 --modify-window=1 ./PhoneBackup " +
                "rsync://192.168.1.42:8873/mux/",
            details.command,
        )
    }

    @Test
    fun `rsync command prefixes the user when credentials are configured`() {
        val details = ClientConnectionHelper.forLocal(
            rsyncSettings.copy(userName = "mux", password = "plain-secret"),
            "192.168.1.42",
        )!!

        assertTrue(details.command.contains("rsync://mux@192.168.1.42:8873/mux/"))
        // rsyncd takes a password on stdin, never in the URL, so the plain text is not inlined.
        assertFalse(details.url.contains("plain-secret"))
    }

    @Test
    fun `rsync module name is reflected in both the url and the command`() {
        val details = ClientConnectionHelper.forLocal(
            rsyncSettings.copy(moduleName = "photos"),
            "10.0.0.5",
        )!!

        assertTrue(details.command.endsWith("rsync://10.0.0.5:8873/photos/"))
    }

    @Test
    fun `rsync over a TCP tunnel rebuilds the scheme around the public authority`() {
        val details = ClientConnectionHelper.forTuna(
            rsyncSettings,
            TunaPublicUrl(
                url = "tcp://quiet-otter.tuna.am:23456",
                scheme = "tcp",
                host = "quiet-otter.tuna.am",
                port = 23456,
            ),
        )!!

        // The announced port is honoured, because the CLI command is rebuilt from the address.
        assertEquals("rsync://quiet-otter.tuna.am:23456/mux", details.url)
        assertTrue(details.command.endsWith("rsync://quiet-otter.tuna.am:23456/mux/"))
    }

    // --- dashboard hint -------------------------------------------------------------------

    @Test
    fun `connection hint renders a mount command for NFS`() {
        assertEquals(
            "mount -t nfs -o " +
                "port=2049,mountport=2049,nfsvers=3,tcp,resvport,nolock " +
                "<device-ip>:/ ~/nfs_share",
            ClientConnectionHelper.buildConnectionHint(nfsConfig),
        )
    }

    @Test
    fun `connection hint renders a browser url for HTTP`() {
        assertEquals(
            "http://<device-ip>:8080",
            ClientConnectionHelper.buildConnectionHint(httpConfig),
        )
    }

    @Test
    fun `connection hint reflects the active protocol`() {
        assertEquals(
            "sftp -P 2022 muxuser@<device-ip>",
            ClientConnectionHelper.buildConnectionHint(
                RcloneConfig(rootPath = "/tmp", userName = "muxuser")
            ),
        )
        assertEquals(
            "http://<device-ip>:8080",
            ClientConnectionHelper.buildConnectionHint(webdavConfig),
        )
    }

    @Test
    fun `rsync connection hint points at the daemon module`() {
        assertEquals(
            "rsync://<device-ip>:8873/mux/",
            ClientConnectionHelper.buildConnectionHint(RsyncSettings()),
        )
        assertEquals(
            "rsync://<device-ip>:8873/photos/",
            ClientConnectionHelper.buildConnectionHint(RsyncSettings(moduleName = "photos")),
        )
    }

    /** The obscured password the command embedded, for assertions that must ignore its randomness. */
    private fun obscuredOf(command: String): String =
        command.substringAfter("pass='").substringBefore("'")
}
