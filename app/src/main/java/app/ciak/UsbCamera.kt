package app.ciak

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.ByteArrayOutputStream
import java.io.Closeable

/**
 * La fotocamera col cavo: il telefono fa da computer (USB host) e le parla in PTP sull'interfaccia «immagini»
 * (classe 6), con due canali «bulk» per comandi e dati. Tutto va chiamato fuori dal thread principale.
 */
class UsbCamera private constructor(
    private val connection: UsbDeviceConnection,
    private val iface: UsbInterface,
    private val input: UsbEndpoint,
    private val output: UsbEndpoint,
    val device: UsbDevice,
) : Closeable {

    class Failure(message: String) : Exception(message)

    /** La risposta della fotocamera: il codice (0x2001 = tutto bene), i parametri e i dati ricevuti. */
    class Answer(val code: Int, val params: IntArray, val data: ByteArray) {
        val ok: Boolean get() = code == Ptp.OK
    }

    companion object {
        const val SONY = 0x054C
        private const val CHUNK = 16384
        private const val TIMEOUT = 5000

        /** L'interfaccia «immagini» (PTP/MTP) di un dispositivo, se c'è. */
        fun imageInterface(device: UsbDevice): UsbInterface? =
            (0 until device.interfaceCount).map { device.getInterface(it) }
                .firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE }
                ?: (0 until device.interfaceCount).map { device.getInterface(it) }.firstOrNull { i ->
                    // alcune fotocamere in MTP si presentano come «del produttore» con i tre canali del PTP
                    i.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC && endpoints(i) != null
                }

        private fun endpoints(i: UsbInterface): Pair<UsbEndpoint, UsbEndpoint>? {
            val all = (0 until i.endpointCount).map { i.getEndpoint(it) }
            val inp = all.firstOrNull { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == UsbConstants.USB_DIR_IN }
            val out = all.firstOrNull { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == UsbConstants.USB_DIR_OUT }
            return if (inp != null && out != null) inp to out else null
        }

        /** Le fotocamere collegate: prima le Sony, poi chi ha l'interfaccia «immagini». */
        fun find(manager: UsbManager): List<UsbDevice> = manager.deviceList.values
            .filter { it.vendorId == SONY || imageInterface(it) != null }
            .sortedByDescending { it.vendorId == SONY }

        fun open(manager: UsbManager, device: UsbDevice): UsbCamera {
            val iface = imageInterface(device)
                ?: throw Failure(if (device.vendorId == SONY && (0 until device.interfaceCount).any {
                        device.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE })
                    "La fotocamera è collegata come «Archivio di massa»: nel suo menu USB scegli «MTP» o «Remoto PC»."
                    else "Il dispositivo collegato non si presenta come fotocamera PTP (interfacce " +
                        (0 until device.interfaceCount).joinToString(", ") { "classe ${device.getInterface(it).interfaceClass}" } +
                        "): se è la Sony, forse è in «Streaming USB» o sta cambiando modo.")
            val (input, output) = endpoints(iface) ?: throw Failure("L'interfaccia della fotocamera non ha i canali attesi.")
            val connection = manager.openDevice(device) ?: throw Failure("Android non apre la fotocamera (permesso?).")
            if (!connection.claimInterface(iface, true)) {
                connection.close()
                throw Failure("La fotocamera è già usata da un'altra app.")
            }
            return UsbCamera(connection, iface, input, output, device)
        }
    }

    private var transaction = 0
    /** Uno scambio, con l'ora; [count] quante volte di fila (le letture ogni 2 secondi). */
    class Entry(val time: Long, val text: String, var count: Int = 1)

    /** Ogni scambio, per il rapporto. */
    val log = ArrayList<Entry>()

    fun lines(n: Int): List<String> = log.toList().takeLast(n).map { "${clock(it.time)} ${it.text}${if (it.count > 1) " ×${it.count}" else ""}" }

    private fun write(bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            val n = minOf(CHUNK, bytes.size - offset)
            // (il bulkTransfer con lo spostamento c'è solo da Android 9)
            val chunk = if (offset == 0 && n == bytes.size) bytes else bytes.copyOfRange(offset, offset + n)
            val sent = connection.bulkTransfer(output, chunk, n, TIMEOUT)
            if (sent <= 0) throw Failure("La fotocamera non riceve (USB ${if (sent < 0) "errore" else "fermo"}).")
            offset += sent
        }
        // un pacchetto lungo esattamente un multiplo del blocco USB si chiude con un pacchetto vuoto
        if (bytes.isNotEmpty() && bytes.size % output.maxPacketSize == 0) connection.bulkTransfer(output, ByteArray(0), 0, TIMEOUT)
    }

    private fun read(timeout: Int): Ptp.Packet {
        val buffer = ByteArray(CHUNK)
        var n = 0
        // un pacchetto vuoto rimasto dalla volta prima: si legge oltre
        for (attempt in 0 until 4) {
            n = connection.bulkTransfer(input, buffer, CHUNK, timeout)
            if (n != 0) break
        }
        if (n < 12) throw Failure(if (n < 0) "La fotocamera non risponde." else "Risposta troppo corta ($n byte).")
        val total = Ptp.Reader(buffer).u32().toInt()
        if (total <= n) return Ptp.packet(buffer, n)
        val out = ByteArrayOutputStream(total)
        out.write(buffer, 0, n)
        var empty = 0
        while (out.size() < total) {
            val got = connection.bulkTransfer(input, buffer, CHUNK, timeout)
            if (got < 0) throw Failure("Lettura interrotta a ${out.size()} di $total byte.")
            if (got == 0 && ++empty > 4) throw Failure("Lettura ferma a ${out.size()} di $total byte.")
            out.write(buffer, 0, got)
        }
        val bytes = out.toByteArray()
        return Ptp.packet(bytes, bytes.size)
    }

    /**
     * Una transazione: il comando, i dati da mandare se ci sono ([send]), poi i dati che arrivano e la risposta.
     */
    @Synchronized
    fun call(code: Int, vararg params: Int, send: ByteArray? = null, timeout: Int = TIMEOUT): Answer {
        val id = if (code == Ptp.OPEN_SESSION) 0.also { transaction = 0 } else ++transaction
        write(Ptp.container(Ptp.COMMAND, code, id, params))
        if (send != null) write(Ptp.container(Ptp.DATA, code, id, payload = send))
        var data = ByteArray(0)
        var packet = read(timeout)
        if (packet.type == Ptp.DATA) {
            data = packet.payload
            packet = read(timeout)
        }
        while (packet.type == Ptp.EVENT) packet = read(timeout)
        if (packet.type != Ptp.RESPONSE) throw Failure("Pacchetto inatteso (tipo ${packet.type}).")
        val name = Ptp.opNames[code] ?: Ptp.hex(code)
        val line = "$name${if (params.isEmpty()) "" else params.joinToString(", ", "(", ")") { Ptp.hex(it) }}" +
            "${if (send != null) " [" + send.joinToString(" ") { "%02X".format(it) } + "]" else ""} → " +
            "${Ptp.hex(packet.code)}${if (data.isNotEmpty()) " · ${data.size} byte" else ""}"
        // le letture ripetute (ogni 2 secondi) diventano una riga sola: «… ×12»
        val last = log.lastOrNull()
        if (last != null && last.text == line) last.count++ else log += Entry(System.currentTimeMillis(), line)
        if (log.size > 200) log.subList(0, log.size - 200).clear()
        return Answer(packet.code, packet.params(), data)
    }

    override fun close() {
        runCatching { connection.releaseInterface(iface) }
        runCatching { connection.close() }
    }
}

/** «18:41:03» */
fun clock(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let {
        "%02d:%02d:%02d".format(it.hour, it.minute, it.second)
    }
