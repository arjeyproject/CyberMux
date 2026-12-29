package com.cybermux.core.model

import kotlinx.serialization.Serializable

/**
 * Explicit 6-stage lifecycle state for every VPN engine in [EngineDescriptor].
 * MuxVpn NEVER presents an engine as operational merely because its source code exists.
 */
@Serializable
enum class EngineLifecycleStage(val rank: Int, val label: String) {
    SOURCE_INCLUDED(0, "Source Included"),
    NATIVE_LIB_LOADED(1, "Native Library Present"),
    ENGINE_INITIALIZED(2, "Engine Initialized"),
    CONFIG_VALID(3, "Configuration Valid"),
    TUNNEL_CONNECTED(4, "Tunnel Connected"),
    TRAFFIC_VERIFIED(5, "Traffic Verified")
}

/**
 * Honest operational readiness status for an engine before or during connection.
 */
@Serializable
enum class EngineAvailabilityStatus(val label: String) {
    READY("Ready"),
    NEEDS_CONFIGURATION("Needs Config"),
    BLOCKED_BY_PROVIDER("Blocked by Provider"),
    NATIVE_LIB_MISSING("Native Lib Missing"),
    UNSUPPORTED("Unsupported")
}

/**
 * Explicit protocol & I/O capability flags used by EngineRegistry and EngineChainManager
 * to enforce real, loop-free, protocol-compatible multi-hop chains.
 */
@Serializable
data class EngineCapabilities(
    val providesLocalSocks5: Boolean = false,
    val providesLocalHttp: Boolean = false,
    val supportsUpstreamSocks5: Boolean = false,
    val supportsUpstreamHttp: Boolean = false,
    val supportsDetourChaining: Boolean = false,
    val supportsPacketTunnel: Boolean = false,
    val supportsDeviceVpn: Boolean = true,
    val supportsProxyOnly: Boolean = false,
    val supportsUdpForwarding: Boolean = false,
    val requiresMapDnsForTun: Boolean = false,
    val supportsMultipleInstances: Boolean = false
)

/**
 * Central EngineRegistry descriptor for a single VPN/proxy engine.
 */
@Serializable
data class EngineDescriptor(
    val engineType: VpnEngineType,
    val displayName: String,
    val coreVersion: String,
    val license: String,
    val availability: EngineAvailabilityStatus,
    val lifecycleStage: EngineLifecycleStage,
    val nativeLibraryPresent: Boolean,
    val nativeLibraryDetail: String,
    val supportedProtocols: List<String>,
    val supportedTransports: List<String>,
    val configurationRequirements: List<String>,
    val vpnServiceRequiredForDeviceMode: Boolean = true,
    val capabilities: EngineCapabilities,
    val isConnected: Boolean = false,
    val lastError: String? = null,
    val diagnosticsSummary: String = ""
)

/**
 * Verified compatibility classification for multi-hop engine chains.
 */
@Serializable
enum class ChainCompatibility(val label: String) {
    SUPPORTED("Supported"),
    SUPPORTED_NEEDS_PROVIDER_CONFIG("Supported (Requires Provider Config)"),
    NOT_TECHNICALLY_SUPPORTED("Not Technically Supported")
}

/**
 * Declarative specification of a two-hop engine chain (`hop1 -> hop2`) audited against
 * real upstream transport and process constraints.
 */
@Serializable
data class EngineChainSpec(
    val id: String,
    val hop1: VpnEngineType,
    val hop2: VpnEngineType,
    val displayName: String,
    val mechanism: String,
    val compatibility: ChainCompatibility,
    val reason: String,
    val requiresMapDns: Boolean = false,
    val supportsUdpExit: Boolean = false
)

@Serializable
data class ActiveChainConfig(
    val enabled: Boolean = false,
    val hop1: VpnEngineType = VpnEngineType.WARP_WIREGUARD,
    val hop2: VpnEngineType = VpnEngineType.TOR
)

/**
 * Explicit source of Psiphon's authorized network configuration.
 * Ordinary users NEVER manually enter SponsorId or PropagationChannelId.
 */
@Serializable
enum class PsiphonConfigSource(val label: String) {
    BUILD_EMBEDDED("Embedded Partner Config"),
    IMPORTED_PARTNER_JSON("Imported Partner JSON"),
    UNCONFIGURED("Awaiting Provider Authorization")
}

/**
 * Explicit exit-country verification result for Tor so MuxVpn never conflates
 * a requested exit country with the actual verified exit node country.
 */
@Serializable
enum class TorExitVerificationStatus(val label: String) {
    NOT_CHECKED("Not Checked"),
    VERIFIED_MATCH("Verified Match"),
    VERIFIED_DIFFERENT("Verified (Different Country)"),
    VERIFIED_ANY("Verified (Auto)"),
    UNVERIFIED("Unverified"),
    FAILED("Verification Failed")
}

