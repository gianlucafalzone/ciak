package app.ciak

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Luci: un soggetto al centro e le quattro lampade attorno, da trascinare col dito; sopra si vede come viene
 * l'immagine, che resta ferma mentre il resto scorre. Si sceglie la lampada dello sfondo e per ogni lampada: accesa o
 * spenta, potenza, altezza, bianco o colore, softbox. In fondo gli schemi pronti.
 */
class LightsActivity : CiakActivity() {

    companion object {
        private const val SET = "luci"
        private const val CHOSEN = "luciLampada"
        fun open(activity: Activity) = activity.startActivity(Intent(activity, LightsActivity::class.java))
        /** Il riquadro nella pagina iniziale. */
        fun entry(activity: Activity, ui: Ui, body: LinearLayout) {
            ui.menuRow(ui.card(body), "Luci", "Metti le tue 4 lampade attorno al soggetto e guarda come viene", R.drawable.ic_sun) { open(activity) }
        }
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var set: LightSet
    private var chosen = 0
    private lateinit var picture: LitView
    private lateinit var plan: LampPlan
    private lateinit var lamps: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var advice: LinearLayout
    private lateinit var sony: LinearLayout
    private lateinit var subjects: LinearLayout
    private lateinit var back: LinearLayout
    private lateinit var models: LinearLayout
    private var modelsOpen = false
    private var facts: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        set = LightSet.parse(store.prefs.getString(SET, null)) ?: LightSet.START
        if (MovePrefs.hasModel(store)) set = set.follow(MovePrefs.model(store))
        chosen = store.prefs.getInt(CHOSEN, 0).coerceIn(0, set.lights.size - 1)
        // in cima, accanto alla freccia, solo Uomo, Donna e Oggetto: niente titolo, così l'immagine sta subito sotto
        subjects = ui.column()
        val page = ui.page("", "", trail = subjects, wideTrail = true)
        page.title?.visibility = View.GONE
        page.subtitle?.visibility = View.GONE
        val body = page.body
        picture = LitView(this)
        pin(page)

        models = ui.card(body, "Scegli la modella")
        back = ui.card(body, "Sfondo")

        plan = LampPlan(this).apply {
            onPick = { choose(it) }
            onMove = { i, l -> change(i, l, moving = true) }
            onDrop = { save(); renderPanel(); renderAdvice() }
        }
        body.addView(plan, ui.lp())
        body.addView(ui.text("Trascina una lampada col dito. Sei sopra la stanza: la Sony è in basso, lo sfondo in alto.", 12f, ui.color(R.color.muted)),
            ui.lp(top = 8, bottom = 12))

        val card = ui.card(body)
        lamps = ui.column()
        card.addView(lamps, ui.lp())
        panel = ui.column()
        card.addView(panel, ui.lp(top = 12))

        advice = ui.card(body, "Cosa succede")
        sony = ui.card(body, "Sulla Sony")

        val schemes = ui.card(body, "Schemi pronti")
        schemes.addView(ui.text("Toccane uno: mette le lampade al posto giusto. Poi spostale come vuoi.", 13.5f, ui.color(R.color.muted)), ui.lp(bottom = 4))
        LightSet.SCHEMES.forEachIndexed { i, s ->
            ui.menuRow(schemes, s.name, s.note, R.drawable.ic_sun, divider = i > 0) {
                set = set.copy(lights = s.lights, white = s.white, locked = null)
                chosen = s.lights.indices.filter { s.lights[it].on }.maxByOrNull { s.lights[it].lux } ?: 0
                all()
                (body.parent.parent as? android.widget.ScrollView)?.smoothScrollTo(0, 0)
            }
        }
        body.addView(ui.text("Le misure sono quelle dichiarate da Aputure e amaran. Il softbox della LS 60d è una stima, perché dipende da quale usi. " +
            "Le pareti chiare di una stanza vera schiariscono un po' le ombre.", 12.5f, ui.color(R.color.muted)), ui.lp(top = 4))
        all()
    }

    /** L'intestazione e l'immagine restano ferme in cima e sotto scorre il resto: si cambia una luce e si vede subito. */
    private fun pin(page: Ui.Page) {
        val inner = page.body.parent as LinearLayout
        val scroll = inner.parent as android.widget.ScrollView
        inner.removeView(page.header)
        inner.background = null
        (scroll.parent as android.view.ViewGroup).removeView(scroll)
        val screen = ui.column()
        screen.setBackgroundColor(ui.color(R.color.bg))
        screen.addView(page.header, ui.lp())
        screen.addView(picture, ui.lp())
        screen.addView(scroll, ui.lp(height = 0, weight = 1f))
        setContentView(screen)
    }

