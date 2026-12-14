package app.ciak

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.ciak.PtpLink.Answer
import app.ciak.PtpLink.Failure
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * I pacchetti del PTP/IP (CIPA DC-005), il PTP sul Wi-Fi: due collegamenti TCP alla porta 15740, uno per i comandi
 * e uno per gli eventi. Qui senza Android, per le prove.
 */
object PtpIp {
    const val PORT = 15740
    const val INIT_COMMAND_REQUEST = 1
    const val INIT_COMMAND_ACK = 2
    const val INIT_EVENT_REQUEST = 3
    const val INIT_EVENT_ACK = 4
    const val INIT_FAIL = 5
    const val OPERATION_REQUEST = 6
    const val OPERATION_RESPONSE = 7
    const val EVENT = 8
    const val START_DATA = 9
    const val DATA = 10
    const val CANCEL = 11
    const val END_DATA = 12
    const val PROBE_REQUEST = 13
    const val PROBE_RESPONSE = 14

    class Packet(val type: Int, val body: ByteArray)

    private fun le32(out: ByteArrayOutputStream, v: Int) { for (i in 0 until 4) out.write(v ushr (8 * i) and 0xFF) }
    private fun le16(out: ByteArrayOutputStream, v: Int) { out.write(v and 0xFF); out.write(v ushr 8 and 0xFF) }

    fun packet(type: Int, build: (ByteArrayOutputStream) -> Unit = {}): ByteArray {
        val body = ByteArrayOutputStream().also(build).toByteArray()
        val out = ByteArrayOutputStream()
        le32(out, 8 + body.size)
        le32(out, type)
        out.write(body)
        return out.toByteArray()
    }

    /** Chi siamo: un codice di 16 byte sempre uguale (la fotocamera ci riconosce dopo l'accoppiamento) e il nome. */
    fun initCommand(guid: ByteArray, name: String): ByteArray = packet(INIT_COMMAND_REQUEST) { out ->
        out.write(guid)
        name.forEach { le16(out, it.code) }
        le16(out, 0)
        le32(out, 0x00010000)
    }

    fun initEvent(connection: Int): ByteArray = packet(INIT_EVENT_REQUEST) { le32(it, connection) }

    /** Il comando: [dataOut] se dopo si mandano dati (fase 2), altrimenti fase 1 (nessun dato o dati in arrivo). */
    fun operation(code: Int, transaction: Int, params: IntArray, dataOut: Boolean): ByteArray = packet(OPERATION_REQUEST) { out ->
        le32(out, if (dataOut) 2 else 1)
        le16(out, code)
        le32(out, transaction)
        params.forEach { le32(out, it) }
    }

    fun startData(transaction: Int, size: Int): ByteArray = packet(START_DATA) { out ->
        le32(out, transaction)
        le32(out, size)
        le32(out, 0)
    }

    fun endData(transaction: Int, data: ByteArray): ByteArray = packet(END_DATA) { out ->
        le32(out, transaction)
        out.write(data)
    }

    /** Il motivo per cui la fotocamera rifiuta il collegamento, in parole. */
    fun refusal(body: ByteArray): String {
        val reason = if (body.size >= 4) Ptp.Reader(body).u32() else -1L
        return when (reason) {
            1L -> "La fotocamera ha rifiutato il collegamento: rifai l'associazione (sulla fotocamera Funz. ripr. remota › Associazione, poi qui «Cerca sul Wi-Fi»)."
            2L -> "La fotocamera è già collegata a un altro telefono o computer."
            else -> "La fotocamera non accetta il collegamento (motivo $reason): fai l'associazione o metti «Imp. di autentic. acc.» su Disattiv."
        }
    }
}

/**
 * La Sony col Wi-Fi: in «Remoto PC» col collegamento Wi-Fi (Wi-Fi Direct o punto di accesso) parla PTP/IP sulla
 * porta 15740, con gli stessi comandi del cavo.
 */
