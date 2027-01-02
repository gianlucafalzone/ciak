package app.ciak

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * «Foto coi maestri»: si inquadra largo e l'app propone quale parte tenere, con la regola di un grande fotografo ([Master]). La
 * proposta si vede chiara dentro l'immagine scurita. «Voglio questa» la aggancia ([Follower]): ci si avvicina finché riempie lo
 * schermo e si scatta con tutto il sensore. Dopo si può provare un altro maestro sulla stessa foto.
 */
class PhotoActivity : CiakActivity(), TextureView.SurfaceTextureListener, SensorEventListener {
    companion object {
        private const val ASK = 41
        private const val FIXED = "fotoMaestro"
        private const val ALONE = "fotoDaSola"
        private const val MEGA = "fotoMegapixel"
        /** Un ritaglio più grande di così (in pixel) non sta nella memoria: si salva a metà lato. */
        private const val MOST = 60_000_000L
        /** Il riquadro nella pagina iniziale. */
        fun entry(activity: Activity, ui: Ui, body: LinearLayout) {
            ui.menuRow(ui.card(body), "Foto coi maestri", "Inquadra largo: l'app ti propone la foto, con la regola di un grande fotografo",
                R.drawable.ic_crop) { activity.startActivity(Intent(activity, PhotoActivity::class.java)) }
        }
    }

    /** Una foto scattata: il JPEG intero, di quanto va girato, com'è in piccolo e le proposte di tutti su di lei. */
    private class Shot(val jpeg: ByteArray, val deg: Int, val pixels: Long, val small: Bitmap, val crops: Map<Master, Proposal>) {
        /** Il ritaglio è tutta la foto: si salva il file com'è uscito dalla fotocamera. */
        fun whole(c: Box) = c.w > 0.995f && c.h > 0.995f
        /** Quanti megapixel ha un ritaglio. */
        fun size(c: Box): String {
            val n = pixels * c.w * c.h / if (!whole(c) && pixels * c.w * c.h > MOST) 4 else 1
            return "%.1f megapixel".format(java.util.Locale.ITALY, n / 1e6)
        }
        val saved = HashSet<Master>()
        var all = false
    }

    /** La parte agganciata: chi l'ha proposta, il suo formato (larghezza / altezza) e chi la insegue. */
    internal class Target(val proposal: Proposal, val shape: Float, val follower: Follower) {
        /** Da quante immagini riempie lo schermo ed è ferma. */
        @Volatile var still = 0
        @Volatile var zoom = 1f
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor()
    private var camera: PhotoCamera? = null
    private val chooser = Chooser()

    private var texture: TextureView? = null
    private var guide: GuideView? = null
    private lateinit var hint: TextView
    private lateinit var name: TextView
    private lateinit var rule: TextView
    private lateinit var why: TextView
    private lateinit var zooms: LinearLayout
    private lateinit var shutter: View
    private lateinit var free: TextView
    private lateinit var choose: View
    private lateinit var here: TextView
    private lateinit var chase: View
    private lateinit var row: View
    private lateinit var alone: TextView
    private val chips = LinkedHashMap<Master?, TextView>()
    private var zoom = 1f

    private var scene: Scene? = null
    private var proposal: Proposal? = null
    private var shot: Shot? = null
    internal var gray: Gray? = null
    @Volatile internal var target: Target? = null
    private var shooting = false
    private var asked = false
    private var advice = ""
    private var advised = 0
    private val down = FloatArray(3)
    private var tilt: Float? = null

