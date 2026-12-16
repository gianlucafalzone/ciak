package app.ciak

/**
 * Una sessione con la Sony col cavo. In «Remoto PC» si fa la stretta di mano Sony (SDIOConnect 1, 2, info
 * estese, 3) e si leggono le impostazioni; in «MTP» si leggono le clip da PRIVATE/M4ROOT/CLIP.
 * Va usata fuori dal thread principale.
 */
class Sony(val camera: PtpLink, private val newer: Boolean = true) {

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
    /**
     * Il secondo elenco: i comandi di SetControlDeviceB. Col protocollo 200 ci sono anche diaframma, tempo, ISO e
     * compensazione, che allora si cambiano «a scatti» come una ghiera; col 300 solo i pulsanti.
     */
    var steps: List<Int> = emptyList()
        private set
    val notes = ArrayList<String>()

    /** Un'impostazione cambiata fra due letture: serve a scoprire i codici (es. quale dice «sta registrando»). */
    class Change(val time: Long, val code: Int, val from: Long, val to: Long, val note: String = "")
    private val changes = ArrayList<Change>()

    /** I cambi letti finora (si leggono da un altro filo). */
    fun changeList(): List<Change> = synchronized(changes) { changes.toList() }

    /** Un segno fra i cambi («ora metto XAVC S HD»): nel rapporto si vede cosa ha fatto cambiare cosa. */
    fun mark(note: String) = synchronized(changes) { changes += Change(System.currentTimeMillis(), 0, 0, 0, note) }

    fun start() {
        val open = camera.call(Ptp.OPEN_SESSION, 1)
        if (!open.ok && open.code != Ptp.SESSION_ALREADY_OPEN)
            throw PtpLink.Failure("La fotocamera non apre la sessione (${Ptp.hex(open.code)}).")
        val answer = camera.call(Ptp.GET_DEVICE_INFO)
        if (!answer.ok) throw PtpLink.Failure("La fotocamera non dice chi è (${Ptp.hex(answer.code)}).")
        info = Ptp.deviceInfo(answer.data)
        if (info.sonyRemote) handshake()
    }

