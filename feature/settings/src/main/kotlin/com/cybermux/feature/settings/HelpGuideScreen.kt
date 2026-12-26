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
                "برای ساده‌ترین شروع، حالت «اتصال هوشمند» (Smart Auto) را روی صفحه خانه انتخاب کنید تا سایبرماکس به‌ترتیب وارپ، MASQUE H3 و MASQUE H2 (با تکه‌تکه‌سازی TLS) را تست و تأیید کند.",
                "اگر UDP روی اپراتور شما مسدود است، از منو به هسته اتر (Aether Core) بروید، حالت MASQUE HTTP/2 را انتخاب کرده و گزینه «تکه‌تکه‌سازی TLS ClientHello» را فعال کنید.",
                "قبل از اتصال، یک‌بار در «اسکنر آی‌پی تمیز» اسکن را روی همان شبکه (وای‌فای یا داده همراه) اجرا کنید تا آی‌پی‌های سازگار با اپراتور شما پیدا شوند.",
                "برای جلوگیری از قطع شدن تونل در پس‌زمینه، در تنظیمات اندروید بهینه‌سازی باتری (Battery Optimization) را برای CyberMux روی Unrestricted بگذارید."
            ) else listOf(
                "For one-tap setup, keep 'Smart Auto' selected on Home — CyberMux tries Clean WARP UDP, then Aether MASQUE HTTP/3, then MASQUE HTTP/2 + TLS Fragmentation, verifying real traffic before showing Connected.",
                "If your ISP blocks UDP or QUIC, open Aether Core from the menu, choose MASQUE HTTP/2 (TCP/443), and enable 'TLS ClientHello Fragmentation'.",
                "Run the Clean IP Scanner separately on Wi-Fi and Mobile Data; an endpoint that works on Wi-Fi may be throttled on cellular.",
                "Disable Android battery restrictions for CyberMux (Settings → Apps → CyberMux → Battery → Unrestricted) so the VPN service stays alive in the background."
            )
        ),
        HelpGuideTopic(
            title = strings.helpEnginesTitle,
            bullets = if (isFa) listOf(
                "اتصال هوشمند (Smart Auto): بهترین موتور قابل‌دسترس را با تست واقعی عبور ترافیک انتخاب می‌کند.",
                "وارپ / وایرگارد (WARP / WG): تونل مستقیم Noise_IKpsk2 با کلیدهای اختصاصی تولیدشده روی دستگاه شما و پشتیبانی از آی‌پی تمیز.",
                "هسته اتر (Aether Core v2.5.0): تونل کلادفلر وارپ از طریق MASQUE HTTP/3، HTTP/2 (مناسب شبکه‌های محدود)، Gool NAT64 و MiM.",
                "سینگ‌باکس (sing-box v1.14.11): موتور حرفه‌ای برای کانفیگ‌های VLESS Reality، VMess، Trojan، Shadowsocks، Hysteria2 و TUIC با مسیریابی DNS بدون نشت.",
                "شبکه تور (Tor 0.4.9.5): ناشناس‌سازی ۳ گره‌ای با مسیریابی MapDNS (سرعت کمتر، آی‌پی خروجی متغیر، مناسب حریم خصوصی)."
            ) else listOf(
                "Smart Auto: Automatically cascades through verified engines (WARP Clean IP → Aether MASQUE H3 → MASQUE H2 + Fragmentation → Saved sing-box profile).",
                "WARP / WireGuard: Direct Noise_IKpsk2 UDP data plane using keys enrolled locally on your device, plus custom WireGuard .conf support.",
                "Aether Core v2.5.0: Tunnels Cloudflare WARP over MASQUE HTTP/3 (QUIC), HTTP/2 (TCP/443 + TLS fragmentation), Gool NAT64, or MiM.",
                "sing-box v1.14.11: Full proxy engine for VLESS Reality, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, and custom JSON with DoH DNS routed strictly through the proxy.",
                "Tor 0.4.9.5: Official Guardian Project Tor binary with MapDNS zero-leak routing for privacy. Slower than WARP, rotating exit IPs, TCP-only."
            )
        ),
        HelpGuideTopic(
            title = strings.helpProfilesTitle,
            bullets = if (isFa) listOf(
                "به تب «پروفایل‌ها» (Profiles) بروید و از دکمه‌های کلیپ‌بورد، فایل (.json یا .conf)، تصویر QR (بدون نیاز به مجوز دوربین) یا چسباندن متن استفاده کنید.",
                "سایبرماکس قبل از ذخیره، ساختار JSON/URI را برای sing-box v1.14.11 بررسی کرده، پروفایل‌های تکراری را هشدار می‌دهد و پیش‌نمایش بدون رمز نمایش می‌دهد.",
                "از دکمه‌های «پشتیبان‌گیری» (Backup) و «بازیابی» (Restore) برای ذخیره یا انتقال کل پروفایل‌های خود استفاده کنید."
            ) else listOf(
                "Open the Profiles tab and tap Clipboard, Import File (.json / .conf / .txt), QR Image (no camera permission needed), or Paste Text.",
                "CyberMux validates sing-box v1.14.11 schemas and WireGuard INI syntax, detects duplicates, and shows a secret-free preview before saving.",
                "Use Backup & Restore in the Profiles bar to export or import all your saved profiles as a single JSON bundle, or Share individual profiles safely."
            )
        ),
        HelpGuideTopic(
            title = strings.helpCloudflareTitle,
            bullets = if (isFa) listOf(
                "از منوی همبرگری وارد «کلادفلر ← ورکر کلادفلر من» شوید و دکمه «دریافت توکن کلادفلر» را بزنید.",
                "در سایت کلادفلر، توکن محدود (Scoped API Token) با قالب Edit Cloudflare Workers بسازید. هرگز Global API Key وارد نکنید.",
                "پس از چسباندن و تأیید توکن، دکمه «ساخت ورکر من» به‌صورت خودکار ورکر شما را ساخته، منتشر کرده و سلامت آن را بررسی می‌کند.",
                "یادآوری شفاف: ورکر کلادفلر یک سرویس HTTP/HTTPS/WebSocket است و جایگزین تونل کامل UDP VPN نیست."
            ) else listOf(
                "Open the drawer menu → Cloudflare → My Cloudflare Worker and tap 'GET CLOUDFLARE TOKEN'.",
                "Create a Scoped API Token using the 'Edit Cloudflare Workers' template (Account Settings:Read + Workers Scripts:Edit). Never enter a Global API Key.",
                "Return to CyberMux, tap Paste Token → Verify & Connect, then tap 'CREATE MY WORKER' to deploy and auto-verify /health.",
                "Transparency note: Standard Cloudflare Workers handle HTTP/HTTPS/WebSocket requests — not arbitrary UDP/IP VPN tunnels."
            )
        ),
        HelpGuideTopic(
            title = strings.helpFaqTitle,
            bullets = if (isFa) listOf(
                "آیا آی‌پی که فقط پینگ می‌دهد لزوماً «آی‌پی تمیز» است؟ خیر — سایبرماکس هر آی‌پی را با هندشیک واقعی WireGuard Noise و اندازه‌گیری پکت‌لاس می‌سنجد و اعتبار آی‌پی را جدا گزارش می‌کند.",
                "آیا سایبرماکس وضعیت اشتراک یوتیوب یا اتصال جعلی نشان می‌دهد؟ هرگز. تأیید یوتیوب داوطلبانه است و وضعیت «متصل شد» تنها پس از عبور واقعی ترافیک HTTPS نمایش داده می‌شود.",
                "توکن‌ها و کلیدهای من کجا ذخیره می‌شوند؟ به‌صورت رمزنگاری‌شده در Android Keystore روی خود دستگاه و هرگز از گوشی خارج نمی‌شوند."
            ) else listOf(
                "Does ping alone mean an IP is clean? No — CyberMux tests genuine WireGuard Noise handshakes, measures packet loss, and reports IP reputation separately.",
                "Why does Connecting say 'Verifying tunnel traffic'? CyberMux confirms real end-to-end HTTPS traffic actually flows through the tunnel before showing Connected.",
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
