package studio.cluvex.aether.cybermux

import android.util.Base64
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

private fun sniProbe(ip: String, sni: String): String = try {
    val s = Socket(); s.connect(InetSocketAddress(ip, 443), 4000); s.soTimeout = 4000
    val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(s, sni, 443, true) as SSLSocket
    ssl.startHandshake(); ssl.close(); "ok"
} catch (e: SocketTimeoutException) { "timeout" } catch (e: SocketException) { "reset" } catch (e: SSLException) { "reply" } catch (e: Exception) { "error" }

/** 1) Censorship diagnostics: DNS poisoning, TCP blocking, SNI filtering, then a recommendation. */
@Composable fun DiagScreen() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf(listOf<String>()) }; var busy by remember { mutableStateOf(false) }
    Text(cmxT("Censorship diagnostics", "عیب‌یابی فیلترینگ"), style = MaterialTheme.typography.headlineSmall)
    Text(cmxT("Run with the VPN off to measure your real network.", "برای سنجش شبکه‌ی واقعی، VPN را خاموش کن."), style = MaterialTheme.typography.bodySmall)
    Button(enabled = !busy, onClick = {
        busy = true; lines = emptyList()
        scope.launch(Dispatchers.IO) {
            val out = mutableListOf<String>(); var dns = false; var tcp = false; var sni = false
            for (h in listOf("youtube.com", "gemini.google.com", "telegram.org")) {
                val sys = Net.system(h); val doh = Net.doh(h)
                val bad = doh.isNotEmpty() && (sys.isEmpty() || sys.any { Net.isBogon(it) })
                if (bad) dns = true
                out += "DNS $h: " + if (bad) t0x(ctx, "poisoned or blocked ($sys)", "مسموم یا مسدود ($sys)") else t0x(ctx, "ok", "سالم")
                val ip = doh.firstOrNull()
                if (ip != null) { val ms = Net.tcp(ip, 443); if (ms < 0) tcp = true; out += "TCP $h:443: " + if (ms < 0) t0x(ctx, "blocked", "مسدود") else "$ms ms" }
            }
            val cf = Net.doh("cloudflare.com").firstOrNull()
            if (cf != null) {
                val neutral = sniProbe(cf, "cloudflare.com"); val blocked = sniProbe(cf, "www.youtube.com")
                if (neutral in listOf("ok", "reply") && blocked in listOf("timeout", "reset")) sni = true
                out += "SNI neutral=$neutral, youtube=$blocked"
            }
            out += ""
            out += when {
                tcp -> t0x(ctx, "IP/TCP blocking: use Aether → Psiphon, or Tor with bridges.", "مسدودسازی IP/TCP: از Aether → Psiphon یا Tor با bridge استفاده کن.")
                sni -> t0x(ctx, "SNI filtering likely: enable TLS fragmentation and Noize (GFW), try MASQUE over HTTP/2.", "فیلتر SNI محتمل است: TLS fragment و Noize (GFW) را روشن کن و MASQUE over HTTP/2 را امتحان کن.")
                dns -> t0x(ctx, "DNS poisoning: any tunnel mode fixes it; keep IPv6 leak protection on.", "مسمومیت DNS: هر حالت تونل آن را حل می‌کند؛ محافظ نشت IPv6 را روشن نگه دار.")
                else -> t0x(ctx, "No blocking detected on these tests. Plain Aether mode should work.", "در این تست‌ها مسدودسازی دیده نشد. حالت ساده‌ی Aether باید کار کند.")
            }
            withContext(Dispatchers.Main) { lines = out; busy = false }
        }
    }) { Text(cmxT("Run diagnostics", "اجرای تست")) }
    LazyColumn { items(lines) { Text(it, Modifier.padding(vertical = 3.dp)) } }
}