    /** Gli esempi fra cui è stata scelta la donna: un riquadro che si apre, solo con «Donna». */
    private fun renderModels() {
        models.visibility = if (set.subject == Stage.Subject.WOMAN) View.VISIBLE else View.GONE
        while (models.childCount > 1) models.removeViewAt(1)
        models.addView(ui.text("La donna delle luci e dei movimenti è la B1, quella che hai scelto. Gli esempi restano qui da confrontare.", 13.5f, ui.color(R.color.muted)), ui.lp(bottom = 8))
        models.addView(ui.button(if (modelsOpen) "Chiudi gli esempi" else "Guarda gli esempi") {
            modelsOpen = !modelsOpen
            renderModels()
        }, ui.lp())
        if (!modelsOpen) return
        models.addView(ui.text("Quale ti piace? Mandami il nome da Idee e richieste", 15f, ui.color(R.color.accent_text), bold = true), ui.lp(top = 10))
        for (model in ModelExamples.ALL) {
            models.addView(ui.text("${model.name} · ${model.about}", 15f, bold = true), ui.lp(top = 14, bottom = 4))
            models.addView(ImageView(this).apply {
                adjustViewBounds = true
                setImageBitmap(assets.open(model.file).use { BitmapFactory.decodeStream(it) })
                contentDescription = "Esempio ${model.name}: di fronte e di tre quarti"
            }, ui.lp())
        }
    }

    /** Quale lampada illumina lo sfondo. */
    private fun renderBack() {
        while (back.childCount > 1) back.removeViewAt(1)
        back.addView(ui.text("La lampada che scegli illumina solo lo sfondo: non la puoi usare per il soggetto. La sua potenza è quella vera, regolala qui sotto.", 13.5f, ui.color(R.color.muted)), ui.lp(bottom = 8))
        val none = "Nessuna"
        ui.tiles(back, listOf(none) + set.lights.map { it.lamp.short }, set.background?.short ?: none, set.lights.size + 1) { label ->
            val i = set.lights.indexOfFirst { it.lamp.short == label }
            set = set.withBackground(set.lights.getOrNull(i)?.lamp)
            if (i >= 0) chosen = i
            all()
        }
        val free = set.lights.filter { !it.wall }.map { it.lamp }
        fun names(key: Boolean) = free.filter { it.key == key }.joinToString(" e ") { it.short }.ifEmpty { "nessuna" }
        back.addView(ui.text("Per il soggetto restano. Principali: ${names(true)}. D'effetto: ${names(false)}.", 13f, ui.color(R.color.accent_text)), ui.lp(top = 8))
    }

    private fun save() = store.prefs.edit().putString(SET, set.text()).putInt(CHOSEN, chosen).apply()

    /** Tutto da capo: le lampade sono cambiate in blocco. */
    private fun all() {
        save()
        renderSubjects()
        renderModels()
        renderLamps()
        renderPanel()
        renderAdvice()
        show()
    }

    private fun show() {
        plan.show(set, chosen)
        picture.show(set) { sensor ->
            picture.exposure = sensor
            renderSony()
        }
    }

    private fun choose(i: Int) {
        if (i == chosen) return
        chosen = i
        save()
        renderLamps()
        renderPanel()
        plan.show(set, chosen)
    }

    /** Una lampada cambia; [moving]: col dito ancora giù, si aggiornano solo i disegni e i numeri. */
    private fun change(i: Int, light: Placed, moving: Boolean = false) {
        set = set.copy(lights = set.lights.toMutableList().also { it[i] = light })
        renderFacts()
        show()
        if (moving) return
        save()
        renderLamps()
        renderAdvice()
    }

    private fun renderSubjects() {
        subjects.removeAllViews()
        ui.tiles(subjects, Stage.Subject.entries.map { it.label }, set.subject.label, Stage.Subject.entries.size) { label ->
            set = set.copy(subject = Stage.Subject.entries.first { it.label == label })
            // la scelta fra uomo e donna vale anche per i disegni dei movimenti
            if (set.subject != Stage.Subject.THING) MovePrefs.setModel(store, if (set.subject == Stage.Subject.WOMAN) People.Model.WOMAN else People.Model.MAN)
            all()
        }
    }

    private fun renderLamps() {
        renderBack()
        lamps.removeAllViews()
        fun name(i: Int) = set.lights[i].let { it.lamp.short + "\n" + if (!it.on) "spenta" else if (it.wall) "sfondo ${it.power}%" else "${it.power}%" }
        ui.tiles(lamps, set.lights.indices.map(::name), name(chosen), set.lights.size, lines = 2) { label ->
            choose(set.lights.indices.first { name(it) == label })
        }
    }

