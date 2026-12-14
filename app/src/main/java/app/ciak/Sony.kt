package app.ciak

/**
 * Una sessione con la Sony col cavo. In «Remoto PC» si fa la stretta di mano Sony (SDIOConnect 1, 2, info
 * estese, 3) e si leggono le impostazioni; in «MTP» si leggono le clip da PRIVATE/M4ROOT/CLIP.
 * Va usata fuori dal thread principale.
 */
class Sony(val camera: UsbCamera, private val newer: Boolean = false) {

    lateinit var info: Ptp.DeviceInfo
        private set
    /** Pronta per i comandi Sony (Remoto PC). */
    var remote = false
        private set
    /** La versione del protocollo Sony (200, 300…), 0 se non si sa. */
    var protocol = 0
        private set
    var props: List<Ptp.Prop> = emptyList()
        private set
    /** Le impostazioni che la fotocamera dice di avere (dalle info estese). */
    var declared: List<Int> = emptyList()
        private set
    /** Quelle che si cambiano «a scatti», come una ghiera (diaframma, tempo, ISO…): il secondo elenco. */
    var steps: List<Int> = emptyList()
        private set
    val notes = ArrayList<String>()

    fun start() {
        val open = camera.call(Ptp.OPEN_SESSION, 1)
        if (!open.ok && open.code != Ptp.SESSION_ALREADY_OPEN)
            throw UsbCamera.Failure("La fotocamera non apre la sessione (${Ptp.hex(open.code)}).")
        val answer = camera.call(Ptp.GET_DEVICE_INFO)
        if (!answer.ok) throw UsbCamera.Failure("La fotocamera non dice chi è (${Ptp.hex(answer.code)}).")
        info = Ptp.deviceInfo(answer.data)
        if (info.sonyRemote) handshake()
    }

    private fun handshake() {
        val one = camera.call(Ptp.SONY_CONNECT, 1, 0, 0)
        val two = camera.call(Ptp.SONY_CONNECT, 2, 0, 0)
        // la A7 IV risponde al 200 (0xC8); il 300 (0x12C) è da provare: forse dà più impostazioni
        val versions = if (newer) listOf(0x12C, 0xC8) else listOf(0xC8, 0x12C)
        var ext = camera.call(Ptp.SONY_EXT_INFO, versions[0])
        if (!ext.ok) ext = camera.call(Ptp.SONY_EXT_INFO, versions[1])
        if (ext.ok && ext.data.size >= 2) {
            val r = Ptp.Reader(ext.data)
            protocol = r.u16()
            declared = runCatching { r.u16s() }.getOrDefault(emptyList())
            steps = runCatching { r.u16s() }.getOrDefault(emptyList())
        }
        val three = camera.call(Ptp.SONY_CONNECT, 3, 0, 0)
        if (!one.ok || !two.ok || !three.ok) notes += "Stretta di mano Sony: ${Ptp.hex(one.code)} ${Ptp.hex(two.code)} " +
            "${Ptp.hex(three.code)}"
        // la fotocamera ci mette un attimo a essere pronta
        for (attempt in 0 until 10) {
            if (readProps()) {
                remote = true
                return
            }
            Thread.sleep(300)
        }
        notes += "Le impostazioni non arrivano dopo la stretta di mano."
    }

    private var propsParams: IntArray? = null

    /** Rilegge tutte le impostazioni; false se la fotocamera non le dà. */
    fun readProps(): Boolean {
        val tries = propsParams?.let { listOf(it) } ?: listOf(IntArray(0), intArrayOf(0), intArrayOf(1))
        for (p in tries) {
            val a = camera.call(Ptp.SONY_ALL_PROPS, *p)
            if (a.ok && a.data.size > 8) {
                val list = Ptp.sonyProps(a.data)
                if (list.isNotEmpty()) {
                    propsParams = p
                    props = list
                    return true
                }
            }
        }
        return false
    }

    fun prop(code: Int): Ptp.Prop? = props.firstOrNull { it.code == code }

    /** Un «pulsante» Sony: 2 = premuto, 1 = lasciato. */
    private fun button(code: Int, value: Int): Int = camera.call(Ptp.SONY_SET_B, code, send = Ptp.u16(value)).code

    /** Un passo della «ghiera» di un'impostazione: +1 o −1 (come fa libgphoto2). */
    fun step(code: Int, up: Boolean): Int =
        camera.call(Ptp.SONY_SET_B, code, send = byteArrayOf((if (up) 1 else -1).toByte())).code

    /** Un valore scelto fra quelli che la fotocamera propone, della misura del suo tipo. */
    fun set(prop: Ptp.Prop, value: Long): Int =
        camera.call(Ptp.SONY_SET_A, prop.code, send = Ptp.value(prop.type, value)).code

    /** Avvia (o ferma) la registrazione come il pulsante rosso. Restituisce il codice della risposta. */
    fun movie(start: Boolean): Int = button(Ptp.SONY_MOVIE, if (start) 2 else 1)

