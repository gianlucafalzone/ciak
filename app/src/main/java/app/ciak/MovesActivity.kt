package app.ciak

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Le preferenze della sezione: col gimbal o a mano, e i movimenti «da provare». */
object MovePrefs {
    private const val MODE = "movimentiModo"
    private const val WANT = "movimentiDaProvare"

    fun gimbal(store: Store) = store.prefs.getString(MODE, "gimbal") != "mano"
    fun setGimbal(store: Store, on: Boolean) = store.prefs.edit().putString(MODE, if (on) "gimbal" else "mano").apply()
    fun wanted(store: Store): List<String> = store.prefs.getString(WANT, "").orEmpty().split(',').filter { Moves.byId(it) != null }
    fun want(store: Store, id: String, on: Boolean) {
        val now = wanted(store).filter { it != id } + listOfNotNull(id.takeIf { on })
        store.prefs.edit().putString(WANT, now.joinToString(",")).apply()
    }

    const val WITH = "Col gimbal"
    const val WITHOUT = "A mano"
}

/** I movimenti di ripresa, divisi in parti; in cima quelli segnati «da provare». */
class MovesActivity : CiakActivity() {

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var page: Ui.Page

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        page = ui.page("Movimenti", "Come si fanno, col gimbal e a mano")
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val body = page.body
        body.removeAllViews()
        val gimbal = MovePrefs.gimbal(store)
        ui.choices(body, listOf(MovePrefs.WITH, MovePrefs.WITHOUT), if (gimbal) MovePrefs.WITH else MovePrefs.WITHOUT, optional = false) {
            MovePrefs.setGimbal(store, it == MovePrefs.WITH)
            render()
        }
        val wanted = MovePrefs.wanted(store).mapNotNull { Moves.byId(it) }
        if (wanted.isNotEmpty()) {
            val card = ui.card(body, "Da provare")
            wanted.forEachIndexed { i, m -> row(card, m, gimbal, i > 0) }
        }
        for (part in Part.entries) {
            val card = ui.card(body, part.title)
            card.addView(ui.text(part.subtitle, 13f, ui.color(R.color.muted)), ui.lp(bottom = 4).apply { topMargin = -ui.dp(6) })
            Moves.ALL.filter { it.part == part }.forEachIndexed { i, m -> row(card, m, gimbal, i > 0) }
        }
    }

    private fun row(parent: LinearLayout, m: Move, gimbal: Boolean, divider: Boolean) {
        if (divider) parent.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1).apply { leftMargin = ui.dp(124) })
        val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(10), ui.dp(2), ui.dp(10)) }
        row.addView(MoveView.thumb(this, m, 12), LinearLayout.LayoutParams(ui.dp(112), ui.dp(63)).apply { rightMargin = ui.dp(12) })
        val texts = ui.column()
        texts.addView(ui.medium(ui.text(m.name, 15.5f)))
        texts.addView(ui.text(m.italian, 12.5f, ui.color(R.color.muted)))
        val way = m.way(gimbal)
        texts.addView(ui.text("${if (gimbal) MovePrefs.WITH else MovePrefs.WITHOUT}: ${way.level.label}", 12.5f, levelColor(ui, way.level), bold = true),
            ui.lp(top = 3))
        row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron)
            imageTintList = ColorStateList.valueOf(ui.color(R.color.muted))
        }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
        ui.touchable(row, 12)
        row.setOnClickListener { MoveActivity.open(this, m.id) }
        parent.addView(row, ui.lp())
    }

    companion object {
        fun levelColor(ui: Ui, level: Level) = ui.color(when (level) {
            Level.EASY -> R.color.ok
            Level.MEDIUM -> R.color.accent_text
            Level.HARD -> R.color.warn
        })
    }
}

/** Un movimento: il disegno che si muove, a cosa serve, come si fa (col gimbal o a mano), la Sony, gli errori. */
class MoveActivity : CiakActivity() {

