package app.ciak

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign

/** I comandi del DJI RC 2: dove sono nel disegno ([x], [y] in millimetri), come si chiamano e a cosa servono (dal manuale DJI). */
enum class Rc(val x: Float, val y: Float, val title: String, val what: String) {
    LEFT(26f, 42f, "Levetta sinistra", "Pollice sinistro. In su e in giù: il drone sale e scende. Di lato: gira su sé stesso."),
    RIGHT(150f, 42f, "Levetta destra", "Pollice destro. Avanti e indietro: il drone va avanti e indietro. Di lato: si sposta senza girare."),
    TILT(24f, 17f, "Rotella della camera", "Dietro, sotto l'indice sinistro. Alza e abbassa la camera."),
    REC(46f, 17f, "Pulsante REC", "Dietro, sotto l'indice sinistro. Una volta: comincia a registrare. Un'altra: finisce."),
    PHOTO(130f, 17f, "Pulsante foto", "Dietro, sotto l'indice destro. A metà mette a fuoco, fino in fondo scatta."),
    ZOOM(152f, 17f, "Rotella dello zoom", "Dietro, sotto l'indice destro. Stringe e allarga."),
    PAUSE(67f, 38f, "Pausa / Ritorno a casa", "Una volta: il drone frena e resta fermo in aria. Tenuto premuto finché suona: torna da solo dov'era partito."),
    MODE(88f, 38f, "Interruttore C · N · S", "C: lento e morbido, per riprendere. N: normale. S: veloce, e non vede gli ostacoli."),
    POWER(109f, 38f, "Accensione", "Premi una volta, poi premi ancora e tieni premuto: si accende. Uguale per spegnerlo."),
    SCREEN(88f, 96f, "Schermo", "Quello che vede il drone. Qui si tocca per decollare, atterrare e scegliere QuickShots."),
    C1(9f, 104f, "C1, sul retro", "Sotto la mano sinistra. Tenuto premuto, la rotella destra inclina l'immagine."),
    C2(167f, 104f, "C2, sul retro", "Sotto la mano destra. Fa quello che scegli tu: ••• › Controllo › Personalizzazione pulsante."),
}

/** Il radiocomando fermo su una cosa da mostrare: i comandi accesi, le levette, l'immagine a [s], cosa scrivere sotto. */
class Still(val title: String, val note: String, val lit: Set<Rc> = emptySet(), val sticks: Sticks = Sticks(), val s: Double = 0.0,
            val hands: Boolean = true, val numbers: Boolean = false, val icon: Icon? = null) {
    /** Cosa si tocca sullo schermo. */
    enum class Icon { TAKEOFF, LAND }
}

/**
 * Il DJI RC 2 come lo si vede tenendolo in mano, coi pollici sulle levette e gli indici dietro; nello schermo c'è quello che
 * vede il drone in quel momento ([MoveView]), e sotto cosa si sta facendo. Il volo di [flight] si ripete, da REC a REC; oppure
 * il disegno sta fermo su uno [Still].
 */
@SuppressLint("ViewConstructor")
class RcView(context: Context, private val flight: Flight) : ViewGroup(context) {
    private val density = resources.displayMetrics.density
    private val flown = flight.flown
    /** Quello che vede il drone. */
    val scene = MoveView(context, flown.move, full = true, show = MoveView.Show.SCENE).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val seen = Rect()
    /** Un comando toccato, quando c'è la legenda coi numeri. */
    var onPick: ((Rc) -> Unit)? = null

    var still: Still? = null
        set(value) {
            field = value
            scene.held = value?.s
            describe()
            invalidate()
        }

    init {
        setWillNotDraw(false)
        addView(scene)
        isClickable = true
        describe()
    }

    private fun describe() {
        contentDescription = still?.let { "Radiocomando: ${it.title}. ${it.note}" } ?: "Le mani sul radiocomando e quello che vede il drone. Tocca per fermare o far ripartire"
    }

