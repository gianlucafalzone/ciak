package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/**
 * La Sony col cavo USB-C. Si apre da sola quando la si collega. In «Remoto PC» mostra le impostazioni e prova a
 * far partire la registrazione e a scattare, e col cavo fa vedere il video dal vivo; in «MTP» legge le clip. È un
 * esperimento: il rapporto in fondo dice cosa ha risposto la fotocamera.
 */
class CameraActivity : CiakActivity() {

    companion object {
        private const val PERMISSION = "app.ciak.USB_PERMISSION"
        /** Nella ghiera, al posto del codice di un'impostazione: la soglia della zebra. */
        private const val ZEBRA = -1
        /** Lo stesso per l'effetto contorno: il livello e il colore. */
        private const val PEAK = -2
        private const val PEAK_TINT = -3
        /** Gli interruttori della fotocamera, e il posto del primo nella striscia in basso. */
        private val SWITCHES = listOf(Ptp.SUPER35, Ptp.GAMMA, Ptp.FOCUS_MAP)
        private const val UNDER = 6
        private const val NO_MAP = "la Sony adesso non la cambia. Vuole un obiettivo con l'autofocus a rilevamento di fase, senza adattatori"
        /** A schermo intero la ghiera sta in piedi a sinistra, larga così (in dp). */
        private const val DIAL_WIDTH = 184
        private const val MICROPHONE = 71
        /** L'altezza della barra in fondo (in dp), e lo sfondo della schermata della fotocamera. */
        private const val NAV = 62
        private const val DECK = 0xFF070C15.toInt()
        private const val WARN = 0xFFFFA726.toInt()
        /** Ogni quanto si riscrive il tempo mentre registra, in millesimi: più spesso di un secondo, perché scatti al momento giusto. */
        private const val REC_TICK = 100L
        /** Da aprire con la fotocamera finta. */
        const val DEMO = "prova"
    }

    private lateinit var ui: Ui
    private lateinit var page: Ui.Page
    /** Nell'intestazione, accanto alla freccia: com'è collegata la fotocamera. */
    private lateinit var headerStatus: TextView
    private lateinit var recFrame: RecFrame
    private lateinit var manager: UsbManager
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private var sony: Sony? = null
    private var status = ""
    private var error = ""
    private var busy = false
    private var lastReport = ""
    private var resumed = false
    /** Il protocollo Sony 300 (0x12C): con la A7 IV dà 333 impostazioni invece di 25; il 200 resta da provare. */
    private var newer = true
    /** Le prove dei collegamenti precedenti (cambiando protocollo o ricollegando il cavo), per il rapporto. */
    private var earlier = ""

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                PERMISSION -> {
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) connect()
                    else {
                        error = "Senza il permesso Ciak non può parlare con la fotocamera."
                        render()
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (sony?.camera is UsbCamera) {
                        disconnect()
                        status = "Fotocamera scollegata."
                        render()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        manager = getSystemService(Context.USB_SERVICE) as UsbManager
        readPrefs()
        // sopra tutto, anche sopra il video a schermo intero; i tocchi passano
        recFrame = RecFrame(this, ui.color(R.color.rec))
        (window.decorView as ViewGroup).addView(recFrame, ViewGroup.LayoutParams(ui.match, ui.match))
        buildPage()
        val filter = IntentFilter().apply {
            addAction(PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        render()
        if (intent.getBooleanExtra(DEMO, false)) demo(home = true) else connect()
    }

    /** Quello che si sceglie qui o nelle Impostazioni di Ciak. */
    private fun readPrefs() {
        lens = prefs.getFloat("lens", 1f).takeIf { it in Anamorphic.LENSES } ?: 1f
        touchFocus = prefs.getBoolean("touchFocus", true)
        sound = prefs.getBoolean("sound", false) && Microphone.allowed(this)
        redFrame = prefs.getBoolean("redFrame", true)
        lines = Lines.entries.getOrElse(prefs.getInt("lines", Lines.HORIZON.ordinal)) { Lines.HORIZON }
        reticle = prefs.getBoolean("reticle", true)
        zebra = prefs.getBoolean("zebra", false)
        zebraLevel = prefs.getInt("zebraLevel", Zebra.DEFAULT)
        peak = Peaking.Mode.entries.getOrElse(prefs.getInt("contorno", Peaking.Mode.AUTO.ordinal)) { Peaking.Mode.AUTO }
        peakLevel = Peaking.Level.entries.getOrElse(prefs.getInt("contornoLivello", Peaking.Level.MID.ordinal)) { Peaking.Level.MID }
        peakTint = Peaking.Tint.entries.getOrElse(prefs.getInt("contornoColore", 0)) { Peaking.Tint.RED }
        graph = prefs.getBoolean("istogramma", true)
        deckCode = prefs.getInt("righello", 0xD21E)
    }

    /** L'intestazione, la pagina vuota e la ghiera in basso. */
    private fun buildPage() {
        headerStatus = ui.text("", 14f).apply { gravity = Gravity.END }
        val trail = ui.row()
        trail.addView(headerStatus, LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { leftMargin = ui.dp(8); rightMargin = ui.dp(8) })
        trail.addView(ui.iconButton(R.drawable.ic_settings, ui.color(R.color.ink), ui.color(R.color.selected)) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }.apply { contentDescription = "Impostazioni di Ciak" })
        page = ui.page("La Sony", "", trail = trail, wideTrail = true)
        sheet = selector(dark = false)
        addContentView(sheet.root, FrameLayout.LayoutParams(ui.match, ui.wrap, Gravity.BOTTOM))
        sheet.root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(14) + ui.bars(insets).second)
            insets
        }
    }

    /** Cambiate le scritte o il tema: la pagina si rifà qui, perché ricreando la schermata cadrebbe il collegamento. */
    override fun onLook() {
        Look.refresh(this)
        select(0)
        closeMonitor()
        buildPage()
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // dalla pagina iniziale si può tornare qui con la fotocamera ancora collegata
        val demo = intent.getBooleanExtra(DEMO, false)
        // collegata quella vera durante la prova, o toccato «Collega»: si passa a lei
        if (trying && !demo) {
            disconnect()
            status = ""
            render()
        }
        if (demo) demo(home = true)
        // la fotocamera ricollegata mentre la schermata è aperta
        else if (sony == null && !wifiMode) connect()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (pinned != null && tilt.canDetectOrientation()) tilt.enable()
        hear()
        // di ritorno dalle Impostazioni
        readPrefs()
        videoView?.squeeze = lens
        monitorView?.squeeze = lens
        paintGuides()
        paintGraph()
        renderVideo()
        sony?.let { if (it.remote) renderRec(it) }
        poll()
        frameTime = SystemClock.elapsedRealtime()
        nextFrame()
    }

    /**
     * Girando il telefono la schermata resta la stessa (il collegamento non cade): in orizzontale il video va a schermo
     * intero, in verticale si torna alla fotocamera con tutto sotto.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Look.refresh(this)
        val wide = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        videoView?.maxHeight = videoHeight()
        if (wide && deckShown && pinned != false) openMonitor(turn = false)
        else if (!wide && monitor != null && pinned != true) closeMonitor()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (flap != null) flap?.close() else if (selecting != 0) select(0) else if (panelOpen) showPanel(false) else if (zoom != Magnify.OFF) setZoom(Magnify.OFF)
        else if (monitor != null) leaveFull() else if (listTab && deck != null) showTab(false) else leave()
    }

    /** «Esci» e il tasto indietro: si torna da dove si è venuti, ma non mentre registra. */
    private fun leave() {
        if (stopFirst()) return
        if (trying && !demoFromHome) endDemo() else finish()
    }

