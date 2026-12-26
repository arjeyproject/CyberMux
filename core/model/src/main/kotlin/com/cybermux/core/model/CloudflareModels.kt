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
    val titleFa: String
) {
    HEALTH_DIAGNOSTICS(
        defaultNamePrefix = "cybermux-diag",
        titleEn = "Health & Edge Diagnostics Worker",
        titleFa = "ورکر سلامت و عیب‌یابی لبه"
    ),
    SECURE_HTTP_RELAY(
        defaultNamePrefix = "cybermux-relay",
        titleEn = "Authenticated HTTPS / WebSocket Relay",
        titleFa = "رله امن HTTPS / WebSocket"
    ),
    AI_CONNECTIVITY_PROBE(
        defaultNamePrefix = "cybermux-probe",
        titleEn = "Edge Connectivity & Trace Probe",
        titleFa = "تست اتصال و مسیر لبه"
    )
}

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
