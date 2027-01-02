package app.ciak

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.Editable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Lo schermo del telefono di scena ([Prop]), disegnato: in piccolo come anteprima, a tutto schermo in scena. */
class PropView(context: Context, prop: Prop) : View(context) {
    var prop = prop
        set(v) { field = v; invalidate() }
    var photo: Bitmap? = null
        set(v) { field = v; invalidate() }
    /** quando è partito (uptimeMillis); 0: anteprima, sempre accesa e ferma */
    var start = 0L
        set(v) { field = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val drops = java.util.Random(7).let { r -> List(110) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()) } }

    private fun mix(a: Int, b: Int, k: Float) = Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt())

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.BLACK)
        val ms = if (start == 0L) Long.MAX_VALUE / 4 else SystemClock.uptimeMillis() - start
        val k = if (start == 0L) 1f else prop.lit(ms)
        if (k > 0f) {
            scene(c, width.toFloat(), height.toFloat(), if (start == 0L) 0f else ms / 1000f)
            if (k < 1f) c.drawColor(Color.argb(((1 - k) * 255).toInt(), 0, 0, 0))
        }
        if (start != 0L) postInvalidateOnAnimation()
    }

    private fun scene(c: Canvas, w: Float, h: Float, t: Float) {
        val p = prop
        val s = minOf(w, h)
        if (p.kind == Prop.Kind.LIGHT) return c.drawColor(p.color)
        if (p.kind == Prop.Kind.PHOTO) {
            val b = photo
            if (b != null) {
                // riempie lo schermo: quello che avanza si taglia
                val z = maxOf(w / b.width, h / b.height)
                val l = (w - b.width * z) / 2
                val u = (h - b.height * z) / 2
                c.drawBitmap(b, null, RectF(l, u, l + b.width * z, u + b.height * z), paint)
            } else write(c, "Scegli la foto", w / 2, h / 2, s * 0.09f, 0xFF8A9299.toInt(), w * 0.8f)
            if (p.time.isNotBlank()) write(c, p.time, w - s * 0.16f, h - s * 0.11f, s * 0.06f, Color.WHITE, w, bold = true)
            return
        }
        paint.shader = LinearGradient(0f, 0f, 0f, h, mix(p.color, Color.BLACK, 0.25f), mix(p.color, Color.BLACK, 0.75f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        if (p.rain) rain(c, w, h, s, t)
        if (p.kind == Prop.Kind.CLOCK) {
            write(c, p.time, w / 2, h / 2, if (w > h) h * 0.5f else w * 0.34f, Color.WHITE, w * 0.9f, light = true)
            return
        }
        if (p.sender.isBlank()) return write(c, p.text, w / 2, h / 2, s * 0.16f, Color.WHITE, w * 0.86f, bold = true)
        // da chi, l'ora e il fumetto, tutti insieme al centro
        val size = s * if (w > h) 0.13f else 0.1f
        val wide = minOf(w * 0.86f, size * 11)
        val pad = size * 0.55f
        val body = lay(p.text, size, 0xFF101418.toInt(), (wide - pad * 2).toInt(), Layout.Alignment.ALIGN_NORMAL, bold = true)
        val top = (h - (size * 2.9f + body.height + pad * 2)) / 2
        write(c, p.sender, w / 2, top + size * 0.6f, size * 1.1f, Color.WHITE, w * 0.9f, bold = true)
        if (p.time.isNotBlank()) write(c, p.time, w / 2, top + size * 1.75f, size * 0.6f, 0xCCFFFFFF.toInt(), w * 0.9f)
        paint.color = 0xF2FFFFFF.toInt()
        val x = (w - wide) / 2
        val y = top + size * 2.9f
        c.drawRoundRect(x, y, x + wide, y + body.height + pad * 2, size * 0.5f, size * 0.5f, paint)
        c.save()
        c.translate(x + pad, y + pad)
        body.draw(c)
        c.restore()
    }

    /** Luci sfocate dietro il vetro e pioggia che scende davanti. */
    private fun rain(c: Canvas, w: Float, h: Float, s: Float, t: Float) {
        for (d in drops.take(14)) {
            val r = s * (0.06f + 0.12f * d[2])
            val glow = mix(prop.color, Color.WHITE, 0.35f) and 0xFFFFFF
            paint.shader = RadialGradient(d[0] * w, d[1] * h, r, glow or 0x50000000, glow, Shader.TileMode.CLAMP)
            c.drawCircle(d[0] * w, d[1] * h, r, paint)
        }
        paint.shader = null
        paint.strokeCap = Paint.Cap.ROUND
        for (d in drops) {
            val long = s * (0.05f + 0.12f * d[2])
            val y = (d[1] + t * (0.5f + 0.9f * d[2])) % 1f * (h + long) - long
            paint.strokeWidth = s * (0.002f + 0.004f * d[3])
            paint.color = (mix(prop.color, Color.WHITE, 0.65f) and 0xFFFFFF) or ((40 + 110 * d[3]).toInt() shl 24)
            c.drawLine(d[0] * w, y, d[0] * w - long * 0.06f, y + long, paint)
        }
    }

    private fun lay(text: String, size: Float, color: Int, wide: Int, align: Layout.Alignment, bold: Boolean = false, light: Boolean = false): StaticLayout {
        // uno per scritta: StaticLayout lo tiene, e disegna col colore che ha in quel momento
        val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
        ink.textSize = size
        ink.color = color
        ink.typeface = if (light) Typeface.create("sans-serif-light", Typeface.NORMAL) else if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        return StaticLayout.Builder.obtain(text, 0, text.length, ink, wide.coerceAtLeast(1)).setAlignment(align).setIncludePad(false).build()
    }

    /** Scrive [text] centrato in (x, y). */
    private fun write(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, wide: Float, bold: Boolean = false, light: Boolean = false) {
        val l = lay(text, size, color, wide.toInt(), Layout.Alignment.ALIGN_CENTER, bold, light)
        c.save()
        c.translate(x - wide.toInt() / 2f, y - l.height / 2f)
        l.draw(c)
        c.restore()
    }
}

/** Il telefono di scena salvato sotto [key], e la sua foto. */
private object Props {
    const val FREE = "libero"

    fun base(key: String): Prop = ShortFilm.ALL.firstNotNullOfOrNull { s ->
        s.frames.indices.firstOrNull { s.propKey(it) == key }?.let { s.frames[it].prop }
    } ?: Prop(Prop.Kind.CLOCK, "3:07", rain = true)

    fun load(c: Context, key: String) = Prop.parse(Store.get(c).prefs.getString("telefono-$key", null), base(key))
    fun save(c: Context, key: String, p: Prop) = Store.get(c).prefs.edit().putString("telefono-$key", p.toJson().toString()).apply()

    /** Apre la foto in un altro filo; [done] riceve null se non c'è più. */
    fun photo(a: Activity, p: Prop, done: (Bitmap?) -> Unit) {
        if (p.photo.isBlank() || Build.VERSION.SDK_INT < 28) return done(null)
        thread {
            val b = runCatching {
                val uri = Uri.parse(p.photo)
                require(uri.scheme == "content" && uri.authority?.startsWith(a.packageName) != true)
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.contentResolver, uri)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val k = 2400f / maxOf(info.size.width, info.size.height)
                    if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
                }
            }.getOrNull()
            a.runOnUiThread { if (!a.isDestroyed) done(b) }
        }
    }
}

