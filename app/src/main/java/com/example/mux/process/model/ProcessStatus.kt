package com.example.mux.process.model

/**
 * Snapshot of a managed process.
 *
 * @param errorMessage the last `stderr` line captured for a failed start or crash, so the
 *   UI can explain *why* a process is not running instead of only showing an exit code.
 */
data class ProcessStatus(
    val tag: ProcessTag,
    val isRunning: Boolean,
    val pid: Long? = null,
    val exitCode: Int? = null,
    val command: List<String> = emptyList(),
    val errorMessage: String? = null,
)
