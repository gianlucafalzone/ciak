package app.ciak

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Una parte della scena che resta attaccata alle cose inquadrate mentre il telefono si muove. */
private class Anchor(private val first: Gray, private val crop: Box) {
    // se lì è tutto liscio ci si aggancia a tutta la scena; se è liscia anche quella non c'è niente da seguire
    private val region: Box? = listOf(crop, ALL).firstOrNull { Follower(first, it).holds }
    private val follower = region?.let { Follower(first, it) }

    /** Dov'è adesso, o null se non si trova più. */
    fun step(g: Gray): Box? {
        val r = region ?: return crop
        val f = follower!!
        f.step(g)
        return if (f.lost) null else moved(crop, r, f.now)
    }

    companion object {
        val ALL = Box(0.1f, 0.1f, 0.9f, 0.9f)
        /** Il riquadro [b] spostato e ingrandito come [from] che è diventato [to]. */
        fun moved(b: Box, from: Box, to: Box): Box {
            val kx = to.w / from.w
            val ky = to.h / from.h
            return Box(to.cx + (b.l - from.cx) * kx, to.cy + (b.t - from.cy) * ky, to.cx + (b.r - from.cx) * kx, to.cy + (b.b - from.cy) * ky)
        }
    }
}

/**
 * Sceglie la proposta con calma. Prima studia: per un paio di secondi raccoglie il parere di tutti i maestri, rimettendo ogni
 * lettura al suo posto anche se la mano si muove, e fa la media (contano di più le letture a telefono fermo). Poi decide e la tiene:
 * la cornice resta attaccata alla scena. Si cambia solo se quella parte esce dall'inquadratura, o se per diversi secondi
 * un'altra è molto migliore. [fixed] è il maestro scelto a mano, null se sceglie l'app.
 */
class Chooser(@Volatile var fixed: Master? = null) {
    /** Il parere di un maestro in una lettura: [crop] si sposta con la scena. */
    private class Vote(val master: Master, var crop: Box, val score: Float, val rank: Float, val why: String)
    /** Una lettura: quando, quanto conta, i pareri e quanto valeva lì la proposta tenuta. */
    private class Look(val at: Long, val weight: Float, val votes: List<Vote>, val held: Float?)

    private val looks = ArrayDeque<Look>()
    private var anchor: Anchor? = null
    private var spot = Anchor.ALL
    private var seen: Scene? = null
    /** L'ultima lettura in cui la proposta tenuta si vedeva. */
    private var there: Scene? = null
    private var last = 0L
    /** Quanta strada ha fatto l'inquadratura dall'ultima lettura. */
    private var path = 0f
    private var began = 0L
    private var away = 0L
    private var size = 0f
    /** Larghezza / altezza dell'immagine. */
    private var screen = 4 / 3f
    private var style: Master? = null
    @Volatile private var fresh = false

    /** La proposta decisa, o null mentre studia la scena. */
    @Volatile var now: Proposal? = null
        private set
    /** Il parere medio di ogni maestro, dal migliore. */
    @Volatile var all: List<Proposal> = emptyList()
        private set
    /** A che punto è lo studio, da 0 a 1. */
    @Volatile var progress = 0f
        private set
    /** La proposta c'è ma adesso non si vede: il telefono è andato altrove. */
    @Volatile var gone = false
        private set

    /** Il momento buono: la regola è rispettata e la parte scelta è tutta dentro. */
    val ready get() = !gone && (now?.let { it.score >= GOOD && inside(it.crop) > 0.97f } ?: false)

    /** Da capo: è cambiato quello che interessa (si è toccato un soggetto). */
    fun again() { fresh = true }

    private fun clear() {
        looks.clear(); anchor = null; now = null; progress = 0f; away = 0L; gone = false
    }

