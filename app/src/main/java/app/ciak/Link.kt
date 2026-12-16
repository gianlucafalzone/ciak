package app.ciak

import java.io.Closeable

/**
 * Il filo con la fotocamera, col cavo ([UsbCamera]) o col Wi-Fi ([WifiCamera]): le stesse transazioni PTP, cambia
 * solo come viaggiano. Tutto va chiamato fuori dal thread principale.
 */
abstract class PtpLink : Closeable {

    class Failure(message: String) : Exception(message)

    /** La risposta della fotocamera: il codice (0x2001 = tutto bene), i parametri e i dati ricevuti. */
    class Answer(val code: Int, val params: IntArray, val data: ByteArray) {
        val ok: Boolean get() = code == Ptp.OK
    }

    /** Uno scambio, con l'ora; [count] quante volte di fila (le letture ogni 2 secondi). */
    class Entry(val time: Long, val text: String, var count: Int = 1)

    /** «col cavo USB», «col Wi-Fi (192.168.1.23)». */
    abstract val via: String

    /** Può dare il video dal vivo: col Wi-Fi no, sarebbe troppo lento. */
    open val video: Boolean get() = false

    /** Ogni scambio, per il rapporto. */
    val log = ArrayList<Entry>()

    fun lines(n: Int): List<String> = synchronized(log) {
        log.takeLast(n).map { "${clock(it.time)} ${it.text}${if (it.count > 1) " ×${it.count}" else ""}" }
    }

    /**
     * Una transazione: il comando, i dati da mandare se ci sono ([send]), poi i dati che arrivano e la risposta.
     */
    abstract fun call(code: Int, vararg params: Int, send: ByteArray? = null, timeout: Int = 5000): Answer

    /** Annota lo scambio; le letture ripetute (ogni 2 secondi) diventano una riga sola: «… ×12». */
    protected fun record(code: Int, params: IntArray, send: ByteArray?, answer: Answer) {
        // i fotogrammi dal vivo sono tanti al secondo e coprirebbero tutto il resto: li conta la Sony ([Sony.liveReport])
        if (params.firstOrNull() == Ptp.LIVE_VIEW || code == Ptp.SCREEN) return
        val name = Ptp.opNames[code] ?: Ptp.hex(code)
        val line = "$name${if (params.isEmpty()) "" else params.joinToString(", ", "(", ")") { Ptp.hex(it) }}" +
            "${if (send != null) " [" + send.joinToString(" ") { "%02X".format(it) } + "]" else ""} → " +
            "${Ptp.hex(answer.code)}${if (answer.data.isNotEmpty()) " · ${answer.data.size} byte" else ""}"
        synchronized(log) {
            val last = log.lastOrNull()
            if (last != null && last.text == line) last.count++ else log += Entry(System.currentTimeMillis(), line)
            if (log.size > 200) log.subList(0, log.size - 200).clear()
        }
    }
}

/** «18:41:03» */
fun clock(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let {
        "%02d:%02d:%02d".format(it.hour, it.minute, it.second)
    }
