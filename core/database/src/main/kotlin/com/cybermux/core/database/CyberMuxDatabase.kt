package com.cybermux.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.ConnectionMemoryRecord
import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.IpType
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ProxyProtocol
import com.cybermux.core.model.PublicProxyEndpoint
import com.cybermux.core.model.ReputationGrade
import com.cybermux.core.model.ScanSessionSummary
import com.cybermux.core.model.ScannedEndpoint
import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TelegramProxyKind
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.model.WorkerTemplateKind
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "scanned_endpoints")
data class ScannedEndpointEntity(
    @PrimaryKey val id: String,
    val ip: String,
    val port: Int,
    val protocol: String,
    val status: String,
    val latencyMs: Int?,
    val medianLatencyMs: Int?,
    val jitterMs: Int?,
    val tcpConnectMs: Int? = null,
    val tlsHandshakeMs: Int? = null,
    val httpsLatencyMs: Int? = null,
    val downloadKbps: Int? = null,
    val packetLossPercent: Double,
    val probesSent: Int,
    val probesSucceeded: Int,
    val qualityScore: Double,
    val ispFingerprint: String,
    val asn: String,
    val isp: String,
    val countryCode: String,
    val region: String,
    val colo: String,
    val ipType: String,
    val reputationGrade: String,
    val compatibleProtocolsCsv: String = "",
    val qualityBadgesCsv: String = "",
    val aiReachable: Boolean? = null,
    val isFavorite: Boolean,
    val lastTestedEpochMs: Long,
    val errorReason: String?
)

@Entity(tableName = "scan_sessions")
data class ScanSessionEntity(
    @PrimaryKey val id: String,
    val startedAtEpochMs: Long,
    val completedAtEpochMs: Long,
    val ispFingerprint: String,
    val ispDisplayName: String,
    val totalTested: Int,
    val verifiedCount: Int,
    val bestEndpointAddress: String?,
    val bestLatencyMs: Int?,
    val bestScore: Double?
)

@Entity(tableName = "proxy_profiles")
data class ProxyProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val protocol: String,
    val engineType: String,
    val host: String,
    val port: Int,
    val rawConfig: String,
    val aetherMode: String,
    val nat64Country: String,
    val exitLocationFilter: String,
    val endpointOverride: String,
    val createdAtEpochMs: Long,
    val lastLatencyMs: Int?,
    val isFavorite: Boolean
)

/**
 * Privacy-safe Smart Connect persistent winner memory (network-aware).
 * Stores ONLY non-sensitive protocol/transport/performance metadata — never keys or tokens.
 */
@Entity(tableName = "connection_memory")
data class ConnectionMemoryEntity(
    @PrimaryKey val id: String,
    val networkKey: String,
    val networkTransport: String,
    val ispDisplay: String,
    val engine: String,
    val protocolId: String,
    val protocolLabel: String,
    val transportLabel: String,
    val profileId: String,
    val endpointAddress: String,
    val configParamsJson: String,
    val lastSuccessEpochMs: Long,
    val lastFailureEpochMs: Long,
    val consecutiveFailures: Int,
    val successCount: Int,
    val lastConnectTimeMs: Int?,
    val lastLatencyMs: Int?,
    val lastDownloadKbps: Int?,
    val lastUploadKbps: Int?,
    val stabilityScore: Double,
    val qualityScore: Double
)

/**
 * User-owned Personal Cloudflare Workers.
 * Sensitive credentials (UUID, Cloudflare API token) stay encrypted in KeystoreSecureVault.
 */
@Entity(tableName = "personal_workers")
data class PersonalWorkerEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val scriptName: String,
    val accountId: String,
    val workerHost: String,
    val workerUrl: String,
    val wsPath: String,
    val templateKind: String,
    val cleanEdgeIp: String,
    val proxyIpFallback: String,
    val dohUpstream: String,
    val enableTlsFragment: Boolean,
    // BPB-inspired template extras (schema v3 & v4):
    val enableTrojan: Boolean,
    val useTrojanClient: Boolean = false,
    val customDomain: String = "",
    val blockAdsRouting: Boolean,
    val nat64Prefix: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val lastConnectedEpochMs: Long,
    val lastHealthOk: Boolean?,
    val lastHealthLatencyMs: Int?,
    val lastHealthColo: String,
    val deploymentHistorySummary: String
)

