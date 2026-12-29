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

data class PersonalWorkerDeployOptions(
    val uuid: String,
    val wsPath: String = "/ws",
    val proxyIpFallback: String = "",
    val dohUpstream: String = "https://cloudflare-dns.com/dns-query",
    // BPB-inspired (PERSONAL_BPB_FULL) extras — comma-separated lists for proxy/clean IPs:
    val cleanEdgeIps: String = "",
    val nat64Prefix: String = "",
    val blockAdsRouting: Boolean = false,
    val enableTrojan: Boolean = true
) {
    val proxyIpList: List<String>
        get() = proxyIpFallback.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    val cleanEdgeIpList: List<String>
        get() = cleanEdgeIps.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

data class WorkerHealthCheckResult(
    val ok: Boolean,
    val latencyMs: Int,
    val statusCode: Int? = null,
    val colo: String = "",
    val supportsTunnel: Boolean = false,
    val diagnostic: CloudflareDiagnosticReport? = null
)

data class WorkerScriptValidationResult(
    val valid: Boolean,
    val errors: List<String> = emptyList()
)

object WorkerScriptValidator {
    private val uuidRegex = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val safeWsPathRegex = Regex("^/[A-Za-z0-9._~/-]{1,64}$")
    private val safeProxyIpRegex = Regex("^[A-Za-z0-9.\\-\\[\\]:]{0,96}$")

    fun validateOptions(
        scriptName: String,
        templateKind: WorkerTemplateKind,
        options: PersonalWorkerDeployOptions?
    ): WorkerScriptValidationResult {
        val errors = mutableListOf<String>()
        val cleanName = scriptName.trim().lowercase()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanName)) {
            errors += "Worker name must be 1–63 lowercase letters, digits, or hyphens."
        }
        if (templateKind == WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL ||
            templateKind == WorkerTemplateKind.PERSONAL_BPB_FULL
        ) {
            if (options == null) {
                errors += "Personal tunnel templates require a generated UUID credential."
            } else {
                if (!uuidRegex.matches(options.uuid.trim())) {
                    errors += "Worker UUID must be a valid RFC 4122 UUID."
                }
                val normalizedPath = options.wsPath.trim().let { if (it.startsWith("/")) it else "/$it" }
                if (!safeWsPathRegex.matches(normalizedPath) || normalizedPath.contains("..")) {
                    errors += "WebSocket path must start with '/' and contain only safe URL characters."
                }
                val cleanDoh = options.dohUpstream.trim()
                if (!cleanDoh.startsWith("https://") || cleanDoh.length > 160 || cleanDoh.contains('"')) {
                    errors += "DoH upstream URL must be a valid https:// endpoint."
                }
                options.proxyIpList.forEachIndexed { idx, proxy ->
                    if (!safeProxyIpRegex.matches(proxy)) {
                        errors += "ProxyIP #$idx contains unsupported characters."
                    }
                }
                if (templateKind == WorkerTemplateKind.PERSONAL_BPB_FULL) {
                    if (options.proxyIpList.size > 8) {
                        errors += "At most 8 ProxyIP fallbacks are supported."
                    }
                    options.cleanEdgeIpList.forEachIndexed { idx, edge ->
                        if (!safeProxyIpRegex.matches(edge)) {
                            errors += "Clean edge IP #$idx contains unsupported characters."
                        }
                    }
                    if (options.cleanEdgeIpList.size > 6) {
                        errors += "At most 6 clean edge IPs are supported."
                    }
                    val nat64 = options.nat64Prefix.trim()
                    if (nat64.isNotEmpty() && !Regex("^[0-9A-Fa-f:]{2,48}$").matches(nat64)) {
                        errors += "NAT64 prefix must be a valid IPv6 prefix (hex digits and colons)."
                    }
                }
            }
        }
        return WorkerScriptValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateGeneratedScript(script: String, templateKind: WorkerTemplateKind): WorkerScriptValidationResult {
        val errors = mutableListOf<String>()
        if (script.isBlank()) {
            return WorkerScriptValidationResult(false, listOf("Generated Worker script is empty."))
        }
        if (!script.contains("export default")) {
            errors += "Worker script must export a default ES Module handler."
        }
        if (!script.contains("async fetch(")) {
            errors += "Worker script must define an async fetch(request, env, ctx) handler."
        }
        if (!script.contains("try {") || !script.contains("catch")) {
            errors += "Worker script must include top-level try/catch to prevent Error 1101 crashes."
        }
        if (templateKind == WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL ||
            templateKind == WorkerTemplateKind.PERSONAL_BPB_FULL
        ) {
            if (!script.contains("cloudflare:sockets") || !script.contains("WebSocketPair")) {
                errors += "Personal Tunnel Worker must use official cloudflare:sockets and WebSocketPair."
            }
        }
        if (templateKind == WorkerTemplateKind.PERSONAL_BPB_FULL) {
            if (!script.contains("PERSONAL_BPB_FULL")) {
                errors += "BPB-inspired template marker missing from generated script."
            }
            if (!script.contains("parseTrojanHeader") || !script.contains("TROJAN_HASH_HEX")) {
                errors += "BPB-inspired template must embed the Trojan header parser and password hash."
            }
            if (!script.contains("/sub")) {
                errors += "BPB-inspired template must expose the authenticated /sub endpoint."
            }
        }
        var braceBalance = 0
        for (ch in script) {
            if (ch == '{') braceBalance++
            else if (ch == '}') braceBalance--
            if (braceBalance < 0) break
        }
        if (braceBalance != 0) {
            errors += "Generated Worker script has unbalanced braces ($braceBalance)."
        }
        return WorkerScriptValidationResult(valid = errors.isEmpty(), errors = errors)
    }
}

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
                    "Re-deploy using a MuxVpn hardened ES Module template",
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

    fun renderTemplate(
        kind: WorkerTemplateKind,
        scriptName: String,
        personalOptions: PersonalWorkerDeployOptions? = null
    ): String = when (kind) {
        WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL -> {
            val opts = personalOptions ?: PersonalWorkerDeployOptions(uuid = java.util.UUID.randomUUID().toString())
            renderPersonalVlessWsWorker(scriptName, opts)
        }
        WorkerTemplateKind.PERSONAL_BPB_FULL -> {
            val opts = personalOptions ?: PersonalWorkerDeployOptions(uuid = java.util.UUID.randomUUID().toString())
            BpbWorkerTemplates.render(
                scriptName = scriptName,
                options = BpbWorkerDeployOptions(
                    uuid = opts.uuid,
                    wsPath = opts.wsPath,
                    proxyIps = opts.proxyIpList,
                    cleanEdgeIps = opts.cleanEdgeIpList,
                    dohUpstream = opts.dohUpstream,
                    nat64Prefix = opts.nat64Prefix,
                    blockAdsRouting = opts.blockAdsRouting,
                    enableTrojan = opts.enableTrojan
                )
            )
        }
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
                      service: "$scriptName",
                      template: "HEALTH_DIAGNOSTICS",
                      supportsTcpVlessWs: false,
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
            // Note: This lightweight template exposes HTTPS allowlist probing only.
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
                      service: "$scriptName",
                      template: "SECURE_HTTP_RELAY",
                      supportsTcpVlessWs: false,
                      supportsUdpVpn: false,
                      supportedTransports: ["https", "websocket-app-level"],
                      colo: request.cf?.colo || "unknown",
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
                      service: "$scriptName",
                      template: "AI_CONNECTIVITY_PROBE",
                      supportsTcpVlessWs: false,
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

    /**
     * Clean-room, original CyberMux ES Module Personal Tunnel Worker (VLESS-over-WebSocket + cloudflare:sockets TCP + DoH UDP-53).
     *
     * Honest platform capabilities:
     * - Relays arbitrary outbound TCP streams via Cloudflare's official `cloudflare:sockets` `connect()`.
     * - Relays DNS (UDP port 53) via HTTPS DNS-over-HTTPS (`DOH_UPSTREAM`).
     * - Does NOT claim arbitrary non-53 UDP datagram forwarding (Cloudflare Workers does not expose raw UDP sockets).
     * - Zero secret leakage on `/health` or `/diagnostics`, constant-time UUID check, and top-level 1101 crash guard.
     */
    fun renderPersonalVlessWsWorker(
        scriptName: String,
        options: PersonalWorkerDeployOptions
    ): String {
        val cleanUuid = options.uuid.trim().lowercase()
        val cleanPath = options.wsPath.trim().let { if (it.startsWith("/")) it else "/$it" }
        val cleanProxyIp = options.proxyIpFallback.trim()
        val cleanDoh = options.dohUpstream.trim().ifBlank { "https://cloudflare-dns.com/dns-query" }

        return """
// CyberMux Personal Edge Tunnel Worker (ES Module — Clean-Room Implementation)
// Capabilities: VLESS v0 over WebSocket (TCP via cloudflare:sockets + DNS port-53 via DoH).
// Platform Note: Arbitrary non-53 UDP datagrams are not supported by Cloudflare Workers.
import { connect } from 'cloudflare:sockets';

const SERVICE_NAME = "$scriptName";
const USER_UUID = "$cleanUuid";
const WS_PATH = "$cleanPath";
const PROXY_IP_FALLBACK = "$cleanProxyIp";
const DOH_UPSTREAM = "$cleanDoh";

function uuidToBytes(uuid) {
  const hex = uuid.replace(/-/g, "");
  const out = new Uint8Array(16);
  for (let i = 0; i < 16; i++) {
    out[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

const EXPECTED_UUID_BYTES = uuidToBytes(USER_UUID);

function timingSafeUuidEqual(buf, offset) {
  if (buf.byteLength < offset + 16) return false;
  let diff = 0;
  for (let i = 0; i < 16; i++) {
    diff |= (buf[offset + i] ^ EXPECTED_UUID_BYTES[i]);
  }
  return diff === 0;
}

function decodeBase64Url(input) {
  if (!input) return null;
  try {
    const std = input.replace(/-/g, "+").replace(/_/g, "/");
    const padded = std + "=".repeat((4 - (std.length % 4)) % 4);
    const bin = atob(padded);
    const arr = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
    return arr;
  } catch (_) {
    return null;
  }
}

function parseVlessHeader(chunk) {
  if (!chunk || chunk.byteLength < 24) {
    return { error: "frame_too_short" };
  }
  const version = chunk[0];
  if (!timingSafeUuidEqual(chunk, 1)) {
    return { error: "unauthorized_uuid" };
  }
  const optLen = chunk[17];
  const cmdIdx = 18 + optLen;
  if (chunk.byteLength < cmdIdx + 4) {
    return { error: "truncated_command" };
  }
  const command = chunk[cmdIdx];
  const isUdp = command === 2;
  if (command !== 1 && command !== 2) {
    return { error: "unsupported_command" };
  }
  const view = new DataView(chunk.buffer, chunk.byteOffset, chunk.byteLength);
  const port = view.getUint16(cmdIdx + 1, false);
  const addrType = chunk[cmdIdx + 3];
  let idx = cmdIdx + 4;
  let hostname = "";

  if (addrType === 1) {
    if (chunk.byteLength < idx + 4) return { error: "truncated_ipv4" };
    hostname = chunk[idx] + "." + chunk[idx + 1] + "." + chunk[idx + 2] + "." + chunk[idx + 3];
    idx += 4;
  } else if (addrType === 2) {
    if (chunk.byteLength < idx + 1) return { error: "truncated_domain_len" };
    const dLen = chunk[idx];
    idx += 1;
    if (chunk.byteLength < idx + dLen) return { error: "truncated_domain" };
    hostname = new TextDecoder().decode(chunk.subarray(idx, idx + dLen));
    idx += dLen;
  } else if (addrType === 3) {
    if (chunk.byteLength < idx + 16) return { error: "truncated_ipv6" };
    const groups = [];
    for (let i = 0; i < 8; i++) {
      groups.push(view.getUint16(idx + i * 2, false).toString(16));
    }
    hostname = "[" + groups.join(":") + "]";
    idx += 16;
  } else {
    return { error: "unsupported_addr_type" };
  }

  return {
    error: null,
    version,
    isUdp,
    hostname,
    port,
    initialData: chunk.subarray(idx)
  };
}

function safeCloseWs(ws) {
  try {
    if (ws.readyState === 1 || ws.readyState === 0) ws.close(1000, "closed");
  } catch (_) {}
}

function parseFallbackHostPort(spec, defaultPort) {
  const clean = (spec || "").trim();
  if (!clean) return null;
  const lastColon = clean.lastIndexOf(":");
  if (lastColon > 0 && !clean.endsWith("]")) {
    const p = parseInt(clean.slice(lastColon + 1), 10);
    if (p > 0 && p <= 65535) return { hostname: clean.slice(0, lastColon), port: p };
  }
  return { hostname: clean, port: defaultPort };
}

async function handleDnsOverHttps(ws, version, initialPayload) {
  let headerSent = false;
  async function relayChunk(buf) {
    let pos = 0;
    while (pos + 2 <= buf.byteLength) {
      const len = (buf[pos] << 8) | buf[pos + 1];
      pos += 2;
      if (len <= 0 || pos + len > buf.byteLength) break;
      const dnsQuery = buf.subarray(pos, pos + len);
      pos += len;
      const resp = await fetch(DOH_UPSTREAM, {
        method: "POST",
        headers: { "content-type": "application/dns-message", "accept": "application/dns-message" },
        body: dnsQuery,
        signal: AbortSignal.timeout(5000)
      });
      if (!resp.ok) continue;
      const dnsAnswer = new Uint8Array(await resp.arrayBuffer());
      const prefixLen = headerSent ? 2 : 4;
      const frame = new Uint8Array(prefixLen + dnsAnswer.byteLength);
      let outOff = 0;
      if (!headerSent) {
        frame[0] = version;
        frame[1] = 0;
        outOff = 2;
        headerSent = true;
      }
      frame[outOff] = (dnsAnswer.byteLength >> 8) & 0xff;
      frame[outOff + 1] = dnsAnswer.byteLength & 0xff;
      frame.set(dnsAnswer, outOff + 2);
      if (ws.readyState === 1) ws.send(frame);
    }
  }
  if (initialPayload && initialPayload.byteLength > 0) {
    await relayChunk(initialPayload);
  }
  return relayChunk;
}

async function handleVlessWebSocket(request, env) {
  const pair = new WebSocketPair();
  const clientWs = pair[0];
  const serverWs = pair[1];
  serverWs.accept();

  const earlyHeader = request.headers.get("sec-websocket-protocol") || "";
  const earlyBytes = decodeBase64Url(earlyHeader);
  const effectiveFallback = (env && env.PROXY_IP) ? String(env.PROXY_IP) : PROXY_IP_FALLBACK;

  let initialized = false;
  let remoteWriter = null;
  let remoteSocket = null;
  let dnsRelayFn = null;

  async function pumpRemoteToWs(sock, respHeader, retryOnEmpty) {
    let headerPending = true;
    let receivedAny = false;
    const reader = sock.readable.getReader();
    try {
      while (true) {
        const step = await reader.read();
        if (step.done) break;
        const val = step.value;
        if (!val || val.byteLength === 0) continue;
        receivedAny = true;
        if (serverWs.readyState !== 1) break;
        if (headerPending) {
          const merged = new Uint8Array(respHeader.byteLength + val.byteLength);
          merged.set(respHeader, 0);
          merged.set(val, respHeader.byteLength);
          serverWs.send(merged);
          headerPending = false;
        } else {
          serverWs.send(val);
        }
      }
    } catch (_) {
    } finally {
      try { reader.releaseLock(); } catch (_) {}
    }
    if (!receivedAny && retryOnEmpty) {
      await retryOnEmpty();
    } else {
      safeCloseWs(serverWs);
    }
  }

  async function processIncoming(chunk) {
    if (dnsRelayFn) {
      await dnsRelayFn(chunk);
      return;
    }
    if (remoteWriter) {
      await remoteWriter.write(chunk);
      return;
    }
    if (initialized) return;
    initialized = true;

    const parsed = parseVlessHeader(chunk);
    if (parsed.error) {
      safeCloseWs(serverWs);
      return;
    }
    const respHeader = new Uint8Array([parsed.version, 0]);

    if (parsed.isUdp) {
      if (parsed.port !== 53) {
        safeCloseWs(serverWs);
        return;
      }
      dnsRelayFn = await handleDnsOverHttps(serverWs, parsed.version, parsed.initialData);
      return;
    }

    async function dialAndPipe(host, port, allowFallback) {
      const sock = connect({ hostname: host, port });
      remoteSocket = sock;
      remoteWriter = sock.writable.getWriter();
      if (parsed.initialData && parsed.initialData.byteLength > 0) {
        await remoteWriter.write(parsed.initialData);
      }
      const fallbackSpec = allowFallback ? parseFallbackHostPort(effectiveFallback, port) : null;
      pumpRemoteToWs(sock, respHeader, fallbackSpec ? async () => {
        try { await sock.close(); } catch (_) {}
        await dialAndPipe(fallbackSpec.hostname, fallbackSpec.port, false);
      } : null);
    }

    try {
      await dialAndPipe(parsed.hostname, parsed.port, true);
    } catch (_) {
      const fb = parseFallbackHostPort(effectiveFallback, parsed.port);
      if (fb) {
        try {
          await dialAndPipe(fb.hostname, fb.port, false);
          return;
        } catch (_) {}
      }
      safeCloseWs(serverWs);
    }
  }

  let queue = Promise.resolve();
  serverWs.addEventListener("message", (ev) => {
    const raw = ev.data;
    const bytes = raw instanceof ArrayBuffer ? new Uint8Array(raw)
      : (ArrayBuffer.isView(raw) ? new Uint8Array(raw.buffer, raw.byteOffset, raw.byteLength) : null);
    if (!bytes) return;
    queue = queue.then(() => processIncoming(bytes)).catch(() => safeCloseWs(serverWs));
  });

  serverWs.addEventListener("close", () => {
    try { if (remoteWriter) remoteWriter.close(); } catch (_) {}
    try { if (remoteSocket) remoteSocket.close(); } catch (_) {}
  });

  if (earlyBytes && earlyBytes.byteLength > 0) {
    queue = queue.then(() => processIncoming(earlyBytes)).catch(() => safeCloseWs(serverWs));
  }

  return new Response(null, { status: 101, webSocket: clientWs });
}

export default {
  async fetch(request, env, ctx) {
    const requestId = crypto.randomUUID();
    const jsonHeaders = {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
      "x-cybermux-request-id": requestId
    };
    try {
      const url = new URL(request.url);
      const upgrade = (request.headers.get("upgrade") || "").toLowerCase();
      if (upgrade === "websocket" && (url.pathname === WS_PATH || url.pathname === WS_PATH + "/")) {
        return await handleVlessWebSocket(request, env);
      }
      const cf = request.cf || {};
      if (url.pathname === "/health" || url.pathname === "/") {
        return new Response(JSON.stringify({
          ok: true,
          service: SERVICE_NAME,
          template: "PERSONAL_VLESS_WS_TUNNEL",
          supportsTcpVlessWs: true,
          supportsUdpDnsDoh: true,
          supportsArbitraryUdp: false,
          wsPath: WS_PATH,
          colo: cf.colo || "unknown",
          country: cf.country || "unknown",
          timestamp: new Date().toISOString(),
          requestId
        }), { status: 200, headers: jsonHeaders });
      }
      if (url.pathname === "/diagnostics") {
        return new Response(JSON.stringify({
          ok: true,
          service: SERVICE_NAME,
          template: "PERSONAL_VLESS_WS_TUNNEL",
          colo: cf.colo || "unknown",
          asn: cf.asn || null,
          asOrganization: cf.asOrganization || "unknown",
          country: cf.country || "unknown",
          tlsVersion: cf.tlsVersion || "unknown",
          clientIp: request.headers.get("cf-connecting-ip") || "unknown",
          proxyFallbackConfigured: Boolean((env && env.PROXY_IP) || PROXY_IP_FALLBACK),
          requestId
        }), { status: 200, headers: jsonHeaders });
      }
      return new Response(JSON.stringify({ ok: false, error: "not_found", requestId }), { status: 404, headers: jsonHeaders });
    } catch (err) {
      return new Response(JSON.stringify({
        ok: false,
        error: "worker_exception_caught",
        detail: err && err.message ? String(err.message).slice(0, 160) : "unknown",
        requestId
      }), { status: 500, headers: jsonHeaders });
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

    fun generateUniqueWorkerName(prefix: String = "muxvpn-edge"): String {
        val cleanPrefix = prefix.trim().lowercase().replace(Regex("[^a-z0-9-]"), "").trim('-').ifBlank { "muxvpn-edge" }.take(24)
        val suffix = java.util.UUID.randomUUID().toString().replace("-", "").take(6)
        return "$cleanPrefix-$suffix"
    }

    /**
     * Queries Cloudflare's official GraphQL Analytics API (`workersInvocationsAdaptive`) for the
     * account's 24-hour Worker request/error usage so users can monitor the 100,000 req/day Free
     * tier quota. Gracefully returns an honest `permissionAvailable = false` snapshot when the
     * scoped token does not include Account Analytics:Read.
     */
    suspend fun fetchWorkerUsage24h(
        token: String,
        accountId: String
    ): com.cybermux.core.model.CloudflareUsageSnapshot = withContext(ioDispatcher) {
        val nowMs = System.currentTimeMillis()
        val sinceIso = java.time.Instant.ofEpochMilli(nowMs - 86_400_000L).toString()
        val query = """
            {"query":"query(${'$'}acct: String!, ${'$'}since: Time!) { viewer { accounts(filter: { accountTag: ${'$'}acct }) { workersInvocationsAdaptive(limit: 100, filter: { datetime_geq: ${'$'}since }) { sum { requests errors subrequests } } } } }","variables":{"acct":"$accountId","since":"$sinceIso"}}
        """.trimIndent()
        val req = Request.Builder()
            .url("$apiBaseUrl/graphql")
            .header("Authorization", "Bearer ${token.trim()}")
            .header("Accept", "application/json")
            .post(query.toRequestBody(jsonMediaType))
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext com.cybermux.core.model.CloudflareUsageSnapshot(
            permissionAvailable = false,
            fetchedAtEpochMs = nowMs,
            note = "Unable to reach Cloudflare GraphQL Analytics API."
        )
        if (resp.first !in 200..299) {
            return@withContext com.cybermux.core.model.CloudflareUsageSnapshot(
                permissionAvailable = false,
                fetchedAtEpochMs = nowMs,
                note = "Account Analytics:Read permission not granted on this token (HTTP ${resp.first})."
            )
        }
        val root = parseJsonObject(resp.second)
        val errors = root?.get("errors")?.let { runCatching { it.jsonArray }.getOrNull() }
        if (errors != null && errors.isNotEmpty()) {
            val msg = errors.firstOrNull()?.let { runCatching { it.jsonObject["message"]?.jsonPrimitive?.contentOrNull }.getOrNull() }
            return@withContext com.cybermux.core.model.CloudflareUsageSnapshot(
                permissionAvailable = false,
                fetchedAtEpochMs = nowMs,
                note = msg ?: "Analytics scope not enabled on this API token."
            )
        }
        val accounts = root?.get("data")?.let { runCatching { it.jsonObject["viewer"]?.jsonObject?.get("accounts")?.jsonArray }.getOrNull() }
        val rows = accounts?.firstOrNull()?.let { runCatching { it.jsonObject["workersInvocationsAdaptive"]?.jsonArray }.getOrNull() }
        var totalReq = 0L
        var totalErr = 0L
        var totalSub = 0L
        rows?.forEach { el ->
            val sum = runCatching { el.jsonObject["sum"]?.jsonObject }.getOrNull() ?: return@forEach
            totalReq += sum["requests"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            totalErr += sum["errors"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            totalSub += sum["subrequests"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        }
        com.cybermux.core.model.CloudflareUsageSnapshot(
            requestsLast24h = totalReq,
            errorsLast24h = totalErr,
            subrequestsLast24h = totalSub,
            freeDailyLimit = 100_000L,
            permissionAvailable = true,
            fetchedAtEpochMs = nowMs,
            note = if (totalReq >= 80_000L) "Approaching Cloudflare Free tier daily 100,000 request quota." else ""
        )
    }

    suspend fun deployWorker(
        token: String,
        accountId: String,
        scriptName: String,
        templateKind: WorkerTemplateKind,
        subdomain: String?,
        verifyHealthAfterDeploy: Boolean = true,
        personalOptions: PersonalWorkerDeployOptions? = null
    ): CloudflareApiResult<CloudflareWorkerSummary> = withContext(ioDispatcher) {
        val cleanName = scriptName.trim().lowercase()
        val optValidation = WorkerScriptValidator.validateOptions(cleanName, templateKind, personalOptions)
        if (!optValidation.valid) {
            return@withContext CloudflareApiResult.Failure(optValidation.errors.joinToString(" "))
        }
        val trimmedToken = token.trim()
        val code = CloudflareWorkerTemplates.renderTemplate(templateKind, cleanName, personalOptions)
        val scriptValidation = WorkerScriptValidator.validateGeneratedScript(code, templateKind)
        if (!scriptValidation.valid) {
            return@withContext CloudflareApiResult.Failure("Pre-deploy validation failed: ${scriptValidation.errors.joinToString(" ")}")
        }

        val metadata = """{"main_module":"worker.mjs","compatibility_date":"2026-04-07"}"""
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

        val subReq = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanName/subdomain")
            .header("Authorization", "Bearer $trimmedToken")
            .post("""{"enabled":true}""".toRequestBody(jsonMediaType))
            .build()
        runCatching { httpClient.newCall(subReq).execute().close() }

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
        var healthColo = ""
        var supportsTunnel = templateKind.supportsVpnTunnel
        var healthDiag: CloudflareDiagnosticReport? = null

        if (verifyHealthAfterDeploy && workerUrl != null) {
            repeat(2) { attempt ->
                if (attempt > 0) kotlinx.coroutines.delay(1_200L)
                when (val h = probeWorkerHealthDetailed(workerUrl)) {
                    is CloudflareApiResult.Success -> {
                        healthOk = h.data.ok
                        healthLatency = h.data.latencyMs
                        healthStatusCode = h.data.statusCode
                        healthColo = h.data.colo
                        if (h.data.supportsTunnel) supportsTunnel = true
                        healthDiag = h.data.diagnostic
                        if (h.data.ok) return@repeat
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
                lastHealthColo = healthColo,
                supportsTunnel = supportsTunnel,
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

    // -------------------------------------------------------------------------
    // Full Cloudflare Worker Dashboard APIs (Details, Env Vars, Secrets, Custom Domains, Routes, Tail)
    // -------------------------------------------------------------------------

    suspend fun getWorkerDetails(
        token: String,
        accountId: String,
        scriptName: String
    ): CloudflareApiResult<com.cybermux.core.model.CloudflareWorkerDetails> = withContext(ioDispatcher) {
        val cleanName = scriptName.trim().lowercase()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanName)) {
            return@withContext CloudflareApiResult.Failure("Invalid Worker script name.")
        }
        val trimmedToken = token.trim()

        val settingsResp = executeGet("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanName/settings", trimmedToken)
            ?: return@withContext CloudflareApiResult.Failure("Unable to reach Cloudflare Workers Settings API.")
        if (settingsResp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(settingsResp.second, "Failed to load Worker settings (HTTP ${settingsResp.first})."),
                httpStatus = settingsResp.first
            )
        }

        val resultObj = parseJsonObject(settingsResp.second)?.get("result")?.let { runCatching { it.jsonObject }.getOrNull() }
        val compatDate = resultObj?.get("compatibility_date")?.jsonPrimitive?.contentOrNull.orEmpty()
        val usageModel = resultObj?.get("usage_model")?.jsonPrimitive?.contentOrNull.orEmpty()
        val logpush = resultObj?.get("logpush")?.jsonPrimitive?.booleanOrNull == true
        val rawBindings = resultObj?.get("bindings")?.let { runCatching { it.jsonArray }.getOrNull() } ?: JsonArray(emptyList())

        val plainTextVars = mutableListOf<com.cybermux.core.model.CloudflareWorkerBinding>()
        val otherBindings = mutableListOf<com.cybermux.core.model.CloudflareWorkerBinding>()
        val secretNames = linkedSetOf<String>()
        rawBindings.forEach { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (name.isBlank()) return@forEach
            when (type) {
                "secret_text" -> secretNames += name
                "plain_text" -> {
                    val value = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    plainTextVars += com.cybermux.core.model.CloudflareWorkerBinding(
                        name = name,
                        type = type,
                        textValue = value
                    )
                }
                else -> {
                    val preview = obj["namespace_id"]?.jsonPrimitive?.contentOrNull
                        ?: obj["bucket_name"]?.jsonPrimitive?.contentOrNull
                        ?: obj["service"]?.jsonPrimitive?.contentOrNull
                        ?: obj["text"]?.jsonPrimitive?.contentOrNull
                        ?: ""
                    otherBindings += com.cybermux.core.model.CloudflareWorkerBinding(
                        name = name,
                        type = type,
                        textValue = preview
                    )
                }
            }
        }

        // Also query /secrets endpoint (returns ONLY names, never values!)
        val secretsResp = executeGet("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanName/secrets", trimmedToken)
        if (secretsResp != null && secretsResp.first in 200..299) {
            val arr = parseJsonObject(secretsResp.second)?.get("result")?.let { runCatching { it.jsonArray }.getOrNull() }
            arr?.forEach { el ->
                val name = runCatching { el.jsonObject["name"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                if (!name.isNullOrBlank()) secretNames += name
            }
        }

        // Query custom domains attached to this Worker (gracefully skipped if token lacks Custom Domains scope)
        val domains = when (val domRes = listWorkerDomains(trimmedToken, accountId, scriptNameFilter = cleanName)) {
            is CloudflareApiResult.Success -> domRes.data
            is CloudflareApiResult.Failure -> emptyList()
        }

        CloudflareApiResult.Success(
            com.cybermux.core.model.CloudflareWorkerDetails(
                scriptName = cleanName,
                compatibilityDate = compatDate,
                usageModel = usageModel,
                plainTextVars = plainTextVars,
                secretNames = secretNames.toList(),
                otherBindings = otherBindings,
                customDomains = domains,
                fetchedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun putWorkerSecret(
        token: String,
        accountId: String,
        scriptName: String,
        secretName: String,
        secretValue: String
    ): CloudflareApiResult<Unit> = withContext(ioDispatcher) {
        val cleanScript = scriptName.trim().lowercase()
        val cleanKey = secretName.trim()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanScript)) {
            return@withContext CloudflareApiResult.Failure("Invalid Worker name.")
        }
        if (!Regex("^[A-Za-z_][A-Za-z0-9_]{0,63}$").matches(cleanKey)) {
            return@withContext CloudflareApiResult.Failure("Secret name must start with a letter/underscore and use A-Z, 0-9, or _.")
        }
        if (secretValue.isBlank()) {
            return@withContext CloudflareApiResult.Failure("Secret value cannot be empty.")
        }
        val payload = """{"name":${jsonString(cleanKey)},"text":${jsonString(secretValue)},"type":"secret_text"}"""
        val req = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanScript/secrets")
            .header("Authorization", "Bearer ${token.trim()}")
            .put(payload.toRequestBody(jsonMediaType))
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error updating Worker secret.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to set secret '$cleanKey' (HTTP ${resp.first})."),
                httpStatus = resp.first
            )
        }
        CloudflareApiResult.Success(Unit)
    }

    suspend fun deleteWorkerSecret(
        token: String,
        accountId: String,
        scriptName: String,
        secretName: String
    ): CloudflareApiResult<Unit> = withContext(ioDispatcher) {
        val cleanScript = scriptName.trim().lowercase()
        val cleanKey = secretName.trim()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanScript) || cleanKey.isBlank()) {
            return@withContext CloudflareApiResult.Failure("Invalid Worker or secret name.")
        }
        val req = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanScript/secrets/$cleanKey")
            .header("Authorization", "Bearer ${token.trim()}")
            .delete()
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error deleting Worker secret.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to delete secret '$cleanKey' (HTTP ${resp.first})."),
                httpStatus = resp.first
            )
        }
        CloudflareApiResult.Success(Unit)
    }

    suspend fun updateWorkerPlainTextVar(
        token: String,
        accountId: String,
        scriptName: String,
        varName: String,
        varValue: String
    ): CloudflareApiResult<Unit> = withContext(ioDispatcher) {
        val cleanScript = scriptName.trim().lowercase()
        val cleanKey = varName.trim()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanScript)) {
            return@withContext CloudflareApiResult.Failure("Invalid Worker name.")
        }
        if (!Regex("^[A-Za-z_][A-Za-z0-9_]{0,63}$").matches(cleanKey)) {
            return@withContext CloudflareApiResult.Failure("Environment variable name must use A-Z, 0-9, or _.")
        }
        val settingsJson = """{"bindings":[{"name":${jsonString(cleanKey)},"text":${jsonString(varValue)},"type":"plain_text"}]}"""
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("settings", null, settingsJson.toRequestBody(jsonMediaType))
            .build()
        val req = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanScript/settings")
            .header("Authorization", "Bearer ${token.trim()}")
            .patch(multipart)
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error updating Worker variable.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to update env var '$cleanKey' (HTTP ${resp.first})."),
                httpStatus = resp.first
            )
        }
        CloudflareApiResult.Success(Unit)
    }

    suspend fun listWorkerDomains(
        token: String,
        accountId: String,
        scriptNameFilter: String? = null
    ): CloudflareApiResult<List<com.cybermux.core.model.CloudflareWorkerDomain>> = withContext(ioDispatcher) {
        val resp = executeGet("$apiBaseUrl/accounts/$accountId/workers/domains", token.trim())
            ?: return@withContext CloudflareApiResult.Failure("Unable to reach Cloudflare Workers Domains API.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to list custom domains (HTTP ${resp.first})."),
                httpStatus = resp.first
            )
        }
        val arr = parseJsonObject(resp.second)?.get("result")?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: JsonArray(emptyList())
        val domains = arr.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val hostname = obj["hostname"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val service = obj["service"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (hostname.isBlank()) return@mapNotNull null
            if (!scriptNameFilter.isNullOrBlank() && !service.equals(scriptNameFilter, ignoreCase = true)) {
                return@mapNotNull null
            }
            com.cybermux.core.model.CloudflareWorkerDomain(
                id = id,
                hostname = hostname,
                service = service,
                zoneId = obj["zone_id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                zoneName = obj["zone_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                environment = obj["environment"]?.jsonPrimitive?.contentOrNull ?: "production"
            )
        }
        CloudflareApiResult.Success(domains)
    }

    suspend fun attachWorkerDomain(
        token: String,
        accountId: String,
        zoneId: String,
        hostname: String,
        scriptName: String,
        environment: String = "production"
    ): CloudflareApiResult<com.cybermux.core.model.CloudflareWorkerDomain> = withContext(ioDispatcher) {
        val cleanHost = hostname.trim().lowercase()
        val cleanScript = scriptName.trim().lowercase()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanScript) || cleanHost.isBlank() || zoneId.isBlank()) {
            return@withContext CloudflareApiResult.Failure("Zone ID, hostname, and Worker name are required.")
        }
        val payload = """{"zone_id":${jsonString(zoneId.trim())},"hostname":${jsonString(cleanHost)},"service":${jsonString(cleanScript)},"environment":${jsonString(environment)}}"""
        val req = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/domains")
            .header("Authorization", "Bearer ${token.trim()}")
            .put(payload.toRequestBody(jsonMediaType))
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error attaching custom domain.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to attach domain '$cleanHost' (HTTP ${resp.first}). Check Advanced Token permissions."),
                httpStatus = resp.first
            )
        }
        val obj = parseJsonObject(resp.second)?.get("result")?.let { runCatching { it.jsonObject }.getOrNull() }
        CloudflareApiResult.Success(
            com.cybermux.core.model.CloudflareWorkerDomain(
                id = obj?.get("id")?.jsonPrimitive?.contentOrNull.orEmpty(),
                hostname = obj?.get("hostname")?.jsonPrimitive?.contentOrNull ?: cleanHost,
                service = obj?.get("service")?.jsonPrimitive?.contentOrNull ?: cleanScript,
                zoneId = obj?.get("zone_id")?.jsonPrimitive?.contentOrNull ?: zoneId,
                zoneName = obj?.get("zone_name")?.jsonPrimitive?.contentOrNull.orEmpty(),
                environment = obj?.get("environment")?.jsonPrimitive?.contentOrNull ?: environment
            )
        )
    }

    suspend fun deleteWorkerDomain(
        token: String,
        accountId: String,
        domainId: String
    ): CloudflareApiResult<Unit> = withContext(ioDispatcher) {
        val req = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/domains/${domainId.trim()}")
            .header("Authorization", "Bearer ${token.trim()}")
            .delete()
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error removing custom domain.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to detach custom domain (HTTP ${resp.first})."),
                httpStatus = resp.first
            )
        }
        CloudflareApiResult.Success(Unit)
    }

    suspend fun listZones(
        token: String,
        accountId: String
    ): CloudflareApiResult<List<com.cybermux.core.model.CloudflareZoneSummary>> = withContext(ioDispatcher) {
        val resp = executeGet("$apiBaseUrl/zones?account.id=$accountId&per_page=25", token.trim())
            ?: return@withContext CloudflareApiResult.Failure("Unable to reach Cloudflare Zones API.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Token lacks Zone:Read permission (HTTP ${resp.first}). Use the Advanced permission profile for custom domains & routes."),
                httpStatus = resp.first
            )
        }
        val arr = parseJsonObject(resp.second)?.get("result")?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: JsonArray(emptyList())
        val zones = arr.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            com.cybermux.core.model.CloudflareZoneSummary(
                id = id,
                name = name,
                status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "active"
            )
        }
        CloudflareApiResult.Success(zones)
    }

    suspend fun listZoneRoutes(
        token: String,
        zoneId: String
    ): CloudflareApiResult<List<com.cybermux.core.model.CloudflareWorkerRoute>> = withContext(ioDispatcher) {
        val resp = executeGet("$apiBaseUrl/zones/${zoneId.trim()}/workers/routes", token.trim())
            ?: return@withContext CloudflareApiResult.Failure("Unable to reach Cloudflare Zone Routes API.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to list Zone routes (HTTP ${resp.first}). Check Workers Routes:Read permission."),
                httpStatus = resp.first
            )
        }
        val arr = parseJsonObject(resp.second)?.get("result")?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: JsonArray(emptyList())
        val routes = arr.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val pattern = obj["pattern"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (id.isBlank() || pattern.isBlank()) return@mapNotNull null
            com.cybermux.core.model.CloudflareWorkerRoute(
                id = id,
                pattern = pattern,
                script = obj["script"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                zoneId = zoneId
            )
        }
        CloudflareApiResult.Success(routes)
    }

    suspend fun createZoneRoute(
        token: String,
        zoneId: String,
        pattern: String,
        scriptName: String
    ): CloudflareApiResult<com.cybermux.core.model.CloudflareWorkerRoute> = withContext(ioDispatcher) {
        val cleanPattern = pattern.trim()
        val cleanScript = scriptName.trim().lowercase()
        if (cleanPattern.isBlank() || !InputSanitizer.isSafeWorkerScriptName(cleanScript)) {
            return@withContext CloudflareApiResult.Failure("Route pattern and valid Worker name are required.")
        }
        val payload = """{"pattern":${jsonString(cleanPattern)},"script":${jsonString(cleanScript)}}"""
        val req = Request.Builder()
            .url("$apiBaseUrl/zones/${zoneId.trim()}/workers/routes")
            .header("Authorization", "Bearer ${token.trim()}")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error creating Worker route.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to create route '$cleanPattern' (HTTP ${resp.first})."),
                httpStatus = resp.first
            )
        }
        val obj = parseJsonObject(resp.second)?.get("result")?.let { runCatching { it.jsonObject }.getOrNull() }
        CloudflareApiResult.Success(
            com.cybermux.core.model.CloudflareWorkerRoute(
                id = obj?.get("id")?.jsonPrimitive?.contentOrNull.orEmpty(),
                pattern = cleanPattern,
                script = cleanScript,
                zoneId = zoneId
            )
        )
    }

    suspend fun deleteZoneRoute(
        token: String,
        zoneId: String,
        routeId: String
    ): CloudflareApiResult<Unit> = withContext(ioDispatcher) {
        val req = Request.Builder()
            .url("$apiBaseUrl/zones/${zoneId.trim()}/workers/routes/${routeId.trim()}")
            .header("Authorization", "Bearer ${token.trim()}")
            .delete()
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error deleting Worker route.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to delete route (HTTP ${resp.first})."),
                httpStatus = resp.first
            )
        }
        CloudflareApiResult.Success(Unit)
    }

    suspend fun createWorkerTail(
        token: String,
        accountId: String,
        scriptName: String
    ): CloudflareApiResult<com.cybermux.core.model.CloudflareWorkerTailInfo> = withContext(ioDispatcher) {
        val cleanScript = scriptName.trim().lowercase()
        if (!InputSanitizer.isSafeWorkerScriptName(cleanScript)) {
            return@withContext CloudflareApiResult.Failure("Invalid Worker script name.")
        }
        val req = Request.Builder()
            .url("$apiBaseUrl/accounts/$accountId/workers/scripts/$cleanScript/tails")
            .header("Authorization", "Bearer ${token.trim()}")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        val resp = runCatching {
            httpClient.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }
        }.getOrNull() ?: return@withContext CloudflareApiResult.Failure("Network error starting Workers Tail.")
        if (resp.first !in 200..299) {
            return@withContext CloudflareApiResult.Failure(
                extractCfError(resp.second, "Failed to open Worker tail (HTTP ${resp.first}). Check Workers Tail:Read permission."),
                httpStatus = resp.first
            )
        }
        val obj = parseJsonObject(resp.second)?.get("result")?.let { runCatching { it.jsonObject }.getOrNull() }
        val tailId = obj?.get("id")?.jsonPrimitive?.contentOrNull.orEmpty()
        CloudflareApiResult.Success(
            com.cybermux.core.model.CloudflareWorkerTailInfo(
                id = tailId,
                url = obj?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty(),
                expiresAt = obj?.get("expires_at")?.jsonPrimitive?.contentOrNull.orEmpty(),
                available = tailId.isNotBlank()
            )
        )
    }

    suspend fun fetchWorkerDiagnostics(workerUrl: String): CloudflareApiResult<String> = withContext(ioDispatcher) {
        val cleanUrl = workerUrl.trim().trimEnd('/')
        val allowLoopbackTest = apiBaseUrl.startsWith("http://") &&
            (cleanUrl.startsWith("http://localhost:") || cleanUrl.startsWith("http://127.0.0.1:"))
        if (!cleanUrl.startsWith("https://") && !allowLoopbackTest) {
            return@withContext CloudflareApiResult.Failure("Worker URL must start with https://")
        }
        try {
            val req = Request.Builder()
                .url("$cleanUrl/diagnostics")
                .header("User-Agent", "MuxVpn-Diagnostics/2.6")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty().take(2048)
                if (resp.isSuccessful) {
                    CloudflareApiResult.Success(body)
                } else {
                    CloudflareApiResult.Failure(
                        "Diagnostics endpoint returned HTTP ${resp.code}",
                        httpStatus = resp.code,
                        diagnostic = CloudflareErrorDiagnostics.diagnose(resp.code.toString(), resp.code, body)
                    )
                }
            }
        } catch (e: Exception) {
            CloudflareApiResult.Failure("Diagnostics request failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * Performs a genuine TLS + RFC 6455 HTTP/1.1 WebSocket Upgrade probe (`101 Switching Protocols`)
     * directly against [dialHost]:443 using SNI=[sniHost] and path=[wsPath]. Verifies that the
     * Worker's VLESS/Trojan WebSocket tunnel handler is actually reachable and accepting upgrades.
     */
    suspend fun testWorkerWebSocketHandshake(
        dialHost: String,
        sniHost: String,
        wsPath: String,
        port: Int = 443,
        timeoutMs: Int = 4_500
    ): CloudflareApiResult<Int> = withContext(ioDispatcher) {
        val cleanDial = dialHost.trim().removeSurrounding("[", "]")
        val cleanSni = sniHost.trim().ifBlank { cleanDial }
        val cleanPath = wsPath.trim().let { if (it.startsWith("/")) it else "/$it" }
        val started = System.nanoTime()
        try {
            java.net.Socket().use { raw ->
                raw.soTimeout = timeoutMs
                raw.connect(java.net.InetSocketAddress(cleanDial, port), timeoutMs)
                val factory = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
                val tls = factory.createSocket(raw, cleanSni, port, true) as javax.net.ssl.SSLSocket
                tls.use { sock ->
                    sock.soTimeout = timeoutMs
                    val params = sock.sslParameters
                    params.serverNames = listOf(javax.net.ssl.SNIHostName(cleanSni))
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    sock.sslParameters = params
                    sock.startHandshake()

                    val wsKeyBytes = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
                    val wsKey = java.util.Base64.getEncoder().encodeToString(wsKeyBytes)
                    val httpReq = "GET $cleanPath HTTP/1.1\r\n" +
                        "Host: $cleanSni\r\n" +
                        "Upgrade: websocket\r\n" +
                        "Connection: Upgrade\r\n" +
                        "Sec-WebSocket-Key: $wsKey\r\n" +
                        "Sec-WebSocket-Version: 13\r\n" +
                        "User-Agent: MuxVpn-WsProbe/2.6\r\n\r\n"
                    sock.outputStream.write(httpReq.toByteArray(Charsets.US_ASCII))
                    sock.outputStream.flush()

                    val buf = ByteArray(1024)
                    val n = sock.inputStream.read(buf)
                    val elapsedMs = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
                    if (n <= 0) {
                        return@withContext CloudflareApiResult.Failure("Worker closed connection before WebSocket upgrade response.")
                    }
                    val statusLine = String(buf, 0, n, Charsets.US_ASCII).lineSequence().firstOrNull().orEmpty()
                    if (statusLine.contains(" 101 ")) {
                        CloudflareApiResult.Success(elapsedMs)
                    } else {
                        val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                        CloudflareApiResult.Failure(
                            "WebSocket upgrade rejected ($statusLine).",
                            httpStatus = code,
                            diagnostic = code?.let { CloudflareErrorDiagnostics.diagnose(it.toString(), it, statusLine) }
                        )
                    }
                }
            }
        } catch (e: Exception) {
            CloudflareApiResult.Failure("WebSocket TLS probe failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    suspend fun probeWorkerHealthDetailed(workerUrl: String): CloudflareApiResult<WorkerHealthCheckResult> =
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
                    .header("User-Agent", "MuxVpn-HealthCheck/2.6")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val latencyMs = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val parsed = parseJsonObject(body)
                        val colo = parsed?.get("colo")?.jsonPrimitive?.contentOrNull.orEmpty()
                        val supportsTunnel = parsed?.get("supportsTcpVlessWs")?.jsonPrimitive?.booleanOrNull == true
                        CloudflareApiResult.Success(
                            WorkerHealthCheckResult(
                                ok = true,
                                latencyMs = latencyMs,
                                statusCode = resp.code,
                                colo = colo,
                                supportsTunnel = supportsTunnel
                            )
                        )
                    } else {
                        val diag = CloudflareErrorDiagnostics.diagnose(
                            codeInput = resp.code.toString(),
                            httpStatus = resp.code,
                            responseBodySnippet = body
                        )
                        CloudflareApiResult.Success(
                            WorkerHealthCheckResult(
                                ok = false,
                                latencyMs = latencyMs,
                                statusCode = resp.code,
                                diagnostic = diag
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                CloudflareApiResult.Failure("Health probe failed: ${e.javaClass.simpleName}: ${e.message ?: "unreachable"}")
            }
        }

    suspend fun testWorkerHealth(workerUrl: String): CloudflareApiResult<Triple<Boolean, Int, CloudflareDiagnosticReport?>> =
        when (val res = probeWorkerHealthDetailed(workerUrl)) {
            is CloudflareApiResult.Success -> CloudflareApiResult.Success(
                Triple(res.data.ok, res.data.latencyMs, res.data.diagnostic)
            )
            is CloudflareApiResult.Failure -> res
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

    private fun jsonString(raw: String): String {
        val escaped = buildString(raw.length + 2) {
            append('"')
            for (ch in raw) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
            append('"')
        }
        return escaped
    }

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
