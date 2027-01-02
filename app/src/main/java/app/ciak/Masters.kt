package app.ciak

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Un riquadro dentro l'immagine, da 0 a 1: [l] sinistra, [t] alto, [r] destra, [b] basso. */
data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w get() = r - l
    val h get() = b - t
    val cx get() = (l + r) / 2
    val cy get() = (t + b) / 2

    /** Lo stesso riquadro tutto dentro l'immagine: spostato e, se non ci sta, rimpicciolito; la proporzione non cambia. */
    fun within(): Box {
        val k = min(1f, min(1 / w, 1 / h))
        val a = w * k / 2
        val b = h * k / 2
        val x = cx.coerceIn(a, max(a, 1 - a))
        val y = cy.coerceIn(b, max(b, 1 - b))
        return Box(x - a, y - b, x + a, y + b)
    }

    /** Precisamente in 4:3, orizzontale o verticale com'è già: si toglie quel filo che avanza. [screen] è larghezza / altezza dell'immagine. */
    fun exact(screen: Float): Box {
        val now = w * screen / h
        val want = if (now > 1) 4 / 3f else 3 / 4f
        val a = w * min(1f, want / now) / 2
        val b = h * min(1f, now / want) / 2
        return Box(cx - a, cy - b, cx + a, cy + b)
    }

    /** Lo stesso riquadro dopo aver girato l'immagine di [deg] gradi in senso orario (0, 90, 180, 270). */
    fun turned(deg: Int): Box = when (((deg % 360) + 360) % 360) {
        90 -> Box(1 - b, l, 1 - t, r)
        180 -> Box(1 - r, 1 - b, 1 - l, 1 - t)
        270 -> Box(t, 1 - r, b, 1 - l)
        else -> this
    }
}

/**
 * Quello che la camera vede, in piccolo ([w]×[h] quadretti, il lato lungo è [LONG]) e già dritto: la luce [y] da 0 a 1, i
 * colori [cb] e [cr] attorno allo zero, i volti trovati dal telefono e il punto toccato col dito. Da qui si capisce cosa
 * attira l'occhio ([pull]), dov'è il soggetto ([subject]) e dov'è l'orizzonte ([horizon]). Niente Android: si prova nei test.
 */
