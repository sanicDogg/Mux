package com.example.mux.process.manager

import android.content.Context
import java.io.File

class BinaryManager(
    val nativeLibraryDir: File?,
) {
    constructor(context: Context) : this(
        nativeLibraryDir = context.applicationInfo.nativeLibraryDir?.let(::File),
    )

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
