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
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.IpType
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ProxyProtocol
import com.cybermux.core.model.ReputationGrade
import com.cybermux.core.model.ScanSessionSummary
import com.cybermux.core.model.ScannedEndpoint
import com.cybermux.core.model.VpnEngineType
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

fun ScannedEndpointEntity.toDomain(): ScannedEndpoint = ScannedEndpoint(
    id = id,
    ip = ip,
    port = port,
    protocol = protocol,
    status = runCatching { EndpointStatus.valueOf(status) }.getOrDefault(EndpointStatus.UNTESTED),
    latencyMs = latencyMs,
    medianLatencyMs = medianLatencyMs,
    jitterMs = jitterMs,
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
    isFavorite = isFavorite,
    lastTestedEpochMs = lastTestedEpochMs,
    errorReason = errorReason
)

fun ScannedEndpoint.toEntity(): ScannedEndpointEntity = ScannedEndpointEntity(
    id = id,
    ip = ip,
    port = port,
    protocol = protocol,
    status = status.name,
    latencyMs = latencyMs,
    medianLatencyMs = medianLatencyMs,
    jitterMs = jitterMs,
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

@Database(
    entities = [
        ScannedEndpointEntity::class,
        ScanSessionEntity::class,
        ProxyProfileEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CyberMuxDatabase : RoomDatabase() {
    abstract fun endpointDao(): EndpointDao
    abstract fun scanSessionDao(): ScanSessionDao
    abstract fun proxyProfileDao(): ProxyProfileDao

    companion object {
        fun build(context: Context): CyberMuxDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                CyberMuxDatabase::class.java,
                "cybermux_local.db"
            ).fallbackToDestructiveMigration(dropAllTables = true).build()
    }
}