    /** Una lettura completa: la scena [s], la stessa in bianco e nero [g], il momento [t] in millesimi. */
    fun look(s: Scene, g: Gray, t: Long): Proposal? {
        if (fresh) { fresh = false; style = null; clear() }
        // girato il telefono l'immagine è un'altra
        if (seen != null && seen!!.w != s.w) clear()
        screen = s.w / s.h.toFloat()
        val held = now
        if (held != null && fixed != null && fixed != held.master) { now = null; anchor = null; away = 0L; gone = false; began = t }
        if (now != null) step(g, t, s) else study(s, g, t)
        val mine = Master.all(s)
        val drift = if (looks.isEmpty()) 1f else path * 160f / max(60L, t - last)
        path = 0f
        val weight = max(0.12f, exp(-(drift / 0.035f) * (drift / 0.035f)))
        last = t
        seen = s
        if (!gone) looks += Look(t, weight, mine.map { Vote(it.master, it.crop, it.score, it.rank, it.why) }, now?.let { worth(s, it) })
        while (looks.isNotEmpty() && t - looks.first().at > MEMORY) looks.removeFirst()
        all = Master.entries.mapNotNull { average(it, looks) }.map { it.second }.sortedByDescending { it.rank }
        if (now == null) decide(s, g, t) else challenge(g, t)
        return now
    }

    /** Quanto vale adesso la proposta tenuta. Se il telefono perde il volto per un attimo il ritratto resta un ritratto. */
    private fun worth(s: Scene, p: Proposal): Float =
        p.master.rank(if (p.master == Master.MCCURRY && s.face == null) p.score else p.master.score(s, p.crop))

    /** Fra una lettura e l'altra: la cornice segue la scena. */
    fun follow(g: Gray, t: Long): Proposal? {
        if (now != null && !fresh) step(g, t, null)
        return now
    }

    /** I pareri già raccolti si spostano con la scena. */
    private fun carry(from: Box, to: Box) {
        path += hypot(to.cx - from.cx, to.cy - from.cy) + abs(to.w - from.w)
        for (l in looks) for (v in l.votes) v.crop = Anchor.moved(v.crop, from, to)
    }

    private fun study(s: Scene, g: Gray, t: Long) {
        val a = anchor
        if (a == null) { start(g, t); return }
        val at = a.step(g)
        if (at == null) {
            // in una scena quasi liscia perdersi non vuol dire essersi mossi
            if (!alike(seen, s)) looks.clear()
            start(g, t)
            return
        }
        carry(spot, at)
        spot = at
        if (hypot(at.cx - 0.5f, at.cy - 0.5f) > 0.2f || at.w !in 0.6f..1.05f) { anchor = Anchor(g, Anchor.ALL); spot = Anchor.ALL }
    }

    private fun start(g: Gray, t: Long) {
        anchor = Anchor(g, Anchor.ALL)
        spot = Anchor.ALL
        if (looks.isEmpty()) began = t
    }

    /** La proposta decisa segue la scena; se resta fuori per un po' si ricomincia a studiare. */
    private fun step(g: Gray, t: Long, s: Scene?) {
        val p = now ?: return
        var at = anchor?.step(g)
        if (at == null && s != null && alike(there, s)) { at = p.crop; anchor = Anchor(g, at) }
        if (at != null) {
            carry(spot, at)
            spot = at
            now = Proposal(p.master, at, p.score, p.why)
        }
        gone = at == null
        if (at != null && s != null) there = s
        val out = at == null || inside(at) < 0.8f || at.w * at.h < size * 0.3f
        if (!out) away = 0L
        else if (away == 0L) away = t
        else if (t - away > AWAY) { clear(); began = t }
    }

    private fun decide(s: Scene, g: Gray, t: Long) {
        // col dito il soggetto è già detto: basta meno
        val need = if (s.touch != null) 3.5f else ENOUGH
        val sum = looks.sumOf { it.weight.toDouble() }.toFloat()
        val long = t - began
        progress = min(1f, max(sum / need, long / LATEST.toFloat()))
        if (looks.size < 4 || sum < need && long < LATEST) return
        // a pari merito si resta nello stile di prima: muoversi non deve cambiare fotografo
        val best = best(looks, style) ?: return
        hold(best.second, g, t)
        there = s
    }