    private fun handshake() {
        val one = camera.call(Ptp.SONY_CONNECT, 1, 0, 0)
        val two = camera.call(Ptp.SONY_CONNECT, 2, 0, 0)
        // la A7 IV col 300 (0x12C) dà 333 impostazioni, col 200 (0xC8) 25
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
                    val before = props.associate { it.code to it.value }
                    val now = System.currentTimeMillis()
                    if (before.isNotEmpty()) synchronized(changes) {
                        for (q in list) {
                            val old = before[q.code] ?: continue
                            if (old != q.value) changes += Change(now, q.code, old, q.value)
                        }
                        if (changes.size > 400) changes.subList(0, changes.size - 400).clear()
                    }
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

    // ---- la messa a fuoco su un punto

    /** Com'è andata: FOUND e FAILED lo dice la fotocamera; UNKNOWN se non lo dice (in video, con l'AF continuo). */
    enum class Focus { FOUND, FAILED, UNKNOWN }

    /** C'è qualcosa da rimettere com'era: il tocco da annullare, o l'area di messa a fuoco cambiata. */
    val focusHeld: Boolean get() = touching || areaBefore != null
    @Volatile private var touching = false
    /** L'area che c'era prima che l'app la mettesse su uno spot, e quella messa. */
    @Volatile private var areaBefore: Long? = null
    private var areaSet = 0L
    /** La mezza pressione è giù: va sempre lasciata. */
    private var halfDown = false
    private var focusStart = 0L
    private var focusSeen: Long? = null
    /** L'area è su tutta l'immagine e non si può cambiare da qui. */
    @Volatile var areaStuck = false
        private set
    /** I tocchi, passo per passo, per il rapporto. */
    private val touches = ArrayList<String>()

    private fun trace(text: String, new: Boolean = false) = synchronized(touches) {
        if (new || touches.isEmpty()) touches += clock(System.currentTimeMillis()) + " " + text
        else touches[touches.size - 1] += " · $text"
        if (touches.size > 12) touches.removeAt(0)
    }

    private fun short(code: Int): String = prop(code)?.let { Ptp.hex(it.value.toInt(), 2) } ?: "manca"

    /**
     * Mette a fuoco un punto dell'inquadratura ([x] e [y] da 0 a 1), poi si guarda com'è andata con [focusCheck].
     * La fotocamera risponde OK anche ai comandi che ignora, quindi si usa il tocco solo se dice che è pronto e si
     * guarda se l'ha preso; se no si sposta il riquadro AF, che vuole un'area che si può spostare. In foto
     * l'autofocus parte con la mezza pressione, come col dito sul pulsante.
     */
    fun focusAt(x: Float, y: Float, photo: Boolean): Int {
        focusStop()
        areaStuck = false
        val value = Ptp.value(6, Ptp.point(x, y))
        trace("%d%% %d%%%s pronto=%s attivo=%s area=%s".format((x * 100).toInt(), (y * 100).toInt(), if (photo) " foto" else " video",
            short(Ptp.TOUCH_READY), short(Ptp.TOUCH_ACTIVE), short(Ptp.FOCUS_AREA)), new = true)
        if (prop(Ptp.TOUCH_ACTIVE)?.value == 1L) {
            cancelTouch()
            readProps()
        }
        touching = false
        var answer = 0
        if (prop(Ptp.TOUCH_READY)?.value == 1L) {
            answer = camera.call(Ptp.SONY_SET_B, Ptp.SONY_TOUCH, send = value).code
            if (answer == Ptp.OK) for (attempt in 0 until 3) {
                Thread.sleep(100)
                readProps()
                touching = prop(Ptp.TOUCH_ACTIVE)?.value == 1L
                if (touching) break
            }
            trace("tocco ${Ptp.hex(answer)} ${if (touching) "preso" else "ignorato"}")
        }
        if (!touching) {
            spotArea()
            if (areaStuck) trace("l'area non si sposta")
            answer = camera.call(Ptp.SONY_SET_B, Ptp.SONY_AF_AREA, send = value).code
            trace("riquadro ${Ptp.hex(answer)}")
        }
        if (answer != Ptp.OK) return answer
        if (photo) {
            halfDown = true
            val half = button(Ptp.SONY_HALF_PRESS, 2)
            if (half != Ptp.OK) halfDown = false
            trace("mezza pressione ${Ptp.hex(half)}")
        }
        focusStart = System.currentTimeMillis()
        focusSeen = null
        return answer
    }

    /** Con l'area su tutta l'immagine (o al centro) il riquadro non si sposta: si mette uno spot, dello stesso tipo. */
    private fun spotArea() {
        val area = prop(Ptp.FOCUS_AREA) ?: return
        if (area.value !in Ptp.FIXED_AREAS) return
        val wanted = if (area.value > 0x200) listOf(0x205L, 0x206L, 0x204L, 0x102L) else listOf(0x102L, 0x103L, 0x101L)
        val spot = wanted.firstOrNull { it in area.choices }
        val answer = if (spot != null && area.writable) set(area, spot) else 0
        if (spot == null || answer != Ptp.OK) {
            areaStuck = true
            return
        }
        for (attempt in 0 until 10) {
            Thread.sleep(80)
            readProps()
            if (prop(Ptp.FOCUS_AREA)?.value == spot) break
        }
        areaStuck = prop(Ptp.FOCUS_AREA)?.value != spot
        if (!areaStuck) {
            if (areaBefore == null) areaBefore = area.value
            areaSet = spot
        }
        trace("area ${Ptp.hex(area.value.toInt(), 2)}→${short(Ptp.FOCUS_AREA)}")
    }

    /** Da richiamare ogni tanto dopo [focusAt]: null finché la fotocamera sta cercando, al massimo due secondi. */
    fun focusCheck(): Focus? {
        readProps()
        val now = prop(Ptp.FOCUS_FOUND)?.value
        val time = System.currentTimeMillis() - focusStart
        if (now != focusSeen) trace("fuoco=${now ?: "manca"}")
        focusSeen = now
        val end = when {
            now == 2L || now == 6L -> Focus.FOUND
            halfDown && now == 3L -> Focus.FAILED
            time < 2000 -> return null
            halfDown && now != null || now == 3L || now == 7L -> Focus.FAILED
            else -> Focus.UNKNOWN
        }
        trace("$end in $time ms")
        focusStop()
        return end
    }

    /** Lascia la mezza pressione, se è giù. */
    fun focusStop() {
        if (!halfDown) return
        halfDown = false
        button(Ptp.SONY_HALF_PRESS, 1)
    }

    private fun cancelTouch(): Int {
        val answer = button(Ptp.SONY_TOUCH_CANCEL, 2)
        Thread.sleep(50)
        button(Ptp.SONY_TOUCH_CANCEL, 1)
        Thread.sleep(50)
        return answer
    }

    /** Torna alla messa a fuoco di prima del tocco. */
    fun focusFree(): Int {
        focusStop()
        var answer = Ptp.OK
        if (touching) answer = cancelTouch()
        touching = false
        val before = areaBefore
        areaBefore = null
        // se intanto l'area è stata cambiata sulla fotocamera, si lascia quella
        val area = prop(Ptp.FOCUS_AREA)
        if (before != null && area != null && area.value == areaSet) answer = set(area, before)
        trace("tolto ${Ptp.hex(answer)}")
        return answer
    }

    // ---- l'ingranditore della fotocamera

    /** Quanto può ingrandire la fotocamera, in decimi (59 = 5,9 volte); vuoto se da qui non si può. */
    val zooms: List<Int> get() = prop(Ptp.MAGNIFIER)?.takeIf { it.writable && it.enabled }?.choices.orEmpty()
        .map { (it ushr 32).toInt() }.filter { it in 11..500 }.distinct().sorted()
    /** Quanto sta ingrandendo adesso, in decimi. */
    val zoomNow: Int get() = ((prop(Ptp.MAGNIFIER)?.value ?: 0L) ushr 32).toInt()
    /** L'ha ingrandita l'app: chiudendo si rimette com'era. */
    private var magnified = false

    /** Ingrandisce [tenths] decimi attorno a un punto (da 0 a 1); 0 = torna all'immagine intera. */
    fun zoom(tenths: Int, x: Float, y: Float): Int {
        val p = prop(Ptp.MAGNIFIER) ?: return 0
        val all = p.choices.minOfOrNull { (it ushr 32).toInt() } ?: 10
        val answer = set(p, Ptp.magnifier(if (tenths == 0) all else tenths, x, y))
        if (answer == Ptp.OK) magnified = tenths != 0
        trace("zoom Sony $tenths a %d%% %d%% → %s".format((x * 100).toInt(), (y * 100).toInt(), Ptp.hex(answer)), new = true)
        return answer
    }

    private fun focusReport(): String {
        val lines = synchronized(touches) { touches.toList() }
        if (lines.isEmpty() && liveCount == 0) return ""
        fun hex(v: Long) = "0x" + java.lang.Long.toHexString(v).uppercase()
        fun state(codes: List<Int>) = codes.joinToString("\n") { code ->
            val p = prop(code)
            Ptp.hex(code) + if (p == null) " manca" else "${if (p.writable) "*" else ""}=${hex(p.value)}" +
                (if (p.enabled) "" else " spenta") +
                (if (p.choices.isEmpty()) "" else p.choices.joinToString(" ", " [", "]") { hex(it) })
        } + "\n"
        return "\nFuoco e zoom:\n" + lines.joinToString("") { it + "\n" } +
            state(listOf(0xD047, 0xD283, 0xE083, Ptp.TOUCH_READY, Ptp.TOUCH_ACTIVE, Ptp.FOCUS_AREA, Ptp.FOCUS_FOUND)) +
            // l'ingranditore: stato, quanto, dove, quanto dura; e la qualità dell'immagine dal vivo
            state(listOf(Ptp.MAGNIFIER, 0xD22D, 0xD22F, 0xD230, Ptp.MAGNIFIER_TIME, 0xD26A)) +
            // la mappa della messa a fuoco, e se lo schermo della fotocamera arriva
            state(listOf(Ptp.FOCUS_MAP, Ptp.MAGNIFIER_AF, Ptp.MAGNIFIER_START)) +
            "Schermo della fotocamera: $screenCount arrivati${if (screenSize.isEmpty()) "" else " ($screenSize)"}" +
            "${if (screenProblem.isEmpty()) "" else ", problema: $screenProblem"}\n" +
            // il suono: registrazione, indicatore sullo schermo, livelli; 0x9238 è l'immagine delle scritte sullo schermo
            "Suono, 0x9238 ${if (this::info.isInitialized && 0x9238 in info.operations) "sì" else "no"}:\n" +
            state(listOf(0xD0D2, 0xD172, 0xE050, 0xE04C, 0xE04D, Ptp.SCREEN_MODE))
    }

    // ---- l'immagine dal vivo

    /** Un fotogramma: il JPEG comincia a [start]. */
    class LiveImage(val data: ByteArray, val start: Int)

    private var liveReady = false
    @Volatile private var liveCount = 0
    @Volatile private var liveSize = 0
    @Volatile private var liveMissed = 0
    /** L'inizio dei dati che stanno accanto al JPEG: forse ci sono i riquadri del fuoco, per il rapporto. */
    @Volatile private var liveExtra: ByteArray? = null
    /** Cosa ha risposto l'ultima volta che il fotogramma non è arrivato. */
    @Volatile var liveProblem = ""
        private set

    private fun noImage(problem: String): LiveImage? {
        liveMissed++
        liveProblem = problem
        return null
    }

    /** Il fotogramma di adesso; null se la fotocamera non ce l'ha (appena accesa, o chiesto troppo presto). */
    fun liveImage(): LiveImage? {
        if (!liveReady) {
            // come libgphoto2: prima si chiede se c'è, all'inizio può metterci un secondo
            val there = camera.call(Ptp.GET_OBJECT_INFO, Ptp.LIVE_VIEW, timeout = 2000)
            if (there.code == Ptp.INVALID_HANDLE) return noImage(Ptp.hex(there.code))
        }
        val a = camera.call(Ptp.GET_OBJECT, Ptp.LIVE_VIEW, timeout = 2000)
        liveReady = a.ok
        if (!a.ok) return noImage(Ptp.hex(a.code))
        val start = Ptp.jpegStart(a.data)
        if (start < 0) return noImage("${a.data.size} byte senza JPEG: " + a.data.take(24).joinToString(" ") { "%02X".format(it) })
        liveCount++
        liveSize = a.data.size
        if (start >= 16) {
            val r = Ptp.Reader(a.data, 8)
            val from = r.u32()
            val size = r.u32()
            liveExtra = if (size > 0 && from + size <= a.data.size)
                a.data.copyOfRange(from.toInt(), (from + minOf(size, 112L)).toInt()) else null
        }
        return LiveImage(a.data, start)
    }

    // ---- lo schermo della fotocamera: le scritte e la mappa della messa a fuoco, su fondo trasparente

    /** L'ha acceso l'app: finito, si rimette com'era. */
    private var screenSet = false
    private var screenMissed = 0
    @Volatile private var screenCount = 0
    @Volatile private var screenProblem = ""
    /** Quanto è grande l'ultimo, per il rapporto. */
    @Volatile var screenSize = ""
    /** Non arriva: non si chiede più, finché non si passa da [screenOff]. */
    @Volatile var screenLost = false
        private set

    /** Lo schermo di adesso; null se non c'è ancora o non si può avere (allora [screenLost]). */
    fun screenImage(): LiveImage? {
        if (screenLost) return null
        if (!screenSet) {
            val mode = prop(Ptp.SCREEN_MODE) ?: return noScreen("manca 0xD207", forGood = true)
            if (mode.value != 1L) {
                val answer = set(mode, 1)
                if (answer != Ptp.OK) return noScreen("non si accende, ${Ptp.hex(answer)}")
                screenSet = true
            }
        }
        val a = try {
            camera.call(Ptp.SCREEN, timeout = 2000)
        } catch (e: Exception) {
            return noScreen(e.message ?: e.javaClass.simpleName, forGood = true)
        }
        if (!a.ok) return noScreen(Ptp.hex(a.code))
        if (a.data.size < 16) return noScreen("${a.data.size} byte")
        val r = Ptp.Reader(a.data)
        val from = r.u32()
        val size = r.u32()
        if (size == 0L || from + size > a.data.size) return noScreen("vuoto, ${a.data.size} byte")
        screenMissed = 0
        screenCount++
        return LiveImage(a.data, from.toInt())
    }

    /** Appena acceso può non essere pronto: si lascia perdere dopo otto volte di fila. */
    fun noScreen(problem: String, forGood: Boolean = false): LiveImage? {
        screenProblem = problem
        if (++screenMissed >= 8 || forGood) screenLost = true
        return null
    }

    fun screenOff() {
        screenMissed = 0
        screenLost = false
        if (!screenSet) return
        screenSet = false
        prop(Ptp.SCREEN_MODE)?.let { set(it, 0) }
    }

    /** L'immagine dal vivo nel rapporto, se è stata accesa. */
    private fun liveReport(): String = if (liveCount == 0 && liveMissed == 0) "" else
        "\nDal vivo: $liveCount fotogrammi" + (if (liveCount > 0) " (l'ultimo $liveSize byte)" else "") +
            (if (liveMissed > 0) ", $liveMissed non arrivati (l'ultimo: $liveProblem)" else "") + "\n" +
            (liveExtra?.let { e -> "Accanto al JPEG: " + e.joinToString("") { "%02X".format(it) } + "\n" } ?: "")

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
        if (!ids.ok) throw PtpLink.Failure("La fotocamera non mostra le schede (${Ptp.hex(ids.code)}): è in «MTP»?")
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
        runCatching { focusStop() }
        runCatching { if (magnified) zoom(0, 0.5f, 0.5f) }
        runCatching { screenOff() }
        runCatching { camera.call(Ptp.CLOSE_SESSION) }
        camera.close()
    }

