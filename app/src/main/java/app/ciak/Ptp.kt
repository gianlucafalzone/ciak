package app.ciak

import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Il PTP, la lingua delle fotocamere col cavo USB (lo standard ISO 15740), con le aggiunte Sony per il comando da
 * computer («Remoto PC») come le usa libgphoto2. Qui solo i pacchetti, senza Android: si prova nei test.
 */
object Ptp {
    // tipi di pacchetto
    const val COMMAND = 1
    const val DATA = 2
    const val RESPONSE = 3
    const val EVENT = 4

    // operazioni standard
    const val GET_DEVICE_INFO = 0x1001
    const val OPEN_SESSION = 0x1002
    const val CLOSE_SESSION = 0x1003
    const val GET_STORAGE_IDS = 0x1004
    const val GET_STORAGE_INFO = 0x1005
    const val GET_OBJECT_HANDLES = 0x1007
    const val GET_OBJECT_INFO = 0x1008
    const val GET_OBJECT = 0x1009

    // risposte
    const val OK = 0x2001
    const val SESSION_ALREADY_OPEN = 0x201E
    const val DEVICE_BUSY = 0x2019

    // Sony «Remoto PC» (SDIO)
    const val SONY_CONNECT = 0x9201
    const val SONY_EXT_INFO = 0x9202
    const val SONY_SET_A = 0x9205
    const val SONY_SET_B = 0x9207
    const val SONY_ALL_PROPS = 0x9209

    // i «pulsanti» Sony (SET_B, valore 2 = premuto, 1 = lasciato)
    const val SONY_HALF_PRESS = 0xD2C1
    const val SONY_SHUTTER = 0xD2C2
    const val SONY_MOVIE = 0xD2C8
    /** Il tocco sullo schermo, da lontano: la fotocamera fa come se si toccasse il suo. */
    const val SONY_TOUCH = 0xD2E4
    const val SONY_TOUCH_CANCEL = 0xD2E5
    /** Dove sta il riquadro della messa a fuoco (con l'area «Spot»). */
    const val SONY_AF_AREA = 0xD2DC

    // le impostazioni che dicono se quei comandi servono a qualcosa: la fotocamera risponde OK anche quando li ignora
    /** 1 = il tocco da lontano si può usare adesso. */
    const val TOUCH_READY = 0xD284
    /** 1 = c'è un tocco da annullare, cioè l'ultimo è stato preso. */
    const val TOUCH_ACTIVE = 0xD285
    const val FOCUS_AREA = 0xD22C
    /** L'ingranditore per mettere a fuoco a mano: un numero solo con quanto (in decimi) e dove, vedi [magnifier]. */
    const val MAGNIFIER = 0xD254
    /** Ripresa APS-C/Super 35 (1 no, 2 sì, 3 auto) e se adesso ritaglia davvero (2 sì), che si legge soltanto. */
    const val SUPER35 = 0xD1C7
    const val CROPPING = 0xD219
    /** Assistenza visualizzazione gamma (1 no, 2 sì): il Log si vede coi colori normali, il file resta Log. */
    const val GAMMA = 0xD1FE
    const val GAMMA_TYPE = 0xD1FF
    /** L'esposizione misurata, in millesimi di stop (il «M.M.» della Sony), vedi [Exposure]. */
    const val MEASURED = 0xD1B5
    /** L'impostazione di registrazione: quanti megabit, il colore (4:2:2 o 4:2:0) e i bit. */
    const val RECORDING = 0xD242
    /** Mappa messa a fuoco (1 no, 2 sì): puntini freddi su quello che è dietro il fuoco, caldi su quello che è davanti. Solo in video. */
    const val FOCUS_MAP = 0xD1B9
    // le altre voci di «Assist. mes. a fuo.» che si cambiano da fuori: quanto dura l'ingranditore, l'AF mentre ingrandisce, da quanto parte (foto)
    const val MAGNIFIER_TIME = 0xD17B
    const val MAGNIFIER_AF = 0xD1BA
    const val MAGNIFIER_START = 0xD1BD
    /** Lo schermo della fotocamera senza l'immagine: un PNG trasparente con le scritte; prima va acceso con [SCREEN_MODE] = 1. */
    const val SCREEN = 0x9238
    const val SCREEN_MODE = 0xD207
    /** 1 = niente; 2 (AF-S) e 6 (AF-C) = a fuoco; 3 e 7 = non a fuoco; 5 = sta cercando. */
    const val FOCUS_FOUND = 0xD213
    /** Le aree che non si spostano: ampia e centro, anche con l'inseguimento. */
    val FIXED_AREAS = setOf(0x01L, 0x03L, 0x201L, 0x203L)

