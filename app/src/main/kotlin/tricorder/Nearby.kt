package tricorder

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.*
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.core.content.ContextCompat
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.*
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/** Kits nearby: in the same Wi-Fi, found with mDNS and joined over TCP, or by classic Bluetooth. Both inside a [SecureChannel]; no internet, no Google. */
@SuppressLint("MissingPermission")
class Nearby(private val context: Context) : Radio {
    override var ear: Radio.Ear? = null
    private class Peer(val id: String, val incoming: Boolean, val way: Way) { var line: Closeable? = null; var channel: SecureChannel? = null; val out = Executors.newSingleThreadExecutor(); @Volatile var heard = System.nanoTime(); @Volatile var gone = false }
    private val main = Handler(Looper.getMainLooper()); private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val bluetooth get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val peers = ConcurrentHashMap<String, Peer>(); private val places = ConcurrentHashMap<String, InetSocketAddress>()
    @Volatile private var run = 0
    private val doors = mutableListOf<Closeable>(); private var said: NsdManager.RegistrationListener? = null; private var seeking: NsdManager.DiscoveryListener? = null; private var ear2: BroadcastReceiver? = null
    private val toResolve = ArrayDeque<NsdServiceInfo>(); private var resolving = false
    private fun tell(what: Radio.Ear.() -> Unit) { main.post { ear?.what() } }