    /** Un'altra proposta deve essere molto migliore, a lungo e col telefono quasi fermo. */
    private fun challenge(g: Gray, t: Long) {
        val p = now ?: return
        if (gone || t - began < PATIENCE) return
        val since = looks.filter { it.held != null && it.at >= began }
        val sum = since.sumOf { it.weight.toDouble() }
        if (since.size < 5 || sum < since.size * 0.4) return
        val mine = (since.sumOf { it.held!! * it.weight.toDouble() } / sum).toFloat()
        val best = best(since, p.master) ?: return
        if (best.first > mine + MARGIN && (best.second.master != p.master || same(best.second.crop, p.crop) < 0.6f)) hold(best.second, g, t)
    }

    private fun hold(p: Proposal, g: Gray, t: Long) {
        now = p
        style = p.master
        anchor = Anchor(g, p.crop)
        spot = p.crop
        size = p.crop.w * p.crop.h
        began = t
        away = 0L
        gone = false
        progress = 1f
        // la prossima sfida si gioca solo sulle letture da qui in poi
        val keep = looks.lastOrNull()
        looks.clear()
        keep?.let { looks += it }
    }

    private fun best(from: Collection<Look>, favourite: Master?): Pair<Float, Proposal>? =
        (fixed?.let { listOf(it) } ?: Master.entries).mapNotNull { average(it, from) }
            .maxByOrNull { it.first + if (it.second.master == favourite) 0.08f else 0f }

    /**
     * Il parere medio di [m]: il voto medio, un po' meglio se le letture vanno d'accordo, e il ritaglio su cui concordano di più (la
     * media di quelli vicini, non di tutti: a metà fra due idee buone non c'è un'idea buona).
     */
    private fun average(m: Master, from: Collection<Look>): Pair<Float, Proposal>? {
        val all = from.mapNotNull { l -> l.votes.first { it.master == m }.takeIf { inside(it.crop) > 0.9f }?.let { it to l.weight } }
        val total = from.sumOf { it.weight.toDouble() }.toFloat()
        if (all.isEmpty() || total <= 0f) return null
        var centre = all[0].first
        var top = -1f
        for ((a, _) in all) {
            var v = 0f
            for ((b, w) in all) v += w * (0.1f + b.score) * same(a.crop, b.crop)
            if (v > top) { top = v; centre = a }
        }
        var agree = 0f; var rank = 0f; var score = 0f
        var n = 0f; var x = 0f; var y = 0f; var lw = 0f; var lh = 0f
        for ((b, w) in all) {
            val close = same(centre.crop, b.crop)
            agree += w * close; rank += w * b.rank; score += w * b.score
            if (close < 0.7f || abs(ln(b.crop.w / b.crop.h / (centre.crop.w / centre.crop.h))) > 0.06f) continue
            val k = w * (0.1f + b.score)
            n += k; x += k * b.crop.cx; y += k * b.crop.cy; lw += k * ln(b.crop.w); lh += k * ln(b.crop.h)
        }
        val w = min(1f, exp(lw / n))
        val h = min(1f, exp(lh / n))
        val cx = (x / n).coerceIn(w / 2, 1 - w / 2)
        val cy = (y / n).coerceIn(h / 2, 1 - h / 2)
        // le letture in cui la sua parte era fuori valgono zero
        return rank / total + 0.15f * (agree / total - 0.7f) to
            Proposal(m, Box(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2).exact(screen), score / total, centre.why)
    }

