package app.ciak

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** L'immagine in bianco e nero, in piccolo e dritta, per inseguire una parte della scena: [v] va da 0 a 1. */
class Gray(val w: Int, val h: Int, val v: FloatArray) {
    /** La stessa a metà: ogni punto è la media di quattro. */
    val half: Gray by lazy {
        val a = w / 2
        val b = h / 2
        Gray(a, b, FloatArray(a * b) { k ->
            val i = k % a * 2
            val j = k / a * 2
            (v[j * w + i] + v[j * w + i + 1] + v[(j + 1) * w + i] + v[(j + 1) * w + i + 1]) / 4
        })
    }

    fun at(x: Float, y: Float): Float {
        val i = x.toInt().coerceIn(0, w - 2)
        val j = y.toInt().coerceIn(0, h - 2)
        val a = x - i
        val b = y - j
        val k = j * w + i
        return (v[k] * (1 - a) + v[k + 1] * a) * (1 - b) + (v[k + w] * (1 - a) + v[k + w + 1] * a) * b
    }

    companion object {
        const val LONG = 160

        /** Come [Scene.read]: [read] dà la luce nel punto (u, v) dell'immagine coricata, da girare di [deg] gradi in senso orario. */
        fun read(deg: Int, ratio: Float, wide: Boolean, read: (Float, Float) -> Float): Gray {
            val short = (LONG / ratio / 4).roundToInt() * 4
            val w = if (wide) LONG else short
            val h = if (wide) short else LONG
            val turn = ((deg % 360) + 360) % 360
            return Gray(w, h, FloatArray(w * h) { k ->
                var s = 0f
                for (n in 0 until 4) {
                    val a = (k % w + 0.25f + 0.5f * (n % 2)) / w
                    val b = (k / w + 0.25f + 0.5f * (n / 2)) / h
                    s += when (turn) { 90 -> read(b, 1 - a); 180 -> read(1 - a, 1 - b); 270 -> read(1 - b, a); else -> read(a, b) }
                }
                s / 4
            })
        }
    }
}

/**
 * Insegue una parte della scena mentre ci si avvicina: parte dal ritaglio [crop] visto in [first], poi [step] dice dov'è nelle
 * immagini dopo, anche se diventa più grande dello schermo. Le coordinate dentro sono in punti dal centro dell'immagine, così
 * vale anche girando il telefono da verticale a orizzontale.
 */
class Follower(first: Gray, crop: Box) {
    /** Un'immagine di riferimento e il riquadro lì dentro (centro e misure, in punti dal centro). */
    private class Key(val image: Gray, val x: Float, val y: Float, val w: Float, val h: Float)

    /** Da un punto del riferimento a quello di adesso: ingrandito, girato e spostato. */
    private class Move(val a: Float, val b: Float, val x: Float, val y: Float) {
        val scale get() = hypot(a, b)
        fun level(k: Float) = Move(a, b, x * k, y * k)
    }

    private val home = Key(first, (crop.cx - 0.5f) * first.w, (crop.cy - 0.5f) * first.h, crop.w * first.w, crop.h * first.h)
    private var key = home
    private var move = Move(1f, 0f, 0f, 0f)
    private var since = 0

    /** Quanto l'immagine di adesso somiglia a quella inseguita, da 0 a 1. */
    var sure = 1f
        private set
    /** L'ha persa: fuori dall'inquadratura o troppo cambiata. */
    var lost = false
        private set
    /** Dov'è adesso (può uscire da 0..1, se è più grande dello schermo). */
    var now: Box = crop
        private set

    /** Falso se lì non c'è niente a cui agganciarsi: un muro liscio, il cielo. */
    val holds: Boolean = Points(home, 1, 900).spread > 0.012f