class Scene(val w: Int, val h: Int, val y: FloatArray, val cb: FloatArray, val cr: FloatArray,
            val faces: List<Box> = emptyList(), val touch: Pair<Float, Float>? = null) {

    /** Somme già fatte: la media di un rettangolo costa sempre uguale. */
    class Sum(private val w: Int, h: Int, v: (Int) -> Float) {
        private val s = DoubleArray((w + 1) * (h + 1))
        init {
            for (j in 0 until h) {
                var row = 0.0
                for (i in 0 until w) {
                    row += v(j * w + i)
                    s[(j + 1) * (w + 1) + i + 1] = s[j * (w + 1) + i + 1] + row
                }
            }
        }
        fun total(x0: Int, y0: Int, x1: Int, y1: Int): Double {
            val n = w + 1
            return s[y1 * n + x1] - s[y0 * n + x1] - s[y1 * n + x0] + s[y0 * n + x0]
        }
        fun mean(x0: Int, y0: Int, x1: Int, y1: Int): Float = (total(x0, y0, x1, y1) / max(1, (x1 - x0) * (y1 - y0))).toFloat()
    }

    val light = Sum(w, h) { y[it] }
    private val light2 = Sum(w, h) { y[it] * y[it] }
    val blue = Sum(w, h) { cb[it] }
    val red = Sum(w, h) { cr[it] }
    val colour = Sum(w, h) { hypot(cb[it], cr[it]) }
    val dark = Sum(w, h) { if (y[it] < 0.25f) 1f else 0f }

    /** Quanto cambia l'immagine in ogni punto: i contorni. */
    val edge = FloatArray(w * h) { k ->
        val i = k % w
        val j = k / w
        fun d(a: FloatArray, scale: Float): Float {
            val dx = a[j * w + min(w - 1, i + 1)] - a[j * w + max(0, i - 1)]
            val dy = a[min(h - 1, j + 1) * w + i] - a[max(0, j - 1) * w + i]
            return hypot(dx, dy) * scale
        }
        d(y, 1f) + d(cb, 1.5f) + d(cr, 1.5f)
    }
    val edges = Sum(w, h) { edge[it] }

    private fun box(s: Sum, i: Int, j: Int, r: Int) = s.mean(max(0, i - r), max(0, j - r), min(w, i + r + 1), min(h, j + r + 1))

    /** Quanto ogni punto attira l'occhio (tutto insieme fa 1): quello che stacca da ciò che ha attorno, i volti, il dito. */
    val pull: FloatArray = run {
        val my = light.mean(0, 0, w, h)
        val mb = blue.mean(0, 0, w, h)
        val mr = red.mean(0, 0, w, h)
        val v = FloatArray(w * h)
        for (j in 0 until h) for (i in 0 until w) {
            val a = box(light, i, j, 1)
            val b = box(blue, i, j, 1)
            val c = box(red, i, j, 1)
            val near = abs(a - box(light, i, j, 14)) + 2.2f * hypot(b - box(blue, i, j, 14), c - box(red, i, j, 14))
            val all = abs(a - my) * 0.6f + 2.2f * hypot(b - mb, c - mr)
            // chi inquadra punta già verso quello che gli interessa: il centro pesa un po' di più
            val dx = (i + 0.5f) / w - 0.5f
            val dy = (j + 0.5f) / h - 0.5f
            val s = (near + 0.5f * all + 0.35f * box(edges, i, j, 2)) * exp(-(dx * dx + dy * dy) / 0.32f)
            v[j * w + i] = s * s
        }
        val top = v.maxOrNull()?.coerceAtLeast(1e-6f) ?: 1f
        for (k in v.indices) v[k] /= top
        for (f in faces) for (j in cell(f.t, h)..cell(f.b, h)) for (i in cell(f.l, w)..cell(f.r, w)) v[j * w + i] += 1.6f
        touch?.let { (tx, ty) ->
            for (j in 0 until h) for (i in 0 until w) {
                val d = hypot(i + 0.5f - tx * w, j + 0.5f - ty * h) / (LONG * 0.09f)
                v[j * w + i] = v[j * w + i] * 0.12f + exp(-d * d) * (0.5f + v[j * w + i])
            }
        }
        val sum = v.sum().coerceAtLeast(1e-6f)
        FloatArray(v.size) { v[it] / sum }
    }
    val pulls = Sum(w, h) { pull[it] }

    /** Il volto più grande, se c'è (e se col dito non si è scelto altro). */
    val face: Box? = faces.filter { f -> touch == null || (touch.first in f.l - 0.05f..f.r + 0.05f && touch.second in f.t - 0.05f..f.b + 0.05f) }
        .maxByOrNull { it.w * it.h }

    /** Il soggetto: dove sta quello che attira di più e quanto è grande. */
    val subject: Box
    /** Il punto da mettere al posto giusto (di un volto gli occhi). */
    val point: Pair<Float, Float>
    /** Quanto è chiaro chi è il soggetto, da 0 (c'è di tutto) a 1. */
    val clear: Float

    init {
        if (face != null) {
            subject = Box((face.cx - face.w * 0.8f).coerceIn(0f, 1f), (face.t - face.h * 0.35f).coerceIn(0f, 1f),
                (face.cx + face.w * 0.8f).coerceIn(0f, 1f), (face.b + face.h * 0.35f).coerceIn(0f, 1f))
            point = face.cx to face.cy - face.h * 0.1f
            clear = 1f
        } else {
            val soft = FloatArray(w * h) { box(pulls, it % w, it / w, 3) }
            var k = 0
            for (n in soft.indices) if (soft[n] > soft[k]) k = n
            val limit = soft[k] * 0.42f
            val seen = BooleanArray(w * h)
            val stack = ArrayDeque<Int>()
            stack += k
            seen[k] = true
            var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
            var sx = 0.0; var sy = 0.0; var s = 0.0
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                val i = n % w
                val j = n / w
                x0 = min(x0, i); x1 = max(x1, i + 1); y0 = min(y0, j); y1 = max(y1, j + 1)
                val p = pull[n].toDouble()
                sx += (i + 0.5) * p; sy += (j + 0.5) * p; s += p
                if (i > 0 && !seen[n - 1] && soft[n - 1] > limit) { seen[n - 1] = true; stack += n - 1 }
                if (i < w - 1 && !seen[n + 1] && soft[n + 1] > limit) { seen[n + 1] = true; stack += n + 1 }
                if (j > 0 && !seen[n - w] && soft[n - w] > limit) { seen[n - w] = true; stack += n - w }
                if (j < h - 1 && !seen[n + w] && soft[n + w] > limit) { seen[n + w] = true; stack += n + w }
            }
            // la sfumatura allarga di qualche quadretto: si torna al bordo vero
            if (x1 - x0 > 8) { if (x0 > 0) x0 += 2; if (x1 < w) x1 -= 2 }
            if (y1 - y0 > 8) { if (y0 > 0) y0 += 2; if (y1 < h) y1 -= 2 }
            subject = Box(x0.toFloat() / w, y0.toFloat() / h, x1.toFloat() / w, y1.toFloat() / h)
            point = if (s > 0) (sx / s / w).toFloat() to (sy / s / h).toFloat() else 0.5f to 0.5f
            val area = subject.w * subject.h
            clear = ((s.toFloat() - area) / 0.5f).coerceIn(0f, 1f) * (1f - ((area - 0.35f) / 0.3f).coerceIn(0f, 1f))
        }
    }

    /** L'altezza dell'orizzonte (0 in alto, 1 in basso) e quanto è netto, da 0 a 1. */
    val horizon: Pair<Float, Float> = run {
        var best = 0
        var top = 0f
        for (j in h / 10 until h - h / 10) {
            // sopra e sotto devono essere diversi dappertutto, da sinistra a destra, e nello stesso verso
            var n = 0f; var even = 0f
            var dl = 0f; var db = 0f; var dr = 0f
            val parts = 8
            val d = Array(parts) { p ->
                val x0 = w * p / parts
                val x1 = w * (p + 1) / parts
                val up = max(0, j - 4)
                val down = min(h, j + 4)
                floatArrayOf(light.mean(x0, j, x1, down) - light.mean(x0, up, x1, j), 2f * (blue.mean(x0, j, x1, down) - blue.mean(x0, up, x1, j)),
                    2f * (red.mean(x0, j, x1, down) - red.mean(x0, up, x1, j)))
            }
            for (e in d) { dl += e[0] / parts; db += e[1] / parts; dr += e[2] / parts }
            val size = sqrt(dl * dl + db * db + dr * dr)
            if (size > 1e-4f) for (e in d) {
                val along = (e[0] * dl + e[1] * db + e[2] * dr) / size
                if (along > size * 0.35f) even += 1f / parts
                n += 1
            }
            val v = size * even * even
            if (v > top) { top = v; best = j }
        }
        best.toFloat() / h to (top / 0.16f).coerceIn(0f, 1f)
    }

    /**
     * Le linee guida: il punto verso cui portano le linee oblique (x, y) e quanto è vero, da 0 a 1. Ogni contorno obliquo vota i punti
     * che stanno sul suo prolungamento; servono linee da almeno due direzioni diverse, se no è una riga sola.
     */
    val lead: Triple<Float, Float, Float> by lazy {
        val px = ArrayList<FloatArray>()
        for (j in 1 until h - 1) for (i in 1 until w - 1) {
            val gx = y[j * w + i + 1] - y[j * w + i - 1]
            val gy = y[(j + 1) * w + i] - y[(j - 1) * w + i]
            val e = hypot(gx, gy)
            // le linee dritte in piedi o coricate non portano da nessuna parte
            if (e > 0.08f && abs(gx) > 0.2f * e && abs(gy) > 0.2f * e) px += floatArrayOf(i.toFloat(), j.toFloat(), gx / e, gy / e, min(e, 0.4f))
        }
        val all = px.sumOf { it[4].toDouble() }.toFloat()
        var best = Triple(0.5f, 0.5f, 0f)
        if (all > w * h * 0.004f) for (b in 2..10) for (a in 2..14) {
            val x = a / 16f * w
            val t = b / 12f * h
            val ways = FloatArray(6)
            var far = 0f
            for (q in px) {
                val dx = x - q[0]
                val dy = t - q[1]
                val d = hypot(dx, dy)
                if (d < 10) continue
                far += q[4]
                if (abs(dx * q[2] + dy * q[3]) < 0.13f * d)
                    ways[((kotlin.math.atan2(dy, dx) / Math.PI.toFloat() + 1) * 3).toInt().coerceIn(0, 5)] += q[4]
            }
            ways.sort()
            // a caso ne punterebbe circa una su dodici
            val share = ((ways.sum() / max(1e-3f, far) - 0.14f) / 0.17f).coerceIn(0f, 1f)
            val two = (ways[4] / max(1e-3f, ways[5]) / 0.4f).coerceIn(0f, 1f)
            val v = share * two * (all / (w * h * 0.012f)).coerceIn(0f, 1f)
            if (v > best.third) best = Triple(x / w, t / h, v)
        }
        best
    }

    /** La ripetizione: quanto l'immagine torna uguale spostandola di un passo, da 0 (mai) a 1. */
    val rhythm: Float by lazy {
        val v = FloatArray(w * h) { k -> y[k] - box(light, k % w, k / w, 9) }
        var power = 0f
        for (x in v) power += x * x
        power /= v.size
        fun along(dx: Int, dy: Int, most: Int): Float {
            var low = 1f
            var top = 0f
            for (n in 2..most) {
                var sum = 0f
                var c = 0
                for (j in 0 until h - dy * n) for (i in 0 until w - dx * n) { sum += v[j * w + i] * v[(j + dy * n) * w + i + dx * n]; c++ }
                val a = sum / max(1, c) / max(1e-6f, power)
                // conta solo un picco che torna su dopo essere sceso
                if (a < low) low = a else top = max(top, a - max(low, -0.3f))
            }
            return top
        }
        if (power < 0.0008f) 0f else ((max(along(1, 0, w / 4), along(0, 1, h / 4)) - 0.2f) / 0.5f).coerceIn(0f, 1f)
    }

    /** Quanto è varia la luce in un rettangolo (scarto medio). */
    fun contrast(x0: Int, y0: Int, x1: Int, y1: Int): Float {
        val m = light.mean(x0, y0, x1, y1)
        return sqrt(max(0f, light2.mean(x0, y0, x1, y1) - m * m))
    }

    companion object {
        const val LONG = 96
        private fun cell(v: Float, n: Int) = (v * n).toInt().coerceIn(0, n - 1)

        /**
         * Dall'immagine della camera, coricata come la legge il sensore, a quella dritta in piccolo: [read] dà luce e colori nel
         * punto (u, v) dell'immagine coricata, che va girata di [deg] gradi in senso orario. [ratio] è lato lungo / lato corto.
         */
        fun read(deg: Int, ratio: Float, wide: Boolean, faces: List<Box> = emptyList(), touch: Pair<Float, Float>? = null,
                 read: (Float, Float, FloatArray) -> Unit): Scene {
            val short = (LONG / ratio).roundToInt()
            val w = if (wide) LONG else short
            val h = if (wide) short else LONG
            val y = FloatArray(w * h)
            val cb = FloatArray(w * h)
            val cr = FloatArray(w * h)
            val out = FloatArray(3)
            val turn = ((deg % 360) + 360) % 360
            for (j in 0 until h) for (i in 0 until w) {
                val k = j * w + i
                // nove letture per quadretto, così il rumore e le trame fini si mediano
                for (n in 0 until 9) {
                    val a = (i + (n % 3 + 0.5f) / 3) / w
                    val b = (j + (n / 3 + 0.5f) / 3) / h
                    when (turn) {
                        90 -> read(b, 1 - a, out)
                        180 -> read(1 - a, 1 - b, out)
                        270 -> read(1 - b, a, out)
                        else -> read(a, b, out)
                    }
                    y[k] += out[0] / 9; cb[k] += out[1] / 9; cr[k] += out[2] / 9
                }
            }
            return Scene(w, h, y, cb, cr, faces, touch)
        }

        /**
         * Dov'è finito in [now] il punto [p] che in [before] si era toccato: si cerca lì attorno il pezzetto che somiglia di
         * più, così il soggetto scelto resta scelto anche se ci si muove.
         */
        fun follow(before: Scene, now: Scene, p: Pair<Float, Float>): Pair<Float, Float> {
            if (before.w != now.w || before.h != now.h) return p
            val r = 4
            val reach = 9
            val x = (p.first * now.w).toInt().coerceIn(0, now.w - 1)
            val y = (p.second * now.h).toInt().coerceIn(0, now.h - 1)
            var best = Float.MAX_VALUE
            var bx = 0
            var by = 0
            for (dy in -reach..reach) for (dx in -reach..reach) {
                if (x + dx !in 0 until now.w || y + dy !in 0 until now.h) continue
                var sum = 0f
                var n = 0
                for (j in -r..r) for (i in -r..r) {
                    val x0 = x + i; val y0 = y + j
                    val x1 = x0 + dx; val y1 = y0 + dy
                    if (x0 !in 0 until now.w || y0 !in 0 until now.h || x1 !in 0 until now.w || y1 !in 0 until now.h) continue
                    val a = y0 * now.w + x0
                    val b = y1 * now.w + x1
                    sum += abs(before.y[a] - now.y[b]) + 2 * abs(before.cb[a] - now.cb[b]) + 2 * abs(before.cr[a] - now.cr[b])
                    n++
                }
                // a parità, meglio fermo
                val cost = sum / max(1, n) + 0.0008f * hypot(dx.toFloat(), dy.toFloat())
                if (cost < best) { best = cost; bx = dx; by = dy }
            }
            return ((p.first * now.w + bx) / now.w).coerceIn(0f, 1f) to ((p.second * now.h + by) / now.h).coerceIn(0f, 1f)
        }
    }
}

