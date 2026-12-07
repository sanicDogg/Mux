package com.example.mux.process.tuna

/**
 * The public endpoint Tuna announced for the active tunnel.
 *
 * Tuna prints the forwarded address on stdout once the tunnel is live (for example
 * `Forwarding https://quiet-otter.tuna.am -> 127.0.0.1:8080`), so the console stream is the only
 * place the public host can be learned — it is not knowable up front when Tuna picks a random
 * subdomain.
 *
 * @param url the address exactly as announced, e.g. `https://quiet-otter.tuna.am`.
 * @param scheme `https`, `http` or `tcp`.
 * @param host public host name.
 * @param port explicit port, or `null` when the scheme's default applies (443/80).
 */
data class TunaPublicUrl(
    val url: String,
    val scheme: String,
    val host: String,
    val port: Int? = null,
) {
    /** `host` plus the port when one was announced, ready to paste after a scheme. */
    val authority: String get() = if (port != null) "$host:$port" else host

    companion object {
        private const val SCHEMES = "https?|tcp"

        private val URL_PATTERN = Regex(
            """\b($SCHEMES)://([A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?)(?::(\d{1,5}))?"""
        )

        /**
         * Extracts the most recent public address from console lines.
         *
         * Loopback and RFC 1918 addresses are skipped: those are the tunnel's local destination
         * (`-> 127.0.0.1:8080`), never something a desktop client can dial.
         *
         * @return the last public match, or `null` before the tunnel has announced itself.
         */
        fun fromLogs(lines: Sequence<String>): TunaPublicUrl? =
            lines.flatMap { line -> URL_PATTERN.findAll(line) }
                .mapNotNull { match -> match.toPublicUrl() }
                .lastOrNull()

        /** Convenience overload for callers that already hold a list. */
        fun fromLogs(lines: Iterable<String>): TunaPublicUrl? = fromLogs(lines.asSequence())

        private fun MatchResult.toPublicUrl(): TunaPublicUrl? {
            val scheme = groupValues[1]
            val host = groupValues[2]
            if (isPrivateHost(host)) return null

            return TunaPublicUrl(
                url = value,
                scheme = scheme,
                host = host,
                port = groupValues[3].toIntOrNull(),
            )
        }

        private fun isPrivateHost(host: String): Boolean {
            val normalized = host.lowercase()
            return normalized == "localhost" ||
                normalized == "0.0.0.0" ||
                normalized.startsWith("127.") ||
                normalized.startsWith("192.168.") ||
                normalized.startsWith("10.") ||
                normalized.startsWith("172.16.") ||
                normalized.startsWith("172.17.") ||
                normalized.startsWith("172.18.") ||
                normalized.startsWith("172.19.") ||
                normalized.startsWith("172.2") ||
                normalized.startsWith("172.30.") ||
                normalized.startsWith("172.31.") ||
                normalized.endsWith(".local")
        }
    }
}
