package com.example.mux.process.rclone

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A generated credential pair.
 *
 * Both encodings are kept because rclone wants a different one per backend: `serve webdav
 * --pass` takes the **plain** password, while `serve sftp --pass` (and every `--*pass` backend
 * option, e.g. `--webdav-pass`) only accepts the **obscured** form.
 */
data class ServerCredentials(
    val userName: String,
    val password: String,
    val obscuredPassword: String,
) {
    /** The exact `--pass` value for [protocol]. */
    fun passwordFor(protocol: ServerProtocol): String =
        if (protocol.requiresObscuredServerPassword) obscuredPassword else password

    /** Copies this pair onto [base], encoded for [base]'s protocol. */
    fun applyTo(base: RcloneConfig): RcloneConfig = base.copy(
        userName = userName,
        password = passwordFor(base.protocol),
    )}

/**
 * Generates ready-to-use Basic-Auth credentials for a publicly exposed server, and implements
 * rclone's password obfuscation.
 *
 * The password alphabet omits look-alike characters (`l`, `I`, `1`, `O`, `0`) and `-`, so the
 * value is safe to read aloud, retype on a desktop, and can never be mistaken for a CLI flag.
 */
object ServerCredentialsGenerator {

    const val DEFAULT_USER_NAME = "mux"

    private const val PASSWORD_LENGTH = 22
    private const val ALPHABET = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    /**
     * rclone's fixed obfuscation key (`cryptKey` in `fs/config/obscure/obscure.go`).
     *
     * It ships in rclone's source, so this is obfuscation, not encryption — it only stops casual
     * shoulder-surfing. It must still match byte for byte, or rclone cannot decrypt what we write.
     */
    private val CRYPT_KEY = byteArrayOf(
        0x9c.toByte(), 0x93.toByte(), 0x5b, 0x48, 0x73, 0x0a, 0x55, 0x4d,
        0x6b, 0xfd.toByte(), 0x7c, 0x63, 0xc8.toByte(), 0x86.toByte(), 0xa9.toByte(), 0x2b,
        0xd3.toByte(), 0x90.toByte(), 0x19, 0x8e.toByte(), 0xb8.toByte(), 0x12, 0x8a.toByte(), 0xfb.toByte(),
        0xf4.toByte(), 0xde.toByte(), 0x16, 0x2b, 0x8b.toByte(), 0x95.toByte(), 0xf6.toByte(), 0x38,
    )

    /** AES block size, which is also the IV length rclone prepends. */
    private const val IV_LENGTH = 16

    /** AES-128/192/256 key length in bytes; [CRYPT_KEY] is AES-256. */
    private const val AES_KEY_LENGTH = 32

    private const val TRANSFORMATION = "AES/CTR/NoPadding"

    fun generate(
        userName: String = DEFAULT_USER_NAME,
        random: SecureRandom = SecureRandom(),
    ): ServerCredentials {
        val password = buildString(PASSWORD_LENGTH) {
            repeat(PASSWORD_LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        }
        return ServerCredentials(
            userName = userName.ifBlank { DEFAULT_USER_NAME },
            password = password,
            obscuredPassword = obscure(password, random),
        )
    }

    /**
     * rclone's `Obscure`: AES-CTR encrypt the value with a random IV, prepend that IV, then
     * encode the whole buffer as unpadded URL-safe Base64.
     *
     * A fresh IV per call means obscuring the same password twice yields different strings —
     * that is expected, and matches rclone.
     */
    fun obscure(plain: String, random: SecureRandom = SecureRandom()): String {
        val iv = ByteArray(IV_LENGTH).also(random::nextBytes)
        val ciphertext = aesCtr(CRYPT_KEY, iv, plain.toByteArray(Charsets.UTF_8))

        return Base64Url.encode(iv + ciphertext)
    }

    /**
     * rclone's `Reveal`: the inverse of [obscure].
     *
     * @return the plain text, or `null` when [obscured] is not a value rclone produced (wrong
     *   Base64, too short, or a password still stored in plain text by an older build).
     */
    fun reveal(obscured: String): String? = runCatching {
        val decoded = Base64Url.decode(obscured)
        require(decoded.size > IV_LENGTH) { "obscured value is too short" }

        val iv = decoded.copyOfRange(0, IV_LENGTH)
        val ciphertext = decoded.copyOfRange(IV_LENGTH, decoded.size)

        // CTR keystream is symmetric, so the same primitive decrypts.
        aesCtr(CRYPT_KEY, iv, ciphertext).toString(Charsets.UTF_8)
    }.getOrNull()

    /**
     * AES-CTR, the primitive rclone's obfuscation is built on.
     *
     * Extracted so it can be checked against a published NIST vector in unit tests — that is the
     * only way to prove the transformation string and key/IV wiring match rclone without shelling
     * out to the real binary.
     */
    internal fun aesCtr(key: ByteArray, iv: ByteArray, input: ByteArray): ByteArray {
        require(key.size == AES_KEY_LENGTH) {
            "key must be $AES_KEY_LENGTH bytes, was ${key.size}"
        }
        require(iv.size == IV_LENGTH) { "IV must be $IV_LENGTH bytes, was ${iv.size}" }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        }
        return cipher.doFinal(input)
    }
}


/**
 * Unpadded, URL-safe Base64 (`base64.RawURLEncoding` in Go), which is what rclone emits.
 *
 * Hand-rolled rather than `java.util.Base64` (API 26, above this module's `minSdk 24`) or
 * `android.util.Base64` (unmocked in JVM unit tests), so the encoding stays pure Kotlin and
 * directly testable.
 */
internal object Base64Url {

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val REVERSE = IntArray(128) { -1 }.also { table ->
        ALPHABET.forEachIndexed { index, char -> table[char.code] = index }
    }

    /** Encodes without `=` padding, as rclone does. */
    fun encode(input: ByteArray): String {
        val out = StringBuilder(((input.size + 2) / 3) * 4)
        var index = 0

        while (index < input.size) {
            val b0 = input[index].toInt() and 0xFF
            val hasB1 = index + 1 < input.size
            val hasB2 = index + 2 < input.size
            val b1 = if (hasB1) input[index + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[index + 2].toInt() and 0xFF else 0

            out.append(ALPHABET[b0 shr 2])
            out.append(ALPHABET[((b0 and 0x03) shl 4) or (b1 shr 4)])
            if (hasB1) out.append(ALPHABET[((b1 and 0x0F) shl 2) or (b2 shr 6)])
            if (hasB2) out.append(ALPHABET[b2 and 0x3F])

            index += 3
        }
        return out.toString()
    }

    /** Accepts both the unpadded form rclone writes and a padded variant. */
    fun decode(input: String): ByteArray {
        val cleaned = input.filterNot { it == '=' || it.isWhitespace() }
        // Standard Base64 may arrive from a hand-edited config; accept it as well.
        val normalized = cleaned.replace('+', '-').replace('/', '_')

        val out = ByteArray(normalized.length * 3 / 4)
        var buffer = 0
        var bits = 0
        var written = 0

        normalized.forEach { char ->
            val value = if (char.code < REVERSE.size) REVERSE[char.code] else -1
            require(value >= 0) { "invalid base64 character '$char'" }

            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[written++] = ((buffer shr bits) and 0xFF).toByte()
            }
        }
        return out.copyOf(written)
    }
}