    /**
     * Mentre registra non si esce: lo dice e propone di fermare. Se la fotocamera non risponde più si può uscire lo
     * stesso, perché non la si potrebbe fermare.
     */
    private fun stopFirst(): Boolean {
        val s = sony ?: return false
        val starting = recGuess && SystemClock.elapsedRealtime() - recPressed < 2000
        if (failures > 0 || !(recording(s) || starting)) return false
        AlertDialog.Builder(this)
            .setTitle("Stai registrando")
            .setMessage("Prima ferma la registrazione, poi puoi uscire.")
            .setPositiveButton("Ferma la registrazione") { _, _ -> if (sony === s && (recording(s) || recGuess)) toggleRec(stop = true) }
            .setNegativeButton("Continua a registrare", null)
            .show()
        return true
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        if (pinned != null) tilt.disable()
        hear()
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(receiver) }
        disconnect()
        worker.shutdown()
    }

    /** Quante volte si è riprovato a collegarsi da soli (la Sony che cambia modo USB si ripresenta un attimo dopo). */
    private var retries = 0

    private fun work(task: () -> Unit) {
        worker.execute {
            try {
                task()
            } catch (e: Exception) {
                main.post {
                    error = e.message ?: e.javaClass.simpleName
                    if (e is PtpLink.Failure && sony == null && retries < 2 && !wifiMode) {
                        retries++
                        busy = false
                        status = "Riprovo fra un attimo…"
                        render()
                        main.postDelayed({ connect() }, 2000)
                        return@post
                    }
                    if (e is PtpLink.Failure || e is java.io.IOException) {
                        sony?.let { lastReport = runCatching { it.report() }.getOrDefault(lastReport) }
                    }
                    busy = false
                    render()
                }
            }
        }
    }

    private fun connect() {
        if (busy || sony != null) return
        error = ""
        val device = UsbCamera.find(manager).firstOrNull()
        if (device == null) {
            status = ""
            render()
            return
        }
        if (!manager.hasPermission(device)) {
            status = "Chiedo il permesso di usare la fotocamera…"
            render()
            val intent = Intent(PERMISSION).setPackage(packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            manager.requestPermission(device, PendingIntent.getBroadcast(this, 0, intent, flags))
            return
        }
        open(device)
    }

    /** Si sta usando la fotocamera finta. */
    private val trying: Boolean get() = sony?.camera is DemoCamera

    /** Come se ci fosse la fotocamera, per vedere com'è fatta l'app. */
    private fun demo(home: Boolean) {
        if (busy || sony != null) return
        demoFromHome = home
        wifiMode = false
        busy = true
        error = ""
        status = "Preparo la prova…"
        render()
        work {
            begin(DemoCamera())
        }
    }

    /** La prova è partita dalla pagina iniziale: uscendo si torna lì, e non alla pagina per collegare la Sony. */
    private var demoFromHome = false

    private fun endDemo() {
        disconnect()
        status = ""
        render()
    }

    private fun open(device: UsbDevice) {
        wifiMode = false
        busy = true
        status = "Mi collego a ${device.productName ?: "la fotocamera"}…"
        render()
        work { begin(UsbCamera.open(manager, device)) }
    }

    /** Se l'ultimo tentativo è stato col Wi-Fi (allora non si riprova col cavo). */
    private var wifiMode = false

    private val prefs by lazy { getSharedPreferences("ciak", Context.MODE_PRIVATE) }

    /** Col Wi-Fi: [host] scritto a mano, o si cerca sulle reti del telefono. */
    private fun wifi(host: String? = null) {
        if (busy || sony != null) return
        wifiMode = true
        busy = true
        error = ""
        status = if (host != null) "Mi collego a $host…" else "Cerco la fotocamera sul Wi-Fi…"
        render()
        work {
            val found = host ?: WifiCamera.find(this, prefs.getString("wifi", null))
                ?: throw PtpLink.Failure("Non trovo la fotocamera sul Wi-Fi. Controlla che «Remoto PC» sia acceso col " +
                    "collegamento Wi-Fi e che telefono e fotocamera siano sulla stessa rete (o il telefono sulla rete " +
                    "DIRECT-… della fotocamera).")
            main.post { status = "Trovata a $found, mi presento…"; render() }
            val camera = WifiCamera.open(this, found)
            prefs.edit().putString("wifi", found).apply()
            begin(camera)
        }
    }

    private fun askAddress() {
        val input = android.widget.EditText(this).apply {
            hint = "es. 192.168.1.23"
            setText(prefs.getString("wifi", "") ?: "")
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        AlertDialog.Builder(this)
            .setTitle("Indirizzo della fotocamera")
            .setMessage("Lo trovi sulla fotocamera nelle informazioni del Wi-Fi (Rete › Wi-Fi › Info Wi-Fi).")
            .setView(input)
            .setPositiveButton("Collegati") { _, _ -> input.text.toString().trim().takeIf { it.isNotEmpty() }?.let { wifi(it) } }
            .setNegativeButton("Annulla", null)
            .show()
    }

    /** Il saluto alla Sony, col cavo o col Wi-Fi (nel thread di lavoro). */
    private fun begin(camera: PtpLink) {
        val s = Sony(camera, newer)
        try {
            s.start()
        } catch (e: Exception) {
            lastReport = camera.lines(60).joinToString("\n")
            camera.close()
            throw e
        }
        main.post {
            sony = s
            busy = false
            retries = 0
            failures = 0
            error = ""
            lastReport = s.report()
            status = when {
                camera is DemoCamera -> "Prova, senza fotocamera"
                s.remote -> "Collegata ${camera.via} in «Remoto PC»."
                s.info.files -> "Collegata ${camera.via} in «MTP»: si leggono le clip."
                else -> "Collegata ${camera.via}, ma la fotocamera non è né in «Remoto PC» né in «MTP»."
            }
            listTab = false
            render()
            if (deck != null) {
                if (camera is DemoCamera || prefs.getBoolean("video", true)) switchVideo(true)
                if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) openMonitor(turn = false)
            }
            poll()
        }
    }

    /** Letture andate male di fila: col Wi-Fi, dopo tre, il collegamento si considera perso. */
    private var failures = 0

    private fun disconnect() {
        val s = sony ?: return
        sony = null
        videoOn = false
        frame = null
        frameZebra = null
        frameScreen = null
        frameEdges = null
        videoError = ""
        recGuess = false
        wanted = null
        held = null
        turns = 0
        select(0)
        recFrame.visibility = View.GONE
        closeMonitor()
        stayAwake()
        // quello che si fa con la fotocamera finta non va nel rapporto
        if (s.camera is DemoCamera) lastReport = ""
        else earlier = (earlier + runCatching { "\n--- Collegamento precedente (protocollo ${s.protocol}) ---" + s.trial() }.getOrDefault("")).takeLast(6000)
        worker.execute { s.close() }
    }

    /** In «Remoto PC» le impostazioni si rileggono ogni due secondi mentre la schermata è aperta. */
    private val tick = object : Runnable {
        override fun run() {
            val s = sony
            if (!resumed || s == null || !s.remote) return
            if (!busy) worker.execute {
                val ok = runCatching { s.readProps() }.getOrDefault(false)
                main.post {
                    if (sony !== s) return@post
                    failures = if (ok) 0 else failures + 1
                    if (ok && resumed) renderLive()
                    if (failures >= 3 && s.camera is WifiCamera) {
                        disconnect()
                        status = "Collegamento Wi-Fi perso."
                        render()
                    }
                }
            }
            main.postDelayed(this, 2000)
        }
    }

    private fun poll() {
        main.removeCallbacks(tick)
        main.postDelayed(tick, 2000)
    }

    // ---- il video dal vivo (col cavo)

    private var videoOn = false
    private var videoView: LiveView? = null
    private var videoRec: RecButton? = null
    private var videoText: TextView? = null
    private var videoButton: TextView? = null
    private var videoError = ""
    /** L'ultimo fotogramma, e quando è arrivato. */
    private var frame: Bitmap? = null
    /** Dove va la zebra su quel fotogramma. */
    private var frameZebra: Bitmap? = null
    /** I contorni di quello che è nitido in quel fotogramma. */
    private var frameEdges: Bitmap? = null
    /** Lo schermo della fotocamera coi puntini della mappa, quando è arrivato, e se si è già detto che non arriva. */
    private var frameScreen: Bitmap? = null
    private var screenTime = 0L
    private var screenAsked = 0L
    private var screenTold = false
    private var frameColors: Array<FloatArray>? = null
    private var frameTime = 0L
    private var framePending = false
    /** Fotogrammi di fila finiti con un errore del cavo: dopo tre il video si spegne. */
    private var frameErrors = 0

    private val frameTick = Runnable { nextFrame() }

    /** In verticale al massimo metà dello schermo: sotto ci stanno i comandi. */
    private fun videoHeight() = resources.displayMetrics.heightPixels / 2

    /** Il video dove si tocca adesso: a schermo intero o nella schermata verticale. */
    private val aimed: LiveView? get() = monitorView ?: videoView

    /** Col Wi-Fi non c'è il video: solo la registrazione e la foto. */
    private fun shutterRow(card: LinearLayout) {
        val ink = ui.color(R.color.ink)
        val row = ui.row().apply { gravity = Gravity.CENTER }
        row.addView(View(this), LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)))
        videoRec = recButton(ink).also {
            row.addView(it, LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)).apply { leftMargin = ui.dp(34); rightMargin = ui.dp(34) })
        }
        row.addView(ui.iconButton(R.drawable.ic_camera, ink, ui.color(R.color.selected), 52) { takePhoto() }
            .apply { contentDescription = "Scatta una foto" }, LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)))
        card.addView(row, ui.lp(top = 4, bottom = 8))
    }

    private fun takePhoto() = command("Scattata") { it.photo() }

    /** Il pulsante del video: la scelta vale anche per la volta dopo. */
    private fun toggleVideo() {
        prefs.edit().putBoolean("video", !videoOn).apply()
        switchVideo(!videoOn)
    }

    private fun switchVideo(on: Boolean) {
        setZoom(Magnify.OFF)
        videoOn = on
        videoError = ""
        frame = null
        frameZebra = null
        frameScreen = null
        frameEdges = null
        frameColors = null
        frameErrors = 0
        frameTime = SystemClock.elapsedRealtime()
        renderVideo()
        paintUnder()
        nextFrame()
    }

    /** Col video acceso, o mentre registra, Android non spegne lo schermo (se non lo si è tolto nelle Impostazioni). */
    private fun stayAwake() {
        val s = sony
        val on = s != null && (videoOn || recording(s)) && prefs.getBoolean("awake", true)
        if (on) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun renderVideo() {
        val picture = frame
        val late = SystemClock.elapsedRealtime() - frameTime > 3000
        val message = when {
            videoError.isNotEmpty() -> videoError
            !videoOn -> ""
            late -> "La fotocamera non manda l'immagine (${sony?.liveProblem.orEmpty().ifEmpty { "nessuna risposta" }}). " +
                "Se è aperto il menu o la riproduzione, esci; se resta così manda il rapporto (in Valori, Strumenti)."
            picture == null -> "Aspetto l'immagine…"
            else -> ""
        }
        val stripes = if (zebra) frameZebra else null
        stayAwake()
        if (monitor == null) {
            videoView?.show(picture, stripes, frameScreen, frameEdges)
            histogram?.show(if (graph) frameColors else null)
            videoButton?.visibility = if (videoOn) View.GONE else View.VISIBLE
            put(videoText, message.ifEmpty { if (videoOn) "" else "Il video è spento" })
            return
        }
        monitorView?.show(picture, stripes, frameScreen, frameEdges)
        monitorGraph?.show(if (graph) frameColors else null)
        put(monitorText, message.ifEmpty { if (videoOn) "" else "Video spento" })
    }

    // ---- in verticale: la fotocamera sta tutta in una schermata, e sotto c'è la barra per passare al resto

    /** La schermata della fotocamera: tempo, video, registrazione, valori, icone e righello. Scura nei due temi. */
    private var deck: View? = null
    private var nav: View? = null
    private val navItems = ArrayList<Pair<android.widget.ImageView, TextView>>()
    /** È aperta la scheda «Valori» (la pagina con tutte le impostazioni) e non la fotocamera. */
    private var listTab = false
    private val deckShown: Boolean get() = deck != null && monitor == null && !listTab

    private var deckTime: TextView? = null
    private var deckShutter: View? = null
    private var histogram: HistogramView? = null
    private var deckMeter: SoundMeter? = null
    private var deckFocus: View? = null
    private var deckZoom: TextView? = null
    private var deckRow: LinearLayout? = null
    private var deckKey = ""
    private val deckValues = LinkedHashMap<Int, TextView>()
    private val deckTools = ArrayList<Pair<android.widget.ImageView, TextView>>()
    private var deckSwitches: View? = null
    private val deckSwitch = HashMap<Int, SwitchPill>()
    private var deckSelector: Selector? = null
    /** Al posto del righello, quando quel valore non si può cambiare. */
    private var deckNote: TextView? = null
    private var deckAuto: TextView? = null
    private var deckSpace: TextView? = null
    private var deckSpaceName: TextView? = null
    private var deckBattery: TextView? = null
    private var deckBar: android.widget.ProgressBar? = null

    /** Il valore che sta sul righello. */
    private var deckCode = 0xD21E
    /** L'ultimo valore scelto a mano, per quando si toglie AUTO. */
    private val manual = HashMap<Int, Long>()

    private val onDeck = listOf(Info(0xD286, "FPS", 0.8f), Info(0xD0D0, "FPS", 0.8f), Info(0xD20D, "TEMPO", 1f), Info(0x5007, "DIAFR.", 0.95f),
        Info(0xD21E, "ISO", 1f), Info(0x5010, "COMP.", 0.95f), Info(0x5005, "WB", 1.2f), Info(0xD23F, "PROFILO", 1.35f))
    /** La seconda fila: cosa finisce sulla scheda. */
    private val onDeckBelow = listOf(Info(0xD241, "FORMATO FILE", 1f), Info(Ptp.RECORDING, "IMPOST. REGISTRAZ.", 1.2f))
    private var deckBelow: LinearLayout? = null
    private var deckExposure: ExposureMeter? = null

    private fun dropDeck() {
        flap?.close()
        for (view in listOfNotNull(deck, nav)) (view.parent as? ViewGroup)?.removeView(view)
        deck = null
        nav = null
        navItems.clear()
        videoView = null
        videoText = null
        videoButton = null
        deckTime = null
        deckShutter = null
        histogram = null
        deckMeter = null
        deckFocus = null
        deckZoom = null
        deckRow = null
        deckBelow = null
        deckExposure = null
        deckKey = ""
        deckValues.clear()
        deckTools.clear()
        deckSwitches = null
        deckSwitch.clear()
        deckSelector = null
        deckNote = null
        deckAuto = null
        deckSpace = null
        deckSpaceName = null
        deckBattery = null
        deckBar = null
    }

    private fun buildDeck() {
        val white = ui.color(R.color.on_header)
        val muted = ui.color(R.color.on_header_muted)
        val root = ui.column().apply {
            setBackgroundColor(DECK)
            isClickable = true
        }
        // in alto: a sinistra si esce, in mezzo il tempo, a destra si gira
        val top = ui.row().apply { setPadding(ui.dp(10), 0, ui.dp(10), 0) }
        val left = FrameLayout(this)
        left.addView(ui.chip("Esci", white, ui.color(R.color.on_header_chip)) { leave() }.apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(11), ui.dp(10), ui.dp(15), ui.dp(10))
            background = ui.square(ui.color(R.color.on_header_chip))
            lead(this, R.drawable.ic_close, white, 16, 5)
            contentDescription = if (trying) "Esci dalla prova" else "Esci e scollega la fotocamera"
        }, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.START or Gravity.CENTER_VERTICAL))
        top.addView(left, LinearLayout.LayoutParams(0, ui.match, 1f))
        val middleTop = ui.column().apply { gravity = Gravity.CENTER }
        deckTime = ui.text("", 22f, white, bold = true).apply {
            gravity = Gravity.CENTER
            fontFeatureSettings = "tnum"
        }.also {
            // larga sempre uguale, come a schermo intero
            middleTop.addView(it, LinearLayout.LayoutParams(kotlin.math.ceil(android.text.Layout.getDesiredWidth(bigTime(0), it.paint)).toInt() + ui.dp(4), ui.wrap))
        }
        middleTop.addView(ui.text(if (trying) "PROVA" else sony?.info?.model.orEmpty(), 10f, if (trying) WARN else muted, bold = true).apply { gravity = Gravity.CENTER })
        top.addView(middleTop, LinearLayout.LayoutParams(ui.wrap, ui.match))
        val right = FrameLayout(this)
        right.addView(turnChip("Metti in orizzontale, a schermo intero") { openMonitor(turn = true) },
            FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.END or Gravity.CENTER_VERTICAL))
        top.addView(right, LinearLayout.LayoutParams(0, ui.match, 1f))
        root.addView(top, ui.lp(height = ui.dp(60)))

        val content = ui.column()
        if (error.isNotEmpty()) content.addView(ui.text(error, 13.5f, ui.color(R.color.badge)).apply {
            setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8)) }, ui.lp())
        content.addView(deckStage(white), ui.lp())

        // se l'immagine è scura o chiara, secondo l'esposimetro della Sony
        deckExposure = ExposureMeter(this).also { content.addView(it, ui.lp(height = ui.dp(38)).apply {
            leftMargin = ui.dp(10); rightMargin = ui.dp(10); topMargin = ui.dp(8) }) }

        // l'istogramma, il pulsante e il suono
        val middle = ui.row().apply { setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10)) }
        histogram = HistogramView(this).apply { setOnClickListener { switchGraph() } }.also { middle.addView(it, LinearLayout.LayoutParams(0, ui.dp(54), 1f)) }
        val buttons = FrameLayout(this)
        videoRec = recButton(white).also { buttons.addView(it, FrameLayout.LayoutParams(ui.match, ui.match)) }
        deckShutter = ui.iconButton(R.drawable.ic_camera, DECK, white, 64) { takePhoto() }.apply {
            contentDescription = "Scatta una foto"
            visibility = View.GONE
        }.also { buttons.addView(it, FrameLayout.LayoutParams(ui.dp(64), ui.dp(64), Gravity.CENTER)) }
        // sotto il Rec, i preset: più impostazioni con un tocco
        val recColumn = ui.column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        recColumn.addView(buttons, LinearLayout.LayoutParams(ui.dp(72), ui.dp(72)))
        recColumn.addView(presetChip(icon = true), LinearLayout.LayoutParams(ui.dp(96), ui.dp(30)).apply { topMargin = ui.dp(8) })
        middle.addView(recColumn, LinearLayout.LayoutParams(ui.dp(96), ui.wrap).apply { leftMargin = ui.dp(6); rightMargin = ui.dp(6) })
        deckMeter = SoundMeter(this, compact = true).apply { setOnClickListener { switchSound() } }
            .also { middle.addView(it, LinearLayout.LayoutParams(0, ui.dp(54), 1f)) }
        content.addView(middle, ui.lp())

        // i valori: si tocca quello da cambiare, e va sul righello
        deckRow = ui.row().apply { setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(4)) }.also { content.addView(it, ui.lp()) }
        deckBelow = ui.row().apply { setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(6)) }.also { content.addView(it, ui.lp()) }

        // i tre interruttori della fotocamera: si toccano e basta
        val switches = ui.row().apply { setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(6)) }
        for (code in SWITCHES) deckSwitch[code] = switchPill(switches, code)
        deckSwitches = switches.also { content.addView(it, ui.lp()) }

        // le icone: quello che cambia solo sul telefono
        val tools = ui.row().apply { setPadding(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(6)) }
        val taps: List<() -> Unit> = listOf({ openGuides(deckTools[0].first.parent as View) }, { openAids(deckTools[1].first.parent as View) },
            nextLens, nextZoom, { toggleVideo() })
        for (tap in taps) deckTools += iconItem(tools, 22, 10f, tap)
        content.addView(tools, ui.lp())
        content.addView(deckRuler(white, muted), ui.lp())

        content.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        content.addView(deckCard(white, muted), LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = ui.dp(14)
            bottomMargin = ui.dp(14)
        })
        content.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        // con le scritte grandi o un telefono piccolo si scorre
        root.addView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content, ViewGroup.LayoutParams(ui.match, ui.wrap))
        }, LinearLayout.LayoutParams(ui.match, 0, 1f))
        root.setOnApplyWindowInsetsListener { v, insets ->
            val (above, below) = ui.bars(insets)
            v.setPadding(0, above, 0, below + ui.dp(NAV))
            insets
        }
        root.setPadding(0, 0, 0, ui.dp(NAV))

        // sopra la pagina, sotto la ghiera e lo schermo intero
        val area = findViewById<View>(android.R.id.content) as ViewGroup
        area.addView(root, 1, FrameLayout.LayoutParams(ui.match, ui.match))
        deck = root
        nav = navBar(muted).also { area.addView(it, 2, FrameLayout.LayoutParams(ui.match, ui.wrap, Gravity.BOTTOM)) }
        area.requestApplyInsets()
        showTab(listTab)
        paintGuides()
        renderVideo()
        paintPill()
        paintZoom()
        paintGraph()
        paintSwitches()
        hear()
    }

    /** Il video, largo quanto lo schermo: un tocco mette a fuoco, due dita ingrandiscono. */
    private fun deckStage(white: Int): View {
        val stage = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        videoView = LiveView(this).apply {
            maxHeight = videoHeight()
            squeeze = lens
            zoomable = true
            setOnClickListener { tapped() }
            onZoom = { pinched() }
            onDrag = { dx, dy -> dragZoom(dx, dy) }
        }.also { stage.addView(it, FrameLayout.LayoutParams(ui.match, ui.wrap)) }
        val middle = ui.column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        videoText = ui.text("", 13.5f, white).apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(20), 0, ui.dp(20), 0)
        }.also { middle.addView(it, LinearLayout.LayoutParams(ui.wrap, ui.wrap)) }
        videoButton = ui.button("Accendi il video") { toggleVideo() }
            .also { middle.addView(it, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { topMargin = ui.dp(12) }) }
        stage.addView(middle, FrameLayout.LayoutParams(ui.match, ui.wrap, Gravity.CENTER))
        deckFocus = focusChip()
        deckZoom = zoomChip()
        val pills = ui.row()
        for (pill in listOf(deckZoom, deckFocus)) pills.addView(pill, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply {
            leftMargin = ui.dp(4); rightMargin = ui.dp(4) })
        stage.addView(pills, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ui.dp(8) })
        return stage
    }

    /** Il righello col valore scelto in mezzo; a sinistra la sua icona, a destra AUTO per quelli che ce l'hanno. */
    private fun deckRuler(white: Int, muted: Int): View {
        val row = ui.row().apply { setBackgroundColor(0xFF0F1622.toInt()) }
        val icon = android.widget.ImageView(this).apply {
            imageTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.accent))
            setPadding(ui.dp(12), 0, ui.dp(12), 0)
        }
        row.addView(icon, LinearLayout.LayoutParams(ui.dp(46), ui.match))
        fun edge() = row.addView(View(this).apply { setBackgroundColor(DECK) }, LinearLayout.LayoutParams(ui.dp(1), ui.match))
        edge()
        val sel = Selector(row, icon, TextView(this), TextView(this))
        sel.dial = Dial(this, white, ui.color(R.color.accent), DECK, upright = false,
            onTurn = { turned(sel.code, it, stopped = false) },
            onSettle = { turned(sel.code, it, stopped = true); renderDial() },
            onStep = { up -> stepped(sel.code, up) }, ruler = true)
        val place = FrameLayout(this)
        place.addView(sel.dial, FrameLayout.LayoutParams(ui.match, ui.wrap))
        deckNote = ui.text("", 13.5f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(10), 0, ui.dp(10), 0)
        }.also { place.addView(it, FrameLayout.LayoutParams(ui.match, ui.match)) }
        row.addView(place, LinearLayout.LayoutParams(0, ui.dp(Dial.RULER), 1f))
        deckAuto = ui.text("AUTO", 12f, white, bold = true).apply {
            gravity = Gravity.CENTER
            setOnClickListener { toggleAuto() }
        }.also { row.addView(it, LinearLayout.LayoutParams(ui.dp(54), ui.match)) }
        deckSelector = sel
        return row
    }

    /** Quanto spazio resta sulla scheda e quanta batteria. */
    private fun deckCard(white: Int, muted: Int): View {
        val card = ui.row().apply {
            background = ui.rounded(0xFF141B27.toInt(), 10)
            setPadding(ui.dp(14), ui.dp(10), ui.dp(16), ui.dp(10))
        }
        fun icon(image: Int, left: Int) = card.addView(android.widget.ImageView(this).apply {
            setImageResource(image)
            imageTintList = android.content.res.ColorStateList.valueOf(muted)
        }, LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)).apply { leftMargin = ui.dp(left); rightMargin = ui.dp(10) })
        icon(R.drawable.ic_sd, 0)
        val space = ui.column()
        deckSpace = ui.text("", 15f, white, bold = true).also { space.addView(it) }
        deckSpaceName = ui.text("", 11f, muted).also { space.addView(it) }
        card.addView(space, LinearLayout.LayoutParams(ui.wrap, ui.wrap))
        icon(R.drawable.ic_battery, 20)
        val power = ui.column()
        deckBattery = ui.text("", 15f, white, bold = true).also { power.addView(it) }
        deckBar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.accent))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x40FFFFFF)
        }.also { power.addView(it, LinearLayout.LayoutParams(ui.dp(64), ui.dp(12))) }
        card.addView(power, LinearLayout.LayoutParams(ui.wrap, ui.wrap))
        return card
    }

    /** Un'icona con la sua scritta sotto. */
    private fun iconItem(into: LinearLayout, size: Int, text: Float, tap: () -> Unit): Pair<android.widget.ImageView, TextView> {
        val item = ui.column().apply {
            gravity = Gravity.CENTER
            setPadding(0, ui.dp(7), 0, ui.dp(5))
            setOnClickListener { tap() }
        }
        val icon = android.widget.ImageView(this)
        item.addView(icon, LinearLayout.LayoutParams(ui.dp(size), ui.dp(size)))
        val label = ui.text("", text, bold = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(7, text.toInt(), 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        item.addView(label, LinearLayout.LayoutParams(ui.match, ui.dp(17)))
        into.addView(item, LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { leftMargin = ui.dp(2); rightMargin = ui.dp(2) })
        return icon to label
    }

    private fun navBar(muted: Int): View {
        val bar = ui.row().apply {
            setBackgroundColor(0xFF04070D.toInt())
            isClickable = true
        }
        val row = ui.row().apply { setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4)) }
        val tabs = listOf<Triple<String, Int, () -> Unit>>(
            Triple("Camera", R.drawable.ic_videocam) { showTab(false) },
            Triple("Valori", R.drawable.ic_tune) { showTab(true) },
            // la fotocamera resta collegata sotto: da lì «Collega» (o la freccia di Android) torna qui
            Triple("Progetti", R.drawable.ic_movie) {
                if (!stopFirst()) startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) },
            Triple("Impostazioni", R.drawable.ic_settings) { startActivity(Intent(this, SettingsActivity::class.java)) },
        )
        navItems.clear()
        for ((name, image, tap) in tabs) navItems += iconItem(row, 24, 11f, tap).also { (icon, label) ->
            icon.setImageResource(image)
            icon.imageTintList = android.content.res.ColorStateList.valueOf(muted)
            label.text = name
            label.setTextColor(muted)
        }
        bar.addView(row, LinearLayout.LayoutParams(0, ui.dp(NAV), 1f))
        bar.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, 0, 0, ui.bars(insets).second)
            insets
        }
        return bar
    }

    /** Passa dalla fotocamera alla pagina coi valori e ritorno. */
    private fun showTab(list: Boolean) {
        flap?.close()
        val back = listTab && !list
        listTab = list
        selecting = 0
        deck?.visibility = if (list) View.GONE else View.VISIBLE
        showPage(deck == null || list)
        navItems.forEachIndexed { i, (icon, label) ->
            if (i > 1) return@forEachIndexed
            val on = (i == 1) == list
            val tint = ui.color(if (on) R.color.accent else R.color.on_header_muted)
            icon.imageTintList = android.content.res.ColorStateList.valueOf(tint)
            label.setTextColor(tint)
            (icon.parent as View).background = if (on) ui.rounded(0x263DA9FF, 10) else null
        }
        renderSelector()
        hear()
        if (back) {
            frameTime = SystemClock.elapsedRealtime()
            nextFrame()
        }
    }

    /** Si vede la pagina, oppure la fotocamera che è scura: cambia anche il colore delle icone di Android in alto. */
    @Suppress("DEPRECATION")
    private fun showPage(shown: Boolean) {
        (page.body.parent.parent as View).visibility = if (shown) View.VISIBLE else View.GONE
        val light = shown && android.graphics.Color.luminance(ui.color(R.color.bg)) > 0.5f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val both = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            // sotto c'è sempre la barra scura, quando c'è la fotocamera
            val bottom = if (light && deck == null) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0
            window.insetsController?.setSystemBarsAppearance((if (light) WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0) or bottom, both)
        } else {
            val both = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val bottom = if (light && deck == null) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
            val decor = window.decorView
            decor.systemUiVisibility = decor.systemUiVisibility and both.inv() or (if (light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0) or bottom
        }
    }

    /** I valori, lo spazio e la batteria; la fila si rifà solo se cambia quali ci sono. */
    private fun renderDeck(s: Sony) {
        val row = deckRow ?: return
        val props = liveProps(s)
        val below = deckBelow ?: return
        val key = (onDeck + onDeckBelow).filter { i -> props.any { it.code == i.code } }.joinToString { "${it.code}" }
        if (key != deckKey) {
            deckKey = key
            deckValues.clear()
            row.removeAllViews()
            below.removeAllViews()
            for ((into, list) in listOf(row to onDeck, below to onDeckBelow)) for (info in list) if (props.any { it.code == info.code })
                deckValues[info.code] = stripItem(into, info.label, info.weight) { select(info.code) }.value
        }
        for (p in props) deckValues[p.code]?.let { view -> choice(p).let { if (view.text.toString() != it) view.text = it } }
        val battery = s.prop(0xD218) ?: s.prop(0x5001)
        (deckBattery?.parent as? View)?.visibility = if (battery != null) View.VISIBLE else View.INVISIBLE
        if (battery != null) {
            deckBattery?.text = Ptp.brief(battery)
            deckBar?.progress = battery.value.toInt().coerceIn(0, 100)
        }
    }

    /** Il righello: il valore scelto, o perché non si può cambiare. */
    private fun renderDial() {
        val sel = deckSelector ?: return
        val s = sony ?: return
        if (!deckShown) return
        val props = liveProps(s)
        // i fotogrammi sono in due impostazioni: c'è quella che si può cambiare
        if (deckCode == 0xD286 || deckCode == 0xD0D0) props.find { it.code == 0xD286 || it.code == 0xD0D0 }?.let { deckCode = it.code }
        val code = deckCode
        val source = source(code)
        sel.dial.visibility = if (source != null) View.VISIBLE else View.GONE
        if (source == null) {
            sel.code = 0
            val name = Ptp.propNames[code] ?: Ptp.hex(code)
            sel.icon.setImageResource(infoIcon(code))
            put(deckNote, when {
                props.none { it.code == code } -> "$name: la fotocamera adesso non lo dà"
                automatic(s, code) -> "$name: adesso lo decide la fotocamera"
                else -> "$name: adesso non si può cambiare"
            })
        } else {
            put(deckNote, "")
            if (sel.code != code || !sel.dial.busy) {
                sel.code = code
                sel.icon.setImageResource(source.icon)
                sel.name.text = source.name
                sel.value.text = source.value
                sel.dial.contentDescription = source.name
                sel.dial.isHapticFeedbackEnabled = prefs.getBoolean("haptic", true)
                if (source.short != null) sel.dial.set(source.short, source.index) else sel.dial.endless(source.value)
            }
        }
        val auto = autoValue(code)
        deckAuto?.visibility = if (auto != null) View.VISIBLE else View.GONE
        val on = auto != null && props.find { it.code == code }?.value == auto
        deckAuto?.setBackgroundColor(if (on) ui.color(R.color.primary) else 0xFF1B2433.toInt())
        deckAuto?.setTextColor(ui.color(if (on) R.color.on_primary else R.color.on_header))
        deckAuto?.contentDescription = "${source?.name.orEmpty()} automatico: ${if (on) "sì" else "no"}"
        deckValues.forEach { (c, view) ->
            view.setTextColor(ui.color(if (c == code) R.color.accent else if (automatic(s, c)) R.color.on_header_muted else R.color.on_header)) }
    }

    /** Il valore «automatico» di un'impostazione, se la fotocamera lo lascia scegliere. */
    private fun autoValue(code: Int): Long? {
        val s = sony ?: return null
        val auto = when (code) {
            0xD21E -> 0xFFFFFFL
            0x5005 -> 2L
            else -> return null
        }
        return auto.takeIf { s.prop(code)?.let { p -> choosable(s, p) && auto in p.choices } == true }
    }

    private fun toggleAuto() {
        val s = sony ?: return
        val auto = autoValue(deckCode) ?: return
        val p = liveProps(s).find { it.code == deckCode } ?: return
        val target = if (p.value != auto) auto.also { manual[p.code] = p.value } else {
            val others = p.choices.filter { it != auto }
            manual[p.code]?.takeIf { it in others } ?: (if (p.code == 0xD21E) others.minByOrNull { kotlin.math.abs(it - 800) } else others.find { it == 4L } ?: others.firstOrNull())
                ?: return
        }
        turned(p.code, p.choices.indexOf(target), stopped = true)
        renderDial()
    }

    /** Le scelte sulla ghiera: in breve, se così restano tutte diverse (200M 4:2:0 c'è a 8 e a 10 bit). */
    private fun choices(p: Ptp.Prop): List<String> {
        val all = p.choices.map { p.copy(value = it) }
        return all.map { Ptp.brief(it) }.takeIf { it.distinct().size == it.size } ?: all.map { choice(it) }
    }

    /** Un valore della schermata verticale: in breve, ma per la registrazione c'è posto anche per i bit. */
    private fun choice(p: Ptp.Prop) = if (p.code == Ptp.RECORDING) Ptp.format(p) else Ptp.brief(p)

    // ---- l'esposizione misurata dalla Sony

    private var monitorExposure: ExposureMeter? = null
    private var exposureRead = 0L

    /** Senza il dato (Wi-Fi, protocollo 200) sparisce; se la Sony adesso non misura lo dice. */
    private fun paintExposure(s: Sony) {
        val p = s.prop(Ptp.MEASURED)
        val v = p?.value?.takeIf { p.enabled || it != 0L }
        deckExposure?.let {
            it.visibility = if (p != null) View.VISIBLE else View.GONE
            it.show(v)
        }
        // resta anche coi comandi nascosti: serve mentre si gira
        monitorExposure?.let {
            it.visibility = if (p != null) View.VISIBLE else View.GONE
            it.show(v)
        }
    }

    /** Cambia la scritta solo se è diversa (si passa di qui a ogni fotogramma); vuota, sparisce. */
    private fun put(view: TextView?, message: CharSequence) {
        if (view == null) return
        if (view.text.toString() != message.toString()) view.text = message
        view.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
    }

    // ---- la lente anamorfica

    /** Quanto allargare il video: 1 (lente normale), 1,33 o 1,6; si ricorda per la volta dopo. */
    private var lens = 1f
    private val nextLens = { setLens(Anamorphic.LENSES[(Anamorphic.LENSES.indexOf(lens) + 1) % Anamorphic.LENSES.size]) }

    private fun setLens(value: Float) {
        lens = value
        prefs.edit().putFloat("lens", value).apply()
        videoView?.squeeze = value
        monitorView?.squeeze = value
        paintUnder()
    }

    // ---- sopra l'immagine: le linee, il mirino, la zebra e il contorno (solo sul telefono, si ricordano per la volta dopo)

    private var lines = Lines.HORIZON
    private var reticle = true
    /** La legge anche il thread di lavoro, che la calcola su ogni fotogramma. */
    @Volatile private var zebra = false
    @Volatile private var zebraLevel = Zebra.DEFAULT
    private var panelZebra: TextView? = null

    @Volatile private var peak = Peaking.Mode.AUTO
    @Volatile private var peakLevel = Peaking.Level.MID
    @Volatile private var peakTint = Peaking.Tint.RED
    private var panelPeak: TextView? = null
    /** Com'era l'ultima volta che si sono colorate le icone. */
    private var peakPainted = false
    private var panelTint: TextView? = null

    /** Il contorno adesso si vede: sempre, o in automatico se la messa a fuoco è manuale. */
    private fun peaking() = peak.shown(Peaking.manual(sony?.prop(0x500A)?.value))

    // ---- le due linguette: linee e mirino, contorno e zebra

    private var flap: Flap? = null

    private fun flap(anchor: View, fill: Flap.() -> Unit) {
        flap?.close()
        flap = Flap(this, ui, anchor) { flap = null }.apply {
            fill()
            show()
        }
    }

    private fun openGuides(anchor: View) = flap(anchor) {
        row("Mirino", listOf("No", "Sì").map { Flap.Option(it) }, now = { if (reticle) 1 else 0 }) {
            reticle = it == 1
            saveGuides()
        }
        row("Linee", listOf("Nessuna", "Orizzonte", "Regola dei terzi").map { Flap.Option(it) }, now = { lines.ordinal }) {
            lines = Lines.entries[it]
            saveGuides()
        }
    }

    private fun openAids(anchor: View) = flap(anchor) {
        fun change(what: () -> Unit) {
            what()
            if (!peaking()) frameEdges = null
            saveGuides()
        }
        // scegliendo il livello o il colore il contorno si accende
        fun awake() { if (peak == Peaking.Mode.OFF) peak = Peaking.Mode.AUTO }
        val drawn = { peak != Peaking.Mode.OFF }
        row("Contorno", Peaking.Mode.entries.map { Flap.Option(it.label) }, now = { peak.ordinal }) { change { peak = Peaking.Mode.entries[it] } }
        note("In Auto si vede quando la messa a fuoco è manuale: adesso non lo è.") { peak == Peaking.Mode.AUTO && !peaking() }
        row("Livello", Peaking.Level.entries.map { Flap.Option(it.label) }, drawn, { peakLevel.ordinal }) { change { peakLevel = Peaking.Level.entries[it]; awake() } }
        row("Colore", Peaking.Tint.entries.map { Flap.Option(it.label, it.color) }, drawn, { peakTint.ordinal }) { change { peakTint = Peaking.Tint.entries[it]; awake() } }
        row("Zebra", listOf(Flap.Option("No")) + Zebra.LEVELS.map { Flap.Option("$it%") }, now = { if (zebra) Zebra.LEVELS.indexOf(zebraLevel) + 1 else 0 }) {
            change {
                zebra = it > 0
                if (it > 0) zebraLevel = Zebra.LEVELS[it - 1]
            }
        }
    }

    private fun guided() = reticle || lines != Lines.NONE
    private fun guidesIcon() = when (lines) {
        Lines.THIRDS -> R.drawable.ic_thirds
        Lines.HORIZON -> R.drawable.ic_lines
        Lines.NONE -> R.drawable.ic_reticle
    }

    /** «Terzi e mirino», «Auto · 90%»: cosa è acceso nelle due linguette. */
    private fun guidesText() = listOfNotNull(lines.label.takeIf { lines != Lines.NONE }, "mirino".takeIf { reticle }).joinToString(" e ")
        .replaceFirstChar { it.uppercase() }.ifEmpty { "No" }
    private fun aidsText() = listOfNotNull(when (peak) {
        Peaking.Mode.OFF -> null
        Peaking.Mode.AUTO -> "Auto"
        Peaking.Mode.ON -> "Contorno"
    }, "zebra $zebraLevel%".takeIf { zebra }).joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "No" }

    private fun saveGuides() {
        prefs.edit().putInt("lines", lines.ordinal).putBoolean("reticle", reticle)
            .putBoolean("zebra", zebra).putInt("zebraLevel", zebraLevel)
            .putInt("contorno", peak.ordinal).putInt("contornoLivello", peakLevel.ordinal).putInt("contornoColore", peakTint.ordinal).apply()
        paintGuides()
        renderVideo()
    }

    private fun paintGuides() {
        paintUnder()
        panelZebra?.text = if (zebra) "$zebraLevel%" else "Spenta"
        panelPeak?.text = if (peak == Peaking.Mode.OFF) "No" else "${peak.label}, livello ${peakLevel.label.lowercase()}"
        panelTint?.text = peakTint.label
        for (view in listOf(videoView, monitorView)) {
            view?.lines = lines
            view?.reticle = reticle
        }
    }

    // ---- a schermo intero

    private var monitor: View? = null
    private var monitorView: LiveView? = null
    private var monitorText: TextView? = null
    private var monitorStatus: TextView? = null
    private var monitorRec: RecButton? = null

    /** Messo in orizzontale (o in verticale, false) col pulsante «Gira»: resta così finché non si gira anche il telefono. */
    private var pinned: Boolean? = null
    private val tilt by lazy {
        object : android.view.OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                val wide = pinned ?: return
                if (degrees == ORIENTATION_UNKNOWN) return
                val away = minOf(degrees % 180, 180 - degrees % 180) // 0 = dritto, 90 = sdraiato
                if (if (wide) away > 60 else away < 30) follow()
            }
        }
    }

    private fun pin(wide: Boolean) {
        pinned = wide
        requestedOrientation = if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (resumed && tilt.canDetectOrientation()) tilt.enable()
    }

    /** Il telefono è girato come lo schermo: da qui si torna a seguirlo. Con la rotazione bloccata in Android, in orizzontale si resta. */
    private fun follow() {
        val locked = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, 0) == 0
        if (pinned == true && locked) tilt.disable() else unpin()
    }

    private fun unpin() {
        if (pinned == null) return
        pinned = null
        tilt.disable()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    /** Dallo schermo intero si torna sempre in verticale, anche tenendo il telefono sdraiato. */
    private fun leaveFull() {
        closeMonitor()
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) pin(wide = false)
    }

    /** Il pulsante per passare da verticale a orizzontale e ritorno: in alto a destra in tutte e due. */
    private fun turnChip(says: String, tap: () -> Unit) = ui.chip("Gira", ui.color(R.color.on_primary), ui.color(R.color.primary), tap).apply {
        gravity = Gravity.CENTER
        setPadding(ui.dp(8), ui.dp(10), ui.dp(10), ui.dp(10))
        letterSpacing = 0.04f
        background = ui.square(ui.color(R.color.primary))
        lead(this, R.drawable.ic_rotate, ui.color(R.color.on_primary), 18, 5)
        contentDescription = says
    }

    /** Il video a schermo intero coi comandi a destra, come su una fotocamera; [turn]: mette lui in orizzontale. */
    private fun openMonitor(turn: Boolean) {
        if (monitor != null || sony == null) return
        setZoom(Magnify.OFF)
        selecting = 0
        val white = ui.color(R.color.on_header)
        val glass = ui.color(R.color.on_header_chip)
        val root = ui.row().apply {
            setBackgroundColor(0xFF000000.toInt())
            isClickable = true // i tocchi non passano alla pagina sotto
        }
        val stage = SwipeLayout(this) { right -> showPanel(right) }
        monitorView = LiveView(this).apply {
            squeeze = lens
            covered = ui.dp(48)
            zoomable = true
            setOnClickListener { tapped() }
            onZoom = { pinched() }
            onDrag = { dx, dy -> dragZoom(dx, dy) }
        }.also { stage.addView(it, FrameLayout.LayoutParams(ui.match, ui.match)) }
        monitorText = ui.text("", 15f, white).apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(24), ui.dp(8), ui.dp(24), ui.dp(8))
            setBackgroundColor(0x99000000.toInt())
        }.also { stage.addView(it, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.CENTER)) }
        infoOverlay(stage)
        root.addView(stage, LinearLayout.LayoutParams(0, ui.match, 1f))

        val side = ui.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12))
        }
        fun space() = side.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val exit = turnChip("Torna in verticale") { leaveFull() }
        side.addView(exit, LinearLayout.LayoutParams(ui.match, ui.wrap))
        val eye = ui.iconButton(R.drawable.ic_eye_off, white, glass, 36) { flap?.close(); infoHidden = true; renderInfoVisibility() }
            .apply { contentDescription = "Nascondi i comandi" }
        side.addView(eye, LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)).apply { topMargin = ui.dp(10) })
        space()
        monitorRec = recButton(white).also { side.addView(it, LinearLayout.LayoutParams(ui.dp(68), ui.dp(68))) }
        val preset = presetChip(icon = false).also { side.addView(it, LinearLayout.LayoutParams(ui.match, ui.dp(32)).apply { topMargin = ui.dp(12) }) }
        space()
        val power = ui.iconButton(R.drawable.ic_power, white, glass) { toggleVideo() }.apply { contentDescription = "Accendi o spegni il video" }
        side.addView(power)
        sideColumn = side
        root.addView(side, LinearLayout.LayoutParams(ui.dp(92), ui.match))

        // coi comandi nascosti la colonna sparisce e il video prende tutta la larghezza: sopra restano il pulsante
        // rosso in basso, l'occhio per far tornare tutto e l'esposizione
        hiddenRec = recButton(white).also { stage.addView(it, FrameLayout.LayoutParams(ui.dp(60), ui.dp(60),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ui.dp(6) }) }
        hiddenEye = ui.iconButton(R.drawable.ic_eye, white, glass, 36) { infoHidden = false; renderInfoVisibility() }
            .apply { contentDescription = "Mostra i comandi" }
            .also { stage.addView(it, FrameLayout.LayoutParams(ui.dp(36), ui.dp(36), Gravity.TOP or Gravity.END).apply {
                topMargin = ui.dp(12); rightMargin = ui.dp(16) }) }

        // i comandi non finiscono sotto il foro della fotocamera del telefono
        root.setOnApplyWindowInsetsListener { v, insets ->
            // coi comandi nascosti il video usa tutta la larghezza, anche accanto al foro
            if (Build.VERSION.SDK_INT >= 28) insets.displayCutout.let {
                if (infoHidden) v.setPadding(0, 0, 0, 0) else v.setPadding(it?.safeInsetLeft ?: 0, 0, it?.safeInsetRight ?: 0, 0)
            }
            insets
        }
        // lo swipe dal bordo sinistro apre il pannello, non torna indietro
        if (Build.VERSION.SDK_INT >= 29) root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            v.systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, v.paddingLeft + ui.dp(48), v.height))
        }
        monitor = root
        addContentView(root, ViewGroup.LayoutParams(ui.match, ui.match))
        root.requestApplyInsets()
        bars(false)
        if (turn) pin(wide = true)
        paintGuides()
        renderVideo()
        renderInfoVisibility()
        sony?.let { renderRec(it); renderInfo(it) }
        renderSelector()
    }

    private fun closeMonitor() {
        val root = monitor ?: return
        flap?.close()
        setZoom(Magnify.OFF)
        monitor = null
        monitorView = null
        monitorText = null
        monitorStatus = null
        monitorRec = null
        sideColumn = null
        hiddenRec = null
        hiddenEye = null
        infoBar = null
        infoLeft = null
        infoRight = null
        infoValues.clear()
        logo = null
        focusPill = null
        zoomPill = null
        pills = null
        meter = null
        monitorGraph = null
        gauges = null
        monitorExposure = null
        underBar = null
        under.clear()
        monitorSelector = null
        panelZebra = null
        panelPeak = null
        panelTint = null
        panel = null
        panelList = null
        panelRows.clear()
        panelKey = ""
        panelOpen = false
        (root.parent as? ViewGroup)?.removeView(root)
        bars(true)
        if (pinned == true) unpin()
        selecting = 0
        renderSelector()
        hear()
        paintPill()
        renderVideo()
    }

    // ---- la messa a fuoco col tocco

    private var touchFocus = true
    private var redFrame = true
    private var focusPill: View? = null
    private var focusing = false
    /** Un altro tocco mentre la fotocamera sta ancora cercando: si fa appena si libera. */
    private var focusNext: android.graphics.PointF? = null
    private val hideFocus = Runnable { aimed?.showFocus(null) }

    /** Un tocco sull'immagine: chiude quello che è aperto, se no mette a fuoco lì. */
    private fun tapped() {
        if (monitor != null && selecting != 0) select(0) else if (panelOpen) showPanel(false) else focusHere()
    }

    private fun focusHere() {
        val s = sony ?: return
        if (!videoOn) return
        // a mano: un tocco ingrandisce quel punto, un altro torna all'immagine intera
        if (s.prop(0x500A)?.value == 1L) {
            if (zoom != Magnify.OFF) setZoom(Magnify.OFF)
            else aimed?.touched()?.let { setZoom(favourite(s), it) }
            return
        }
        if (!touchFocus) return
        val point = aimed?.touched() ?: return
        main.removeCallbacks(hideFocus)
        aimed?.showFocus(point)
        if (focusing) focusNext = point else focusOn(s, point)
    }

    private fun focusOn(s: Sony, point: android.graphics.PointF) {
        focusing = true
        focusNext = null
        val photo = !videoMode(s)
        work {
            var answer = 0
            try { answer = s.focusAt(point.x, point.y, photo) } finally {
                main.post {
                    if (sony !== s || answer == 0) return@post focusDone(s)
                    paintPill()
                    if (answer == Ptp.OK) main.postDelayed({ focusLook(s) }, 120)
                    else {
                        aimed?.showFocus(null)
                        Toast.makeText(this, "La fotocamera non mette a fuoco col tocco: risponde ${Ptp.hex(answer)}", Toast.LENGTH_LONG).show()
                        focusDone(s)
                    }
                }
            }
        }
    }

    /** Guarda se ha messo a fuoco; fra una volta e l'altra passano i fotogrammi, così si vede il fuoco che arriva. */
    private fun focusLook(s: Sony) {
        if (sony !== s) return focusDone(s)
        val hurry = focusNext != null
        work {
            var result: Sony.Focus? = null
            var fine = false
            try {
                if (hurry) s.focusStop() else result = s.focusCheck()
                fine = true
            } finally {
                main.post {
                    if (fine && !hurry && result == null) {
                        main.postDelayed({ focusLook(s) }, 120)
                        return@post
                    }
                    result?.let { r ->
                        if (focusNext == null) aimed?.focusResult(r)
                        if (s.areaStuck) Toast.makeText(this, "L'area di messa a fuoco copre tutta l'immagine: sulla fotocamera scegli «Spot».",
                            Toast.LENGTH_LONG).show()
                        if (!s.focusHeld) main.postDelayed(hideFocus, 2500)
                    }
                    focusDone(s)
                }
            }
        }
    }

    private fun focusDone(s: Sony) {
        focusing = false
        val next = focusNext ?: return
        focusNext = null
        if (sony === s && videoOn && aimed != null) focusOn(s, next)
    }

    // ---- l'ingrandimento per mettere a fuoco a mano

    private var zoom = Magnify.OFF
    private var zoomPill: TextView? = null
    private var pills: View? = null
    /** Dove guarda l'ingranditore della fotocamera, e fin quando non badare a quello che dice (ci mette un attimo). */
    private val zoomPoint = android.graphics.PointF(0.5f, 0.5f)
    private var zoomWait = 0L
    private var zoomSending = false

    /** L'ultimo usato: col tocco si torna a quello. */
    private fun favourite(s: Sony): Magnify.Step {
        val camera = prefs.getInt("zoomCamera", 0)
        return if (camera in s.zooms) Magnify.Step(1f, camera) else Magnify.Step(prefs.getFloat("zoom", 4f))
    }

    private fun setZoom(step: Magnify.Step, at: android.graphics.PointF? = null) {
        if (step == zoom) return
        val view = aimed
        val s = sony
        val point = at ?: view?.middle() ?: android.graphics.PointF(0.5f, 0.5f)
        val before = zoom
        zoom = step
        if (step != Magnify.OFF) prefs.edit().putFloat("zoom", if (step.camera == 0) step.level else 4f).putInt("zoomCamera", step.camera).apply()
        if (step.camera > 0) {
            zoomPoint.set(point)
            view?.zoomOutside(step.camera / 10f, zoomPoint)
            sendZoom(first = true)
        } else {
            view?.zoomTo(step.level, point)
            if (before.camera > 0 && s != null) work { s.zoom(0, point.x, point.y) }
        }
        paintZoom()
    }

    private fun pinched() {
        zoom = Magnify.Step(aimed?.zoom ?: 1f)
        paintZoom()
    }

    private fun dragZoom(dx: Float, dy: Float) {
        if (zoom.camera == 0) return
        val margin = 5f / zoom.camera // mezza finestra: oltre il bordo non c'è niente
        zoomPoint.set((zoomPoint.x + dx).coerceIn(margin, 1 - margin), (zoomPoint.y + dy).coerceIn(margin, 1 - margin))
        aimed?.zoomOutside(zoom.camera / 10f, zoomPoint)
        if (!zoomSending) sendZoom(first = false)
    }

    /** Manda alla fotocamera quanto e dove ingrandire; se intanto il dito si è mosso ancora, manda l'ultimo punto. */
    private fun sendZoom(first: Boolean) {
        val s = sony ?: return
        val step = zoom
        val x = zoomPoint.x
        val y = zoomPoint.y
        zoomSending = true
        zoomWait = SystemClock.elapsedRealtime() + 1500
        work {
            var fine = false
            try {
                fine = s.zoom(step.camera, x, y) == Ptp.OK
                // risponde OK anche a quello che ignora: si rilegge se ingrandisce davvero
                if (fine && first) {
                    fine = false
                    for (attempt in 0 until 5) {
                        Thread.sleep(120)
                        s.readProps()
                        fine = s.zoomNow == step.camera
                        if (fine) break
                    }
                }
            } finally {
                main.post {
                    zoomSending = false
                    if (sony !== s || zoom != step) return@post
                    if (!fine && first) {
                        setZoom(Magnify.Step(Magnify.LEVELS.last()))
                        Toast.makeText(this, "La Sony adesso non ingrandisce: lo fa il telefono.", Toast.LENGTH_LONG).show()
                    } else if (zoomPoint.x != x || zoomPoint.y != y) sendZoom(first = false)
                }
            }
        }
    }

    /** La fotocamera ha smesso da sola (il tempo dell'ingrandimento, o un suo pulsante). */
    private fun checkZoom(s: Sony) {
        if (zoom.camera > 0 && !zoomSending && SystemClock.elapsedRealtime() > zoomWait && s.zoomNow <= 10) setZoom(Magnify.OFF)
    }

    private fun paintZoom() {
        for (pill in listOfNotNull(zoomPill, deckZoom)) {
            pill.text = "Togli lo zoom ${Magnify.label(zoom)}"
            pill.visibility = if (zoom != Magnify.OFF && (pill === deckZoom || !infoHidden)) View.VISIBLE else View.GONE
        }
        paintUnder()
    }

    private val nextZoom = { if (videoOn) setZoom(Magnify.next(zoom, sony?.zooms.orEmpty())) }

    // ---- Super 35, assistenza gamma e mappa della messa a fuoco: tre interruttori che stanno sulla fotocamera, non sul telefono

    private class SwitchPill(val view: View, val icon: android.widget.ImageView, val name: TextView, val value: TextView)

    /** L'ultimo interruttore toccato: la A7 IV risponde OK anche a quello che poi non fa, quindi dopo si guarda. */
    private var asked: Pick? = null

    private fun switchPill(into: LinearLayout, code: Int): SwitchPill {
        val row = ui.row().apply {
            setPadding(ui.dp(9), 0, ui.dp(9), 0)
            setOnClickListener { switchCamera(code) }
        }
        val icon = android.widget.ImageView(this).apply { setImageResource(infoIcon(code)) }
        row.addView(icon, LinearLayout.LayoutParams(ui.dp(17), ui.dp(17)).apply { rightMargin = ui.dp(6) })
        val name = ui.text(when (code) { Ptp.SUPER35 -> "Super 35"; Ptp.GAMMA -> "Gamma"; else -> "Mappa fuoco" }, 12.5f, bold = true).apply {
            maxLines = 1
            gravity = Gravity.CENTER_VERTICAL
            setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        // tre in una riga: con le scritte grandi o lo schermo stretto si toglie l'icona e il nome si rimpicciolisce
        if (resources.configuration.run { screenWidthDp / fontScale } < 340) icon.visibility = View.GONE
        row.addView(name, LinearLayout.LayoutParams(0, ui.match, 1f))
        val value = ui.text("", 12f, bold = true).apply { maxLines = 1 }
        row.addView(value, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { leftMargin = ui.dp(4) })
        into.addView(row, LinearLayout.LayoutParams(0, ui.dp(42), when (code) { Ptp.SUPER35 -> 1f; Ptp.GAMMA -> 0.9f; else -> 1.25f }).apply { leftMargin = ui.dp(4); rightMargin = ui.dp(4) })
        return SwitchPill(row, icon, name, value)
    }

    /** Il ritaglio letto dalla fotocamera; appena toccato l'interruttore è ancora quello di prima, e non conta. */
    private fun cropping(s: Sony) = if (picked()?.code == Ptp.SUPER35) null else s.prop(Ptp.CROPPING)?.value

    private fun switchCamera(code: Int) {
        val s = sony ?: return
        val map = code == Ptp.FOCUS_MAP
        val name = if (code == Ptp.SUPER35) "Super 35" else Ptp.propNames[code]
        fun say(what: String) = Toast.makeText(this, "$name: $what", Toast.LENGTH_LONG).show()
        val p = liveProps(s).find { it.code == code } ?: return say(
            if (map) "la Sony da qui non la fa cambiare. Accendila dal suo menu: Messa a fuoco › Assist. mes. a fuo." else "la fotocamera adesso non lo dà")
        if (!choosable(s, p)) return say(when {
            map && zoom != Magnify.OFF -> "prima togli lo zoom"
            map && !videoMode(s) -> "c'è solo in video"
            recording(s) -> "mentre registra la fotocamera non lo lascia cambiare"
            map -> NO_MAP
            else -> "adesso la fotocamera non lo lascia cambiare"
        })
        val target = if (Ptp.on(p, cropping(s))) 1L else 2L
        if (p.value == target) return say("con questo formato il ritaglio lo decide la fotocamera")
        val index = p.choices.indexOf(target)
        if (index < 0) return say("la fotocamera non lo propone")
        val pick = Pick(code, target)
        asked = pick
        turned(code, index, stopped = true)
        paintSwitches()
        main.postDelayed({
            if (sony === s && asked === pick) {
                asked = null
                if (s.prop(code)?.value != target) say(if (map) NO_MAP else "la fotocamera non l'ha cambiato")
            }
        }, 4500)
    }

    /** Con l'assistenza gamma accesa la Sony manda lo stesso il Log: i colori normali li rimette l'app. null se non serve. */
    private fun developing(s: Sony): Gamma.Look? {
        val props = liveProps(s)
        if (props.none { it.code == Ptp.GAMMA && it.value == 2L }) return null
        return Gamma.look(props.find { it.code == 0xD23F }?.value, s.prop(Ptp.GAMMA_TYPE)?.value)
    }

    /** La mappa è accesa, e si può vedere: ingrandendo la Sony la toglie. */
    private fun mapped(s: Sony) = s.zoomNow <= 10 && liveProps(s).any { it.code == Ptp.FOCUS_MAP && it.value == 2L }

    /** Lo schermo della Sony per la mappa, dal filo di lavoro; null se non c'è. */
    private fun readScreen(s: Sony): Bitmap? {
        val image = s.screenImage() ?: return null
        val picture = BitmapFactory.decodeByteArray(image.data, image.start, image.data.size - image.start)
        s.screenSize = if (picture == null) "illeggibile" else "${picture.width}×${picture.height}${if (picture.hasAlpha()) "" else " opaco"}"
        if (picture == null || !Overlay.clear(picture)) {
            s.noScreen(if (picture == null) "non è un'immagine" else "copre il video")
            return null
        }
        return picture
    }

    /** Azzurro quello acceso; col protocollo 200 non ci sono, e spariscono. */
    private fun paintSwitches() {
        val s = sony ?: return
        val there = s.protocol >= 300
        deckSwitches?.visibility = if (there) View.VISIBLE else View.GONE
        val props = liveProps(s)
        SWITCHES.forEachIndexed { i, code ->
            val p = props.find { it.code == code }
            val on = p != null && Ptp.on(p, cropping(s))
            val text = when {
                p == null -> "—"
                p.value == 3L -> "Auto"
                on -> "Sì"
                else -> "No"
            }
            val free = p != null && choosable(s, p)
            val spoken = "${Ptp.propNames[code]}: ${if (p == null) "la fotocamera non lo dà" else text}"
            deckSwitch[code]?.let { pill ->
                val ink = ui.color(if (on) R.color.accent else if (free) R.color.on_header else R.color.on_header_muted)
                pill.view.background = ui.square(if (on) 0x333DA9FF else 0xFF141B27.toInt(), if (on) ui.color(R.color.primary) else 0xFF2A3546.toInt())
                pill.icon.imageTintList = android.content.res.ColorStateList.valueOf(ink)
                pill.name.setTextColor(ink)
                pill.value.setTextColor(if (on) ink else ui.color(R.color.on_header_muted))
                if (pill.value.text.toString() != text) pill.value.text = text
                pill.view.contentDescription = spoken
            }
            under.getOrNull(UNDER + i)?.let { item ->
                item.view.visibility = if (there) View.VISIBLE else View.GONE
                paintItem(item, infoIcon(code), text, on)
                item.view.contentDescription = spoken
            }
        }
    }

    // ---- l'istogramma del video: si accende e si spegne come il suono

    private var graph = true
    private var monitorGraph: HistogramView? = null

    private fun switchGraph() {
        graph = !graph
        prefs.edit().putBoolean("istogramma", graph).apply()
        paintGraph()
        paintUnder()
        renderVideo()
    }

    /** In verticale resta al suo posto anche spento (toccandolo si accende), a schermo intero sparisce. */
    private fun paintGraph() {
        histogram?.on = graph
        monitorGraph?.visibility = if (graph && !infoHidden) View.VISIBLE else View.GONE
        sony?.let { paintExposure(it) }
    }

    // ---- il livello del suono, dal microfono del telefono

    private var sound = false
    private var meter: SoundMeter? = null
    private var gauges: View? = null
    private var microphone: Microphone? = null
    private var microphoneName = Microphone.PHONE

    /** L'indicatore che si vede adesso. */
    private val shownMeter: SoundMeter? get() = if (monitor != null) meter else deckMeter

    private fun switchSound() {
        if (!sound && !Microphone.allowed(this)) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), MICROPHONE)
            return
        }
        keepSound(!sound)
    }

    private fun keepSound(on: Boolean) {
        sound = on
        prefs.edit().putBoolean("sound", on).apply()
        hear()
        paintUnder()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != MICROPHONE) return
        if (Microphone.allowed(this)) keepSound(true)
        else Toast.makeText(this, "Per vedere il livello del suono serve il permesso del microfono: si dà nelle impostazioni di Android, alla voce Ciak.",
            Toast.LENGTH_LONG).show()
    }

    /** Il microfono è aperto solo mentre l'indicatore si vede. */
    private fun hear() {
        val full = monitor != null
        val on = sound && resumed && (if (full) meter != null && !infoHidden else deckShown) && Microphone.allowed(this)
        meter?.visibility = if (on) View.VISIBLE else View.GONE
        // in verticale l'indicatore resta al suo posto anche spento: toccandolo si accende
        if (on) shownMeter?.title = microphoneName else deckMeter?.rest(if (sound) microphoneName else "Suono spento")
        if (on == (microphone != null)) return
        microphone?.stop()
        microphone = if (!on) null else Microphone(this, { shownMeter?.show(it) }, { microphoneName = it; shownMeter?.title = it }) {
            microphone?.stop()
            microphone = null
            keepSound(false)
            Toast.makeText(this, "Il microfono non risponde: forse lo sta usando un'altra app.", Toast.LENGTH_LONG).show()
        }
    }

    private fun paintPill() {
        val held = sony?.focusHeld == true
        focusPill?.visibility = if (held && !infoHidden) View.VISIBLE else View.GONE
        deckFocus?.visibility = if (held) View.VISIBLE else View.GONE
    }

    private fun freeFocus() {
        val s = sony ?: return
        focusPill?.visibility = View.GONE
        deckFocus?.visibility = View.GONE
        aimed?.showFocus(null)
        work { s.focusFree() }
    }

    /** La fotocamera è in un modo video (anche se non registra). */
    private fun videoMode(s: Sony) = ((s.prop(0x500E)?.value ?: 0L) and 0xFFFF) in 0x8050L..0x8FFFL

    // ---- le informazioni a schermo intero: la striscia in alto con le icone e il pannello a sinistra

    /** La striscia in alto: a sinistra e a destra del tempo, l'etichetta piccola con l'icona e sotto il valore. */
    private var infoBar: View? = null
    private var infoLeft: LinearLayout? = null
    private var infoRight: LinearLayout? = null
    private val infoValues = LinkedHashMap<Int, TextView>()
    /** Il logo in mezzo: apre il menu di lato, e diventa la × per chiuderlo. */
    private var logo: LogoButton? = null
    /** La striscia in basso, come quella in alto: linee, mirino, zebra, lente, zoom e suono, cioè quello che cambia solo sul telefono. */
    private var underBar: View? = null
    private val under = ArrayList<Item>()
    /** La colonna a destra, che sparisce quando si nasconde tutto; allora ci sono [hiddenRec] e [hiddenEye] sopra il video. */
    private var sideColumn: View? = null
    private var hiddenRec: RecButton? = null
    private var hiddenEye: View? = null
    /** Tutto nascosto: resta l'immagine larga quanto lo schermo, con linee, mirino, zebra, esposizione e pulsante rosso. */
    private var infoHidden = false

    private class PanelRow(val view: View, val value: TextView)
    private var panel: android.widget.ScrollView? = null
    private var panelList: LinearLayout? = null
    private val panelRows = LinkedHashMap<Int, PanelRow>()
    private var panelKey = ""
    private var panelOpen = false

    /** Un valore della striscia: l'etichetta e quanto spazio prende. Le altre impostazioni stanno nel pannello. */
    private class Info(val code: Int, val label: String, val weight: Float)

    // a destra il file, col formato in fondo; a sinistra la luce e la batteria
    private val onLeft = listOf(Info(0xD218, "BAT.", 1.2f), Info(0x5001, "BAT.", 1.2f), Info(0x5005, "WB", 1.2f),
        Info(0x5007, "DIAFR.", 1.1f), Info(0xD21E, "ISO", 1.05f), Info(0x5010, "COMP.", 1.3f))
    private val onRight = listOf(Info(0xD20D, "TEMPO", 1.2f), Info(Ptp.RECORDING, "REGISTR.", 1.6f), Info(0xD286, "FPS", 1f), Info(0xD0D0, "FPS", 1f),
        Info(0xD23F, "PROFILO", 1.9f), Info(0xD241, "FORMATO", 1.65f))

    private fun infoIcon(code: Int): Int = when (code) {
        0x500E -> R.drawable.ic_videocam
        0xD23F -> R.drawable.ic_palette
        0xD241 -> R.drawable.ic_movie
        0xD286, 0xD0D0 -> R.drawable.ic_frames
        0xD20D -> R.drawable.ic_shutter
        0x5007 -> R.drawable.ic_aperture
        0xD21E -> R.drawable.ic_iso
        0x5010, Ptp.MEASURED -> R.drawable.ic_exposure
        Ptp.RECORDING -> R.drawable.ic_sd
        0x5005, 0xD20F -> R.drawable.ic_sun
        0x500A -> R.drawable.ic_focus
        0x500B -> R.drawable.ic_metering
        0xD201 -> R.drawable.ic_contrast
        0xD218, 0x5001 -> R.drawable.ic_battery
        Ptp.SUPER35, Ptp.CROPPING -> R.drawable.ic_crop
        Ptp.GAMMA -> R.drawable.ic_gamma
        Ptp.FOCUS_MAP -> R.drawable.ic_focus_map
        Ptp.MAGNIFIER_TIME, Ptp.MAGNIFIER_AF, Ptp.MAGNIFIER_START -> R.drawable.ic_zoom
        0xD249 -> R.drawable.ic_camera
        0xD24A -> R.drawable.ic_sd
        else -> R.drawable.ic_info
    }

    private fun focusChip() = ui.chip("Fuoco sul punto  ×", ui.color(R.color.on_header), 0xB3060A10.toInt()) { freeFocus() }.apply {
        setPadding(ui.dp(14), ui.dp(9), ui.dp(14), ui.dp(9))
        contentDescription = "Togli il fuoco dal punto toccato"
        visibility = View.GONE
    }

    private fun zoomChip() = ui.chip("", ui.color(R.color.on_header), 0xB3060A10.toInt()) { setZoom(Magnify.OFF) }.apply {
        setPadding(ui.dp(14), ui.dp(9), ui.dp(14), ui.dp(9))
        visibility = View.GONE
    }

    private fun infoOverlay(stage: SwipeLayout) {
        val bar = ui.row().apply {
            setBackgroundColor(0xA6060A10.toInt())
            setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6))
        }
        val left = ui.row()
        val right = ui.row()
        bar.addView(left, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        logo = LogoButton(this, ui.color(R.color.on_primary), ui.color(R.color.primary)).apply { setOnClickListener { showPanel(!panelOpen) } }
            .also { bar.addView(it, LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)).apply { leftMargin = ui.dp(6); rightMargin = ui.dp(6) }) }
        monitorStatus = ui.text("", 18f, ui.color(R.color.on_header), bold = true).apply {
            gravity = Gravity.CENTER
            fontFeatureSettings = "tnum" // le cifre larghe uguali: il tempo non balla
            setPadding(0, 0, ui.dp(6), 0)
        }.also {
            // larga sempre uguale: il tempo cambia ogni secondo e non deve far rifare i conti a tutta la schermata
            val width = kotlin.math.ceil(android.text.Layout.getDesiredWidth(bigTime(0), it.paint)).toInt() + ui.dp(8)
            bar.addView(it, LinearLayout.LayoutParams(width, ui.wrap))
        }
        bar.addView(right, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        infoLeft = left
        infoRight = right
        infoBar = bar
        stage.addView(bar, FrameLayout.LayoutParams(ui.match, ui.wrap, Gravity.TOP))
        val below = ui.row().apply {
            setBackgroundColor(0xA6060A10.toInt())
            setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6))
        }
        under.clear()
        under += stripItem(below, "LINEE E MIRINO", 1f) { openGuides(under[0].view) }
        under += stripItem(below, "CONTORNO E ZEBRA", 1f) { openAids(under[1].view) }
        under += stripItem(below, "LENTE", 1f, nextLens)
        under += stripItem(below, "ZOOM", 1f, nextZoom)
        under += stripItem(below, "SUONO", 1f) { switchSound() }
        under += stripItem(below, "ISTOGR.", 1f) { switchGraph() }
        under += stripItem(below, "SUPER 35", 1.1f) { switchCamera(Ptp.SUPER35) }
        under += stripItem(below, "GAMMA", 1f) { switchCamera(Ptp.GAMMA) }
        under += stripItem(below, "MAPPA", 1f) { switchCamera(Ptp.FOCUS_MAP) }
        fitLabels(below)
        underBar = below
        stage.addView(below, FrameLayout.LayoutParams(ui.match, ui.wrap, Gravity.BOTTOM))
        val strip = ui.dp(48)
        // dopo un tocco: il fuoco resta lì finché non si tocca questo
        focusPill = focusChip()
        zoomPill = zoomChip()
        // l'istogramma e il suono, uno sopra l'altro in basso a destra
        val column = ui.column()
        monitorExposure = ExposureMeter(this, glass = true).also {
            column.addView(it, LinearLayout.LayoutParams(ui.dp(176), ui.dp(38)).apply { bottomMargin = ui.dp(6) }) }
        monitorGraph = HistogramView(this, glass = true).also { column.addView(it, LinearLayout.LayoutParams(ui.dp(176), ui.dp(58))) }
        meter = SoundMeter(this).apply { visibility = View.GONE }.also {
            column.addView(it, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { topMargin = ui.dp(6) }) }
        gauges = column.also { stage.addView(it, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = ui.dp(10); bottomMargin = strip + ui.dp(10) }) }
        pills = ui.row().apply {
            for (pill in listOf(zoomPill, focusPill)) addView(pill, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply {
                leftMargin = ui.dp(4); rightMargin = ui.dp(4) })
        }.also { stage.addView(it, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = strip + ui.dp(10) }) }
        paintPill()
        monitorSelector = selector(dark = true).also { stage.addView(it.root,
            FrameLayout.LayoutParams(ui.dp(DIAL_WIDTH), ui.match, Gravity.START).apply { topMargin = strip; bottomMargin = strip }) }
        val list = ui.column().apply { setPadding(ui.dp(14), ui.dp(10), ui.dp(10), ui.dp(14)) }
        panelList = list
        panel = android.widget.ScrollView(this).apply {
            setBackgroundColor(0xB3060A10.toInt())
            isVerticalScrollBarEnabled = false
            isClickable = true
            visibility = View.GONE
            addView(list)
        }.also { stage.addView(it, FrameLayout.LayoutParams(ui.dp(290), ui.match, Gravity.START).apply { topMargin = strip; bottomMargin = strip }) }
        // il menu e la ghiera stanno fra le due strisce, che restano da toccare; coi caratteri grandi sono più alte
        val fit = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> stage.post { fitStrips() } }
        bar.addOnLayoutChangeListener(fit)
        below.addOnLayoutChangeListener(fit)
    }

    /** Il menu, la ghiera, il pulsante del fuoco e il mirino stanno fra le due strisce; nascoste, tutto lo spazio è libero. */
    private fun fitStrips() {
        // l'esposizione sta in basso a destra: sopra la striscia, o nell'angolo se è nascosta
        if (infoHidden) (gauges?.layoutParams as? FrameLayout.LayoutParams)?.let {
            if (it.bottomMargin != ui.dp(8)) { it.bottomMargin = ui.dp(8); gauges?.layoutParams = it }
        }
        val above = infoBar?.height ?: return
        val below = underBar?.height ?: return
        if (above == 0 || below == 0) return
        fun margins(view: View?, top: Int, bottom: Int) {
            val params = view?.layoutParams as? FrameLayout.LayoutParams ?: return
            if (params.topMargin == top && params.bottomMargin == bottom) return
            params.topMargin = top
            params.bottomMargin = bottom
            view.layoutParams = params
        }
        margins(panel, above, below)
        margins(monitorSelector?.root, above, below)
        margins(pills, 0, below + ui.dp(10))
        if (!infoHidden) margins(gauges, 0, below + ui.dp(10))
        monitorView?.covered = if (infoHidden) 0 else above
        monitorView?.coveredBelow = if (infoHidden) 0 else below
    }

    /** Il pannello entra da sinistra; [code]: l'impostazione da far vedere. */
    private fun showPanel(open: Boolean, code: Int? = null) {
        val view = panel ?: return
        if (open && selecting != 0) select(0)
        logo?.open = open
        if (open != panelOpen) {
            panelOpen = open
            val away = -ui.dp(290).toFloat()
            view.animate().cancel()
            if (open) {
                view.translationX = away
                view.visibility = View.VISIBLE
                view.animate().translationX(0f).setDuration(180).withEndAction(null).start()
            } else {
                view.animate().translationX(away).setDuration(150).withEndAction { view.visibility = View.GONE }.start()
            }
        }
        if (open && code != null) view.post { panelRows[code]?.let { view.smoothScrollTo(0, it.view.top) } }
    }

    private fun renderInfoVisibility() {
        val shown = if (infoHidden) View.GONE else View.VISIBLE
        infoBar?.visibility = shown
        underBar?.visibility = shown
        sideColumn?.visibility = shown
        hiddenRec?.visibility = if (infoHidden) View.VISIBLE else View.GONE
        hiddenEye?.visibility = if (infoHidden) View.VISIBLE else View.GONE
        monitor?.requestApplyInsets()
        monitorView?.covered = if (infoHidden) 0 else infoBar?.height?.takeIf { it > 0 } ?: ui.dp(48)
        monitorView?.coveredBelow = if (infoHidden) 0 else underBar?.height?.takeIf { it > 0 } ?: ui.dp(48)
        paintPill()
        paintZoom()
        paintGraph()
        hear()
        if (infoHidden) {
            showPanel(false)
            selecting = 0
        }
        renderSelector()
        fitStrips()
    }

    /** Una voce di una striscia: sopra l'icona e l'etichetta, sotto il valore. */
    private class Item(val view: View, val label: TextView, val value: TextView)

    private fun stripItem(into: LinearLayout, label: String, weight: Float, tap: () -> Unit): Item {
        val item = ui.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setOnClickListener { tap() }
        }
        val name = ui.text(label, 10.5f, ui.color(R.color.on_header_muted), bold = true).apply {
            maxLines = 1
            gravity = Gravity.CENTER
        }
        item.addView(name, LinearLayout.LayoutParams(ui.wrap, ui.wrap))
        // se lo spazio è poco la scritta si stringe, non si taglia
        val value = ui.text("", 15f, ui.color(R.color.on_header), bold = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(8, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        item.addView(value, LinearLayout.LayoutParams(ui.match, ui.dp(22)))
        into.addView(item, LinearLayout.LayoutParams(0, ui.wrap, weight).apply { leftMargin = ui.dp(2); rightMargin = ui.dp(2) })
        return Item(item, name, value)
    }

    /** Tante voci in fila: ognuna prende lo spazio della sua etichetta, e se non ci stanno tutte le etichette si stringono un po'. */
    private fun fitLabels(strip: LinearLayout) {
        val icon = ui.dp(14 + 4)
        // i margini, e un filo d'aria: rimpicciolendo, la scritta non viene larga giusta al punto
        val gap = ui.dp(4 + 3)
        val metrics = resources.displayMetrics
        // il lato lungo: qui si sta in orizzontale, o ci si sta per girare. Accanto c'è la colonna dei pulsanti
        val room = maxOf(metrics.widthPixels, metrics.heightPixels) - ui.dp(92 + 16)
        val widths = under.map { it.label.paint.measureText(it.label.text.toString()) }
        val shrink = ((room - under.size * (icon + gap)) / widths.sum()).coerceIn(0.6f, 1f)
        under.forEachIndexed { i, item ->
            item.label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, item.label.textSize * shrink)
            item.label.minWidth = kotlin.math.ceil(widths[i] * shrink).toInt() + icon + ui.dp(3)
            (item.view.layoutParams as LinearLayout.LayoutParams).weight = widths[i] * shrink + icon + ui.dp(3)
        }
        strip.requestLayout()
    }

    /** L'icona davanti a una scritta. */
    private fun lead(view: TextView, icon: Int, tint: Int, size: Int, gap: Int) {
        val image = getDrawable(icon)?.mutate() ?: return
        image.setTint(tint)
        image.setBounds(0, 0, ui.dp(size), ui.dp(size))
        view.setCompoundDrawablesRelative(image, null, null, null)
        view.compoundDrawablePadding = ui.dp(gap)
    }

    /** Le icone sotto il video in verticale: azzurre quelle accese; sotto c'è il nome, o il valore scelto. */
    private fun paintTools() {
        if (deckTools.size < 5) return
        fun paint(i: Int, icon: Int, text: String, on: Boolean, name: String) {
            val (image, label) = deckTools[i]
            image.setImageResource(icon)
            image.imageTintList = android.content.res.ColorStateList.valueOf(ui.color(if (on) R.color.accent else R.color.on_header))
            label.text = text
            label.setTextColor(ui.color(if (on) R.color.accent else R.color.on_header_muted))
            (image.parent as View).contentDescription = name
        }
        fun state(on: Boolean) = if (on) "sì" else "no"
        paint(0, guidesIcon(), "Linee e mirino", guided(), "Linee e mirino: ${guidesText()}")
        paint(1, R.drawable.ic_peaking, "Contorno e zebra", zebra || peaking(), "Contorno e zebra: ${aidsText()}")
        paint(2, R.drawable.ic_lens, if (lens == 1f) "Lente" else Anamorphic.label(lens), lens != 1f, "Lente: ${Anamorphic.label(lens)}")
        paint(3, R.drawable.ic_zoom, if (zoom == Magnify.OFF) "Zoom" else Magnify.label(zoom), zoom != Magnify.OFF, "Zoom: ${Magnify.label(zoom)}")
        paint(4, R.drawable.ic_power, "Video", videoOn, "Video: ${state(videoOn)}")
    }

    /** La striscia in basso a schermo intero: azzurra l'icona di quello che è acceso, spento tutto grigio. */
    private fun paintUnder() {
        peakPainted = peaking()
        paintTools()
        if (under.size < UNDER) return
        fun paint(item: Item, icon: Int, text: String, on: Boolean) = paintItem(item, icon, text, on)
        paint(under[0], guidesIcon(), guidesText(), guided())
        paint(under[1], R.drawable.ic_peaking, aidsText(), zebra || peaking())
        paint(under[2], R.drawable.ic_lens, Anamorphic.label(lens), lens != 1f)
        paint(under[3], R.drawable.ic_zoom, Magnify.label(zoom), zoom != Magnify.OFF)
        paint(under[4], R.drawable.ic_mic, if (sound) "Sì" else "No", sound)
        paint(under[5], R.drawable.ic_histogram, if (graph) "Sì" else "No", graph)
        paintSwitches()
    }

    private fun paintItem(item: Item, icon: Int, text: String, on: Boolean) {
        lead(item.label, icon, ui.color(if (on) R.color.accent else R.color.on_header_muted), 14, 4)
        if (item.value.text.toString() != text) item.value.text = text
        item.value.setTextColor(ui.color(if (on) R.color.on_header else R.color.on_header_muted))
        item.view.contentDescription = "${item.label.text}: $text"
    }

    /** Un valore della striscia; toccandolo si apre la sua ghiera (o il pannello, se non si può cambiare). */
    private fun infoItem(into: LinearLayout, info: Info) {
        val item = stripItem(into, info.label, info.weight) {
            if (source(info.code) != null) select(info.code) else showPanel(true, info.code)
        }
        lead(item.label, infoIcon(info.code), ui.color(R.color.accent), 11, 3)
        infoValues[info.code] = item.value
    }

    /** I valori della striscia e del pannello; si ricostruiscono solo se cambia quali ci sono o quali si possono cambiare. */
    private fun renderInfo(s: Sony) {
        val left = infoLeft ?: return
        val right = infoRight ?: return
        val list = panelList ?: return
        val props = liveProps(s) + listOf(Ptp.CROPPING, 0xD24A, 0xD249).mapNotNull { s.prop(it) }
        fun changeable(p: Ptp.Prop) = choosable(s, p) || (p.code in s.steps && !automatic(s, p.code))
        val key = props.joinToString { "${it.code}:${changeable(it)}:${automatic(s, it.code)}" }
        if (key != panelKey) {
            panelKey = key
            infoValues.clear()
            left.removeAllViews()
            right.removeAllViews()
            for (info in onLeft) if (props.any { it.code == info.code }) infoItem(left, info)
            for (info in onRight) if (props.any { it.code == info.code }) infoItem(right, info)
            panelRows.clear()
            list.removeAllViews()
            panelZebra = panelLine(list, R.drawable.ic_zebra, "Zebra, solo sul telefono") { select(ZEBRA) }.value
            panelPeak = panelLine(list, R.drawable.ic_peaking, "Effetto contorno, solo sul telefono") { select(PEAK) }.value
            panelTint = panelLine(list, R.drawable.ic_palette, "Colore del contorno") { select(PEAK_TINT) }.value
            for (p in props) panelRow(list, p, changeable(p), automatic(s, p.code))
            paintGuides()
        }
        for (p in props) {
            infoValues[p.code]?.let { value ->
                val text = Ptp.brief(p)
                if (value.text.toString() != text) value.text = text
            }
            panelRows[p.code]?.value?.text = if (p.code == 0xD24A || p.code == 0xD249) Ptp.brief(p) else Ptp.format(p)
        }
    }

    private fun panelRow(list: LinearLayout, p: Ptp.Prop, changeable: Boolean, automatic: Boolean) {
        val name = when (p.code) {
            0xD24A -> "Spazio per i video"
            0xD249 -> "Spazio per le foto"
            else -> Ptp.propNames[p.code] ?: Ptp.hex(p.code)
        }
        panelRows[p.code] = panelLine(list, infoIcon(p.code), if (automatic) "$name · automatico" else name,
            if (changeable) ({ select(p.code) }) else null)
    }

    /** Una riga del pannello: icona, etichetta e valore; se si può cambiare, toccandola si apre la ghiera. */
    private fun panelLine(list: LinearLayout, icon: Int, label: String, open: (() -> Unit)?): PanelRow {
        val row = ui.row().apply { setPadding(0, ui.dp(6), 0, ui.dp(6)) }
        row.addView(android.widget.ImageView(this).apply {
            setImageResource(icon)
            imageTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.accent))
        }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)).apply { rightMargin = ui.dp(10) })
        val texts = ui.column()
        texts.addView(ui.text(label, 11.5f, ui.color(R.color.on_header_muted)))
        val value = ui.text("", 15f, ui.color(R.color.on_header), bold = true)
        texts.addView(value)
        row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        if (open != null) {
            row.addView(opens(R.color.on_header_muted), LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)).apply { rightMargin = ui.dp(4) })
            ui.touchable(row, 10)
            row.setOnClickListener {
                showPanel(false)
                selecting = 0 // se la ghiera era già aperta lì, resta aperta
                open()
            }
        }
        list.addView(row, ui.lp())
        return PanelRow(row, value)
    }

    /** Le barre di Android: a schermo intero spariscono (tornano un momento strisciando dal bordo). */
    @Suppress("DEPRECATION")
    private fun bars(visible: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = window.insetsController ?: return
            controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (visible) controller.show(WindowInsets.Type.systemBars()) else controller.hide(WindowInsets.Type.systemBars())
        } else {
            val hidden = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            val decor = window.decorView
            decor.systemUiVisibility = if (visible) decor.systemUiVisibility and hidden.inv() else decor.systemUiVisibility or hidden
        }
    }

    // ---- il pulsante rosso

    private var recBusy = false
    /** Col protocollo 200 la fotocamera non dice se registra: vale l'ultimo comando. */
    private var recGuess = false
    /** Quando la fotocamera ha accettato l'ultimo avvio. */
    private var recPressed = 0L

    private fun recording(s: Sony) = if (s.protocol >= 300) s.prop(0xD197)?.value == 2L else recGuess

    private fun recButton(ring: Int) = RecButton(this, ui.color(R.color.rec), ring).apply { setOnClickListener { toggleRec() } }

    // ---- i preset: più impostazioni della fotocamera con un tocco

    /** Il pulsante dei preset, sotto il Rec. */
    private fun presetChip(icon: Boolean) = ui.chip("Preset", ui.color(R.color.on_header), 0xFF141B27.toInt()) { presets() }.apply {
        gravity = Gravity.CENTER
        setPadding(ui.dp(6), 0, ui.dp(6), 0)
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ui.color(R.color.ripple)),
            ui.square(0xFF141B27.toInt(), 0xFF2A3546.toInt()), null)
        if (icon) lead(this, R.drawable.ic_tune, ui.color(R.color.on_header), 15, 5)
        contentDescription = "Preset: più impostazioni della fotocamera con un tocco"
    }

    /** L'elenco dei preset: un tocco li manda alla fotocamera, tenendo premuto si cambiano. */
    private fun presets() {
        val s = sony ?: return
        val list = Presets.load(Store.get(this).prefs)
        val box = ui.column().apply { setPadding(ui.dp(22), ui.dp(4), ui.dp(22), ui.dp(4)) }
        lateinit var dialog: AlertDialog
        box.addView(ui.text("Tocca un preset: le impostazioni vanno alla fotocamera tutte insieme. Tienilo premuto per cambiarlo o toglierlo.",
            13f, ui.color(R.color.muted)), ui.lp(bottom = 6))
        if (list.isEmpty()) box.addView(ui.text("Nessun preset: salva le impostazioni di adesso.", 14f, ui.color(R.color.muted)), ui.lp(top = 8, bottom = 8))
        list.forEachIndexed { i, preset ->
            if (i > 0) ui.divider(box)
            val row = ui.column().apply { setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(10)) }
            row.addView(ui.medium(ui.text(preset.name, 15.5f)), ui.lp())
            row.addView(ui.text(preset.summary(), 12.5f, ui.color(R.color.muted)), ui.lp(top = 2))
            ui.touchable(row, 6)
            row.setOnClickListener { dialog.dismiss(); applyPreset(s, preset) }
            row.setOnLongClickListener { dialog.dismiss(); editPreset(s, i); true }
            box.addView(row, ui.lp())
        }
        box.addView(ui.soft("Salva le impostazioni di adesso") { dialog.dismiss(); newPreset(s) }, ui.lp(top = 12, bottom = 8))
        dialog = AlertDialog.Builder(this).setTitle("Preset")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setNegativeButton("Chiudi", null).show()
    }

    private fun editPreset(s: Sony, index: Int) {
        val prefs = Store.get(this).prefs
        val list = Presets.load(prefs)
        val preset = list.getOrNull(index) ?: return
        AlertDialog.Builder(this).setTitle(preset.name)
            .setItems(arrayOf("Aggiorna con le impostazioni di adesso", "Rinomina", "Elimina")) { _, which ->
                when (which) {
                    0 -> newPreset(s, index)
                    1 -> namePreset(preset.name) { name -> Presets.save(prefs, list.toMutableList().apply { set(index, Preset(name, preset.values)) }) }
                    else -> {
                        Presets.save(prefs, list.filterIndexed { i, _ -> i != index })
                        Toast.makeText(this, "Preset «${preset.name}» tolto", Toast.LENGTH_SHORT).show()
                    }
                }
            }.setNegativeButton("Annulla", null).show()
    }

    /** Si sceglie cosa mettere nel preset, coi valori di adesso; poi il nome. [replace]: quello da aggiornare. */
    private fun newPreset(s: Sony, replace: Int? = null) {
        val prefs = Store.get(this).prefs
        val old = replace?.let { Presets.load(prefs).getOrNull(it) }
        fun now(code: Int) = s.prop(code) ?: if (code == Presets.FPS) s.prop(0xD0D0) else null
        val codes = Presets.ORDER.filter { now(it) != null }
        if (codes.isEmpty()) {
            Toast.makeText(this, "La fotocamera non dà ancora le impostazioni: riprova fra un attimo.", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = codes.map { "${Presets.names[it]}: ${Presets.full(it, now(it)!!.value)}" } + "Registrazione: sempre la più alta che c'è"
        val oldCodes = old?.values?.map { it.first }?.toSet()
        val oldHighest = old?.values?.any { it.first == Ptp.RECORDING && it.second == Presets.MAX }
        val checked = BooleanArray(labels.size) { i ->
            if (i < codes.size) {
                val code = codes[i]
                if (oldCodes != null) code in oldCodes && !(code == Ptp.RECORDING && oldHighest == true)
                else code in Presets.USUAL && code != Ptp.RECORDING
            } else oldHighest ?: (Ptp.RECORDING in codes)
        }
        AlertDialog.Builder(this).setTitle("Cosa mettere nel preset")
            .setMultiChoiceItems(labels.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Avanti") { _, _ ->
                val chosen = codes.filterIndexed { i, _ -> checked[i] }.toSet()
                val made = Presets.capture("", s.props, chosen, checked.last())
                if (made.values.isEmpty()) {
                    Toast.makeText(this, "Non hai scelto niente.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                namePreset(old?.name ?: Presets.suggestedName(made.values)) { name ->
                    val list = Presets.load(prefs).toMutableList()
                    val preset = Preset(name, made.values)
                    if (replace != null && replace < list.size) list[replace] = preset else list += preset
                    Presets.save(prefs, list)
                    Toast.makeText(this, "Preset «$name» salvato", Toast.LENGTH_SHORT).show()
                }
            }.setNegativeButton("Annulla", null).show()
    }

    private fun namePreset(start: String, done: (String) -> Unit) {
        val input = android.widget.EditText(this).apply {
            setText(start)
            setSelection(text.length)
            isSingleLine = true
        }
        val frame = FrameLayout(this).apply { setPadding(ui.dp(22), ui.dp(4), ui.dp(22), 0); addView(input) }
        AlertDialog.Builder(this).setTitle("Nome del preset").setView(frame)
            .setPositiveButton("Salva") { _, _ -> done(input.text.toString().trim().ifEmpty { start }) }
            .setNegativeButton("Annulla", null).show()
    }

    /**
     * Manda il preset alla fotocamera, un'impostazione alla volta nell'ordine giusto: si rilegge prima di ognuna, perché
     * le scelte cambiano (la registrazione dipende da formato e fotogrammi). Alla fine si controlla cosa ha preso davvero.
     */
    private fun applyPreset(s: Sony, preset: Preset) {
        if (recording(s)) {
            Toast.makeText(this, "Mentre registri la fotocamera non cambia formato e fotogrammi: ferma prima.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Metto «${preset.name}»…", Toast.LENGTH_SHORT).show()
        work {
            val problems = ArrayList<String>()
            val sent = ArrayList<Triple<Int, String, Long>>()
            for ((asked, value) in Presets.sorted(preset.values)) {
                s.readProps()
                val code = if (asked == Presets.FPS && s.prop(asked) == null) 0xD0D0 else asked
                val name = Presets.names[asked] ?: Ptp.hex(asked)
                val p = s.prop(code)
                val target = p?.let { Presets.resolve(it, value) }
                when {
                    p == null -> problems += "$name: questa fotocamera non lo dà"
                    automatic(s, code) -> problems += "$name: in questo modo lo decide la fotocamera"
                    !p.writable || !p.enabled -> problems += "$name: adesso non si può cambiare"
                    target == null -> problems += "$name: ${Presets.full(asked, value)} non c'è fra le scelte"
                    else -> {
                        sent += Triple(code, name, target)
                        if (p.value != target) {
                            val answer = s.set(p, target)
                            if (answer != Ptp.OK) problems += "$name: la fotocamera risponde ${Ptp.hex(answer)}"
                            Thread.sleep(150)
                        }
                    }
                }
            }
            Thread.sleep(300)
            s.readProps()
            for ((code, name, target) in sent) {
                val now = s.prop(code) ?: continue
                if (now.value != target && problems.none { it.startsWith("$name:") }) problems += "$name: è rimasto ${Ptp.format(now)}"
            }
            main.post {
                if (sony !== s) return@post
                lastReport = s.report()
                renderLive()
                if (problems.isEmpty()) Toast.makeText(this, "«${preset.name}»: fatto", Toast.LENGTH_SHORT).show()
                else AlertDialog.Builder(this).setTitle("«${preset.name}»: fatto in parte")
                    .setMessage(problems.joinToString("\n")).setPositiveButton("Ok", null).show()
            }
        }
    }

    /** Avvia la registrazione, o la ferma se sta registrando; poi si rilegge per vedere se l'ha fatto davvero. */
    private fun toggleRec(stop: Boolean = false) {
        val s = sony ?: return
        if (recBusy) return
        recBusy = true
        val start = !stop && !recording(s)
        work {
            try {
                val code = s.movie(start)
                main.post {
                    if (code != Ptp.OK) Toast.makeText(this, "La fotocamera risponde ${Ptp.hex(code)}", Toast.LENGTH_SHORT).show()
                    else {
                        recGuess = start
                        if (start) recPressed = SystemClock.elapsedRealtime()
                    }
                    main.postDelayed({ reread(s) {} }, 400)
                    main.postDelayed({
                        reread(s) {
                            if (code == Ptp.OK && start && !recording(s)) Toast.makeText(this,
                                "La registrazione non è partita: sulla fotocamera metti il modo Video.", Toast.LENGTH_LONG).show()
                        }
                    }, 1500)
                }
            } finally {
                main.postDelayed({ recBusy = false }, 600)
            }
        }
    }

    private fun reread(s: Sony, then: () -> Unit) {
        if (sony !== s) return
        worker.execute {
            val ok = runCatching { s.readProps() }.getOrDefault(false)
            main.post {
                if (ok && sony === s) {
                    renderLive()
                    then()
                }
            }
        }
    }

    /**
     * Chiede un fotogramma e, quando è sullo schermo, il prossimo. Passa per lo stesso filo dei comandi, uno alla
     * volta: così la registrazione e le impostazioni trovano sempre il loro posto fra un fotogramma e l'altro.
     */
    private fun nextFrame() {
        val s = sony ?: return
        // nella scheda coi valori il video non si vede: si lascia il cavo libero
        if (!videoOn || !resumed || framePending || (listTab && monitor == null)) return
        framePending = true
        val measure = graph && (deckShown || (monitor != null && !infoHidden))
        // la mappa si chiede tre volte al secondo: in mezzo resta quella di prima
        val map = mapped(s)
        val asking = map && SystemClock.elapsedRealtime() - screenAsked > 300
        if (asking) screenAsked = SystemClock.elapsedRealtime()
        // l'esposizione si guarda mentre si gira il diaframma: ogni due secondi sarebbe troppo tardi
        val metering = s.prop(Ptp.MEASURED) != null && (deckShown || monitor != null) && SystemClock.elapsedRealtime() - exposureRead > 500
        if (metering) exposureRead = SystemClock.elapsedRealtime()
        val look = developing(s)
        val outline = peaking()
        val flat = look == null && Gamma.look(s.prop(0xD23F)?.value, null) != null
        worker.execute {
            var picture: Bitmap? = null
            var stripes: Bitmap? = null
            var colors: Array<FloatArray>? = null
            var screen: Bitmap? = null
            var edges: Bitmap? = null
            var failure: String? = null
            try {
                picture = s.liveImage()?.let { BitmapFactory.decodeByteArray(it.data, it.start, it.data.size - it.start,
                    BitmapFactory.Options().apply { inMutable = look != null }) }
                if (zebra) stripes = picture?.let { Zebra.of(it, zebraLevel) }
                if (measure) colors = picture?.let { Histogram.of(it) }
                // dopo la zebra e l'istogramma, che devono misurare quello che si registra
                if (look != null) picture?.let { Gamma.develop(it, look) }
                if (outline) edges = picture?.let { Peaking.of(it, peakLevel, peakTint, flat) }
                if (metering) runCatching { s.readProps() }
                if (asking && picture != null) screen = readScreen(s)
                else if (!map) s.screenOff()
            } catch (e: Exception) {
                failure = e.message ?: e.javaClass.simpleName
            }
            main.post {
                framePending = false
                if (metering && sony === s) paintExposure(s)
                if (sony === s && videoOn) {
                    frameErrors = if (failure == null) 0 else frameErrors + 1
                    if (picture != null) {
                        frame = picture
                        frameZebra = stripes
                        frameEdges = edges.takeIf { peaking() }
                        frameColors = colors
                        frameTime = SystemClock.elapsedRealtime()
                    }
                    if (screen != null) {
                        frameScreen = screen
                        screenTime = SystemClock.elapsedRealtime()
                    } else if (!map || SystemClock.elapsedRealtime() - screenTime > 2000) frameScreen = null
                    if (!map) screenTold = false
                    else if (s.screenLost && !screenTold) {
                        screenTold = true
                        Toast.makeText(this, "La mappa è accesa, ma la Sony non la manda al telefono: guardala sul suo schermo.", Toast.LENGTH_LONG).show()
                    }
                    if (frameErrors >= 3) {
                        videoOn = false
                        frame = null
                        videoError = "Il video si è fermato: $failure"
                    }
                    renderVideo()
                }
                main.removeCallbacks(frameTick)
                main.postDelayed(frameTick, if (picture != null) 10 else 50)
            }
        }
    }

    private var live: android.widget.LinearLayout? = null

    /** La fotocamera collegata sta tutta nell'intestazione, senza allungarla: modello, versione e collegamento. */
    private fun renderHeader(s: Sony?) {
        page.title?.text = s?.let { "${it.info.manufacturer.removeSuffix(" Corporation")} ${it.info.model}".trim() } ?: "La Sony"
        page.subtitle?.text = s?.let { "Versione ${it.info.version}" } ?: ""
        headerStatus.text = if (s != null) status else ""
        headerStatus.setTextColor(ui.color(if (s != null && !trying && (s.remote || s.info.files)) R.color.ok else R.color.warn))
    }

    private fun render() {
        val body = page.body
        body.removeAllViews()
        live = null
        liveKey = ""
        videoRec = null
        changes = null
        if (monitor == null) setZoom(Magnify.OFF)
        dropDeck()
        val s = sony
        renderHeader(s)
        if (s == null || !s.remote || !s.camera.video) showPage(true)
        else buildDeck()

        if (s == null) {
            val card = ui.card(body)
            if (status.isNotEmpty()) card.addView(ui.text(status, 15f), ui.lp(bottom = 6))
            if (error.isNotEmpty()) card.addView(ui.text(error, 14.5f, ui.color(R.color.error)), ui.lp(bottom = 6))
            if (!busy) {
                card.addView(ui.text("Col cavo USB-C", 17f, bold = true), ui.lp(top = if (status.isEmpty() && error.isEmpty()) 0 else 8, bottom = 10))
                ui.step(card, 1, "Sulla fotocamera accendi «Remoto PC» col collegamento via USB (menu Rete › Trasf./Remoto › " +
                    "Funz. Remoto PC). Per leggere le clip invece metti Modo collegam. USB su «MTP».")
                ui.step(card, 2, "Collega la A7 IV al telefono con un cavo USB-C (quello della ricarica va bene se porta i dati).")
                ui.step(card, 3, "Se la fotocamera chiede cosa fare, scegli «Ripresa remota» o «Trasferimento contenuti». Se " +
                    "Android chiede se aprire Ciak, rispondi sì.")
                card.addView(ui.button("Cerca la fotocamera") { wifiMode = false; connect() }, ui.lp(top = 4, bottom = 4))

                val trial = ui.card(body)
                ui.menuRow(trial, "Prova senza fotocamera", "Una fotocamera finta, per vedere com'è fatta l'app", R.drawable.ic_videocam) { demo(home = false) }

                val air = ui.card(body)
                ui.menuRow(air, "Senza cavo, col Wi-Fi", if (airOpen) "Tocca per chiudere" else "Tocca per vedere come si fa",
                    R.drawable.ic_wifi, trail = arrow(airOpen)) { airOpen = !airOpen; render() }
                if (airOpen) {
                    air.addView(ui.text("Sulla fotocamera (MENU › Rete, l'icona del globo):", 14f), ui.lp(top = 8, bottom = 12))
                    ui.step(air, 1, "Opzione rete › Imp. di autentic. acc.: Disattiv. (Ciak non la sa ancora fare).")
                    ui.step(air, 2, "Wi-Fi › Collegamento Wi-Fi: Attiv. (senza, la ripresa remota non si accende); poi " +
                        "Coll/Ripr. rem. › Funz. ripr. remota › Ripresa remota: Attiv. (non «Conn. smartphone», che aspetta la " +
                        "Creators' App).")
                    ui.step(air, 3, "Più semplice, Wi-Fi Direct: lì stesso «Info. Wi-Fi Direct» mostra nome (DIRECT-…) e password; " +
                        "collega il telefono a quella rete dalle impostazioni Wi-Fi di Android (dirà «senza internet»: va " +
                        "bene) e torna qui.")
                    ui.step(air, 4, "Oppure con un punto di accesso (il Wi-Fi di casa o l'hotspot del telefono): Wi-Fi › Connessione " +
                        "Wi-Fi: Attiv., Wi-Fi › Imp. man. punt. acc., scegli la rete; poi Funz. ripr. remota › " +
                        "Associazione, qui «Cerca sul Wi-Fi» e conferma sulla fotocamera.")
                    air.addView(ui.text("Se l'app Creators' App della Sony è collegata, scollegala: col telefono collegato la " +
                        "fotocamera non accetta comandi da fuori. I nomi del menu possono essere un po' diversi.", 13.5f,
                        ui.color(R.color.muted)), ui.lp(bottom = 14))
                    air.addView(ui.button("Cerca sul Wi-Fi") { wifi() }, ui.lp(bottom = 8))
                    air.addView(ui.soft("Scrivi l'indirizzo a mano") { askAddress() }, ui.lp(bottom = 4))
                }
            }
            report(body)
            return
        }

        if (error.isNotEmpty()) ui.card(body).addView(ui.text(error, 14f, ui.color(R.color.error)), ui.lp(bottom = 4))

        if (trying) demoCard(body, s)
        if (s.remote) {
            if (!s.camera.video) shutterRow(ui.card(body, "Comandi"))
            live = ui.card(body, "Impostazioni")
            renderLive()
        }

        if (s.info.files) {
            val clips = ui.card(body, "Le clip sulla scheda")
            clips.addView(ui.text("Leggo i file XML che la Sony scrive accanto a ogni video (ora, durata, fotogrammi, " +
                "profilo) e li metto in un progetto: si abbinano da sole alle riprese col ciak battuto prima.",
                14f, ui.color(R.color.muted)), ui.lp())
            clips.addView(ui.button(if (busy) status else "Leggi le clip") { readClips(s) }, ui.lp(top = 12, bottom = 4))
        } else if (!s.remote) {
            val card = ui.card(body, "Cosa fare")
            card.addView(ui.text("Sulla fotocamera metti il collegamento USB su «MTP» per leggere le clip, o accendi " +
                "«Remoto PC» per comandarla; poi scollega e ricollega il cavo.", 14f, ui.color(R.color.muted)))
        }

        if (trying) return // niente rapporti: non direbbero niente della fotocamera vera
        val tools = ui.card(body)
        ui.menuRow(tools, "Strumenti", "Ultimi cambi, esperimenti e il rapporto per Claude", R.drawable.ic_tune,
            trail = arrow(toolsOpen)) { toolsOpen = !toolsOpen; render() }
        if (toolsOpen) {
            if (s.remote) lab(body, s)
            report(body)
        }
    }

    /** In cima durante la prova: che è finta, foto o video, e come si esce. */
    private fun demoCard(body: LinearLayout, s: Sony) {
        val camera = s.camera as? DemoCamera ?: return
        val card = ui.card(body, "È una prova")
        card.addView(ui.text("La fotocamera è finta e non registra niente. Tutto il resto funziona come con quella vera: il video è in " +
            "«Camera», qui sotto.", 14f, ui.color(R.color.muted)), ui.lp(bottom = 12))
        val row = ui.row()
        fun add(view: View, left: Int) = row.addView(view, LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { leftMargin = ui.dp(left) })
        add(ui.soft(if (camera.photo) "Passa al video" else "Passa alle foto") {
            camera.photo = !camera.photo
            reread(s) { render() }
        }, 0)
        add(ui.soft("Esci dalla prova") { leave() }, 8)
        card.addView(row, ui.lp(bottom = 4))
    }

    /** Aperti o chiusi: gli strumenti e le istruzioni del Wi-Fi. */
    private var toolsOpen = false
    private var airOpen = false

    private fun arrow(open: Boolean): View = android.widget.ImageView(this).apply {
        setImageResource(R.drawable.ic_chevron)
        imageTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.muted))
        rotation = if (open) -90f else 90f
    }

    /** Gli strumenti per scoprire i codici della Sony. */
    private fun lab(body: LinearLayout, s: Sony) {
        val found = ui.card(body, "Ultimi cambi")
        found.addView(ui.text("Prima tocca «Segna» e scegli cosa stai per mettere, poi cambialo sulla fotocamera: " +
            "qui compare quale codice è cambiato, e nel rapporto si vede accanto al segno.", 13.5f, ui.color(R.color.muted)), ui.lp(bottom = 6))
        changes = ui.text("", 13.5f).also { found.addView(it, ui.lp()) }
        found.addView(ui.soft("Segna cosa stai cambiando") { mark(s) }, ui.lp(top = 10, bottom = 4))
        renderLive()

        val test = ui.card(body, "Esperimenti")
        ui.menuRow(test, if (newer) "Prova il protocollo Sony 200" else "Torna al protocollo Sony 300",
            "Ora è il ${s.protocol}: ${s.props.size} impostazioni lette",
            R.drawable.ic_refresh) {
            if (stopFirst()) return@menuRow
            newer = !newer
            disconnect()
            status = ""
            render()
            main.postDelayed({ if (wifiMode) wifi(prefs.getString("wifi", null)) else connect() }, 600)
        }
    }

    /** Una riga delle impostazioni: toccandola si apre la sua ghiera. */
    private class LiveRow(val view: View, val value: TextView)

    private val rows = LinkedHashMap<Int, LiveRow>()
    private var liveKey = ""
    private var rec: android.widget.TextView? = null
    private var changes: android.widget.TextView? = null
    private val recClock = RecClock()
    /** Quello che segue il tempo nella scheda («restano 69 min»): fra una lettura e l'altra cambia solo il tempo. */
    private var recRest = ""

    private val shown = listOf(0x500E, 0xD23F, Ptp.GAMMA, 0xD241, Ptp.RECORDING, Ptp.SUPER35, 0xD286, 0xD20D, 0x5007, 0xD21E, Ptp.MEASURED, 0x5010, 0x5005, 0xD20F, 0x500A,
        Ptp.FOCUS_MAP, Ptp.MAGNIFIER_TIME, Ptp.MAGNIFIER_AF, Ptp.MAGNIFIER_START, 0x500B, 0xD201, 0xD218, 0x5001)

    /** Si sceglie fra i valori della fotocamera (protocollo 300) o si va a scatti (200). Il modo lo decide la ghiera della fotocamera. */
    private fun choosable(s: Sony, p: Ptp.Prop) = p.code != 0x500E && p.writable && p.enabled && p.choices.size > 1 &&
        Ptp.position(p) >= 0 && !automatic(s, p.code)

    /**
     * Diaframma e tempo che decide la fotocamera: in P (e auto) tutti e due, in A il tempo, in S il diaframma.
     * La fotocamera accetta il cambio ma non lo fa (provato in Video P).
     */
    private fun automatic(s: Sony, code: Int): Boolean {
        val m = ((s.prop(0x500E)?.value ?: 0L) and 0xFFFF).toInt()
        val program = m == 2 || m == 0x8050 || m == 0x8000 || m == 0x8001
        return when (code) {
            0x5007 -> program || m == 4 || m == 0x8052
            0xD20D -> program || m == 3 || m == 0x8051
            else -> false
        }
    }

    /** Le impostazioni da mostrare, nell'ordine di [shown]. */
    private fun liveProps(s: Sony): List<Ptp.Prop> {
        // appena scelto sulla ghiera: vale quello, finché la fotocamera non ha avuto il tempo di cambiarlo
        val pick = picked()
        // i fotogrammi sono in due impostazioni (0xD286 e 0xD0D0): si mostra quella che si può cambiare
        val frames = listOf(0xD286, 0xD0D0).firstOrNull { s.prop(it)?.writable == true } ?: 0xD286
        return shown.flatMap { if (it == 0xD286) listOf(frames) else listOf(it) }.mapNotNull { s.prop(it) }.filter { p ->
            !(p.code == 0x5001 && s.prop(0xD218) != null) && !(p.code == 0xD20F && !p.enabled)
        }.map { if (it.code == pick?.code) it.copy(value = pick.value) else it }
    }

    /** Le impostazioni lette: la prima volta si costruiscono le righe, poi si aggiornano i valori. */
    private fun renderLive() {
        val card = live ?: return
        val s = sony ?: return
        val props = liveProps(s)
        val key = props.joinToString { "${it.code}:${choosable(s, it)}:${automatic(s, it.code)}:${it.code in s.steps}:${it.choices.size}" }
        if (key != liveKey || card.childCount <= 1) {
            liveKey = key
            rows.clear()
            card.removeViews(1, (card.childCount - 1).coerceAtLeast(0))
            rec = ui.text("", 15f, bold = true).apply { fontFeatureSettings = "tnum" }.also { card.addView(it, ui.lp(bottom = 4)) }
            props.forEachIndexed { i, p -> liveRow(card, s, p, divider = i > 0) }
            if (props.isEmpty()) card.addView(ui.text("Nessuna impostazione riconosciuta (${s.props.size} lette).", 14f,
                ui.color(R.color.muted)), ui.lp())
            ui.menuRow(card, "Tutte le impostazioni", "${s.props.size} lette dalla fotocamera, coi codici", R.drawable.ic_info,
                divider = true) { all(s) }
        }
        for (p in props) {
            rows[p.code]?.value?.text = Ptp.format(p)
        }
        checkZoom(s)
        renderRec(s)
        renderInfo(s)
        renderDeck(s)
        paintExposure(s)
        // in automatico il contorno si accende e si spegne con la messa a fuoco manuale
        if (peaking() != peakPainted) paintUnder()
        paintSwitches()
        renderSelector()
        changes?.text = Sony.moments(s.changeList(), names = true).takeLast(6).reversed().joinToString("\n")
            .ifEmpty { "Ancora nessun cambio." }
    }

    /**
     * Video o foto, e se sta registrando. Dalle prove sulla A7 IV (protocollo 300): 0xD197 passa a 2 mentre
     * registra, 0xD24A sono i secondi di video che stanno ancora sulla scheda, 0xD249 le foto.
     */
    private fun renderRec(s: Sony) {
        val recording = recording(s)
        videoRec?.recording = recording
        monitorRec?.recording = recording
        hiddenRec?.recording = recording
        recFrame.visibility = if (recording && redFrame) View.VISIBLE else View.GONE
        stayAwake()
        val now = SystemClock.elapsedRealtime()
        recClock.update(recording, s.prop(0xD261)?.value ?: 0L, now, if (now - recPressed < 3000) recPressed else now)
        main.removeCallbacks(recTick)
        if (recording) main.postDelayed(recTick, REC_TICK)
        val video = videoMode(s)
        // in foto al posto del pulsante rosso c'è quello per scattare
        val still = !recording && !video && s.prop(0x500E) != null
        if (deck != null) {
            videoRec?.visibility = if (still) View.INVISIBLE else View.VISIBLE
            deckShutter?.visibility = if (still) View.VISIBLE else View.GONE
            deckTime?.let {
                put(it, if (still) "Foto" else bigTime(recClock.millis(now)))
                it.setTextColor(ui.color(if (recording) R.color.rec else R.color.on_header))
            }
            val left = s.prop(if (still) 0xD249 else 0xD24A)?.value
            deckSpace?.text = if (left == null) "–" else if (still) "$left" else Dates.clock(left.toDouble())
            deckSpaceName?.text = if (still) "foto sulla scheda" else "di video sulla scheda"
        }
        val text = when {
            recording -> {
                val left = s.prop(0xD24A)?.value ?: 0L
                recRest = if (left > 0) "   · restano ${left / 60} min" else ""
                recText(now)
            }
            video -> {
                val left = s.prop(0xD24A)?.value ?: 0L
                "Video, pronta" + if (left > 0) " · c'è spazio per ${left / 60} min" else ""
            }
            else -> {
                val left = s.prop(0xD249)?.value ?: 0L
                "Foto" + if (left > 0) " · ancora $left sulla scheda" else ""
            }
        }
        rec?.let { view ->
            view.text = text
            view.setTextColor(ui.color(if (recording) R.color.rec else R.color.ok))
            view.visibility = if (s.protocol >= 300) View.VISIBLE else View.GONE
        }
        // a schermo intero il tempo grande in mezzo, rosso mentre registra
        monitorStatus?.let { view ->
            put(view, if (recording || video || s.protocol < 300) bigTime(recClock.millis(now)) else "") // in foto resta solo il logo
            view.setTextColor(ui.color(if (recording) R.color.rec else R.color.on_header))
        }
    }

    private fun recText(now: Long) = "● REC  ${timecode(recClock.millis(now))}$recRest"

    private fun bigTime(millis: Long): CharSequence = timecode(millis)

    /** Mentre registra il tempo corre: si riscrive solo quello. Se registra lo decide [renderRec]. */
    private val recTick: Runnable = object : Runnable {
        override fun run() {
            if (!resumed || sony == null || !recClock.running) return
            val now = SystemClock.elapsedRealtime()
            rec?.let { put(it, recText(now)) }
            (if (monitor != null) monitorStatus else deckTime)?.let { put(it, bigTime(recClock.millis(now))) }
            main.postDelayed(this, REC_TICK)
        }
    }

    private fun liveRow(card: LinearLayout, s: Sony, p: Ptp.Prop, divider: Boolean) {
        if (divider) card.addView(android.view.View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1))
        val name = Ptp.propNames[p.code] ?: Ptp.hex(p.code)
        val row = ui.row().apply { setPadding(0, ui.dp(9), 0, ui.dp(9)) }
        row.addView(ui.badge(infoIcon(p.code), ui.color(R.color.accent_text), 36), LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)).apply { rightMargin = ui.dp(12) })
        val texts = ui.column()
        texts.addView(ui.text(if (automatic(s, p.code)) "$name · lo decide la fotocamera" else name, 12.5f, ui.color(R.color.muted)))
        val value = ui.text(Ptp.format(p), 17f, bold = true)
        texts.addView(value)
        row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        if (choosable(s, p) || (p.code in s.steps && !automatic(s, p.code))) {
            row.addView(opens(R.color.muted), LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)).apply { leftMargin = ui.dp(8) })
            ui.touchable(row, 12)
            row.setOnClickListener { select(p.code) }
        }
        card.addView(row, ui.lp())
        rows[p.code] = LiveRow(row, value)
    }

    // ---- la ghiera: si tocca un'impostazione, si apre in basso e si gira

    /** Il selettore: in alto cosa si cambia e il valore per intero, sotto la ghiera coi valori. */
    private class Selector(val root: LinearLayout, val icon: android.widget.ImageView, val name: TextView, val value: TextView) {
        lateinit var dial: Dial
        /** Di quale impostazione sta mostrando i valori. */
        var code = 0
    }

    /** Cosa si sta cambiando; 0 = niente, e il selettore è chiuso. */
    private var selecting = 0
    private lateinit var sheet: Selector
    private var monitorSelector: Selector? = null

    /** I valori di un'impostazione: [short] in breve sulla ghiera (null se la fotocamera non dà l'elenco), [value] per intero. */
    private class Source(val name: String, val icon: Int, val short: List<String>?, val index: Int, val value: String)

    private fun source(code: Int): Source? {
        if (code == ZEBRA) return Source("Zebra, solo sul telefono", R.drawable.ic_zebra, Zebra.LEVELS.map { "$it%" },
            Zebra.LEVELS.indexOf(zebraLevel).coerceAtLeast(0), zebraText())
        if (code == PEAK) return Source("Effetto contorno, livello", R.drawable.ic_peaking, Peaking.Level.entries.map { it.label }, peakLevel.ordinal, peakLevel.label)
        if (code == PEAK_TINT) return Source("Colore del contorno", R.drawable.ic_palette, Peaking.Tint.entries.map { it.label }, peakTint.ordinal, peakTint.label)
        val s = sony ?: return null
        val p = liveProps(s).find { it.code == code } ?: return null
        val name = Ptp.propNames[code] ?: Ptp.hex(code)
        return when {
            choosable(s, p) -> Source(name, infoIcon(code), choices(p), Ptp.position(p), fullValue(name, p))
            code in s.steps && !automatic(s, code) -> Source(name, infoIcon(code), null, 0, fullValue(name, p))
            else -> null
        }
    }

    /** Accanto al nome: «ISO» e «1250», non «ISO» e «ISO 1250». */
    private fun fullValue(name: String, p: Ptp.Prop) = Ptp.format(p).removePrefix("$name ")

    private fun zebraText() = "righe dal $zebraLevel%"

    /** Nella pagina dei valori sta in basso, con la ghiera distesa; a schermo intero ([dark]) a sinistra, con la ghiera in piedi. */
    private fun selector(dark: Boolean): Selector {
        val ink = ui.color(if (dark) R.color.on_header else R.color.ink)
        val muted = ui.color(if (dark) R.color.on_header_muted else R.color.muted)
        val gold = ui.color(if (dark) R.color.accent else R.color.accent_text)
        val quiet = ui.color(if (dark) R.color.on_header_chip else R.color.selected)
        val root = ui.column().apply {
            if (dark) setPadding(ui.dp(12), ui.dp(8), ui.dp(10), ui.dp(12)) else setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(14))
            if (dark) setBackgroundColor(0x80060A10.toInt()) // si vede il video sotto
            else {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(ui.color(R.color.card))
                    setStroke(ui.dp(1), ui.color(R.color.line))
                    val r = ui.dp(24).toFloat()
                    cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                }
                elevation = ui.dp(12).toFloat()
            }
            isClickable = true // i tocchi non passano sotto
            visibility = View.GONE
        }
        val top = ui.row()
        val icon = android.widget.ImageView(this).apply { imageTintList = android.content.res.ColorStateList.valueOf(gold) }
        top.addView(icon, LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)).apply { rightMargin = ui.dp(8) })
        val name = ui.text("", 13f, muted).apply { maxLines = if (dark) 2 else 1 }
        top.addView(name, (if (dark) LinearLayout.LayoutParams(0, ui.wrap, 1f) else LinearLayout.LayoutParams(ui.wrap, ui.wrap))
            .apply { rightMargin = ui.dp(8) })
        val value = ui.text("", 14f, ink, bold = true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        // in piedi non c'è posto per il valore intero: lo dice la ghiera, in grande
        if (!dark) top.addView(value, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        top.addView(ui.iconButton(R.drawable.ic_close, ink, quiet, 32) { select(0) }.apply { contentDescription = "Chiudi la ghiera" },
            LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)))
        root.addView(top, ui.lp(bottom = 8))
        val sel = Selector(root, icon, name, value)
        sel.dial = Dial(this, ink, gold, quiet, upright = dark,
            onTurn = { turned(sel.code, it, stopped = false) },
            onSettle = { turned(sel.code, it, stopped = true) },
            onStep = { up -> stepped(sel.code, up) })
        root.addView(sel.dial, if (dark) ui.lp(height = 0, weight = 1f) else ui.lp())
        return sel
    }

    /** La freccina di quello che si tocca per cambiarlo. */
    private fun opens(tint: Int): View = android.widget.ImageView(this).apply {
        setImageResource(R.drawable.ic_chevron)
        imageTintList = android.content.res.ColorStateList.valueOf(ui.color(tint))
    }

    /** Apre la ghiera di [code]; la chiude se è già aperta su quello, o con 0. */
    private fun select(code: Int) {
        // l'ultimo valore scelto parte subito
        main.removeCallbacks(sendPick)
        pump()
        if (deckShown) {
            // il righello è sempre aperto: si cambia solo cosa c'è sopra
            if (code > 0) {
                deckCode = code
                prefs.edit().putInt("righello", code).apply()
            }
            renderDial()
            return
        }
        selecting = if (code == selecting) 0 else code
        renderSelector()
        val row = rows[selecting]?.view ?: return
        // in verticale la riga toccata non resta sotto la ghiera
        if (monitor == null) sheet.root.post {
            val scroll = page.body.parent?.parent as? android.widget.ScrollView ?: return@post
            val at = IntArray(2)
            row.getLocationInWindow(at)
            val bottom = at[1] + row.height
            sheet.root.getLocationInWindow(at)
            if (sheet.root.visibility == View.VISIBLE && bottom > at[1]) scroll.smoothScrollBy(0, bottom - at[1] + ui.dp(12))
        }
    }

    private fun renderSelector() {
        val source = if (selecting == 0) null else source(selecting)
        if (source == null) selecting = 0
        val wide = monitor != null
        renderDial()
        for ((sel, here) in listOf(sheet to (!wide && !deckShown), monitorSelector to wide)) {
            if (sel == null) continue
            sel.root.visibility = if (source != null && here) View.VISIBLE else View.GONE
            if (source == null || !here) continue
            if (sel.code == selecting && sel.dial.busy) continue
            sel.code = selecting
            sel.icon.setImageResource(source.icon)
            sel.name.text = source.name
            sel.value.text = source.value
            sel.dial.contentDescription = source.name
            sel.dial.isHapticFeedbackEnabled = prefs.getBoolean("haptic", true)
            if (source.short != null) sel.dial.set(source.short, source.index) else sel.dial.endless(source.value)
        }
        // la pagina si può scorrere fino in fondo anche con la ghiera aperta
        (page.body.parent as? View)?.setPadding(0, 0, 0, ui.dp(if (source != null && !wide) 160 else if (deck != null) NAV else 0))
        monitorView?.dialWidth = if (selecting != 0) ui.dp(DIAL_WIDTH) else 0
        rows.forEach { (code, row) -> row.value.setTextColor(ui.color(if (code == selecting) R.color.accent_text else R.color.ink)) }
        infoValues.forEach { (code, view) -> view.setTextColor(ui.color(if (code == selecting) R.color.accent else R.color.on_header)) }
    }

    private class Pick(val code: Int, val value: Long)
    /** Il valore da mandare alla fotocamera: girando in fretta conta solo l'ultimo. */
    private var wanted: Pick? = null
    /** L'ultimo scelto, che si mostra fino a [heldUntil] anche se la fotocamera dice ancora quello di prima. */
    private var held: Pick? = null
    private var heldUntil = 0L
    /** Senza elenco: gli scatti ancora da mandare (avanti o indietro). */
    private var turns = 0
    private var turnCode = 0
    private var sending = false

    private val sendPick = Runnable { pump() }
    private val confirm = Runnable { sony?.let { reread(it) {} } }

    private fun picked(): Pick? = held?.takeIf { SystemClock.elapsedRealtime() < heldUntil }

    /** La ghiera è passata su un valore: si vede subito, e alla fotocamera va appena ci si ferma un attimo. */
    private fun turned(code: Int, index: Int, stopped: Boolean) {
        val open = listOfNotNull(sheet, monitorSelector, deckSelector).filter { it.code == code }
        if (code == ZEBRA) {
            val level = Zebra.LEVELS.getOrNull(index) ?: return
            if (level != zebraLevel || !zebra) {
                zebraLevel = level
                zebra = true
                saveGuides()
            }
            open.forEach { it.value.text = zebraText() }
            return
        }
        if (code == PEAK || code == PEAK_TINT) {
            val before = Triple(peak, peakLevel, peakTint)
            if (code == PEAK) peakLevel = Peaking.Level.entries.getOrNull(index) ?: return
            else peakTint = Peaking.Tint.entries.getOrNull(index) ?: return
            if (peak == Peaking.Mode.OFF) peak = Peaking.Mode.AUTO
            if (before != Triple(peak, peakLevel, peakTint)) saveGuides()
            open.forEach { it.value.text = if (code == PEAK) peakLevel.label else peakTint.label }
            return
        }
        val p = sony?.prop(code) ?: return
        val value = p.choices.getOrNull(index) ?: return
        if (value != (picked()?.takeIf { it.code == code }?.value ?: p.value)) {
            val pick = Pick(code, value)
            wanted = pick
            held = pick
            heldUntil = SystemClock.elapsedRealtime() + 2000
            val now = p.copy(value = value)
            rows[code]?.value?.text = Ptp.format(now)
            panelRows[code]?.value?.text = Ptp.format(now)
            infoValues[code]?.text = Ptp.brief(now)
            deckValues[code]?.text = choice(now)
            open.forEach { it.value.text = fullValue(it.name.text.toString(), now) }
        }
        main.removeCallbacks(sendPick)
        if (stopped) pump() else main.postDelayed(sendPick, 120)
    }

    private fun stepped(code: Int, up: Boolean) {
        if (turnCode != code) turns = 0
        turnCode = code
        turns += if (up) 1 else -1
        pump()
    }

    /** Un cambio alla volta sulla fotocamera; finiti, si rilegge per vedere se li ha fatti davvero. */
    private fun pump() {
        val s = sony ?: return
        if (sending) return
        val pick = wanted
        val code = pick?.code ?: turnCode
        val action: () -> Int = when {
            pick != null -> {
                wanted = null
                val p = s.prop(code) ?: return
                ({ s.set(p, pick.value) })
            }
            turns != 0 -> {
                val up = turns > 0
                turns -= if (up) 1 else -1
                ({ s.step(code, up) })
            }
            else -> return
        }
        sending = true
        main.removeCallbacks(confirm)
        work {
            val answer = try { action() } finally { main.post { sending = false } }
            main.post {
                if (sony !== s) return@post
                if (pick != null) heldUntil = SystemClock.elapsedRealtime() + 1200
                if (answer != Ptp.OK) {
                    if (wanted == null) held = null
                    asked = null // lo dice già la scritta qui sotto
                    turns = 0
                    Toast.makeText(this, "${Ptp.propNames[code] ?: Ptp.hex(code)}: la fotocamera risponde ${Ptp.hex(answer)}", Toast.LENGTH_SHORT).show()
                }
                if (wanted != null || turns != 0) pump() else main.postDelayed(confirm, 250)
            }
        }
    }

    /** Le cose da scoprire: si sceglie cosa si sta per mettere sulla fotocamera, e il segno va fra i cambi. */
    private val marks = listOf("Creative Look ST", "Creative Look PT", "Creative Look NT", "Creative Look VV",
        "Creative Look VV2", "Creative Look FL", "Creative Look IN", "Creative Look SH", "Creative Look BW",
        "Creative Look SE", "Impostazione di registrazione", "Scrivi tu…")

    private fun mark(s: Sony) {
        AlertDialog.Builder(this)
            .setTitle("Cosa stai per mettere?")
            .setItems(marks.toTypedArray()) { _, i ->
                if (i < marks.size - 1) marked(s, marks[i])
                else {
                    val input = android.widget.EditText(this).apply { hint = "es. 4K 100 Mbps" }
                    AlertDialog.Builder(this)
                        .setTitle("Cosa stai per mettere?")
                        .setView(input)
                        .setPositiveButton("Segna") { _, _ -> input.text.toString().trim().takeIf { it.isNotEmpty() }?.let { marked(s, it) } }
                        .setNegativeButton("Annulla", null)
                        .show()
                }
            }
            .show()
    }

    private fun marked(s: Sony, note: String) {
        s.mark(note)
        renderLive()
        Toast.makeText(this, "Segnato: ora cambialo sulla fotocamera", Toast.LENGTH_SHORT).show()
    }

    private fun all(s: Sony) {
        val text = s.props.joinToString("\n") { p ->
            "${Ptp.hex(p.code)}  ${Ptp.propNames[p.code] ?: ""}  ${if (Ptp.propNames.containsKey(p.code) || Ptp.valueNames.containsKey(p.code)) Ptp.format(p)
                else if (p.type == 0xFFFF) p.text else Ptp.hex(p.value.toInt(), 2)}${if (p.writable) "  ✎" else ""}"
        }
        AlertDialog.Builder(this)
            .setTitle("Impostazioni (${s.props.size})")
            .setMessage(text)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun command(done: String, action: (Sony) -> Int) {
        val s = sony ?: return
        work {
            val code = action(s)
            main.post {
                lastReport = s.report()
                Toast.makeText(this, if (code == Ptp.OK) done else "La fotocamera risponde ${Ptp.hex(code)}", Toast.LENGTH_SHORT).show()
                if (code != Ptp.OK) render()
            }
        }
    }

    private fun readClips(s: Sony) {
        if (busy) return
        val store = Store.get(this)
        val projects = store.projects().sortedByDescending { it.start ?: java.time.LocalDate.MIN }
        if (projects.isEmpty()) {
            Toast.makeText(this, "Prima crea un progetto nella pagina iniziale.", Toast.LENGTH_LONG).show()
            return
        }
        fun go(project: Project) {
            busy = true
            status = "Leggo le clip…"
            render()
            work {
                val clips = s.clips { step -> main.post { status = step; render() } }
                val days = project.days().toSet()
                val zone = project.zoneId()
                val chosen = if (days.isEmpty()) clips
                    else clips.filter { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() in days }
                val before = store.project(project.id)?.clips?.size ?: 0
                val saved = store.update(project.id) { Matcher.merge(it, chosen) }
                main.post {
                    busy = false
                    lastReport = s.report()
                    status = "Collegata in «MTP»: si leggono le clip."
                    val added = (saved?.clips?.size ?: 0) - before
                    val skipped = clips.size - chosen.size
                    AlertDialog.Builder(this)
                        .setTitle("Clip lette")
                        .setMessage("${clips.size} clip sulla fotocamera, $added nuove in «${project.name}»." +
                            (if (skipped > 0) "\n$skipped sono di altri giorni e non le ho messe." else ""))
                        .setPositiveButton("Vedi le clip") { _, _ -> ClipsActivity.open(this, project.id) }
                        .setNegativeButton("OK", null)
                        .show()
                    render()
                }
            }
        }
        if (projects.size == 1) go(projects[0])
        else AlertDialog.Builder(this)
            .setTitle("In quale progetto?")
            .setItems(projects.map { "${it.name} · ${Dates.range(it.start, it.end)}" }.toTypedArray()) { _, i -> go(projects[i]) }
            .show()
    }

    private fun report(body: android.widget.LinearLayout) {
        val text = sony?.let { runCatching { it.report() }.getOrNull() } ?: lastReport
        if (text.isEmpty()) return
        val card = ui.card(body, "Rapporto per Claude")
        card.addView(ui.text("Cosa ha detto la fotocamera, senza il numero di serie. Mandalo su WhatsApp e incollalo a " +
            "Claude: serve a far funzionare meglio il collegamento.", 13.5f, ui.color(R.color.muted)), ui.lp())
        fun full() = (sony?.let { runCatching { it.report() }.getOrNull() } ?: lastReport) + earlier
        card.addView(ui.button("Manda il rapporto") { share(full()) }, ui.lp(top = 12, bottom = 8))
        card.addView(ui.soft("Copia il rapporto") {
            val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clip.setPrimaryClip(android.content.ClipData.newPlainText("Rapporto Ciak", header() + full()))
            Toast.makeText(this, "Copiato: incollalo a Claude", Toast.LENGTH_SHORT).show()
        }, ui.lp(bottom = 4))
    }

    private fun header() = "Rapporto Ciak ${Updater.installed(this)} (${Build.MANUFACTURER} ${Build.MODEL}, Android " +
        "${Build.VERSION.RELEASE})\n${if (error.isNotEmpty()) "Errore: $error\n" else ""}\n"

    private fun share(text: String) {
        val message = header() + text
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        runCatching { startActivity(Intent(send).setPackage("com.whatsapp")) }.onFailure {
            runCatching { startActivity(Intent.createChooser(send, "Manda il rapporto")) }
        }
    }
}
