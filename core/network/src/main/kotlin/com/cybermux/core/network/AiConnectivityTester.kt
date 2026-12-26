package com.cybermux.core.network

import com.cybermux.core.model.AiConnectivityResult
import com.cybermux.core.model.AiProbeStatus
import com.cybermux.core.model.AiServiceTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class AiConnectivityTester(
    private val baseClient: OkHttpClient,
    private val ipDetector: PublicIpDetector,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    val defaultTargets: List<AiServiceTarget> = listOf(
        AiServiceTarget(
            id = "gemini_web",
            name = "Google Gemini",
            category = "AI Web",
            host = "gemini.google.com",
            testUrl = "https://gemini.google.com/",
            openUrl = "https://gemini.google.com/"
        ),
        AiServiceTarget(
            id = "gemini_api",
            name = "Gemini API",
            category = "AI API",
            host = "generativelanguage.googleapis.com",
            testUrl = "https://generativelanguage.googleapis.com/",
            openUrl = "https://aistudio.google.com/"
        ),
        AiServiceTarget(
            id = "chatgpt_web",
            name = "ChatGPT",
            category = "AI Web",
            host = "chatgpt.com",
            testUrl = "https://chatgpt.com/",
            openUrl = "https://chatgpt.com/"
        ),
        AiServiceTarget(
            id = "openai_api",
            name = "OpenAI API",
            category = "AI API",
            host = "api.openai.com",
            testUrl = "https://api.openai.com/v1/models",
            openUrl = "https://platform.openai.com/"
        ),
        AiServiceTarget(
            id = "claude_web",
            name = "Claude",
            category = "AI Web",
            host = "claude.ai",
            testUrl = "https://claude.ai/",
            openUrl = "https://claude.ai/"
        ),
        AiServiceTarget(
            id = "perplexity",
            name = "Perplexity AI",
            category = "AI Search",
            host = "www.perplexity.ai",
            testUrl = "https://www.perplexity.ai/",
            openUrl = "https://www.perplexity.ai/"
        ),
        AiServiceTarget(
            id = "github_https",
            name = "GitHub HTTPS",
            category = "HTTPS Baseline",
            host = "github.com",
            testUrl = "https://github.com/",
            openUrl = "https://github.com/"
        )
    )

    suspend fun testTarget(
        target: AiServiceTarget,
        observedPublicIp: String? = null,
        localSocksPort: Int? = null
    ): AiConnectivityResult = withContext(ioDispatcher) {
        val testedAt = System.currentTimeMillis()
        val ip = observedPublicIp ?: ipDetector.detectCurrentIp(localSocksPort).ip.takeIf { it.isNotBlank() }

        // Step 1: DNS resolution timing (skipped only when routing through SOCKS5 remote DNS)
        var dnsIps: List<String> = emptyList()
        var dnsLatencyMs: Int? = null
        if (localSocksPort == null) {
            val dnsStart = System.nanoTime()
            try {
                dnsIps = InetAddress.getAllByName(target.host).mapNotNull { it.hostAddress }.distinct().take(4)
                dnsLatencyMs = ((System.nanoTime() - dnsStart) / 1_000_000L).toInt().coerceAtLeast(1)
            } catch (e: UnknownHostException) {
                return@withContext AiConnectivityResult(
                    target = target,
                    status = AiProbeStatus.DNS_FAILED,
                    observedPublicIp = ip,
                    diagnosticDetail = "DNS resolution failed for ${target.host}: ${e.message ?: "NXDOMAIN"}",
                    testedAtEpochMs = testedAt
                )
            } catch (e: Exception) {
                return@withContext AiConnectivityResult(
                    target = target,
                    status = AiProbeStatus.ERROR,
                    observedPublicIp = ip,
                    diagnosticDetail = "DNS error: ${e.javaClass.simpleName}",
                    testedAtEpochMs = testedAt
                )
            }
        }

        // Step 2: Real HTTPS reachability check (HEAD/GET without transmitting any user prompts or API keys)
        val client = if (localSocksPort != null && localSocksPort > 0) {
            CyberHttpFactory.withLocalSocksProxy(baseClient, localSocksPort)
        } else {
            baseClient
        }.newBuilder().followRedirects(false).build()

        val httpStart = System.nanoTime()
        try {
            val req = Request.Builder()
                .url(target.testUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) CyberMux-Diagnostic/1.0")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val elapsedMs = ((System.nanoTime() - httpStart) / 1_000_000L).toInt().coerceAtLeast(1)
                val code = resp.code
                val cfMitigated = resp.header("cf-mitigated") != null
                val (status, detail) = when {
                    cfMitigated || code == 403 || code == 451 ->
                        AiProbeStatus.CHALLENGED_OR_BLOCKED to "HTTP $code — provider region/WAF challenge or restriction detected."
                    code in 200..399 || code == 401 || code == 404 ->
                        // Note: API endpoints like /v1/models return 401/404 without auth — proves HTTPS endpoint is reachable!
                        AiProbeStatus.REACHABLE to "HTTP $code reachable in ${elapsedMs}ms (TLS verified)."
                    code == 429 ->
                        AiProbeStatus.CHALLENGED_OR_BLOCKED to "HTTP 429 — exit IP is currently rate-limited by provider."
                    else ->
                        AiProbeStatus.ERROR to "HTTP $code unexpected response."
                }
                AiConnectivityResult(
                    target = target,
                    status = status,
                    dnsResolvedIps = dnsIps,
                    dnsLatencyMs = dnsLatencyMs,
                    tcpTlsLatencyMs = elapsedMs,
                    totalLatencyMs = (dnsLatencyMs ?: 0) + elapsedMs,
                    httpStatusCode = code,
                    observedPublicIp = ip,
                    diagnosticDetail = detail,
                    testedAtEpochMs = testedAt
                )
            }
        } catch (e: SSLException) {
            AiConnectivityResult(
                target = target,
                status = AiProbeStatus.TLS_FAILED,
                dnsResolvedIps = dnsIps,
                dnsLatencyMs = dnsLatencyMs,
                observedPublicIp = ip,
                diagnosticDetail = "TLS handshake failed (possible SNI filtering or MITM): ${e.message ?: e.javaClass.simpleName}",
                testedAtEpochMs = testedAt
            )
        } catch (e: SocketTimeoutException) {
            AiConnectivityResult(
                target = target,
                status = AiProbeStatus.TIMEOUT,
                dnsResolvedIps = dnsIps,
                dnsLatencyMs = dnsLatencyMs,
                observedPublicIp = ip,
                diagnosticDetail = "Connection timed out while contacting ${target.host}.",
                testedAtEpochMs = testedAt
            )
        } catch (e: Exception) {
            AiConnectivityResult(
                target = target,
                status = AiProbeStatus.ERROR,
                dnsResolvedIps = dnsIps,
                dnsLatencyMs = dnsLatencyMs,
                observedPublicIp = ip,
                diagnosticDetail = "${e.javaClass.simpleName}: ${e.message ?: "connection failed"}",
                testedAtEpochMs = testedAt
            )
        }
    }
}
