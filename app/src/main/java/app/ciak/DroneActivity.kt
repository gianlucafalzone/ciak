package app.ciak

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.max

/**
 * La guida al drone ([Flights]): l'elenco dei voli, ognuno col disegno delle levette, e, toccandone uno, la sua pagina coi
 * comandi che si muovono, a parole e passo per passo.
 */
class DroneActivity : CiakActivity() {

    companion object {
        private const val ID = "volo"
        fun open(activity: Activity, id: String? = null) = activity.startActivity(Intent(activity, DroneActivity::class.java).putExtra(ID, id))

        /** Il disegno grande dei comandi, su fondo scuro, e sotto le stesse cose a parole. */
        fun controls(activity: Activity, ui: Ui, parent: LinearLayout, flight: Flight) {
            if (flight.legs.isEmpty()) return
            val stage = ui.column().apply {
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ui.color(R.color.stage_start), ui.color(R.color.stage_end)))
                    .apply { cornerRadius = ui.dpf(18f) }
                setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
            }
            stage.addView(RemoteView(activity, flight.legs, full = true), ui.lp())
            parent.addView(stage, ui.lp(bottom = 12))
            for ((i, leg) in flight.legs.withIndex()) {
                if (flight.legs.size > 1) parent.addView(ui.medium(ui.text("${i + 1}. ${leg.label}", 14.5f)), ui.lp(top = 2, bottom = 2))
                val words = leg.sticks.words()
                if (words.isEmpty()) parent.addView(ui.text("Le levette al centro: il drone resta fermo.", 14.5f), ui.lp(bottom = 8))
                for ((what, how) in words) {
                    parent.addView(ui.text(what, 12.5f, ui.color(R.color.accent_text), bold = true), ui.lp())
                    parent.addView(ui.text(how, 14.5f), ui.lp(bottom = 8))
                }
            }
        }

        /** Il riquadro che porta alla guida, in cima ai movimenti. */
        fun entry(activity: Activity, ui: Ui, body: LinearLayout) {
            ui.menuRow(ui.card(body), "Guida al drone", "${Flights.DRONE}: ogni volo coi comandi, levetta per levetta", R.drawable.ic_sparkles) { open(activity) }
        }
    }

    private lateinit var ui: Ui

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        val flight = Flights.byId(intent.getStringExtra(ID))
        if (flight == null) list() else detail(flight)
    }

    private fun list() {
        val body = ui.page("Guida al drone", "${Flights.DRONE}: i comandi di ogni volo").body
        val base = ui.card(body, "I comandi")
        val stage = ui.column().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ui.color(R.color.stage_start), ui.color(R.color.stage_end)))
                .apply { cornerRadius = ui.dpf(18f) }
            setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
        }
        stage.addView(RemoteView(this, TOUR, full = true), ui.lp())
        base.addView(stage, ui.lp(bottom = 10))
        for ((what, how) in listOf(
            "Levetta sinistra" to "su e giù: sale e scende. Di lato: gira su sé stesso.",
            "Levetta destra" to "avanti e indietro. Di lato: si sposta senza girare.",
            "Rotella sinistra" to "alza e abbassa la camera.",
            "Rotella destra" to "lo zoom; tenendo premuto C1 inclina l'immagine (sul radiocomando DJI RC 2).")) {
            base.addView(ui.text(what, 12.5f, ui.color(R.color.accent_text), bold = true), ui.lp())
            base.addView(ui.text(how, 14.5f), ui.lp(bottom = 8))
        }
        base.addView(ui.text("È la «Modalità 2», quella di fabbrica: se in DJI Fly l'hai cambiata, le levette sono scambiate.", 12.5f, ui.color(R.color.muted)), ui.lp(bottom = 4))

        val before = ui.card(body, "Prima di ogni volo")
        Flights.BEFORE.forEachIndexed { i, s -> ui.step(before, i + 1, s) }

        for (group in Flight.Group.entries) {
            val card = ui.card(body, group.title)
            card.addView(ui.text(group.subtitle, 13f, ui.color(R.color.muted)), ui.lp(bottom = 4).apply { topMargin = -ui.dp(6) })
            Flights.ALL.filter { it.group == group }.forEachIndexed { i, f -> row(card, f, i > 0) }
        }

        val rules = ui.card(body, "Le regole")
        for (s in listOf(MoveNotes.DRONE_RULES, Flights.RULES)) rules.addView(ui.text(s, 13.5f, ui.color(R.color.muted)), ui.lp(bottom = 8))
    }

    private fun row(parent: LinearLayout, f: Flight, divider: Boolean) {
        if (divider) parent.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1).apply { leftMargin = ui.dp(124) })
        val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(10), ui.dp(2), ui.dp(10)) }
        val move = f.moves.firstOrNull()?.let { Moves.byId(it) }
        // le levette dove servono; se vola da solo, com'è la ripresa
        val picture = if (f.legs.isEmpty() && move != null) MoveView.thumb(this, move, 12) else RemoteView(this, f.legs, full = false)
        row.addView(picture, LinearLayout.LayoutParams(ui.dp(112), ui.dp(63)).apply { rightMargin = ui.dp(12) })
        val texts = ui.column()
        texts.addView(ui.medium(ui.text(f.name, 15.5f)))
        texts.addView(ui.text(f.effect, 12.5f, ui.color(R.color.muted)), ui.lp(top = 2))
        row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron)
            imageTintList = ColorStateList.valueOf(ui.color(R.color.muted))
        }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
        ui.touchable(row, 12)
        row.setOnClickListener { open(this, f.id) }
        parent.addView(row, ui.lp())
    }

    private fun detail(f: Flight) {
        val body = ui.page(f.name, f.effect).body
        if (f.legs.isNotEmpty()) controls(this, ui, ui.card(body, "I comandi"), f)
        val how = ui.card(body, "Come si fa")
        f.steps.forEachIndexed { i, s -> ui.step(how, i + 1, s) }
        val tip = ui.card(body, "Il consiglio")
        tip.addView(ui.text(f.tip, 14.5f), ui.lp(bottom = 4))
        val moves = f.moves.mapNotNull { Moves.byId(it) }
        if (moves.isNotEmpty()) {
            val see = ui.card(body, "Guarda come viene")
            for (m in moves) {
                val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(8)) }
                row.addView(MoveView.thumb(this, m, 12), LinearLayout.LayoutParams(ui.dp(112), ui.dp(63)).apply { rightMargin = ui.dp(12) })
                val texts = ui.column()
                texts.addView(ui.medium(ui.text(m.name, 15f)))
                texts.addView(ui.text(m.italian, 12.5f, ui.color(R.color.muted)))
                row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
                ui.touchable(row, 12)
                row.setOnClickListener { MoveActivity.open(this, m.id) }
                see.addView(row, ui.lp())
            }
        }
    }
}

