package com.cybermux.core.model

import kotlinx.serialization.Serializable

/**
 * Distinct Telegram proxy technologies managed by MuxVpn's Telegram Proxy Center.
 * Never mixes Telegram Android app proxies (MTProto / SOCKS5) with browser/HTTP proxies.
 */
@Serializable
enum class TelegramProxyKind {
    MTPROTO,
    SOCKS5,
    HTTP_HTTPS,
    WEB
}

/**
 * A single Telegram proxy entry persisted locally on-device.
 * Reachability is measured with real protocol-matched probes (TCP/TLS, SOCKS5 greeting,
 * HTTP CONNECT/HEAD) and never fabricated.
 */
@Serializable
data class TelegramProxyEndpoint(
    val id: String,
    val kind: TelegramProxyKind,
    val server: String,
    val port: Int,
    /** MTProto secret as lowercase hex (16/17/32/33+ byte forms incl. dd/ee Fake-TLS). Empty for non-MTProto. */
    val secret: String = "",
    /** Optional username for authenticated SOCKS5 / HTTP proxies (stored locally only). */
    val username: String = "",
    /** Optional password for authenticated SOCKS5 / HTTP proxies (never logged). */
    val password: String = "",
    /** Extracted Fake-TLS SNI hostname when an `ee` MTProto secret is parsed. */
    val fakeTlsSni: String = "",
    /** Human-readable secret variant (Standard / Padded dd / Fake-TLS ee). */
    val secretVariant: String = "",
    /** Original share/proxy URI the entry was imported from. */
    val rawLink: String = "",
    val sourceLabel: String = "",
    val displayName: String = "",
    val verifiedReachable: Boolean = false,
    val latencyMs: Int? = null,
    val verifiedCountryCode: String = "",
    val verifiedCountryName: String = "",
    val consecutiveFailures: Int = 0,
    val lastCheckedEpochMs: Long = 0L,
    val lastError: String? = null,
    val isFavorite: Boolean = false,
    val addedAtEpochMs: Long = 0L
) {
    /** Official Telegram native deep link (`tg://proxy` or `tg://socks`) where supported by Telegram Android. */
    fun telegramAppDeepLink(): String? = when (kind) {
        TelegramProxyKind.MTPROTO ->
            "tg://proxy?server=$server&port=$port&secret=$secret"
        TelegramProxyKind.SOCKS5 -> buildString {
            append("tg://socks?server=$server&port=$port")
            if (username.isNotBlank()) append("&user=$username")
            if (password.isNotBlank()) append("&pass=$password")
        }
        TelegramProxyKind.HTTP_HTTPS, TelegramProxyKind.WEB -> null
    }

    /** Rebuilds a canonical shareable HTTPS link or proxy URL. */
    fun shareLink(): String = when (kind) {
        TelegramProxyKind.MTPROTO ->
            "https://t.me/proxy?server=$server&port=$port&secret=$secret"
        TelegramProxyKind.SOCKS5 -> buildString {
            append("https://t.me/socks?server=$server&port=$port")
            if (username.isNotBlank()) append("&user=$username")
            if (password.isNotBlank()) append("&pass=$password")
        }
        TelegramProxyKind.HTTP_HTTPS ->
            if (rawLink.startsWith("http", ignoreCase = true)) rawLink else "http://$server:$port"
        TelegramProxyKind.WEB ->
            if (rawLink.startsWith("http", ignoreCase = true)) rawLink else "https://$server${if (port == 443) "" else ":$port"}"
    }
}

/** Configurable public HTTPS proxy discovery feed for Telegram Proxy Auto Scan. */
@Serializable
data class TelegramProxySource(
    val id: String,
    val name: String,
    val url: String,
    val defaultKind: TelegramProxyKind = TelegramProxyKind.MTPROTO,
    val enabled: Boolean = true
)

/** Result of one reachability measurement for a Telegram proxy. */
@Serializable
data class TelegramProxyProbeResult(
    val reachable: Boolean,
    val latencyMs: Int? = null,
    val verifiedTelegramConnect: Boolean = false,
    val error: String? = null
)
