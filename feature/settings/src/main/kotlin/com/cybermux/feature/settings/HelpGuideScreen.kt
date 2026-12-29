package com.cybermux.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AppLanguage

private data class HelpGuideTopic(
    val title: String,
    val bullets: List<String>
)

/**
 * Bilingual (English + Persian) Help Center & User Guide covering connection troubleshooting,
 * VPN engine selection, profile import/backup, Cloudflare Worker self-service setup, and FAQ.
 */
@Composable
fun HelpGuideScreen(
    onOpenYouTubeChannel: () -> Unit,
    onOpenTelegramChannel: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val isFa = strings.language == AppLanguage.PERSIAN

    val topics = listOf(
        HelpGuideTopic(
            title = strings.helpTroubleshootTitle,
            bullets = if (isFa) listOf(
                "برای ساده‌ترین شروع، حالت «اتصال هوشمند» (Smart Auto) را روی صفحه خانه انتخاب کنید تا MuxVpn به‌ترتیب وارپ، MASQUE H3 و MASQUE H2 (با تکه‌تکه‌سازی TLS) را تست و تأیید کند.",
                "اگر UDP روی اپراتور شما مسدود است، از بخش موتورها وارد هسته اتر (Aether Core) شوید، حالت MASQUE HTTP/2 را انتخاب کرده و گزینه «تکه‌تکه‌سازی TLS ClientHello» را فعال کنید.",
                "قبل از اتصال، یک‌بار در «اسکنر آی‌پی تمیز» اسکن IPv4 یا IPv6 را روی همان شبکه (وای‌فای یا داده همراه) اجرا کنید تا آی‌پی‌های سازگار با اپراتور شما پیدا شوند.",
                "برای جلوگیری از قطع شدن تونل در پس‌زمینه، در تنظیمات اندروید بهینه‌سازی باتری (Battery Optimization) را برای MuxVpn روی Unrestricted بگذارید."
            ) else listOf(
                "For one-tap setup, keep 'Smart Auto' selected on Home — MuxVpn tries Clean WARP UDP, then Aether MASQUE HTTP/3, then MASQUE HTTP/2 + TLS Fragmentation, verifying real traffic before showing Connected.",
                "If your ISP blocks UDP or QUIC, open Aether Core, choose MASQUE HTTP/2 (TCP/443), and enable 'TLS ClientHello Fragmentation'.",
                "Run the Clean IP Scanner separately on Wi-Fi and Mobile Data; an endpoint that works on Wi-Fi may be throttled on cellular.",
                "Disable Android battery restrictions for MuxVpn (Settings → Apps → MuxVpn → Battery → Unrestricted) so the VPN service stays alive in the background."
            )
        ),
        HelpGuideTopic(
            title = strings.helpEnginesTitle,
            bullets = if (isFa) listOf(
                "اتصال هوشمند (Smart Auto): بهترین موتور قابل‌دسترس را با تست واقعی عبور ترافیک انتخاب می‌کند.",
                "وارپ / وایرگارد (WARP / WG): تونل مستقیم بومی (Native sing-box WireGuard) و WARP Pro (AmneziaWG) با کلیدهای اختصاصی تولیدشده روی دستگاه و پشتیبانی از آی‌پی تمیز IPv4/IPv6.",
                "هسته اتر (Aether Core v2.5.0): تونل کلادفلر وارپ از طریق MASQUE HTTP/3، HTTP/2 (مناسب شبکه‌های محدود)، Gool NAT64 و MiM.",
                "سینگ‌باکس (sing-box v1.14.11): موتور حرفه‌ای برای VLESS Reality، VMess، Trojan، Shadowsocks، Hysteria2، TUIC، WireGuard و OpenVPN (.ovpn) همراه با لینک اشتراک (Subscription URL).",
                "سایفون (Psiphon Tunnel Core 2.0.44): هسته رسمی سایفون با انتخاب کشور، استراتژی CDN Fronting و وارد کردن فایل psiphon_config.json.",
                "شبکه تور (Tor 0.4.9.5): ناشناس‌سازی ۳ گره‌ای با مسیریابی بدون نشت DNS، پروکسی بالادستی اختیاری و نمایش مجزای کشور درخواستی در برابر کشور واقعی خروجی."
            ) else listOf(
                "Smart Auto: Automatically cascades through verified engines (WARP Clean IP → Aether MASQUE H3 → MASQUE H2 + Fragmentation → Saved sing-box profile).",
                "WARP / WireGuard: Native sing-box WireGuard + WARP Pro AmneziaWG with locally enrolled keys, IPv4/IPv6 failover, and custom WireGuard .conf support.",
                "Aether Core v2.5.0: Tunnels Cloudflare WARP over MASQUE HTTP/3 (QUIC), HTTP/2 (TCP/443 + TLS fragmentation), Gool NAT64, or MiM.",
                "sing-box v1.14.11: Universal proxy engine for VLESS Reality, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard, OpenVPN (.ovpn), and HTTPS subscription URLs.",
                "Psiphon Tunnel Core 2.0.44: Embedded official Psiphon engine with CDN fronting/transport strategy selection, country selector, and psiphon_config.json import.",
                "Tor 0.4.9.5: Official Guardian Project Tor binary with DNS leak protection, optional upstream proxy (with direct fallback), and verified exit IP/country display."
            )
        ),
        HelpGuideTopic(
            title = strings.helpProfilesTitle,
            bullets = if (isFa) listOf(
                "به بخش «پروفایل‌ها» (Profiles) بروید و از دکمه‌های کلیپ‌بورد، فایل (.json / .conf / .ovpn)، لینک اشتراک HTTPS، تصویر QR یا چسباندن چندلینکی استفاده کنید.",
                "MuxVpn قبل از ذخیره، ساختار JSON/URI را برای sing-box v1.14.11 بررسی کرده، پروفایل‌های تکراری را هشدار می‌دهد و پیش‌نمایش بدون رمز نمایش می‌دهد.",
                "از دکمه «سریع‌ترین پروفایل» برای تست هم‌زمان پروفایل‌ها و انتخاب کم‌تأخیرترین سرور استفاده کنید."
            ) else listOf(
                "Open Profiles and use Clipboard, Import File (.json / .conf / .ovpn / .txt), Subscription URL (HTTPS), QR Image (no camera permission needed), or multi-link Paste.",
                "MuxVpn validates sing-box v1.14.11 schemas, WireGuard INI, and OpenVPN syntax, detects duplicates, and shows a secret-free preview before saving.",
                "Use Auto Fastest to probe saved profiles concurrently and select the lowest-latency reachable server, or Backup/Restore all profiles as JSON."
            )
        ),
        HelpGuideTopic(
            title = strings.helpCloudflareTitle,
            bullets = if (isFa) listOf(
                "از نوار بالا وارد «ورکر» (Worker) شوید و دکمه «دریافت توکن کلادفلر» را بزنید.",
                "در سایت کلادفلر، توکن محدود (Scoped API Token) با قالب Edit Cloudflare Workers بسازید. هرگز Global API Key وارد نکنید.",
                "پس از چسباندن و تأیید توکن، قالب BPB-inspired را انتخاب و «ساخت ورکر من» را بزنید تا ورکر (VLESS + Trojan + DoH) منتشر و سلامت آن بررسی شود.",
                "یادآوری شفاف: ورکر کلادفلر از تونل TCP روی WebSocket و DoH پشتیبانی می‌کند و جایگزین تونل کامل UDP VPN نیست."
            ) else listOf(
                "Open Worker from the top navigation bar and tap 'GET CLOUDFLARE TOKEN'.",
                "Create a Scoped API Token using the 'Edit Cloudflare Workers' template (Account Settings:Read + Workers Scripts:Edit). Never enter a Global API Key.",
                "Return to MuxVpn, paste your token → Verify & Connect, then tap 'CREATE MY WORKER' to deploy VLESS/Trojan-WS + DoH and auto-verify /health.",
                "Transparency note: Cloudflare Workers tunnel TCP over WebSocket + DoH (with a 100k free daily request quota) — not unrestricted raw UDP tunnels."
            )
        ),
        HelpGuideTopic(
            title = strings.helpFaqTitle,
            bullets = if (isFa) listOf(
                "آیا آی‌پی که فقط پینگ می‌دهد لزوماً «آی‌پی تمیز» است؟ خیر — MuxVpn هر آی‌پی را با هندشیک واقعی WireGuard Noise و TLS SNI می‌سنجد و اعتبار آی‌پی را جدا گزارش می‌کند.",
                "تفاوت حالت VPN و حالت Proxy-only چیست؟ حالت VPN ترافیک کل دستگاه را از طریق Android VpnService هدایت می‌کند؛ حالت Proxy-only فقط یک SOCKS5 محلی می‌سازد و کل دستگاه را محافظت نمی‌کند.",
                "توکن‌ها و کلیدهای من کجا ذخیره می‌شوند؟ به‌صورت رمزنگاری‌شده در Android Keystore روی خود دستگاه و هرگز از گوشی خارج نمی‌شوند."
            ) else listOf(
                "Does ping alone mean an IP is clean? No — MuxVpn tests genuine WireGuard Noise handshakes or TLS SNI reachability, measures packet loss, and reports IP reputation separately.",
                "What is the difference between VPN Mode and Proxy-only Mode? VPN Mode routes device traffic through Android VpnService; Proxy-only Mode exposes a local SOCKS5 proxy only for apps you explicitly point to it.",
                "Where are my tokens and keys stored? Encrypted locally in Android Keystore on your device — never logged, never uploaded, and redacted in diagnostics."
            )
        )
    )

    var expandedIndex by rememberSaveable { mutableIntStateOf(0) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.helpTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        strings.helpSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        itemsIndexed(topics, key = { idx, _ -> idx }) { idx, topic ->
            val expanded = expandedIndex == idx
            GlassCard(accentBorder = if (expanded) cyber.accentPrimary.copy(alpha = 0.5f) else cyber.cardBorder) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedIndex = if (expanded) -1 else idx }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = topic.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (expanded) cyber.accentPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (expanded) "▲" else "▼",
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.accentPrimary
                    )
                }
                AnimatedVisibility(visible = expanded) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        HorizontalDivider(color = cyber.cardBorder)
                        topic.bullets.forEach { bullet ->
                            Text(
                                text = "• $bullet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Official Support Links (only official @CyberMux YouTube and @Cyber_Mux Telegram)
        item(key = "support_links") {
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.35f)) {
                Text(
                    text = strings.aboutCommunityTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenYouTubeChannel,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cyber.youtubeAccent,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(CyberIcons.YouTubePlay, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("@CyberMux")
                    }
                    OutlinedButton(
                        onClick = onOpenTelegramChannel,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.TelegramPlane, contentDescription = null, modifier = Modifier.size(17.dp), tint = cyber.telegramAccent)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("@Cyber_Mux")
                    }
                }
            }
        }
    }
}