/** «Telefono di scena»: cosa deve comparire, di che colore e dopo quanto. «Avvia» apre [PropStageActivity]. */
class PropActivity : CiakActivity() {
    companion object {
        private const val KEY = "telefono"
        private const val PICK = 41

        /** [key]: l'inquadratura di un corto ([ShortFilm.propKey]), o null per quello libero. */
        fun open(activity: Activity, key: String? = null) =
            activity.startActivity(Intent(activity, PropActivity::class.java).putExtra(KEY, key))
    }

    private lateinit var ui: Ui
    private lateinit var key: String
    private lateinit var prop: Prop
    private lateinit var view: PropView
    private lateinit var panel: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        key = intent.getStringExtra(KEY) ?: Props.FREE
        prop = Props.load(this, key)
        val frame = ShortFilm.ALL.firstNotNullOfOrNull { s -> s.frames.indices.firstOrNull { s.propKey(it) == key }?.let { "${it + 1}. ${s.frames[it].title}" } }
        val body = ui.page("Telefono di scena", frame ?: "Si accende da solo davanti alla camera").body

        val card = ui.card(body)
        view = PropView(this, prop).apply {
            background = ui.rounded(Color.BLACK, 12)
            clipToOutline = true
            contentDescription = "Anteprima dello schermo"
        }
        card.addView(view)
        shape()
        card.addView(ui.button("Avvia") { go() }, ui.lp(top = 14))
        card.addView(ui.text("Lo schermo diventa nero e poi si accende da solo. Due tocchi veloci: ricomincia dal nero. Indietro: esci.", 13f,
            ui.color(R.color.muted)), ui.lp(top = 8))

        panel = ui.column().also { body.addView(it, ui.lp()) }
        render()

