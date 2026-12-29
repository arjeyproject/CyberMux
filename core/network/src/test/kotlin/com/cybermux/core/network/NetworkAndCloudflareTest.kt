package com.cybermux.core.network

import com.cybermux.core.model.AdminSession
import com.cybermux.core.model.IpType
import com.cybermux.core.model.ReputationGrade
import com.cybermux.core.model.WorkerTemplateKind
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkAndCloudflareTest {

    @Test
    fun ipReputationAnalyzer_parsesTraceAndIpWhoIsAndClassifiesIsp() {
        val trace = IpReputationAnalyzer.parseCloudflareTrace(
            """
            fl=29f12
            ip=198.51.100.24
            colo=FRA
            warp=on
            loc=DE
            """.trimIndent()
        )
        assertEquals("198.51.100.24", trace["ip"])
        assertEquals("FRA", trace["colo"])
        assertEquals("on", trace["warp"])

        val whoisJson = """
            {
              "success": true,
              "ip": "203.0.113.5",
              "country": "Iran",
              "country_code": "IR",
              "region": "Tehran",
              "city": "Tehran",
              "connection": {
                "asn": 44244,
                "org": "Irancell Mobile",
                "isp": "MTN Irancell Cellular"
              }
            }
        """.trimIndent()
        val intel = IpReputationAnalyzer.parseIpWhoIs(whoisJson, colo = "DXB", isWarp = false)
        assertNotNull(intel)
        assertEquals("AS44244", intel!!.asn)
        assertEquals(IpType.MOBILE_CELLULAR, intel.ipType)
        assertEquals(ReputationGrade.CLEAN_VERIFIED, intel.reputationGrade)
        assertTrue(intel.ispFingerprint("cellular").startsWith("AS44244|"))
    }

    @Test
    fun publicIpDetector_fallsBackGracefullyWhenPrimaryGeoFails() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse =
                    when (request.path) {
                        "/v4" -> MockResponse().setResponseCode(200).setBody("ip=198.51.100.77\n")
                        "/v6" -> MockResponse().setResponseCode(200).setBody("2001:db8::77\n")
                        "/trace" -> MockResponse().setResponseCode(200).setBody("ip=198.51.100.77\ncolo=AMS\nwarp=on\nloc=NL\n")
                        "/ipinfo" -> MockResponse().setResponseCode(503).setBody("error")
                        "/ipapi" -> MockResponse().setResponseCode(429).setBody("rate limited")
                        else -> MockResponse().setResponseCode(500).setBody("error")
                    }
            }

            val detector = PublicIpDetector(
                baseClient = OkHttpClient(),
                traceUrl = server.url("/trace").toString(),
                traceFallbackUrl = server.url("/trace2").toString(),
                ipv4TraceUrl = server.url("/v4").toString(),
                ipv4FallbackUrl = server.url("/v4fb").toString(),
                ipv6TraceUrl = server.url("/v6").toString(),
                ipv6FallbackUrl = server.url("/v6fb").toString(),
                ipWhoIsBaseUrl = server.url("/whois/").toString(),
                ipInfoUrl = server.url("/ipinfo").toString(),
                ipApiCoUrl = server.url("/ipapi").toString(),
                ipSbUrl = server.url("/ipsb").toString()
            )
            val result = detector.detectCurrentIp(previousIp = "203.0.113.1")
            assertTrue(result.isAvailable)
            assertEquals("198.51.100.77", result.ip)
            assertEquals("198.51.100.77", result.ipv4)
            assertEquals("2001:db8::77", result.ipv6)
            assertEquals("203.0.113.1", result.previousIp)
            assertEquals("AMS", result.colo)
            assertEquals("NL", result.countryCode)
            assertEquals("Netherlands", result.countryName)
            assertEquals("cloudflare-trace", result.source)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun countryFlagHelper_returnsExactFlagOnlyForVerifiedIsoCodes() {
        assertEquals("🇩🇪", com.cybermux.core.model.CountryFlagHelper.toFlagEmoji("DE"))
        assertEquals("🇮🇷", com.cybermux.core.model.CountryFlagHelper.toFlagEmoji("ir"))
        assertEquals("", com.cybermux.core.model.CountryFlagHelper.toFlagEmoji(""))
        assertEquals("", com.cybermux.core.model.CountryFlagHelper.toFlagEmoji("USA"))
        assertEquals("", com.cybermux.core.model.CountryFlagHelper.toFlagEmoji("12"))
    }

    @Test
    fun endpointPingTester_measuresRealLocalTcpLatencyAndHandlesUnreachable() = runTest {
        val pingTester = EndpointPingTester(OkHttpClient())
        java.net.ServerSocket(0).use { listener ->
            val res = pingTester.measureTcp("127.0.0.1", listener.localPort, timeoutMs = 1500, targetLabel = "Local Test")
            assertEquals(com.cybermux.core.model.PingTestStatus.SUCCESS, res.status)
            assertNotNull(res.latencyMs)
            assertTrue(res.latencyMs!! >= 1)
            assertEquals("TCP", res.methodLabel)
        }

        // Closed port on loopback should report FAILED cleanly
        val unusedPort = java.net.ServerSocket(0).use { it.localPort }
        val failRes = pingTester.measureTcp("127.0.0.1", unusedPort, timeoutMs = 800, targetLabel = "Closed")
        assertEquals(com.cybermux.core.model.PingTestStatus.FAILED, failRes.status)
    }

    @Test
    fun cloudflareErrorDiagnostics_diagnoses1101_1102_1027_1016_and_52x() {
        val d1101 = CloudflareErrorDiagnostics.diagnose("1101")
        assertEquals("1101", d1101.errorCode)
        assertFalse(d1101.isPlatformLimitation)
        assertTrue(d1101.rootCauses.isNotEmpty())

        val d1102 = CloudflareErrorDiagnostics.diagnose("1102")
        assertTrue(d1102.isPlatformLimitation)

        val d1027 = CloudflareErrorDiagnostics.diagnose("1027")
        assertTrue(d1027.isPlatformLimitation)

        val d1016 = CloudflareErrorDiagnostics.diagnose("1016")
        assertEquals("Origin DNS Error", d1016.category)

        val d525 = CloudflareErrorDiagnostics.diagnose("525")
        assertEquals(525, d525.httpStatus)
        assertTrue(d525.summaryEn.contains("SSL/TLS"))
    }

    @Test
    fun cloudflareApiClient_rejectsGlobalApiKeyAndDeploysWithScopedToken() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val client = CloudflareApiClient(
                httpClient = OkHttpClient(),
                apiBaseUrl = server.url("/client/v4").toString().trimEnd('/')
            )

            // Global API Key (37 lowercase hex chars) MUST be rejected before network call
            val rejected = client.verifyAndFetchAccount("0123456789abcdef0123456789abcdef01234")
            assertTrue(rejected is CloudflareApiResult.Failure)
            assertTrue((rejected as CloudflareApiResult.Failure).message.contains("Global API Keys"))

            // Scoped token verification + account + subdomain + deploy
            server.enqueue(MockResponse().setBody("""{"success":true,"result":{"status":"active"}}"""))
            server.enqueue(MockResponse().setBody("""{"success":true,"result":[{"id":"acct123","name":"CyberMux Dev"}]}"""))
            server.enqueue(MockResponse().setBody("""{"success":true,"result":{"subdomain":"cybermux"}}"""))
            val authRes = client.verifyAndFetchAccount("cf_scoped_token_example_ABCDEF1234567890_xyz")
            assertTrue(authRes is CloudflareApiResult.Success)
            val acct = (authRes as CloudflareApiResult.Success).data
            assertEquals("acct123", acct.accountId)
            assertEquals("cybermux", acct.workersSubdomain)

            server.enqueue(MockResponse().setBody("""{"success":true,"result":{"id":"cybermux-diag"}}"""))
            server.enqueue(MockResponse().setBody("""{"success":true,"result":{"enabled":true}}"""))
            val dep = client.deployWorker("cf_scoped_token_example_ABCDEF1234567890_xyz", "acct123", "cybermux-diag", WorkerTemplateKind.HEALTH_DIAGNOSTICS, "cybermux")
            assertTrue(dep is CloudflareApiResult.Success)
            assertEquals("https://cybermux-diag.cybermux.workers.dev", (dep as CloudflareApiResult.Success).data.subdomainUrl)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun adminApiClient_rejectsNonHttpsAndExpiredSessions() = runTest {
        val client = AdminApiClient(OkHttpClient())
        val insecure = client.authenticate("http://insecure.example.com", "code")
        assertTrue(insecure is AdminApiResult.Error)

        val expired = AdminSession(
            sessionToken = "tok",
            ownerLabel = "Owner",
            expiresAtEpochMs = System.currentTimeMillis() - 1_000L,
            workerBaseUrl = "https://worker.example.com"
        )
        assertTrue(expired.isExpired())
        val dashRes = client.fetchDashboard(expired)
        assertTrue(dashRes is AdminApiResult.Error)
        assertEquals(401, (dashRes as AdminApiResult.Error).code)
    }

    @Test
    fun cloudflareApiClient_generatesValidUniqueWorkerNames() {
        val client = CloudflareApiClient(OkHttpClient())
        val n1 = client.generateUniqueWorkerName("cybermux-edge")
        val n2 = client.generateUniqueWorkerName("cybermux-edge")
        assertTrue(n1.startsWith("cybermux-edge-"))
        assertTrue(n1 != n2)
        assertEquals("https://dash.cloudflare.com/profile/api-tokens", CloudflareApiClient.CLOUDFLARE_API_TOKENS_URL)
    }

    @Test
    fun networkDiagnosticsRunner_runsDualStackAndDnsChecksAgainstLocalServer() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("ip=203.0.113.10\ncolo=FRA\n"))
            server.enqueue(MockResponse().setResponseCode(503).setBody("no v6"))
            val runner = NetworkDiagnosticsRunner(
                baseClient = OkHttpClient(),
                pingTester = EndpointPingTester(OkHttpClient()),
                ipv4ProbeUrl = server.url("/v4").toString(),
                ipv6ProbeUrl = server.url("/v6").toString(),
                defaultDohJsonUrl = server.url("/doh").toString()
            )
            val ds = runner.runDualStackCheck()
            assertTrue(ds.ipv4Reachable)
            assertEquals("203.0.113.10", ds.ipv4Address)
            assertFalse(ds.ipv6Reachable)

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"Status":0,"Answer":[{"data":"1.1.1.1"}]}"""))
            val dns = runner.runDnsDiagnostic(isVpnConnected = true, isTorActive = false)
            assertTrue(dns.dohReachable)
            assertNotNull(dns.dohLatencyMs)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun protocolQualityScorer_prefersStableReliableTunnelOverUnstableFasterOne() {
        // Unverified traffic must score 0
        val unverified = ProtocolQualityScorer.score(
            trafficVerified = false,
            dnsVerified = false,
            connectTimeMs = 500,
            latencyMs = 20,
            jitterMs = 2,
            downloadKbps = 5000,
            uploadKbps = 2000
        )
        assertEquals(0.0, unverified.second, 0.001)

        // Slower but rock-solid tunnel (DNS verified, low jitter)
        val stableSlower = ProtocolQualityScorer.score(
            trafficVerified = true,
            dnsVerified = true,
            connectTimeMs = 2400,
            latencyMs = 150,
            jitterMs = 12,
            downloadKbps = 450,
            uploadKbps = 200
        )
        // Slightly faster raw latency but DNS broken & severe jitter
        val unstableFaster = ProtocolQualityScorer.score(
            trafficVerified = true,
            dnsVerified = false,
            connectTimeMs = 1000,
            latencyMs = 95,
            jitterMs = 260,
            downloadKbps = 500,
            uploadKbps = 0
        )
        assertTrue(
            "Stable verified tunnel (${stableSlower.second}) should outrank unstable tunnel (${unstableFaster.second})",
            stableSlower.second > unstableFaster.second
        )
    }

    @Test
    fun workerScriptValidator_validatesPersonalVlessWsTemplateAndRejectsInvalidOptions() {
        val validOpts = PersonalWorkerDeployOptions(
            uuid = "11111111-2222-4333-8444-555555555555",
            wsPath = "/ws",
            proxyIpFallback = "",
            dohUpstream = "https://cloudflare-dns.com/dns-query"
        )
        val optCheck = WorkerScriptValidator.validateOptions(
            scriptName = "cybermux-edge-test",
            templateKind = WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL,
            options = validOpts
        )
        assertTrue(optCheck.valid)

        val script = CloudflareWorkerTemplates.renderTemplate(
            kind = WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL,
            scriptName = "cybermux-edge-test",
            personalOptions = validOpts
        )
        val scriptCheck = WorkerScriptValidator.validateGeneratedScript(
            script = script,
            templateKind = WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL
        )
        assertTrue("Expected valid Personal VLESS-WS Worker script: ${scriptCheck.errors}", scriptCheck.valid)

        // Invalid UUID and insecure http:// DoH must be rejected
        val badOpts = WorkerScriptValidator.validateOptions(
            scriptName = "cybermux-edge-test",
            templateKind = WorkerTemplateKind.PERSONAL_VLESS_WS_TUNNEL,
            options = PersonalWorkerDeployOptions(uuid = "bad-uuid", wsPath = "/../bad", dohUpstream = "http://insecure")
        )
        assertFalse(badOpts.valid)
        assertTrue(badOpts.errors.size >= 3)
    }

    @Test
    fun publicProxyValidator_parsesValidLinesRejectsLocalhostAndDeduplicates() {
        val input = """
            # comment line
            socks5://198.51.100.10:1080
            socks5://198.51.100.10:1080
            http://203.0.113.20:8080
            198.51.100.30:1081
            socks5://127.0.0.1:1080
            http://localhost:8080
            invalid-line-no-port
        """.trimIndent()
        val parsed = PublicProxyValidator(OkHttpClient()).parseProxyLines(input, sourceLabel = "Community List")
        assertEquals(3, parsed.size)
        assertEquals("198.51.100.10", parsed[0].host)
        assertEquals(com.cybermux.core.model.ProxyProtocol.SOCKS5, parsed[0].protocol)
        assertEquals("203.0.113.20", parsed[1].host)
        assertEquals(com.cybermux.core.model.ProxyProtocol.HTTP, parsed[1].protocol)
        assertEquals("198.51.100.30", parsed[2].host)
        assertEquals(1081, parsed[2].port)
    }

    @Test
    fun subscriptionFetcher_enforcesHttpsSsrfAndFetchesBody() = runTest {
        val strict = SubscriptionFetcher(OkHttpClient())
        assertTrue(strict.fetchSubscription("http://example.com/sub").isFailure)
        assertTrue(strict.fetchSubscription("https://127.0.0.1/sub").isFailure)
        assertTrue(strict.fetchSubscription("https://192.168.1.1/sub").isFailure)

        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("vless://1111@a.example:443#Sub1"))
            val fetcher = SubscriptionFetcher(OkHttpClient(), allowLoopbackForTests = true)
            val res = fetcher.fetchSubscription(server.url("/sub").toString())
            assertTrue(res.isSuccess)
            assertEquals("vless://1111@a.example:443#Sub1", res.getOrThrow())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun cloudflareApiClient_fetches24hUsageQuotaAndHandlesMissingAnalyticsScope() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val client = CloudflareApiClient(
                httpClient = OkHttpClient(),
                apiBaseUrl = server.url("/client/v4").toString().trimEnd('/')
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"data":{"viewer":{"accounts":[{"workersInvocationsAdaptive":[{"sum":{"requests":12500,"errors":4,"subrequests":3000}}]}]}}}"""
                )
            )
            val ok = client.fetchWorkerUsage24h("cf_tok_1234567890", "acct123")
            assertTrue(ok.permissionAvailable)
            assertEquals(12500L, ok.requestsLast24h)
            assertEquals(4L, ok.errorsLast24h)
            assertEquals(3000L, ok.subrequestsLast24h)
            assertEquals(100_000L, ok.freeDailyLimit)

            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"errors":[{"message":"unauthorized"}]}"""))
            val denied = client.fetchWorkerUsage24h("cf_tok_1234567890", "acct123")
            assertFalse(denied.permissionAvailable)
            assertTrue(denied.note.contains("403"))
        } finally {
            server.shutdown()
        }
    }
}