    private fun renderPanel() {
        panel.removeAllViews()
        val light = set.lights[chosen]
        val lamp = light.lamp
        val head = ui.row()
        head.addView(ui.text(lamp.label, 17f, bold = true), LinearLayout.LayoutParams(0, ui.wrap, 1f))
        head.addView(ui.chip(if (light.on) "Spegni" else "Accendi", ui.color(if (light.on) R.color.ink else R.color.on_primary), ui.color(if (light.on) R.color.selected else R.color.primary)) {
            change(chosen, light().copy(on = !light().on))
            renderPanel()
        })
        panel.addView(head, ui.lp())
        facts = ui.text("", 13.5f, ui.color(R.color.accent_text)).also { panel.addView(it, ui.lp(top = 2)) }
        renderFacts()
        panel.addView(ui.text(lamp.about, 13f, ui.color(R.color.muted)), ui.lp(top = 4))
        if (!light.on) return

        slider("Potenza", 1, 100, light.power, { "$it%" }) { light().copy(power = it) }
        slider("Altezza", -10, 15, (light.up * 10).roundToInt(), { height(it) }) { light().copy(up = it / 10.0) }
        if (lamp.boxed != null) pick("Come esce la luce", listOfNotNull("Nuda", "Softbox", "Griglia".takeIf { lamp.gridLux != null }),
            if (light.gridded) "Griglia" else if (light.box) "Softbox" else "Nuda") {
            light().copy(box = it != "Nuda", grid = it == "Griglia")
        }
        if (light.gridded) panel.addView(ui.text("La griglia si monta sul softbox: stringe il fascio (sullo sfondo fa uno spot) e passa meno luce. I suoi lux sono una stima: amaran non li dà.", 13f, ui.color(R.color.muted)), ui.lp(top = 6))
        if (lamp.lens && !light.box) slider("Lente (fascio)", lamp.beam.first, lamp.beam.last, light.beam,
            { "$it° · " + if (it < 22) "concentrato" else if (it < 35) "medio" else "largo" }) { light().copy(beam = it) }
        if (lamp.colors) pick("Luce", listOf("Bianca", "Colorata"), if (light.hue == null) "Bianca" else "Colorata") {
            light().copy(hue = if (it == "Bianca") null else light().hue ?: 215)
        }
        if (light.hue != null) spectrum(light.hue, light.sat)
        else if (lamp.kelvin.first < lamp.kelvin.last) slider("Bianco", lamp.kelvin.first / 100, lamp.kelvin.last / 100, light.kelvin / 100, { "${it * 100}K · ${warmth(it * 100)}" }) {
            light().copy(kelvin = it * 100)
        }
        pick("Dove punta", listOf("Soggetto", "Sfondo"), if (light.wall) "Sfondo" else "Soggetto") { light().copy(wall = it == "Sfondo") }
        if (light.wall) {
            panel.addView(ui.text("Usata per lo sfondo: fa un alone dietro il soggetto, più forte al centro, e il soggetto non lo illumina.", 13f, ui.color(R.color.accent_text)), ui.lp(top = 6))
            slider("Spot sullo sfondo", 0, 100, light.focus, { if (it == 0) "com'è il fascio" else "$it% · " + if (it < 60) "stretto" else "strettissimo" }) { light().copy(focus = it) }
            panel.addView(ui.text("Stringe l'alone e fa scurire presto attorno, come con un cono davanti alla lampada; il centro resta della sua potenza. Se il centro è tutto bianco, abbassa la potenza.", 12.5f, ui.color(R.color.muted)), ui.lp(top = 6))
        }
    }

    private fun light() = set.lights[chosen]

    private fun height(tenths: Int) = when {
        tenths == 0 -> "all'altezza ${set.subject.the}"
        else -> "${if (abs(tenths) >= 10) "%.1f m".format(java.util.Locale.ITALY, abs(tenths) / 10.0) else "${abs(tenths) * 10} cm"} ${if (tenths > 0) "sopra" else "sotto"}"
    }

    private fun warmth(kelvin: Int) = if (kelvin < 3900) "caldo" else if (kelvin < 5000) "medio" else if (kelvin < 6200) "giorno" else "freddo"

    private fun renderFacts() {
        val l = light()
        val far = "a %.1f m".format(java.util.Locale.ITALY, l.far)
        facts?.text = if (!l.on) "Spenta" else if (l.wall) "${l.role} · dal soggetto $far" else "${l.role} · $far · ${if (l.lux < 10) "%.1f".format(java.util.Locale.ITALY, l.lux) else l.lux.roundToInt().toString()} lux sul soggetto"
    }