    companion object {
        private const val ID = "movimento"
        fun open(activity: Activity, id: String) = activity.startActivity(Intent(activity, MoveActivity::class.java).putExtra(ID, id))
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var move: Move
    private lateinit var how: LinearLayout
    private lateinit var want: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        move = Moves.byId(intent.getStringExtra(ID)) ?: run {
            finish()
            return
        }
        val page = ui.page(move.name, move.italian)
        val body = page.body

        val stage = ui.column().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ui.color(R.color.stage_start), ui.color(R.color.stage_end)))
                .apply { cornerRadius = ui.dpf(22f) }
            setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
        }
        stage.addView(MoveView(this, move, full = true), ui.lp())
        stage.addView(ui.text("Tocca per fermare, trascina di lato per andare avanti e indietro.", 12f, ui.color(R.color.on_header_muted)),
            ui.lp(top = 8).apply { leftMargin = ui.dp(4) })
        body.addView(stage, ui.lp(bottom = 12))

        val what = ui.card(body, "A cosa serve")
        what.addView(ui.medium(ui.text(move.short, 15f)), ui.lp())
        what.addView(ui.text(move.why, 14.5f, ui.color(R.color.muted)), ui.lp(top = 6, bottom = 4))

        val card = ui.card(body, "Come si fa")
        ui.choices(card, listOf(MovePrefs.WITH, MovePrefs.WITHOUT), if (MovePrefs.gimbal(store)) MovePrefs.WITH else MovePrefs.WITHOUT,
            optional = false) {
            MovePrefs.setGimbal(store, it == MovePrefs.WITH)
            renderHow()
        }
        how = ui.column()
        card.addView(how, ui.lp())
        renderHow()

        bullets(ui.card(body, "Sulla Sony"), move.sony)
        bullets(ui.card(body, "Da evitare"), move.mistakes)

        want = ui.column()
        body.addView(want, ui.lp(top = 4))
        renderWant()
    }

    private fun renderHow() {
        how.removeAllViews()
        val gimbal = MovePrefs.gimbal(store)
        val way = move.way(gimbal)
        how.addView(ui.text("Difficoltà ${if (gimbal) "col gimbal" else "a mano"}: ${way.level.label}", 13f,
            MovesActivity.levelColor(ui, way.level), bold = true), ui.lp(bottom = 12))
        way.steps.forEachIndexed { i, s -> ui.step(how, i + 1, s) }
        if (gimbal) how.addView(ui.text("I nomi delle modalità cambiano un po' da un gimbal all'altro: PF segue solo la rotazione, " +
            "PTF anche l'inclinazione, Lock tiene ferma la direzione.", 12.5f, ui.color(R.color.muted)), ui.lp(bottom = 4))
    }

    private fun bullets(card: LinearLayout, items: List<String>) {
        for (item in items) card.addView(ui.text("•  $item", 14.5f), ui.lp(top = 2, bottom = 6))
    }

    private fun renderWant() {
        want.removeAllViews()
        val on = move.id in MovePrefs.wanted(store)
        val button = if (on) ui.soft("Fra quelli da provare · tocca per togliere") { toggle(false) }
            else ui.button("Aggiungi a «Da provare»") { toggle(true) }
        want.addView(button, ui.lp(bottom = 8))
    }

    private fun toggle(on: Boolean) {
        MovePrefs.want(store, move.id, on)
        renderWant()
    }
}

/**
 * Il disegno di un movimento, che si ripete: sopra la scena dall'alto (o di lato, per l'altezza) con la Sony, il soggetto
 * e il percorso; sotto quello che vede la Sony, calcolato con la prospettiva dell'obiettivo ([Sight]). [full] false:
 * solo quello che vede, piccolo, per gli elenchi.
 */
class MoveView(context: Context, private val move: Move, private val full: Boolean) : View(context) {

    companion object {
        private const val SKY_TOP = 0xFF7FB2E5.toInt()
        private const val SKY_LOW = 0xFFDCE9F2.toInt()
        private const val GROUND_FAR = 0xFFAFC4A2.toInt()
        private const val GROUND_NEAR = 0xFF5F8A50.toInt()
        private const val CAMERA = 0xFF3DA9FF.toInt()
        private const val SUBJECT = 0xFFFF7A59.toInt()
        private const val PLAN = 0xFF111A27.toInt()
        private const val GAP = 10

        /** Il disegno piccolo, con gli angoli tondi. */
        fun thumb(context: Context, move: Move, radius: Int): MoveView = MoveView(context, move, false).apply {
            background = GradientDrawable().apply {
                setColor(SKY_LOW)
                cornerRadius = radius * resources.displayMetrics.density
            }
            clipToOutline = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    private val density = resources.displayMetrics.density
    private var start = SystemClock.uptimeMillis()
    /** Fermo a questo punto del movimento (0–1), o null se corre. */
    var held: Double? = null
        set(value) {
            field = value
            invalidate()
        }
    private var downX = 0f
    private var downY = 0f
    private var scrubbing = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
    private val path = Path()
    private val seen = Rect()

    init {
        if (full) {
            contentDescription = "${move.name}: il disegno del movimento. Tocca per fermarlo o farlo ripartire"
            isClickable = true
        }
    }

    private fun dp(v: Float) = v * density
    private fun cycle() = ((SystemClock.uptimeMillis() - start) % Moves.CYCLE) / Moves.CYCLE.toDouble()
    fun progress() = held ?: Moves.progress(cycle())

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val frame = w * 9 / 16
        val h = if (full) planHeight(w) + dp(GAP.toFloat()).toInt() + frame else frame
        setMeasuredDimension(w, resolveSize(h, heightSpec))
    }

    private fun planHeight(w: Int) = (w * 0.6f).toInt()

    override fun onDraw(canvas: Canvas) {
        val s = progress()
        val w = width.toFloat()
        if (full) {
            val top = planHeight(width).toFloat()
            val area = RectF(0f, 0f, w, top)
            if (move.side) side(canvas, area, s) else plan(canvas, area, s)
            frame(canvas, RectF(0f, top + dp(GAP.toFloat()), w, height.toFloat()), s)
        } else {
            frame(canvas, RectF(0f, 0f, w, height.toFloat()), s)
        }
        // si muove solo quando si vede
        if (held == null && getGlobalVisibleRect(seen)) postInvalidateOnAnimation()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!full) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                scrubbing = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                if (!scrubbing && dx > slop && dx > abs(event.y - downY)) {
                    scrubbing = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (scrubbing) held = (event.x / width.toDouble()).coerceIn(0.0, 1.0)
            }
            MotionEvent.ACTION_UP -> if (!scrubbing) performClick()
            MotionEvent.ACTION_CANCEL -> scrubbing = false
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        val now = held
        if (now == null) {
            held = progress()
        } else {
            // riparte da dove era fermo
            start = SystemClock.uptimeMillis() - (Moves.cycleAt(now) * Moves.CYCLE).toLong()
            held = null
        }
        return true
    }

