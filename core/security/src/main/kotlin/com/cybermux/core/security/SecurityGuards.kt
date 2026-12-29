package com.cybermux.core.security

sealed interface TokenValidationResult {
    data object Valid : TokenValidationResult
    data class Rejected(val code: String, val reason: String) : TokenValidationResult
}

object CloudflareTokenValidator {
    private val globalApiKeyHexPattern = Regex("^[a-f0-9]{37}$")
    private val scopedTokenPattern = Regex("^[A-Za-z0-9_\\-.]{32,128}$")

    /**
     * Validates that the user supplied a least-privilege Cloudflare Scoped API Token
     * and explicitly rejects Cloudflare Global API Keys (37-char lowercase hex) or emails.
     */
    fun validate(rawToken: String): TokenValidationResult {
        val token = rawToken.trim()
        if (token.isEmpty()) {
            return TokenValidationResult.Rejected("EMPTY", "API token cannot be empty.")
        }
        if (token.contains("@") || token.contains(" ")) {
            return TokenValidationResult.Rejected(
                "EMAIL_OR_WHITESPACE",
                "Do not enter your Cloudflare email or Global API Key. Paste a Scoped API Token only."
            )
        }
        if (globalApiKeyHexPattern.matches(token)) {
            return TokenValidationResult.Rejected(
                "GLOBAL_API_KEY_FORBIDDEN",
                "Cloudflare Global API Keys (37-char hex) are forbidden for your safety. Create a least-privilege Scoped API Token with Workers Scripts:Edit permission instead."
            )
        }
        if (!scopedTokenPattern.matches(token)) {
            return TokenValidationResult.Rejected(
                "INVALID_FORMAT",
                "Token format is invalid. Expected a Cloudflare Scoped API Token (32–128 URL-safe characters)."
            )
        }
        return TokenValidationResult.Valid
    }
}

object SecretRedactor {
    private val bearerRegex = Regex("(?i)(Bearer\\s+)[A-Za-z0-9_\\-.=+/]{8,}")
    private val headerSecretRegex = Regex("(?i)(X-Auth-Key|X-Admin-Bootstrap|Authorization|PrivateKey|PresharedKey|password|secret|token|uuid|pbk|sid|private_key|SponsorId|PropagationChannelId|Socks5ProxyPassword|HTTPSProxyAuthenticator)\"?\\s*[:=]\\s*\"?[^\\s,;\"'\\]}&]+\"?")
    private val proxyUriCredsRegex = Regex("(?i)((?:vless|trojan|hysteria2|hy2|tuic|socks5|socks4a|socks|ss|http|https)://)([^@\\s/]+)@")
    private val vmessPayloadRegex = Regex("(?i)(vmess://)[A-Za-z0-9_+\\-/=]{12,}")
    private val uuidRegex = Regex("(?i)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b")
    private val base64KeyRegex = Regex("\\b[A-Za-z0-9+/]{42,44}=\\b")

    fun redact(input: String): String {
        var out = bearerRegex.replace(input, "$1[REDACTED]")
        out = proxyUriCredsRegex.replace(out, "$1[REDACTED]@")
        out = vmessPayloadRegex.replace(out, "$1[REDACTED]")
        out = headerSecretRegex.replace(out) { m -> "${m.groupValues[1]}=[REDACTED]" }
        out = uuidRegex.replace(out, "[REDACTED_UUID]")
        out = base64KeyRegex.replace(out, "[REDACTED_KEY]")
        return out
    }
}

object InputSanitizer {
    const val MAX_CONFIG_BYTES = 262_144 // 256 KB
    private val workerNameRegex = Regex("^[a-z0-9][a-z0-9-]{0,61}[a-z0-9]?$")
    private val shellDangerChars = charArrayOf('\u0000', '`', '$', ';', '|', '&', '\n', '\r')

    fun validateConfigPayloadSize(raw: String): Boolean =
        raw.toByteArray(Charsets.UTF_8).size <= MAX_CONFIG_BYTES && !raw.contains('\u0000')

    fun isSafeWorkerScriptName(name: String): Boolean =
        name.length in 1..63 && workerNameRegex.matches(name)

    fun isSafeCliArg(arg: String): Boolean =
        arg.isNotBlank() && arg.length <= 256 && arg.none { it in shellDangerChars } && !arg.contains("..")
}