        val tips = ui.card(body, "Prima di girare")
        listOf("Attiva «Non disturbare»: nessuna notifica vera entrerà in scena.",
            "Spegni la protezione occhi del telefono, che ingiallisce il colore.",
            "Se nel video compaiono bande, alza la luminosità; se le scritte si bruciano, abbassala.").forEachIndexed { i, x -> ui.step(tips, i + 1, x) }
        Props.photo(this, prop) { view.photo = it }
    }

    private fun go() {
        if (prop.kind == Prop.Kind.PHOTO && view.photo == null) return Toast.makeText(this, "Prima scegli la foto.", Toast.LENGTH_SHORT).show()
        PropStageActivity.open(this, key)
    }

    private fun set(p: Prop, redraw: Boolean = false) {
        prop = p
        Props.save(this, key, p)
        view.prop = p
        if (redraw) render()
    }

    /** L'anteprima ha la forma del telefono, coricato o in piedi. */
    private fun shape() {
        val w = minOf(resources.displayMetrics.widthPixels - ui.dp(72), ui.dp(420))
        val (x, y) = if (prop.wide) w to w * 9 / 19 else ui.dp(150) to ui.dp(316)
        view.layoutParams = LinearLayout.LayoutParams(x, y).apply { gravity = Gravity.CENTER_HORIZONTAL }
    }

    private fun render() {
        panel.removeAllViews()
        val what = ui.card(panel, "Cosa compare")
        ui.tiles(what, Prop.Kind.entries.map { it.label }, prop.kind.label, 2) { o ->
            set(prop.copy(kind = Prop.Kind.entries.first { it.label == o }), redraw = true)
        }
        if (prop.kind != Prop.Kind.LIGHT) write(what, "Ora", prop.time, "3:07") { set(prop.copy(time = it)) }
        if (prop.kind == Prop.Kind.MESSAGE) {
            write(what, "Da chi (vuoto: solo la scritta, grande)", prop.sender, "Io") { set(prop.copy(sender = it)) }
            write(what, "Messaggio", prop.text, "Non accendere la luce.") { set(prop.copy(text = it)) }
        }
        if (prop.kind == Prop.Kind.PHOTO) what.addView(ui.soft(if (prop.photo.isBlank()) "Scegli la foto" else "Cambia foto") { pick() }, ui.lp(top = 12))

        if (prop.kind != Prop.Kind.PHOTO) {
            val color = ui.card(panel, "Colore")
            for (line in Prop.COLORS.chunked(4)) {
                val row = ui.row()
                for ((name, value) in line) {
                    val box = ui.column().apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        isClickable = true
                        isFocusable = true
                        contentDescription = if (value == prop.color) "$name, scelto" else name
                        setOnClickListener { set(prop.copy(color = value), redraw = true) }
                    }
                    box.addView(View(this).apply {
                        background = ui.rounded(value, 20).apply {
                            setStroke(ui.dp(if (value == prop.color) 3 else 1), ui.color(if (value == prop.color) R.color.accent_text else R.color.line))
                        }
                    }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)))
                    box.addView(ui.text(name, 11.5f, ui.color(if (value == prop.color) R.color.ink else R.color.muted)).apply { gravity = Gravity.CENTER },
                        ui.lp(top = 4, bottom = 10))
                    row.addView(box, LinearLayout.LayoutParams(0, ui.wrap, 1f))
                }
                color.addView(row, ui.lp())
            }
            if (prop.kind != Prop.Kind.LIGHT) {
                ui.label(color, "Sfondo")
                ui.tiles(color, listOf("Pioggia", "Liscio"), if (prop.rain) "Pioggia" else "Liscio", 2) { set(prop.copy(rain = it == "Pioggia"), redraw = true) }
            }
        }

        val timing = ui.card(panel, "Quando")
        ui.label(timing, "Nero prima di accendersi")
        fun delay(n: Int) = if (n == 0) "Subito" else "$n s"
        ui.tiles(timing, Prop.DELAYS.map(::delay), delay(prop.delay), 3) { o -> set(prop.copy(delay = Prop.DELAYS.first { delay(it) == o }), redraw = true) }
        fun off(n: Int) = if (n == 0) "Mai" else "$n s"
        ui.label(timing, "Si spegne da solo dopo")
        ui.tiles(timing, Prop.OFFS.map(::off), off(prop.off), Prop.OFFS.size) { o -> set(prop.copy(off = Prop.OFFS.first { off(it) == o }), redraw = true) }
        ui.label(timing, "Quando si accende")
        ui.tiles(timing, listOf("Vibra", "In silenzio"), if (prop.buzz) "Vibra" else "In silenzio", 2) { set(prop.copy(buzz = it == "Vibra"), redraw = true) }

        val screen = ui.card(panel, "Schermo")
        ui.label(screen, "Telefono")
        ui.tiles(screen, listOf("Coricato", "In piedi"), if (prop.wide) "Coricato" else "In piedi", 2) {
            set(prop.copy(wide = it == "Coricato"), redraw = true)
            shape()
        }
        val number = ui.text("Luminosità: ${prop.light}%", 12.5f, ui.color(R.color.muted))
        screen.addView(number, ui.lp(top = 14))
        screen.addView(SeekBar(this).apply {
            max = 99
            progress = prop.light - 1
            contentDescription = "Luminosità"
            thumbTintList = ColorStateList.valueOf(ui.color(R.color.primary))
            progressTintList = ColorStateList.valueOf(ui.color(R.color.primary))
            progressBackgroundTintList = ColorStateList.valueOf(ui.color(R.color.muted))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, p: Int, user: Boolean) {
                    if (!user) return
                    number.text = "Luminosità: ${p + 1}%"
                    set(prop.copy(light = p + 1))
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }, ui.lp(height = ui.dp(32), top = 4))
        screen.addView(ui.text("Vale solo in scena: uscendo torna quella di prima.", 12.5f, ui.color(R.color.muted)), ui.lp(top = 4))
    }

    private fun write(parent: LinearLayout, label: String, value: String, hint: String, change: (String) -> Unit) {
        ui.field(parent, label, value, hint = hint).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = change(s.toString())
        })
    }

    private fun pick() {
        if (Build.VERSION.SDK_INT < 28) return Toast.makeText(this, "La foto in scena vuole Android 9 o più recente.", Toast.LENGTH_LONG).show()
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK)
        }.onFailure { Toast.makeText(this, "Non riesco ad aprire la Galleria.", Toast.LENGTH_LONG).show() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(request, result, data)
        val uri = data?.data ?: return
        if (request != PICK || result != RESULT_OK) return
        // così la foto si apre anche domani
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val next = prop.copy(photo = uri.toString())
        Props.photo(this, next) {
            if (it == null) Toast.makeText(this, "Non riesco ad aprire questa foto: prova con un'altra.", Toast.LENGTH_LONG).show()
            else {
                view.photo = it
                set(next, redraw = true)
            }
        }
    }
}

