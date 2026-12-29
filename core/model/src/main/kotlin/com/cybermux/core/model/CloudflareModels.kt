package com.cybermux.core.model

import kotlinx.serialization.Serializable

@Serializable
data class CloudflareAccountInfo(
    val accountId: String,
    val accountName: String,
    val tokenStatus: String = "active",
    val tokenVerified: Boolean = false,
    val workersSubdomain: String? = null,
    val detectedPermissions: List<String> = emptyList()
)

@Serializable
enum class WorkerTemplateKind(
    val defaultNamePrefix: String,
    val titleEn: String,
    val titleFa: String,
    val supportsVpnTunnel: Boolean = false
) {
    PERSONAL_VLESS_WS_TUNNEL(
        defaultNamePrefix = "cybermux-edge",
        titleEn = "Personal VLESS-over-WS Tunnel (TCP + DoH)",
        titleFa = "تونل شخصی VLESS روی وب‌سوکت (TCP + DoH)",
        supportsVpnTunnel = true
    ),
    PERSONAL_BPB_FULL(
        defaultNamePrefix = "cybermux-bpb",
        titleEn = "Personal Edge Worker — BPB-Inspired (VLESS + Trojan + Subscription)",
        titleFa = "ورکر شخصی لبه — الهام‌گرفته از BPB (VLESS + تروجان + اشتراک)",
        supportsVpnTunnel = true
    ),
    HEALTH_DIAGNOSTICS(
        defaultNamePrefix = "cybermux-diag",
        titleEn = "Health & Edge Diagnostics Worker",
        titleFa = "ورکر سلامت و عیب‌یابی لبه",
        supportsVpnTunnel = false
    ),
    SECURE_HTTP_RELAY(
        defaultNamePrefix = "cybermux-relay",
        titleEn = "Authenticated HTTPS / WebSocket Relay",
        titleFa = "رله امن HTTPS / WebSocket",
        supportsVpnTunnel = false
    ),
    AI_CONNECTIVITY_PROBE(
        defaultNamePrefix = "cybermux-probe",
        titleEn = "Edge Connectivity & Trace Probe",
        titleFa = "تست اتصال و مسیر لبه",
        supportsVpnTunnel = false
    )
}

/**
 * User-owned deployed Personal Cloudflare Worker entry persisted locally in Room.
 * Secret credentials (the worker UUID and Cloudflare API token) are stored ONLY in Android Keystore
 * keyed by [id], never in plaintext database columns or logs.
 */
@Serializable
data class PersonalWorkerConfig(
    val id: String,
    val displayName: String,
    val scriptName: String,
    val accountId: String = "",
    val workerHost: String,
    val workerUrl: String,
    val wsPath: String = "/ws",
    val templateKind: WorkerTemplateKind = WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL,
    val cleanEdgeIp: String = "",
    val proxyIpFallback: String = "",
    val dohUpstream: String = "https://cloudflare-dns.com/dns-query",
    val enableTlsFragment: Boolean = true,
    // BPB-inspired template (PERSONAL_BPB_FULL) extras:
    val enableTrojan: Boolean = true,
    val useTrojanClient: Boolean = false,
    val customDomain: String = "",
    val blockAdsRouting: Boolean = false,
    val nat64Prefix: String = "",
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
    val lastConnectedEpochMs: Long = 0L,
    val lastHealthOk: Boolean? = null,
    val lastHealthLatencyMs: Int? = null,
    val lastHealthColo: String = "",
    val deploymentHistorySummary: String = ""
) {
    val isTunnelCapable: Boolean
        get() = templateKind.supportsVpnTunnel && workerHost.isNotBlank()

    val effectiveServerName: String
        get() = customDomain.trim().ifBlank { workerHost.trim() }

    /** Authenticated subscription URL for the BPB-inspired template (UUID acts as the secret). */
    val subscriptionUrl: String
        get() = if (templateKind == WorkerTemplateKind.PERSONAL_BPB_FULL && workerUrl.isNotBlank()) {
            val uuidPart = "" // UUID is intentionally NOT embedded here; it lives in Keystore.
            workerUrl.trimEnd('/') + "/sub/" + uuidPart
        } else ""
}

@Serializable
data class CloudflareUsageSnapshot(
    val requestsLast24h: Long = 0L,
    val errorsLast24h: Long = 0L,
    val subrequestsLast24h: Long = 0L,
    val freeDailyLimit: Long = 100_000L,
    val permissionAvailable: Boolean = true,
    val fetchedAtEpochMs: Long = 0L,
    val note: String = ""
) {
    val usageFraction: Float
        get() = if (freeDailyLimit <= 0L) 0f else (requestsLast24h.toFloat() / freeDailyLimit.toFloat()).coerceIn(0f, 1f)
}

@Serializable
data class WorkerDeploymentRecord(
    val timestampEpochMs: Long,
    val scriptName: String,
    val action: String,
    val templateKind: WorkerTemplateKind,
    val succeeded: Boolean,
    val latencyMs: Int? = null,
    val detail: String = ""
)

@Serializable
data class CloudflareWorkerSummary(
    val name: String,
    val id: String = name,
    val modifiedOn: String = "",
    val createdOn: String = "",
    val subdomainUrl: String? = null,
    val deploymentStatus: String = "deployed",
    val lastHealthOk: Boolean? = null,
    val lastHealthLatencyMs: Int? = null,
    val lastHealthStatusCode: Int? = null,
    val lastHealthColo: String = "",
    val supportsTunnel: Boolean = false,
    val lastDiagnostic: CloudflareDiagnosticReport? = null
)

@Serializable
data class CloudflareDiagnosticReport(
    val errorCode: String,
    val httpStatus: Int? = null,
    val category: String,
    val summaryEn: String,
    val summaryFa: String,
    val rootCauses: List<String> = emptyList(),
    val remediationSteps: List<String> = emptyList(),
    val isPlatformLimitation: Boolean = false
)