class WifiCamera private constructor(
    val host: String,
    private val command: Socket,
    private val events: Socket,
    val cameraName: String,
) : PtpLink() {

    override val via = "col Wi-Fi ($host)"

    private val input = DataInputStream(command.getInputStream().buffered())
    private val output = command.getOutputStream()
    private var transaction = 0
    @Volatile private var closed = false

    init {
        // gli eventi non servono (le impostazioni si rileggono ogni 2 secondi), ma vanno letti e la fotocamera
        // ogni tanto chiede «ci sei?»
        Thread {
            val inp = DataInputStream(events.getInputStream().buffered())
            val out = events.getOutputStream()
            try {
                while (!closed) {
                    val p = read(inp)
                    if (p.type == PtpIp.PROBE_REQUEST) synchronized(out) { out.write(PtpIp.packet(PtpIp.PROBE_RESPONSE)); out.flush() }
                }
            } catch (_: Exception) {
            }
        }.apply { isDaemon = true; name = "ciak-eventi" }.start()
    }

    companion object {
        /** L'indirizzo della Sony in Wi-Fi Direct (il telefono si collega alla sua rete DIRECT-…). */
        const val DIRECT = "192.168.122.1"

        private fun read(inp: DataInputStream): PtpIp.Packet {
            val head = ByteArray(8)
            inp.readFully(head)
            val r = Ptp.Reader(head)
            val length = r.u32().toInt()
            val type = r.u32().toInt()
            if (length < 8 || length > 64 * 1024 * 1024) throw Failure("Pacchetto Wi-Fi strano ($length byte).")
            val body = ByteArray(length - 8)
            inp.readFully(body)
            return PtpIp.Packet(type, body)
        }

        /** Il codice con cui ci si presenta: sempre lo stesso, così l'accoppiamento vale anche le volte dopo. */
        fun guid(context: Context): ByteArray {
            val prefs = context.getSharedPreferences("ciak", Context.MODE_PRIVATE)
            val saved = prefs.getString("guid", null)
            if (saved != null && saved.length == 32) return ByteArray(16) { saved.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            val fresh = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
            prefs.edit().putString("guid", fresh.joinToString("") { "%02x".format(it) }).apply()
            return fresh
        }

        /**
         * Il modo di aprire un collegamento verso [host]: se è sulla rete Wi-Fi a cui è collegato il telefono si
         * passa di lì (una rete senza internet, come quella della fotocamera, Android non la userebbe da sola).
         */
        private fun factory(context: Context, host: String): SocketFactory {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val target = runCatching { InetAddress.getByName(host) }.getOrNull() as? Inet4Address ?: return SocketFactory.getDefault()
            @Suppress("DEPRECATION")
            for (network in manager.allNetworks) {
                val caps = manager.getNetworkCapabilities(network) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                val link = manager.getLinkProperties(network) ?: continue
                if (link.linkAddresses.any { a -> (a.address as? Inet4Address)?.let { same(it, target, a.prefixLength) } == true })
                    return network.socketFactory
            }
            return SocketFactory.getDefault()
        }

        private fun bits(a: Inet4Address): Int = a.address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF) }

        private fun same(a: Inet4Address, b: Inet4Address, prefix: Int): Boolean {
            val mask = if (prefix <= 0) 0 else -1 shl (32 - prefix.coerceAtMost(32))
            return bits(a) and mask == bits(b) and mask
        }

        private fun socket(context: Context, host: String, timeout: Int): Socket =
            factory(context, host).createSocket().apply {
                connect(InetSocketAddress(host, PtpIp.PORT), timeout)
                tcpNoDelay = true
            }

        /**
         * Dove cercare: l'ultima volta, il Wi-Fi Direct della Sony, poi tutti gli indirizzi delle reti del telefono
         * (il Wi-Fi di casa, o l'hotspot del telefono a cui si è collegata la fotocamera).
         */
        fun candidates(last: String?): List<String> {
            val out = LinkedHashSet<String>()
            if (!last.isNullOrBlank()) out += last
            out += DIRECT
            val mine = HashSet<String>()
            val nets = ArrayList<Int>()
            runCatching {
                for (ni in NetworkInterface.getNetworkInterfaces()) {
                    if (!ni.isUp || ni.isLoopback) continue
                    // i dati del telefono (rmnet, ccmni…) non hanno fotocamere
                    if (ni.name.startsWith("rmnet") || ni.name.startsWith("ccmni") || ni.name.startsWith("dummy")) continue
                    for (a in ni.interfaceAddresses) {
                        val ip = a.address as? Inet4Address ?: continue
                        if (!ip.isSiteLocalAddress) continue
                        mine += ip.hostAddress ?: continue
                        nets += bits(ip) and (-1 shl 8)
                    }
                }
            }
            for (base in nets.distinct()) for (i in 1..254) {
                val v = base or i
                val ip = "${v ushr 24 and 0xFF}.${v ushr 16 and 0xFF}.${v ushr 8 and 0xFF}.${v and 0xFF}"
                if (ip !in mine) out += ip
            }
            return out.toList()
        }

        /** Cerca chi risponde sulla porta del PTP/IP; null se nessuno. */
        fun find(context: Context, last: String?): String? {
            val list = candidates(last)
            // prima i due indirizzi più probabili, poi tutti insieme
            for (host in list.take(2)) if (runCatching { socket(context, host, 1500).close() }.isSuccess) return host
            val rest = list.drop(2)
            if (rest.isEmpty()) return null
            val pool = Executors.newFixedThreadPool(48)
            return try {
                pool.invokeAny(rest.map { host -> Callable { socket(context, host, 800).close(); host } }, 20, TimeUnit.SECONDS)
            } catch (_: Exception) {
                null
            } finally {
                pool.shutdownNow()
            }
        }

        fun open(context: Context, host: String): WifiCamera {
            val command = try {
                socket(context, host, 4000)
            } catch (e: Exception) {
                throw Failure("Non raggiungo la fotocamera a $host (${e.message}).")
            }
            try {
                command.soTimeout = 10_000
                val out = command.getOutputStream()
                val inp = DataInputStream(command.getInputStream())
                out.write(PtpIp.initCommand(guid(context), "Ciak"))
                out.flush()
                val ack = read(inp)
                if (ack.type == PtpIp.INIT_FAIL) throw Failure(PtpIp.refusal(ack.body))
                if (ack.type != PtpIp.INIT_COMMAND_ACK) throw Failure("Risposta inattesa al saluto (tipo ${ack.type}).")
                val r = Ptp.Reader(ack.body)
                val number = r.u32().toInt()
                r.pos += 16
                val name = buildString {
                    while (r.left >= 2) { val c = r.u16(); if (c == 0) break; append(c.toChar()) }
                }
                val events = socket(context, host, 4000)
                events.soTimeout = 10_000
                events.getOutputStream().apply { write(PtpIp.initEvent(number)); flush() }
                val eventAck = read(DataInputStream(events.getInputStream()))
                if (eventAck.type == PtpIp.INIT_FAIL) { events.close(); throw Failure(PtpIp.refusal(eventAck.body)) }
                if (eventAck.type != PtpIp.INIT_EVENT_ACK) { events.close(); throw Failure("Risposta inattesa sugli eventi (tipo ${eventAck.type}).") }
                events.soTimeout = 0
                return WifiCamera(host, command, events, name)
            } catch (e: Exception) {
                runCatching { command.close() }
                throw if (e is Failure) e else Failure("Il saluto col Wi-Fi non è andato: ${e.message}")
            }
        }
    }

    private fun put(bytes: ByteArray, out: OutputStream = output) {
        out.write(bytes)
        out.flush()
    }

    @Synchronized
    override fun call(code: Int, vararg params: Int, send: ByteArray?, timeout: Int): Answer {
        if (closed) throw Failure("Collegamento Wi-Fi chiuso.")
        val id = if (code == Ptp.OPEN_SESSION) 0.also { transaction = 0 } else ++transaction
        command.soTimeout = timeout.coerceAtLeast(5000)
        try {
            put(PtpIp.operation(code, id, params, send != null))
            if (send != null) {
                put(PtpIp.startData(id, send.size))
                put(PtpIp.endData(id, send))
            }
            val data = ByteArrayOutputStream()
            while (true) {
                val p = read(input)
                when (p.type) {
                    PtpIp.START_DATA, PtpIp.EVENT, PtpIp.PROBE_RESPONSE -> {}
                    PtpIp.DATA, PtpIp.END_DATA -> if (p.body.size > 4) data.write(p.body, 4, p.body.size - 4)
                    PtpIp.PROBE_REQUEST -> put(PtpIp.packet(PtpIp.PROBE_RESPONSE))
                    PtpIp.OPERATION_RESPONSE -> {
                        val r = Ptp.Reader(p.body)
                        val result = r.u16()
                        r.u32()
                        val ps = IntArray(r.left / 4) { r.i32() }
                        return Answer(result, ps, data.toByteArray()).also { record(code, params, send, it) }
                    }
                    else -> throw Failure("Pacchetto Wi-Fi inatteso (tipo ${p.type}).")
                }
            }
        } catch (e: java.net.SocketTimeoutException) {
            throw Failure("La fotocamera non risponde sul Wi-Fi.")
        } catch (e: java.io.IOException) {
            closed = true
            throw Failure("Collegamento Wi-Fi interrotto (${e.message}).")
        }
    }

    override fun close() {
        closed = true
        runCatching { command.close() }
        runCatching { events.close() }
    }
}