/**
 * Validated free / user-provided public proxy endpoints with failure tracking and exit-IP verification.
 */
@Entity(tableName = "public_proxy_endpoints")
data class PublicProxyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val rawUri: String,
    val sourceLabel: String,
    val verifiedReachable: Boolean,
    val latencyMs: Int?,
    val verifiedExitIp: String,
    val verifiedCountryCode: String,
    val aiReachable: Boolean?,
    val consecutiveFailures: Int,
    val lastCheckedEpochMs: Long,
    val lastError: String?
)

fun ScannedEndpointEntity.toDomain(): ScannedEndpoint {
    val domainStatus = runCatching { EndpointStatus.valueOf(status) }.getOrDefault(EndpointStatus.UNTESTED)
    val derivedCategory = when {
        protocol == "CF-Edge-TLS" -> com.cybermux.core.model.ScanResultCategory.CLEAN_IP_CANDIDATE
        protocol.startsWith("WG-Custom") -> com.cybermux.core.model.ScanResultCategory.WIREGUARD_SERVER_ENDPOINT
        else -> com.cybermux.core.model.ScanResultCategory.WARP_COMPATIBLE_ENDPOINT
    }
    val derivedStage = when {
        protocol == "CF-Edge-TLS" && (domainStatus == EndpointStatus.VERIFIED || domainStatus == EndpointStatus.DEGRADED) ->
            com.cybermux.core.model.EndpointVerificationStage.PROTOCOL_COMPATIBLE
        protocol == "CF-Edge-TLS" && tcpConnectMs != null ->
            com.cybermux.core.model.EndpointVerificationStage.REACHABLE
        probesSucceeded > 0 && domainStatus != EndpointStatus.UNAVAILABLE ->
            com.cybermux.core.model.EndpointVerificationStage.AUTHENTICATED
        else -> com.cybermux.core.model.EndpointVerificationStage.DISCOVERED
    }
    return ScannedEndpoint(
        id = id,
        ip = ip,
        port = port,
        protocol = protocol,
        status = domainStatus,
        category = derivedCategory,
        verificationStage = derivedStage,
        latencyMs = latencyMs,
        medianLatencyMs = medianLatencyMs,
        jitterMs = jitterMs,
        tcpConnectMs = tcpConnectMs,
        tlsHandshakeMs = tlsHandshakeMs,
        httpsLatencyMs = httpsLatencyMs,
        downloadKbps = downloadKbps,
        packetLossPercent = packetLossPercent,
        probesSent = probesSent,
        probesSucceeded = probesSucceeded,
        qualityScore = qualityScore,
        ispFingerprint = ispFingerprint,
        asn = asn,
        isp = isp,
        countryCode = countryCode,
        region = region,
        colo = colo,
        ipType = runCatching { IpType.valueOf(ipType) }.getOrDefault(IpType.UNKNOWN),
        reputationGrade = runCatching { ReputationGrade.valueOf(reputationGrade) }.getOrDefault(ReputationGrade.UNKNOWN),
        compatibleProtocols = compatibleProtocolsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        qualityBadges = qualityBadgesCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        aiReachable = aiReachable,
        isFavorite = isFavorite,
        lastTestedEpochMs = lastTestedEpochMs,
        errorReason = errorReason
    )
}

