package studio.cluvex.aether.cybermux

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** Local SOCKS5 listener 127.0.0.1:1090. Every connection is forwarded through ChainState.hops(). */
class RelayService : Service() {
    private var server: ServerSocket? = null
    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() { super.onCreate(); ChainState.load(this) }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == "stop") { stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("cmx", "CyberMux chain", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "cmx").setContentTitle("CyberMux chain relay")
            .setContentText("SOCKS5 127.0.0.1:${ChainState.LOCAL_PORT}").setSmallIcon(android.R.drawable.ic_lock_lock).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1090, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1090, n)
        if (server == null) thread { listen() }
        return START_STICKY
    }

    override fun onDestroy() { try { server?.close() } catch (_: Exception) {}; server = null; ChainState.running = false; super.onDestroy() }

    private fun listen() {
        try {
            val ss = ServerSocket(ChainState.LOCAL_PORT, 50, InetAddress.getByName("127.0.0.1"))
            server = ss; ChainState.running = true
            while (true) { val c = ss.accept(); thread { handle(c) } }
        } catch (_: Exception) { } finally { ChainState.running = false; server = null }
    }

    private fun handle(c: Socket) {
        c.use {
            val i = DataInputStream(c.getInputStream()); val o = c.getOutputStream()
            if (i.readUnsignedByte() != 5) return
            i.readFully(ByteArray(i.readUnsignedByte())); o.write(byteArrayOf(5, 0)); o.flush()
            val h = ByteArray(4); i.readFully(h)
            if (h[1].toInt() != 1) { o.write(byteArrayOf(5, 7, 0, 1, 0, 0, 0, 0, 0, 0)); return }
            val host = when (h[3].toInt()) {
                1 -> ByteArray(4).also { i.readFully(it) }.let { InetAddress.getByAddress(it).hostAddress }
                3 -> ByteArray(i.readUnsignedByte()).also { i.readFully(it) }.let { String(it) }
                4 -> ByteArray(16).also { i.readFully(it) }.let { InetAddress.getByAddress(it).hostAddress }
                else -> return
            } ?: return
            val port = i.readUnsignedShort()
            val up = dial(host, port)
            if (up == null) { o.write(byteArrayOf(5, 4, 0, 1, 0, 0, 0, 0, 0, 0)); return }
            o.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0)); o.flush()
            up.use {
                val t = thread { pump(up.getInputStream(), o) }
                pump(i, up.getOutputStream()); t.join(2000)
            }
        }
    }

    private fun dial(host: String, port: Int): Socket? {
        repeat(3) {
            try { return SocksChain.connect(ChainState.hops(), host, port) }
            catch (e: Exception) {
                // If Aether's own SOCKS is down the proxy is not at fault, so do not rotate it.
                if (ChainState.useEntry && Net.tcp("127.0.0.1", ChainState.entryPort, 500) < 0) return null
                ChainState.failover()
            }
        }
        return null
    }

    private fun pump(a: InputStream, b: OutputStream) {
        try { val buf = ByteArray(16384); while (true) { val n = a.read(buf); if (n < 0) break; b.write(buf, 0, n); b.flush() } }
        catch (_: Exception) { }
    }
}
