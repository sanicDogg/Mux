package com.example.mux.process.repository

import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessLogEntry
import com.example.mux.process.model.ProcessTag
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface ProcessLogRepository {
    val logs: StateFlow<List<ProcessLogEntry>>
    val logStream: SharedFlow<ProcessLogEntry>

    fun addLog(entry: ProcessLogEntry)
    fun addLog(processTag: ProcessTag, source: LogSource, message: String)
    fun clearLogs(processTag: ProcessTag? = null)
    fun getLogsForProcess(processTag: ProcessTag): List<ProcessLogEntry>
}