/** Il ritaglio che un maestro propone: [crop] nell'immagine, [score] quanto rispetta la sua regola (da 0 a 1), [why] perché. */
class Proposal(val master: Master, val crop: Box, val score: Float, val why: String) {
    /** Per scegliere fra i maestri: la regola dei terzi va bene quasi sempre, le più particolari di rado. A parità vincono queste. */
    val rank get() = master.rank(score)
}

/**
 * I maestri: ognuno ha la sua regola (ispirata a come inquadrava), il verso del 4:3 (orizzontale, verticale o tutti e due) e le linee da disegnare sopra. [fit] dice da
 * 0 a 1 quanto un ritaglio la rispetta.
 */
enum class Master(val label: String, val rule: String, val tip: String, val shapes: List<Float>) {
    THIRDS("Regola dei terzi", "Il soggetto su un incrocio, l'orizzonte su una linea",
        "Lascia più spazio dalla parte verso cui il soggetto guarda o si muove.", listOf(4 / 3f, 3 / 4f)),
    BRESSON("Cartier-Bresson", "Sezione aurea e diagonali: l'immagine è un disegno",
        "Lui non ritagliava quasi mai: avvicinati finché la proposta riempie lo schermo, poi aspetta il momento.", listOf(4 / 3f, 3 / 4f)),
    ADAMS("Ansel Adams", "Il paesaggio: l'orizzonte non sta mai a metà",
        "Cielo bello, orizzonte basso; terra bella, orizzonte alto. Tieni tutto a fuoco.", listOf(4 / 3f)),
    FONTANA("Franco Fontana", "Il paesaggio ridotto a fasce di colore",
        "Togli più che puoi: cerca due o tre colori pieni, separati da linee pulite.", listOf(4 / 3f)),
    GHIRRI("Luigi Ghirri", "Di fronte, in asse, in equilibrio",
        "Mettiti proprio davanti e al centro, con le linee verticali dritte.", listOf(4 / 3f, 3 / 4f)),
    KENNA("Michael Kenna", "Poco soggetto, tanto vuoto attorno",
        "Cerca acqua, neve, nebbia o cielo: il vuoto fa parte della foto.", listOf(4 / 3f, 3 / 4f)),
    FANHO("Fan Ho", "Luce e ombra: una figura piccola in una lama di luce",
        "Esponi per la parte chiara e aspetta che qualcuno ci passi dentro.", listOf(4 / 3f, 3 / 4f)),
    MCCURRY("Steve McCurry", "Il ritratto: un occhio sulla linea di mezzo",
        "Metti a fuoco l'occhio più vicino e chiedi di guardare dritto in camera.", listOf(3 / 4f)),
    LEITER("Saul Leiter", "In verticale: un colore acceso in mezzo a masse scure o vuote",
        "Riprendi attraverso un vetro o dietro qualcosa: una parte può restare coperta.", listOf(3 / 4f)),
    BASILICO("Gabriele Basilico", "Le linee guida: strade e muri portano l'occhio in un punto",
        "Parti con una linea da un angolo in basso e controlla che non esca dalla foto.", listOf(4 / 3f, 3 / 4f)),
    KERTESZ("André Kertész", "Una cornice dentro la foto: una porta, un arco, dei rami",
        "Mettiti più indietro, al buio, e lascia che i bordi scuri chiudano la scena.", listOf(4 / 3f, 3 / 4f)),
    CAPA("Robert Capa", "Riempi la foto: se non è abbastanza buona non sei abbastanza vicino",
        "Fai ancora un passo avanti e togli dai bordi tutto quello che non serve.", listOf(4 / 3f, 3 / 4f)),
    GURSKY("Andreas Gursky", "La ripetizione: tante cose uguali riempiono tutta la foto",
        "Mettiti dritto davanti e non far vedere dove finisce: sembrerà infinito.", listOf(4 / 3f, 3 / 4f));

