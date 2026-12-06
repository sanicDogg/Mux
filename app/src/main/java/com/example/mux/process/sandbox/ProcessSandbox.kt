package com.example.mux.process.sandbox

import android.content.Context
import java.io.File

/**
 * Redirects the child process' `HOME`, `TMPDIR` and XDG locations into app-private storage.
 *
 * A native binary forked from an Android app inherits no useful environment: Go's
 * `os.TempDir()` resolves to `/data/local/tmp`, which the app UID cannot write, and
 * `XDG_*` is unset, so tools fall back to the current working directory. Both cases
 * make a nested server write its scratch files outside the sandbox — or fail outright.
 */
class ProcessSandbox(
    val homeDir: File,
    val configHomeDir: File,
    val cacheHomeDir: File,
    val tempDir: File,
) {

    /** Creates the sandbox directories. Blocking; call from a background dispatcher. */
    fun prepare(): ProcessSandbox {
        listOf(homeDir, configHomeDir, cacheHomeDir, tempDir).forEach { it.mkdirs() }
        return this
    }

    /** Snapshot of the environment overrides to merge into [ProcessBuilder.environment]. */
    fun asEnvironment(): Map<String, String> {
        prepare()
        return mapOf(
            ENV_HOME to homeDir.absolutePath,
            ENV_TMPDIR to tempDir.absolutePath,
            ENV_XDG_CONFIG_HOME to configHomeDir.absolutePath,
            ENV_XDG_CACHE_HOME to cacheHomeDir.absolutePath,
        )
    }

    companion object {
        const val ENV_HOME = "HOME"
        const val ENV_TMPDIR = "TMPDIR"
        const val ENV_XDG_CONFIG_HOME = "XDG_CONFIG_HOME"
        const val ENV_XDG_CACHE_HOME = "XDG_CACHE_HOME"

        fun from(context: Context): ProcessSandbox = ProcessSandbox(
            homeDir = context.filesDir,
            configHomeDir = File(context.filesDir, "config"),
            cacheHomeDir = context.cacheDir,
            tempDir = File(context.cacheDir, "tmp"),
        )
    }
}
