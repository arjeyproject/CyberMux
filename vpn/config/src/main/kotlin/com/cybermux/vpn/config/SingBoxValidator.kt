package com.cybermux.vpn.config

import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ProxyProtocol
import com.cybermux.core.model.VpnEngineType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.util.UUID

data class SingBoxConfigPreview(
    val suggestedName: String,
    val protocolLabel: String,
    val serverHost: String,
    val serverPort: Int,
    val tlsMode: String,
    val transport: String,
    val outboundCount: Int,
    val outboundTypes: List<String>,
    val isRawJson: Boolean
)

data class SingBoxValidationReport(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val preview: SingBoxConfigPreview? = null,
    val profile: ProxyProfile? = null
)

/**
 * Validates sing-box v1.14.11 JSON configurations and supported proxy URIs without silently mutating user input
 * or exposing secrets (passwords, UUIDs, private keys) in previews or error diagnostics.
 */
object SingBoxConfigValidator {

    const val TARGET_SING_BOX_VERSION = "1.14.11"
    private const val MAX_BYTES = 262_144

    private val strictJson = Json { ignoreUnknownKeys = false; isLenient = false }

    val supportedOutboundTypes: Set<String> = setOf(
        "direct", "block", "dns", "selector", "urltest",
        "socks", "http", "shadowsocks", "vmess", "trojan",
        "wireguard", "hysteria", "vless", "shadowtls", "tuic",
        "hysteria2", "tor", "ssh", "anytls"
    )

    private val proxyTypesRequiringServer: Set<String> = setOf(
        "vless", "vmess", "trojan", "shadowsocks", "hysteria2", "tuic", "socks", "http", "ssh", "anytls"
    )

    private val knownTopLevelKeys: Set<String> = setOf(
        "log", "dns", "ntp", "certificate", "endpoints",
        "inbounds", "outbounds", "route", "services", "experimental"
    )

    private val deprecatedLegacyKeys: Map<String, String> = mapOf(
        "geoip" to "Legacy 'geoip' routing options were removed in sing-box 1.12+; use rule_set instead.",
        "geosite" to "Legacy 'geosite' routing options were removed in sing-box 1.12+; use rule_set instead."
    )

