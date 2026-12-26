package com.cybermux.vpn.engines

import android.content.Context
import com.cybermux.core.database.CyberMuxDatabase
import com.cybermux.core.database.toDomain
import com.cybermux.core.database.toEntity
import com.cybermux.core.model.AetherProtocolCapability
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.ConnectionMemoryRecord
import com.cybermux.core.model.DiscoveryCandidateStatus
import com.cybermux.core.model.ProtocolDiscoveryResult
import com.cybermux.core.model.ProtocolDiscoveryState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.core.network.TunnelQualityVerifier
import com.cybermux.vpn.config.AetherCapabilityRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure-Kotlin, JVM-testable policy governing Smart Connect persistent winner memory,
 * network-aware key construction, and failure cooldown suppression.
 */
object SmartConnectMemoryPolicy {
    const val FAILURE_COOLDOWN_MS = 15 * 60 * 1_000L // 15 minutes cooldown for recently failed candidates
    const val WINNER_MAX_AGE_MS = 14L * 24L * 60L * 60L * 1_000L // 14 days

    fun buildNetworkKey(transport: String, ispFingerprint: String): String {
        val cleanTransport = transport.trim().uppercase().ifBlank { "UNKNOWN" }
        val cleanIsp = ispFingerprint.trim().uppercase().ifBlank { "DEFAULT" }
        return "$cleanTransport::$cleanIsp"
    }

    fun recordId(networkKey: String, protocolId: String): String =
        "${networkKey.trim()}::${protocolId.trim()}"

    fun isCoolingDown(record: ConnectionMemoryRecord?, nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (record == null || record.consecutiveFailures <= 0) return false
        return (nowEpochMs - record.lastFailureEpochMs) < FAILURE_COOLDOWN_MS
    }

    fun isEligibleWarmWinner(record: ConnectionMemoryRecord?, nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (record == null) return false
        if (record.consecutiveFailures > 0) return false
        if (record.lastSuccessEpochMs <= 0L) return false
        if ((nowEpochMs - record.lastSuccessEpochMs) > WINNER_MAX_AGE_MS) return false
        return record.qualityScore > 0.0
    }