    /** Un ritaglio mentre lo si prova: i quadretti e dove cade il soggetto, da 0 a 1 dentro il ritaglio. */
    private class Cut(val s: Scene, val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
        val w = x1 - x0
        val h = y1 - y0
        val u = (s.point.first * s.w - x0) / w
        val v = (s.point.second * s.h - y0) / h
        /** Quanta parte del ritaglio prende il soggetto. */
        val size = s.subject.w * s.w * s.subject.h * s.h / (w * h).toFloat()
        val inside = part(s.subject)
        /** Il lato del ritaglio rispetto al più grande possibile in quel verso. Girare il telefono costa poco, ma qualcosa deve rendere. */
        val side = max(w / min(s.w.toFloat(), s.h * w / h.toFloat()), h / min(s.h.toFloat(), s.w * h / w.toFloat())).coerceAtMost(1f) *
            (if ((w > h) == (s.w > s.h)) 1f else 0.9f)

        fun part(b: Box): Float {
            val a = max(0f, min(b.r * s.w, x1.toFloat()) - max(b.l * s.w, x0.toFloat())) * max(0f, min(b.b * s.h, y1.toFloat()) - max(b.t * s.h, y0.toFloat()))
            return (a / max(1e-3f, b.w * s.w * b.h * s.h)).coerceIn(0f, 1f)
        }
        fun horizon() = (s.horizon.first * s.h - y0) / h
    }