    private val screens = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        // da un lato all'altro in orizzontale Android non rifà la schermata: si raddrizza il video
        override fun onDisplayChanged(id: Int) = turn()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        // girando il telefono la schermata si rifà: la parte agganciata resta
        @Suppress("DEPRECATION")
        target = lastNonConfigurationInstance as? Target
        chooser.fixed = Master.entries.firstOrNull { it.name == store.prefs.getString(FIXED, null) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ui.edgeToEdge()
        window.navigationBarColor = Color.BLACK
        // dalla decorView: window.insetsController qui farebbe chiudere l'app, la finestra non c'è ancora
        if (Build.VERSION.SDK_INT >= 30) window.decorView.windowInsetsController?.setSystemBarsAppearance(0,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        else @Suppress("DEPRECATION") run {
            window.decorView.systemUiVisibility = window.decorView.systemUiVisibility and
                (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()
        }
        getSystemService(DisplayManager::class.java).registerDisplayListener(screens, main)
    }

    @Deprecated("Deprecated in Java")
    override fun onRetainNonConfigurationInstance(): Any? = target

    private fun needs(): List<String> = buildList {
        add(Manifest.permission.CAMERA)
        // da Android 10 per salvare in Galleria non serve nessun permesso
        if (Build.VERSION.SDK_INT < 29) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    override fun onResume() {
        super.onResume()
        val manager = getSystemService(SensorManager::class.java)
        (manager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER))
            ?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        when {
            shot != null || camera != null -> Unit
            // dopo la risposta al permesso Android ripassa di qui
            needs().isEmpty() -> live()
            asked -> denied()
            else -> { asked = true; requestPermissions(needs().toTypedArray(), ASK) }
        }
    }

    override fun onPause() {
        super.onPause()
        getSystemService(SensorManager::class.java).unregisterListener(this)
        release()
    }

    override fun onDestroy() {
        super.onDestroy()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(screens)
        work.shutdown()
    }

    private fun release() {
        camera?.stop()
        camera = null
        shooting = false
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (shot != null) again() else if (target != null) leave() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---- la schermata

    private val white get() = ui.color(R.color.on_header)
    private val pale get() = ui.color(R.color.on_header_muted)
    private val wide get() = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    /** L'immagine da una parte, i comandi dall'altra: sotto in verticale, di lato in orizzontale. */
    private fun frame(stage: View, panel: View) {
        val root = LinearLayout(this).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            addView(stage, if (wide) LinearLayout.LayoutParams(0, ui.match, 1f) else LinearLayout.LayoutParams(ui.match, 0, 1f))
            addView(panel, if (wide) LinearLayout.LayoutParams(ui.dp(300), ui.match) else LinearLayout.LayoutParams(ui.match, ui.wrap))
        }
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else ui.bars(insets).let { (top, bottom) -> v.setPadding(0, top, 0, bottom) }
            insets
        }
        setContentView(root)
    }

    private fun denied() {
        val page = ui.page("Foto coi maestri", "Serve il permesso della fotocamera")
        val card = ui.card(page.body)
        card.addView(ui.text("Per guardare con te, Ciak deve poter usare la fotocamera del telefono. Le immagini restano sul telefono.",
            15f, ui.color(R.color.muted)), ui.lp())
        card.addView(ui.button("Apri le impostazioni") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }, ui.lp(top = 14, bottom = 4))
    }

