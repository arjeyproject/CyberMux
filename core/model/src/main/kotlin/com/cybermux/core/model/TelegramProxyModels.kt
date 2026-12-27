package com.cybermux.core.model

import kotlinx.serialization.Serializable

/** Kind of Telegram proxy entry managed by the Telegram Proxy Center. */
@Serializable
enum class TelegramProxyKind { MTPROTO, WEB }

/**
 * A single Telegram proxy entry (MTProto proxy link or Telegram Web proxy URL).
 * Secrets are stored only inside this local Room row on-device; nothing is ever
 * uploaded by CyberMux. Reachability is measured with a real TCP/TLS probe and
 * never fabricated.
 */
@Serializable
data class TelegramProxyEndpoint(
    val id: String,
    val kind: TelegramProxyKind,
    val server: String,
    val port: Int,
    /** MTProto secret as lowercase hex (16/17/32/33-byte forms incl. dd/ee prefixes). Empty for WEB. */
    val secret: String = "",
    /** Original tg://proxy or https://t.me/proxy link the entry was imported from. */
    val rawLink: String = "",
    val sourceLabel: String = "",
    val displayName: String = "",
    val verifiedReachable: Boolean = false,
    val latencyMs: Int? = null,
    val consecutiveFailures: Int = 0,
    val lastCheckedEpochMs: Long = 0L,
    val lastError: String? = null,
    val isFavorite: Boolean = false,
    val addedAtEpochMs: Long = 0L
) {
    /** Rebuilds a canonical https://t.me/proxy?... share link (never includes credentials beyond the secret). */
    fun shareLink(): String = when (kind) {
        TelegramProxyKind.MTPROTO ->
            "https://t.me/proxy?server=$server&port=$port&secret=$secret"
        TelegramProxyKind.WEB ->
            if (rawLink.startsWith("http")) rawLink else "https://$server${if (port == 443) "" else ":$port"}"
    }
}

/** Result of one reachability measurement for a Telegram proxy. */
@Serializable
data class TelegramProxyProbeResult(
    val reachable: Boolean,
    val latencyMs: Int? = null,
    val error: String? = null
)