    // ---- quello che vede la Sony

    private fun frame(canvas: Canvas, r: RectF, s: Double) {
        canvas.save()
        canvas.translate(r.left, r.top)
        val w = r.width().toDouble()
        val h = r.height().toDouble()
        if (full) {
            path.reset()
            path.addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), dp(12f), dp(12f), Path.Direction.CW)
            canvas.clipPath(path)
        }
        val pose = move.pose(s)
        val mm = move.mm
        val f = Sight.focal(mm, w)
        val horizon = Sight.horizon(pose, mm, w, h).toFloat()
        val wf = w.toFloat()
        val hf = h.toFloat()
        paint.style = Paint.Style.FILL
        if (horizon > 0) {
            paint.shader = LinearGradient(0f, min(0f, horizon - 1), 0f, horizon, SKY_TOP, SKY_LOW, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, wf, min(horizon, hf), paint)
        }
        if (horizon < hf) {
            paint.shader = LinearGradient(0f, horizon, 0f, max(hf, horizon + 1), GROUND_FAR, GROUND_NEAR, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, max(horizon, 0f), wf, hf, paint)
        }
        paint.shader = null

        // il terreno a quadretti: fa vedere il movimento
        stroke.color = 0x2E1F3A16
        stroke.strokeWidth = max(1f, dp(0.8f))
        val step = 2.0
        val cx = Math.round(pose.at.x / step) * step
        val cy = Math.round(pose.at.y / step) * step
        val reach = 40.0
        var k = -reach
        while (k <= reach) {
            ground(canvas, pose, f, w, h, P3(cx + k, cy - reach), P3(cx + k, cy + reach))
            ground(canvas, pose, f, w, h, P3(cx - reach, cy + k), P3(cx + reach, cy + k))
            k += step
        }

        val things = move.things(s).mapNotNull { t -> Sight.local(pose, t.at).z.takeIf { it > Sight.NEAR }?.let { t to it } }
            .sortedByDescending { it.second }
        for ((t, depth) in things) thing(canvas, pose, t, depth, w, h)

        if (full) {
            label(canvas, "COSA VEDE LA SONY · ${mm.toInt()} mm", dp(10f), dp(10f), dark = true)
            paint.color = 0x66000000
            canvas.drawRect(0f, hf - dp(3f), wf, hf, paint)
            paint.color = CAMERA
            canvas.drawRect(0f, hf - dp(3f), (wf * s).toFloat(), hf, paint)
        }
        canvas.restore()
    }

    /** Una riga del terreno, tagliata dove passa dietro l'obiettivo. */
    private fun ground(canvas: Canvas, pose: Pose, f: Double, w: Double, h: Double, a: P3, b: P3) {
        var p = Sight.local(pose, a)
        var q = Sight.local(pose, b)
        val near = Sight.NEAR + 0.02
        if (p.z < near && q.z < near) return
        if (p.z < near) p = cut(p, q, near) else if (q.z < near) q = cut(q, p, near)
        canvas.drawLine((w / 2 + f * p.x / p.z).toFloat(), (h / 2 - f * p.y / p.z).toFloat(),
            (w / 2 + f * q.x / q.z).toFloat(), (h / 2 - f * q.y / q.z).toFloat(), stroke)
    }

    private fun cut(behind: P3, front: P3, near: Double): P3 = behind + (front - behind) * ((near - behind.z) / (front.z - behind.z))

    private fun thing(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val base = Sight.project(pose, t.at, move.mm, w, h) ?: return
        val top = Sight.project(pose, t.at + P3(0.0, 0.0, t.height), move.mm, w, h) ?: return
        val k = (Sight.focal(move.mm, w) / depth).toFloat()
        val bx = base[0].toFloat()
        val by = base[1].toFloat()
        val tx = top[0].toFloat()
        val ty = top[1].toFloat()
        val tall = by - ty
        val half = (t.width / 2).toFloat() * k
        // troppo piccolo o fuori: niente
        if (half < 0.3f && t.kind != Thing.Kind.MOUNTAIN) return
        if (max(bx, tx) + half < -w || min(bx, tx) - half > 2 * w) return
        paint.style = Paint.Style.FILL
        paint.shader = null
        when (t.kind) {
            Thing.Kind.MOUNTAIN -> {
                val right = pose.right
                fun at(side: Double, up: Double) = Sight.project(pose, t.at + right * (side * t.width) + P3(0.0, 0.0, up * t.height), move.mm, w, h)
                val points = listOf(at(-0.5, 0.0), at(-0.22, 0.55), at(0.05, 1.0), at(0.3, 0.68), at(0.5, 0.0))
                if (points.any { it == null }) return
                path.reset()
                points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p!![0].toFloat(), p[1].toFloat()) else path.lineTo(p!![0].toFloat(), p[1].toFloat()) }
                path.close()
                paint.color = if ((t.at.x * 7 + t.at.y).toInt() % 2 == 0) 0xFF8FA7C0.toInt() else 0xFF9DB2C8.toInt()
                canvas.drawPath(path, paint)
            }
            Thing.Kind.TREE -> {
                shadow(canvas, bx, by, half * 0.8f)
                paint.color = 0xFF6B4A33.toInt()
                val trunk = max(1f, half * 0.16f)
                canvas.drawRect(bx - trunk, by - tall * 0.5f, bx + trunk, by, paint)
                paint.color = 0xFF2F6B3F.toInt()
                val cy = by - tall * 0.64f
                canvas.drawOval(tx - half, cy - tall * 0.36f, tx + half, cy + tall * 0.3f, paint)
                paint.color = 0xFF3C7F4C.toInt()
                canvas.drawOval(tx - half * 0.7f, cy - tall * 0.34f, tx + half * 0.45f, cy + tall * 0.05f, paint)
            }
            Thing.Kind.COLUMN -> {
                paint.color = 0xFF5A606C.toInt()
                canvas.drawRect(bx - half, ty, bx + half, by, paint)
                paint.color = 0xFF474C57.toInt()
                canvas.drawRect(bx + half * 0.35f, ty, bx + half, by, paint)
                paint.color = 0xFF6C7381.toInt()
                canvas.drawRect(bx - half, ty, bx - half * 0.6f, by, paint)
            }
            Thing.Kind.POLE -> {
                paint.color = 0xFF3B414C.toInt()
                canvas.drawRect(bx - max(1f, half), ty, bx + max(1f, half), by, paint)
                canvas.drawRect(tx - half * 3, ty, tx + half * 3, ty + max(2f, half * 1.6f), paint)
            }
            Thing.Kind.BUSH -> {
                shadow(canvas, bx, by, half)
                paint.color = 0xFF3E7A45.toInt()
                canvas.drawOval(bx - half, by - tall, bx + half, by + tall * 0.08f, paint)
                paint.color = 0xFF4E8C52.toInt()
                canvas.drawOval(bx - half * 0.7f, by - tall * 0.95f, bx + half * 0.3f, by - tall * 0.35f, paint)
            }
            Thing.Kind.PLANT -> {
                stroke.color = 0xFF3F7A3A.toInt()
                stroke.strokeWidth = max(1f, half * 0.18f)
                for (i in -2..2) canvas.drawLine(bx + i * half * 0.25f, by, tx + i * half * 0.9f, ty + abs(i) * tall * 0.12f, stroke)
                stroke.color = 0x2E1F3A16
                stroke.strokeWidth = max(1f, dp(0.8f))
            }
            Thing.Kind.HOUSE -> {
                val wall = by - tall * 0.62f
                paint.color = 0xFFD9CBB5.toInt()
                canvas.drawRect(bx - half, wall, bx + half, by, paint)
                paint.color = 0xFFA2553F.toInt()
                path.reset()
                path.moveTo(bx - half * 1.1f, wall)
                path.lineTo(tx, ty)
                path.lineTo(bx + half * 1.1f, wall)
                path.close()
                canvas.drawPath(path, paint)
                paint.color = 0xFF6F86A0.toInt()
                canvas.drawRect(bx - half * 0.6f, by - tall * 0.45f, bx - half * 0.25f, by - tall * 0.25f, paint)
                canvas.drawRect(bx + half * 0.25f, by - tall * 0.45f, bx + half * 0.6f, by - tall * 0.25f, paint)
            }
            Thing.Kind.SUBJECT, Thing.Kind.PERSON -> person(canvas, pose, t, bx, by, tx, tall)
        }
    }

    private fun shadow(canvas: Canvas, x: Float, y: Float, rx: Float) {
        paint.color = 0x33000000
        canvas.drawOval(x - rx, y - rx * 0.18f, x + rx, y + rx * 0.18f, paint)
    }

    /** Una persona: di faccia o di spalle a seconda di dove guarda; se cammina muove le gambe. */
    private fun person(canvas: Canvas, pose: Pose, t: Thing, bx: Float, by: Float, tx: Float, tall: Float) {
        val main = t.kind == Thing.Kind.SUBJECT
        shadow(canvas, bx, by, tall * 0.16f)
        val swing = if (t.walking && held == null) sin(SystemClock.uptimeMillis() / 1000.0 * 2 * PI * 1.6).toFloat() else 0f
        val hip = by - tall * 0.47f
        val lx = (bx + tx) / 2
        // gambe
        stroke.color = 0xFF2D3A4F.toInt()
        stroke.strokeWidth = max(1.5f, tall * 0.085f)
        stroke.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(lx - tall * 0.04f, hip, bx - tall * 0.05f + swing * tall * 0.09f, by - stroke.strokeWidth / 2, stroke)
        canvas.drawLine(lx + tall * 0.04f, hip, bx + tall * 0.05f - swing * tall * 0.09f, by - stroke.strokeWidth / 2, stroke)
        // braccia
        val shirt = if (main) 0xFFE5674B.toInt() else 0xFF7D8796.toInt()
        stroke.color = shirt
        stroke.strokeWidth = max(1.2f, tall * 0.06f)
        val shoulder = by - tall * 0.8f
        canvas.drawLine(lx - tall * 0.13f, shoulder, lx - tall * 0.17f - swing * tall * 0.06f, by - tall * 0.5f, stroke)
        canvas.drawLine(lx + tall * 0.13f, shoulder, lx + tall * 0.17f + swing * tall * 0.06f, by - tall * 0.5f, stroke)
        stroke.strokeCap = Paint.Cap.BUTT
        // busto
        paint.color = shirt
        val r = tall * 0.07f
        canvas.drawRoundRect(lx - tall * 0.14f, shoulder - tall * 0.03f, lx + tall * 0.14f, hip + tall * 0.03f, r, r, paint)
        // testa: di faccia si vede il viso, di spalle i capelli
        val toCamera = pose.at - t.at
        // di profilo si vede ancora il viso
        val front = sin(t.facing) * toCamera.x + cos(t.facing) * toCamera.y > -0.35 * kotlin.math.hypot(toCamera.x, toCamera.y)
        val head = tall * 0.075f
        val hy = by - tall * 0.9f
        paint.color = 0xFF3A2A22.toInt()
        canvas.drawCircle(tx, hy, head, paint)
        if (front) {
            paint.color = 0xFFF0C8A8.toInt()
            canvas.drawOval(tx - head * 0.8f, hy - head * 0.55f, tx + head * 0.8f, hy + head, paint)
        }
        stroke.color = 0x2E1F3A16
        stroke.strokeWidth = max(1f, dp(0.8f))
    }

    // ---- la scena dall'alto

    private fun plan(canvas: Canvas, r: RectF, s: Double) {
        val samples = (0..20).map { move.pose(it / 20.0).at } + (0..20).map { move.subject(it / 20.0).at }
        var minX = samples.minOf { it.x } - 1.6
        var maxX = samples.maxOf { it.x } + 1.6
        var minY = samples.minOf { it.y } - 1.4
        var maxY = samples.maxOf { it.y } + 1.6
        // la stessa scala in tutte e due le direzioni, al centro
        val pad = dp(12f)
        val k = min((r.width() - 2 * pad) / (maxX - minX), (r.height() - 2 * pad - dp(16f)) / (maxY - minY))
        val extraX = ((r.width() - 2 * pad) / k - (maxX - minX)) / 2
        val extraY = ((r.height() - 2 * pad - dp(16f)) / k - (maxY - minY)) / 2
        minX -= extraX; maxX += extraX; minY -= extraY; maxY += extraY
        fun sx(x: Double) = (r.left + pad + (x - minX) * k).toFloat()
        fun sy(y: Double) = (r.top + pad + dp(16f) + (maxY - y) * k).toFloat()

        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = PLAN
        canvas.drawRoundRect(r, dp(12f), dp(12f), paint)
        canvas.save()
        path.reset()
        path.addRoundRect(r, dp(12f), dp(12f), Path.Direction.CW)
        canvas.clipPath(path)
        stroke.color = 0x14FFFFFF
        stroke.strokeWidth = 1f
        var gx = Math.ceil(minX)
        while (gx < maxX) { canvas.drawLine(sx(gx), r.top, sx(gx), r.bottom, stroke); gx += 1.0 }
        var gy = Math.ceil(minY)
        while (gy < maxY) { canvas.drawLine(r.left, sy(gy), r.right, sy(gy), stroke); gy += 1.0 }

        val m = k.toFloat()
        for (t in Moves.world + move.extras) {
            if (t.at.x < minX - 3 || t.at.x > maxX + 3 || t.at.y < minY - 3 || t.at.y > maxY + 3) continue
            val x = sx(t.at.x)
            val y = sy(t.at.y)
            val half = (t.width / 2).toFloat() * m
            when (t.kind) {
                Thing.Kind.TREE -> { paint.color = 0xCC2C6E49.toInt(); canvas.drawCircle(x, y, half, paint) }
                Thing.Kind.BUSH, Thing.Kind.PLANT -> { paint.color = 0xCC3E7A45.toInt(); canvas.drawCircle(x, y, max(half, dp(3f)), paint) }
                Thing.Kind.COLUMN -> { paint.color = 0xFF8A93A3.toInt(); canvas.drawRect(x - half, y - half, x + half, y + half, paint) }
                Thing.Kind.POLE -> { paint.color = 0xFF8A93A3.toInt(); canvas.drawCircle(x, y, dp(2.5f), paint) }
                Thing.Kind.HOUSE -> { paint.color = 0xFFB9A98F.toInt(); canvas.drawRect(x - half, y - half * 0.7f, x + half, y + half * 0.7f, paint) }
                else -> {}
            }
        }

        // il percorso del soggetto, se cammina, e quello della Sony
        val moves = move.subject(0.0).at != move.subject(1.0).at
        if (moves) trail(canvas, { sx(move.subject(it).at.x) }, { sy(move.subject(it).at.y) }, SUBJECT)
        trail(canvas, { sx(move.pose(it).at.x) }, { sy(move.pose(it).at.y) }, CAMERA)

        // la Sony alla partenza, chiara, e adesso col suo campo visivo
        val first = move.pose(0.0)
        planCamera(canvas, sx(first.at.x), sy(first.at.y), first.yaw, m, 0.3f)
        val subject = move.subject(s)
        val now = move.pose(s)
        planCamera(canvas, sx(now.at.x), sy(now.at.y), now.yaw, m, 1f)
        planPerson(canvas, sx(subject.at.x), sy(subject.at.y), subject.facing)
        canvas.restore()

        label(canvas, "DALL'ALTO", r.left + dp(10f), r.top + dp(8f), dark = false)
        legend(canvas, r)
    }

    /** Una linea a puntini dalla partenza all'arrivo, con la freccia. */
    private fun trail(canvas: Canvas, x: (Double) -> Float, y: (Double) -> Float, color: Int) {
        path.reset()
        for (i in 0..60) {
            val s = i / 60.0
            if (i == 0) path.moveTo(x(s), y(s)) else path.lineTo(x(s), y(s))
        }
        stroke.color = (color and 0x00FFFFFF) or 0xAA000000.toInt()
        stroke.strokeWidth = dp(2f)
        stroke.pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(4f)), 0f)
        canvas.drawPath(path, stroke)
        stroke.pathEffect = null
        val ax = x(1.0)
        val ay = y(1.0)
        val bx = x(0.96)
        val by = y(0.96)
        val angle = Math.atan2((ay - by).toDouble(), (ax - bx).toDouble())
        val size = dp(7f)
        path.reset()
        path.moveTo(ax + (cos(angle) * size).toFloat(), ay + (sin(angle) * size).toFloat())
        path.lineTo(ax + (cos(angle + 2.5) * size).toFloat(), ay + (sin(angle + 2.5) * size).toFloat())
        path.lineTo(ax + (cos(angle - 2.5) * size).toFloat(), ay + (sin(angle - 2.5) * size).toFloat())
        path.close()
        paint.color = (color and 0x00FFFFFF) or 0xCC000000.toInt()
        canvas.drawPath(path, paint)
    }

    /** La Sony vista dall'alto, girata verso [yaw], col campo visivo dell'obiettivo. */
    private fun planCamera(canvas: Canvas, x: Float, y: Float, yaw: Double, k: Float, alpha: Float) {
        val degrees = Math.toDegrees(Math.atan2(-cos(yaw), sin(yaw))).toFloat()
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(degrees)
        val half = Sight.hfov(move.mm) / 2
        val reach = min(2.6f * k, dp(90f))
        path.reset()
        path.moveTo(0f, 0f)
        path.lineTo((cos(half) * reach).toFloat(), (sin(half) * reach).toFloat())
        path.lineTo((cos(half) * reach).toFloat(), (-sin(half) * reach).toFloat())
        path.close()
        paint.color = 0x333DA9FF.withAlpha(alpha)
        canvas.drawPath(path, paint)
        paint.color = CAMERA.withAlpha(alpha)
        canvas.drawRoundRect(-dp(7f), -dp(6f), dp(4f), dp(6f), dp(2f), dp(2f), paint)
        canvas.drawRect(dp(4f), -dp(3.5f), dp(8f), dp(3.5f), paint)
        canvas.restore()
    }

    private fun Int.withAlpha(k: Float): Int = (this and 0x00FFFFFF) or (((this ushr 24) * k).toInt() shl 24)

    private fun planPerson(canvas: Canvas, x: Float, y: Float, facing: Double) {
        paint.color = SUBJECT
        val r = dp(7f)
        canvas.drawCircle(x, y, r, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(x + (sin(facing) * r * 0.55).toFloat(), y - (cos(facing) * r * 0.55).toFloat(), dp(2.2f), paint)
    }

    private fun legend(canvas: Canvas, r: RectF) {
        text.textSize = dp(10.5f)
        var x = r.left + dp(12f)
        val y = r.bottom - dp(10f)
        for ((color, name) in listOf(CAMERA to "la Sony", SUBJECT to "il soggetto")) {
            paint.color = color
            canvas.drawCircle(x + dp(4f), y - dp(3.5f), dp(4f), paint)
            text.color = 0xFFBCC7D6.toInt()
            canvas.drawText(name, x + dp(12f), y, text)
            x += dp(12f) + text.measureText(name) + dp(14f)
        }
    }

    private fun label(canvas: Canvas, value: String, x: Float, y: Float, dark: Boolean) {
        text.textSize = dp(10.5f)
        text.letterSpacing = 0.06f
        val w = text.measureText(value)
        if (dark) {
            paint.color = 0x8C000000.toInt()
            canvas.drawRoundRect(x - dp(6f), y - dp(2f), x + w + dp(6f), y + dp(15f), dp(8f), dp(8f), paint)
        }
        text.color = if (dark) 0xFFFFFFFF.toInt() else 0xFFBCC7D6.toInt()
        canvas.drawText(value, x, y + dp(10.5f), text)
        text.letterSpacing = 0f
    }

    // ---- la scena di lato, per i movimenti in altezza

    private fun side(canvas: Canvas, r: RectF, s: Double) {
        val poses = (0..20).map { move.pose(it / 20.0) }
        var minY = poses.minOf { it.at.y } - 1.0
        var maxY = 1.6
        var minZ = -0.3
        var maxZ = max(poses.maxOf { it.at.z }, 1.9) + 0.6
        val pad = dp(12f)
        val head = dp(16f)
        val k = min((r.width() - 2 * pad) / (maxY - minY), (r.height() - 2 * pad - head) / (maxZ - minZ))
        val extraY = ((r.width() - 2 * pad) / k - (maxY - minY)) / 2
        val extraZ = ((r.height() - 2 * pad - head) / k - (maxZ - minZ)) / 2
        minY -= extraY; maxY += extraY; minZ -= extraZ; maxZ += extraZ
        fun sx(y: Double) = (r.left + pad + (y - minY) * k).toFloat()
        fun sy(z: Double) = (r.bottom - pad - (z - minZ) * k).toFloat()
        val m = k.toFloat()

        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = PLAN
        canvas.drawRoundRect(r, dp(12f), dp(12f), paint)
        canvas.save()
        path.reset()
        path.addRoundRect(r, dp(12f), dp(12f), Path.Direction.CW)
        canvas.clipPath(path)
        // il terreno
        paint.color = 0xFF1C2B22.toInt()
        canvas.drawRect(r.left, sy(0.0), r.right, r.bottom, paint)
        stroke.color = 0x55AFC4A2
        stroke.strokeWidth = dp(1.5f)
        canvas.drawLine(r.left, sy(0.0), r.right, sy(0.0), stroke)
        // le cose sulla linea della ripresa
        for (t in move.extras) {
            if (abs(t.at.x) > 1.5 && t.kind != Thing.Kind.TREE) continue
            if (t.at.y < minY || t.at.y > maxY) continue
            val x = sx(t.at.y)
            val half = (t.width / 2).toFloat() * m
            val tall = t.height.toFloat() * m
            when (t.kind) {
                Thing.Kind.TREE -> {
                    paint.color = 0x66356B48
                    canvas.drawRect(x - dp(1.5f), sy(0.0) - tall * 0.5f, x + dp(1.5f), sy(0.0), paint)
                    canvas.drawOval(x - half, sy(0.0) - tall, x + half, sy(0.0) - tall * 0.35f, paint)
                }
                Thing.Kind.BUSH -> {
                    paint.color = 0xCC3E7A45.toInt()
                    canvas.drawOval(x - half, sy(0.0) - tall, x + half, sy(0.0) + dp(1f), paint)
                }
                else -> {}
            }
        }
        // il soggetto di profilo
        val subject = move.subject(s)
        val px = sx(subject.at.y)
        val body = subject.height.toFloat() * m
        stroke.color = SUBJECT
        stroke.strokeWidth = max(dp(2.5f), body * 0.08f)
        stroke.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(px, sy(0.0), px, sy(0.0) - body * 0.82f, stroke)
        stroke.strokeCap = Paint.Cap.BUTT
        paint.color = SUBJECT
        canvas.drawCircle(px, sy(0.0) - body * 0.9f, max(dp(4f), body * 0.08f), paint)

        trail(canvas, { sx(move.pose(it).at.y) }, { sy(move.pose(it).at.z) }, CAMERA)
        val first = move.pose(0.0)
        sideCamera(canvas, sx(first.at.y), sy(first.at.z), first.pitch, m, 0.3f)
        val now = move.pose(s)
        sideCamera(canvas, sx(now.at.y), sy(now.at.z), now.pitch, m, 1f)
        canvas.restore()

        label(canvas, "DI LATO", r.left + dp(10f), r.top + dp(8f), dark = false)
        legend(canvas, RectF(r.left, r.top, r.right, r.top + dp(40f)).apply { offsetTo(r.right - dp(170f), r.top) })
    }

    private fun sideCamera(canvas: Canvas, x: Float, y: Float, pitch: Double, k: Float, alpha: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(-Math.toDegrees(pitch).toFloat())
        val half = Sight.vfov(move.mm) / 2
        val reach = min(2.2f * k, dp(90f))
        path.reset()
        path.moveTo(0f, 0f)
        path.lineTo((cos(half) * reach).toFloat(), (sin(half) * reach).toFloat())
        path.lineTo((cos(half) * reach).toFloat(), (-sin(half) * reach).toFloat())
        path.close()
        paint.color = 0x333DA9FF.withAlpha(alpha)
        canvas.drawPath(path, paint)
        paint.color = CAMERA.withAlpha(alpha)
        canvas.drawRoundRect(-dp(7f), -dp(5f), dp(4f), dp(5f), dp(2f), dp(2f), paint)
        canvas.drawRect(dp(4f), -dp(3f), dp(8f), dp(3f), paint)
        canvas.restore()
    }
}