    private fun fit(c: Cut): Float {
        val s = c.s
        val strong = s.horizon.second
        val at = c.horizon()
        val level = if (at in 0.04f..0.96f) strong else 0f
        fun cross(a: Float, tol: Float) = near(hypot(min(abs(c.u - a), abs(c.u - 1 + a)), min(abs(c.v - a), abs(c.v - 1 + a))), tol)
        return when (this) {
            THIRDS -> {
                val p = cross(1 / 3f, 0.09f) * (0.45f + 0.55f * s.clear) * band(c.size, 0.01f, 0.3f)
                val o = near(min(abs(at - 1 / 3f), abs(at - 2 / 3f)), 0.05f)
                p * (1 - 0.35f * level) + 0.35f * level * o
            }
            BRESSON -> {
                // i contorni lungo le diagonali, rispetto a quanti ce ne sono in giro
                var on = 0f
                val n = 24
                for (i in 0 until n) {
                    val a = (i + 0.5f) / n
                    for (x in floatArrayOf(a, 1 - a)) {
                        val i0 = (c.x0 + x * c.w).toInt().coerceIn(1, s.w - 2)
                        val j0 = (c.y0 + a * c.h).toInt().coerceIn(1, s.h - 2)
                        on += s.edges.mean(i0 - 1, j0 - 1, i0 + 2, j0 + 2)
                    }
                }
                val lines = ((on / (2 * n) / max(0.01f, s.edges.mean(c.x0, c.y0, c.x1, c.y1)) - 0.95f) / 0.6f).coerceIn(0f, 1f)
                val busy = (s.edges.mean(c.x0, c.y0, c.x1, c.y1) / 0.1f).coerceIn(0f, 1f)
                cross(0.382f, 0.08f) * (0.35f + 0.25f * s.clear + 0.4f * lines * busy) * band(c.size, 0.01f, 0.3f)
            }
            ADAMS -> {
                val o = near(min(abs(at - 0.3f), abs(at - 0.7f)), 0.06f)
                // lo spazio va alla parte che ha qualcosa da dire
                val cut = (s.horizon.first * s.h).roundToInt().coerceIn(c.y0 + 1, max(c.y0 + 1, c.y1 - 1))
                val sky = s.contrast(c.x0, c.y0, c.x1, cut)
                val land = s.contrast(c.x0, cut, c.x1, c.y1)
                val right = if ((at > 0.5f) == (sky > land * 0.9f)) 1f else 0.6f
                val tones = (s.contrast(c.x0, c.y0, c.x1, c.y1) / 0.2f).coerceIn(0.3f, 1f)
                (if (s.face != null) 0.2f else 1f) * ((level - 0.3f) / 0.5f).coerceIn(0f, 1f) * o * right * (0.6f + 0.4f * tones) * (0.35f + 0.65f * c.side)
            }
            FONTANA -> {
                // quanta differenza c'è fra una riga e l'altra rispetto a quella dentro la riga: 1 = fasce perfette
                var rows = 0f
                var all = 0f
                val my = s.light.mean(c.x0, c.y0, c.x1, c.y1)
                val mb = s.blue.mean(c.x0, c.y0, c.x1, c.y1)
                val mr = s.red.mean(c.x0, c.y0, c.x1, c.y1)
                for (j in c.y0 until c.y1) {
                    val dy = s.light.mean(c.x0, j, c.x1, j + 1) - my
                    val db = 2 * (s.blue.mean(c.x0, j, c.x1, j + 1) - mb)
                    val dr = 2 * (s.red.mean(c.x0, j, c.x1, j + 1) - mr)
                    rows += dy * dy + db * db + dr * dr
                    for (i in c.x0 until c.x1 step 3) {
                        val k = j * s.w + i
                        val ey = s.y[k] - my
                        val eb = 2 * (s.cb[k] - mb)
                        val er = 2 * (s.cr[k] - mr)
                        all += ey * ey + eb * eb + er * er
                    }
                }
                all /= (c.w + 2) / 3
                val bands = ((rows / max(1e-4f, all) - 0.55f) / 0.35f).coerceIn(0f, 1f)
                val lively = ((s.colour.mean(c.x0, c.y0, c.x1, c.y1) - 0.05f) / 0.09f).coerceIn(0f, 1f)
                val some = (rows / c.h / 0.006f).coerceIn(0f, 1f)
                (if (s.face != null) 0.3f else 1f) * bands * lively * some * (0.35f + 0.65f * c.side)
            }
            GHIRRI -> {
                var diff = 0f
                var across = 0f
                var n = 0
                val half = c.w / 2
                val step = max(1, half / 14)
                for (j in c.y0 + 1 until c.y1 - 1 step max(1, c.h / 20)) for (i in 1 until half - 1 step step) {
                    val a = j * s.w + c.x0 + i
                    val b = j * s.w + c.x1 - 1 - i
                    diff += abs(s.y[a] - s.y[b]) + 2 * abs(s.cb[a] - s.cb[b]) + 2 * abs(s.cr[a] - s.cr[b])
                    across += abs(s.y[a] - s.light.mean(c.x0, j, c.x1, j + 1))
                    n++
                }
                val spread = s.contrast(c.x0, c.y0, c.x1, c.y1)
                val same = (1 - diff / max(1, n) / max(0.02f, spread * 1.1f)).coerceIn(0f, 1f)
                // un muro vuoto o un orizzonte sono simmetrici ma non dicono niente: qualcosa deve cambiare anche da sinistra a destra
                val some = (s.edges.mean(c.x0, c.y0, c.x1, c.y1) / 0.07f).coerceIn(0f, 1f) * (spread / 0.1f).coerceIn(0f, 1f) *
                    (across / max(1, n) / 0.05f).coerceIn(0f, 1f)
                sqrt(same) * some * (0.6f + 0.4f * near(c.u - 0.5f, 0.1f)) * (0.25f + 0.75f * c.side)
            }
            KENNA -> {
                val total = s.edges.mean(c.x0, c.y0, c.x1, c.y1)
                val calm = (1 - (total - 0.035f) / 0.075f).coerceIn(0f, 1f)
                val spot = max(cross(1 / 3f, 0.11f), 0.9f * near(c.u - 0.5f, 0.07f) * near(min(abs(c.v - 1 / 3f), abs(c.v - 2 / 3f)), 0.1f))
                calm * s.clear * spot * band(c.size, 0.003f, 0.07f)
            }
            FANHO -> {
                val deep = s.dark.mean(c.x0, c.y0, c.x1, c.y1)
                val hard = ((s.contrast(c.x0, c.y0, c.x1, c.y1) - 0.13f) / 0.12f).coerceIn(0f, 1f)
                val low = near(min(hypot(c.u - 1 / 3f, c.v - 2 / 3f), hypot(c.u - 2 / 3f, c.v - 2 / 3f)), 0.14f)
                band(deep, 0.42f, 0.8f) * hard * (0.35f + 0.65f * low) * band(c.size, 0.004f, 0.16f)
            }
            MCCURRY -> {
                val f = s.face ?: return 0f
                val eyes = (f.cy - f.h * 0.1f) * s.h
                val v = (eyes - c.y0) / c.h
                val eye = f.w * 0.19f * s.w
                val middle = f.cx * s.w
                val off = min(abs((middle - eye - c.x0) / c.w - 0.5f), abs((middle + eye - c.x0) / c.w - 0.5f))
                val tall = c.h / (f.h * s.h)
                near(v - 0.36f, 0.06f) * near(off, 0.035f) * band(tall, 2f, 3.4f)
            }
            LEITER -> {
                val x0 = (s.subject.l * s.w).toInt().coerceIn(0, s.w - 1)
                val y0 = (s.subject.t * s.h).toInt().coerceIn(0, s.h - 1)
                val x1 = (s.subject.r * s.w).roundToInt().coerceIn(x0 + 1, s.w)
                val y1 = (s.subject.b * s.h).roundToInt().coerceIn(y0 + 1, s.h)
                val accent = ((s.colour.mean(x0, y0, x1, y1) - 1.3f * s.colour.mean(c.x0, c.y0, c.x1, c.y1)) / 0.07f).coerceIn(0f, 1f)
                val aside = near(min(abs(c.u - 0.25f), abs(c.u - 0.75f)), 0.1f) * near(min(abs(c.v - 0.25f), abs(c.v - 0.72f)), 0.14f)
                val calm = (1 - (s.edges.mean(c.x0, c.y0, c.x1, c.y1) - 0.05f) / 0.08f).coerceIn(0.2f, 1f)
                accent * s.clear * aside * calm * band(c.size, 0.008f, 0.16f)
            }
            BASILICO -> {
                val (lx, ly, strong) = s.lead
                val u = (lx * s.w - c.x0) / c.w
                val v = (ly * s.h - c.y0) / c.h
                val across = max(near(u - 0.5f, 0.06f), near(min(abs(u - 1 / 3f), abs(u - 2 / 3f)), 0.06f))
                val up = near(min(abs(v - 1 / 3f), abs(v - 0.5f)), 0.08f)
                (if (s.face != null) 0.3f else 1f) * strong * (0.3f + 0.7f * across * up) * (0.5f + 0.5f * c.side)
            }
            KERTESZ -> {
                // i bordi scuri e quieti, la parte in mezzo chiara e piena di cose: bastano tre lati, come in una porta
                val a = max(2, c.w / 7)
                val b = max(2, c.h / 7)
                val middle = s.dark.mean(c.x0 + 2 * a, c.y0 + 2 * b, c.x1 - 2 * a, c.y1 - 2 * b)
                val sides = floatArrayOf(s.dark.mean(c.x0, c.y0, c.x0 + a, c.y1), s.dark.mean(c.x1 - a, c.y0, c.x1, c.y1),
                    s.dark.mean(c.x0, c.y0, c.x1, c.y0 + b), s.dark.mean(c.x0, c.y1 - b, c.x1, c.y1))
                sides.sort()
                val closed = ((sides[1] - 0.35f) / 0.25f).coerceIn(0f, 1f) * ((0.4f - middle) / 0.2f).coerceIn(0f, 1f)
                val some = (s.edges.mean(c.x0 + 2 * a, c.y0 + 2 * b, c.x1 - 2 * a, c.y1 - 2 * b) / 0.07f).coerceIn(0f, 1f)
                // un bordo pieno di dettagli non fa da cornice
                val ring = (s.edges.total(c.x0, c.y0, c.x1, c.y1) - s.edges.total(c.x0 + a, c.y0 + b, c.x1 - a, c.y1 - b)).toFloat() / (c.w * c.h - (c.w - 2 * a) * (c.h - 2 * b))
                closed * (0.4f + 0.6f * some) * (1 - (ring - 0.07f) / 0.08f).coerceIn(0f, 1f) * (0.25f + 0.75f * c.side)
            }
            CAPA -> band(c.size, 0.34f, 0.62f).let { it * it } * s.clear * near(c.u - 0.5f, 0.13f) * near(c.v - 0.48f, 0.15f)
            GURSKY -> {
                // tutti i sedici quadri devono essere pieni allo stesso modo
                val full = FloatArray(16) { n ->
                    s.edges.mean(c.x0 + n % 4 * c.w / 4, c.y0 + n / 4 * c.h / 4, c.x0 + (n % 4 + 1) * c.w / 4, c.y0 + (n / 4 + 1) * c.h / 4)
                }
                val m = full.average().toFloat()
                val uneven = sqrt(full.sumOf { ((it - m) * (it - m)).toDouble() }.toFloat() / 16) / max(1e-3f, m)
                (if (s.face != null) 0.2f else 1f) * s.rhythm * (1 - (uneven - 0.2f) / 0.5f).coerceIn(0f, 1f) * (m / 0.08f).coerceIn(0f, 1f) * (0.4f + 0.6f * c.side)
            }
        }.coerceIn(0f, 1f)
    }