    fun validateAndInspect(rawInput: String, customName: String = ""): SingBoxValidationReport {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return SingBoxValidationReport(isValid = false, errors = listOf("Configuration input is empty."))
        }
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return SingBoxValidationReport(isValid = false, errors = listOf("Configuration exceeds 256 KB safety limit."))
        }
        if (trimmed.contains('\u0000')) {
            return SingBoxValidationReport(isValid = false, errors = listOf("Configuration contains invalid null bytes."))
        }

        // Branch 1: Raw sing-box JSON document
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return validateRawSingBoxJson(trimmed, customName)
        }

        // Branch 2: Supported URI link (vless://, vmess://, trojan://, ss://, hysteria2://, tuic://, socks5://)
        val parsed = ProxyUriParser.parseProfile(trimmed, fallbackName = customName)
        return when (parsed) {
            is ConfigParseResult.Error -> SingBoxValidationReport(
                isValid = false,
                errors = listOf(parsed.message)
            )
            is ConfigParseResult.Ok -> {
                val profile = parsed.value
                if (profile.engineType != VpnEngineType.SING_BOX) {
                    return SingBoxValidationReport(
                        isValid = false,
                        errors = listOf(
                            "Detected ${profile.protocol.name} profile (belongs to WARP & WireGuard settings, not sing-box)."
                        )
                    )
                }
                // Verify we can actually synthesize a valid sing-box v1.14.11 config from this URI
                val synth = SingBoxConfigGenerator.buildConfigJson(profile)
                if (synth is ConfigParseResult.Error) {
                    return SingBoxValidationReport(isValid = false, errors = listOf(synth.message))
                }
                val (tlsMode, transport) = extractUriSummary(profile)
                SingBoxValidationReport(
                    isValid = true,
                    preview = SingBoxConfigPreview(
                        suggestedName = profile.name,
                        protocolLabel = profile.protocol.name,
                        serverHost = profile.host,
                        serverPort = profile.port,
                        tlsMode = tlsMode,
                        transport = transport,
                        outboundCount = 1,
                        outboundTypes = listOf(profile.protocol.name.lowercase()),
                        isRawJson = false
                    ),
                    profile = profile
                )
            }
        }
    }

    private fun validateRawSingBoxJson(raw: String, customName: String): SingBoxValidationReport {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (raw.contains("file://", ignoreCase = true) || raw.contains("../")) {
            return SingBoxValidationReport(
                isValid = false,
                errors = listOf("Rejected unsafe filesystem path reference ('file://' or '../') in JSON.")
            )
        }

        val root = try {
            strictJson.parseToJsonElement(raw).jsonObject
        } catch (e: Exception) {
            val cleanMsg = (e.message ?: "Malformed JSON syntax").lineSequence().firstOrNull().orEmpty().take(160)
            return SingBoxValidationReport(
                isValid = false,
                errors = listOf("JSON syntax error: $cleanMsg")
            )
        }

        // Check unknown top-level keys
        root.keys.forEach { key ->
            if (key !in knownTopLevelKeys) {
                warnings += "Unsupported top-level key '$key' for sing-box v$TARGET_SING_BOX_VERSION."
            }
        }

        // Check deprecated route fields (geoip/geosite removed in sing-box 1.12+)
        (root["route"] as? JsonObject)?.let { routeObj ->
            deprecatedLegacyKeys.forEach { (legacyKey, msg) ->
                if (routeObj.containsKey(legacyKey)) warnings += msg
            }
        }

        val outboundsElem = root["outbounds"]
        if (outboundsElem == null) {
            errors += "Missing required 'outbounds' array."
        } else if (outboundsElem !is JsonArray || outboundsElem.isEmpty()) {
            errors += "'outbounds' must be a non-empty JSON array."
        }

        val outboundTypes = mutableListOf<String>()
        var primaryHost = "custom-json"
        var primaryPort = 443
        var primaryProto = "SING-BOX JSON"
        var primaryTls = "Defined in JSON"
        var primaryTransport = "Defined in JSON"

        (outboundsElem as? JsonArray)?.forEachIndexed { idx, elem ->
            val obj = elem as? JsonObject
            if (obj == null) {
                errors += "outbounds[$idx] must be a JSON object."
                return@forEachIndexed
            }
            val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
            if (type.isEmpty()) {
                errors += "outbounds[$idx] is missing required 'type' field."
                return@forEachIndexed
            }
            outboundTypes += type
            if (type !in supportedOutboundTypes) {
                errors += "Unsupported outbound type '$type' in outbounds[$idx] for sing-box v$TARGET_SING_BOX_VERSION."
            }
            if (type in proxyTypesRequiringServer) {
                val server = obj["server"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val port = obj["server_port"]?.jsonPrimitive?.intOrNull ?: -1
                if (server.isEmpty()) {
                    errors += "outbounds[$idx] ($type) is missing 'server'."
                }
                if (port !in 1..65535) {
                    errors += "outbounds[$idx] ($type) has invalid 'server_port' ($port)."
                }
                if (primaryHost == "custom-json" && server.isNotEmpty() && port in 1..65535) {
                    primaryHost = server
                    primaryPort = port
                    primaryProto = type.uppercase()
                    val tlsObj = obj["tls"] as? JsonObject
                    primaryTls = when {
                        (tlsObj?.get("reality") as? JsonObject)?.get("enabled")?.jsonPrimitive?.contentOrNull == "true" -> "REALITY"
                        tlsObj?.get("enabled")?.jsonPrimitive?.contentOrNull == "true" -> "TLS"
                        else -> "None / Custom"
                    }
                    primaryTransport = (obj["transport"] as? JsonObject)
                        ?.get("type")?.jsonPrimitive?.contentOrNull?.uppercase() ?: "TCP / Default"
                }
            }
            // Warn on deprecated legacy special outbounds in sing-box 1.11+
            if (type == "block" || type == "dns") {
                warnings += "Outbound type '$type' is legacy in sing-box 1.11+; modern configs use route actions (reject / hijack-dns)."
            }
        }

        if (root.containsKey("inbounds")) {
            warnings += "CyberMux bridges Android VPN via local SOCKS5 inbound at runtime; your original JSON is saved verbatim without modification."
        }

        if (errors.isNotEmpty()) {
            return SingBoxValidationReport(
                isValid = false,
                errors = errors,
                warnings = warnings
            )
        }

        val suggestedName = customName.ifBlank {
            if (primaryHost != "custom-json") "$primaryProto ($primaryHost)" else "sing-box JSON"
        }.take(64)

        val profile = ProxyProfile(
            id = UUID.randomUUID().toString(),
            name = suggestedName,
            protocol = ProxyProtocol.SING_BOX_JSON,
            engineType = VpnEngineType.SING_BOX,
            host = primaryHost,
            port = primaryPort,
            rawConfig = raw,
            createdAtEpochMs = System.currentTimeMillis()
        )

        return SingBoxValidationReport(
            isValid = true,
            warnings = warnings,
            preview = SingBoxConfigPreview(
                suggestedName = suggestedName,
                protocolLabel = primaryProto,
                serverHost = primaryHost,
                serverPort = primaryPort,
                tlsMode = primaryTls,
                transport = primaryTransport,
                outboundCount = outboundTypes.size,
                outboundTypes = outboundTypes.distinct(),
                isRawJson = true
            ),
            profile = profile
        )
    }

    private fun extractUriSummary(profile: ProxyProfile): Pair<String, String> {
        val raw = profile.rawConfig
        return when (profile.protocol) {
            ProxyProtocol.VLESS, ProxyProtocol.TROJAN, ProxyProtocol.HYSTERIA2, ProxyProtocol.TUIC -> {
                val query = runCatching { URI(raw).rawQuery.orEmpty() }.getOrDefault("")
                val params = query.split('&').mapNotNull { kv ->
                    val i = kv.indexOf('=')
                    if (i > 0) kv.substring(0, i).lowercase() to kv.substring(i + 1).lowercase() else null
                }.toMap()
                val tls = when {
                    params["security"] == "reality" -> "REALITY"
                    params["security"] == "tls" || profile.protocol in setOf(
                        ProxyProtocol.TROJAN, ProxyProtocol.HYSTERIA2, ProxyProtocol.TUIC
                    ) -> "TLS"
                    else -> "None"
                }
                val transport = when {
                    profile.protocol == ProxyProtocol.HYSTERIA2 || profile.protocol == ProxyProtocol.TUIC -> "QUIC"
                    !params["type"].isNullOrBlank() -> params["type"]!!.uppercase()
                    else -> "TCP"
                }
                tls to transport
            }
            ProxyProtocol.VMESS -> "TLS / Auto" to "VMess"
            ProxyProtocol.SHADOWSOCKS -> "AEAD Cipher" to "TCP / UDP"
            ProxyProtocol.SOCKS5 -> "None" to "SOCKS5"
            else -> "Standard" to profile.protocol.name
        }
    }
}
