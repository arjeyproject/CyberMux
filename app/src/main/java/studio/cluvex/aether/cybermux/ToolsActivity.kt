package studio.cluvex.aether.cybermux

import android.Manifest
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class ToolsActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(LocaleHelper.wrap(base))
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ChainState.load(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF22D3EE))) { Surface { Root() } } }
    }
}

/** Inline bilingual text: English by default, Persian when the CyberMux language is "fa". */
@Composable fun cmxT(en: String, fa: String): String = if (LocaleHelper.get(LocalContext.current) == "fa") fa else en

fun copyText(c: Context, s: String) {
    (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("cybermux", s))
    Toast.makeText(c, "✓", Toast.LENGTH_SHORT).show()
}

@Composable private fun Root() {
    var s by remember { mutableStateOf("menu") }
    BackHandler(s != "menu") { s = "menu" }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
        when (s) {
            "menu" -> Menu { s = it }
            "chain" -> ChainScreen()
            "diag" -> DiagScreen()
            "leak" -> LeakScreen()
            "radar" -> RadarScreen()
            "clean" -> CleanScreen()
            "panic" -> PanicScreen()
        }
    }
}

@Composable private fun Menu(go: (String) -> Unit) {
    val entries = listOf(
        Triple("chain", cmxT("Proxy chain by country", "زنجیره‌ی پروکسی بر اساس کشور"), cmxT("Tor → free proxies, pinned exit IP, local SOCKS5 relay", "Tor ← پروکسی رایگان، آی‌پی ثابت، رله‌ی SOCKS5 محلی")),
        Triple("diag", cmxT("Censorship diagnostics", "عیب‌یابی فیلترینگ"), cmxT("Finds DNS, TCP and SNI blocking and suggests settings", "مسدودسازی DNS، TCP و SNI را پیدا می‌کند و تنظیمات پیشنهاد می‌دهد")),
        Triple("leak", cmxT("Exit IP and leak check", "بررسی IP خروجی و نشت"), cmxT("Direct vs chain IP, country, IPv6 leak", "آی‌پی مستقیم و زنجیره، کشور، نشت IPv6")),
        Triple("radar", cmxT("Config radar", "رادار کانفیگ"), cmxT("Test VLESS/VMess/Trojan/SS links or a subscription, rank by latency", "تست لینک‌ها یا اشتراک و رتبه‌بندی بر اساس تأخیر")),
        Triple("clean", cmxT("Clean IP scanner", "اسکنر آی‌پی تمیز"), cmxT("Finds reachable Cloudflare IPs for CDN-fronted configs", "آی‌پی‌های در دسترس کلودفلر برای کانفیگ‌های CDN")),
        Triple("panic", cmxT("Panic wipe", "پاک‌سازی اضطراری"), cmxT("Erases all app data and closes the app", "همه‌ی داده‌های اپ را پاک می‌کند"))
    )
    Text(cmxT("CyberMux tools", "ابزارهای CyberMux"), style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(8.dp))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(entries) { (k, title, desc) ->
            Card(Modifier.fillMaxWidth().clickable { go(k) }) {
                Column(Modifier.padding(14.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(desc, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

private val COUNTRIES = listOf("US" to "United States", "DE" to "Germany", "NL" to "Netherlands", "GB" to "United Kingdom", "FR" to "France",
    "CA" to "Canada", "JP" to "Japan", "SG" to "Singapore", "TR" to "Türkiye", "AE" to "UAE", "FI" to "Finland", "SE" to "Sweden",
    "CH" to "Switzerland", "PL" to "Poland", "RO" to "Romania", "UA" to "Ukraine", "IN" to "India", "BR" to "Brazil", "HK" to "Hong Kong",
    "KR" to "South Korea", "AU" to "Australia", "ES" to "Spain", "IT" to "Italy")

private fun loadCountry(cc: String): List<Hop> {
    val txt = Net.get("https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/countries/$cc/data.txt", 10000) ?: return emptyList()
    val re = Regex("^(socks5|http)://(\\d{1,3}(?:\\.\\d{1,3}){3}):(\\d{2,5})$")
    return txt.lines().mapNotNull { l -> re.find(l.trim())?.let { Hop(it.groupValues[2], it.groupValues[3].toInt(), it.groupValues[1]) } }
        .distinct().shuffled().take(200)
}

private suspend fun probe(list: List<Hop>): List<Hop> = coroutineScope {
    val sem = Semaphore(40)
    list.map { h -> async(Dispatchers.IO) { sem.withPermit { Net.tcp(h.host, h.port).let { ms -> if (ms >= 0) h to ms else null } } } }
        .awaitAll().filterNotNull().sortedBy { it.second }.map { it.first }
}

@Composable private fun ChainScreen() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val st = ChainState
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(cmxT("Proxy chain", "زنجیره‌ی پروکسی"), style = MaterialTheme.typography.headlineSmall) }
        item { Text(cmxT("Path: your app → relay 127.0.0.1:${ChainState.LOCAL_PORT} → [Aether/Tor SOCKS] → proxy 1 → proxy 2 → internet. Start Aether in Tor mode with Proxy mode on so its SOCKS5 listens on 127.0.0.1:1819, then point a SOCKS5-capable app (Firefox, Telegram…) at the relay.",
            "مسیر: اپ تو ← رله ۱۲۷٫۰٫۰٫۱:${ChainState.LOCAL_PORT} ← [SOCKS ایتر/Tor] ← پروکسی ۱ ← پروکسی ۲ ← اینترنت. Aether را در حالت Tor با Proxy mode روشن کن تا SOCKS5 روی ۱۲۷٫۰٫۰٫۱:۱۸۱۹ باز شود و اپ SOCKS5 دار (مثل Firefox یا Telegram) را به رله وصل کن."), style = MaterialTheme.typography.bodySmall) }
        item { Text(cmxT("Country", "کشور")) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(COUNTRIES) { (cc, name) ->
                    val sel = st.country == cc
                    if (sel) Button(onClick = {}) { Text(cc) } else OutlinedButton(onClick = { st.country = cc; st.save() }) { Text(cc) }
                }
            }
        }
        item { Text(COUNTRIES.first { it.first == st.country }.second, style = MaterialTheme.typography.labelMedium) }
        item {
            Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                busy = true; st.pool = emptyList(); status = t0x(ctx, "Downloading…", "در حال دانلود…")
                scope.launch {
                    val raw = withContext(Dispatchers.IO) { loadCountry(st.country) }
                    status = t0x(ctx, "Testing ${raw.size} proxies…", "تست ${raw.size} پروکسی…")
                    st.pool = probe(raw)
                    status = t0x(ctx, "${st.pool.size} of ${raw.size} answered. Tap one to verify and pin it.", "${st.pool.size} از ${raw.size} پاسخ دادند. روی یکی بزن تا تأیید و ثابت شود.")
                    busy = false
                }
            }) { Text(cmxT("Load proxies for this country", "بارگیری پروکسی‌های این کشور")) }
        }
        if (status.isNotEmpty()) item { Text(status) }
        item { HorizontalDivider() }
        item { Text(cmxT("Your chain (max 2 proxies)", "زنجیره‌ی تو (حداکثر ۲ پروکسی)"), style = MaterialTheme.typography.titleMedium) }
        item { Text((if (st.useEntry) "Aether/Tor → " else "") + (st.chain.joinToString(" → ") { "${it.proto}://${it.host}:${it.port}" }.ifEmpty { "—" })) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(cmxT("Start from Aether/Tor SOCKS (127.0.0.1:${st.entryPort})", "شروع از SOCKS ایتر/Tor (۱۲۷٫۰٫۰٫۱:${st.entryPort})"), Modifier.weight(1f))
                Switch(st.useEntry, { st.useEntry = it; st.save() })
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(cmxT("Fixed IP: keep the pinned proxy, switch to the next one in this country only if it dies", "آی‌پی ثابت: پروکسی ثابت می‌ماند و فقط اگر مرد به بعدی همان کشور می‌رود"), Modifier.weight(1f))
                Switch(st.autoSwitch, { st.autoSwitch = it; st.save() })
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { if (st.chain.isNotEmpty()) st.chain.removeAt(st.chain.size - 1); st.save() }) { Text(cmxT("Remove last", "حذف آخرین")) }
                if (!st.running) Button(onClick = { ctx.startForegroundService(Intent(ctx, RelayService::class.java)) }) { Text(cmxT("Start relay", "روشن کردن رله")) }
                else Button(onClick = { ctx.startService(Intent(ctx, RelayService::class.java).setAction("stop")) }) { Text(cmxT("Stop relay", "خاموش کردن رله")) }
            }
        }
        item {
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                status = t0x(ctx, "Checking exit IP…", "بررسی IP خروجی…")
                scope.launch {
                    val ip = withContext(Dispatchers.IO) { Net.getVia(st.hops(), "api.ipify.org") }
                    val cc = withContext(Dispatchers.IO) { Net.getVia(st.hops(), "ipinfo.io", "/country") }
                    status = if (ip == null) t0x(ctx, "Chain failed. Is Aether running and is a proxy alive?", "زنجیره کار نکرد. آیا Aether روشن است و پروکسی زنده است؟") else "IP $ip · $cc"
                }
            }) { Text(cmxT("Check exit IP through chain", "بررسی IP خروجی از زنجیره")) }
        }
        item { HorizontalDivider() }
        items(st.pool) { h ->
            Row(Modifier.fillMaxWidth().clickable {
                if (st.chain.size >= 2) { Toast.makeText(ctx, t0x(ctx, "Chain is full", "زنجیره پر است"), Toast.LENGTH_SHORT).show(); return@clickable }
                scope.launch {
                    status = t0x(ctx, "Verifying ${h.host}…", "تأیید ${h.host}…")
                    val ip = withContext(Dispatchers.IO) { Net.getVia(listOf(h), "api.ipify.org") }
                    if (ip != null) { st.chain.add(h); st.save(); status = t0x(ctx, "Pinned ${h.host} (exit $ip)", "ثابت شد ${h.host} (خروجی $ip)") }
                    else status = t0x(ctx, "${h.host} answers TCP but does not relay. Try another.", "${h.host} پاسخ TCP می‌دهد ولی رله نمی‌کند. دیگری را امتحان کن.")
                }
            }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("${h.proto}://${h.host}:${h.port}") }
        }
        item { Text(cmxT("Free proxies can read unencrypted traffic and often die within minutes. Never sign in to accounts through them.", "پروکسی رایگان می‌تواند ترافیک بدون رمزنگاری را ببیند و اغلب در چند دقیقه می‌میرد. با آن‌ها وارد حساب‌ها نشو."), style = MaterialTheme.typography.bodySmall) }
    }
}

