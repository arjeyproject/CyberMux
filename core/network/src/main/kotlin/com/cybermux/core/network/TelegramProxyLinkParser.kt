package com.cybermux.core.network

import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TelegramProxyKind
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/**
 * Pure-Kotlin, JVM-testable parser for Telegram Proxy Center entries supporting all four
 * explicitly separated proxy categories:
 *
 * 1. **MTProto** (`TelegramProxyKind.MTPROTO`):
 *    - `tg://proxy?server=HOST&port=PORT&secret=SECRET`
 *    - `https://t.me/proxy?...` / `https://telegram.me/proxy?...`
 *    - `host:port:secret` shorthand lines (used by public MTProto lists)
 *    - Supports standard 16-byte (32 hex), `dd`-padded 17-byte (34 hex), `ee` Fake-TLS hex
 *      (`ee` + 16-byte key + ASCII SNI domain hex, >= 36 hex chars), AND Base64url-encoded
 *      MTProto secrets (automatically decoded to canonical hex & Fake-TLS SNI extracted).
 *
 * 2. **SOCKS5** (`TelegramProxyKind.SOCKS5`):
 *    - `tg://socks?server=HOST&port=PORT[&user=U&pass=P]`
 *    - `https://t.me/socks?...` / `https://telegram.me/socks?...`
 *    - `socks5://[user:pass@]host:port` / `socks://[user:pass@]host:port`
 *
 * 3. **HTTP/HTTPS Proxy** (`TelegramProxyKind.HTTP_HTTPS`):
 *    - `http://[user:pass@]host:port` (when an explicit non-web port or credentials are present)
 *    - `https://user:pass@host:port` or explicit `http-proxy://host:port`
 *
 * 4. **Telegram Web** (`TelegramProxyKind.WEB`):
 *    - `https://web.telegram.org/...` or general browser-accessible HTTPS web proxy URLs.
 *
 * Never fabricates proxies or credentials; rejects malformed lines honestly with clear errors.
 */
object TelegramProxyLinkParser {

    private val HEX_CHARS = "0123456789abcdef"
    private val HOST_REGEX = Regex("^[A-Za-z0-9.\\-\\[\\]:]{1,253}$")

    data class ParsedLinks(
        val entries: List<TelegramProxyEndpoint>,
        val errorCount: Int,
        val firstError: String?
    )

    data class DecodedMtprotoSecret(
        val hex: String,
        val variant: String,
        val fakeTlsSni: String = ""
    )

    fun parse(rawText: String, sourceLabel: String = "manual"): ParsedLinks {
        val entries = mutableListOf<TelegramProxyEndpoint>()
        val errors = mutableListOf<String>()
        rawText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
            .distinct()
            .forEach { line ->
                when (val one = parseSingle(line, sourceLabel)) {
                    is SingleResult.Ok -> entries += one.entry
                    is SingleResult.Error -> errors += one.message
                }
            }
        return ParsedLinks(entries = entries, errorCount = errors.size, firstError = errors.firstOrNull())
    }