    /** Il nome di un comando e a destra quanto vale. */
    private fun heading(name: String, value: String): TextView {
        val row = ui.row()
        row.addView(ui.text(name, 13f, ui.color(R.color.muted)), LinearLayout.LayoutParams(0, ui.wrap, 1f))
        val number = ui.text(value, 13.5f, bold = true)
        row.addView(number)
        panel.addView(row, ui.lp(top = 14))
        return number
    }

    /** Il colore si tocca direttamente nello spettro, o si cerca trascinando il dito. */
    private fun spectrum(hue: Int, sat: Int) {
        val number = heading("Colore", Spectrum.name(hue, sat))
        panel.addView(SpectrumView(this, hue, sat).apply {
            onPick = { h, s ->
                number.text = Spectrum.name(h, s)
                change(chosen, light().copy(hue = h, sat = s), moving = true)
            }
            onDrop = {
                save()
                renderLamps()
                renderAdvice()
            }
        }, ui.lp(height = ui.dp(180), top = 6))
        panel.addView(ui.text("Tocca il colore: di lato cambi la tinta, verso il basso diventa più tenue, fino al bianco.", 12.5f, ui.color(R.color.muted)), ui.lp(top = 6))
    }

    private fun slider(name: String, from: Int, to: Int, value: Int, say: (Int) -> String, made: (Int) -> Placed) {
        val number = heading(name, say(value))
        panel.addView(SeekBar(this).apply {
            max = to - from
            progress = value - from
            contentDescription = name
            thumbTintList = ColorStateList.valueOf(ui.color(R.color.primary))
            progressTintList = ColorStateList.valueOf(ui.color(R.color.primary))
            progressBackgroundTintList = ColorStateList.valueOf(ui.color(R.color.muted))
            minimumHeight = ui.dp(32)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, p: Int, user: Boolean) {
                    if (!user) return
                    number.text = say(p + from)
                    change(chosen, made(p + from), moving = true)
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {
                    save()
                    renderLamps()
                    renderAdvice()
                }
            })
        }, ui.lp(height = ui.dp(32), top = 2))
    }

    private fun pick(name: String, options: List<String>, now: String, made: (String) -> Placed) {
        ui.label(panel, name)
        ui.tiles(panel, options, now, options.size) {
            change(chosen, made(it))
            renderPanel()
        }
    }

    private fun renderAdvice() {
        while (advice.childCount > 1) advice.removeViewAt(1)
        for (line in set.advice()) advice.addView(ui.text(line, 14.5f), ui.lp(bottom = 6))
    }

    private var said = ""

    private fun renderSony() {
        val now = picture.exposure
        val key = "${LightMath.setting(now)} ${set.white} ${set.locked != null}"
        if (key == said) return
        said = key
        while (sony.childCount > 1) sony.removeViewAt(1)
        sony.addView(ui.text(LightMath.setting(now), 17f, ui.color(R.color.accent_text), bold = true), ui.lp())
        sony.addView(ui.text("Un punto di partenza, coi profili normali: controlla con le zebre.", 13f, ui.color(R.color.muted)), ui.lp(top = 2))
        ui.label(sony, "Esposizione")
        ui.tiles(sony, listOf("Automatica", "Bloccata"), if (set.locked == null) "Automatica" else "Bloccata", 2) {
            set = set.copy(locked = if (it == "Bloccata") picture.exposure else null)
            save()
            show()
        }
        sony.addView(ui.text("Bloccala per vedere quanto schiarisce o scurisce ogni lampada.", 12.5f, ui.color(R.color.muted)), ui.lp(top = 6))
        ui.label(sony, "Bilanciamento del bianco")
        ui.tiles(sony, LightSet.WHITES.map { "${it}K" }, "${set.white}K", LightSet.WHITES.size) { label ->
            set = set.copy(white = label.dropLast(1).toInt())
            save()
            show()
        }
    }
}

/** Lo spettro dei colori ([Spectrum]): un cerchietto segna quello scelto. */
@SuppressLint("ViewConstructor")
class SpectrumView(context: Context, private var hue: Int, private var sat: Int) : View(context) {
    var onPick: (Int, Int) -> Unit = { _, _ -> }
    var onDrop: () -> Unit = {}
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val hues = IntArray(13) { android.graphics.Color.HSVToColor(floatArrayOf(it * 30f % 360, 1f, 1f)) }
    private var across: Shader? = null
    private var down: Shader? = null

    init { contentDescription = "Lo spettro dei colori: tocca per scegliere" }

