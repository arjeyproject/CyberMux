package com.cybermux.core.network

import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TelegramProxyKind
import java.net.URI
import java.net.URLDecoder

/**
 * Pure-Kotlin, JVM-testable parser for Telegram proxy share links.
 *
 * Accepted forms:
 *  - `tg://proxy?server=HOST&port=PORT&secret=HEX`
 *  - `https://t.me/proxy?server=HOST&port=PORT&secret=HEX`
 *  - `https://telegram.me/proxy?...` (same query form)
 *  - Any other `https://` / `http://` URL -> stored as a Telegram WEB proxy entry.
 *
 * Rejected honestly (with a per-line error, never silently):
 *  - `tg://socks?...` links (CyberMux stores MTProto & Web entries only),
 *  - MTProto secrets that are not hex or whose length does not match the standard
 *    16 / 17 / 32 / 33-byte secret forms (32 / 34 / 64 / 66 hex chars, including the
 *    `dd` padded and `ee` domain-fronting variants).
 *
 * The parser never talks to the network; ids and timestamps are assigned by the caller.
 */
object TelegramProxyLinkParser {

    /** Standard MTProto secret lengths in hex chars (16/17/32/33 bytes). */
    private val MTPROTO_SECRET_HEX_LENGTHS = setOf(32, 34, 64, 66)
    private val HEX_CHARS = "0123456789abcdef"

    data class ParsedLinks(
        val entries: List<TelegramProxyEndpoint>,
        val errorCount: Int,
        val firstError: String?
    )

    fun parse(rawText: String, sourceLabel: String = "manual"): ParsedLinks {
        val entries = mutableListOf<TelegramProxyEndpoint>()
        val errors = mutableListOf<String>()
        rawText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .forEach { line ->
                when (val one = parseSingle(line, sourceLabel)) {
                    is SingleResult.Ok -> entries += one.entry
                    is SingleResult.Error -> errors += one.message
                }
            }
        return ParsedLinks(entries = entries, errorCount = errors.size, firstError = errors.firstOrNull())
    }

    private sealed interface SingleResult {
        data class Ok(val entry: TelegramProxyEndpoint) : SingleResult
        data class Error(val message: String) : SingleResult
    }

    private fun parseSingle(line: String, sourceLabel: String): SingleResult {
        val lower = line.lowercase()
        return when {
            lower.startsWith("tg://proxy?") ||
                lower.startsWith("https://t.me/proxy?") ||
                lower.startsWith("http://t.me/proxy?") ||
                lower.startsWith("https://telegram.me/proxy?") ||
                lower.startsWith("https://t.me/share/proxy?") -> parseMtproto(line, sourceLabel)

            lower.startsWith("tg://socks") || lower.startsWith("tg://socks5") ->
                SingleResult.Error(
                    "SOCKS5 Telegram links are not supported by the Proxy Center; import an MTProto proxy link instead."
                )

            lower.startsWith("https://") || lower.startsWith("http://") -> parseWeb(line, sourceLabel)

            else -> SingleResult.Error("Unrecognized link (expected tg://proxy or an https:// URL): ${line.take(64)}")
        }
    }

    private fun parseMtproto(link: String, sourceLabel: String): SingleResult {
        val query = link.substringAfter('?', "")
        if (query.isBlank()) {
            return SingleResult.Error("MTProto link has no parameters: ${link.take(64)}")
        }
        val params = query.substringBefore('#').split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) {
                    null
                } else {
                    runCatching {
                        URLDecoder.decode(pair.substring(0, idx), "UTF-8").trim().lowercase() to
                            URLDecoder.decode(pair.substring(idx + 1), "UTF-8").trim()
                    }.getOrNull()
                }
            }
            .toMap()

        val server = params["server"] ?: return SingleResult.Error("MTProto link is missing 'server': ${link.take(64)}")
        val portRaw = params["port"] ?: return SingleResult.Error("MTProto link is missing 'port': ${link.take(64)}")
        val port = portRaw.toIntOrNull() ?: return SingleResult.Error("MTProto link has a non-numeric 'port': $portRaw")
        val secretRaw = params["secret"] ?: return SingleResult.Error("MTProto link is missing 'secret': ${link.take(64)}")

        if (server.isBlank()) {
            return SingleResult.Error("MTProto link has an empty server address.")
        }
        if (port !in 1..65535) {
            return SingleResult.Error("MTProto port $port is outside the valid range (1-65535).")
        }
        val secret = secretRaw.replace(" ", "").lowercase()
        if (secret.isEmpty() || secret.length !in MTPROTO_SECRET_HEX_LENGTHS || secret.any { it !in HEX_CHARS }) {
            return SingleResult.Error(
                "MTProto secret must be hex with a standard 16/17/32/33-byte length (32/34/64/66 hex chars)."
            )
        }

        return SingleResult.Ok(
            TelegramProxyEndpoint(
                id = "",
                kind = TelegramProxyKind.MTPROTO,
                server = server,
                port = port,
                secret = secret,
                rawLink = link,
                sourceLabel = sourceLabel
            )
        )
    }

    private fun parseWeb(link: String, sourceLabel: String): SingleResult {
        val uri = runCatching { URI(link) }.getOrNull()
            ?: return SingleResult.Error("Malformed web proxy URL: ${link.take(64)}")
        val host = uri.host.orEmpty()
        if (host.isBlank()) {
            return SingleResult.Error("Web proxy URL has no host: ${link.take(64)}")
        }
        val port = if (uri.port in 1..65535) {
            uri.port
        } else if (lowercaseScheme(link) == "https") {
            443
        } else {
            80
        }
        return SingleResult.Ok(
            TelegramProxyEndpoint(
                id = "",
                kind = TelegramProxyKind.WEB,
                server = host,
                port = port,
                rawLink = link,
                sourceLabel = sourceLabel
            )
        )
    }

    private fun lowercaseScheme(link: String): String = link.substringBefore("://").lowercase()
}