fun t0x(c: Context, en: String, fa: String) = if (LocaleHelper.get(c) == "fa") fa else en

@Composable private fun PanicScreen() {
    val ctx = LocalContext.current; var ask by remember { mutableStateOf(false) }
    Text(cmxT("Panic wipe", "پاک‌سازی اضطراری"), style = MaterialTheme.typography.headlineSmall)
    Text(cmxT("Deletes every setting, saved config and log of this app (including Aether's) and closes it. This cannot be undone.", "همه‌ی تنظیمات، کانفیگ‌ها و لاگ‌های اپ (از جمله Aether) را پاک می‌کند و اپ را می‌بندد. قابل بازگشت نیست."))
    Spacer(Modifier.height(12.dp))
    Button(onClick = { ask = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF2B3D))) { Text(cmxT("Wipe everything", "پاک کردن همه چیز")) }
    if (ask) AlertDialog(onDismissRequest = { ask = false },
        title = { Text(cmxT("Erase all data?", "همه‌ی داده‌ها پاک شود؟")) }, text = { Text(cmxT("Configs and settings will be lost.", "کانفیگ‌ها و تنظیمات از بین می‌روند.")) },
        confirmButton = { TextButton(onClick = {
            ctx.startService(Intent(ctx, RelayService::class.java).setAction("stop"))
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).clearApplicationUserData()
        }) { Text(cmxT("Erase", "پاک کن")) } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text(cmxT("Cancel", "انصراف")) } })
}
