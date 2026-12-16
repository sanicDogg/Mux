package com.example.mux.process.model

/**
 * Snapshot of a managed process.
 *
 * @param errorMessage the last `stderr` line captured for a failed start or crash, so the
 *   UI can explain *why* a process is not running instead of only showing an exit code.
 * @param exitCode the code the child reported when it ended on its own, or `null` when it never
 *   ran, is still running, or was stopped on request. See [isFailed].
 */
data class ProcessStatus(
    val tag: ProcessTag,
    val isRunning: Boolean,
    val pid: Long? = null,
    val exitCode: Int? = null,
    val command: List<String> = emptyList(),
    val errorMessage: String? = null,
) {
    val isFailed: Boolean
        get() = !isRunning && exitCode != null && exitCode != EXIT_OK && exitCode != EXIT_UNKNOWN

    companion object {
        /** The child finished successfully. */
        const val EXIT_OK = 0

        /** Published when the exit code could not be read at all. */
        const val EXIT_UNKNOWN = -1
    }
}