    fun missing(ways: Set<Way>, lead: Boolean): Array<String> = if (Way.BLUETOOTH !in ways || bluetooth == null) emptyArray() else needed(lead).filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }.toTypedArray()
    private fun needed(lead: Boolean) = if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_CONNECT, if (lead) Manifest.permission.BLUETOOTH_ADVERTISE else Manifest.permission.BLUETOOTH_SCAN) else if (lead) emptyList() else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    val bluetoothOff get() = bluetooth?.isEnabled == false
    /** The name under which others find this device by Bluetooth. */
    val ownName get() = if (bluetooth?.isEnabled == true && may(true)) runCatching { bluetooth?.name }.getOrNull() else null
    private fun may(lead: Boolean) = missing(setOf(Way.BLUETOOTH), lead).isEmpty()

    // --- the kit that leads. Calling it again keeps the players who are connected.
    override fun host(game: String, name: String, ways: Set<Way>) { shut(); val r = ++run; val kinds = ways
        for (p in peers.values) if (p.way !in kinds) close(p)
        if (Way.WIFI in kinds) { val here = own(); if (here == null) { if (kinds.size == 1) tell { trouble("WI-FI IS OFF") }; tell { address("") } } else try { val s = door(); doors += s; accept(r, Way.WIFI) { val c = s.accept(); c.tcpNoDelay = true; Triple(c, c.getInputStream(), c.getOutputStream()) }; tell { address("$here:${s.localPort}") }; announce(game, name, s.localPort) } catch (_: IOException) { tell { trouble("WI-FI DOES NOT ANSWER") } } } else tell { address("") }
        if (Way.BLUETOOTH in kinds) { val b = bluetooth; if (b == null || !b.isEnabled || !may(true)) { if (b != null) tell { trouble(if (b.isEnabled) "BLUETOOTH IS NOT ALLOWED" else "BLUETOOTH IS OFF") } } else try { val s = b.listenUsingInsecureRfcommWithServiceRecord("AwayTeamKit", SERVICE); doors += s; accept(r, Way.BLUETOOTH) { val c = s.accept(); Triple(c, c.inputStream, c.outputStream) } } catch (_: Exception) { tell { trouble("BLUETOOTH DOES NOT ANSWER") } } } }
    /** The same number as last time if it is free, so that a written address stays right. */
    private fun door(): ServerSocket = try { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) } } catch (_: IOException) { ServerSocket(0) }
    private fun accept(r: Int, way: Way, next: () -> Triple<Closeable, InputStream, OutputStream>) = thread { while (run == r || doorsOpen(r)) try { val (c, i, o) = next(); if (peers.size >= 14) c.close() else talk(Peer("in-" + UUID.randomUUID(), true, way), c, i, o) } catch (_: IOException) { return@thread } }
    private fun doorsOpen(r: Int) = run == r
    private fun announce(game: String, name: String, port: Int) { var bytes = name.toByteArray(); var n = name; while (bytes.size > 40) { n = n.dropLast(1); bytes = n.toByteArray() }
        // The name of the game is part of the name of the service: Android 5 and 6 lose everything else on the way.
        val info = NsdServiceInfo().apply { serviceName = game + Base64.encodeToString(bytes, CODE); serviceType = TYPE; setPort(port) }
        said = object : NsdManager.RegistrationListener { override fun onRegistrationFailed(s: NsdServiceInfo, e: Int) = tell { trouble("WI-FI DOES NOT ANSWER") }; override fun onUnregistrationFailed(s: NsdServiceInfo, e: Int) { }; override fun onServiceRegistered(s: NsdServiceInfo) { }; override fun onServiceUnregistered(s: NsdServiceInfo) { } }.also { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, it) } }

    // --- a kit that looks for a game
    override fun search(ways: Set<Way>) { shut(); val r = ++run
        if (Way.WIFI in ways) { if (own() == null) { if (ways.size == 1) tell { trouble("WI-FI IS OFF") } } else seeking = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(t: String, e: Int) = tell { trouble("WI-FI DOES NOT ANSWER") }; override fun onStopDiscoveryFailed(t: String, e: Int) { }; override fun onDiscoveryStarted(t: String) { }; override fun onDiscoveryStopped(t: String) { }
            override fun onServiceFound(s: NsdServiceInfo) { if (run != r || read(s.serviceName) == null) return; synchronized(toResolve) { toResolve += s }; resolve(r) }
            override fun onServiceLost(s: NsdServiceInfo) { val n = s.serviceName; tell { gone(n) } } }.also { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, it) } }
        if (Way.BLUETOOTH in ways) { val b = bluetooth; if (b == null || !b.isEnabled || !may(false)) { if (b != null && ways.size == 1) tell { trouble(if (b.isEnabled) "BLUETOOTH IS NOT ALLOWED" else "BLUETOOTH IS OFF") } } else {
            ear2 = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (run != r) return
                if (i.action == BluetoothAdapter.ACTION_DISCOVERY_FINISHED) { main.postDelayed({ if (run == r) runCatching { bluetooth?.startDiscovery() } }, 1500); return }
                @Suppress("DEPRECATION") val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return; val kind = runCatching { d.bluetoothClass?.majorDeviceClass }.getOrNull()
                // Only phones, tablets and computers; no headphones or watches.
                if (kind != BluetoothClass.Device.Major.PHONE && kind != BluetoothClass.Device.Major.COMPUTER && kind != BluetoothClass.Device.Major.UNCATEGORIZED) return
                val n = clean(runCatching { d.name }.getOrNull() ?: return, 30); if (n.isNotEmpty()) tell { found(Found(d.address, n, null, Way.BLUETOOTH)) } } }
            ContextCompat.registerReceiver(context, ear2, IntentFilter().apply { addAction(BluetoothDevice.ACTION_FOUND); addAction(BluetoothDevice.ACTION_NAME_CHANGED); addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED) }, ContextCompat.RECEIVER_EXPORTED)
            runCatching { b.startDiscovery() } } } }
    /** Older Androids resolve only one service at a time. */
    private fun resolve(r: Int) { val s = synchronized(toResolve) { if (resolving) return; val n = toResolve.poll() ?: return; resolving = true; n }
        fun done() { synchronized(toResolve) { resolving = false }; resolve(run) }
        @Suppress("DEPRECATION") runCatching { nsd.resolveService(s, object : NsdManager.ResolveListener { override fun onResolveFailed(s: NsdServiceInfo, e: Int) = done()
            override fun onServiceResolved(s: NsdServiceInfo) { val host = s.host; val what = read(s.serviceName); if (run == r && host != null && what != null) { places[s.serviceName] = InetSocketAddress(host, s.port); val n = s.serviceName; tell { found(Found(n, what.second, what.first, Way.WIFI)) } }; done() } }) }.onFailure { done() } }
    override fun rest() { shut() }
    private fun shut() { run++; said?.let { runCatching { nsd.unregisterService(it) } }; said = null; seeking?.let { runCatching { nsd.stopServiceDiscovery(it) } }; seeking = null; ear2?.let { runCatching { context.unregisterReceiver(it) } }; ear2 = null
        if (may(false)) runCatching { bluetooth?.cancelDiscovery() }; synchronized(toResolve) { toResolve.clear() }; doors.forEach { runCatching { it.close() } }; doors.clear() }

    override fun connect(id: String) { if (peers.containsKey(id)) return; val mac = BluetoothAdapter.checkBluetoothAddress(id); val p = Peer(id, false, if (mac) Way.BLUETOOTH else Way.WIFI); peers[id] = p
        thread { try {
            if (mac) { val b = bluetooth; if (b == null || !may(false)) throw IOException(); runCatching { b.cancelDiscovery() }; val s = b.getRemoteDevice(id).createInsecureRfcommSocketToServiceRecord(SERVICE); p.line = s; s.connect(); talk(p, s, s.inputStream, s.outputStream) }
            else { val to = places[id] ?: written(id) ?: throw IOException(); val s = Socket(); p.line = s; s.connect(to, 6000); s.tcpNoDelay = true; talk(p, s, s.getInputStream(), s.getOutputStream()) }
        } catch (_: Exception) { close(p) } } }
    /** An address typed by hand. Only numbers, so that nothing is asked in the internet. */
    private fun written(s: String): InetSocketAddress? { val m = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?::(\d{2,5}))?""").matchEntire(s.trim()) ?: return null; val n = m.groupValues.drop(1).take(4).map { it.toInt() }; val port = m.groupValues[5].ifEmpty { "$PORT" }.toInt(); if (n.any { it > 255 } || port > 65535) return null; return InetSocketAddress(InetAddress.getByAddress(n.map { it.toByte() }.toByteArray()), port) }

    // --- both
    private fun talk(p: Peer, line: Closeable, i: InputStream, o: OutputStream) { p.line = line; peers[p.id] = p; if (p.gone) { peers.remove(p.id, p); runCatching { line.close() }; return }; watch(p)
        thread { try { val c = SecureChannel(i, o, !p.incoming); p.channel = c; p.heard = System.nanoTime(); tell { opened(p.id, c.code, c.bond, p.incoming, p.way) }
            while (true) { val b = c.receive(); p.heard = System.nanoTime(); if (b[0] == TEXT) { val s = String(b, 1, b.size - 1); tell { message(p.id, s) } } } } catch (_: Exception) { close(p) } } }
    /** Both sides say something every four seconds; after thirteen seconds of silence the line is dead. */
    private fun watch(p: Peer) = thread { while (!p.gone) { Thread.sleep(4000); if (System.nanoTime() - p.heard > 13_000_000_000) { close(p); return@thread }; later(p) { p.channel?.send(PING, ByteArray(0)) } } }
    private fun later(p: Peer, work: () -> Unit) { try { p.out.execute { try { work() } catch (_: Exception) { close(p) } } } catch (_: RejectedExecutionException) { } }
    override fun send(peer: String, text: String) { peers[peer]?.let { p -> later(p) { p.channel?.send(TEXT, text.toByteArray()) } } }
    override fun drop(peer: String) { peers[peer]?.let { p -> later(p) { Thread.sleep(300); close(p) } } }
    override fun close() { shut(); places.clear(); for (p in peers.values) drop(p.id) }
    private fun close(p: Peer) { if (p.gone) return; p.gone = true; peers.remove(p.id, p); p.out.shutdown(); thread { runCatching { p.line?.close() } }; tell { closed(p.id) } }
    private fun thread(work: () -> Unit) { Thread(work, "nearby").apply { isDaemon = true }.start() }

    companion object {
        private const val TYPE = "_awayteamkit._tcp."; private const val PORT = 17010; private const val TEXT: Byte = 1; private const val PING: Byte = 2; private const val CODE = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        private val SERVICE = UUID.fromString("7d0c5b0e-1701-4c1a-9a31-74656d6b6974")
        /** The id and the name of the game; a second service of the same name gets a number behind it. */
        private fun read(s: String): Pair<String, String>? { val w = s.substringBefore(' ').substringBefore("\\032").substringBefore('('); if (!Regex("[0-9a-f]{8}[A-Za-z0-9_-]*").matches(w)) return null; return runCatching { w.take(8) to clean(String(Base64.decode(w.drop(8), CODE)), 30) }.getOrNull() }
        private fun own(): String? { var other: String? = null; runCatching { for (n in NetworkInterface.getNetworkInterfaces()) { if (!n.isUp || n.isLoopback || n.isPointToPoint) continue; for (a in n.inetAddresses) { if (a !is Inet4Address || !a.isSiteLocalAddress) continue; if (Regex("(wlan|ap|swlan|softap).*").matches(n.name)) return a.hostAddress; if (!Regex("(rmnet|ccmni|pdp).*").matches(n.name)) other = a.hostAddress } } }; return other }
    }
}