fun ScannedEndpoint.toEntity(): ScannedEndpointEntity = ScannedEndpointEntity(
    id = id,
    ip = ip,
    port = port,
    protocol = protocol,
    status = status.name,
    latencyMs = latencyMs,
    medianLatencyMs = medianLatencyMs,
    jitterMs = jitterMs,
    tcpConnectMs = tcpConnectMs,
    tlsHandshakeMs = tlsHandshakeMs,
    httpsLatencyMs = httpsLatencyMs,
    downloadKbps = downloadKbps,
    packetLossPercent = packetLossPercent,
    probesSent = probesSent,
    probesSucceeded = probesSucceeded,
    qualityScore = qualityScore,
    ispFingerprint = ispFingerprint,
    asn = asn,
    isp = isp,
    countryCode = countryCode,
    region = region,
    colo = colo,
    ipType = ipType.name,
    reputationGrade = reputationGrade.name,
    compatibleProtocolsCsv = compatibleProtocols.joinToString(","),
    qualityBadgesCsv = qualityBadges.joinToString(","),
    aiReachable = aiReachable,
    isFavorite = isFavorite,
    lastTestedEpochMs = lastTestedEpochMs,
    errorReason = errorReason
)

fun ScanSessionEntity.toDomain(): ScanSessionSummary = ScanSessionSummary(
    id = id,
    startedAtEpochMs = startedAtEpochMs,
    completedAtEpochMs = completedAtEpochMs,
    ispFingerprint = ispFingerprint,
    ispDisplayName = ispDisplayName,
    totalTested = totalTested,
    verifiedCount = verifiedCount,
    bestEndpointAddress = bestEndpointAddress,
    bestLatencyMs = bestLatencyMs,
    bestScore = bestScore
)

fun ScanSessionSummary.toEntity(): ScanSessionEntity = ScanSessionEntity(
    id = id,
    startedAtEpochMs = startedAtEpochMs,
    completedAtEpochMs = completedAtEpochMs,
    ispFingerprint = ispFingerprint,
    ispDisplayName = ispDisplayName,
    totalTested = totalTested,
    verifiedCount = verifiedCount,
    bestEndpointAddress = bestEndpointAddress,
    bestLatencyMs = bestLatencyMs,
    bestScore = bestScore
)

fun ProxyProfileEntity.toDomain(): ProxyProfile = ProxyProfile(
    id = id,
    name = name,
    protocol = runCatching { ProxyProtocol.valueOf(protocol) }.getOrDefault(ProxyProtocol.AETHER_MASQUE),
    engineType = runCatching { VpnEngineType.valueOf(engineType) }.getOrDefault(VpnEngineType.AETHER_MASQUE),
    host = host,
    port = port,
    rawConfig = rawConfig,
    aetherMode = runCatching { AetherProtocolMode.valueOf(aetherMode) }.getOrDefault(AetherProtocolMode.MASQUE_H3),
    nat64Country = nat64Country,
    exitLocationFilter = exitLocationFilter,
    endpointOverride = endpointOverride,
    createdAtEpochMs = createdAtEpochMs,
    lastLatencyMs = lastLatencyMs,
    isFavorite = isFavorite
)

fun ProxyProfile.toEntity(): ProxyProfileEntity = ProxyProfileEntity(
    id = id,
    name = name,
    protocol = protocol.name,
    engineType = engineType.name,
    host = host,
    port = port,
    rawConfig = rawConfig,
    aetherMode = aetherMode.name,
    nat64Country = nat64Country,
    exitLocationFilter = exitLocationFilter,
    endpointOverride = endpointOverride,
    createdAtEpochMs = createdAtEpochMs,
    lastLatencyMs = lastLatencyMs,
    isFavorite = isFavorite
)

fun ConnectionMemoryEntity.toDomain(): ConnectionMemoryRecord = ConnectionMemoryRecord(
    id = id,
    networkKey = networkKey,
    networkTransport = networkTransport,
    ispDisplay = ispDisplay,
    engine = runCatching { VpnEngineType.valueOf(engine) }.getOrDefault(VpnEngineType.AETHER_MASQUE),
    protocolId = protocolId,
    protocolLabel = protocolLabel,
    transportLabel = transportLabel,
    profileId = profileId,
    endpointAddress = endpointAddress,
    configParamsJson = configParamsJson,
    lastSuccessEpochMs = lastSuccessEpochMs,
    lastFailureEpochMs = lastFailureEpochMs,
    consecutiveFailures = consecutiveFailures,
    successCount = successCount,
    lastConnectTimeMs = lastConnectTimeMs,
    lastLatencyMs = lastLatencyMs,
    lastDownloadKbps = lastDownloadKbps,
    lastUploadKbps = lastUploadKbps,
    stabilityScore = stabilityScore,
    qualityScore = qualityScore
)