/** 2) Exit IP and leak check. */
@Composable fun LeakScreen() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf(listOf<String>()) }
    Text(cmxT("Exit IP and leak check", "بررسی IP خروجی و نشت"), style = MaterialTheme.typography.headlineSmall)
    Button(onClick = {
        lines = listOf("…")
        scope.launch(Dispatchers.IO) {
            val out = mutableListOf<String>()
            val v4 = Net.get("https://api.ipify.org")?.trim(); val cc = Net.get("https://ipinfo.io/country")?.trim()
            val v6 = Net.get("https://api64.ipify.org", 4000)?.trim()
            out += t0x(ctx, "This device exits as: ", "این دستگاه با این آی‌پی خارج می‌شود: ") + "${v4 ?: "?"} (${cc ?: "?"})"
            if (v6 != null && v6.contains(":")) out += "IPv6: $v6 — " + t0x(ctx, "reachable over IPv6; with a tunnel on this is a possible leak. Enable IPv6 leak protection.", "از طریق IPv6 قابل دسترس است؛ با تونل روشن ممکن است نشت باشد. محافظ نشت IPv6 را روشن کن.")
            else out += "IPv6: " + t0x(ctx, "not exposed", "در معرض نیست")
            if (ChainState.chain.isNotEmpty() && ChainState.running) {
                val ip = Net.getVia(ChainState.hops(), "api.ipify.org"); val c2 = Net.getVia(ChainState.hops(), "ipinfo.io", "/country")
                out += t0x(ctx, "Through your chain: ", "از طریق زنجیره‌ات: ") + "${ip ?: t0x(ctx, "failed", "ناموفق")} (${c2 ?: "?"})"
            }
            withContext(Dispatchers.Main) { lines = out }
        }
    }) { Text(cmxT("Check now", "همین حالا بررسی کن")) }
    lines.forEach { Text(it, Modifier.padding(vertical = 3.dp)) }
}

private data class Cfg(val name: String, val host: String, val port: Int, val link: String, val ms: Int = -1)

private fun parseLinks(text: String): List<Cfg> = text.lines().map { it.trim() }.mapNotNull { l ->
    try {
        val name = URLDecoder.decode(l.substringAfter("#", ""), "UTF-8")
        when {
            l.startsWith("vmess://") -> {
                val j = String(Base64.decode(l.removePrefix("vmess://"), Base64.DEFAULT))
                val h = Regex("\"add\"\\s*:\\s*\"([^\"]+)\"").find(j)?.groupValues?.get(1)
                val p = Regex("\"port\"\\s*:\\s*\"?(\\d+)").find(j)?.groupValues?.get(1)?.toInt()
                val n = Regex("\"ps\"\\s*:\\s*\"([^\"]*)\"").find(j)?.groupValues?.get(1) ?: "vmess"
                if (h != null && p != null) Cfg(n, h, p, l) else null
            }
            l.startsWith("vless://") || l.startsWith("trojan://") || l.startsWith("ss://") -> {
                var body = l
                if (l.startsWith("ss://") && !l.substringBefore("#").contains("@"))
                    body = "ss://" + String(Base64.decode(l.removePrefix("ss://").substringBefore("#"), Base64.DEFAULT))
                val m = Regex("@\\[?([^\\]/:?#]+)\\]?:(\\d+)").find(body)
                if (m != null) Cfg(name.ifEmpty { l.substringBefore("://") }, m.groupValues[1], m.groupValues[2].toInt(), l) else null
            }
            else -> null
        }
    } catch (e: Exception) { null }
}