    /**
     * Tutto quello che si è visto, da mandare a chi sviluppa l'app (senza il numero di serie). Corto, perché passa
     * per WhatsApp: prima le prove (gli scambi e cosa è cambiato, con l'ora), poi le impostazioni in breve.
     */
    fun report(): String = buildString {
        append("Fotocamera: ").append(info.manufacturer).append(' ').append(info.model).append(", versione ").append(info.version)
            .append(", ").append(camera.via).append('\n')
        append("Remoto PC: ").append(if (remote) "sì" else "no").append(", protocollo Sony ").append(protocol)
            .append(", ").append(props.size).append(" impostazioni lette, ").append(declared.size).append(" dichiarate\n")
        if (notes.isNotEmpty()) append("Note: ").append(notes.joinToString(" · ")).append('\n')
        // prima le prove: se il messaggio si taglia, si perde la fine
        append(trial())

        val known = props.filter { Ptp.propNames.containsKey(it.code) }
        if (known.isNotEmpty()) {
            append("\nAdesso:\n")
            known.forEach { p ->
                append(Ptp.propNames[p.code]).append(" (").append(Ptp.hex(p.code)).append(if (!p.writable) " r" else if (p.enabled) " rw" else " rw, adesso bloccata")
                    .append(if (p.code in steps) " a scatti" else "").append("): ").append(Ptp.format(p))
                if (p.choices.isNotEmpty()) append(" [").append(p.choices.take(10).joinToString(" ") { Ptp.hex(it.toInt(), 2) })
                    .append(if (p.choices.size > 10) " …" else "").append(']')
                append('\n')
            }
        }
        if (steps.isNotEmpty()) append("\nComandi B: ").append(steps.joinToString(" ") { (it and 0xFFFF).toString(16).uppercase() }).append('\n')

        if (props.isNotEmpty()) {
            append("\nTutte (codice=valore, * = modificabile):\n")
            props.chunked(6).forEach { line ->
                append(line.joinToString("  ") { p ->
                    (p.code and 0xFFFF).toString(16).uppercase() + (if (p.writable) "*" else "") + "=" +
                        (if (p.type == 0xFFFF) "\"" + p.text.take(16) + "\"" else java.lang.Long.toHexString(p.value).uppercase())
                }).append('\n')
            }
        }
        append("\nOperazioni: ").append(info.operations.joinToString(" ") { (it and 0xFFFF).toString(16).uppercase() }).append('\n')
    }