    /**
     * Validates and canonicalizes an MTProto secret in hex OR Base64/Base64url format.
     * Decodes `ee` Fake-TLS SNI hostname when present.
     */
    fun decodeMtprotoSecret(rawSecret: String): DecodedMtprotoSecret? {
        val clean = rawSecret.trim().replace(" ", "")
        if (clean.isEmpty()) return null

        val hexLower = clean.lowercase()
        val bytes: ByteArray? = if (hexLower.length >= 32 && hexLower.length % 2 == 0 && hexLower.all { it in HEX_CHARS }) {
            ByteArray(hexLower.length / 2) { i ->
                hexLower.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } else {
            // Try Base64url / standard Base64 (Telegram Fake-TLS secrets are frequently distributed in Base64url)
            runCatching {
                val std = clean.replace('-', '+').replace('_', '/')
                val padded = std + "=".repeat((4 - std.length % 4) % 4)
                Base64.getDecoder().decode(padded)
            }.getOrNull()
        }

        if (bytes == null || bytes.size < 16 || bytes.size > 128) return null
        val canonicalHex = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val firstByte = bytes[0].toInt() and 0xff

        return when {
            bytes.size == 16 -> DecodedMtprotoSecret(hex = canonicalHex, variant = "standard")
            bytes.size == 17 && firstByte == 0xdd -> DecodedMtprotoSecret(hex = canonicalHex, variant = "dd-padded")
            bytes.size > 17 && firstByte == 0xee -> {
                val domainBytes = bytes.copyOfRange(17, bytes.size)
                val sni = String(domainBytes, Charsets.US_ASCII).trim()
                if (sni.isNotBlank() && sni.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '-' }) {
                    DecodedMtprotoSecret(hex = canonicalHex, variant = "ee-faketls", fakeTlsSni = sni.lowercase())
                } else {
                    DecodedMtprotoSecret(hex = canonicalHex, variant = "ee-faketls")
                }
            }
            bytes.size == 32 || bytes.size == 33 -> DecodedMtprotoSecret(hex = canonicalHex, variant = "extended")
            else -> null
        }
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
                lower.startsWith("https://t.me/share/proxy?") -> parseMtprotoLink(line, sourceLabel)

            lower.startsWith("tg://socks?") ||
                lower.startsWith("tg://socks5?") ||
                lower.startsWith("https://t.me/socks?") ||
                lower.startsWith("http://t.me/socks?") ||
                lower.startsWith("https://telegram.me/socks?") -> parseTgSocksLink(line, sourceLabel)

            lower.startsWith("socks5://") || lower.startsWith("socks://") -> parseSocksUri(line, sourceLabel)

            lower.startsWith("http-proxy://") || lower.startsWith("https-proxy://") ->
                parseHttpProxyUri(line.replaceFirst("-proxy://", "://", ignoreCase = true), sourceLabel)

            lower.startsWith("https://") || lower.startsWith("http://") -> parseHttpOrWeb(line, sourceLabel)

            // Support `host:port:secret` shorthand (common in public MTProto text feeds)
            line.count { it == ':' } == 2 && !line.contains("://") -> parseMtprotoShorthand(line, sourceLabel)

            else -> SingleResult.Error(
                "Unrecognized proxy line (expected tg://proxy, tg://socks, socks5://, http://host:port, or https://): ${line.take(64)}"
            )
        }
    }

    private fun parseQueryParams(link: String): Map<String, String> {
        val query = link.substringAfter('?', "")
        if (query.isBlank()) return emptyMap()
        return query.substringBefore('#').split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else runCatching {
                    URLDecoder.decode(pair.substring(0, idx), "UTF-8").trim().lowercase() to
                        URLDecoder.decode(pair.substring(idx + 1), "UTF-8").trim()
                }.getOrNull()
            }
            .toMap()
    }

    private fun parseMtprotoLink(link: String, sourceLabel: String): SingleResult {
        val params = parseQueryParams(link)
        if (params.isEmpty()) return SingleResult.Error("MTProto link has no parameters: ${link.take(64)}")
        val server = params["server"].orEmpty().trim()
        val portRaw = params["port"].orEmpty().trim()
        val secretRaw = params["secret"].orEmpty().trim()
        return buildMtprotoEntry(server, portRaw, secretRaw, link, sourceLabel)
    }

    private fun parseMtprotoShorthand(line: String, sourceLabel: String): SingleResult {
        val parts = line.split(':')
        if (parts.size != 3) return SingleResult.Error("Invalid MTProto host:port:secret line: ${line.take(64)}")
        val server = parts[0].trim()
        val portRaw = parts[1].trim()
        val secretRaw = parts[2].trim()
        return buildMtprotoEntry(
            server = server,
            portRaw = portRaw,
            secretRaw = secretRaw,
            rawLink = "tg://proxy?server=$server&port=$portRaw&secret=$secretRaw",
            sourceLabel = sourceLabel
        )
    }

    private fun buildMtprotoEntry(
        server: String,
        portRaw: String,
        secretRaw: String,
        rawLink: String,
        sourceLabel: String
    ): SingleResult {
        if (server.isBlank() || !HOST_REGEX.matches(server)) {
            return SingleResult.Error("MTProto link has an invalid or empty server address.")
        }
        val port = portRaw.toIntOrNull()
            ?: return SingleResult.Error("MTProto link has a non-numeric port: $portRaw")
        if (port !in 1..65535) {
            return SingleResult.Error("MTProto port $port is outside the valid range (1-65535).")
        }
        val decoded = decodeMtprotoSecret(secretRaw)
            ?: return SingleResult.Error(
                "MTProto secret must be valid hex (32/34+ hex chars, including dd/ee Fake-TLS) or Base64url."
            )
        return SingleResult.Ok(
            TelegramProxyEndpoint(
                id = "",
                kind = TelegramProxyKind.MTPROTO,
                server = server,
                port = port,
                secret = decoded.hex,
                fakeTlsSni = decoded.fakeTlsSni,
                secretVariant = decoded.variant,
                rawLink = rawLink,
                sourceLabel = sourceLabel
            )
        )
    }

    private fun parseTgSocksLink(link: String, sourceLabel: String): SingleResult {
        val params = parseQueryParams(link)
        val server = params["server"].orEmpty().trim()
        val port = params["port"]?.toIntOrNull()
        val user = params["user"].orEmpty().trim()
        val pass = params["pass"].orEmpty().trim()
        if (server.isBlank() || !HOST_REGEX.matches(server)) {
            return SingleResult.Error("SOCKS5 Telegram link has an invalid server: ${link.take(64)}")
        }
        if (port == null || port !in 1..65535) {
            return SingleResult.Error("SOCKS5 Telegram link has an invalid port.")
        }
        return SingleResult.Ok(
            TelegramProxyEndpoint(
                id = "",
                kind = TelegramProxyKind.SOCKS5,
                server = server,
                port = port,
                username = user,
                password = pass,
                rawLink = link,
                sourceLabel = sourceLabel
            )
        )
    }

    private fun parseSocksUri(link: String, sourceLabel: String): SingleResult {
        val uri = runCatching { URI(link) }.getOrNull()
            ?: return SingleResult.Error("Malformed SOCKS5 URI: ${link.take(64)}")
        val host = uri.host.orEmpty().trim()
        val port = uri.port
        if (host.isBlank() || port !in 1..65535) {
            return SingleResult.Error("SOCKS5 URI requires both host and port: ${link.take(64)}")
        }
        val userInfo = uri.userInfo.orEmpty()
        val user = if (userInfo.isNotBlank()) URLDecoder.decode(userInfo.substringBefore(':'), "UTF-8") else ""
        val pass = if (':' in userInfo) URLDecoder.decode(userInfo.substringAfter(':'), "UTF-8") else ""
        return SingleResult.Ok(
            TelegramProxyEndpoint(
                id = "",
                kind = TelegramProxyKind.SOCKS5,
                server = host,
                port = port,
                username = user,
                password = pass,
                rawLink = link,
                sourceLabel = sourceLabel
            )
        )
    }

    private fun parseHttpProxyUri(link: String, sourceLabel: String): SingleResult {
        val uri = runCatching { URI(link) }.getOrNull()
            ?: return SingleResult.Error("Malformed HTTP proxy URL: ${link.take(64)}")
        val host = uri.host.orEmpty().trim()
        val scheme = uri.scheme?.lowercase().orEmpty()
        val port = if (uri.port in 1..65535) uri.port else if (scheme == "https") 443 else 8080
        if (host.isBlank()) return SingleResult.Error("HTTP proxy URL has no host: ${link.take(64)}")
        val userInfo = uri.userInfo.orEmpty()
        val user = if (userInfo.isNotBlank()) URLDecoder.decode(userInfo.substringBefore(':'), "UTF-8") else ""
        val pass = if (':' in userInfo) URLDecoder.decode(userInfo.substringAfter(':'), "UTF-8") else ""
        return SingleResult.Ok(
            TelegramProxyEndpoint(
                id = "",
                kind = TelegramProxyKind.HTTP_HTTPS,
                server = host,
                port = port,
                username = user,
                password = pass,
                rawLink = link,
                sourceLabel = sourceLabel
            )
        )
    }

    /**
     * Clearly separates HTTP/HTTPS proxy servers (`http://host:8080`, `http://user:pass@host:3128`)
     * from browser-based Telegram Web URLs (`https://web.telegram.org/...`, `https://my-web-proxy.example/`).
     */
    private fun parseHttpOrWeb(link: String, sourceLabel: String): SingleResult {
        val uri = runCatching { URI(link) }.getOrNull()
            ?: return SingleResult.Error("Malformed URL: ${link.take(64)}")
        val host = uri.host.orEmpty().trim()
        if (host.isBlank()) return SingleResult.Error("URL has no host: ${link.take(64)}")
        val scheme = uri.scheme?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        val hasExplicitProxyPort = uri.port in 1..65535 && uri.port != 80 && uri.port != 443
        val hasAuth = !uri.userInfo.isNullOrBlank()
        val isTelegramWebHost = host.endsWith("telegram.org", ignoreCase = true)

        if (!isTelegramWebHost && (hasAuth || (hasExplicitProxyPort && (path.isBlank() || path == "/")))) {
            return parseHttpProxyUri(link, sourceLabel)
        }

        val port = if (uri.port in 1..65535) uri.port else if (scheme == "https") 443 else 80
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
}