    /** Una foto: mezza pressione, pressione intera, poi si lascia. */
    fun photo(): Int {
        // la foto resta sulla scheda: con «telefono e fotocamera» la Sony aspetterebbe che il telefono la prenda
        prop(0xD222)?.takeIf { it.value != 0x10L && it.writable && 0x10L in it.choices }?.let { set(it, 0x10L) }
        val half = button(Ptp.SONY_HALF_PRESS, 2)
        Thread.sleep(300)
        val full = button(Ptp.SONY_SHUTTER, 2)
        Thread.sleep(200)
        button(Ptp.SONY_SHUTTER, 1)
        button(Ptp.SONY_HALF_PRESS, 1)
        return if (half != Ptp.OK) half else full
    }

    // ---- le clip in MTP

    private fun handles(storage: Long, parent: Long): List<Long> {
        val a = camera.call(Ptp.GET_OBJECT_HANDLES, storage.toInt(), 0, parent.toInt(), timeout = 20_000)
        return if (a.ok) Ptp.Reader(a.data).u32s() else emptyList()
    }

    private fun objectInfo(handle: Long): Ptp.ObjectInfo? {
        val a = camera.call(Ptp.GET_OBJECT_INFO, handle.toInt())
        return if (a.ok) runCatching { Ptp.objectInfo(a.data) }.getOrNull() else null
    }

    /**
     * Le clip delle schede (ce ne sono due): si scende in PRIVATE › M4ROOT › CLIP e si leggono i file XML.
     * [step] dice a che punto è.
     */
    fun clips(step: (String) -> Unit): List<Clip> {
        val ids = camera.call(Ptp.GET_STORAGE_IDS)
        if (!ids.ok) throw UsbCamera.Failure("La fotocamera non mostra le schede (${Ptp.hex(ids.code)}): è in «MTP»?")
        val storages = Ptp.Reader(ids.data).u32s()
        val out = ArrayList<Clip>()
        for ((s, storage) in storages.withIndex()) {
            step("Scheda ${s + 1}: cerco le clip…")
            var parent = 0xFFFFFFFFL
            var found = true
            for (folder in listOf("PRIVATE", "M4ROOT", "CLIP")) {
                val next = handles(storage, parent).firstOrNull { h ->
                    objectInfo(h)?.name?.equals(folder, ignoreCase = true) == true
                }
                if (next == null) {
                    found = false
                    break
                }
                parent = next
            }
            if (!found) {
                notes += "Scheda ${s + 1}: nessuna cartella PRIVATE/M4ROOT/CLIP."
                continue
            }
            val files = handles(storage, parent)
            for ((i, h) in files.withIndex()) {
                val info = objectInfo(h) ?: continue
                val name = SonyXml.clipName(info.name) ?: continue
                step("Scheda ${s + 1}: clip ${i / 2 + 1} di ${(files.size + 1) / 2}")
                val data = camera.call(Ptp.GET_OBJECT, h.toInt(), timeout = 20_000)
                if (!data.ok) continue
                SonyXml.parse(name, String(data.data, Charsets.UTF_8))?.let { out += it }
            }
        }
        return out
    }

    fun close() {
        runCatching { camera.call(Ptp.CLOSE_SESSION) }
        camera.close()
    }

    /** Tutto quello che si è visto, da mandare a chi sviluppa l'app (senza il numero di serie). */
    fun report(): String = buildString {
        append("Fotocamera: ").append(info.manufacturer).append(' ').append(info.model).append(", versione ").append(info.version).append('\n')
        append("Estensione: ").append(Ptp.hex(info.vendor.toInt(), 8)).append(" v").append(info.vendorVersion)
            .append(" «").append(info.vendorDesc).append("», modo ").append(Ptp.hex(info.mode)).append('\n')
        append("Remoto PC: ").append(if (remote) "sì" else "no").append(", protocollo Sony ").append(protocol).append('\n')
        append("Operazioni: ").append(info.operations.joinToString(" ") { Ptp.hex(it) }).append('\n')
        append("Eventi: ").append(info.events.joinToString(" ") { Ptp.hex(it) }).append('\n')
        append("Proprietà: ").append(info.properties.joinToString(" ") { Ptp.hex(it) }).append('\n')
        if (declared.isNotEmpty()) append("Proprietà Sony: ").append(declared.joinToString(" ") { Ptp.hex(it) }).append('\n')
        if (steps.isNotEmpty()) append("A scatti: ").append(steps.joinToString(" ") { Ptp.hex(it) }).append('\n')
        if (props.isNotEmpty()) {
            append("\nImpostazioni (${props.size}):\n")
            props.forEach { p ->
                append(Ptp.hex(p.code)).append(" t").append(Ptp.hex(p.type)).append(if (p.writable) " rw" else " r")
                    .append(if (p.enabled) "" else " spenta").append(" = ").append(if (p.type == 0xFFFF) p.text else Ptp.hex(p.value.toInt(), 2))
                Ptp.propNames[p.code]?.let { append(" (").append(it).append(": ").append(Ptp.format(p)).append(')') }
                if (p.choices.isNotEmpty()) append(" [").append(p.choices.take(12).joinToString(" ") { Ptp.hex(it.toInt(), 2) })
                    .append(if (p.choices.size > 12) " …]" else "]")
                append('\n')
            }
        }
        if (notes.isNotEmpty()) append("\nNote:\n").append(notes.joinToString("\n")).append('\n')
        append("\nScambi:\n").append(camera.log.takeLast(60).joinToString("\n"))
    }
}