    private fun dp(v: Float) = v * density

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        across = LinearGradient(0f, 0f, w.toFloat(), 0f, hues, null, Shader.TileMode.CLAMP)
        down = LinearGradient(0f, 0f, 0f, h.toFloat(), 0x00FFFFFF, 0xFFFFFFFF.toInt(), Shader.TileMode.CLAMP)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                // col dito sullo spettro la pagina non scorre
                parent?.requestDisallowInterceptTouchEvent(true)
                val (h, s) = Spectrum.at(event.x / width, event.y / height)
                if (h != hue || s != sat) {
                    hue = h
                    sat = s
                    invalidate()
                    onPick(h, s)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onDrop()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        path.reset()
        path.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), dp(12f), dp(12f), Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)
        fill.shader = across
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        fill.shader = down
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        fill.shader = null
        canvas.restore()
        // il cerchietto resta tutto dentro, anche coi colori sul bordo
        val (px, py) = Spectrum.place(hue, sat)
        val r = dp(11f)
        val x = (px * width).coerceIn(r + dp(2f), width - r - dp(2f))
        val y = (py * height).coerceIn(r + dp(2f), height - r - dp(2f))
        fill.color = android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), sat / 100f, 1f))
        canvas.drawCircle(x, y, r, fill)
        line.color = 0xFF000000.toInt()
        line.strokeWidth = dp(5f)
        canvas.drawCircle(x, y, r, line)
        line.color = 0xFFFFFFFF.toInt()
        line.strokeWidth = dp(2.5f)
        canvas.drawCircle(x, y, r, line)
    }
}

/** L'immagine del soggetto con le luci del set, larga quanto lo schermo. */
@SuppressLint("ViewConstructor")
class LitView(context: Context) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val main = Handler(Looper.getMainLooper())
    private var shown: Bitmap? = null
    private var wanted: LightSet? = null
    private var busy = false
    private var done: ((Double) -> Unit)? = null
    /** I lux per cui l'immagine è esposta. */
    var exposure = 500.0

    init { contentDescription = "Come viene il soggetto con queste luci" }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        // al massimo il 42% dello schermo: sotto deve restare posto per i comandi, anche col telefono sdraiato
        setMeasuredDimension(w, min(w * Stage.H / Stage.W, (resources.displayMetrics.heightPixels * 0.42f).toInt()))
    }

    /** Rifà l'immagine a parte; se intanto il set cambia ancora, alla fine fa solo l'ultimo. */
    fun show(set: LightSet, ready: (Double) -> Unit) {
        wanted = set
        done = ready
        next()
    }

    private fun next() {
        val set = wanted ?: return
        if (busy) return
        wanted = null
        busy = true
        val app = context.applicationContext
        Lit.worker.execute {
            val made = runCatching { Lit.render(app, set) }.getOrNull()
            main.post {
                busy = false
                if (made != null) {
                    shown = made.first
                    done?.invoke(made.second)
                    invalidate()
                }
                next()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF000000.toInt())
        val b = shown ?: return
        val (w, h) = Anamorphic.fit(width.toFloat(), height.toFloat(), Stage.W.toFloat() / Stage.H)
        canvas.drawBitmap(b, null, RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2), paint)
    }
}