    companion object {
        /** Da qui in su la regola è rispettata bene. */
        const val GOOD = 0.6f
        /** Quante letture a telefono fermo servono per decidere, e il tempo massimo (ms). */
        private const val ENOUGH = 11f
        private const val LATEST = 4000L
        /** Quanto indietro si ricorda (ms). */
        private const val MEMORY = 7000L
        /** Dopo quanto che è fuori la proposta si lascia (ms). */
        private const val AWAY = 1500L
        /** Da quanto si tiene una proposta prima di poterla cambiare (ms), e di quanto l'altra deve essere migliore. */
        private const val PATIENCE = 6000L
        private const val MARGIN = 0.18f

        /** I maestri che guardano tutta la scena, non un soggetto da tenere intero. */
        private val LOOSE = setOf(Master.FONTANA, Master.ADAMS, Master.GHIRRI, Master.BASILICO, Master.KERTESZ, Master.GURSKY)

        /** Quanta parte di [b] si vede. */
        private fun inside(b: Box) = max(0f, min(1f, b.r) - max(0f, b.l)) * max(0f, min(1f, b.b) - max(0f, b.t)) / max(1e-4f, b.w * b.h)

        /** Quanto due riquadri coincidono, da 0 a 1. */
        private fun same(a: Box, b: Box): Float {
            val both = max(0f, min(a.r, b.r) - max(a.l, b.l)) * max(0f, min(a.b, b.b) - max(a.t, b.t))
            return both / (a.w * a.h + b.w * b.h - both)
        }

        /** Le due letture si somigliano punto per punto. */
        private fun alike(a: Scene?, b: Scene): Boolean {
            if (a == null || a.w != b.w || a.h != b.h) return false
            var d = 0f
            for (k in a.y.indices) d += abs(a.y[k] - b.y[k]) + 2 * abs(a.cb[k] - b.cb[k]) + 2 * abs(a.cr[k] - b.cr[k])
            return d / a.y.size < 0.045f
        }

        /** Cosa non va, o null. [tilt] sono i gradi di cui pende il telefono (più = a destra). */
        fun hint(s: Scene, p: Proposal, tilt: Float?): String? {
            val sub = s.subject
            val edge = 0.012f
            return when {
                tilt != null && abs(tilt) in 1.5f..15f -> "Raddrizza il telefono: pende di ${abs(tilt).roundToInt()}° a ${if (tilt > 0) "destra" else "sinistra"}"
                p.master == Master.MCCURRY && s.face == null -> "Serve un volto: inquadra una persona"
                p.score < 0.25f -> when (p.master) {
                    Master.ADAMS -> "Cerca un paesaggio con l'orizzonte"
                    Master.FONTANA -> "Cerca due o tre fasce di colore pulite"
                    Master.GHIRRI -> "Mettiti proprio di fronte, in asse"
                    Master.FANHO -> "Cerca un posto con ombre scure e una parte chiara"
                    Master.KENNA -> "Cerca un soggetto piccolo con tanto vuoto attorno"
                    Master.BASILICO -> "Cerca una strada, un muro o una scala che va lontano"
                    Master.KERTESZ -> "Cerca una porta, un arco o dei rami da usare come cornice"
                    Master.CAPA -> "Avvicinati: il soggetto deve riempire la foto"
                    Master.GURSKY -> "Cerca tante cose uguali in fila: finestre, sedie, scaffali"
                    Master.LEITER -> "Cerca un colore acceso in mezzo a toni spenti"
                    else -> "Cerca un soggetto che stacchi dal resto"
                }
                s.clear < 0.35f || p.master in LOOSE -> null
                sub.w > 0.8f || sub.h > 0.85f -> "Fai un passo indietro: il soggetto riempie tutto"
                sub.l < edge -> "Sposta l'inquadratura a sinistra: il soggetto è tagliato"
                sub.r > 1 - edge -> "Sposta l'inquadratura a destra: il soggetto è tagliato"
                sub.t < edge -> "Alza l'inquadratura: il soggetto è tagliato"
                sub.b > 1 - edge -> "Abbassa l'inquadratura: il soggetto è tagliato"
                else -> null
            }
        }

        /** La proposta va già bene: come averla più grande, o null. */
        fun better(s: Scene, p: Proposal): String? {
            val w = p.crop.w * s.w
            val h = p.crop.h * s.h
            return when {
                s.h > s.w && w > h * 1.1f -> "Qui rende di più in orizzontale: gira il telefono"
                s.w > s.h && h > w * 1.1f -> "Qui rende di più in verticale: gira il telefono"
                p.crop.w * p.crop.h < 0.34f -> "Avvicinati: così non butti via metà della foto"
                else -> null
            }
        }
    }
}