fun ConnectionMemoryRecord.toEntity(): ConnectionMemoryEntity = ConnectionMemoryEntity(
    id = id,
    networkKey = networkKey,
    networkTransport = networkTransport,
    ispDisplay = ispDisplay,
    engine = engine.name,
    protocolId = protocolId,
    protocolLabel = protocolLabel,
    transportLabel = transportLabel,
    profileId = profileId,
    endpointAddress = endpointAddress,
    configParamsJson = configParamsJson,
    lastSuccessEpochMs = lastSuccessEpochMs,
    lastFailureEpochMs = lastFailureEpochMs,
    consecutiveFailures = consecutiveFailures,
    successCount = successCount,
    lastConnectTimeMs = lastConnectTimeMs,
    lastLatencyMs = lastLatencyMs,
    lastDownloadKbps = lastDownloadKbps,
    lastUploadKbps = lastUploadKbps,
    stabilityScore = stabilityScore,
    qualityScore = qualityScore
)

/**
 * Telegram Proxy Center entries (MTProto proxy links / Telegram Web proxies).
 * Secrets stay on-device in Room; reachability is measured by real probes only.
 */
@Entity(tableName = "telegram_proxies")
data class TelegramProxyEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val server: String,
    val port: Int,
    val secret: String,
    val username: String = "",
    val password: String = "",
    val fakeTlsSni: String = "",
    val secretVariant: String = "",
    val rawLink: String,
    val sourceLabel: String,
    val displayName: String,
    val verifiedReachable: Boolean,
    val latencyMs: Int?,
    val verifiedCountryCode: String = "",
    val verifiedCountryName: String = "",
    val consecutiveFailures: Int,
    val lastCheckedEpochMs: Long,
    val lastError: String?,
    val isFavorite: Boolean,
    val addedAtEpochMs: Long
)

fun PersonalWorkerEntity.toDomain(): PersonalWorkerConfig = PersonalWorkerConfig(
    id = id,
    displayName = displayName,
    scriptName = scriptName,
    accountId = accountId,
    workerHost = workerHost,
    workerUrl = workerUrl,
    wsPath = wsPath,
    templateKind = runCatching { WorkerTemplateKind.valueOf(templateKind) }.getOrDefault(WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL),
    cleanEdgeIp = cleanEdgeIp,
    proxyIpFallback = proxyIpFallback,
    dohUpstream = dohUpstream,
    enableTlsFragment = enableTlsFragment,
    enableTrojan = enableTrojan,
    useTrojanClient = useTrojanClient,
    customDomain = customDomain,
    blockAdsRouting = blockAdsRouting,
    nat64Prefix = nat64Prefix,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    lastConnectedEpochMs = lastConnectedEpochMs,
    lastHealthOk = lastHealthOk,
    lastHealthLatencyMs = lastHealthLatencyMs,
    lastHealthColo = lastHealthColo,
    deploymentHistorySummary = deploymentHistorySummary
)

fun PersonalWorkerConfig.toEntity(): PersonalWorkerEntity = PersonalWorkerEntity(
    id = id,
    displayName = displayName,
    scriptName = scriptName,
    accountId = accountId,
    workerHost = workerHost,
    workerUrl = workerUrl,
    wsPath = wsPath,
    templateKind = templateKind.name,
    cleanEdgeIp = cleanEdgeIp,
    proxyIpFallback = proxyIpFallback,
    dohUpstream = dohUpstream,
    enableTlsFragment = enableTlsFragment,
    enableTrojan = enableTrojan,
    useTrojanClient = useTrojanClient,
    customDomain = customDomain,
    blockAdsRouting = blockAdsRouting,
    nat64Prefix = nat64Prefix,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    lastConnectedEpochMs = lastConnectedEpochMs,
    lastHealthOk = lastHealthOk,
    lastHealthLatencyMs = lastHealthLatencyMs,
    lastHealthColo = lastHealthColo,
    deploymentHistorySummary = deploymentHistorySummary
)