/** Somma le immagini di ogni lampada ([Stage.mix]) coi loro colori, in luce vera, e le espone. Solo da [worker]. */
object Lit {
    val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "luci").apply { isDaemon = true } }
    private val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    private val pool = Executors.newFixedThreadPool(cores) { r -> Thread(r, "luci-somma").apply { isDaemon = true } }
    private const val N = Stage.W * Stage.H
    /** Le ultime immagini aperte (1,3 MB l'una): spostando una lampada servono quasi sempre le stesse. */
    private val cache = android.util.LruCache<String, Bitmap>(min(40, (Runtime.getRuntime().maxMemory() shr 20).toInt() / 5))

    /** La luce di una lampada, già sommata, finché non si sposta. */
    private class Layer { var mix: Map<String, Double>? = null; var subject: Stage.Subject? = null; val sum = FloatArray(N * 3) }
    private val layers = HashMap<Lamp, Layer>()
    private var mask: Pair<Stage.Subject, FloatArray>? = null
    private val linear = FloatArray(256) { (it / 255f) * (it / 255f) * Stage.FULL.toFloat() }

    private const val TOP = 4f
    private const val TONES = 16384
    /** Dalla luce esposta (1 = foglio bianco) al pixel: fedele fino ai toni chiari, poi si piega piano come una pellicola. */
    private val tones = IntArray(TONES + 1) {
        val v = it * TOP / TONES
        val soft = if (v < 0.6f) LightMath.toe(v.toDouble()).toFloat() else 0.6f + 0.4f * (1 - kotlin.math.exp(-(v - 0.6f) / 0.4f))
        ((if (soft <= 0.0031308f) soft * 12.92f else 1.055f * soft.pow(1 / 2.4f) - 0.055f) * 255).roundToInt().coerceIn(0, 255)
    }

    private fun rows(work: (Int, Int) -> Unit) {
        val step = (N + cores - 1) / cores
        (0 until cores).map { i -> pool.submit { work(i * step, min(N, (i + 1) * step)) } }.forEach { it.get() }
    }

    private fun open(context: Context, subject: Stage.Subject, name: String): Bitmap? {
        val file = "luci/${subject.folder}/$name.webp"
        return cache.get(file) ?: runCatching {
            context.assets.open(file).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }) }
        }.getOrNull()?.also { cache.put(file, it) }
    }

    private fun fill(context: Context, subject: Stage.Subject, layer: Layer, mix: Map<String, Double>) {
        if (layer.mix == mix && layer.subject == subject) return
        layer.mix = null
        val images = mix.entries.map { (name, k) -> pool.submit<Pair<Bitmap?, Float>> { open(context, subject, name) to k.toFloat() } }.map { it.get() }
        val sum = layer.sum
        rows { from, to ->
            sum.fill(0f, from * 3, to * 3)
            // a righe intere
            val y0 = from / Stage.W
            val line = IntArray(Stage.W)
            for ((b, k) in images) {
                if (b == null) continue
                for (y in y0..min(Stage.H - 1, (to - 1) / Stage.W)) {
                    b.getPixels(line, 0, Stage.W, 0, y, Stage.W, 1)
                    for (x in max(0, from - y * Stage.W) until min(Stage.W, to - y * Stage.W)) {
                        val p = line[x]
                        val o = (y * Stage.W + x) * 3
                        sum[o] += linear[p shr 16 and 255] * k
                        sum[o + 1] += linear[p shr 8 and 255] * k
                        sum[o + 2] += linear[p and 255] * k
                    }
                }
            }
        }
        layer.mix = mix
        layer.subject = subject
    }

    /** L'immagine e i lux per cui è esposta. */
    fun render(context: Context, set: LightSet): Pair<Bitmap, Double> {
        val back = mask?.takeIf { it.first == set.subject }?.second ?: FloatArray(N).also { m ->
            open(context, set.subject, "m")?.let { b ->
                val px = IntArray(N)
                b.getPixels(px, 0, Stage.W, 0, 0, Stage.W, Stage.H)
                for (i in 0 until N) m[i] = (px[i] and 255) / 255f
            }
            mask = set.subject to m
        }
        class Part(val sum: FloatArray, val r: Float, val g: Float, val b: Float, val behind: Float, val light: Placed)
        val on = set.lights.filter { it.on }
        val parts = on.filter { !it.wall }.map { l ->
            val layer = layers.getOrPut(l.lamp) { Layer() }
            fill(context, set.subject, layer, Stage.mix(l))
            val c = LightMath.color(l, set.white)
            val k = Stage.scale(l)
            Part(layer.sum, (c[0] * k).toFloat(), (c[1] * k).toFloat(), (c[2] * k).toFloat(), Stage.behind(l).toFloat() - 1, l)
        }
        val out = FloatArray(N * 3)
        fun subject() = rows { from, to ->
            for (p in parts) {
                val spot = p.light.spot
                for (i in from until to) {
                    val o = i * 3
                    var k = 1 + p.behind * back[i]
                    // con la lente o la griglia il fascio fa un alone anche sullo sfondo
                    if (spot && back[i] > 0) {
                        val (x, z) = Stage.onWall(set.subject, i % Stage.W, i / Stage.W)
                        k *= 1 - back[i] * (1 - Stage.halo(p.light, x, z).toFloat())
                    }
                    out[o] += p.sum[o] * p.r * k
                    out[o + 1] += p.sum[o + 1] * p.g * k
                    out[o + 2] += p.sum[o + 2] * p.b * k
                }
            }
        }
        /** Le lampade dello sfondo si calcolano punto per punto: un alone dietro il soggetto. */
        fun wall() {
            for (l in on) if (l.wall) {
                val c = LightMath.color(l, set.white)
                rows { from, to ->
                    for (i in from until to) if (back[i] > 0) {
                        val (x, z) = Stage.onWall(set.subject, i % Stage.W, i / Stage.W)
                        val e = Stage.wallLux(l, x, z) * Stage.WALL_GREY * back[i]
                        val o = i * 3
                        out[o] += (c[0] * e).toFloat()
                        out[o + 1] += (c[1] * e).toFloat()
                        out[o + 2] += (c[2] * e).toFloat()
                    }
                }
            }
        }
        // l'esposizione si misura senza le lampade dello sfondo: la loro potenza non viene compensata
        subject()
        val lux = set.locked ?: expose(out, back, set)
        wall()
        val gain = (TONES / TOP / lux).toFloat()
        val px = IntArray(N)
        rows { from, to ->
            for (i in from until to) {
                val o = i * 3
                val r = tones[min(out[o] * gain, TONES.toFloat()).toInt()]
                val g = tones[min(out[o + 1] * gain, TONES.toFloat()).toInt()]
                val b = tones[min(out[o + 2] * gain, TONES.toFloat()).toInt()]
                px[i] = (255 shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(px, Stage.W, Stage.H, Bitmap.Config.ARGB_8888) to lux
    }

    /** L'esposizione automatica: le parti chiare del soggetto appena sotto il bianco, con un limite ([LightMath.exposure]). */
    private fun expose(out: FloatArray, back: FloatArray, set: LightSet): Double {
        val on = FloatArray(N / 11 + 1)
        var n = 0
        for (i in 0 until N step 11) if (back[i] < 0.5f)
            on[n++] = max(0.2126f * out[i * 3] + 0.7152f * out[i * 3 + 1] + 0.0722f * out[i * 3 + 2], max(out[i * 3], out[i * 3 + 2]) * 0.5f)
        val high = if (n == 0) 0f else { on.sort(0, n); on[(n * 0.96).toInt()] }
        return LightMath.exposure(high / 0.75, set.lights.sumOf { it.lux })
    }
}

/** Il set visto dall'alto: il soggetto al centro, la Sony in basso, lo sfondo in alto e le lampade da trascinare. */
@SuppressLint("ViewConstructor")
class LampPlan(context: Context) : View(context) {
    var onPick: (Int) -> Unit = {}
    var onMove: (Int, Placed) -> Unit = { _, _ -> }
    var onDrop: () -> Unit = {}
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val path = Path()
    private var set: LightSet? = null
    private var chosen = 0
    private var held = -1
    private var gapX = 0f
    private var gapY = 0f

    init { contentDescription = "Il set visto dall'alto, con le lampade da trascinare" }

    private fun dp(v: Float) = v * density

    fun show(set: LightSet, chosen: Int) {
        this.set = set
        this.chosen = chosen
        invalidate()
    }

    private val k get() = width / WIDE
    private fun px(x: Double) = width / 2f + x.toFloat() * k
    private fun py(y: Double) = (TOP - y.toFloat()) * k

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        setMeasuredDimension(w, (w / WIDE * (TOP + BOTTOM)).toInt())
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val lights = set?.lights ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // quella scelta vince se due sono vicine
                val near = lights.indices.map { it to hypot(px(lights[it].x) - event.x, py(lights[it].y) - event.y) - if (it == chosen) dp(10f) else 0f }.minByOrNull { it.second }
                if (near == null || near.second > dp(34f)) return false
                held = near.first
                gapX = px(lights[held].x) - event.x
                gapY = py(lights[held].y) - event.y
                parent?.requestDisallowInterceptTouchEvent(true)
                onPick(held)
            }
            MotionEvent.ACTION_MOVE -> if (held >= 0) {
                val x = ((event.x + gapX - width / 2f) / k).toDouble()
                val y = TOP - ((event.y + gapY) / k).toDouble()
                onMove(held, lights[held].at(x, y))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (held >= 0) onDrop()
                held = -1
            }
        }
        return true
    }

    private fun label(canvas: Canvas, s: String, x: Float, y: Float, size: Float, color: Int) {
        text.textSize = dp(size)
        text.color = color
        canvas.drawText(s, x, y, text)
    }

    private fun tint(c: Int, a: Int) = (c and 0xFFFFFF) or (a shl 24)

    /** Il colore di una lampada nel disegno. */
    private fun color(l: Placed): Int {
        val c = LightMath.color(l, 5600)
        val top = c.max()
        return c.fold(0xFF) { acc, v -> (acc shl 8) or (((v / top).pow(1 / 2.2)) * 255).roundToInt() }
    }

    override fun onDraw(canvas: Canvas) {
        val set = set ?: return
        val r = RectF(0f, 0f, width.toFloat(), height.toFloat())
        path.reset()
        path.addRoundRect(r, dp(16f), dp(16f), Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)
        canvas.drawColor(0xFF111A27.toInt())
        // lo sfondo
        fill.shader = null
        fill.color = 0xFF55606F.toInt()
        canvas.drawRect(0f, py(Stage.WALL) - dp(7f), width.toFloat(), py(Stage.WALL), fill)
        label(canvas, "SFONDO", width / 2f, py(Stage.WALL) - dp(12f), 10f, 0xFF9AA7B8.toInt())
        // le distanze, a un metro e a due
        line.color = 0x33FFFFFF
        line.strokeWidth = dp(1f)
        for (m in 1..2) {
            canvas.drawCircle(px(0.0), py(0.0), m * k, line)
            label(canvas, "$m m", px(m * 0.7071) + dp(4f), py(-m * 0.7071) + dp(12f), 10f, 0x88FFFFFF.toInt())
        }
        // la Sony e cosa inquadra
        val back = set.subject.back
        val side = set.subject.wide / 2 / back
        fill.color = 0x263DA9FF
        path.reset()
        path.moveTo(px(0.0), py(-back))
        path.lineTo(px(-side * (back + Stage.WALL)), py(Stage.WALL))
        path.lineTo(px(side * (back + Stage.WALL)), py(Stage.WALL))
        path.close()
        canvas.drawPath(path, fill)
        fill.color = 0xFF3DA9FF.toInt()
        val cy = py(-back)
        canvas.drawRoundRect(px(0.0) - dp(10f), cy, px(0.0) + dp(10f), cy + dp(14f), dp(3f), dp(3f), fill)
        canvas.drawRect(px(0.0) - dp(5f), cy - dp(5f), px(0.0) + dp(5f), cy, fill)
        label(canvas, "Sony", px(0.0) + dp(28f), cy + dp(11f), 11f, 0xFFBCC7D6.toInt())
        // i fasci, sotto a tutto
        for (l in set.lights) if (l.on) beam(canvas, l)
        // il soggetto, che guarda la Sony
        fill.color = 0xFFFF7A59.toInt()
        if (set.subject != Stage.Subject.THING) {
            canvas.drawOval(px(-0.23), py(0.11), px(0.23), py(-0.11), fill)
            fill.color = 0xFFFFB199.toInt()
            canvas.drawCircle(px(0.0), py(-0.03), 0.1f * k, fill)
            canvas.drawCircle(px(0.0), py(-0.14), 0.025f * k, fill)
        } else canvas.drawCircle(px(0.0), py(0.0), 0.09f * k, fill)
        set.lights.forEachIndexed { i, l -> if (i != chosen) lamp(canvas, l, false) }
        lamp(canvas, set.lights[chosen], true)
        canvas.restore()
    }

    private fun beam(canvas: Canvas, l: Placed) {
        val x = px(l.x)
        val y = py(l.y)
        val tx = px(0.0)
        val ty = if (l.wall) py(Stage.WALL) else py(0.0)
        val long = hypot(tx - x, ty - y).coerceAtLeast(1f)
        val ux = (tx - x) / long
        val uy = (ty - y) / long
        val half = Math.toRadians(if (l.spot) l.cone / 2.0 else 24.0)
        val c = color(l)
        val a = (70 + 90 * (l.power / 100f)).toInt()
        fill.shader = LinearGradient(x, y, tx, ty, tint(c, a), tint(c, if (l.wall) 90 else 0), Shader.TileMode.CLAMP)
        path.reset()
        path.moveTo(x, y)
        for (s in listOf(-1, 1)) {
            val cos = cos(half * s).toFloat()
            val sin = sin(half * s).toFloat()
            path.lineTo(x + (ux * cos - uy * sin) * long / cos, y + (ux * sin + uy * cos) * long / cos)
        }
        path.close()
        canvas.drawPath(path, fill)
        fill.shader = null
    }

    private fun lamp(canvas: Canvas, l: Placed, on: Boolean) {
        val x = px(l.x)
        val y = py(l.y)
        val r = dp(if (on) 15f else 13f)
        fill.color = if (l.on) color(l) else 0xFF2A3444.toInt()
        canvas.drawCircle(x, y, r, fill)
        line.color = if (on) 0xFF3DA9FF.toInt() else 0xFF0B1118.toInt()
        line.strokeWidth = dp(if (on) 3f else 1.5f)
        canvas.drawCircle(x, y, r, line)
        // il nome sotto, o sopra se la lampada è in basso
        val s = if (l.on) l.lamp.short else "${l.lamp.short} spenta"
        text.textSize = dp(11f)
        val half = text.measureText(s) / 2 + dp(5f)
        val tx = x.coerceIn(half + dp(2f), width - half - dp(2f))
        val ty = if (y + r + dp(20f) > height) y - r - dp(8f) else y + r + dp(14f)
        fill.color = 0xB3000000.toInt()
        canvas.drawRoundRect(tx - half, ty - dp(11f), tx + half, ty + dp(4f), dp(5f), dp(5f), fill)
        label(canvas, s, tx, ty, 11f, if (on) 0xFF7CC8FF.toInt() else if (l.on) 0xFFFFFFFF.toInt() else 0xFF8B97A9.toInt())
    }

    private companion object {
        /** Quanti metri si vedono: da un lato all'altro, dietro e davanti al soggetto. */
        const val WIDE = 5.2f
        const val TOP = 2.15f
        const val BOTTOM = 2.65f
    }
}