    /** I punti da confrontare: quelli del riferimento dentro il riquadro, già normalizzati (media 0, scarto 1). */
    private class Points(k: Key, level: Int, most: Int) {
        val xs: FloatArray
        val ys: FloatArray
        val vs: FloatArray
        val spread: Float
        init {
            var g = k.image
            repeat(level) { g = g.half }
            val f = 1f / (1 shl level)
            val x0 = ((k.x - k.w * 0.54f) * f + g.w / 2f).toInt().coerceIn(1, g.w - 3)
            val x1 = ((k.x + k.w * 0.54f) * f + g.w / 2f).toInt().coerceIn(x0 + 1, g.w - 2)
            val y0 = ((k.y - k.h * 0.54f) * f + g.h / 2f).toInt().coerceIn(1, g.h - 3)
            val y1 = ((k.y + k.h * 0.54f) * f + g.h / 2f).toInt().coerceIn(y0 + 1, g.h - 2)
            val step = max(1, sqrt((x1 - x0) * (y1 - y0) / most.toFloat()).roundToInt())
            val n = ((x1 - x0) / step + 1) * ((y1 - y0) / step + 1)
            xs = FloatArray(n); ys = FloatArray(n); vs = FloatArray(n)
            var i = 0
            for (y in y0..y1 step step) for (x in x0..x1 step step) {
                xs[i] = x - g.w / 2f; ys[i] = y - g.h / 2f; vs[i] = g.v[y * g.w + x]; i++
            }
            val m = vs.average().toFloat()
            var s = 0f
            for (v in vs) s += (v - m) * (v - m)
            spread = sqrt(s / n)
            for (j in vs.indices) vs[j] = (vs[j] - m) / max(1e-4f, spread)
        }
    }

    /** Quanto si somigliano il riferimento, spostato con [m], e [g] (da −1 a 1); −1 se se ne vede troppo poco. */
    private fun alike(p: Points, g: Gray, m: Move): Float {
        var n = 0
        var si = 0f; var sii = 0f; var sk = 0f; var skk = 0f; var sik = 0f
        for (i in p.xs.indices) {
            val x = m.a * p.xs[i] - m.b * p.ys[i] + m.x + g.w / 2f
            val y = m.b * p.xs[i] + m.a * p.ys[i] + m.y + g.h / 2f
            if (x < 0 || y < 0 || x > g.w - 1.01f || y > g.h - 1.01f) continue
            val v = g.at(x, y)
            val k = p.vs[i]
            n++; si += v; sii += v * v; sk += k; skk += k * k; sik += v * k
        }
        if (n < p.xs.size * 0.3f || n < 12) return -1f
        val d = (sii - si * si / n) * (skk - sk * sk / n)
        return if (d <= 1e-7f) -1f else (sik - si * sk / n) / sqrt(d)
    }

    /** Aggiusta [m] finché il riferimento combacia con [g] (minimi quadrati, i punti che non tornano pesano poco). */
    private fun settle(p: Points, g: Gray, m: Move, rounds: Int): Move {
        var a = m.a; var b = m.b; var tx = m.x; var ty = m.y
        val n = p.xs.size
        val ix = FloatArray(n); val iy = FloatArray(n); val v = FloatArray(n)
        val ok = BooleanArray(n)
        val s = Array(4) { DoubleArray(5) }
        val j = DoubleArray(4)
        // le misure dei punti stanno attorno a 1, se no i conti si sbilanciano
        val unit = 1f / max(g.w, g.h)
        repeat(rounds) {
            var c = 0; var si = 0f; var sii = 0f; var sk = 0f; var skk = 0f
            for (i in 0 until n) {
                val x = a * p.xs[i] - b * p.ys[i] + tx + g.w / 2f
                val y = b * p.xs[i] + a * p.ys[i] + ty + g.h / 2f
                ok[i] = x >= 1 && y >= 1 && x < g.w - 2.01f && y < g.h - 2.01f
                if (!ok[i]) continue
                v[i] = g.at(x, y)
                ix[i] = (g.at(x + 1, y) - g.at(x - 1, y)) / 2
                iy[i] = (g.at(x, y + 1) - g.at(x, y - 1)) / 2
                c++; si += v[i]; sii += v[i] * v[i]; sk += p.vs[i]; skk += p.vs[i] * p.vs[i]
            }
            if (c < 12) return Move(a, b, tx, ty)
            val mi = si / c; val di = sqrt(max(1e-7f, sii / c - mi * mi))
            val mk = sk / c; val dk = sqrt(max(1e-7f, skk / c - mk * mk))
            for (r in s) r.fill(0.0)
            for (i in 0 until n) {
                if (!ok[i]) continue
                val e = (p.vs[i] - mk) / dk - (v[i] - mi) / di
                val w = 1.0 / (1 + (e / 0.6f) * (e / 0.6f))
                val gx = ix[i] / di; val gy = iy[i] / di
                val x = p.xs[i] * unit; val y = p.ys[i] * unit
                j[0] = (gx * x + gy * y).toDouble(); j[1] = (gy * x - gx * y).toDouble(); j[2] = gx.toDouble(); j[3] = gy.toDouble()
                for (q in 0..3) { for (r in 0..3) s[q][r] += w * j[q] * j[r]; s[q][4] += w * j[q] * e }
            }
            for (q in 0..3) s[q][q] += s[q][q] * 0.002 + 1e-6
            val d = solve(s)
            a += (d[0] * unit).toFloat(); b += (d[1] * unit).toFloat(); tx += d[2].toFloat(); ty += d[3].toFloat()
            if (abs(d[2]) + abs(d[3]) < 0.01 && abs(d[0]) + abs(d[1]) < 0.02) return Move(a, b, tx, ty)
        }
        return Move(a, b, tx, ty)
    }