fun PublicProxyEntity.toDomain(): PublicProxyEndpoint = PublicProxyEndpoint(
    id = id,
    name = name,
    protocol = runCatching { ProxyProtocol.valueOf(protocol) }.getOrDefault(ProxyProtocol.SOCKS5),
    host = host,
    port = port,
    rawUri = rawUri,
    sourceLabel = sourceLabel,
    verifiedReachable = verifiedReachable,
    latencyMs = latencyMs,
    verifiedExitIp = verifiedExitIp,
    verifiedCountryCode = verifiedCountryCode,
    aiReachable = aiReachable,
    consecutiveFailures = consecutiveFailures,
    lastCheckedEpochMs = lastCheckedEpochMs,
    lastError = lastError
)

fun PublicProxyEndpoint.toEntity(): PublicProxyEntity = PublicProxyEntity(
    id = id,
    name = name,
    protocol = protocol.name,
    host = host,
    port = port,
    rawUri = rawUri,
    sourceLabel = sourceLabel,
    verifiedReachable = verifiedReachable,
    latencyMs = latencyMs,
    verifiedExitIp = verifiedExitIp,
    verifiedCountryCode = verifiedCountryCode,
    aiReachable = aiReachable,
    consecutiveFailures = consecutiveFailures,
    lastCheckedEpochMs = lastCheckedEpochMs,
    lastError = lastError
)

fun TelegramProxyEntity.toDomain(): TelegramProxyEndpoint = TelegramProxyEndpoint(
    id = id,
    kind = runCatching { TelegramProxyKind.valueOf(kind) }.getOrDefault(TelegramProxyKind.MTPROTO),
    server = server,
    port = port,
    secret = secret,
    username = username,
    password = password,
    fakeTlsSni = fakeTlsSni,
    secretVariant = secretVariant,
    rawLink = rawLink,
    sourceLabel = sourceLabel,
    displayName = displayName,
    verifiedReachable = verifiedReachable,
    latencyMs = latencyMs,
    verifiedCountryCode = verifiedCountryCode,
    verifiedCountryName = verifiedCountryName,
    consecutiveFailures = consecutiveFailures,
    lastCheckedEpochMs = lastCheckedEpochMs,
    lastError = lastError,
    isFavorite = isFavorite,
    addedAtEpochMs = addedAtEpochMs
)

fun TelegramProxyEndpoint.toEntity(): TelegramProxyEntity = TelegramProxyEntity(
    id = id,
    kind = kind.name,
    server = server,
    port = port,
    secret = secret,
    username = username,
    password = password,
    fakeTlsSni = fakeTlsSni,
    secretVariant = secretVariant,
    rawLink = rawLink,
    sourceLabel = sourceLabel,
    displayName = displayName,
    verifiedReachable = verifiedReachable,
    latencyMs = latencyMs,
    verifiedCountryCode = verifiedCountryCode,
    verifiedCountryName = verifiedCountryName,
    consecutiveFailures = consecutiveFailures,
    lastCheckedEpochMs = lastCheckedEpochMs,
    lastError = lastError,
    isFavorite = isFavorite,
    addedAtEpochMs = addedAtEpochMs
)

@Dao
interface EndpointDao {
    @Query("SELECT * FROM scanned_endpoints ORDER BY qualityScore DESC, latencyMs ASC")
    fun observeAll(): Flow<List<ScannedEndpointEntity>>

    @Query("SELECT * FROM scanned_endpoints WHERE isFavorite = 1 ORDER BY qualityScore DESC")
    fun observeFavorites(): Flow<List<ScannedEndpointEntity>>