/** Il pulsante della pagina iniziale verso i movimenti, col disegno che gira. */
object MovesEntry {
    fun card(activity: Activity, ui: Ui, body: LinearLayout) {
        val card = ui.card(body)
        card.foreground = RippleDrawable(ColorStateList.valueOf(ui.color(R.color.ripple)), null, ui.rounded(0xFFFFFFFF.toInt(), 22))
        card.isClickable = true
        card.setOnClickListener { activity.startActivity(Intent(activity, MovesActivity::class.java)) }
        val row = ui.row()
        row.addView(MoveView.thumb(activity, Moves.byId("orbit")!!, 12), LinearLayout.LayoutParams(ui.dp(96), ui.dp(54)).apply { rightMargin = ui.dp(14) })
        val texts = ui.column()
        texts.addView(ui.text("Movimenti di ripresa", 17f, bold = true))
        texts.addView(ui.text("Push-in, orbit, reveal, crane… come si fanno, col gimbal e a mano", 13f, ui.color(R.color.muted)), ui.lp(top = 2))
        row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        row.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_chevron)
            imageTintList = ColorStateList.valueOf(ui.color(R.color.muted))
        }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)).apply { leftMargin = ui.dp(6) })
        card.addView(row, ui.lp(top = 2, bottom = 2))
    }
}