/** Il giro di tutti i comandi, uno alla volta, per la legenda. */
private val TOUR = listOf(Leg("Sale", Sticks(up = 0.7)), Leg("Scende", Sticks(up = -0.7)), Leg("Gira a destra", Sticks(turn = 0.7)), Leg("Va avanti", Sticks(ahead = 0.7)),
    Leg("Va indietro", Sticks(ahead = -0.7)), Leg("Va a destra", Sticks(side = 0.7)), Leg("La camera si abbassa", Sticks(tilt = -0.7)), Leg("Lo zoom stringe", Sticks(zoom = 0.7)))

/**
 * Il radiocomando visto da sopra: le due levette, le due rotelle e in mezzo il drone, che fa quello che gli si dice. I [legs]
 * si ripetono uno dopo l'altro. [full] false: solo le levette, ferme dove vanno tenute, per gli elenchi.
 */
class RemoteView(context: Context, private val legs: List<Leg>, private val full: Boolean) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val seen = Rect()
    private val start = SystemClock.uptimeMillis()
    /** Fermo a questo punto (millesimi), per le prove; null se corre. */
    var held: Long? = null

    init {
        contentDescription = legs.joinToString(". ") { leg -> leg.label + leg.sticks.words().joinToString("") { ". ${it.first}: ${it.second}" } }
            .ifEmpty { "Lo fa il drone da solo" }
    }

    private fun dp(v: Float) = v * density

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        setMeasuredDimension(w, if (full) (w * 0.31f + dp(74f)).toInt() else getDefaultSize((w * 0.56f).toInt(), heightSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val now = held ?: (SystemClock.uptimeMillis() - start)
        val i = if (legs.isEmpty()) 0 else if (full) (now / LEG % legs.size).toInt() else legs.indices.maxBy { k -> legs[k].sticks.let { abs(it.up) + abs(it.turn) + abs(it.ahead) + abs(it.side) } }
        val sticks = legs.getOrNull(i)?.sticks ?: Sticks()
        // le levette partono dal centro, restano, e tornano; negli elenchi stanno ferme dove vanno tenute
        val t = now % LEG / LEG.toFloat()
        val push = if (full) smooth(t / 0.2f) * smooth((1 - t) / 0.12f) else 1f
        if (!full) {
            paint.color = 0xFF111A27.toInt()
            canvas.drawRoundRect(0f, 0f, w, height.toFloat(), dp(12f), dp(12f), paint)
            val s = height * 0.66f
            val top = (height - s) / 2
            if (legs.isEmpty()) {
                drone(canvas, w / 2, height / 2f, s * 0.5f, Sticks(), 0f)
                return
            }
            // la rotella solo se si usa
            for ((x, v) in listOf(w * 0.27f to legs.sumOf { it.sticks.tilt }, w * 0.73f to legs.sumOf { it.sticks.zoom + it.sticks.roll })) if (v != 0.0) {
                paint.color = ORANGE
                canvas.drawRoundRect(x - s * 0.3f, top * 0.3f, x + s * 0.3f, top * 0.75f, top, top, paint)
            }
            pad(canvas, w * 0.27f - s / 2, top, s, sticks.turn, sticks.up, push)
            pad(canvas, w * 0.73f - s / 2, top, s, sticks.side, sticks.ahead, push)
            return
        }
        val s = w * 0.31f
        val top = dp(42f)
        val left = dp(4f)
        val right = w - dp(4f) - s
        wheel(canvas, left + s / 2, dp(20f), s * 0.62f, sticks.tilt, "camera", now, push)
        wheel(canvas, right + s / 2, dp(20f), s * 0.62f, if (sticks.roll != 0.0) sticks.roll else sticks.zoom, if (sticks.roll != 0.0) "C1 + rotella" else "zoom", now, push)
        pad(canvas, left, top, s, sticks.turn, sticks.up, push)
        pad(canvas, right, top, s, sticks.side, sticks.ahead, push)
        labels(canvas, left, top, s, listOf("sale", "scende", "gira", "gira"), sticks.up, sticks.turn)
        labels(canvas, right, top, s, listOf("avanti", "indietro", "a lato", "a lato"), sticks.ahead, sticks.side)
        drone(canvas, w / 2, top + s / 2, s * 0.24f, sticks, smooth((t - 0.1f) / 0.75f))
        text.color = 0xFFFFFFFF.toInt()
        text.textSize = dp(13.5f)
        text.isFakeBoldText = true
        val label = legs.getOrNull(i)?.label ?: ""
        canvas.drawText(if (legs.size > 1) "${i + 1}/${legs.size} · $label" else label, w / 2, top + s + dp(22f), text)
        if (held == null && getGlobalVisibleRect(seen)) postInvalidateOnAnimation()
    }

    private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    /** Una levetta nel suo quadrato: la croce delle direzioni, quella che si usa in arancione, e il pomello. */
    private fun pad(canvas: Canvas, x: Float, y: Float, s: Float, h: Double, v: Double, push: Float) {
        paint.color = 0xFF1C2838.toInt()
        canvas.drawRoundRect(x, y, x + s, y + s, s * 0.22f, s * 0.22f, paint)
        val cx = x + s / 2
        val cy = y + s / 2
        val reach = s * 0.3f
        stroke.strokeWidth = max(1f, s * 0.018f)
        stroke.color = 0x40FFFFFF
        canvas.drawLine(cx - reach, cy, cx + reach, cy, stroke)
        canvas.drawLine(cx, cy - reach, cx, cy + reach, stroke)
        // le spinte piccole si vedono un po' più grandi di come sono
        fun shift(a: Double) = (Math.signum(a) * Math.pow(abs(a), 0.6) * reach * 1.15 * push).toFloat()
        val kx = cx + shift(h)
        val ky = cy - shift(v)
        val on = h != 0.0 || v != 0.0
        if (on) {
            stroke.color = ORANGE
            stroke.strokeWidth = s * 0.07f
            canvas.drawLine(cx, cy, kx, ky, stroke)
        }
        paint.color = 0xFF0B111A.toInt()
        canvas.drawCircle(kx, ky, s * 0.15f, paint)
        paint.color = if (on) ORANGE else 0xFF66758A.toInt()
        canvas.drawCircle(kx, ky, s * 0.125f, paint)
    }

    /** Cosa fa ogni direzione, scritto attorno alla levetta; in bianco quelle che si usano. */
    private fun labels(canvas: Canvas, x: Float, y: Float, s: Float, names: List<String>, v: Double, h: Double) {
        text.textSize = (s * 0.092f).coerceAtMost(dp(12f))
        text.isFakeBoldText = false
        fun put(name: String, px: Float, py: Float, on: Boolean) {
            text.color = if (on) 0xFFFFFFFF.toInt() else 0x80FFFFFF.toInt()
            canvas.drawText(name, px, py, text)
        }
        put(names[0], x + s / 2, y + s * 0.12f, v > 0)
        put(names[1], x + s / 2, y + s * 0.945f, v < 0)
        canvas.save()
        canvas.rotate(-90f, x + s * 0.11f, y + s / 2)
        put(names[2], x + s * 0.11f, y + s / 2, h < 0)
        canvas.restore()
        canvas.save()
        canvas.rotate(90f, x + s * 0.89f, y + s / 2)
        put(names[3], x + s * 0.89f, y + s / 2, h > 0)
        canvas.restore()
    }

    /** Una rotella: le tacche scorrono quando si gira. */
    private fun wheel(canvas: Canvas, cx: Float, cy: Float, w: Float, v: Double, name: String, now: Long, push: Float) {
        val h = dp(12f)
        paint.color = if (v != 0.0) ORANGE else 0xFF1C2838.toInt()
        canvas.drawRoundRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, h / 2, h / 2, paint)
        stroke.color = if (v != 0.0) 0x90000000.toInt() else 0x40FFFFFF
        stroke.strokeWidth = dp(1.2f)
        val gap = w / 9
        val slide = if (v == 0.0) 0f else (((now / 1000f * v.toFloat() * push * gap * 3) % gap) + gap) % gap
        for (k in 0..8) {
            val x = cx - w / 2 + h / 2 + slide + k * gap
            if (x < cx + w / 2 - h / 2) canvas.drawLine(x, cy - h * 0.28f, x, cy + h * 0.28f, stroke)
        }
        text.textSize = dp(10.5f)
        text.isFakeBoldText = false
        text.color = if (v != 0.0) 0xFFFFFFFF.toInt() else 0x80FFFFFF.toInt()
        canvas.drawText(if (v == 0.0 || name != "camera") name else if (v > 0) "camera su" else "camera giù", cx, cy + dp(17f), text)
    }

    /** Il drone visto da sopra: si sposta, gira, e diventa più grande se sale; il cono è dove guarda la camera. */
    private fun drone(canvas: Canvas, cx: Float, cy: Float, r: Float, s: Sticks, t: Float) {
        canvas.save()
        val go = r * 1.0f * (t - if (t > 0) 0.5f else 0f)
        canvas.translate(cx + (s.side * go * 1.6).toFloat(), cy - (s.ahead * go * 1.6).toFloat())
        canvas.rotate((s.turn * 150 * t).toFloat())
        val size = (1 + s.up * 0.55 * t).toFloat()
        canvas.scale(size, size)
        paint.color = 0x503DA9FF
        path.reset()
        // con la camera più in giù il cono si accorcia; stringendo lo zoom si restringe
        val long = r * (1.5 + s.tilt * t * 1.2).toFloat()
        val wide = r * (0.75 - s.zoom * t * 0.9).toFloat()
        path.moveTo(0f, -r * 0.3f)
        path.lineTo(-wide, -r * 0.3f - long)
        path.lineTo(wide, -r * 0.3f - long)
        path.close()
        canvas.save()
        canvas.rotate((s.roll * 60 * t).toFloat(), 0f, -r * 0.3f)
        canvas.drawPath(path, paint)
        canvas.restore()
        stroke.color = 0xFFDCE5F0.toInt()
        stroke.strokeWidth = r * 0.13f
        for (k in listOf(-1f, 1f)) canvas.drawLine(-r * 0.62f, -r * 0.55f * k, r * 0.62f, r * 0.55f * k, stroke)
        paint.color = 0xFFDCE5F0.toInt()
        canvas.drawRoundRect(-r * 0.22f, -r * 0.42f, r * 0.22f, r * 0.42f, r * 0.14f, r * 0.14f, paint)
        paint.color = 0x55DCE5F0
        for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) canvas.drawCircle(x * r * 0.62f, y * r * 0.55f, r * 0.33f, paint)
        paint.color = ORANGE
        canvas.drawCircle(0f, -r * 0.36f, r * 0.1f, paint)
        canvas.restore()
    }

    private companion object {
        const val LEG = 2600L
        const val ORANGE = 0xFFFF7A59.toInt()
    }
}