    @Query("SELECT * FROM scanned_endpoints WHERE ispFingerprint = :ispFingerprint AND status = 'VERIFIED' ORDER BY qualityScore DESC LIMIT 30")
    fun observeRecommendedForIsp(ispFingerprint: String): Flow<List<ScannedEndpointEntity>>

    @Query("SELECT * FROM scanned_endpoints WHERE status = 'VERIFIED' ORDER BY qualityScore DESC LIMIT 1")
    suspend fun getBestVerified(): ScannedEndpointEntity?

    @Query("SELECT * FROM scanned_endpoints WHERE ispFingerprint = :ispFingerprint AND status = 'VERIFIED' ORDER BY qualityScore DESC LIMIT 1")
    suspend fun getBestVerifiedForIsp(ispFingerprint: String): ScannedEndpointEntity?

    @Query("SELECT * FROM scanned_endpoints WHERE status = 'VERIFIED' AND compatibleProtocolsCsv LIKE '%CF-Edge-TLS%' ORDER BY qualityScore DESC LIMIT 1")
    suspend fun getBestVerifiedCloudflareEdge(): ScannedEndpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ScannedEndpointEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ScannedEndpointEntity)

    @Query("UPDATE scanned_endpoints SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM scanned_endpoints WHERE isFavorite = 0")
    suspend fun clearNonFavorites()
}

@Dao
interface ScanSessionDao {
    @Query("SELECT * FROM scan_sessions ORDER BY completedAtEpochMs DESC LIMIT 50")
    fun observeHistory(): Flow<List<ScanSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ScanSessionEntity)

    @Query("DELETE FROM scan_sessions")
    suspend fun clearAll()
}

@Dao
interface ProxyProfileDao {
    @Query("SELECT * FROM proxy_profiles ORDER BY isFavorite DESC, createdAtEpochMs DESC")
    fun observeAll(): Flow<List<ProxyProfileEntity>>

    @Query("SELECT * FROM proxy_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProxyProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProxyProfileEntity)

    @Query("DELETE FROM proxy_profiles WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE proxy_profiles SET lastLatencyMs = :latencyMs WHERE id = :id")
    suspend fun updateLatency(id: String, latencyMs: Int?)
}

@Dao
interface ConnectionMemoryDao {
    @Query("SELECT * FROM connection_memory ORDER BY lastSuccessEpochMs DESC, qualityScore DESC")
    fun observeAll(): Flow<List<ConnectionMemoryEntity>>

    @Query("SELECT * FROM connection_memory WHERE networkKey = :networkKey ORDER BY consecutiveFailures ASC, qualityScore DESC, lastSuccessEpochMs DESC")
    suspend fun getForNetwork(networkKey: String): List<ConnectionMemoryEntity>

    @Query("SELECT * FROM connection_memory WHERE networkKey = :networkKey AND consecutiveFailures = 0 AND lastSuccessEpochMs > 0 ORDER BY qualityScore DESC, lastSuccessEpochMs DESC LIMIT 1")
    suspend fun getBestWinnerForNetwork(networkKey: String): ConnectionMemoryEntity?

