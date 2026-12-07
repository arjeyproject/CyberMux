package studio.cluvex.aether.cybermux

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** English is the default; "fa" switches CyberMux screens to Persian with RTL. */
object LocaleHelper {
    private const val PREFS = "cybermux"
    private const val KEY = "lang"
    fun get(c: Context): String = c.getSharedPreferences(PREFS, 0).getString(KEY, "en") ?: "en"
    fun set(c: Context, lang: String) { c.getSharedPreferences(PREFS, 0).edit().putString(KEY, lang).apply() }
    fun wrap(c: Context): Context {
        val loc = Locale(get(c)); Locale.setDefault(loc)
        val cfg = Configuration(c.resources.configuration)
        cfg.setLocale(loc); cfg.setLayoutDirection(loc)
        return c.createConfigurationContext(cfg)
    }
}