/**
 * Least-privilege Cloudflare Scoped API Token permission profiles (Basic vs Advanced).
 */
@Serializable
enum class CloudflarePermissionProfile(
    val titleEn: String,
    val titleFa: String,
    val permissions: List<CloudflarePermissionItem>
) {
    BASIC(
        titleEn = "Basic Profile (Deploy & Tunnel)",
        titleFa = "پروفایل پایه (استقرار و تونل)",
        permissions = listOf(
            CloudflarePermissionItem(
                scope = "Account > Account Settings: Read",
                purposeEn = "Read your Account ID and verify your workers.dev subdomain.",
                purposeFa = "خواندن شناسه حساب و بررسی زیردامنه workers.dev."
            ),
            CloudflarePermissionItem(
                scope = "Account > Workers Scripts: Edit (or Workers Admin)",
                purposeEn = "Create, deploy, update, delete your Personal Worker, and manage its environment variables and secrets.",
                purposeFa = "ساخت، استقرار، بروزرسانی، حذف ورکر شخصی و مدیریت متغیرها و کلیدهای محرمانه."
            )
        )
    ),
    ADVANCED(
        titleEn = "Advanced Profile (Full Dashboard: Domains, Routes, Logs & Quota)",
        titleFa = "پروفایل پیشرفته (داشبورد کامل: دامنه، مسیرها، لاگ و سهمیه)",
        permissions = listOf(
            CloudflarePermissionItem(
                scope = "Account > Account Settings: Read",
                purposeEn = "Read your Account ID and workers.dev subdomain.",
                purposeFa = "خواندن شناسه حساب و زیردامنه workers.dev."
            ),
            CloudflarePermissionItem(
                scope = "Account > Workers Scripts: Edit (or Workers Admin)",
                purposeEn = "Create, deploy, update, delete Workers and manage env variables/secrets.",
                purposeFa = "ساخت، استقرار، بروزرسانی، حذف ورکرها و مدیریت متغیرها و کلیدها."
            ),
            CloudflarePermissionItem(
                scope = "Zone > Workers Routes: Edit",
                purposeEn = "Attach or remove custom domains and zone routes for your Worker.",
                purposeFa = "اتصال یا حذف دامنه‌های اختصاصی و مسیرهای ورکر."
            ),
            CloudflarePermissionItem(
                scope = "Account > Workers Tail: Read (or Workers Metadata Read-Only)",
                purposeEn = "Inspect Worker tail sessions and runtime diagnostics.",
                purposeFa = "بررسی نشست‌های Tail و عیب‌یابی زمان اجرا."
            ),
            CloudflarePermissionItem(
                scope = "Account > Account Analytics: Read",
                purposeEn = "Display your 24-hour Worker requests against the 100,000 req/day Free quota.",
                purposeFa = "نمایش تعداد درخواست‌های ۲۴ ساعته نسبت به سهمیه رایگان ۱۰۰ هزار در روز."
            )
        )
    )
}

@Serializable
data class CloudflarePermissionItem(
    val scope: String,
    val purposeEn: String,
    val purposeFa: String
)

@Serializable
data class CloudflareWorkerBinding(
    val name: String,
    val type: String, // "plain_text", "secret_text", "kv_namespace", etc.
    val textValue: String = "" // populated ONLY for plain_text; ALWAYS empty for secrets
)

@Serializable
data class CloudflareWorkerDomain(
    val id: String,
    val hostname: String,
    val service: String,
    val environment: String = "production",
    val zoneId: String = "",
    val zoneName: String = ""
)

@Serializable
data class CloudflareWorkerRoute(
    val id: String,
    val pattern: String,
    val script: String = "",
    val zoneId: String = "",
    val zoneName: String = ""
)

@Serializable
data class CloudflareZoneSummary(
    val id: String,
    val name: String,
    val status: String = "active"
)

@Serializable
data class CloudflareWorkerTailInfo(
    val id: String = "",
    val url: String = "",
    val expiresAt: String = "",
    val available: Boolean = false,
    val diagnosticsJson: String = "",
    val note: String = ""
)

@Serializable
data class CloudflareWorkerDetails(
    val scriptName: String,
    val compatibilityDate: String = "",
    val usageModel: String = "standard",
    val plainTextVars: List<CloudflareWorkerBinding> = emptyList(),
    val secretNames: List<String> = emptyList(),
    val otherBindings: List<CloudflareWorkerBinding> = emptyList(),
    val customDomains: List<CloudflareWorkerDomain> = emptyList(),
    val routes: List<CloudflareWorkerRoute> = emptyList(),
    val zones: List<CloudflareZoneSummary> = emptyList(),
    val tailInfo: CloudflareWorkerTailInfo? = null,
    val fetchedAtEpochMs: Long = 0L
)