    @Query("SELECT * FROM connection_memory WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ConnectionMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: ConnectionMemoryEntity)

    @Query("DELETE FROM connection_memory WHERE networkKey = :networkKey")
    suspend fun clearForNetwork(networkKey: String)

    @Query("DELETE FROM connection_memory")
    suspend fun clearAll()
}

@Dao
interface PersonalWorkerDao {
    @Query("SELECT * FROM personal_workers ORDER BY lastConnectedEpochMs DESC, updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<PersonalWorkerEntity>>

    @Query("SELECT * FROM personal_workers ORDER BY lastConnectedEpochMs DESC, updatedAtEpochMs DESC")
    suspend fun getAll(): List<PersonalWorkerEntity>

    @Query("SELECT * FROM personal_workers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PersonalWorkerEntity?

    @Query("SELECT * FROM personal_workers WHERE scriptName = :scriptName LIMIT 1")
    suspend fun getByScriptName(scriptName: String): PersonalWorkerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(worker: PersonalWorkerEntity)

    @Query("UPDATE personal_workers SET lastHealthOk = :ok, lastHealthLatencyMs = :latencyMs, lastHealthColo = :colo WHERE id = :id")
    suspend fun updateHealth(id: String, ok: Boolean, latencyMs: Int?, colo: String)

    @Query("UPDATE personal_workers SET lastConnectedEpochMs = :ts WHERE id = :id")
    suspend fun updateLastConnected(id: String, ts: Long)

    @Query("DELETE FROM personal_workers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM personal_workers")
    suspend fun clearAll()
}

@Dao
interface PublicProxyDao {
    @Query("SELECT * FROM public_proxy_endpoints ORDER BY verifiedReachable DESC, consecutiveFailures ASC, latencyMs ASC")
    fun observeAll(): Flow<List<PublicProxyEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PublicProxyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PublicProxyEntity)

    @Query("DELETE FROM public_proxy_endpoints WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM public_proxy_endpoints WHERE consecutiveFailures >= :maxFailures")
    suspend fun pruneDead(maxFailures: Int = 2)

    @Query("DELETE FROM public_proxy_endpoints")
    suspend fun clearAll()
}

@Dao
interface TelegramProxyDao {
    @Query("SELECT * FROM telegram_proxies ORDER BY isFavorite DESC, verifiedReachable DESC, consecutiveFailures ASC, latencyMs ASC, addedAtEpochMs DESC")
    fun observeAll(): Flow<List<TelegramProxyEntity>>

    @Query("SELECT * FROM telegram_proxies ORDER BY addedAtEpochMs DESC")
    suspend fun getAll(): List<TelegramProxyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<TelegramProxyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: TelegramProxyEntity)

    @Query("UPDATE telegram_proxies SET verifiedReachable = :ok, latencyMs = :latencyMs, consecutiveFailures = :failures, lastCheckedEpochMs = :checkedAt, lastError = :lastError WHERE id = :id")
    suspend fun recordProbeResult(id: String, ok: Boolean, latencyMs: Int?, failures: Int, checkedAt: Long, lastError: String?)

    @Query("UPDATE telegram_proxies SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM telegram_proxies WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM telegram_proxies WHERE isFavorite = 0 AND consecutiveFailures >= :maxFailures")
    suspend fun pruneDead(maxFailures: Int = 3)

    @Query("DELETE FROM telegram_proxies WHERE verifiedReachable = 0")
    suspend fun deleteUnverified()