/** 3) Config radar: parse a subscription or pasted links, TCP-test, rank. */
@Composable fun RadarScreen() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }; var res by remember { mutableStateOf(listOf<Cfg>()) }; var msg by remember { mutableStateOf("") }
    Text(cmxT("Config radar", "رادار کانفیگ"), style = MaterialTheme.typography.headlineSmall)
    OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth().height(110.dp),
        label = { Text(cmxT("Subscription URL or links (vless/vmess/trojan/ss)", "آدرس اشتراک یا لینک‌ها")) })
    Button(onClick = {
        msg = "…"; res = emptyList()
        scope.launch {
            var txt = input.trim()
            if (txt.startsWith("http")) {
                val raw = withContext(Dispatchers.IO) { Net.get(txt, 12000) }.orEmpty()
                txt = if (raw.contains("://")) raw else try { String(Base64.decode(raw.trim(), Base64.DEFAULT)) } catch (e: Exception) { raw }
            }
            val list = parseLinks(txt)
            val sem = Semaphore(30)
            res = withContext(Dispatchers.IO) {
                coroutineScope { list.map { c -> async { sem.withPermit { c.copy(ms = Net.tcp(c.host, c.port, 3000)) } } }.awaitAll() }
            }.filter { it.ms >= 0 }.sortedBy { it.ms }
            msg = t0x(ctx, "${res.size} of ${list.size} reachable (TCP only; use Aether's Test delay for a full check)", "${res.size} از ${list.size} در دسترس (فقط TCP؛ برای تست کامل از Test delay خود Aether استفاده کن)")
        }
    }) { Text(cmxT("Test", "تست")) }
    Text(msg, style = MaterialTheme.typography.bodySmall)
    if (res.isNotEmpty()) OutlinedButton(onClick = { copyText(ctx, res.take(10).joinToString("\n") { it.link }) }) { Text(cmxT("Copy best 10", "کپی ۱۰ تای برتر")) }
    LazyColumn { items(res) { c ->
        Row(Modifier.fillMaxWidth().clickable { copyText(ctx, c.link) }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${c.name} · ${c.host}:${c.port}", Modifier.weight(1f), maxLines = 1); Text("${c.ms} ms")
        }
    } }
}

/** 4) Clean IP scanner: samples Cloudflare ranges, TCP+TLS handshake, ranks by latency. */
@Composable fun CleanScreen() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var res by remember { mutableStateOf(listOf<Pair<String, Int>>()) }; var busy by remember { mutableStateOf(false) }; var msg by remember { mutableStateOf("") }
    Text(cmxT("Clean IP scanner", "اسکنر آی‌پی تمیز"), style = MaterialTheme.typography.headlineSmall)
    Text(cmxT("Samples Cloudflare ranges on port 443. Use the best IPs as the address of CDN-fronted configs. Run with the VPN off.", "بازه‌های کلودفلر را روی پورت ۴۴۳ نمونه‌برداری می‌کند. بهترین آی‌پی‌ها را به‌عنوان آدرس کانفیگ‌های CDN استفاده کن. VPN را خاموش کن."), style = MaterialTheme.typography.bodySmall)
    Button(enabled = !busy, onClick = {
        busy = true; res = emptyList(); msg = "…"
        scope.launch {
            val ranges = listOf("104.16.0.0/13", "172.64.0.0/13", "162.158.0.0/15", "188.114.96.0/20", "141.101.64.0/18", "108.162.192.0/18")
            val ips = List(150) {
                val (b, m) = ranges.random().split("/"); val p = b.split(".").map { x -> x.toLong() }
                val base = (p[0] shl 24) or (p[1] shl 16) or (p[2] shl 8) or p[3]
                val v = base + (0 until (1L shl (32 - m.toInt()))).random()
                "${(v shr 24) and 255}.${(v shr 16) and 255}.${(v shr 8) and 255}.${v and 255}"
            }
            val sem = Semaphore(30)
            res = withContext(Dispatchers.IO) {
                coroutineScope { ips.map { ip -> async { sem.withPermit {
                    val t = System.nanoTime()
                    if (sniProbe(ip, "cloudflare.com") in listOf("ok", "reply")) ip to ((System.nanoTime() - t) / 1_000_000).toInt() else null
                } } }.awaitAll() }
            }.filterNotNull().sortedBy { it.second }
            msg = t0x(ctx, "${res.size} of ${ips.size} answered the TLS handshake", "${res.size} از ${ips.size} به هندشیک TLS پاسخ دادند"); busy = false
        }
    }) { Text(cmxT("Scan", "اسکن")) }
    Text(msg, style = MaterialTheme.typography.bodySmall)
    if (res.isNotEmpty()) OutlinedButton(onClick = { copyText(ctx, res.take(10).joinToString("\n") { it.first }) }) { Text(cmxT("Copy best 10", "کپی ۱۰ تای برتر")) }
    LazyColumn { items(res) { (ip, ms) ->
        Row(Modifier.fillMaxWidth().clickable { copyText(ctx, ip) }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(ip); Text("$ms ms") }
    } }
}