    /** Le prove: cosa è cambiato e gli scambi, con l'ora (restano nel rapporto anche dopo aver ricollegato). */
    fun trial(): String = buildString {
        append(liveReport())
        append(focusReport())
        val lines = moments(changeList())
        if (lines.isNotEmpty()) {
            append("\nCambiate (ora, codice prima→dopo, in esadecimale; senza i numeri che cambiano da soli):\n")
            lines.takeLast(45).forEach { append(it).append('\n') }
        }
        append("\nScambi:\n").append(camera.lines(25).joinToString("\n")).append('\n')
    }

    companion object {
        /**
         * Numeri che cambiano da soli (esposizione misurata, batteria, secondi di registrazione, spazio, menu
         * aperto): nei cambi coprirebbero quelli che contano.
         */
        val noisy = setOf(Ptp.MEASURED, 0xD218, 0xD261, 0xD24A, 0xD249, 0xD20C)

        private fun short(v: Long) = Integer.toHexString(v.toInt()).uppercase()

        /** I cambi raccolti per momento, una riga per lettura: «20:11:47 D286 6→4 · D0D0 6→4»; i segni a parte. */
        fun moments(list: List<Change>, names: Boolean = false): List<String> {
            val out = ArrayList<String>()
            var time = -1L
            val parts = ArrayList<String>()
            fun flush() {
                if (parts.isNotEmpty()) out += clock(time) + " " + parts.joinToString(" · ")
                parts.clear()
            }
            for (c in list) {
                if (c.note.isNotEmpty()) {
                    flush(); time = -1
                    out += "── ${clock(c.time)} ${c.note} ──"
                    continue
                }
                if (c.code in noisy) continue
                if (c.time != time) { flush(); time = c.time }
                val label = if (names) Ptp.propNames[c.code] ?: short(c.code.toLong()) else short(c.code.toLong())
                parts += if (names) "$label ${Ptp.format(c.code, c.from)}→${Ptp.format(c.code, c.to)}"
                         else "$label ${short(c.from)}→${short(c.to)}"
            }
            flush()
            return out
        }
    }
}