    /** Il voto di un ritaglio: la regola, più quello che vale per tutti (non tagliare il soggetto né i volti, non buttare via troppo). */
    private fun score(c: Cut): Float {
        val rule = fit(c)
        if (rule <= 0.02f) return 0f
        val s = c.s
        // fasce, simmetrie e paesaggi non hanno un soggetto da tenere intero
        val needs = when (this) { FONTANA, GURSKY -> 0.15f; ADAMS, BASILICO -> 0.35f; GHIRRI, KERTESZ -> 0.7f; else -> 1f }
        var v = 0.75f * rule + 0.1f * s.pulls.total(c.x0, c.y0, c.x1, c.y1).toFloat() + 0.15f * c.side
        v -= 0.9f * (1 - c.inside) * needs * max(0.3f, s.clear)
        for (f in s.faces) if (c.part(f) in 0.04f..0.97f) v -= 0.3f
        // sul bordo non deve restare a metà qualcosa che attira l'occhio
        val inner = s.pulls.total(c.x0, c.y0, c.x1, c.y1)
        val core = s.pulls.total(c.x0 + 2, c.y0 + 2, c.x1 - 2, c.y1 - 2)
        v -= (0.5f * (inner - core).toFloat()).coerceAtMost(0.12f)
        return v.coerceIn(0f, 1f)
    }

