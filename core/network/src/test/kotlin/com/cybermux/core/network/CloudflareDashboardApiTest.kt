package com.cybermux.core.network

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareDashboardApiTest {

    @Test
    fun `full Worker dashboard API handles settings, vars, secrets, custom domains, zone routes, tail, and diagnostics`() = runTest {
        val server = MockWebServer()
        val seenRequests = mutableListOf<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val key = "${request.method} ${request.path}"
                seenRequests += key
                return when {
                    request.method == "GET" && request.path == "/client/v4/accounts/acct123/workers/scripts/mux-edge/settings" ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "success": true,
                              "result": {
                                "compatibility_date": "2026-04-07",
                                "usage_model": "standard",
                                "bindings": [
                                  {"name": "PROXY_IP", "type": "plain_text", "text": "162.159.192.1"},
                                  {"name": "AUTH_SECRET", "type": "secret_text"},
                                  {"name": "EDGE_KV", "type": "kv_namespace", "namespace_id": "ns-99"}
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                    request.method == "GET" && request.path == "/client/v4/accounts/acct123/workers/scripts/mux-edge/secrets" ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"success":true,"result":[{"name":"AUTH_SECRET","type":"secret_text"},{"name":"PANEL_PW","type":"secret_text"}]}"""
                        )
                    request.method == "GET" && request.path?.startsWith("/client/v4/accounts/acct123/workers/domains") == true ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"success":true,"result":[{"id":"dom-1","hostname":"edge.example.com","service":"mux-edge","environment":"production","zone_id":"z-1","zone_name":"example.com"}]}"""
                        )
                    request.method == "PUT" && request.path == "/client/v4/accounts/acct123/workers/scripts/mux-edge/secrets" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":{"name":"API_KEY","type":"secret_text"}}""")
                    request.method == "DELETE" && request.path == "/client/v4/accounts/acct123/workers/scripts/mux-edge/secrets/API_KEY" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":null}""")
                    request.method == "PATCH" && request.path == "/client/v4/accounts/acct123/workers/scripts/mux-edge/settings" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":{"bindings":[{"name":"PROXY_IP","type":"plain_text","text":"1.1.1.1"}]}}""")
                    request.method == "PUT" && request.path == "/client/v4/accounts/acct123/workers/domains" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":{"id":"dom-2","hostname":"vpn.example.com","service":"mux-edge","environment":"production","zone_id":"z-1"}}""")
                    request.method == "DELETE" && request.path == "/client/v4/accounts/acct123/workers/domains/dom-2" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":null}""")
                    request.method == "GET" && request.path?.startsWith("/client/v4/zones") == true && request.path?.contains("/workers/routes") == false ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":[{"id":"z-1","name":"example.com","status":"active"}]}""")
                    request.method == "GET" && request.path == "/client/v4/zones/z-1/workers/routes" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":[{"id":"r-1","pattern":"edge.example.com/*","script":"mux-edge"}]}""")
                    request.method == "POST" && request.path == "/client/v4/zones/z-1/workers/routes" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":{"id":"r-2","pattern":"ws.example.com/*","script":"mux-edge"}}""")
                    request.method == "DELETE" && request.path == "/client/v4/zones/z-1/workers/routes/r-2" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":{"id":"r-2"}}""")
                    request.method == "POST" && request.path == "/client/v4/accounts/acct123/workers/scripts/mux-edge/tails" ->
                        MockResponse().setResponseCode(200).setBody("""{"success":true,"result":{"id":"tail-88","url":"wss://tail.developers.workers.dev/tail-88","expires_at":"2026-12-30T00:00:00Z"}}""")
                    request.method == "GET" && request.path == "/diagnostics" ->
                        MockResponse().setResponseCode(200).setBody("""{"ok":true,"transport":"vless-trojan-ws","udp":"dns-over-https-only"}""")
                    else -> MockResponse().setResponseCode(404).setBody("""{"success":false,"errors":[{"message":"not found: $key"}]}""")
                }
            }
        }
        server.start()

        try {
            val token = "cf_scoped_token_1234567890_valid_format"
            val client = CloudflareApiClient(
                httpClient = OkHttpClient(),
                apiBaseUrl = server.url("/client/v4").toString().trimEnd('/')
            )

            val details = (client.getWorkerDetails(token, "acct123", "mux-edge") as CloudflareApiResult.Success).data
            assertEquals("2026-04-07", details.compatibilityDate)
            assertEquals(1, details.plainTextVars.size)
            assertEquals("PROXY_IP", details.plainTextVars.first().name)
            assertEquals("162.159.192.1", details.plainTextVars.first().textValue)
            assertEquals(listOf("AUTH_SECRET", "PANEL_PW"), details.secretNames)
            assertEquals(1, details.otherBindings.size)
            assertEquals("EDGE_KV", details.otherBindings.first().name)
            assertEquals(1, details.customDomains.size)
            assertEquals("edge.example.com", details.customDomains.first().hostname)

            assertTrue(client.putWorkerSecret(token, "acct123", "mux-edge", "API_KEY", "super-secret") is CloudflareApiResult.Success)
            assertTrue(client.deleteWorkerSecret(token, "acct123", "mux-edge", "API_KEY") is CloudflareApiResult.Success)
            assertTrue(client.updateWorkerPlainTextVar(token, "acct123", "mux-edge", "PROXY_IP", "1.1.1.1") is CloudflareApiResult.Success)

            val attached = (client.attachWorkerDomain(token, "acct123", "z-1", "vpn.example.com", "mux-edge") as CloudflareApiResult.Success).data
            assertEquals("dom-2", attached.id)
            assertTrue(client.deleteWorkerDomain(token, "acct123", "dom-2") is CloudflareApiResult.Success)

            val zones = (client.listZones(token, "acct123") as CloudflareApiResult.Success).data
            assertEquals(1, zones.size)
            val routes = (client.listZoneRoutes(token, "z-1") as CloudflareApiResult.Success).data
            assertEquals(1, routes.size)
            assertEquals("mux-edge", routes.first().script)

            val newRoute = (client.createZoneRoute(token, "z-1", "ws.example.com/*", "mux-edge") as CloudflareApiResult.Success).data
            assertEquals("r-2", newRoute.id)
            assertTrue(client.deleteZoneRoute(token, "z-1", "r-2") is CloudflareApiResult.Success)

            val tail = (client.createWorkerTail(token, "acct123", "mux-edge") as CloudflareApiResult.Success).data
            assertEquals("tail-88", tail.id)
            assertTrue(tail.available)

            val insecureDiag = client.fetchWorkerDiagnostics("http://example.com")
            assertTrue(insecureDiag is CloudflareApiResult.Failure)

            val diag = (client.fetchWorkerDiagnostics(server.url("/").toString().trimEnd('/')) as CloudflareApiResult.Success).data
            assertTrue(diag.contains("vless-trojan-ws"))
            assertFalse(diag.isBlank())
        } finally {
            server.shutdown()
        }
    }
}