    private fun live() {
        if (isFinishing || isDestroyed) return
        release()
        shot = null
        chooser.again()
        val eye = PhotoCamera(this, store.prefs.getInt(MEGA, 0), { s, g ->
            // la scelta si fa fuori dal filo principale: lo schermo resta fluido
            val p = runCatching { chooser.look(s, g, SystemClock.elapsedRealtime()) }.onFailure { chooser.again() }.getOrNull()
            camera?.holding = p != null
            val ready = chooser.ready
            val all = chooser.all
            main.post { if (camera != null && shot == null && target == null) { gray = g; show(s, p, all, ready) } }
        }, { g ->
            val t = target
            if (t == null) {
                val p = runCatching { chooser.follow(g, SystemClock.elapsedRealtime()) }.getOrNull()
                if (p == null) camera?.holding = false
                val ready = chooser.ready
                main.post { if (camera != null && shot == null && target == null) { gray = g; place(p, ready) } }
            } else if (runCatching { t.follower.step(g) }.isSuccess) {
                val at = t.follower.now
                val lost = t.follower.lost
                main.post { if (camera != null && shot == null && target === t) chase(t, at, lost, g.w / g.h.toFloat()) }
            }
        }, { message -> main.post { if (camera != null && shot == null && !small()) say(message) } })
        camera = eye
        if (eye.big) { target?.follower?.zoomed(1 / zoom); target?.zoom = 1f; zoom = 1f }

        val stage = Fit(this, if (wide) 4 / 3f else 3 / 4f)
        val view = TextureView(this)
        texture = view
        stage.addView(view)
        val lines = GuideView(this)
        guide = lines
        stage.addView(lines)
        lines.setOnTouchListener(@SuppressLint("ClickableViewAccessibility") { v, e ->
            if (e.action == MotionEvent.ACTION_UP && v.width > 0 && target == null) {
                point((e.x / v.width).coerceIn(0f, 1f) to (e.y / v.height).coerceIn(0f, 1f))
                v.performClick()
            }
            true
        })

        val box = FrameLayout(this)
        box.addView(stage, FrameLayout.LayoutParams(ui.match, ui.match))
        box.addView(ui.iconButton(R.drawable.ic_back, white, 0x66000000) { finish() }.apply { contentDescription = "Indietro" },
            FrameLayout.LayoutParams(ui.dp(40), ui.dp(40), Gravity.TOP or Gravity.START).apply { setMargins(ui.dp(10), ui.dp(10), 0, 0) })
        hint = ui.text("Inquadra largo: al resto penso io", 13.5f, white, bold = true).apply {
            gravity = Gravity.CENTER
            background = ui.rounded(0x99000000.toInt(), 8)
            setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
        }
        box.addView(hint, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { setMargins(ui.dp(58), ui.dp(12), ui.dp(58), 0) })

        zooms = ui.row()
        box.addView(zooms, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ui.dp(10) })
        free = ui.chip("Togli il punto", white, 0x99000000.toInt()) { point(null) }.apply { visibility = View.INVISIBLE }
        box.addView(free, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, ui.dp(10), ui.dp(52)) })

        val panel = panel()
        name = ui.text("Guardo…", 19f, white, bold = true)
        rule = ui.text("", 13.5f, ui.color(R.color.accent)).apply { minLines = 1; maxLines = 2 }
        why = ui.text("", 13.5f, pale).apply { minLines = 2; maxLines = 3 }
        panel.addView(name, ui.lp())
        panel.addView(rule, ui.lp(top = 1))
        panel.addView(why, ui.lp(top = 3, bottom = 8))
        masters(panel, chooser.fixed, auto = true) { m ->
            chooser.fixed = m
            // «Automatico» toccato di nuovo: guarda da capo
            if (m == null) chooser.again()
            store.prefs.edit().apply { if (m == null) remove(FIXED) else putString(FIXED, m.name) }.apply()
            paint(null)
        }

        // prima si sceglie («Voglio questa»), poi ci si avvicina e compare lo scatto
        val bar = FrameLayout(this)
        val first = ui.row()
        first.addView(ui.pillButton("Voglio questa", ui.color(R.color.on_primary), ui.color(R.color.primary)) { hook() },
            LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { rightMargin = ui.dp(8) })
        here = ui.pillButton("Scatta da qui", white, ui.color(R.color.on_header_chip)) { shoot() }
        first.addView(here, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        bar.addView(first, FrameLayout.LayoutParams(ui.match, ui.wrap, Gravity.CENTER_VERTICAL))
        choose = first
        val second = FrameLayout(this)
        second.addView(ui.chip("Cambia", white, ui.color(R.color.on_header_chip)) { leave() },
            FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.START or Gravity.CENTER_VERTICAL))
        shutter = ShutterView(this).apply {
            contentDescription = "Scatta"
            setOnClickListener { shoot() }
        }
        second.addView(shutter, FrameLayout.LayoutParams(ui.dp(68), ui.dp(68), Gravity.CENTER))
        alone = ui.chip("", white, ui.color(R.color.on_header_chip)) {
            store.prefs.edit().putBoolean(ALONE, !store.prefs.getBoolean(ALONE, false)).apply()
            self()
        }
        second.addView(alone, FrameLayout.LayoutParams(ui.wrap, ui.wrap, Gravity.END or Gravity.CENTER_VERTICAL))
        self()
        bar.addView(second, FrameLayout.LayoutParams(ui.match, ui.wrap, Gravity.CENTER_VERTICAL))
        chase = second
        panel.addView(bar, ui.lp(top = 8))
        zoom = zoom.coerceIn(eye.zooms.start, eye.zooms.endInclusive)
        lenses(eye)

        frame(box, scroll(panel))
        target?.let { zoom = it.zoom; lenses(eye) }
        mode()
        eye.zoom(zoom)
        view.surfaceTextureListener = this
        if (view.isAvailable) view.surfaceTexture?.let { onSurfaceTextureAvailable(it, view.width, view.height) }
    }

    private fun panel() = ui.column().apply { setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10)) }

    /** In orizzontale lo spazio è poco: i comandi possono scorrere. */
    private fun scroll(panel: View): View = if (!wide) panel else android.widget.ScrollView(this).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        addView(panel)
    }

    /** La fila dei maestri, con «Automatico» davanti se [auto]. */
    private fun masters(parent: LinearLayout, on: Master?, auto: Boolean, pick: (Master?) -> Unit) {
        chips.clear()
        val line = ui.row()
        for (m in (if (auto) listOf<Master?>(null) else emptyList()) + Master.entries) {
            val chip = ui.chip(m?.label ?: "Automatico", white, ui.color(R.color.on_header_chip)) { pick(m) }
            chips[m] = chip
            line.addView(chip, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { rightMargin = ui.dp(6) })
        }
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(line)
        }
        parent.addView(scroll, ui.lp())
        row = scroll
        chips[on]?.let { c -> line.post { scroll.scrollTo((c.left - ui.dp(40)).coerceAtLeast(0), 0) } }
        light(on, emptyList())
    }

    /** I maestri nella fila: pieno quello scelto, chiari quelli che qui hanno qualcosa da dire, spenti gli altri. */
    private fun light(on: Master?, all: List<Proposal>) {
        for ((m, chip) in chips) {
            val good = all.isEmpty() || m == null || all.any { it.master == m && it.score >= 0.45f }
            chip.setTextColor(if (m == on) ui.color(R.color.on_primary) else if (good) white else 0x80FFFFFF.toInt())
            (chip.background as android.graphics.drawable.GradientDrawable).setColor(ui.color(if (m == on) R.color.primary else R.color.on_header_chip))
            chip.isSelected = m == on
        }
    }

    private fun lenses(eye: PhotoCamera) {
        zooms.removeAllViews()
        val r = eye.zooms
        val steps = listOf(r.start.coerceAtMost(1f), 1f, 3f).filter { it in r }.distinct()
        if (steps.size > 1) for (z in steps) {
            val label = (if (z == z.toInt().toFloat()) "${z.toInt()}" else "%.1f".format(java.util.Locale.ITALY, z)) + "×"
            zooms.addView(ui.chip(label, if (z == zoom) ui.color(R.color.accent) else white, 0x99000000.toInt()) {
                target?.let { it.follower.zoomed(z / zoom); it.zoom = z }
                zoom = z
                // i megapixel in più ci sono solo con la lente principale
                if (eye.big && z != 1f) mega(0)
                else { camera?.zoom(z); camera?.let { lenses(it) } }
            }.apply { setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9)) }, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { rightMargin = ui.dp(5) })
        }
        zooms.addView(ui.chip("${eye.chosen.label} MP", if (eye.big) ui.color(R.color.accent) else white, 0x99000000.toInt()) { resolution(eye) }
            .apply { setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9)); contentDescription = "Risoluzione: ${eye.chosen.label} megapixel" })
    }

    /** I megapixel della foto: quelli che il telefono dà alle app, e la sua fotocamera per gli altri. */
    private fun resolution(eye: PhotoCamera) {
        val all = eye.sizes
        val dialog = AlertDialog.Builder(this).setTitle("Risoluzione")
        if (all.size > 1) dialog.setSingleChoiceItems(all.map { m ->
            if (m === all[0]) "${m.label} MP · veloce, meglio con poca luce" else "${m.label} MP · più dettaglio, con tanta luce e mano ferma"
        }.toTypedArray(), all.indexOf(eye.chosen)) { d, i -> d.dismiss(); mega(if (i == 0) 0 else all[i].label) }
        else dialog.setMessage("Questo telefono dà alle altre app foto da ${all[0].label} megapixel. Le risoluzioni più alte (50 o 200), se le ha, " +
            "le usa solo la sua fotocamera.\n\nPer averle: scegli qui l'inquadratura, avvicinati finché riempie lo schermo, poi apri la fotocamera del telefono, metti 50 o 200 MP in 4:3 e scatta dallo stesso punto.")
        dialog.setNeutralButton("Apri la fotocamera") { _, _ ->
            runCatching { startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
                .onFailure { Toast.makeText(this, "Non trovo la fotocamera del telefono.", Toast.LENGTH_LONG).show() }
        }.setNegativeButton("Chiudi", null).show()
    }

    /** Cambia risoluzione (0 = normale): la fotocamera va riaperta, la parte agganciata resta. */
    private fun mega(n: Int) {
        store.prefs.edit().putInt(MEGA, n).apply()
        live()
    }

    /** Se la risoluzione grande non funziona torna a quella normale; dice se l'ha fatto. */
    private fun small(): Boolean {
        if (camera?.big != true) return false
        Toast.makeText(this, "A ${camera?.chosen?.label} MP il telefono non ce la fa da questa app: torno a ${camera?.sizes?.get(0)?.label} MP.", Toast.LENGTH_LONG).show()
        mega(0)
        return true
    }

    private fun say(message: String) { hint.text = message }

    private fun point(p: Pair<Float, Float>?) {
        // un altro soggetto: la scelta si rifà
        if ((p == null) != (camera?.touch == null) || p != null) chooser.again()
        camera?.point(p)
        guide?.touch = p
        free.visibility = if (p == null) View.INVISIBLE else View.VISIBLE
    }

    internal fun show(s: Scene, p: Proposal?, all: List<Proposal>, ready: Boolean) {
        scene = s
        // un maestro appena scelto vale dalla lettura dopo
        if (chooser.fixed != null && chooser.fixed != p?.master && p != null) return
        if (camera?.touch != null) guide?.touch = s.touch
        place(p, ready)
        light(chooser.fixed, all)
        if (p == null) {
            say("Studio la scena: tieni fermo · ${(chooser.progress * 100).roundToInt()}%")
            if (chooser.fixed == null) { name.text = "Automatico"; rule.text = "Guardo per un paio di secondi, poi decido"; why.text = "" } else paint(null)
            return
        }
        paint(p)
        if (chooser.gone) return say("Torna dov'eri, o resta qui: ne cerco un'altra")
        // un consiglio nuovo deve valere per qualche lettura: la scritta non balla
        val text = Chooser.hint(s, p, tilt) ?: listOfNotNull(if (ready) "Ci siamo: tocca «Voglio questa»" else null, Chooser.better(s, p)).joinToString("\n").ifEmpty { "Ti piace? Tocca «Voglio questa»" }
        if (text == advice) advised++ else { advice = text; advised = 1 }
        if (advised >= 3 || text.startsWith("Raddrizza") || hint.text.startsWith("Studio") || hint.text.startsWith("Torna")) say(text)
    }

    /** La cornice della proposta [p] sul video, attaccata alla scena; null mentre si studia. */
    private fun place(p: Proposal?, ready: Boolean) {
        if (chooser.fixed != null && p != null && chooser.fixed != p.master) return
        proposal = p.takeIf { !chooser.gone }
        proposal?.let { guide?.show(it, ready) } ?: guide?.leave()
        // quanti megapixel resterebbero scattando senza avvicinarsi
        val size = camera?.chosen?.size
        val n = proposal?.crop?.within()?.let { c -> size?.let { it.width.toLong() * it.height * c.w * c.h / 1e6 } }
        val text = if (n == null) "Scatta da qui" else "Scatta da qui · ${n.roundToInt()} MP"
        if (here.text.toString() != text) here.text = text
    }

    /** La proposta di adesso, o un avviso se la sta ancora scegliendo. */
    private fun chosen(): Proposal? = proposal.also { if (it == null) Toast.makeText(this, "Un attimo: sto ancora scegliendo.", Toast.LENGTH_SHORT).show() }

    // ---- avvicinarsi

    /** «Voglio questa»: aggancia la proposta di adesso. */
    internal fun hook() {
        val p = chosen() ?: return
        val g = gray ?: return
        val f = Follower(g, p.crop)
        if (!f.holds) {
            Toast.makeText(this, "Qui è tutto troppo liscio per seguirla: inquadra qualcosa con più dettagli, o scatta da qui.", Toast.LENGTH_LONG).show()
            return
        }
        point(null)
        target = Target(p, if (p.crop.w * g.w > p.crop.h * g.h) 4 / 3f else 3 / 4f, f).also { it.zoom = zoom }
        mode()
    }

    /** Si torna alle proposte. */
    internal fun leave() {
        target = null
        proposal = null
        chooser.again()
        guide?.leave()
        mode()
        say("Inquadra largo: al resto penso io")
    }

    private fun mode() {
        val t = target
        camera?.following = t != null
        choose.visibility = if (t == null) View.VISIBLE else View.INVISIBLE
        chase.visibility = if (t == null) View.INVISIBLE else View.VISIBLE
        row.visibility = if (t == null) View.VISIBLE else View.INVISIBLE
        if (t != null) {
            name.text = t.proposal.master.label
            rule.text = t.proposal.master.rule
            why.text = "Avvicinati finché la cornice azzurra riempie quella bianca: così la foto usa tutto il sensore. Se non puoi, cambia lente."
            say("Avvicinati")
        }
    }

    private fun self() {
        val on = store.prefs.getBoolean(ALONE, false)
        alone.text = if (on) "Da sola: sì" else "Da sola: no"
        alone.contentDescription = if (on) "Scatta da sola quando è a posto: sì" else "Scatta da sola quando è a posto: no"
        alone.setTextColor(if (on) ui.color(R.color.accent) else white)
    }

    /** La parte agganciata adesso è in [at]; [screen] è il formato dello schermo. */
    internal fun chase(t: Target, at: Box, lost: Boolean, screen: Float) {
        val goal = Follower.goal(t.shape, screen)
        if (lost) {
            t.still = 0
            guide?.chase(null, goal, t.proposal.master, false)
            return say("L'ho persa: torna a inquadrarla")
        }
        val aim = Follower.aim(at, t.shape, screen)
        t.still = if (aim.ready) t.still + 1 else 0
        if (t.still == 1) guide?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        guide?.chase(at, goal, t.proposal.master, aim.ready)
        say(aim.text)
        if (t.still >= 8 && store.prefs.getBoolean(ALONE, false)) { t.still = 0; shoot() }
    }

    private fun paint(p: Proposal?) {
        val m = p?.master ?: chooser.fixed ?: return light(null, emptyList())
        name.text = if (chooser.fixed == null) "${m.label} · scelto per te" else m.label
        rule.text = m.rule
        why.text = if (p == null) m.tip else if (p.score >= 0.4f) "${p.why} ${m.tip}" else "Qui la sua regola si vede poco. ${m.tip}"
        if (p == null) light(m, emptyList())
    }

    // ---- il video dal vivo

    private fun degrees(): Int {
        @Suppress("DEPRECATION")
        return (windowManager.defaultDisplay?.rotation ?: Surface.ROTATION_0) * 90
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        turn()
        camera?.start(surface)
    }
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = turn()
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    /** Il video arriva dritto solo col telefono in verticale: negli altri versi va girato. */
    private fun turn() {
        val eye = camera ?: return
        val view = texture ?: return
        val deg = degrees()
        eye.screen(deg)
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w == 0f || h == 0f) return
        val m = Matrix()
        if (deg % 180 != 0) {
            val all = RectF(0f, 0f, w, h)
            val upright = RectF(0f, 0f, h, w).apply { offset(all.centerX() - centerX(), all.centerY() - centerY()) }
            m.setRectToRect(all, upright, Matrix.ScaleToFit.FILL)
            m.postRotate((deg - 180).toFloat(), all.centerX(), all.centerY())
        } else if (deg == 180) m.postRotate(180f, w / 2, h / 2)
        view.setTransform(m)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onSensorChanged(e: SensorEvent) {
        for (i in 0..2) down[i] += (e.values[i] - down[i]) * 0.2f
        val (x, y) = when (degrees()) {
            90 -> -down[1] to down[0]
            180 -> -down[0] to -down[1]
            270 -> down[1] to -down[0]
            else -> down[0] to down[1]
        }
        // guardando molto in su o in giù «dritto» non vuol dire niente
        tilt = if (abs(down[2]) > 8f) null else Math.toDegrees(atan2(-x.toDouble(), y.toDouble())).toFloat()
    }

    // ---- lo scatto

    private fun shoot() {
        val eye = camera ?: return
        if (shooting) return
        // agganciata: la foto è tutto lo schermo nel formato del maestro; se no la proposta
        val t = target
        val view = guide ?: return
        val p = if (t == null) chosen()?.let { Proposal(it.master, it.crop.within(), it.score, it.why) } ?: return
            else Proposal(t.proposal.master, Follower.goal(t.shape, view.width / view.height.coerceAtLeast(1).toFloat()), t.proposal.score, t.proposal.why)
        val s = scene
        shooting = true
        shutter.alpha = 0.4f
        guide?.flash()
        eye.shoot { bytes ->
            if (bytes == null) return@shoot main.post { if (camera === eye && !small()) { shooting = false; shutter.alpha = 1f; say("Non è riuscita: riprova") } }.let { }
            runCatching {
                work.execute {
                    val made = runCatching { develop(bytes, s, p) }.getOrNull()
                    val kept = made != null && runCatching { save(made, p.crop, p.master.label) }.isSuccess
                    main.post {
                        if (isFinishing || isDestroyed) return@post
                        shooting = false
                        if (made == null) { if (camera === eye) { shutter.alpha = 1f; say("Non è riuscita: riprova") }; return@post }
                        if (kept) { made.saved += p.master; made.all = made.whole(p.crop) }
                        else Toast.makeText(this, "Non riesco a salvare la foto: c'è spazio sul telefono?", Toast.LENGTH_LONG).show()
                        if (camera === eye) review(made, p.master)
                    }
                }
            }
            Unit
        }
    }

    /** La foto in piccolo e le proposte di tutti; per il maestro di adesso il ritaglio resta quello visto sullo schermo. */
    private fun develop(jpeg: ByteArray, seen: Scene?, now: Proposal): Shot {
        val deg = when (ExifInterface(ByteArrayInputStream(jpeg)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, size)
        var k = 1
        while (maxOf(size.outWidth, size.outHeight) / (k * 2) >= 1600) k *= 2
        val raw = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = k })
        val small = turned(raw, deg)
        val tiny = Bitmap.createScaledBitmap(small, small.width / 3, small.height / 3, true)
        val still = Scene.read(0, maxOf(tiny.width, tiny.height) / minOf(tiny.width, tiny.height).toFloat(), tiny.width >= tiny.height, if (target == null) seen?.faces.orEmpty() else emptyList()) { u, v, out ->
            val c = tiny.getPixel((u * tiny.width).toInt().coerceIn(0, tiny.width - 1), (v * tiny.height).toInt().coerceIn(0, tiny.height - 1))
            val r = Color.red(c) / 255f
            val b = Color.blue(c) / 255f
            out[0] = 0.299f * r + 0.587f * Color.green(c) / 255f + 0.114f * b
            out[1] = (b - out[0]) * 0.564f
            out[2] = (r - out[0]) * 0.713f
        }
        return Shot(jpeg, deg, size.outWidth.toLong() * size.outHeight, small, Master.all(still).associateBy { it.master } + (now.master to now))
    }

    private fun turned(b: Bitmap, deg: Int): Bitmap =
        if (deg == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)

    private fun cut(b: Bitmap, c: Box): Rect {
        val l = (c.l * b.width).roundToInt().coerceIn(0, b.width - 2)
        val t = (c.t * b.height).roundToInt().coerceIn(0, b.height - 2)
        return Rect(l, t, (c.r * b.width).roundToInt().coerceIn(l + 1, b.width), (c.b * b.height).roundToInt().coerceIn(t + 1, b.height))
    }

    /** Salva il ritaglio [crop] della foto (null = intera) in Galleria, nella cartella Ciak, coi dati di scatto. */
    private fun save(s: Shot, crop: Box?, by: String) {
        val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val file = File(cacheDir, "foto.jpg")
        try {
            if (crop == null || s.whole(crop)) file.writeBytes(s.jpeg)
            else {
                @Suppress("DEPRECATION")
                val d = BitmapRegionDecoder.newInstance(s.jpeg, 0, s.jpeg.size, false)!!
                val c = crop.turned(360 - s.deg)
                val l = (c.l * d.width).roundToInt().coerceIn(0, d.width - 2)
                val t = (c.t * d.height).roundToInt().coerceIn(0, d.height - 2)
                val part = d.decodeRegion(Rect(l, t, (c.r * d.width).roundToInt().coerceIn(l + 1, d.width), (c.b * d.height).roundToInt().coerceIn(t + 1, d.height)),
                    BitmapFactory.Options().apply { inSampleSize = if (s.pixels * crop.w * crop.h > MOST) 2 else 1 })
                d.recycle()
                file.outputStream().use { check(part.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
                part.recycle()
                // non si gira l'immagine (ci vorrebbe il doppio della memoria): si scrive da che parte sta l'alto
                if (s.deg != 0) ExifInterface(file.path).apply {
                    setAttribute(ExifInterface.TAG_ORIENTATION, when (s.deg) {
                        90 -> ExifInterface.ORIENTATION_ROTATE_90
                        180 -> ExifInterface.ORIENTATION_ROTATE_180
                        else -> ExifInterface.ORIENTATION_ROTATE_270
                    }.toString())
                    saveAttributes()
                }
                // i dati di scatto passano nel ritaglio; se non riesce la foto vale lo stesso
                runCatching {
                    val from = ExifInterface(ByteArrayInputStream(s.jpeg))
                    val to = ExifInterface(file.path)
                    for (tag in listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
                        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_ISO_SPEED_RATINGS, ExifInterface.TAG_FOCAL_LENGTH))
                        from.getAttribute(tag)?.let { to.setAttribute(tag, it) }
                    to.saveAttributes()
                }
            }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Ciak_${stamp}_${by.replace(' ', '-')}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Ciak")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("galleria")
            try {
                contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                if (Build.VERSION.SDK_INT >= 29)
                    contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                contentResolver.delete(uri, null, null)
                throw e
            }
        } finally {
            file.delete()
        }
    }

    // ---- la foto fatta

    private fun again() {
        shot = null
        proposal = null
        target = null
        live()
    }

    /** La foto appena fatta, ritagliata: sotto, gli altri maestri sulla stessa foto. */
    private fun review(s: Shot, first: Master) {
        release()
        texture = null
        guide = null
        shot = s
        val picture = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8)) }
        val panel = panel()
        val title = ui.text("", 19f, white, bold = true)
        val text = ui.text("", 13.5f, pale).apply { minLines = 2; maxLines = 3 }
        panel.addView(title, ui.lp())
        panel.addView(text, ui.lp(top = 3, bottom = 8))
        panel.addView(ui.text("La stessa foto con gli occhi di un altro:", 12.5f, pale), ui.lp(bottom = 6))
        val keep = ui.pillButton("", white, ui.color(R.color.on_header_chip)) { }
        val whole = ui.pillButton("", white, ui.color(R.color.on_header_chip)) { }
        var now = first

        fun paint() {
            val p = s.crops.getValue(now)
            val r = cut(s.small, p.crop)
            picture.setImageBitmap(Bitmap.createBitmap(s.small, r.left, r.top, r.width(), r.height()))
            picture.contentDescription = "La foto ritagliata: ${now.label}"
            title.text = "${now.label} · ${s.size(p.crop)}"
            text.text = if (p.score >= 0.4f) "${now.rule}. ${p.why}" else "${now.rule}. In questa foto si vede poco."
            keep.text = if (now in s.saved) "Salvata ✓" else "Salva questa"
            whole.text = if (s.all) "Intera salvata ✓" else "Salva l'intera"
            light(now, s.crops.values.toList())
        }
        fun store(crop: Box?, by: String, done: () -> Unit) = work.execute {
            val ok = runCatching { save(s, crop, by) }.isSuccess
            main.post {
                if (isFinishing || isDestroyed) return@post
                if (ok) done() else Toast.makeText(this, "Non riesco a salvare la foto: c'è spazio sul telefono?", Toast.LENGTH_LONG).show()
                if (shot === s) paint()
            }
        }
        masters(panel, now, auto = false) { now = it!!; paint() }
        keep.setOnClickListener {
            val m = now
            if (s.saved.add(m)) { keep.text = "Salvo…"; store(s.crops.getValue(m).crop, m.label) { } }
        }
        whole.setOnClickListener { if (!s.all) { s.all = true; whole.text = "Salvo…"; store(null, "intera") { } } }
        val row = ui.row()
        row.addView(keep, LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { rightMargin = ui.dp(8) })
        row.addView(whole, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        panel.addView(row, ui.lp(top = 10))
        panel.addView(ui.button("Scatta ancora") { again() }, ui.lp(top = 8))
        panel.addView(ui.text("Le foto sono in Galleria, nella cartella Ciak.", 12f, pale).apply { gravity = Gravity.CENTER }, ui.lp(top = 8))
        frame(picture, scroll(panel))
        paint()
    }
}

