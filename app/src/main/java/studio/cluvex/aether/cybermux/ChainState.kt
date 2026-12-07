package studio.cluvex.aether.cybermux

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Shared chain settings. Entry = Aether's local SOCKS5 (127.0.0.1:1819, e.g. Tor mode with Proxy mode on). */
object ChainState {
    const val LOCAL_PORT = 1090
    var useEntry by mutableStateOf(true)
    var entryPort by mutableStateOf(1819)
    var autoSwitch by mutableStateOf(true)
    var country by mutableStateOf("US")
    var pool by mutableStateOf(listOf<Hop>())
    var running by mutableStateOf(false)
    val chain = mutableStateListOf<Hop>()
    private lateinit var sp: SharedPreferences

    fun load(c: Context) {
        sp = c.getSharedPreferences("cybermux", 0)
        useEntry = sp.getBoolean("entry", true); autoSwitch = sp.getBoolean("auto", true)
        country = sp.getString("cc", "US") ?: "US"
        chain.clear()
        (sp.getString("chain", "") ?: "").split(";").filter { it.isNotBlank() }.forEach {
            val p = it.split(","); chain.add(Hop(p[0], p[1].toInt(), p[2]))
        }
    }
    fun save() {
        if (!::sp.isInitialized) return
        sp.edit().putBoolean("entry", useEntry).putBoolean("auto", autoSwitch).putString("cc", country)
            .putString("chain", chain.joinToString(";") { "${it.host},${it.port},${it.proto}" }).apply()
    }
    fun hops(): List<Hop> = (if (useEntry) listOf(Hop("127.0.0.1", entryPort)) else emptyList()) + chain.toList()

    /** Fixed-IP mode: the pinned proxy is kept until it dies; then the next live proxy of the same country takes over. */
    @Synchronized fun failover() {
        if (!autoSwitch || chain.isEmpty()) return
        val dead = chain[0]
        val next = pool.firstOrNull { it != dead && it !in chain } ?: return
        chain[0] = next; pool = pool - dead; save()
    }
}