    fun markSuccess(
        existing: ConnectionMemoryRecord?,
        networkKey: String,
        networkTransport: String,
        ispDisplay: String,
        engine: VpnEngineType,
        protocolId: String,
        protocolLabel: String,
        transportLabel: String,
        profileId: String = "",
        endpointAddress: String = "",
        configParamsJson: String = "",
        connectTimeMs: Int?,
        latencyMs: Int?,
        downloadKbps: Int?,
        uploadKbps: Int?,
        stabilityScore: Double,
        qualityScore: Double,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ConnectionMemoryRecord = ConnectionMemoryRecord(
        id = recordId(networkKey, protocolId),
        networkKey = networkKey,
        networkTransport = networkTransport,
        ispDisplay = ispDisplay,
        engine = engine,
        protocolId = protocolId,
        protocolLabel = protocolLabel,
        transportLabel = transportLabel,
        profileId = profileId,
        endpointAddress = endpointAddress,
        configParamsJson = configParamsJson,
        lastSuccessEpochMs = nowEpochMs,
        lastFailureEpochMs = existing?.lastFailureEpochMs ?: 0L,
        consecutiveFailures = 0,
        successCount = (existing?.successCount ?: 0) + 1,
        lastConnectTimeMs = connectTimeMs,
        lastLatencyMs = latencyMs,
        lastDownloadKbps = downloadKbps,
        lastUploadKbps = uploadKbps,
        stabilityScore = stabilityScore,
        qualityScore = qualityScore
    )

    fun markFailure(
        existing: ConnectionMemoryRecord?,
        networkKey: String,
        networkTransport: String,
        ispDisplay: String,
        engine: VpnEngineType,
        protocolId: String,
        protocolLabel: String,
        transportLabel: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ConnectionMemoryRecord = (existing ?: ConnectionMemoryRecord(
        id = recordId(networkKey, protocolId),
        networkKey = networkKey,
        networkTransport = networkTransport,
        ispDisplay = ispDisplay,
        engine = engine,
        protocolId = protocolId,
        protocolLabel = protocolLabel,
        transportLabel = transportLabel
    )).copy(
        lastFailureEpochMs = nowEpochMs,
        consecutiveFailures = (existing?.consecutiveFailures ?: 0) + 1,
        qualityScore = ((existing?.qualityScore ?: 0.0) * 0.5).coerceAtLeast(0.0)
    )
}

/**
 * Interactive Aether Protocol Discovery Engine.
 * Enumerates verified capabilities from [AetherCapabilityRegistry], launches isolated local SOCKS5 probes,
 * measures real HTTPS reachability, DNS resolution, latency, jitter, and download/upload throughput,
 * ranks candidates using [com.cybermux.core.network.ProtocolQualityScorer], and saves the winner into Room
 * `connection_memory` for instant future Smart Connect reuse on the active network.
 */
class AetherProtocolDiscoveryEngine(
    private val context: Context,
    private val db: CyberMuxDatabase = CyberMuxDatabase.build(context)
) {
    private val verifier = TunnelQualityVerifier(CyberHttpFactory.createBaseClient())

    suspend fun discoverAndRank(
        networkKey: String,
        networkTransport: String,
        ispDisplay: String,
        dnsPrimary: String = "1.1.1.1",
        dnsSecondary: String = "1.0.0.1",
        enableIpv6: Boolean = false,
        maxCandidates: Int = 5,
        onProgress: (ProtocolDiscoveryState) -> Unit,
        onLog: (String) -> Unit
    ): ProtocolDiscoveryState = withContext(Dispatchers.IO) {
        val runner = AetherEngineRunner(context)
        if (!runner.isAvailable()) {
            val empty = ProtocolDiscoveryState(
                isDiscovering = false,
                networkKey = networkKey,
                phaseLabel = "Unavailable",
                summaryMessage = "Aether Core binary (libaether.so) is not packaged for this device ABI."
            )
            onProgress(empty)
            return@withContext empty
        }

        val candidates: List<AetherProtocolCapability> = AetherCapabilityRegistry
            .orderedForDiscovery(preferTcpFirst = false)
            .take(maxCandidates.coerceIn(2, AetherCapabilityRegistry.capabilities.size))

        val initialResults = candidates.map { cap ->
            ProtocolDiscoveryResult(
                candidateId = cap.id,
                engine = VpnEngineType.AETHER_MASQUE,
                protocolLabel = cap.displayName,
                transportLabel = cap.carrierTransport,
                status = DiscoveryCandidateStatus.PENDING
            )
        }.toMutableList()

        val memoryDao = db.connectionMemoryDao()
        var completed = 0

        onProgress(
            ProtocolDiscoveryState(
                isDiscovering = true,
                networkKey = networkKey,
                phaseLabel = "Probing ${candidates.size} Aether v${AetherCapabilityRegistry.AETHER_VERSION} protocols…",
                totalCount = candidates.size,
                results = initialResults.toList()
            )
        )

        try {
            for ((idx, cap) in candidates.withIndex()) {
                val now = System.currentTimeMillis()
                initialResults[idx] = initialResults[idx].copy(status = DiscoveryCandidateStatus.TESTING)
                onProgress(
                    ProtocolDiscoveryState(
                        isDiscovering = true,
                        networkKey = networkKey,
                        phaseLabel = "Testing ${idx + 1}/${candidates.size}",
                        currentCandidateLabel = cap.displayName,
                        completedCount = completed,
                        totalCount = candidates.size,
                        results = initialResults.toList()
                    )
                )

                val connectStart = System.nanoTime()
                val startRes = runner.start(
                    mode = cap.mode,
                    enableIpv6 = enableIpv6,
                    scanMode = AetherScanMode.TURBO,
                    dnsPrimary = dnsPrimary,
                    dnsSecondary = dnsSecondary,
                    enableH2Fragment = cap.defaultEnableFragment,
                    opener = cap.opener,
                    startupTimeoutSec = 18,
                    validateTimeoutSec = 6,
                    preferredSocksPort = 1830 + idx * 2,
                    onLog = onLog
                )
                val connectMs = ((System.nanoTime() - connectStart) / 1_000_000L).toInt().coerceAtLeast(1)

                val socksPort = startRes.getOrNull()
                if (socksPort == null) {
                    val reason = startRes.exceptionOrNull()?.message?.take(120) ?: "Failed to start"
                    initialResults[idx] = initialResults[idx].copy(
                        status = DiscoveryCandidateStatus.FAILED,
                        connectTimeMs = connectMs,
                        failureReason = reason,
                        testedAtEpochMs = now
                    )
                    val existing = memoryDao.getById(SmartConnectMemoryPolicy.recordId(networkKey, cap.id))?.toDomain()
                    memoryDao.upsert(
                        SmartConnectMemoryPolicy.markFailure(
                            existing = existing,
                            networkKey = networkKey,
                            networkTransport = networkTransport,
                            ispDisplay = ispDisplay,
                            engine = VpnEngineType.AETHER_MASQUE,
                            protocolId = cap.id,
                            protocolLabel = cap.displayName,
                            transportLabel = cap.carrierTransport
                        ).toEntity()
                    )
                } else {
                    val verify = verifier.verifyTunnel(
                        localSocksPort = socksPort,
                        connectTimeMs = connectMs,
                        measureThroughput = true,
                        isTor = false
                    )
                    runner.stop()
                    if (verify.ok) {
                        initialResults[idx] = initialResults[idx].copy(
                            status = DiscoveryCandidateStatus.SUCCEEDED,
                            connectTimeMs = connectMs,
                            latencyMs = verify.latencyMs,
                            downloadKbps = verify.downloadKbps,
                            uploadKbps = verify.uploadKbps,
                            dnsVerified = verify.dnsVerified,
                            trafficVerified = true,
                            stabilityScore = verify.stabilityScore,
                            totalScore = verify.totalScore,
                            exitIp = verify.exitIp,
                            testedAtEpochMs = now
                        )
                        val existing = memoryDao.getById(SmartConnectMemoryPolicy.recordId(networkKey, cap.id))?.toDomain()
                        memoryDao.upsert(
                            SmartConnectMemoryPolicy.markSuccess(
                                existing = existing,
                                networkKey = networkKey,
                                networkTransport = networkTransport,
                                ispDisplay = ispDisplay,
                                engine = VpnEngineType.AETHER_MASQUE,
                                protocolId = cap.id,
                                protocolLabel = cap.displayName,
                                transportLabel = cap.carrierTransport,
                                configParamsJson = """{"mode":"${cap.mode.name}","opener":"${cap.opener.name}","fragment":${cap.defaultEnableFragment}}""",
                                connectTimeMs = connectMs,
                                latencyMs = verify.latencyMs,
                                downloadKbps = verify.downloadKbps,
                                uploadKbps = verify.uploadKbps,
                                stabilityScore = verify.stabilityScore,
                                qualityScore = verify.totalScore
                            ).toEntity()
                        )
                    } else {
                        initialResults[idx] = initialResults[idx].copy(
                            status = DiscoveryCandidateStatus.FAILED,
                            connectTimeMs = connectMs,
                            failureReason = verify.error ?: "Tunnel traffic verification failed",
                            testedAtEpochMs = now
                        )
                    }
                }
                completed++
            }
        } catch (ce: CancellationException) {
            runner.stop()
            throw ce
        } finally {
            runner.stop()
        }

        val ranked = initialResults.sortedWith(
            compareByDescending<ProtocolDiscoveryResult> { it.status == DiscoveryCandidateStatus.SUCCEEDED }
                .thenByDescending { it.totalScore }
                .thenBy { it.latencyMs ?: Int.MAX_VALUE }
        )
        val winner = ranked.firstOrNull { it.status == DiscoveryCandidateStatus.SUCCEEDED }
        val finalState = ProtocolDiscoveryState(
            isDiscovering = false,
            networkKey = networkKey,
            phaseLabel = if (winner != null) "Discovery complete" else "No working Aether protocol found",
            completedCount = completed,
            totalCount = candidates.size,
            winnerId = winner?.candidateId,
            results = ranked,
            summaryMessage = if (winner != null) {
                "Best verified: ${winner.protocolLabel} (${winner.latencyMs ?: 0}ms, score ${winner.totalScore.toInt()}/100) — saved to Smart Connect memory."
            } else {
                "No Aether protocol passed real end-to-end verification on this network. Try your Personal Cloudflare Worker or Tor."
            }
        )
        onProgress(finalState)
        finalState
    }
}
