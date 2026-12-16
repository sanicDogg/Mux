package com.example.mux.process.model

/**
 * A lifecycle request the user made for a [ProcessTag].
 *
 * Published as soon as the tap happens — before the manager touches the disk or the OS — so the
 * dashboard can acknowledge the press on the very next frame instead of waiting for the child
 * process to report back.
 */
enum class ProcessAction {
    START,
    STOP,
}
