package com.cybermux.core.network

import com.cybermux.core.model.CloudflareAccountInfo
import com.cybermux.core.model.CloudflareDiagnosticReport
import com.cybermux.core.model.CloudflareWorkerSummary
import com.cybermux.core.model.WorkerTemplateKind
import com.cybermux.core.security.CloudflareTokenValidator
import com.cybermux.core.security.InputSanitizer
import com.cybermux.core.security.TokenValidationResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

object CloudflareErrorDiagnostics {

    fun diagnose(codeInput: String, httpStatus: Int? = null, responseBodySnippet: String = ""): CloudflareDiagnosticReport {
        val detected = extractCode(codeInput, httpStatus, responseBodySnippet)
        return when (detected) {
            "1101" -> CloudflareDiagnosticReport(
                errorCode = "1101",
                httpStatus = httpStatus ?: 500,
                category = "Worker Runtime Exception",
                summaryEn = "Error 1101: Your Cloudflare Worker threw an uncaught JavaScript exception or returned an invalid Response.",
                summaryFa = "خطای 1101: ورکر کلادفلر با خطای کنترل‌نشده جاوااسکریپت متوقف شد یا پاسخ Response معتبر برنگرداند.",
                rootCauses = listOf(
                    "Uncaught exception inside fetch() handler without try/catch",
                    "Unresolved Promise or missing await before returning Response",
                    "Undefined env binding (KV/D1/Secret referenced but not bound)",
                    "Incompatible Node.js dependency without nodejs_compat flag"
                ),
                remediationSteps = listOf(
                    "Wrap fetch() in top-level try/catch returning JSON 500 with requestId",
                    "Check all env.<BINDING> references before use",
                    "Re-deploy using a CyberMux hardened ES Module template",
                    "Inspect Worker real-time logs via Wrangler tail or Cloudflare Dashboard"
                ),
                isPlatformLimitation = false
            )
            "1102" -> CloudflareDiagnosticReport(
                errorCode = "1102",
                httpStatus = httpStatus ?: 503,
                category = "Worker Resource Limit Exceeded",
                summaryEn = "Error 1102: Worker exceeded Cloudflare's CPU time (10ms on Free plan) or 128 MB memory limit.",
                summaryFa = "خطای 1102: ورکر از سقف زمان پردازش (۱۰ میلی‌ثانیه در پلن رایگان) یا حافظه کلادفلر فراتر رفت.",
                rootCauses = listOf(
                    "Heavy synchronous loops, large JSON parsing, or crypto hashing exceeding Free tier 10ms CPU budget",
                    "Buffering large binary payloads in memory instead of streaming",
                    "Subrequest fan-out without AbortSignal.timeout()"
                ),
                remediationSteps = listOf(
                    "Stream request/response bodies rather than buffering whole payloads",
                    "Enforce AbortSignal.timeout(5000) on outbound fetch calls",
                    "Keep Worker lightweight; offload heavy compute off Free-tier Workers"
                ),
                isPlatformLimitation = true
            )
            "1027" -> CloudflareDiagnosticReport(
                errorCode = "1027",
                httpStatus = httpStatus ?: 429,
                category = "Free Tier Daily Quota Exceeded",
                summaryEn = "Error 1027: Account exceeded the Cloudflare Workers Free plan daily quota (100,000 requests/day).",
                summaryFa = "خطای 1027: سقف روزانه پلن رایگان کلادفلر (۱۰۰٬۰۰۰ درخواست در روز) تکمیل شده است.",
                rootCauses = listOf(
                    "Cloudflare Free plan enforces a strict 100,000 requests/day UTC limit across all Workers on the account",
                    "High-frequency polling or uncached requests exhausted the daily allowance"
                ),
                remediationSteps = listOf(
                    "Wait for the daily quota reset at 00:00 UTC",
                    "Enable edge caching / reduce client health polling intervals",
                    "Upgrade to Cloudflare Workers Paid if higher throughput is required"
                ),
                isPlatformLimitation = true
            )
            "1016" -> CloudflareDiagnosticReport(
                errorCode = "1016",
                httpStatus = httpStatus ?: 530,
                category = "Origin DNS Error",
                summaryEn = "Error 1016: Cloudflare could not resolve the origin DNS record for this domain or route.",
                summaryFa = "خطای 1016: کلادفلر نتوانست رکورد DNS سرور مبدا را ترجمه کند.",
                rootCauses = listOf(
                    "Missing A, AAAA, or CNAME record in Cloudflare DNS",
                    "CNAME points to an unresolvable external hostname or inactive workers.dev subdomain",
                    "Worker route attached to a zone without a valid proxied DNS record"
                ),
                remediationSteps = listOf(
                    "Verify the workers.dev subdomain is enabled for this script",
                    "Check DNS A/AAAA/CNAME records in Cloudflare Dashboard",
                    "Wait 1–5 minutes for DNS propagation after route creation"
                ),
                isPlatformLimitation = false
            )
            "520", "521", "522", "523", "524", "525", "526" -> CloudflareDiagnosticReport(
                errorCode = detected,
                httpStatus = detected.toIntOrNull() ?: httpStatus,
                category = "Cloudflare 52x Origin Connectivity Error",
                summaryEn = when (detected) {
                    "521" -> "Error 521: Origin web server refused Cloudflare's connection."
                    "522" -> "Error 522: TCP handshake to origin timed out."
                    "523" -> "Error 523: Origin server is unreachable from Cloudflare edge."
                    "524" -> "Error 524: Connected to origin, but origin did not return HTTP response within 100 seconds."
                    "525" -> "Error 525: SSL/TLS handshake between Cloudflare and origin failed."
                    "526" -> "Error 526: Origin SSL certificate is invalid or expired (Full Strict mode)."
                    else -> "Error 520: Origin returned an unexpected or empty response to Cloudflare."
                },
                summaryFa = "خطای $detected کلادفلر: مشکل در ارتباط یا گواهی TLS بین لبه کلادفلر و سرور مبدا.",
                rootCauses = listOf(
                    "Origin firewall is blocking Cloudflare edge IP ranges",
                    "Origin service is offline, overloaded, or misconfigured on port 443",
                    "SSL/TLS encryption mode mismatch (Full Strict requires valid trusted/Origin CA cert)"
                ),
                remediationSteps = listOf(
                    "Verify origin server health and allow Cloudflare IP ranges in firewall",
                    "For 525/526: install a valid Cloudflare Origin CA certificate and verify SSL mode",
                    "For 522/524: reduce upstream response latency or use asynchronous processing"
                ),
                isPlatformLimitation = false
            )
            else -> CloudflareDiagnosticReport(
                errorCode = detected.ifBlank { "UNKNOWN" },
                httpStatus = httpStatus,
                category = "General Edge Diagnostic",
                summaryEn = "No specific 1101/1102/1027/1016/52x error signature matched (HTTP ${httpStatus ?: "N/A"}).",
                summaryFa = "کد خطای مشخص کلادفلر شناسایی نشد (کد HTTP: ${httpStatus ?: "نامشخص"}).",
                rootCauses = listOf("Transient network timeout, ISP filtering on workers.dev, or custom application error"),
                remediationSteps = listOf(
                    "Test the Worker /health endpoint from an active tunnel or custom domain",
                    "Confirm your Scoped API Token is active and has Workers Scripts:Edit"
                ),
                isPlatformLimitation = false
            )
        }
    }