    private fun dp(v: Float) = v * density
    /** Quanti pixel fa un millimetro del disegno. */
    private val k get() = width / WIDE

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        scene.measure(MeasureSpec.makeMeasureSpec((w / WIDE * SCREEN_W).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        setMeasuredDimension(w, (w / WIDE * TALL + dp(CAPTION)).toInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val x = (SCREEN_X * k).toInt()
        val y = (SCREEN_Y * k).toInt()
        scene.layout(x, y, x + scene.measuredWidth, y + scene.measuredHeight)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val pick = onPick
        if (pick != null && event.actionMasked == MotionEvent.ACTION_UP)
            Rc.entries.minBy { hypot(it.x - event.x / k, it.y - event.y / k) }.let { pick(it) }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (still == null) {
            scene.toggle()
            invalidate()
        }
        return true
    }

    /** Cosa si fa in questo momento. */
    private class Now(val title: String, val note: String, val lit: Set<Rc>, val sticks: Sticks, val hands: Boolean, val rec: Double?)

    private fun now(): Now {
        still?.let { s ->
            // le levette si spingono e si lasciano, piano: si vede il gesto
            val beat = (SystemClock.uptimeMillis() % 2600) / 2600.0
            val push = (beat / 0.3).coerceAtMost(1.0) * ((1 - beat) / 0.2).coerceAtMost(1.0)
            return Now(s.title, s.note, s.lit, s.sticks * push, s.hands, null)
        }
        val t = scene.turn() * flown.clock.cycle / 1000
        val fly = t - Flown.BEFORE
        val after = fly - flown.seconds
        val manual = flight.manual
        val rec = (t - 1.6).takeIf { it > 0 && after < 1.9 }
        return when {
            fly < 0 && !manual -> Now(if (t < 1.4) "Scegli il soggetto" else "Tocca Avvia", "col dito, sullo schermo", setOf(Rc.SCREEN), Sticks(), false, null)
            fly < 0 && t < 1.1 -> Now("Prepara l'inquadratura", "le levette sono al centro", emptySet(), Sticks(), true, null)
            fly < 0 -> Now("Premi REC", "dietro, con l'indice sinistro. Conta: 1, 2, 3", if (t < 2.2) setOf(Rc.REC) else emptySet(), Sticks(), true, rec)
            after < 0 -> {
                val i = flown.leg(fly)
                val leg = flown.legs[i]
                val s = flown.sticks(fly)
                val title = if (flown.legs.size > 1) "${i + 1}. ${leg.label}" else leg.label
                if (!manual) Now(title, "fa da solo: non toccare le levette", emptySet(), Sticks(), false, rec)
                else Now(title, brief(leg.sticks), buildSet {
                    if (s.tilt != 0.0) add(Rc.TILT)
                    if (s.zoom != 0.0 || s.roll != 0.0) add(Rc.ZOOM)
                    if (s.roll != 0.0) add(Rc.C1)
                    if (flight.id == "cruise" && i == 0 && fly > flown.seconds * 0.24) add(Rc.C2)
                }, s, true, rec)
            }
            !manual -> Now("Finito", if (flight.group == Flight.Group.AUTO) "il drone torna dov'era partito" else "premi Pausa per fermarlo", if (flight.group == Flight.Group.AUTO) emptySet() else setOf(Rc.PAUSE), Sticks(), false, rec)
            after < 1.5 -> Now("Lascia le levette", "il drone si ferma. Conta: 1, 2, 3", emptySet(), Sticks(), true, rec)
            else -> Now("Premi di nuovo REC", "la ripresa è salvata", setOf(Rc.REC), Sticks(), true, rec)
        }
    }

    private fun brief(s: Sticks): String {
        fun way(v: Double, h: Double, plus: String, minus: String) =
            listOfNotNull(if (v > 0) plus else if (v < 0) minus else null, if (h > 0) "a destra" else if (h < 0) "a sinistra" else null).joinToString(" e ").ifEmpty { null }
        return listOfNotNull(way(s.up, s.turn, "su", "giù")?.let { "pollice sinistro $it" }, way(s.ahead, s.side, "avanti", "indietro")?.let { "pollice destro $it" },
            if (s.tilt != 0.0) "rotella sinistra" else null, if (s.roll != 0.0) "C1 + rotella destra" else if (s.zoom != 0.0) "rotella destra" else null)
            .joinToString(" + ").ifEmpty { "non toccare niente" }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val now = now()
        canvas.save()
        canvas.scale(k, k)
        body(canvas, now)
        canvas.restore()
        super.dispatchDraw(canvas)
        canvas.save()
        canvas.scale(k, k)
        over(canvas, now)
        canvas.restore()
        caption(canvas, now)
        if ((scene.held == null || still?.sticks?.let { it != Sticks() } == true) && getGlobalVisibleRect(seen)) postInvalidateOnAnimation()
    }

    private fun round(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, color: Int) {
        fill.color = color
        canvas.drawRoundRect(l, t, r, b, radius, radius, fill)
    }

    /** Il corpo del radiocomando, coi comandi: accesi quelli che si usano adesso. Le misure sono millimetri. */
    private fun body(canvas: Canvas, now: Now) {
        fun on(c: Rc) = c in now.lit
        for (x in listOf(70f, 98f)) round(canvas, x, 1f, x + 8f, 30f, 2.5f, 0xFF39414D.toInt())
        // quello che sta dietro, sotto gli indici, spunta dal bordo di sopra
        for (c in listOf(Rc.TILT, Rc.ZOOM)) {
            round(canvas, c.x - 10f, 13f, c.x + 10f, 26f, 3f, if (on(c)) ORANGE else 0xFF66717F.toInt())
            stroke.color = 0x60000000
            stroke.strokeWidth = 0.9f
            for (i in -3..3) canvas.drawLine(c.x + i * 2.6f, 14.5f, c.x + i * 2.6f, 20.5f, stroke)
        }
        for (c in listOf(Rc.REC, Rc.PHOTO)) round(canvas, c.x - 7.5f, 14f, c.x + 7.5f, 26f, 3f, if (on(c)) ORANGE else 0xFF66717F.toInt())
        fill.color = if (on(Rc.REC)) 0xFFFFFFFF.toInt() else 0xFFE5484D.toInt()
        canvas.drawCircle(Rc.REC.x, 18f, 2.3f, fill)
        fill.color = 0xFFDCE3EB.toInt()
        canvas.drawCircle(Rc.PHOTO.x, 18f, 2.3f, fill)
        // C1 e C2 stanno sul retro: un'etichetta sul fianco
        for (c in listOf(Rc.C1, Rc.C2)) round(canvas, c.x - 9f, c.y - 6f, c.x + 9f, c.y + 6f, 3f, if (on(c)) ORANGE else 0xFF39414D.toInt())

        round(canvas, 6f, 21f, 170f, 143f, 17f, 0xFF20262E.toInt())
        round(canvas, 6.8f, 21.8f, 169.2f, 141.6f, 16.4f, 0xFF454E5B.toInt())
        for (c in listOf(Rc.C1, Rc.C2)) if (on(c) || still?.numbers == true) {
            stroke.color = if (on(c)) ORANGE else 0x80FFFFFF.toInt()
            stroke.strokeWidth = 0.9f
            val x = if (c == Rc.C1) 16f else 160f
            canvas.drawRoundRect(x - 6f, c.y - 6f, x + 6f, c.y + 6f, 3f, 3f, stroke)
            word(canvas, c.name, x, c.y + 2f, 5.4f, if (on(c)) ORANGE else 0xFFFFFFFF.toInt(), true)
        }
        // la striscia in mezzo: pausa, C N S, accensione
        fill.color = if (on(Rc.PAUSE)) ORANGE else 0xFF2A313B.toInt()
        canvas.drawCircle(Rc.PAUSE.x, Rc.PAUSE.y, 5.6f, fill)
        stroke.color = 0xFFFFFFFF.toInt()
        stroke.strokeWidth = 1.2f
        for (d in listOf(-1.5f, 1.5f)) canvas.drawLine(Rc.PAUSE.x + d, Rc.PAUSE.y - 2f, Rc.PAUSE.x + d, Rc.PAUSE.y + 2f, stroke)
        round(canvas, 77.5f, 33.5f, 98.5f, 42.5f, 4.5f, if (on(Rc.MODE)) ORANGE else 0xFF2A313B.toInt())
        for ((i, s) in listOf("C", "N", "S").withIndex()) {
            val x = 81.5f + i * 6.5f
            if (i == 0) round(canvas, x - 3.2f, 34.7f, x + 3.2f, 41.3f, 3.2f, 0xFFFFFFFF.toInt())
            word(canvas, s, x, 39.9f, 5f, if (i == 0) 0xFF20262E.toInt() else 0xB0FFFFFF.toInt(), true)
        }
        fill.color = if (on(Rc.POWER)) ORANGE else 0xFF2A313B.toInt()
        canvas.drawCircle(Rc.POWER.x, Rc.POWER.y, 5.6f, fill)
        canvas.drawArc(Rc.POWER.x - 2.4f, Rc.POWER.y - 2.2f, Rc.POWER.x + 2.4f, Rc.POWER.y + 2.6f, -50f, 280f, false, stroke)
        canvas.drawLine(Rc.POWER.x, Rc.POWER.y - 3.2f, Rc.POWER.x, Rc.POWER.y - 0.4f, stroke)
        fill.color = 0xFF6FD08C.toInt()
        for (i in 0..3) canvas.drawCircle(82.5f + i * 3.7f, 28.5f, 0.8f, fill)
        // lo schermo
        round(canvas, SCREEN_X - 3f, SCREEN_Y - 3f, SCREEN_X + SCREEN_W + 3f, SCREEN_Y + SCREEN_H + 3f, 4f, if (on(Rc.SCREEN)) ORANGE else 0xFF0A0D12.toInt())
        dish(canvas, Rc.LEFT, on(Rc.LEFT))
        dish(canvas, Rc.RIGHT, on(Rc.RIGHT))
        if (!now.hands) for (c in listOf(Rc.LEFT, Rc.RIGHT)) knob(canvas, c.x, c.y, false)
    }

    private fun dish(canvas: Canvas, c: Rc, on: Boolean) {
        fill.color = if (on) ORANGE else 0xFF2A313B.toInt()
        canvas.drawCircle(c.x, c.y, 14.5f, fill)
        fill.color = 0xFF151A21.toInt()
        canvas.drawCircle(c.x, c.y, 13f, fill)
        stroke.color = 0x38FFFFFF
        stroke.strokeWidth = 0.7f
        canvas.drawLine(c.x - 10f, c.y, c.x + 10f, c.y, stroke)
        canvas.drawLine(c.x, c.y - 10f, c.x, c.y + 10f, stroke)
    }

    private fun knob(canvas: Canvas, x: Float, y: Float, on: Boolean) {
        fill.color = 0xFF0A0D12.toInt()
        canvas.drawCircle(x, y, 6.2f, fill)
        fill.color = if (on) ORANGE else 0xFF7C8896.toInt()
        canvas.drawCircle(x, y, 5.2f, fill)
    }

    /** Quello che sta davanti allo schermo e alle levette: le dita, le frecce, REC. */
    private fun over(canvas: Canvas, now: Now) {
        now.rec?.let { t ->
            round(canvas, 72f, SCREEN_Y + 2.5f, 104f, SCREEN_Y + 11f, 4f, 0xA0000000.toInt())
            if (t % 1.0 < 0.6) {
                fill.color = 0xFFE5484D.toInt()
                canvas.drawCircle(77.5f, SCREEN_Y + 6.7f, 1.9f, fill)
            }
            word(canvas, "REC 0:" + t.toInt().toString().padStart(2, '0'), 91f, SCREEN_Y + 8.7f, 5.2f, 0xFFFFFFFF.toInt(), true)
        }
        still?.icon?.let { icon(canvas, it) }
        if (now.hands) {
            thumb(canvas, Rc.LEFT, now.sticks.turn, now.sticks.up, -1)
            thumb(canvas, Rc.RIGHT, now.sticks.side, now.sticks.ahead, 1)
            for (c in listOf(Rc.TILT, Rc.REC)) if (c in now.lit) finger(canvas, -8f, c.x)
            for (c in listOf(Rc.ZOOM, Rc.PHOTO)) if (c in now.lit) finger(canvas, 184f, c.x)
        }
        // da che parte va la rotella della camera
        if (now.sticks.tilt != 0.0) word(canvas, if (now.sticks.tilt > 0) "camera su" else "camera giù", 27f, 7f, 5.6f, ORANGE, true)
        else word(canvas, "camera", 22f, 9.5f, 5.2f, if (Rc.TILT in now.lit) ORANGE else GREY, false)
        if (now.sticks.tilt == 0.0) word(canvas, "REC", 48f, 9.5f, 5.2f, if (Rc.REC in now.lit) ORANGE else GREY, Rc.REC in now.lit)
        word(canvas, if (now.sticks.roll != 0.0) "inclina" else "zoom", 154f, 9.5f, 5.2f, if (Rc.ZOOM in now.lit) ORANGE else GREY, false)
        word(canvas, "foto", 128f, 9.5f, 5.2f, if (Rc.PHOTO in now.lit) ORANGE else GREY, false)
        if (still?.numbers == true) for ((i, c) in Rc.entries.withIndex()) {
            // il numero accanto al comando, senza coprirlo
            val x = when (c) { Rc.C1 -> 16f; Rc.C2 -> 160f; else -> c.x }
            val y = when (c) { Rc.C1, Rc.C2 -> c.y + 13f; Rc.PAUSE, Rc.MODE, Rc.POWER -> c.y + 11f; Rc.LEFT, Rc.RIGHT, Rc.SCREEN -> c.y; else -> c.y + 1.5f }
            fill.color = if (c in now.lit) ORANGE else 0xFFFFFFFF.toInt()
            canvas.drawCircle(x, y, 5f, fill)
            word(canvas, "${i + 1}", x, y + 2.2f, 6.2f, if (c in now.lit) 0xFFFFFFFF.toInt() else 0xFF20262E.toInt(), true)
        }
    }

    /** Un'icona di DJI Fly, a sinistra nella vista della camera, col dito che la tocca. */
    private fun icon(canvas: Canvas, icon: Still.Icon) {
        val x = SCREEN_X + 11f
        val y = SCREEN_Y + SCREEN_H / 2
        fill.color = ORANGE
        canvas.drawCircle(x, y, 8f, fill)
        stroke.color = 0xFFFFFFFF.toInt()
        stroke.strokeWidth = 1.5f
        val up = if (icon == Still.Icon.TAKEOFF) 1f else -1f
        canvas.drawLine(x, y - 4f, x, y + 2f, stroke)
        canvas.drawLine(x - 2.6f, y - 1.2f - 1.4f * up, x, y - 1f - 3.2f * up + 0f, stroke)
        canvas.drawLine(x + 2.6f, y - 1.2f - 1.4f * up, x, y - 1f - 3.2f * up + 0f, stroke)
        canvas.drawLine(x - 4f, y + 4.6f, x + 4f, y + 4.6f, stroke)
    }

    /** Dove va la levetta: le spinte piccole si vedono un po' più grandi di come sono. */
    private fun shift(v: Double) = (sign(v) * abs(v).pow(0.7) * 10).toFloat()

    /** Il pollice sulla levetta, che viene da fuori, e la freccia di dove spinge. */
    private fun thumb(canvas: Canvas, c: Rc, h: Double, v: Double, side: Int) {
        val dx = shift(h)
        val dy = -shift(v)
        val x = c.x + dx
        val y = c.y + dy
        val on = hypot(dx, dy) > 1.2f
        knob(canvas, x, y, on)
        val bx = c.x + side * 27f + dx * 0.3f
        val by = c.y + 40f + dy * 0.3f
        val len = hypot(bx - x, by - y)
        val ux = (x - bx) / len
        val uy = (y - by) / len
        // la punta resta appena sotto il pomello, così lo si vede
        val tx = x - ux * 5f
        val ty = y - uy * 5f
        skin(canvas, bx, by, tx, ty, 13f)
        fill.color = 0xFFF6D9CB.toInt()
        canvas.save()
        canvas.rotate(Math.toDegrees(kotlin.math.atan2(ux, -uy).toDouble()).toFloat(), tx, ty)
        canvas.drawRoundRect(tx - 3.6f, ty - 4f, tx + 3.6f, ty + 5f, 3.4f, 3.4f, fill)
        canvas.restore()
        if (!on) return
        val l = hypot(dx, dy)
        arrow(canvas, c.x + dx / l * 13f, c.y + dy / l * 13f, dx / l, dy / l)
    }

    private fun skin(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, wide: Float) {
        stroke.color = 0xFFB57F68.toInt()
        stroke.strokeWidth = wide + 1.2f
        canvas.drawLine(x0, y0, x1, y1, stroke)
        stroke.color = 0xFFE7B49C.toInt()
        stroke.strokeWidth = wide
        canvas.drawLine(x0, y0, x1, y1, stroke)
    }

    /** L'indice sui comandi dietro: la punta spunta sopra il bordo. */
    private fun finger(canvas: Canvas, from: Float, to: Float) = skin(canvas, from, 26f, to + (if (from < 0) -5f else 5f), 17.5f, 7f)

    private fun arrow(canvas: Canvas, x: Float, y: Float, ux: Float, uy: Float) {
        path.reset()
        path.moveTo(x + ux * 9f, y + uy * 9f)
        path.lineTo(x - uy * 6.5f, y + ux * 6.5f)
        path.lineTo(x + uy * 6.5f, y - ux * 6.5f)
        path.close()
        stroke.color = 0xFFFFFFFF.toInt()
        stroke.strokeWidth = 1.6f
        canvas.drawPath(path, stroke)
        fill.color = ORANGE
        canvas.drawPath(path, fill)
    }

    private fun word(canvas: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean) {
        text.textSize = size
        text.isFakeBoldText = bold
        text.color = color
        canvas.drawText(s, x, y, text)
    }

    private fun caption(canvas: Canvas, now: Now) {
        val top = TALL * k
        fun line(s: String, y: Float, size: Float, color: Int, bold: Boolean) {
            text.textSize = dp(size)
            text.isFakeBoldText = bold
            val room = width - dp(8f)
            text.measureText(s).let { if (it > room) text.textSize *= room / it }
            text.color = color
            canvas.drawText(s, width / 2f, top + dp(y), text)
        }
        line(now.title, 21f, 17f, 0xFFFFFFFF.toInt(), true)
        line(now.note, 41f, 13.5f, 0xFFFFB59F.toInt(), false)
    }

    private companion object {
        const val WIDE = 176f
        const val TALL = 145f
        const val SCREEN_X = 27f
        const val SCREEN_Y = 64f
        const val SCREEN_W = 122f
        const val SCREEN_H = 68.6f
        const val CAPTION = 52f
        const val ORANGE = 0xFFFF7A59.toInt()
        const val GREY = 0xFFAAB6C4.toInt()
    }
}