    /** Il voto [score] di questo maestro, per il confronto con gli altri. */
    fun rank(score: Float) = score + when (this) { THIRDS -> -0.08f; KENNA, LEITER, MCCURRY, BASILICO, KERTESZ -> if (score > 0.3f) 0.08f else 0f; else -> 0f }

    /** Il voto di [crop] in questa scena. */
    fun score(s: Scene, crop: Box): Float {
        val x0 = (crop.l * s.w).roundToInt().coerceIn(0, s.w - 8)
        val y0 = (crop.t * s.h).roundToInt().coerceIn(0, s.h - 8)
        return score(Cut(s, x0, y0, (crop.r * s.w).roundToInt().coerceIn(x0 + 8, s.w), (crop.b * s.h).roundToInt().coerceIn(y0 + 8, s.h)))
    }

    /** Il ritaglio migliore secondo questo maestro. */
    fun propose(s: Scene): Proposal {
        var best: Cut? = null
        var top = -1f
        fun consider(x: Int, y: Int, w: Int, h: Int) {
            if (x < 0 || y < 0 || x + w > s.w || y + h > s.h) return
            val c = Cut(s, x, y, x + w, y + h)
            val v = score(c)
            if (v > top) { top = v; best = c }
        }
        for (shape in shapes) for (scale in SCALES) {
            val w = (min(s.w.toFloat(), s.h * shape) * scale).toInt()
            val h = (w / shape).roundToInt().coerceAtMost(s.h)
            for (y in 0..s.h - h step 3) for (x in 0..s.w - w step 3) consider(x, y, w, h)
        }
        // e poi più fine, lì attorno
        val b = best!!
        for (dy in -2..2) for (dx in -2..2) consider(b.x0 + dx, b.y0 + dy, b.w, b.h)
        val c = best!!
        return Proposal(this, Box(c.x0.toFloat() / s.w, c.y0.toFloat() / s.h, c.x1.toFloat() / s.w, c.y1.toFloat() / s.h).exact(s.w / s.h.toFloat()), top, why(c))
    }