    @Query("DELETE FROM telegram_proxies")
    suspend fun clearAll()
}

@Database(
    entities = [
        ScannedEndpointEntity::class,
        ScanSessionEntity::class,
        ProxyProfileEntity::class,
        ConnectionMemoryEntity::class,
        PersonalWorkerEntity::class,
        PublicProxyEntity::class,
        TelegramProxyEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class CyberMuxDatabase : RoomDatabase() {
    abstract fun endpointDao(): EndpointDao
    abstract fun scanSessionDao(): ScanSessionDao
    abstract fun proxyProfileDao(): ProxyProfileDao
    abstract fun connectionMemoryDao(): ConnectionMemoryDao
    abstract fun personalWorkerDao(): PersonalWorkerDao
    abstract fun publicProxyDao(): PublicProxyDao
    abstract fun telegramProxyDao(): TelegramProxyDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scanned_endpoints ADD COLUMN tcpConnectMs INTEGER")
                db.execSQL("ALTER TABLE scanned_endpoints ADD COLUMN tlsHandshakeMs INTEGER")
                db.execSQL("ALTER TABLE scanned_endpoints ADD COLUMN httpsLatencyMs INTEGER")
                db.execSQL("ALTER TABLE scanned_endpoints ADD COLUMN downloadKbps INTEGER")
                db.execSQL("ALTER TABLE scanned_endpoints ADD COLUMN compatibleProtocolsCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE scanned_endpoints ADD COLUMN qualityBadgesCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE scanned_endpoints ADD COLUMN aiReachable INTEGER")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS connection_memory (
                        id TEXT NOT NULL PRIMARY KEY,
                        networkKey TEXT NOT NULL,
                        networkTransport TEXT NOT NULL,
                        ispDisplay TEXT NOT NULL,
                        engine TEXT NOT NULL,
                        protocolId TEXT NOT NULL,
                        protocolLabel TEXT NOT NULL,
                        transportLabel TEXT NOT NULL,
                        profileId TEXT NOT NULL,
                        endpointAddress TEXT NOT NULL,
                        configParamsJson TEXT NOT NULL,
                        lastSuccessEpochMs INTEGER NOT NULL,
                        lastFailureEpochMs INTEGER NOT NULL,
                        consecutiveFailures INTEGER NOT NULL,
                        successCount INTEGER NOT NULL,
                        lastConnectTimeMs INTEGER,
                        lastLatencyMs INTEGER,
                        lastDownloadKbps INTEGER,
                        lastUploadKbps INTEGER,
                        stabilityScore REAL NOT NULL,
                        qualityScore REAL NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS personal_workers (
                        id TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        scriptName TEXT NOT NULL,
                        accountId TEXT NOT NULL,
                        workerHost TEXT NOT NULL,
                        workerUrl TEXT NOT NULL,
                        wsPath TEXT NOT NULL,
                        templateKind TEXT NOT NULL,
                        cleanEdgeIp TEXT NOT NULL,
                        proxyIpFallback TEXT NOT NULL,
                        dohUpstream TEXT NOT NULL,
                        enableTlsFragment INTEGER NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        lastConnectedEpochMs INTEGER NOT NULL,
                        lastHealthOk INTEGER,
                        lastHealthLatencyMs INTEGER,
                        lastHealthColo TEXT NOT NULL,
                        deploymentHistorySummary TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS public_proxy_endpoints (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        protocol TEXT NOT NULL,
                        host TEXT NOT NULL,
                        port INTEGER NOT NULL,
                        rawUri TEXT NOT NULL,
                        sourceLabel TEXT NOT NULL,
                        verifiedReachable INTEGER NOT NULL,
                        latencyMs INTEGER,
                        verifiedExitIp TEXT NOT NULL,
                        verifiedCountryCode TEXT NOT NULL,
                        aiReachable INTEGER,
                        consecutiveFailures INTEGER NOT NULL,
                        lastCheckedEpochMs INTEGER NOT NULL,
                        lastError TEXT
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // BPB-inspired Personal Edge Worker extras:
                db.execSQL("ALTER TABLE personal_workers ADD COLUMN enableTrojan INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE personal_workers ADD COLUMN blockAdsRouting INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE personal_workers ADD COLUMN nat64Prefix TEXT NOT NULL DEFAULT ''")

                // Telegram Proxy Center (MTProto + Telegram Web):
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS telegram_proxies (
                        id TEXT NOT NULL PRIMARY KEY,
                        kind TEXT NOT NULL,
                        server TEXT NOT NULL,
                        port INTEGER NOT NULL,
                        secret TEXT NOT NULL,
                        rawLink TEXT NOT NULL,
                        sourceLabel TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        verifiedReachable INTEGER NOT NULL,
                        latencyMs INTEGER,
                        consecutiveFailures INTEGER NOT NULL,
                        lastCheckedEpochMs INTEGER NOT NULL,
                        lastError TEXT,
                        isFavorite INTEGER NOT NULL,
                        addedAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE personal_workers ADD COLUMN useTrojanClient INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE personal_workers ADD COLUMN customDomain TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE telegram_proxies ADD COLUMN username TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE telegram_proxies ADD COLUMN password TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE telegram_proxies ADD COLUMN fakeTlsSni TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE telegram_proxies ADD COLUMN secretVariant TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE telegram_proxies ADD COLUMN verifiedCountryCode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE telegram_proxies ADD COLUMN verifiedCountryName TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var instance: CyberMuxDatabase? = null

        fun build(context: Context): CyberMuxDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CyberMuxDatabase::class.java,
                    "cybermux_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}