    private fun extractCode(codeInput: String, httpStatus: Int?, body: String): String {
        val known = listOf("1101", "1102", "1027", "1016", "520", "521", "522", "523", "524", "525", "526")
        val cleaned = codeInput.trim()
        if (cleaned in known) return cleaned
        for (k in known) {
            if (body.contains("Error $k", ignoreCase = true) || body.contains("error code: $k", ignoreCase = true)) {
                return k
            }
        }
        val statusStr = httpStatus?.toString().orEmpty()
        if (statusStr in known) return statusStr
        return cleaned
    }
}

object CloudflareWorkerTemplates {
    fun renderTemplate(kind: WorkerTemplateKind, scriptName: String): String = when (kind) {
        WorkerTemplateKind.HEALTH_DIAGNOSTICS -> """
            // CyberMux Hardened Health & Edge Diagnostics Worker (ES Module)
            // Safe free-tier template: structured JSON, strict timeouts, zero uncaught 1101 crashes.
            export default {
              async fetch(request, env, ctx) {
                const requestId = crypto.randomUUID();
                const headers = {
                  "content-type": "application/json; charset=utf-8",
                  "cache-control": "no-store",
                  "x-content-type-options": "nosniff",
                  "x-cybermux-request-id": requestId
                };
                try {
                  const url = new URL(request.url);
                  if (request.method !== "GET" && request.method !== "HEAD") {
                    return new Response(JSON.stringify({ ok: false, error: "method_not_allowed", requestId }), { status: 405, headers });
                  }
                  const cf = request.cf || {};
                  if (url.pathname === "/health" || url.pathname === "/") {
                    return new Response(JSON.stringify({
                      ok: true,
                      service: "${scriptName}",
                      template: "HEALTH_DIAGNOSTICS",
                      colo: cf.colo || "unknown",
                      asn: cf.asn || null,
                      country: cf.country || "unknown",
                      httpProtocol: cf.httpProtocol || "unknown",
                      timestamp: new Date().toISOString(),
                      requestId
                    }), { status: 200, headers });
                  }
                  if (url.pathname === "/diagnostics") {
                    return new Response(JSON.stringify({
                      ok: true,
                      colo: cf.colo || "unknown",
                      asn: cf.asn || null,
                      asOrganization: cf.asOrganization || "unknown",
                      country: cf.country || "unknown",
                      tlsVersion: cf.tlsVersion || "unknown",
                      clientIp: request.headers.get("cf-connecting-ip") || "unknown",
                      requestId
                    }), { status: 200, headers });
                  }
                  return new Response(JSON.stringify({ ok: false, error: "not_found", requestId }), { status: 404, headers });
                } catch (err) {
                  return new Response(JSON.stringify({
                    ok: false,
                    error: "worker_exception_caught",
                    detail: err && err.message ? String(err.message).slice(0, 160) : "unknown",
                    requestId
                  }), { status: 500, headers });
                }
              }
            };
        """.trimIndent()

        WorkerTemplateKind.SECURE_HTTP_RELAY -> """
            // CyberMux Authenticated HTTPS / Edge Health Relay Worker (ES Module)
            // Note: Cloudflare Workers support HTTPS/WebSocket relays only — not arbitrary UDP VPN tunnels.
            const ALLOWED_PROBE_HOSTS = new Set(["cloudflare.com", "one.one.one.one", "generativelanguage.googleapis.com", "api.github.com"]);
            export default {
              async fetch(request, env, ctx) {
                const requestId = crypto.randomUUID();
                const headers = {
                  "content-type": "application/json; charset=utf-8",
                  "cache-control": "no-store",
                  "x-content-type-options": "nosniff",
                  "x-cybermux-request-id": requestId
                };
                try {
                  const url = new URL(request.url);
                  if (url.pathname === "/health" || url.pathname === "/") {
                    return new Response(JSON.stringify({
                      ok: true,
                      service: "${scriptName}",
                      template: "SECURE_HTTP_RELAY",
                      colo: request.cf?.colo || "unknown",
                      supportsUdpVpn: false,
                      supportedTransports: ["https", "websocket-app-level"],
                      timestamp: new Date().toISOString(),
                      requestId
                    }), { status: 200, headers });
                  }
                  if (url.pathname === "/probe") {
                    const targetHost = (url.searchParams.get("host") || "").toLowerCase();
                    if (!ALLOWED_PROBE_HOSTS.has(targetHost)) {
                      return new Response(JSON.stringify({ ok: false, error: "host_not_allowlisted", requestId }), { status: 400, headers });
                    }
                    const started = Date.now();
                    const upstream = await fetch("https://" + targetHost + "/", {
                      method: "HEAD",
                      signal: AbortSignal.timeout(5000)
                    });
                    return new Response(JSON.stringify({
                      ok: true,
                      targetHost,
                      upstreamStatus: upstream.status,
                      edgeLatencyMs: Date.now() - started,
                      colo: request.cf?.colo || "unknown",
                      requestId
                    }), { status: 200, headers });
                  }
                  return new Response(JSON.stringify({ ok: false, error: "not_found", requestId }), { status: 404, headers });
                } catch (err) {
                  return new Response(JSON.stringify({
                    ok: false,
                    error: "relay_exception",
                    detail: err && err.message ? String(err.message).slice(0, 160) : "timeout_or_upstream_error",
                    requestId
                  }), { status: 502, headers });
                }
              }
            };
        """.trimIndent()

        WorkerTemplateKind.AI_CONNECTIVITY_PROBE -> """
            // CyberMux Edge Trace & AI Endpoint Status Probe Worker (ES Module)
            export default {
              async fetch(request, env, ctx) {
                const requestId = crypto.randomUUID();
                const headers = {
                  "content-type": "application/json; charset=utf-8",
                  "cache-control": "no-store",
                  "x-content-type-options": "nosniff",
                  "x-cybermux-request-id": requestId
                };
                try {
                  const url = new URL(request.url);
                  if (url.pathname === "/health" || url.pathname === "/") {
                    return new Response(JSON.stringify({
                      ok: true,
                      service: "${scriptName}",
                      template: "AI_CONNECTIVITY_PROBE",
                      colo: request.cf?.colo || "unknown",
                      country: request.cf?.country || "unknown",
                      timestamp: new Date().toISOString(),
                      requestId
                    }), { status: 200, headers });
                  }
                  if (url.pathname === "/trace") {
                    return new Response(JSON.stringify({
                      ok: true,
                      clientIp: request.headers.get("cf-connecting-ip") || "unknown",
                      colo: request.cf?.colo || "unknown",
                      asn: request.cf?.asn || null,
                      isp: request.cf?.asOrganization || "unknown",
                      country: request.cf?.country || "unknown",
                      requestId
                    }), { status: 200, headers });
                  }
                  return new Response(JSON.stringify({ ok: false, error: "not_found", requestId }), { status: 404, headers });
                } catch (err) {
                  return new Response(JSON.stringify({ ok: false, error: "probe_exception", requestId }), { status: 500, headers });
                }
              }
            };
        """.trimIndent()
    }
}