/** In scena: solo lo schermo finto, senza barre né pulsanti. */
class PropStageActivity : CiakActivity() {
    companion object {
        private const val KEY = "telefono"
        fun open(activity: Activity, key: String) =
            activity.startActivity(Intent(activity, PropStageActivity::class.java).putExtra(KEY, key))
    }

    private lateinit var prop: Prop
    private lateinit var view: PropView
    private var ready = false
    private val buzz = Runnable {
        @Suppress("DEPRECATION")
        runCatching {
            // come una sveglia, così vibra anche con «Non disturbare»
            getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 450, 250, 450), -1),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prop = Props.load(this, intent.getStringExtra(KEY) ?: Props.FREE)
        requestedOrientation = if (prop.wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        Ui(this).edgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            screenBrightness = prop.light / 100f
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        view = PropView(this, prop)
        // un tocco solo non fa niente: nella ripresa il pollice può sfiorare lo schermo
        val taps = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onDoubleTap(e: MotionEvent): Boolean {
                begin()
                return true
            }
        })
        @Suppress("ClickableViewAccessibility")
        view.setOnTouchListener { _, e -> taps.onTouchEvent(e) }
        view.start = NEVER
        setContentView(view)
        if (prop.kind != Prop.Kind.PHOTO) ready = true
        else Props.photo(this, prop) {
            view.photo = it
            ready = true
            if (hasWindowFocus()) begin()
        }
    }

    /** Da capo: nero, poi si accende. */
    private fun begin() {
        if (!ready) return
        quiet()
        view.start = SystemClock.uptimeMillis()
        if (prop.buzz) view.postDelayed(buzz, prop.delay * 1000L)
    }

    private fun quiet() {
        view.removeCallbacks(buzz)
        runCatching { getSystemService(Vibrator::class.java).cancel() }
    }

    override fun onStop() {
        super.onStop()
        quiet()
        view.start = NEVER
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.insetsController?.run {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.systemBars())
        } else window.decorView.let {
            it.systemUiVisibility = it.systemUiVisibility or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
        if (view.start == NEVER) begin()
    }
}

/** Non ancora partito: resta nero. */
private const val NEVER = Long.MAX_VALUE
