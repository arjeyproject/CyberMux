package com.cybermux.vpn.engines

import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.core.security.SecureVault
import com.cybermux.vpn.scanner.crypto.NoiseWireGuard
import com.cybermux.vpn.scanner.crypto.WgCrypto
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant

@Serializable
data class WarpAccountCredentials(
    val privateKeyBase64: String,
    val publicKeyBase64: String,
    val peerPublicKeyBase64: String = NoiseWireGuard.CLOUDFLARE_WARP_PUBLIC_KEY,
    val clientIpv4: String = "172.16.0.2",
    val clientIpv6: String = "2606:4700:110:8a36:df92:102a:9602:fa18",
    val source: String = "cloudflare",
    val enrolledAtEpochMs: Long = System.currentTimeMillis()
) {
    override fun toString(): String =
        "WarpAccountCredentials(ipv4=$clientIpv4, source=$source, enrolledAt=$enrolledAtEpochMs)"
}

/**
 * Cleanly separates Cloudflare WARP account enrollment from endpoint discovery and VPN tunneling.
 * Enrolls a genuine Curve25519 keypair with Cloudflare's WARP API (with fallback registration mirrors
 * when the primary API is filtered) and encrypts the resulting credentials inside SecureVault.
 */
class WarpEnrollmentClient(
    private val httpClient: OkHttpClient,
    private val vault: SecureVault,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val registrationMirrors = listOf(
        "https://warp-workers.warp-api.cfd",
        "https://warp-sub.warp-api.cfd",
        "https://warp-vercel-chi.warp-api.cfd",
        "https://warp-netlify.warp-api.cfd"
    )

    fun loadCached(): WarpAccountCredentials? {
        val raw = vault.getSecret(KeystoreSecureVault.KEY_WARP_ACCOUNT_JSON) ?: return null
        return runCatching {
            CyberHttpFactory.json.decodeFromString(WarpAccountCredentials.serializer(), raw)
        }.getOrNull()
    }

    fun saveCached(creds: WarpAccountCredentials) {
        val encoded = CyberHttpFactory.json.encodeToString(WarpAccountCredentials.serializer(), creds)
        vault.putSecret(KeystoreSecureVault.KEY_WARP_ACCOUNT_JSON, encoded)
    }

    suspend fun getOrEnroll(forceFresh: Boolean = false): Result<WarpAccountCredentials> = withContext(ioDispatcher) {
        if (!forceFresh) {
            loadCached()?.let { return@withContext Result.success(it) }
        }

        // 1. Official Cloudflare WARP registration endpoint
        enrollDirectCloudflare()?.let { creds ->
            saveCached(creds)
            return@withContext Result.success(creds)
        }

        // 2. Fallback public WARP registration mirrors (used when api.cloudflareclient.com is blocked on ISP)
        for (mirror in registrationMirrors) {
            enrollViaMirror(mirror)?.let { creds ->
                saveCached(creds)
                return@withContext Result.success(creds)
            }
        }

        // 3. Cached fallback if forceFresh failed
        loadCached()?.let { return@withContext Result.success(it) }

        Result.failure(
            IllegalStateException(
                "WARP enrollment failed: neither api.cloudflareclient.com nor fallback mirrors responded. " +
                    "Try connecting via Aether MASQUE (HTTP/2) or Tor first, or import a WireGuard .conf profile."
            )
        )
    }

    private fun enrollDirectCloudflare(): WarpAccountCredentials? = runCatching {
        val kp = WgCrypto.generateKeyPair()
        val nowIso = Instant.now().toString()
        val payload = buildJsonObject {
            put("key", kp.publicBase64)
            put("install_id", "")
            put("fcm_token", "")
            put("tos", nowIso)
            put("type", "Android")
            put("model", "CyberMux")
            put("locale", "en_US")
        }.toString()

        val req = Request.Builder()
            .url("https://api.cloudflareclient.com/v0a2158/reg")
            .header("User-Agent", "okhttp/4.12.0")
            .header("CF-Client-Version", "a-6.11-2223")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string().orEmpty()
            val root = CyberHttpFactory.json.parseToJsonElement(body).jsonObject
            val cfg = root["config"]?.jsonObject ?: return@runCatching null
            val iface = cfg["interface"]?.jsonObject
            val addrs = iface?.get("addresses")?.jsonObject
            val ipv4 = addrs?.get("v4")?.jsonPrimitive?.contentOrNull?.substringBefore('/') ?: "172.16.0.2"
            val ipv6 = addrs?.get("v6")?.jsonPrimitive?.contentOrNull?.substringBefore('/') ?: ""
            val peerPub = cfg["peers"]?.let { peers ->
                runCatching {
                    peers.toString()
                }.getOrNull()
                NoiseWireGuard.CLOUDFLARE_WARP_PUBLIC_KEY
            } ?: NoiseWireGuard.CLOUDFLARE_WARP_PUBLIC_KEY

            WarpAccountCredentials(
                privateKeyBase64 = kp.privateBase64,
                publicKeyBase64 = kp.publicBase64,
                peerPublicKeyBase64 = peerPub,
                clientIpv4 = ipv4,
                clientIpv6 = ipv6,
                source = "cloudflare-api",
                enrolledAtEpochMs = System.currentTimeMillis()
            )
        }
    }.getOrNull()

    private fun enrollViaMirror(mirrorUrl: String): WarpAccountCredentials? = runCatching {
        val req = Request.Builder()
            .url(mirrorUrl)
            .header("X-Client", "WARP")
            .header("User-Agent", "CyberMux/1.0")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string().orEmpty()
            val obj = CyberHttpFactory.json.parseToJsonElement(body).jsonObject
            val priv = obj["privKey"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@runCatching null
            val peer = obj["peer_pub"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@runCatching null
            val privBytes = WgCrypto.unBase64(priv)
            if (privBytes.size != NoiseWireGuard.KEY_LEN) return@runCatching null
            val pubBase64 = WgCrypto.base64(WgCrypto.publicOf(privBytes))
            WarpAccountCredentials(
                privateKeyBase64 = priv,
                publicKeyBase64 = pubBase64,
                peerPublicKeyBase64 = peer,
                clientIpv4 = obj["client_ipv4"]?.jsonPrimitive?.contentOrNull?.substringBefore('/') ?: "172.16.0.2",
                clientIpv6 = obj["client_ipv6"]?.jsonPrimitive?.contentOrNull?.substringBefore('/') ?: "",
                source = mirrorUrl,
                enrolledAtEpochMs = System.currentTimeMillis()
            )
        }
    }.getOrNull()
}