sealed interface CloudflareApiResult<out T> {
    data class Success<T>(val data: T) : CloudflareApiResult<T>
    data class Failure(
        val message: String,
        val httpStatus: Int? = null,
        val diagnostic: CloudflareDiagnosticReport? = null
    ) : CloudflareApiResult<Nothing>
}

class CloudflareApiClient(
    private val httpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val apiBaseUrl: String = "https://api.cloudflare.com/client/v4"
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val moduleMediaType = "application/javascript+module".toMediaType()

    suspend fun verifyAndFetchAccount(rawToken: String): CloudflareApiResult<CloudflareAccountInfo> =
        withContext(ioDispatcher) {
            when (val check = CloudflareTokenValidator.validate(rawToken)) {
                is TokenValidationResult.Rejected -> return@withContext CloudflareApiResult.Failure(check.reason)
                TokenValidationResult.Valid -> Unit
            }
            val token = rawToken.trim()

            // 1. Verify scoped token status
            val verifyResp = executeGet("$apiBaseUrl/user/tokens/verify", token)
                ?: return@withContext CloudflareApiResult.Failure("Unable to reach api.cloudflare.com. Check network connectivity.")
            if (verifyResp.first !in 200..299) {
                return@withContext CloudflareApiResult.Failure(
                    extractCfError(verifyResp.second, "Token verification failed (HTTP ${verifyResp.first})."),
                    httpStatus = verifyResp.first
                )
            }
            val verifyObj = parseJsonObject(verifyResp.second)
            val tokenStatus = verifyObj?.get("result")?.jsonObject?.get("status")?.jsonPrimitive?.contentOrNull ?: "unknown"
            if (!tokenStatus.equals("active", ignoreCase = true)) {
                return@withContext CloudflareApiResult.Failure("API token status is '$tokenStatus' (must be active).")
            }

            // 2. Enumerate authorized accounts
            val acctResp = executeGet("$apiBaseUrl/accounts?per_page=10", token)
                ?: return@withContext CloudflareApiResult.Failure("Token is active, but failed to fetch Cloudflare accounts.")
            if (acctResp.first !in 200..299) {
                return@withContext CloudflareApiResult.Failure(
                    extractCfError(acctResp.second, "Token lacks Account Settings:Read permission (HTTP ${acctResp.first})."),
                    httpStatus = acctResp.first
                )
            }
            val accounts = parseJsonObject(acctResp.second)?.get("result") as? JsonArray
            val firstAccount = accounts?.firstOrNull()?.jsonObject
                ?: return@withContext CloudflareApiResult.Failure("No Cloudflare accounts accessible by this API token.")
            val accountId = firstAccount["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val accountName = firstAccount["name"]?.jsonPrimitive?.contentOrNull ?: "Cloudflare Account"

            // 3. Check workers.dev subdomain (best-effort)
            val subResp = executeGet("$apiBaseUrl/accounts/$accountId/workers/subdomain", token)
            val subdomain = if (subResp != null && subResp.first in 200..299) {
                parseJsonObject(subResp.second)?.get("result")?.jsonObject?.get("subdomain")?.jsonPrimitive?.contentOrNull
            } else {
                null
            }

            val permissions = mutableListOf("Token Active", "Account:Read")
            if (subdomain != null) permissions += "Workers Subdomain:Read"

            CloudflareApiResult.Success(
                CloudflareAccountInfo(
                    accountId = accountId,
                    accountName = accountName,
                    tokenStatus = tokenStatus,
                    tokenVerified = true,
                    workersSubdomain = subdomain,
                    detectedPermissions = permissions
                )
            )
        }

    suspend fun listWorkers(
        token: String,
        accountId: String,
        subdomain: String?
    ): CloudflareApiResult<List<CloudflareWorkerSummary>> = withContext(ioDispatcher) {
        val resp = executeGet("$apiBaseUrl/accounts/$accountId/workers/scripts", token.trim())
            ?: return@withContext CloudflareApiResult.Failure("Failed to reach Cloudflare Workers API.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to list Workers (HTTP ${resp.first}). Check Workers Scripts:Read permission."),
                httpStatus = resp.first
            )
        }
        val arr = parseJsonObject(resp.second)?.get("result") as? JsonArray ?: JsonArray(emptyList())
        val workers = arr.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            CloudflareWorkerSummary(
                name = name,
                id = name,
                modifiedOn = obj["modified_on"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                createdOn = obj["created_on"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                subdomainUrl = subdomain?.takeIf { it.isNotBlank() }?.let { "https://$name.$it.workers.dev" }
            )
        }
        CloudflareApiResult.Success(workers)
    }

    fun generateUniqueWorkerName(prefix: String = "cybermux"): String {
        val cleanPrefix = prefix.trim().lowercase().replace(Regex("[^a-z0-9-]"), "").trim('-').ifBlank { "cybermux" }.take(24)
        val suffix = java.util.UUID.randomUUID().toString().replace("-", "").take(6)
        return "$cleanPrefix-$suffix"
    }

    suspend fun deployWorker(
        token: String,
        accountId: String,
        scriptName: String,
        templateKind: WorkerTemplateKind,
        subdomain: String?,
        verifyHealthAfterDeploy: Boolean = true
    ): CloudflareApiResult<CloudflareWorkerSummary> = withContext(ioDispatcher) {
        val cleanName = scriptName.trim().lowercase()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanName)) {
            return@withContext CloudflareApiResult.Failure(
                "Invalid Worker name. Use 1–63 lowercase letters, numbers, or hyphens."
            )
        }
        val trimmedToken = token.trim()
        val code = CloudflareWorkerTemplates.renderTemplate(templateKind, cleanName)
        val metadata = """{"main_module":"worker.mjs","compatibility_date":"2026-01-01"}"""

        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("metadata", null, metadata.toRequestBody(jsonMediaType))
            .addFormDataPart("worker.mjs", "worker.mjs", code.toRequestBody(moduleMediaType))
            .build()

        val req = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanName")
            .header("Authorization", "Bearer $trimmedToken")
            .put(multipart)
            .build()

        val putResult = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error uploading Worker script. Check connectivity.")

        if (putResult.first !in 200..299) {
            val diag = CloudflareErrorDiagnostics.diagnose(putResult.first.toString(), putResult.first, putResult.second)
            return@withContext CloudflareApiResult.Failure(
                extractCfError(putResult.second, "Worker upload failed (HTTP ${putResult.first}). Verify Workers Scripts:Edit permission."),
                httpStatus = putResult.first,
                diagnostic = diag
            )
        }

        // Enable workers.dev subdomain route so the Worker is immediately reachable
        val subReq = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanName/subdomain")
            .header("Authorization", "Bearer $trimmedToken")
            .post("""{"enabled":true}""".toRequestBody(jsonMediaType))
            .build()
        runCatching { httpClient.newCall(subReq).execute().close() }

        // Resolve workers.dev subdomain if not already known
        val resolvedSubdomain = subdomain?.takeIf { it.isNotBlank() } ?: run {
            val subResp = executeGet("$apiBaseUrl/accounts/$accountId/workers/subdomain", trimmedToken)
            if (subResp != null && subResp.first in 200..299) {
                parseJsonObject(subResp.second)?.get("result")?.jsonObject?.get("subdomain")?.jsonPrimitive?.contentOrNull
            } else {
                null
            }
        }

        val workerUrl = resolvedSubdomain?.takeIf { it.isNotBlank() }?.let { "https://$cleanName.$it.workers.dev" }
        var healthOk: Boolean? = null
        var healthLatency: Int? = null
        var healthStatusCode: Int? = null
        var healthDiag: CloudflareDiagnosticReport? = null

        if (verifyHealthAfterDeploy && workerUrl != null) {
            // Brief grace wait for Cloudflare edge route propagation, with 1 retry if needed
            repeat(2) { attempt ->
                if (attempt > 0) kotlinx.coroutines.delay(1_200L)
                when (val h = testWorkerHealth(workerUrl)) {
                    is CloudflareApiResult.Success -> {
                        healthOk = h.data.first
                        healthLatency = h.data.second
                        healthDiag = h.data.third
                        healthStatusCode = if (h.data.first) 200 else h.data.third?.httpStatus
                        if (h.data.first) return@repeat
                    }
                    is CloudflareApiResult.Failure -> Unit
                }
            }
        }

        CloudflareApiResult.Success(
            CloudflareWorkerSummary(
                name = cleanName,
                id = cleanName,
                subdomainUrl = workerUrl,
                deploymentStatus = if (healthOk == true) "verified" else "deployed",
                lastHealthOk = healthOk,
                lastHealthLatencyMs = healthLatency,
                lastHealthStatusCode = healthStatusCode,
                lastDiagnostic = healthDiag
            )
        )
    }

    suspend fun deleteWorker(
        token: String,
        accountId: String,
        scriptName: String
    ): CloudflareApiResult<Unit> = withContext(ioDispatcher) {
        val cleanName = scriptName.trim().lowercase()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanName)) {
            return@withContext CloudflareApiResult.Failure("Invalid Worker name.")
        }
        val req = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanName")
            .header("Authorization", "Bearer ${token.trim()}")
            .delete()
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error deleting Worker.")

        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Delete failed (HTTP ${resp.first})."),
                httpStatus = resp.first
            )
        }
        CloudflareApiResult.Success(Unit)
    }

    suspend fun testWorkerHealth(workerUrl: String): CloudflareApiResult<Triple<Boolean, Int, CloudflareDiagnosticReport?>> =
        withContext(ioDispatcher) {
            val cleanUrl = workerUrl.trim().trimEnd('/')
            if (!cleanUrl.startsWith("https://")) {
                return@withContext CloudflareApiResult.Failure("Worker URL must start with https://")
            }
            val target = "$cleanUrl/health"
            val started = System.nanoTime()
            try {
                val req = Request.Builder()
                    .url(target)
                    .header("User-Agent", "CyberMux-HealthCheck/2.0")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val latencyMs = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        CloudflareApiResult.Success(Triple(true, latencyMs, null))
                    } else {
                        val diag = CloudflareErrorDiagnostics.diagnose(
                            codeInput = resp.code.toString(),
                            httpStatus = resp.code,
                            responseBodySnippet = body
                        )
                        CloudflareApiResult.Success(Triple(false, latencyMs, diag))
                    }
                }
            } catch (e: Exception) {
                CloudflareApiResult.Failure("Health probe failed: ${e.javaClass.simpleName}: ${e.message ?: "unreachable"}")
            }
        }

    private fun executeGet(url: String, token: String): Pair<Int, String>? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()
        httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
    }.getOrNull()

    private fun parseJsonObject(raw: String): JsonObject? =
        runCatching { CyberHttpFactory.json.parseToJsonElement(raw).jsonObject }.getOrNull()

    private fun extractCfError(raw: String, fallback: String): String {
        val errors = parseJsonObject(raw)?.get("errors")?.let { runCatching { it.jsonArray }.getOrNull() }
        val firstMsg = errors?.firstOrNull()?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        val firstCode = errors?.firstOrNull()?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull
        return if (!firstMsg.isNullOrBlank()) {
            if (!firstCode.isNullOrBlank()) "Cloudflare [$firstCode]: $firstMsg" else firstMsg
        } else {
            fallback
        }
    }

    companion object {
        const val CLOUDFLARE_API_TOKENS_URL = "https://dash.cloudflare.com/profile/api-tokens"
    }
}