    /** Perché proprio quel ritaglio, con parole semplici. */
    private fun why(c: Cut): String {
        val what = if (c.s.face != null) "Gli occhi cadono" else "Il soggetto cade"
        val corner = (if (c.v < 0.5f) "in alto" else "in basso") + (if (c.u < 0.5f) " a sinistra" else " a destra")
        val level = c.s.horizon.second > 0.4f && c.horizon() in 0.1f..0.9f
        val sky = if (c.horizon() > 0.5f) "basso: il cielo prende due terzi" else "alto: la terra prende due terzi"
        return when (this) {
            THIRDS -> "$what sull'incrocio $corner" +
                if (level && min(abs(c.horizon() - 1 / 3f), abs(c.horizon() - 2 / 3f)) < 0.06f) " e l'orizzonte su una linea." else "."
            BRESSON -> "$what sul punto aureo $corner, e le linee seguono le diagonali."
            ADAMS -> if (c.s.horizon.second > 0.25f) "L'orizzonte è $sky." else "Qui non vedo un orizzonte netto."
            FONTANA -> "Restano solo le fasce di colore, una sopra l'altra."
            GHIRRI -> "Le due metà si rispondono: l'asse è in mezzo."
            KENNA -> "Il soggetto è piccolo $corner, e attorno c'è respiro."
            FANHO -> "Il buio incornicia la parte chiara, $corner."
            MCCURRY -> if (c.s.face != null) "Un occhio è proprio sulla linea di mezzo, a un terzo dall'alto." else "Serve un volto: inquadra una persona."
            LEITER -> "L'accento di colore sta di lato, $corner, e il resto fa da sipario."
            BASILICO -> if (c.s.lead.third > 0.25f) "Le linee portano l'occhio verso lo stesso punto." else "Qui non vedo linee che portano in un punto."
            KERTESZ -> "I bordi scuri fanno da cornice alla parte chiara."
            CAPA -> "Il soggetto riempie la foto: niente lo distrae."
            GURSKY -> if (c.s.rhythm > 0.25f) "Le forme si ripetono da un bordo all'altro." else "Qui non vedo niente che si ripete."
        }
    }

    /** Le linee della regola dentro il ritaglio, ognuna da un punto a un altro (da 0 a 1). */
    fun lines(): List<FloatArray> {
        fun v(x: Float) = floatArrayOf(x, 0f, x, 1f)
        fun o(y: Float) = floatArrayOf(0f, y, 1f, y)
        return when (this) {
            THIRDS, LEITER -> listOf(v(1 / 3f), v(2 / 3f), o(1 / 3f), o(2 / 3f))
            BRESSON -> listOf(v(0.382f), v(0.618f), o(0.382f), o(0.618f), floatArrayOf(0f, 0f, 1f, 1f), floatArrayOf(0f, 1f, 1f, 0f))
            ADAMS -> listOf(o(0.3f), o(0.7f))
            FONTANA -> listOf(o(1 / 3f), o(2 / 3f))
            GHIRRI -> listOf(v(0.5f), o(0.5f))
            KENNA -> listOf(v(1 / 3f), v(2 / 3f), o(1 / 3f), o(2 / 3f))
            FANHO -> listOf(floatArrayOf(0f, 1f, 1f, 0f), o(2 / 3f))
            MCCURRY -> listOf(v(0.5f), o(0.36f))
            BASILICO -> listOf(floatArrayOf(0f, 1f, 0.5f, 0.4f), floatArrayOf(1f, 1f, 0.5f, 0.4f))
            KERTESZ -> listOf(v(1 / 7f), v(6 / 7f), o(1 / 7f), o(6 / 7f))
            CAPA -> listOf(v(0.5f), o(0.5f))
            GURSKY -> listOf(v(0.25f), v(0.5f), v(0.75f), o(0.25f), o(0.5f), o(0.75f))
        }
    }

    companion object {
        private val SCALES = floatArrayOf(1f, 0.9f, 0.8f, 0.71f, 0.63f, 0.56f, 0.5f)
        private fun near(d: Float, tol: Float): Float = exp(-(d / tol) * (d / tol) / 2)
        /** 1 fra [a] e [b], e cala morbido fuori. */
        private fun band(x: Float, a: Float, b: Float): Float = when {
            x < a -> (x / a).coerceIn(0f, 1f)
            x > b -> exp(-((x - b) / b) * ((x - b) / b) * 1.5f)
            else -> 1f
        }
        /** Le proposte di tutti, dalla migliore. */
        fun all(s: Scene): List<Proposal> = entries.map { it.propose(s) }.sortedByDescending { it.rank }
    }
}