/** Tiene il contenuto nella sua proporzione, in mezzo allo spazio che c'è. */
@SuppressLint("ViewConstructor")
private class Fit(context: Context, private val ratio: Float) : FrameLayout(context) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(w, h)
        val iw = minOf(w, (h * ratio).toInt())
        val ih = minOf(h, (w / ratio).toInt())
        for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(iw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ih, MeasureSpec.EXACTLY))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) getChildAt(i).let {
            val x = (r - l - it.measuredWidth) / 2
            val y = (b - t - it.measuredHeight) / 2
            it.layout(x, y, x + it.measuredWidth, y + it.measuredHeight)
        }
    }
}

/** La proposta sopra il video: il resto scurito, la cornice e le linee della regola. La cornice scivola, non salta. */
@SuppressLint("ViewConstructor")
private class GuideView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val shade = Paint().apply { color = 0x8C000000.toInt() }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * dp }
    private val thin = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp; color = 0x80FFFFFF.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * dp; color = context.getColor(R.color.accent) }
    private val good = context.getColor(R.color.accent)
    private var lines: List<FloatArray> = emptyList()
    private var goal: Box? = null
    private val at = FloatArray(4)
    private var ready = false
    private var blink = 0f
    /** Il posto da riempire, quando si insegue una parte della scena. */
    private var frame: Box? = null
    var touch: Pair<Float, Float>? = null
        set(value) { field = value; invalidate() }

    fun show(p: Proposal, ready: Boolean) {
        if (goal == null) { at[0] = p.crop.l; at[1] = p.crop.t; at[2] = p.crop.r; at[3] = p.crop.b }
        goal = p.crop
        lines = p.master.lines()
        this.ready = ready
        invalidate()
    }

    /** La parte agganciata è in [at] (null se persa) e deve riempire [frame]. */
    fun chase(at: Box?, frame: Box, by: Master, ready: Boolean) {
        if (goal == null && at != null) { this.at[0] = at.l; this.at[1] = at.t; this.at[2] = at.r; this.at[3] = at.b }
        goal = at
        this.frame = frame
        lines = by.lines()
        this.ready = ready
        invalidate()
    }

    fun leave() { frame = null; goal = null; ready = false; invalidate() }

    fun flash() { blink = 1f; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        goal?.let { g ->
            val to = floatArrayOf(g.l, g.t, g.r, g.b)
            var moving = false
            for (i in 0..3) {
                val d = to[i] - at[i]
                if (abs(d) > 0.001f) { at[i] += d * 0.4f; moving = true } else at[i] = to[i]
            }
            val l = at[0] * w; val t = at[1] * h; val r = at[2] * w; val b = at[3] * h
            // si scurisce quello che resta fuori dalla foto: avvicinandosi è la cornice da riempire, non la proposta
            val out = frame?.let { f -> floatArrayOf(f.l * w, f.t * h, f.r * w, f.b * h) } ?: floatArrayOf(l, t, r, b)
            canvas.drawRect(0f, 0f, w, out[1], shade)
            canvas.drawRect(0f, out[3], w, h, shade)
            canvas.drawRect(0f, out[1], out[0], out[3], shade)
            canvas.drawRect(out[2], out[1], w, out[3], shade)
            for (x in lines) canvas.drawLine(l + x[0] * (r - l), t + x[1] * (b - t), l + x[2] * (r - l), t + x[3] * (b - t), thin)
            rim.color = if (ready || frame != null) good else Color.WHITE
            canvas.drawRect(l, t, r, b, rim)
            if (moving) postInvalidateOnAnimation()
        }
        frame?.let {
            // bianca la meta, azzurra la parte agganciata; combaciano: tutta azzurra
            rim.color = if (ready) good else Color.WHITE
            val d = rim.strokeWidth / 2
            canvas.drawRect(it.l * w + d, it.t * h + d, it.r * w - d, it.b * h - d, rim)
        }
        touch?.let { canvas.drawCircle(it.first * w, it.second * h, 16 * dp, ring) }
        if (blink > 0.02f) {
            canvas.drawColor(Color.argb((blink * 200).toInt(), 0, 0, 0))
            blink *= 0.85f
            postInvalidateOnAnimation()
        }
    }
}

/** Il pulsante di scatto: un tondo bianco nel suo anello. */
private class ShutterView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3 * dp }
    init { isClickable = true; isFocusable = true }
    override fun onDraw(canvas: Canvas) {
        val r = width / 2f
        canvas.drawCircle(r, r, r - 2 * dp, rim)
        canvas.drawCircle(r, r, r - (if (isPressed) 11 else 7) * dp, fill)
    }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}
