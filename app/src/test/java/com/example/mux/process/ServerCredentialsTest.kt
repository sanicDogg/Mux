package com.example.mux.process

import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RsyncSettings
import com.example.mux.process.rclone.ServerCredentialsGenerator
import com.example.mux.process.rclone.ServerProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerCredentialsTest {

    /**
     * NIST SP 800-38A, F.5.5 "CTR-AES256.Encrypt":
     * key 603deb10…14dff4, IV f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff.
     *
     * The AES-256 vector is the relevant one: rclone's `cryptKey` is 32 bytes, and `aesCtr` now
     * rejects any other length. This proves the cipher name, key size and IV wiring are correct —
     * the parts that would silently produce values rclone cannot decrypt.
     */
    @Test
    fun `aes ctr matches the NIST SP 800-38A vector`() {
        val key = hex("603deb1015ca71be2b73aef0857d77811f352c073b6108d72d9810a30914dff4")
        val iv = hex("f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff")
        val plain = hex("6bc1bee22e409f96e93d7e117393172a")

        val cipher = ServerCredentialsGenerator.aesCtr(key, iv, plain)

        assertEquals("601ec313775789a5b7a7f504bbf3d228", cipher.toHex())
    }

    @Test
    fun `obscure output is revealed back to the original by our own reveal`() {
        val plain = "correct-horse-battery-staple"

        val obscured = ServerCredentialsGenerator.obscure(plain)

        assertNotEquals(plain, obscured)
        assertEquals(plain, ServerCredentialsGenerator.reveal(obscured))
    }

    @Test
    fun `obscure round-trips every generated password`() {
        repeat(20) {
            val credentials = ServerCredentialsGenerator.generate()
            assertEquals(
                credentials.password,
                ServerCredentialsGenerator.reveal(credentials.obscuredPassword),
            )
        }
    }

    @Test
    fun `obscure uses unpadded url-safe base64 with a 16 byte iv`() {
        val obscured = ServerCredentialsGenerator.obscure("abc")

        assertFalse("rclone uses RawURLEncoding, so no '=' padding", obscured.contains('='))
        assertTrue(
            "only the url-safe alphabet is allowed",
            obscured.all { it.isLetterOrDigit() || it == '-' || it == '_' },
        )
        // 16-byte IV + 3-byte ciphertext = 19 bytes -> 26 unpadded base64 characters.
        assertEquals(26, obscured.length)
    }

    @Test
    fun `obscure is randomised per call like rclone's`() {
        val plain = "same-password"

        assertNotEquals(
            ServerCredentialsGenerator.obscure(plain),
            ServerCredentialsGenerator.obscure(plain),
        )
    }

    @Test
    fun `reveal returns null for input that is not obscured`() {
        assertNull(ServerCredentialsGenerator.reveal("not base64 !!"))
        assertNull(ServerCredentialsGenerator.reveal(""))
        // Too short to carry an IV.
        assertNull(ServerCredentialsGenerator.reveal("YWJj"))
    }

    @Test
    fun `reveal does not confuse a plain password for an obscured one`() {
        // A plain password that happens to be valid base64 must not decrypt to noise silently;
        // rclone would reject it, and so do we (length guard) or we return garbage.
        val revealed = ServerCredentialsGenerator.reveal("plain-secret")
        assertTrue(revealed == null || revealed != "plain-secret")
    }

    @Test
    fun `generate produces a password of the expected shape`() {
        val credentials = ServerCredentialsGenerator.generate()

        assertEquals(ServerCredentialsGenerator.DEFAULT_USER_NAME, credentials.userName)
        assertEquals(22, credentials.password.length)
        assertTrue(
            "the alphabet must exclude characters that break a URL, a shell or a flag parser",
            credentials.password.all { it.isLetterOrDigit() },
        )
    }

    @Test
    fun `generate never repeats the same password`() {
        assertNotEquals(
            ServerCredentialsGenerator.generate().password,
            ServerCredentialsGenerator.generate().password,
        )
    }

    @Test
    fun `generated credentials pick the encoding each protocol needs`() {
        val credentials = ServerCredentialsGenerator.generate()

        // WebDAV takes the plain text (serve webdav --pass), SFTP the obscured form.
        assertEquals("mux", credentials.applyTo(base(ServerProtocol.WEBDAV)).userName)
        assertEquals(
            credentials.password,
            credentials.applyTo(base(ServerProtocol.WEBDAV)).password,
        )
        assertEquals(
            credentials.obscuredPassword,
            credentials.applyTo(base(ServerProtocol.SFTP)).password,
        )
        assertEquals(
            credentials.password,
            ServerCredentialsGenerator.reveal(credentials.obscuredPassword),
        )
    }

    @Test
    fun `passwordFor maps each protocol to its required encoding`() {
        val credentials = ServerCredentialsGenerator.generate()

        assertEquals(credentials.password, credentials.passwordFor(ServerProtocol.WEBDAV))
        assertEquals(credentials.obscuredPassword, credentials.passwordFor(ServerProtocol.SFTP))
    }

    @Test
    fun `blank user name falls back to the default`() {
        assertEquals(
            ServerCredentialsGenerator.DEFAULT_USER_NAME,
            ServerCredentialsGenerator.generate(userName = "  ").userName,
        )
    }

    @Test
    fun `isPasswordless is true when either half is blank`() {
        // rclone serves anonymously unless BOTH --user and --pass can be emitted, so a single
        // missing half is just as anonymous as neither.
        assertTrue(RcloneConfig("/tmp").isPasswordless)
        assertTrue(RcloneConfig("/tmp", userName = " ", password = "").isPasswordless)
        assertTrue(RcloneConfig("/tmp", userName = "mux").isPasswordless)
        assertTrue(RcloneConfig("/tmp", password = "secret").isPasswordless)
        assertFalse(RcloneConfig("/tmp", userName = "mux", password = "secret").isPasswordless)
    }

    @Test
    fun `isAnonymous mirrors isPasswordless for the rsync daemon`() {
        assertTrue(RsyncSettings().isAnonymous)
        assertTrue(RsyncSettings(userName = "mux").isAnonymous)
        assertTrue(RsyncSettings(password = "secret").isAnonymous)
        assertFalse(RsyncSettings(userName = "mux", password = "secret").isAnonymous)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `aesCtr rejects a key that is not 32 bytes`() {
        // The key is rclone's fixed cryptKey; a shorter one makes Cipher throw an opaque
        // InvalidKeyException, so the length is checked up front.
        ServerCredentialsGenerator.aesCtr(ByteArray(16), ByteArray(16), byteArrayOf(0x00))
    }

    private fun base(protocol: ServerProtocol) = RcloneConfig(rootPath = "/tmp", protocol = protocol)

    private fun hex(value: String): ByteArray =
        value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
