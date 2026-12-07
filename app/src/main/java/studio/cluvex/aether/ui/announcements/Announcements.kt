package studio.cluvex.aether.ui.announcements

/**
 * The announcements shown in the "What's new" dialog and kept in
 * Settings → پیام‌ها و اطلاعیه‌ها.
 *
 * ## Inline markup used in the strings below
 *
 *  * `**…**`  strong (pure white, bold)
 *  * `*…*`    emphasis (italic)
 *  * `{…}`    a LEFT-TO-RIGHT island - the Compose equivalent of `<bdi>` /
 *             `<span dir="ltr">`. It is rendered between U+2066 LEFT-TO-RIGHT
 *             ISOLATE and U+2069 POP DIRECTIONAL ISOLATE, so English words,
 *             protocol names and chain arrows (`{Config → Psiphon}`) are laid out
 *             LTR internally while the brackets and punctuation around them keep
 *             the Persian paragraph's direction. EVERY Latin run goes in braces.
 *  * `\n`     a line break inside the same block (the HTML `<br>`).
 *
 * To publish news for a new version, add an [Announcement] at the TOP of [all].
 */
data class Announcement(
    /** The versionName this announcement belongs to, e.g. "1.7.0". */
    val version: String,
    /** Short title for the archive list. */
    val shortTitle: String,
    val blocks: List<AnnouncementBlock>,
)

sealed interface AnnouncementBlock {
    /** `<h2>` / `<h3>` in the accent colour. */
    data class Heading(val text: String, val large: Boolean = false) : AnnouncementBlock

    /** A paragraph; [note] is the smaller, muted `#94a3b8` hint style. */
    data class Paragraph(val text: String, val note: Boolean = false) : AnnouncementBlock

    /** `<ul>`. */
    data class Bullets(val items: List<String>) : AnnouncementBlock

    /** `<ol>`, numbered with Persian digits. */
    data class Numbered(val items: List<String>) : AnnouncementBlock

    /** The amber "important" box with the start-side (right, in RTL) border. */
    data class Warning(val text: String) : AnnouncementBlock
}

object Announcements {

    private val v200 = Announcement(
        version = "2.0.0",
        shortTitle = "تازه‌های نسخهٔ 2.0.0 — CyberMux",
        blocks = listOf(
            AnnouncementBlock.Heading("تازه‌های نسخهٔ {2.0.0} — {CyberMux}", large = true),
            AnnouncementBlock.Bullets(listOf(
                "🛡️ **{CyberMux} بر پایهٔ {Aether}:** همان موتور ({WARP}، {WireGuard}، {Tor}، {Psiphon}، {MASQUE} و کانفیگ‌های سفارشی {Xray}) حالا با صفحهٔ ورود و برند {CyberMux}.",
                "🔗 **زنجیرهٔ پروکسی بر اساس کشور:** پروکسی‌های رایگان هر کشور را بارگذاری، تست و ثابت ({pin}) کنید و زنجیره {Tor} ← پروکسی ۱ ← پروکسی ۲ را از رلهٔ {SOCKS5} محلی بسازید.",
                "🧪 **ابزارهای مقاومت:** عیب‌یابی فیلترینگ ({DNS}/{TCP}/{SNI})، بررسی {IP} خروجی و نشت، رادار کانفیگ، اسکنر {IP} تمیز و پاک‌سازی اضطراری.",
                "🌐 **دو زبانه:** انگلیسی پیش‌فرض و فارسی ({RTL}) روی همهٔ صفحه‌های {CyberMux}.",
                "🛫 **حالت پرواز** همان {Aether} است: تونل را روشن کنید و {Wi-Fi} گوشی را با هوای پرواز اشتراک بگذارید — اگر به هیچ وجه متصل نشدید، اول قوانین پشتیبانی {MTU} و باند {2.4GHz/5GHz} را امتحان کنید."
            ))
        )
    )

    /** Newest first. */
    val all: List<Announcement> = listOf(v200)

    /** What the automatic dialog shows: this version's news, else the newest. */
    fun forVersion(versionName: String): Announcement =
        all.firstOrNull { it.version == versionName } ?: all.first()
}
