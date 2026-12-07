package com.example.mux.process

import com.example.mux.process.tuna.TunaPublicUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TunaPublicUrlTest {

    @Test
    fun `extracts the public url and ignores the loopback destination`() {
        val lines = listOf(
            "[STDOUT] 12:00:01: Tuna tunnel starting",
            "[STDOUT] 12:00:02: Forwarding https://quiet-otter.tuna.am -> 127.0.0.1:8080",
        )

        val endpoint = TunaPublicUrl.fromLogs(lines)!!

        assertEquals("https://quiet-otter.tuna.am", endpoint.url)
        assertEquals("https", endpoint.scheme)
        assertEquals("quiet-otter.tuna.am", endpoint.host)
        assertEquals("quiet-otter.tuna.am", endpoint.authority)
    }

    @Test
    fun `keeps an explicit port in the authority`() {
        val endpoint = TunaPublicUrl.fromLogs(
            listOf("Forwarding tcp://quiet-otter.tuna.am:23456 -> 127.0.0.1:2022")
        )!!

        assertEquals("tcp", endpoint.scheme)
        assertEquals(23456, endpoint.port)
        assertEquals("quiet-otter.tuna.am:23456", endpoint.authority)
    }

    @Test
    fun `returns null before the tunnel announces itself`() {
        assertNull(TunaPublicUrl.fromLogs(listOf("Tuna tunnel starting...")))
        assertNull(TunaPublicUrl.fromLogs(emptyList()))
    }

    @Test
    fun `ignores private and loopback hosts`() {
        val lines = listOf(
            "listening on http://127.0.0.1:8080",
            "bound to http://0.0.0.0:8080",
            "target http://192.168.1.42:8080",
        )

        assertNull(TunaPublicUrl.fromLogs(lines))
    }

    @Test
    fun `returns the last announcement when the tunnel reconnects`() {
        val endpoint = TunaPublicUrl.fromLogs(
            listOf(
                "Forwarding https://first-otter.tuna.am -> 127.0.0.1:8080",
                "connection lost, retrying",
                "Forwarding https://second-otter.tuna.am -> 127.0.0.1:8080",
            )
        )!!

        assertEquals("second-otter.tuna.am", endpoint.host)
    }

    @Test
    fun `tolerates a scheme with surrounding punctuation`() {
        val endpoint = TunaPublicUrl.fromLogs(
            listOf("Tunnel ready: (https://quiet-otter.tuna.am), good to go")
        )!!

        assertEquals("quiet-otter.tuna.am", endpoint.host)
    }
}
