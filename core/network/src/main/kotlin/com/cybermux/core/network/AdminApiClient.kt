package com.cybermux.core.network

import com.cybermux.core.model.AdminAuditEntry
import com.cybermux.core.model.AdminDashboardSnapshot
import com.cybermux.core.model.AdminSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

sealed interface AdminApiResult<out T> {
    data class Success<T>(val data: T) : AdminApiResult<T>
    data class Error(val code: Int?, val message: String, val rateLimited: Boolean = false) : AdminApiResult<Nothing>
}

/**
 * Server-side authenticated Admin API client talking to the CyberMux Cloudflare Worker.
 * Zero admin passwords or bootstrap secrets exist inside the APK.
 */
class AdminApiClient(
    private val httpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun authenticate(
        workerBaseUrl: String,
        accessCode: String
    ): AdminApiResult<AdminSession> = withContext(ioDispatcher) {
        val base = workerBaseUrl.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            return@withContext AdminApiResult.Error(null, "Admin Worker URL must use HTTPS.")
        }
        if (accessCode.isBlank()) {
            return@withContext AdminApiResult.Error(null, "Owner access code is required.")
        }
        val payload = buildJsonObject {
            put("code", accessCode.trim())
            put("client", "CyberMux-Android")
        }.toString()

        val req = Request.Builder()
            .url("$base/api/admin/auth")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val obj = parseObj(body)
                when {
                    resp.code == 429 -> AdminApiResult.Error(
                        429,
                        obj?.str("error") ?: "Too many authentication attempts. Rate limit active.",
                        rateLimited = true
                    )
                    resp.code == 401 || resp.code == 403 -> AdminApiResult.Error(
                        resp.code,
                        obj?.str("error") ?: "Unauthorized: invalid owner access code."
                    )
                    !resp.isSuccessful -> AdminApiResult.Error(
                        resp.code,
                        obj?.str("error") ?: "Server error (HTTP ${resp.code})."
                    )
                    else -> {
                        val token = obj?.str("sessionToken").orEmpty()
                        val expiresAt = obj?.get("expiresAt")?.jsonPrimitive?.longOrNull
                            ?: (System.currentTimeMillis() + 30 * 60_000L)
                        val owner = obj?.str("ownerLabel") ?: "Owner"
                        if (token.isBlank()) {
                            AdminApiResult.Error(500, "Server did not return a valid session token.")
                        } else {
                            AdminApiResult.Success(
                                AdminSession(
                                    sessionToken = token,
                                    ownerLabel = owner,
                                    expiresAtEpochMs = expiresAt,
                                    workerBaseUrl = base
                                )
                            )
                        }
                    }
                }
            }
        }.getOrElse { e ->
            AdminApiResult.Error(null, "Unable to reach Admin Worker: ${e.javaClass.simpleName}")
        }
    }

    suspend fun fetchDashboard(session: AdminSession): AdminApiResult<AdminDashboardSnapshot> =
        withContext(ioDispatcher) {
            if (session.isExpired()) {
                return@withContext AdminApiResult.Error(401, "Admin session expired. Please authenticate again.")
            }
            val req = Request.Builder()
                .url("${session.workerBaseUrl}/api/admin/dashboard")
                .header("Authorization", "Bearer ${session.sessionToken}")
                .get()
                .build()

            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    val obj = parseObj(body)
                    if (!resp.isSuccessful || obj == null) {
                        return@use AdminApiResult.Error(
                            resp.code,
                            obj?.str("error") ?: "Dashboard request failed (HTTP ${resp.code})."
                        )
                    }
                    AdminApiResult.Success(parseDashboard(obj))
                }
            }.getOrElse { e ->
                AdminApiResult.Error(null, "Network failure: ${e.javaClass.simpleName}")
            }
        }

    suspend fun updateConfig(
        session: AdminSession,
        maintenanceMode: Boolean,
        scannerEnabled: Boolean,
        featureFlags: Map<String, Boolean>,
        protocolAvailability: Map<String, Boolean>
    ): AdminApiResult<AdminDashboardSnapshot> = withContext(ioDispatcher) {
        if (session.isExpired()) {
            return@withContext AdminApiResult.Error(401, "Admin session expired.")
        }
        val payload = buildJsonObject {
            put("maintenanceMode", maintenanceMode)
            put("scannerEnabled", scannerEnabled)
            put("featureFlags", buildJsonObject {
                featureFlags.forEach { (k, v) -> put(k, v) }
            })
            put("protocolAvailability", buildJsonObject {
                protocolAvailability.forEach { (k, v) -> put(k, v) }
            })
        }.toString()

        val req = Request.Builder()
            .url("${session.workerBaseUrl}/api/admin/config")
            .header("Authorization", "Bearer ${session.sessionToken}")
            .put(payload.toRequestBody(jsonMedia))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val obj = parseObj(body)
                if (!resp.isSuccessful || obj == null) {
                    AdminApiResult.Error(resp.code, obj?.str("error") ?: "Update failed (HTTP ${resp.code}).")
                } else {
                    AdminApiResult.Success(parseDashboard(obj))
                }
            }
        }.getOrElse { e ->
            AdminApiResult.Error(null, "Network failure: ${e.javaClass.simpleName}")
        }
    }

    private fun parseDashboard(obj: JsonObject): AdminDashboardSnapshot {
        val flagsMap = obj["featureFlags"]?.let { runCatching { it.jsonObject }.getOrNull() }
            ?.entries?.associate { it.key to (it.value.jsonPrimitive.booleanOrNull ?: false) }
            ?: emptyMap()
        val protoMap = obj["protocolAvailability"]?.let { runCatching { it.jsonObject }.getOrNull() }
            ?.entries?.associate { it.key to (it.value.jsonPrimitive.booleanOrNull ?: true) }
            ?: mapOf("WARP_WIREGUARD" to true, "AETHER_MASQUE" to true, "SING_BOX" to true, "TOR" to true)
        val errorsList = (obj["recentErrors"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
        val logs = (obj["auditLogs"] as? JsonArray)?.mapNotNull { el ->
            val e = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            AdminAuditEntry(
                id = e.str("id") ?: "",
                timestampIso = e.str("timestamp") ?: "",
                actor = e.str("actor") ?: "owner",
                action = e.str("action") ?: "",
                target = e.str("target") ?: "",
                outcome = e.str("outcome") ?: ""
            )
        } ?: emptyList()

        return AdminDashboardSnapshot(
            appVersion = obj.str("appVersion") ?: "1.0.0",
            latestReleaseTag = obj.str("latestReleaseTag") ?: "v1.0.0",
            activeSessionsCount = obj["activeSessionsCount"]?.jsonPrimitive?.intOrNull ?: 0,
            workerDeploymentsCount = obj["workerDeploymentsCount"]?.jsonPrimitive?.intOrNull ?: 0,
            serviceHealth = obj.str("serviceHealth") ?: "healthy",
            edgeColo = obj.str("edgeColo") ?: "",
            scannerEnabled = obj["scannerEnabled"]?.jsonPrimitive?.booleanOrNull ?: true,
            maintenanceMode = obj["maintenanceMode"]?.jsonPrimitive?.booleanOrNull ?: false,
            protocolAvailability = protoMap,
            featureFlags = flagsMap,
            recentErrors = errorsList,
            auditLogs = logs,
            syncedAtEpochMs = System.currentTimeMillis()
        )
    }

    private fun parseObj(raw: String): JsonObject? =
        runCatching { CyberHttpFactory.json.parseToJsonElement(raw).jsonObject }.getOrNull()

    private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
}