    /** L'immagine dal vivo: un «oggetto» con questo numero fisso, che a ogni lettura dà il fotogramma di adesso. */
    const val LIVE_VIEW = 0xFFFFC002.toInt()
    const val INVALID_HANDLE = 0x2009

    const val VENDOR_SONY = 0x11
    const val VENDOR_MICROSOFT = 0x6

    fun hex(v: Int, digits: Int = 4): String = "0x" + Integer.toHexString(v).uppercase(Locale.ROOT).padStart(digits, '0')

    private fun le32(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF); out.write(v ushr 8 and 0xFF); out.write(v ushr 16 and 0xFF); out.write(v ushr 24 and 0xFF)
    }

    private fun le16(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF); out.write(v ushr 8 and 0xFF)
    }

    /** Un pacchetto: lunghezza, tipo, codice, numero della transazione, poi parametri o dati. */
    fun container(type: Int, code: Int, transaction: Int, params: IntArray = IntArray(0), payload: ByteArray? = null): ByteArray {
        val out = ByteArrayOutputStream()
        le32(out, 12 + params.size * 4 + (payload?.size ?: 0))
        le16(out, type)
        le16(out, code)
        le32(out, transaction)
        params.forEach { le32(out, it) }
        if (payload != null) out.write(payload)
        return out.toByteArray()
    }

    /** Un valore della misura del tipo PTP (1–2 = 8 bit, 3–4 = 16, 5–6 = 32, 7–8 = 64). */
    fun value(type: Int, v: Long): ByteArray = ByteArray(size(type).coerceAtLeast(1)) { i -> (v ushr (8 * i) and 0xFF).toByte() }

    /** Un punto dell'inquadratura ([x] e [y] da 0 a 1) come lo vuole la Sony: su una griglia di 640 × 480, x davanti. */
    fun point(x: Float, y: Float): Long =
        ((x * 640).toInt().coerceIn(0, 639).toLong() shl 16) or (y * 480).toInt().coerceIn(0, 479).toLong()

    /** L'ingranditore (come in libgphoto2): i decimi di ingrandimento nei 32 bit alti, sotto il punto. */
    fun magnifier(tenths: Int, x: Float, y: Float): Long = (tenths.toLong() shl 32) or point(x, y)

    fun u16(value: Int): ByteArray = byteArrayOf((value and 0xFF).toByte(), (value ushr 8 and 0xFF).toByte())

    /** Legge i numeri «little endian» e le stringhe PTP (lunghezza in caratteri, poi UTF-16). */
    class Reader(val b: ByteArray, var pos: Int = 0) {
        val left: Int get() = b.size - pos
        fun u8(): Int = b[pos++].toInt() and 0xFF
        fun u16(): Int = u8() or (u8() shl 8)
        fun u32(): Long = (u16().toLong()) or (u16().toLong() shl 16)
        fun i32(): Int = u32().toInt()
        fun u64(): Long = u32() or (u32() shl 32)
        fun string(): String {
            val n = u8()
            if (n == 0) return ""
            val chars = CharArray(n) { u16().toChar() }
            return String(chars).trimEnd('\u0000')
        }
        fun u16s(): List<Int> = List(u32().toInt().coerceIn(0, left / 2)) { u16() }
        fun u32s(): List<Long> = List(u32().toInt().coerceIn(0, left / 4)) { u32() }
    }

    /** Il pacchetto ricevuto, già diviso. */
    class Packet(val type: Int, val code: Int, val transaction: Int, val payload: ByteArray) {
        fun params(): IntArray {
            val r = Reader(payload)
            return IntArray(payload.size / 4) { r.i32() }
        }
    }

    fun packet(bytes: ByteArray, length: Int = bytes.size): Packet {
        val r = Reader(bytes)
        val size = r.u32().toInt().coerceAtMost(length)
        val type = r.u16()
        val code = r.u16()
        val transaction = r.i32()
        return Packet(type, code, transaction, bytes.copyOfRange(12, size.coerceAtLeast(12)))
    }

    data class DeviceInfo(
        val standard: Int,
        val vendor: Long,
        val vendorVersion: Int,
        val vendorDesc: String,
        val mode: Int,
        val operations: List<Int>,
        val events: List<Int>,
        val properties: List<Int>,
        val captureFormats: List<Int>,
        val imageFormats: List<Int>,
        val manufacturer: String,
        val model: String,
        val version: String,
        val serial: String,
    ) {
        /** In «Remoto PC» la Sony accetta i suoi comandi. */
        val sonyRemote: Boolean get() = SONY_CONNECT in operations
        /** In «MTP» (o PTP normale) si leggono le cartelle e i file. */
        val files: Boolean get() = GET_OBJECT_HANDLES in operations && GET_OBJECT in operations
    }

    fun deviceInfo(payload: ByteArray): DeviceInfo {
        val r = Reader(payload)
        return DeviceInfo(r.u16(), r.u32(), r.u16(), r.string(), r.u16(), r.u16s(), r.u16s(), r.u16s(), r.u16s(), r.u16s(),
            r.string(), r.string(), r.string(), r.string())
    }

    data class ObjectInfo(val storage: Long, val format: Int, val size: Long, val parent: Long, val name: String,
                          val captured: String)

    fun objectInfo(payload: ByteArray): ObjectInfo {
        val r = Reader(payload)
        val storage = r.u32()
        val format = r.u16()
        r.u16() // protezione
        val size = r.u32()
        r.u16(); r.u32(); r.u32(); r.u32() // miniatura
        r.u32(); r.u32(); r.u32() // immagine
        val parent = r.u32()
        r.u16(); r.u32(); r.u32() // cartella e sequenza
        val name = r.string()
        val captured = runCatching { r.string() }.getOrDefault("")
        return ObjectInfo(storage, format, size, parent, name, captured)
    }

    /**
     * Dove comincia il JPEG nell'immagine dal vivo (-1 se non c'è): i primi 4 byte dicono dove; se lì non c'è si
     * cerca, perché davanti ci sono altri dati (es. i riquadri della messa a fuoco).
     */
    fun jpegStart(data: ByteArray): Int {
        fun at(i: Int) = data[i] == 0xFF.toByte() && data[i + 1] == 0xD8.toByte() && data[i + 2] == 0xFF.toByte()
        if (data.size < 4) return -1
        val offset = Reader(data).u32()
        if (offset <= data.size - 3 && at(offset.toInt())) return offset.toInt()
        return (0..data.size - 3).firstOrNull { at(it) } ?: -1
    }

    /** Le cartelle si riconoscono dal formato «Association». */
    const val FORMAT_FOLDER = 0x3001

    // ---- le impostazioni Sony (GetAllExtDevicePropInfo)

    /** Un'impostazione letta: [value] numerico (anche negativo) o [text] per le stringhe. */
    data class Prop(val code: Int, val type: Int, val writable: Boolean, val enabled: Boolean, val value: Long,
                    val text: String = "", val choices: List<Long> = emptyList())

    private fun size(type: Int): Int = when (type) {
        1, 2 -> 1
        3, 4 -> 2
        5, 6 -> 4
        7, 8 -> 8
        else -> 0
    }

    private fun value(r: Reader, type: Int): Long = when (type) {
        1 -> r.u8().toByte().toLong()
        2 -> r.u8().toLong()
        3 -> r.u16().toShort().toLong()
        4 -> r.u16().toLong()
        5 -> r.i32().toLong()
        6 -> r.u32()
        7, 8 -> r.u64()
        else -> error("tipo ${hex(type)}")
    }

    private fun skipValue(r: Reader, type: Int): String {
        when {
            type == 0xFFFF -> return r.string()
            type and 0x4000 != 0 -> {
                val n = r.u32().toInt()
                val each = size(type and 0xFF)
                require(each > 0 && n >= 0 && n.toLong() * each <= r.left) { "lista ${hex(type)}" }
                r.pos += n * each
            }
            size(type) > 0 -> r.pos += size(type)
            else -> error("tipo ${hex(type)}")
        }
        return ""
    }

    private fun plausible(r: Reader): Boolean {
        if (r.left < 4) return r.left == 0
        val code = (r.b[r.pos].toInt() and 0xFF) or ((r.b[r.pos + 1].toInt() and 0xFF) shl 8)
        val type = (r.b[r.pos + 2].toInt() and 0xFF) or ((r.b[r.pos + 3].toInt() and 0xFF) shl 8)
        return (code in 0x5000..0x5FFF || code in 0xD000..0xDFFF) && (type in 1..10 || type == 0xFFFF || type in 0x4001..0x400A)
    }

    /**
     * Tutte le impostazioni: un contatore a 64 bit, poi per ognuna codice, tipo, modificabile, attiva, valore di
     * fabbrica, valore attuale e le scelte (intervallo o elenco). Le Sony più nuove hanno due elenchi di scelte: si
     * riconoscono perché dopo il primo non comincia subito un'impostazione. Si legge finché ha senso.
     */
    fun sonyProps(payload: ByteArray): List<Prop> {
        val r = Reader(payload)
        val out = ArrayList<Prop>()
        if (r.left < 8) return out
        val count = r.u64().coerceIn(0, 2000).toInt()
        try {
            repeat(count) {
                if (r.left < 6) return out
                val code = r.u16()
                val type = r.u16()
                val writable = r.u8() != 0
                val enabled = r.u8() != 0
                val numeric = type != 0xFFFF && type and 0x4000 == 0
                if (numeric) value(r, type) else skipValue(r, type)
                val current = if (numeric) value(r, type) else 0L
                val text = if (numeric) "" else skipValue(r, type)
                val form = r.u8()
                var choices = emptyList<Long>()
                when (form) {
                    1 -> if (numeric) repeat(3) { value(r, type) } else repeat(3) { skipValue(r, type) }
                    2 -> {
                        fun list(): List<Long> {
                            val n = r.u16()
                            return List(n) { if (numeric) value(r, type) else { skipValue(r, type); 0L } }
                        }
                        choices = list()
                        if (!plausible(r)) {
                            val save = r.pos
                            runCatching { choices = list() }.onFailure { r.pos = save }
                        }
                    }
                }
                out += Prop(code, type, writable, enabled, current, text, choices)
                if (!plausible(r)) return out
            }
        } catch (e: Exception) {
            // un'impostazione che non si sa leggere: si tengono quelle lette prima
        }
        return out
    }

    // ---- nomi e valori da mostrare

    val propNames = mapOf(
        0x5001 to "Batteria",
        0x5005 to "Bilanciamento del bianco",
        0x5007 to "Diaframma",
        0x500A to "Messa a fuoco",
        0x500B to "Esposimetro",
        0x500E to "Modo",
        0x5010 to "Compensazione dell'esposizione",
        0x5013 to "Scatto",
        0xD201 to "Ottimizzazione gamma dinamica",
        0xD203 to "Dimensione foto",
        0xD20D to "Tempo",
        0xD20F to "Temperatura colore",
        0xD211 to "Formato foto",
        0xD213 to "Messa a fuoco trovata",
        0xD22C to "Area di messa a fuoco",
        0xD215 to "Foto in memoria",
        0xD218 to "Batteria",
        0xD197 to "Registrazione",
        0xD23F to "Picture Profile",
        0xD241 to "Formato file",
        RECORDING to "Impostazione di registrazione",
        MEASURED to "Esposizione misurata",
        SUPER35 to "Ripresa APS-C / Super 35",
        CROPPING to "Ritaglio Super 35 in uso",
        GAMMA to "Assistenza gamma",
        FOCUS_MAP to "Mappa messa a fuoco",
        MAGNIFIER_TIME to "Durata dell'ingranditore",
        MAGNIFIER_AF to "AF nell'ingranditore",
        MAGNIFIER_START to "Ingrandimento iniziale (foto)",
        GAMMA_TYPE to "Tipo di assistenza gamma",
        0xD286 to "Fotogrammi",
        0xD0D0 to "Fotogrammi",
        0xD249 to "Foto ancora sulla scheda",
        0xD24A to "Video ancora sulla scheda (secondi)",
        0xD222 to "Dove salvare le foto",
        0xD221 to "Stato dell'immagine dal vivo",
        0xD21E to "ISO",
    )

    val opNames = mapOf(
        GET_DEVICE_INFO to "GetDeviceInfo", OPEN_SESSION to "OpenSession", CLOSE_SESSION to "CloseSession",
        GET_STORAGE_IDS to "GetStorageIDs", GET_STORAGE_INFO to "GetStorageInfo", GET_OBJECT_HANDLES to "GetObjectHandles",
        GET_OBJECT_INFO to "GetObjectInfo", GET_OBJECT to "GetObject", SONY_CONNECT to "Sony SDIOConnect",
        SONY_EXT_INFO to "Sony GetExtDeviceInfo", SONY_SET_A to "Sony SetControlDeviceA", SONY_SET_B to "Sony SetControlDeviceB",
        SONY_ALL_PROPS to "Sony GetAllExtDevicePropInfo",
    )

    private val FRAMES = mapOf(1L to "120p", 2L to "100p", 3L to "60p", 4L to "50p", 5L to "30p", 6L to "25p", 7L to "24p")

    /** Dal «Camera Control PTP 3 Reference» di Sony, in fila da 0x26: megabit, colore, bit. Prima ci sono quelli delle fotocamere vecchie. */
    private val RATES = ("600 422 10,500 422 10,400 420 10,300 422 10,280 422 10,250 422 10,240 422 10,222 422 10,200 422 10,200 420 10," +
        "200 420 8,185 422 10,150 420 10,150 420 8,140 422 10,111 422 10,100 422 10,100 420 10,100 420 8,93 422 10,89 422 10," +
        "75 420 10,60 420 8,50 422 10,50 420 10,50 420 8,45 420 10,30 420 10,25 420 8,16 420 8,520 422 10,260 422 10")
        .split(",").mapIndexed { i, text ->
            val (rate, colour, bits) = text.split(" ")
            0x26L + i to "${rate}M ${colour.toList().joinToString(":")} $bits bit"
        }.toMap() + (1L..5L).associateWith { "50M" } + (0x18L..0x25L).zip(listOf(25, 25, 16, 16, 100, 100, 60, 60, 100, 100, 100, 60, 60, 60)) { v, m -> v to "${m}M" }

    /** I valori con un nome (dai codici PTP e Sony, come in libgphoto2). */
    val valueNames: Map<Int, Map<Long, String>> = mapOf(
        0x5005 to mapOf(2L to "Auto", 4L to "Luce del giorno", 0x8011L to "Ombra", 0x8010L to "Nuvoloso", 6L to "Lampadina",
            0x8001L to "Fluorescente calda", 0x8002L to "Fluorescente fredda", 0x8003L to "Fluorescente bianca",
            0x8004L to "Fluorescente diurna", 7L to "Flash", 0x8030L to "Subacqueo", 0x8012L to "Temperatura colore",
            0x8020L to "Personale 1", 0x8021L to "Personale 2", 0x8022L to "Personale 3"),
        0x500A to mapOf(1L to "Manuale", 2L to "AF-S", 0x8004L to "AF-C", 0x8005L to "AF-A", 0x8006L to "DMF"),
        // come in libgphoto2
        0xD22C to mapOf(1L to "Ampia", 2L to "Zona", 3L to "Centro", 0x101L to "Spot S", 0x102L to "Spot M", 0x103L to "Spot L",
            0x104L to "Spot espanso", 0x201L to "Inseguimento: ampia", 0x202L to "Inseguimento: zona",
            0x203L to "Inseguimento: centro", 0x204L to "Inseguimento: spot S", 0x205L to "Inseguimento: spot M",
            0x206L to "Inseguimento: spot L", 0x207L to "Inseguimento: spot espanso"),
        0x500B to mapOf(0x8001L to "Multi", 0x8002L to "Media al centro", 0x8003L to "Media sullo schermo", 0x8004L to "Spot",
            0x8005L to "Spot grande", 0x8006L to "Alte luci"),
        0x500E to mapOf(1L to "M", 2L to "P", 3L to "A", 4L to "S", 0x8000L to "Auto", 0x8001L to "Auto",
            0x8050L to "Video P", 0x8051L to "Video A", 0x8052L to "Video S", 0x8053L to "Video M"),
        0xD201 to mapOf(1L to "Spento", 0x1FL to "Auto", 0x11L to "Livello 1", 0x12L to "Livello 2", 0x13L to "Livello 3",
            0x14L to "Livello 4", 0x15L to "Livello 5"),
        0xD211 to mapOf(1L to "3:2", 2L to "16:9", 3L to "4:3", 4L to "1:1"),
        0xD203 to mapOf(1L to "L", 2L to "M", 3L to "S"),
        0xD222 to mapOf(1L to "Solo telefono", 0x10L to "Solo fotocamera", 0x11L to "Telefono e fotocamera"),
        // la frequenza dei fotogrammi (provato sulla A7 IV: 25p = 6, 50p = 4, come nel Camera Remote SDK)
        // il formato file (provato sulla A7 IV; 3 = AVCHD dalla RX100 VII)
        0xD241 to mapOf(3L to "AVCHD", 8L to "XAVC S 4K", 9L to "XAVC S HD", 0xBL to "XAVC HS 4K",
            0xEL to "XAVC S-I 4K", 0xFL to "XAVC S-I HD"),
        // in 4K a 50p la A7 IV usa solo una parte del sensore
        CROPPING to mapOf(1L to "No", 2L to "Sì"),
        // dal «Camera Control PTP 3 Reference» di Sony, che li dà modificabili sulla A7 IV
        SUPER35 to mapOf(1L to "No", 2L to "Sì", 3L to "Auto"),
        GAMMA to mapOf(1L to "No", 2L to "Sì"),
        FOCUS_MAP to mapOf(1L to "No", 2L to "Sì"),
        MAGNIFIER_AF to mapOf(1L to "No", 2L to "Sì"),
        MAGNIFIER_TIME to mapOf(0xFFL to "Senza limite"),
        RECORDING to RATES,
        GAMMA_TYPE to mapOf(1L to "Auto", 0x302L to "S-Log2 → 709", 0x303L to "S-Log3 → 709", 0x401L to "HLG (BT.2020)", 0x402L to "HLG (709)"),
        0xD286 to FRAMES,
        0xD0D0 to FRAMES,
        // Picture Profile (provato sulla A7 IV: 0 spento, n = PPn); fra parentesi quello che c'è di fabbrica
        0xD23F to mapOf(0L to "Spento", 1L to "PP1 (Movie)", 2L to "PP2 (Still)", 3L to "PP3 (ITU709)",
            4L to "PP4 (ITU709 Pro)", 5L to "PP5 (Cine1)", 6L to "PP6 (Cine2)", 7L to "PP7 (S-Log2)",
            8L to "PP8 (S-Log3, S-Gamut3)", 9L to "PP9 (S-Log3, S-Gamut3.Cine)", 10L to "PP10 (HLG2)",
            11L to "PP11 (S-Cinetone)"),
    )

    /** Col protocollo 300 modo e scatto hanno altri dati nella parte alta (0x20003 = A): conta quella bassa. */
    /**
     * Dove sta il valore attuale fra le scelte (-1 se non c'è). In video con l'S-Log3 la A7 IV dà gli ISO con un
     * segno in più (0x10000064 = ISO 100): conta il valore.
     */
    fun position(p: Prop): Int {
        val exact = p.choices.indexOf(p.value)
        if (exact >= 0 || p.code != 0xD21E) return exact
        return p.choices.indexOfFirst { (it and 0xFFFFFF) == (p.value and 0xFFFFFF) }
    }

    fun name(code: Int, value: Long): String? =
        valueNames[code]?.let { it[value] ?: if (code == 0x500E || code == 0x5013) it[value and 0xFFFF] else null }

    fun format(p: Prop): String = when {
        p.type == 0xFFFF -> p.text
        name(p.code, p.value) != null -> name(p.code, p.value)!!
        p.code == 0x5007 -> if (p.value <= 0) "—" else "f/" + String.format(Locale.ITALIAN, "%.1f", p.value / 100.0).removeSuffix(",0")
        p.code == 0xD20D -> shutter(p.value)
        p.code == 0xD21E -> iso(p.value)
        p.code == 0x5010 -> String.format(Locale.ITALIAN, "%+.1f EV", p.value.toShort() / 1000.0)
        p.code == MEASURED -> "${Exposure.number(p.value)} (${Exposure.word(p.value)})"
        p.code == 0xD218 || p.code == 0x5001 -> if (p.value < 0) "—" else "${p.value}%"
        p.code == 0xD20F -> "${p.value} K"
        p.code == MAGNIFIER_TIME -> "${p.value} s"
        p.code == MAGNIFIER_START -> String.format(Locale.ITALIAN, "%.1f", p.value / 10.0).removeSuffix(",0") + "×"
        else -> "${p.value} (${hex(p.value.toInt(), 2)})"
    }

    /** Un interruttore della fotocamera è acceso. Il Super 35 anche quando il ritaglio ([cropping]) lo decide lei, come in 4K a 50p. */
    fun on(p: Prop, cropping: Long? = null) = p.value == 2L || (p.code == SUPER35 && cropping == 2L)

    /** Il valore in breve, sotto la sua etichetta a schermo intero: «PP8 S-Log3», «1250», «+0,3», «45 min». */
    fun brief(p: Prop): String = when (p.code) {
        0xD23F -> format(p).replace(" (", " ").substringBefore(",").removeSuffix(")")
        0xD21E -> format(p).removePrefix("ISO ")
        0x5010 -> format(p).removeSuffix(" EV")
        0x5005 -> format(p).replace("Luce del giorno", "Giorno").replace("Fluorescente", "Fluor.").replace("Temperatura colore", "Kelvin")
        RECORDING -> format(p).substringBefore(" 10 bit").substringBefore(" 8 bit")
        0xD24A -> "${p.value / 60} min"
        0xD249 -> "${p.value}"
        else -> format(p)
    }

    /** Il valore di una scelta, col nome se c'è. */
    fun format(code: Int, value: Long): String = name(code, value) ?: when (code) {
        0x5007, 0xD20D, 0xD21E, 0xD218, 0x5001, 0xD20F, 0x5010, MAGNIFIER_TIME, MAGNIFIER_START -> format(Prop(code, 0, false, true, value))
        else -> "${hex(value.toInt(), 2)}"
    }

    /** Il tempo di scatto Sony: numeratore e denominatore in 16 bit ciascuno; 0 è la posa B. */
    fun shutter(v: Long): String {
        if (v == 0L) return "Posa B"
        val n = (v ushr 16 and 0xFFFF).toInt()
        val d = (v and 0xFFFF).toInt()
        return when {
            n == 0 || d == 0 -> hex(v.toInt(), 8)
            n == 1 -> "1/$d"
            n % d == 0 -> "${n / d}″"
            else -> String.format(Locale.ITALIAN, "%.1f″", n.toDouble() / d)
        }
    }

    /** L'ISO Sony: le cifre basse sono il valore, 0xFFFFFF è Auto. */
    fun iso(v: Long): String {
        val n = v and 0xFFFFFF
        return if (n == 0xFFFFFFL) "Auto" else "ISO $n"
    }
}
