package com.example.mux.process

import com.example.mux.process.rclone.ClientConnectionHelper
import com.example.mux.process.rclone.ConnectionRoute
import com.example.mux.process.rclone.RcloneConfig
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

    private val tunaEndpoint = TunaPublicUrl(
        url = "https://quiet-otter.tuna.am",
        scheme = "https",
        host = "quiet-otter.tuna.am",
    )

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
            TunaPublicUrl(url = "tcp://quiet-otter.tuna.am:23456", scheme = "tcp", host = "quiet-otter.tuna.am", port = 23456),
        )!!

        assertEquals("sftp://quiet-otter.tuna.am:23456", details.url)
    }

    @Test
    fun `rclone command targets the webdav backend with transfers and modify-window`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            "http://192.168.1.42:8080",
        )

        assertTrue(command.startsWith("rclone copy ./PhoneBackup :webdav,"))
        assertTrue(command.contains("url='192.168.1.42:8080'"))
        assertTrue(command.contains("vendor=other"))
        assertTrue(command.contains("user='mux'"))
        assertTrue(command.contains("--transfers=8"))
        assertTrue(command.contains("--modify-window=1s"))
    }

    @Test
    fun `rclone command passes the obscured password rather than the plain one`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig,
            "http://192.168.1.42:8080",
        )

        val obscured = command.substringAfter("pass='").substringBefore("'")
        assertTrue("a backend pass option must be present", obscured.isNotEmpty())
        assertEquals(
            "the obscured value must decrypt back to the configured password",
            "plain-secret",
            ServerCredentialsGenerator.reveal(obscured),
        )
        assertFalse("the plain password must never be handed to a backend option", command.contains("plain-secret"))
    }

    @Test
    fun `rclone command reuses the stored obscured password for SFTP`() {
        val obscured = ServerCredentialsGenerator.obscure("plain-secret")
        val command = ClientConnectionHelper.buildRcloneCommand(
            RcloneConfig(rootPath = "/tmp", userName = "mux", password = obscured),
            "sftp://192.168.1.42:2022",
        )

        assertTrue(command.contains("pass='$obscured'"))
    }

    @Test
    fun `rclone command omits auth options in passwordless mode`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig.copy(userName = null, password = null),
            "http://192.168.1.42:8080",
        )

        assertFalse(command.contains("user="))
        assertFalse(command.contains("pass="))
        assertTrue(command.contains("url='192.168.1.42:8080'"))
    }

    @Test
    fun `rclone command builds an sftp connection string for the SFTP protocol`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            RcloneConfig(rootPath = "/tmp", userName = "mux"),
            "sftp://192.168.1.42:2022",
        )

        assertTrue(command.startsWith("rclone copy ./PhoneBackup :sftp,"))
        assertTrue(command.contains("host='192.168.1.42'"))
        assertTrue(command.contains("port=2022"))
        assertTrue(command.contains("user='mux'"))
    }

    @Test
    fun `credentials with a comma are escaped so the connection string stays parseable`() {
        val command = ClientConnectionHelper.buildRcloneCommand(
            webdavConfig.copy(userName = "mux,admin"),
            "http://192.168.1.42:8080",
        )

        assertTrue(command.contains("user='mux\\,admin'"))
    }
}