    private fun solve(s: Array<DoubleArray>): DoubleArray {
        for (c in 0..3) {
            val p = (c..3).maxByOrNull { abs(s[it][c]) }!!
            val t = s[c]; s[c] = s[p]; s[p] = t
            if (abs(s[c][c]) < 1e-12) return DoubleArray(4)
            for (r in c + 1..3) {
                val f = s[r][c] / s[c][c]
                for (k in c..4) s[r][k] -= f * s[c][k]
            }
        }
        val x = DoubleArray(4)
        for (r in 3 downTo 0) {
            var v = s[r][4]
            for (k in r + 1..3) v -= s[r][k] * x[k]
            x[r] = v / s[r][r]
        }
        return x
    }

    /** Da [from] (già vicino) alla misura precisa, prima in piccolo e poi in grande. */
    private fun refine(k: Key, g: Gray, from: Move): Pair<Move, Float> {
        var m = from.level(0.25f)
        m = settle(Points(k, 2, 700), g.half.half, m, 8).level(2f)
        val mid = Points(k, 1, 900)
        m = settle(mid, g.half, m, 8)
        m = settle(Points(k, 0, 1200), g, m.level(2f), 5)
        return m to alike(mid, g.half, m.level(0.5f))
    }

    /** Il passo da un'immagine all'altra: si prova attorno a dov'era, poi si aggiusta. */
    private fun track(g: Gray): Pair<Move, Float> {
        val p = Points(key, 2, 350)
        val small = g.half.half
        val at = move.level(0.25f)
        var best = at
        var top = -2f
        for (z in floatArrayOf(1f, 0.93f, 1.07f)) for (dy in -7..7) for (dx in -7..7) {
            val m = Move(at.a * z, at.b * z, at.x * z + dx, at.y * z + dy)
            val v = alike(p, small, m) - 0.002f * hypot(dx.toFloat(), dy.toFloat())
            if (v > top) { top = v; best = m }
        }
        return refine(key, g, best.level(4f))
    }

    /** Persa: si cerca in tutta l'immagine, più grande e più piccola. */
    private fun search(k: Key, g: Gray): Pair<Move, Float> {
        val p = Points(k, 2, 160)
        val small = g.half.half
        val good = ArrayList<Pair<Move, Float>>()
        for (z in floatArrayOf(0.5f, 0.63f, 0.8f, 1f, 1.25f, 1.55f, 1.95f, 2.4f, 3f)) {
            var best = Move(z, 0f, 0f, 0f)
            var top = -2f
            for (cy in 2 until small.h - 2 step 1) for (cx in 2 until small.w - 2 step 1) {
                // il centro del riquadro finisce in (cx, cy)
                val m = Move(z, 0f, cx - small.w / 2f - z * k.x / 4, cy - small.h / 2f - z * k.y / 4)
                val v = alike(p, small, m)
                if (v > top) { top = v; best = m }
            }
            good += best to top
        }
        return good.sortedByDescending { it.second }.take(3).map { refine(k, g, it.first.level(4f)) }.maxByOrNull { it.second }!!
    }

