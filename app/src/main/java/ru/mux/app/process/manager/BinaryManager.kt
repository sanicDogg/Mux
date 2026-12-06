package ru.mux.app.process.manager

import android.content.Context
import java.io.File

/**
 * Locates native executables packaged inside the APK.
 *
 * Binaries are resolved **exclusively** from [nativeLibraryDir]. Extracting an executable
 * into `filesDir` and running it is not possible for apps targeting Android 10 or later:
 * the platform enforces W^X and refuses `execve()` on any file inside the writable app
 * home directory, so such a copy can never be launched and no `chmod` changes that.
 */
class BinaryManager(
    val nativeLibraryDir: File?,
) {
    constructor(context: Context) : this(
        nativeLibraryDir = context.applicationInfo.nativeLibraryDir?.let(::File),
    )

    /**
     * Resolves [binaryName] to the packaged file for the current ABI.
     *
     * Accepts `rclone`, `librclone.so` or a full path, and probes the `lib`-prefixed
     * shared-object form first because that is the only naming AGP accepts under `jniLibs`.
     *
     * @return the executable, or `null` when it is not packaged for this ABI.
     */
    fun findBinary(binaryName: String): File? {
        val dir = nativeLibraryDir ?: return null
        if (!dir.isDirectory) return null

        val baseName = File(binaryName).name
        val cleaned = baseName.removePrefix("lib").removeSuffix(".so")

        return sequenceOf("lib$cleaned.so", cleaned, baseName)
            .map { File(dir, it) }
            .firstOrNull { it.isFile }
    }

    fun isBinaryAvailable(binaryName: String): Boolean = findBinary(binaryName) != null

    fun requireBinary(binaryName: String): File =
        findBinary(binaryName) ?: throw BinaryNotFoundException(binaryName, nativeLibraryDir)
}