    /** La lente è cambiata: tutto diventa [ratio] volte più grande attorno al centro. */
    fun zoomed(ratio: Float) { move = Move(move.a * ratio, move.b * ratio, move.x * ratio, move.y * ratio) }

    /** Guarda l'immagine nuova: aggiorna [now], [sure] e [lost]. */
    fun step(g: Gray) {
        var found = if (lost) null else track(g).takeIf { sane(it, 0.6f) }
        if (found == null) {
            found = search(key, g).takeIf { sane(it, 0.72f) }
            if (found == null && key !== home) search(home, g).takeIf { sane(it, 0.72f) }?.let { key = home; found = it }
        }
        val hit = found
        if (hit == null) { lost = true; sure = 0f; return }
        lost = false
        move = hit.first
        sure = hit.second
        val s = move.scale
        val x = move.a * key.x - move.b * key.y + move.x
        val y = move.b * key.x + move.a * key.y + move.y
        val w = key.w * s
        val h = key.h * s
        now = Box((x - w / 2) / g.w + 0.5f, (y - h / 2) / g.h + 0.5f, (x + w / 2) / g.w + 0.5f, (y + h / 2) / g.h + 0.5f)
        since++
        // avvicinandosi la scena cambia: ogni tanto il riferimento diventa l'immagine di adesso
        if (sure > 0.7f && (s > 1.2f || s < 0.84f || sure < 0.86f && since > 6)) {
            key = Key(g, x, y, w, h)
            move = Move(1f, 0f, 0f, 0f)
            since = 0
        }
    }

    private fun sane(f: Pair<Move, Float>, limit: Float) = f.second > limit && f.first.scale in 0.3f..4f && abs(f.first.b) < 0.5f * f.first.scale

    companion object {
        /** Il posto da riempire: il formato [shape] (larghezza / altezza) più grande che sta nello schermo, [screen] = larghezza / altezza. */
        fun goal(shape: Float, screen: Float): Box {
            val w = min(1f, shape / screen)
            val h = min(1f, screen / shape)
            return Box((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)
        }

        /** Cosa fare adesso ([text]), quanto schermo riempie già (1 = tutto) e se è il momento di scattare. */
        class Aim(val text: String, val fill: Float, val ready: Boolean)

        fun aim(at: Box, shape: Float, screen: Float): Aim {
            val goal = goal(shape, screen)
            val fill = sqrt(at.w / goal.w * (at.h / goal.h))
            val dx = (at.cx - 0.5f) / goal.w
            val dy = (at.cy - 0.5f) / goal.h
            val percent = "${(fill * 100).roundToInt().coerceAtMost(100)}%"
            val side = abs(dx) >= abs(dy)
            val off = max(abs(dx), abs(dy))
            val turn = when {
                shape > 1.1f && screen < 1 -> "Gira il telefono in orizzontale"
                shape < 0.91f && screen > 1 -> "Gira il telefono in verticale"
                else -> null
            }
            val text = when {
                turn != null -> turn
                // lontano basta averla in mezzo più o meno; vicino conta di più
                off > (if (fill < 0.85f) 0.12f else 0.045f) ->
                    "Punta un po' più ${if (side) (if (dx > 0) "a destra" else "a sinistra") else (if (dy > 0) "in basso" else "in alto")} · $percent"
                fill > 1.05f -> "Un passetto indietro"
                fill < 0.93f -> "Avvicinati · $percent"
                else -> "Ci siamo: scatta"
            }
            return Aim(text, fill, turn == null && off <= 0.045f && fill in 0.93f..1.05f)
        }
    }
}
