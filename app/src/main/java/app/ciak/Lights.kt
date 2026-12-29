package app.ciak

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Le lampade vere, coi dati di Aputure e amaran: quanti lux fanno a un metro al 100% ([lux]), di che bianco sono
 * ([kelvin]), se fanno i colori, quanto è grande quello che fa luce ([size], il raggio in metri: più è grande e vicino,
 * più le ombre sono morbide). [beam]: quanto è largo il fascio (gradi, dove la luce è la metà che al centro); [spot]:
 * con la lente tutta stretta, se si può stringere. [boxed] e [boxSize]: col softbox. [gridLux]: col softbox e la griglia
 * (amaran non dà i lux: è una stima, la griglia ne ferma circa tre su dieci anche al centro).
 */
enum class Lamp(val label: String, val short: String, val lux: Double, val kelvin: IntRange, val colors: Boolean, val size: Double,
                val beam: IntRange, val spot: Double? = null, val boxed: Double? = null, val boxSize: Double = 0.0, val about: String, val key: Boolean = false, val gridLux: Double? = null) {
    // il softbox della 60d non ha un dato di Aputure: si conta come quello della P60x, che lascia un quinto della luce
    LS60D("Aputure LS 60d", "LS 60d", 9014.0, 5600..5600, false, 0.045, 15..45, 54300.0, 1800.0, 0.28,
        "Luce principale. La più potente, solo bianca da giorno. Davanti ha la lente: stringe o allarga il fascio. Nuda fa ombre nette; col softbox diventa morbida.", key = true),
    P60X("amaran P60x", "P60x", 5070.0, 3200..6500, false, 0.12, 45..45, boxed = 1023.0, boxSize = 0.2,
        about = "Luce principale. Un pannello, dal bianco caldo al freddo. Col softbox è già una bella luce per il viso; con la griglia va quasi solo dove la punti.", key = true, gridLux = 720.0),
    ALMC("Aputure AL-MC", "AL-MC", 100.0, 3200..6500, true, 0.04, 120..120,
        about = "Luce d'effetto, piccola e a colori. È troppo debole per fare la principale: va bene vicina, dietro il soggetto o per colorare lo sfondo."),
    PT1C("amaran PT1c", "PT1c", 95.0, 2700..10000, true, 0.13, 120..120,
        about = "Luce d'effetto, un tubo di 30 cm a colori. È troppo debole per fare la principale: tienila vicina, per il bordo dei capelli o per un tocco di colore.");

    /** La lente si può regolare: c'è un fascio stretto e uno largo. */
    val lens get() = spot != null

    /**
     * I lux a un metro, al centro del fascio, al 100%. Con la lente, fra il largo ([lux]) e lo stretto ([spot]) la luce
     * cresce man mano che il fascio si stringe.
     */
    fun luxFor(angle: Int, box: Boolean): Double = when {
        box && boxed != null -> boxed
        spot == null -> lux
        else -> spot * (angle.coerceIn(beam).toDouble() / beam.first).pow(-ln(spot / lux) / ln(beam.last.toDouble() / beam.first))
    }
}

/**
 * Una lampada messa sul set. [az]: da che parte sta (gradi: 0 dalla parte della camera, 90 a destra di chi guarda, 180
 * dietro il soggetto); [dist] e [up]: quanto è lontana in piano e quanto più su (o giù) del soggetto, in metri; [power] in
 * percento; [beam] il fascio scelto con la lente (gradi); [hue] il colore (gradi), o null se fa luce bianca ([kelvin]), [sat] quanto è pieno (percento); [wall]: punta lo sfondo, non il soggetto.
 */
data class Placed(val lamp: Lamp, val on: Boolean = true, val az: Double = 0.0, val dist: Double = 1.2, val up: Double = 0.4, val power: Int = 100,
                 val kelvin: Int = 5600, val hue: Int? = null, val box: Boolean = false, val beam: Int = lamp.beam.last, val wall: Boolean = false, val sat: Int = 100,
                  /** La griglia sul softbox: conta solo col softbox ([box]). */
                  val grid: Boolean = false,
                  /** Quanto si stringe lo spot sullo sfondo (percento, 0 = il fascio com'è): conta solo se punta lo sfondo. */
                  val focus: Int = 0) {
    val x get() = sin(Math.toRadians(az)) * dist
    /** Verso lo sfondo; meno di zero dalla parte della camera. */
    val y get() = -cos(Math.toRadians(az)) * dist
    val far get() = hypot(dist, up)
    val el get() = Math.toDegrees(atan2(up, dist))
    /** I lux a un metro, con la potenza scelta. */
    val strength get() = (if (gridded) lamp.gridLux!! else lamp.luxFor(beam, box)) * power / 100
    /** La griglia è montata. */
    val gridded get() = grid && box && lamp.gridLux != null
    /** Quanto è largo il fascio che esce davvero (gradi): con la griglia stretto, col solo softbox largo. */
    val cone get() = if (gridded) GRID_BEAM else if (box && lamp.boxed != null) SOFT_BEAM else beam
    /** Quanto è largo l'alone sullo sfondo (gradi): con lo spot si stringe, come con un cono davanti alla lampada. */
    val wallCone get() = cone + (minOf(cone, SPOT_BEAM) - cone) * focus / 100.0
    /** Quanto è svelto a scurire l'alone fuori dal centro: 2 è la gaussiana, di più scurisce prima. */
    val edge get() = 2.0 + focus / 100.0
    /** Il fascio è di quelli che si stringono: la lente, o la griglia. */
    val spot get() = gridded || (lamp.lens && !box)
    /** I lux che arrivano sul soggetto. */
    val lux get() = if (!on || wall) 0.0 else strength / (far * far)
    /** Mezzo angolo di quello che fa luce visto dal soggetto (gradi): piccolo vuol dire ombre nette. */
    val spread get() = Math.toDegrees(atan((if (box && lamp.boxed != null) lamp.boxSize else lamp.size) / far))

    /** Sta dietro il soggetto. */
    val behind get() = abs(az) > 115

    /** Che lavoro fa: dalla posizione. */
    val role get() = when {
        wall -> "Sullo sfondo"
        behind -> "Controluce"
        abs(az) > 65 -> "Di lato"
        else -> "Davanti"
    }

    /** Al posto ([x], [y]) in metri, senza finire sul soggetto né oltre lo sfondo. */
    fun at(x: Double, y: Double): Placed {
        val by = y.coerceIn(-MAX, Stage.WALL - 0.2)
        val d = hypot(x, by).coerceIn(MIN, MAX)
        val a = Math.toDegrees(atan2(x, -by))
        // la distanza stretta al massimo può solo avvicinare: lo sfondo resta libero
        return copy(az = a, dist = d)
    }

    fun text() = listOf(lamp.name, on, az.roundToInt(), "%.2f".format(java.util.Locale.ROOT, dist), "%.2f".format(java.util.Locale.ROOT, up), power, kelvin,
        hue ?: -1, box, beam, wall, sat, grid, focus).joinToString(",")

    companion object {
        const val MIN = 0.35
        const val MAX = 2.4
        /** La griglia della P60x è da 45°: a metà luce il fascio è un po' più stretto. */
        const val GRID_BEAM = 40
        /** Con lo spot tutto stretto l'alone è largo così: resta visibile attorno alla testa. */
        const val SPOT_BEAM = 22
        /** Il softbox sparge la luce tutto attorno. */
        const val SOFT_BEAM = 110

        fun parse(text: String): Placed? = runCatching {
            val p = text.split(",")
            val lamp = Lamp.valueOf(p[0])
            Placed(lamp, p[1].toBoolean(), p[2].toDouble(), p[3].toDouble().coerceIn(MIN, MAX), p[4].toDouble().coerceIn(-1.0, 1.5), p[5].toInt().coerceIn(1, 100),
                p[6].toInt().coerceIn(lamp.kelvin), p[7].toInt().takeIf { it >= 0 && lamp.colors }, p[8].toBoolean() && lamp.boxed != null,
                // prima della lente qui c'era solo «stretta sì o no»
                if (p[9] == "true") lamp.beam.first else (p[9].toIntOrNull() ?: lamp.beam.last).coerceIn(lamp.beam), p[10].toBoolean(),
                // prima dello spettro i colori erano solo pieni
                p.getOrNull(11)?.toInt()?.coerceIn(0, 100) ?: 100,
                    p.getOrNull(12).toBoolean() && p[8].toBoolean() && lamp.gridLux != null,
                    p.getOrNull(13)?.toInt()?.coerceIn(0, 100) ?: 0)
        }.getOrNull()
    }
}

/** Uno schema di luci già pronto, con le quattro lampade. */
class Scheme(val name: String, val note: String, val lights: List<Placed>, val white: Int = 5600)

/**
 * Le immagini del soggetto illuminato da una lampada sola (tools/luci/stage.py), una per direzione: quali servono per una
 * lampada in un punto qualsiasi, e quanto conta ognuna. La luce si somma: una luce grande è tante luci piccole vicine.
 */
object Stage {
    const val W = 640
    const val H = 512
    /** Le altezze delle immagini (gradi) e ogni quanti gradi attorno; in cima (90) ce n'è una sola. */
    val RINGS = listOf(-30 to 20, -10 to 10, 10 to 10, 30 to 10, 50 to 10, 70 to 20, 90 to 360)
    /** A che distanza era la lampada, e dov'è lo sfondo dietro al soggetto. */
    const val DIST = 1.5
    const val WALL = 1.8
    /** Il bianco dei pixel vale tante volte un foglio bianco davanti alla lampada. */
    const val FULL = 1.6
    /** Quanta luce rimanda il grigio dello sfondo (tools/luci/stage.py). */
    const val WALL_GREY = 0.30

    /** [back] e [lift]: quanto è indietro e più in alto la camera; [wide]: quanto inquadra di lato dove sta il soggetto. */
    enum class Subject(val folder: String, val label: String, val the: String, val back: Double, val wide: Double, val lift: Double) {
        PERSON("persona", "Uomo", "del viso", 2.2, 0.68, 0.0), WOMAN("donna", "Donna", "del viso", 2.2, 0.68, 0.0), THING("oggetto", "Oggetto", "dell'oggetto", 1.6, 0.47, 0.22)
    }

    /** Le immagini di una lampada puntata sul soggetto e quanto conta ognuna; la somma fa 1. */
    fun mix(light: Placed): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        fun add(name: String, k: Double) { if (k > 1e-4) out[name] = (out[name] ?: 0.0) + k }
        val s = light.spread
        val points = if (s < 4) listOf(0.0 to 0.0) else listOf(0.0 to 0.0) +
            (0 until 6).map { val a = Math.PI * it / 3; s * 0.5 * cos(a) to s * 0.5 * sin(a) } +
            (0 until 8).map { val a = Math.PI * (it + 0.5) / 4; s * 0.9 * cos(a) to s * 0.9 * sin(a) }
        for ((dx, dy) in points) {
            val el = (light.el + dy).coerceIn(-30.0, 90.0)
            val az = light.az + dx / max(0.3, cos(Math.toRadians(el)))
            val j = RINGS.indexOfLast { it.first <= el }.coerceAtMost(RINGS.size - 2)
            val up = (el - RINGS[j].first) / (RINGS[j + 1].first - RINGS[j].first)
            for ((ring, k) in listOf(RINGS[j] to 1 - up, RINGS[j + 1] to up)) {
                val (e, step) = ring
                val n = 360 / step
                val at = ((az % 360) + 360) % 360 / step
                val i = floor(at).toInt()
                add("e${e}_a${i % n * step}", k * (1 - (at - i)) / points.size)
                add("e${e}_a${(i + 1) % n * step}", k * (at - i) / points.size)
            }
        }
        return out
    }

    /** Di quanto moltiplicare le immagini di [light]: 1 = un lux sul soggetto. */
    fun scale(light: Placed): Double = if (light.on) light.lux else 0.0

    /**
     * Quanto è forte un fascio largo [beam] gradi a [off] gradi dal suo centro: a metà sul bordo del fascio. Con [edge] 2 è
     * una gaussiana; più alto, il centro resta pieno e fuori scurisce più in fretta.
     */
    fun falloff(off: Double, beam: Double, edge: Double = 2.0): Double = 2.0.pow(-(off / (beam / 2.0)).pow(edge))

    /**
     * Il punto dello sfondo che si vede al pixel ([px], [py]) dell'immagine: di lato e in alto rispetto al soggetto, in metri.
     */
    fun onWall(subject: Subject, px: Int, py: Int): Pair<Double, Double> {
        val n = hypot(subject.back, subject.lift)
        val focal = W * subject.back / subject.wide
        val u = (px + 0.5 - W / 2.0) / focal
        val v = (H / 2.0 - py - 0.5) / focal
        val dy = subject.back / n + v * subject.lift / n
        val dz = -subject.lift / n + v * subject.back / n
        val t = (WALL + subject.back) / dy
        return t * u to subject.lift + t * dz
    }

    /**
     * La luce (lux) che la lampada dello sfondo fa nel punto ([x], [z]) del muro. È puntata sullo sfondo proprio dietro il
     * soggetto: al centro è più forte e verso i bordi si smorza, tanto più in fretta quanto più il fascio è stretto. Lo
     * spot ([Placed.focus]) toglie la luce ai lati e lascia il centro com'è.
     */
    fun wallLux(light: Placed, x: Double, z: Double): Double {
        val ahead = WALL - light.y
        val vx = x - light.x
        val vz = z - light.up
        val r = max(0.2, sqrt(vx * vx + ahead * ahead + vz * vz))
        val aim = sqrt(light.x * light.x + ahead * ahead + light.up * light.up)
        val cos = ((vx * -light.x + ahead * ahead + vz * -light.up) / (r * aim)).coerceIn(-1.0, 1.0)
        return light.strength * falloff(Math.toDegrees(acos(cos)), light.wallCone, light.edge) * (ahead / r) / (r * r)
    }

    /**
     * Le lampade puntate sul soggetto sullo sfondo non arrivano, con o senza griglia: lo illumina solo la sua lampada.
     * Quanto resta della loro luce in un punto dell'immagine che per la parte [back] (0–1) è sfondo. Chi sta dietro il
     * soggetto ([Placed.behind]) lo sfondo non lo prende già nelle immagini: si spegne solo dov'è tutto sfondo, così il
     * bordo di luce sui capelli resta intero.
     */
    fun kept(light: Placed, back: Float): Float = when {
        back >= ALL_WALL -> 0f
        light.behind -> 1f
        else -> 1 - back
    }

    /** Da qui in su un punto è solo sfondo (l'immagine che lo dice è compressa: non fa 1 preciso). */
    const val ALL_WALL = 0.97f

    /** La lampada si vede nell'inquadratura? */
    fun inFrame(light: Placed, subject: Subject): Boolean {
        val ahead = subject.back + light.y
        if (!light.on || ahead < 0.1) return false
        val half = subject.wide / 2 * ahead / subject.back
        val r = light.lamp.size.coerceAtLeast(0.05)
        return abs(light.x) < half + r && abs(light.up) < half * H / W + r
    }
}

/**
 * Lo spettro in cui si sceglie il colore: da sinistra a destra la tinta, dall'alto (colore pieno) in basso (bianco) quanto
 * è pieno. [x] e [y] vanno da 0 a 1.
 */
object Spectrum {
    /** La tinta (gradi) e quanto è piena (percento) in quel punto. */
    fun at(x: Float, y: Float): Pair<Int, Int> = (x.coerceIn(0f, 1f) * 359).roundToInt() to ((1 - y.coerceIn(0f, 1f)) * 100).roundToInt()

    /** Dove sta un colore. */
    fun place(hue: Int, sat: Int): Pair<Float, Float> = hue / 359f to 1 - sat / 100f

    fun name(hue: Int, sat: Int): String {
        val base = NAMES.last { hue >= it.first }.second
        return if (sat < 10) "bianco" else if (sat < 55) "$base tenue · $sat%" else "$base · $sat%"
    }

    private val NAMES = listOf(0 to "rosso", 15 to "arancio", 45 to "giallo", 75 to "verde", 160 to "azzurro", 205 to "blu", 260 to "viola", 295 to "magenta", 340 to "rosso")
}

/** Colori ed esposizione. */
object LightMath {
    /** Il colore di una luce bianca di [kelvin], in luce vera (lineare), di luminosità 1, con la camera regolata su [white]. */
    fun white(kelvin: Int, white: Int): DoubleArray {
        val a = black(kelvin)
        val b = black(white)
        return level(DoubleArray(3) { a[it] / b[it] })
    }

    fun color(light: Placed, white: Int): DoubleArray {
        val hue = light.hue ?: return white(light.kelvin, white)
        val h = (((hue % 360) + 360) % 360) / 60.0
        fun c(n: Double) = (abs(((h + n) % 6) - 3) - 1).coerceIn(0.0, 1.0)
        // un colore pieno ma non puro, come quello dei led; meno è pieno, più va verso il bianco
        val s = light.sat / 100.0
        return doubleArrayOf(c(0.0), c(4.0), c(2.0)).let { rgb -> DoubleArray(3) { 0.015 * s + (1 + 0.4 * s) * (1 - s + s * rgb[it]).pow(2.2) } }
    }

    private fun level(c: DoubleArray): DoubleArray {
        val y = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]
        return DoubleArray(3) { c[it] / y }
    }

    /** Il colore di un corpo a [kelvin] gradi (approssimazione di Tanner Helland), in luce vera. */
    private fun black(kelvin: Int): DoubleArray {
        val t = kelvin / 100.0
        val r = if (t <= 66) 255.0 else 329.698727446 * (t - 60).pow(-0.1332047592)
        val g = if (t <= 66) 99.4708025861 * ln(t) - 161.1195681661 else 288.1221695283 * (t - 60).pow(-0.0755148492)
        val b = if (t >= 66) 255.0 else 138.5177312231 * ln(t - 10) - 305.0447927307
        return doubleArrayOf(r, g, b).let { c -> DoubleArray(3) { (c[it].coerceIn(1.0, 255.0) / 255).pow(2.2) } }
    }

    /** L'esposizione automatica non schiarisce oltre questa luce (ISO 320 a f/2.8 e 1/50): una lampada al minimo resta debole. */
    const val FLOOR = 250 * 2.8 * 2.8 * 50 / 320

    /**
     * I lux per cui esporre: le parti chiare del soggetto ([high]) o, chi è in controluce, un terzo di tutta la luce che gli
     * arriva ([total]). Lo sfondo non conta: la sua lampada si vede con la forza che ha.
     */
    fun exposure(high: Double, total: Double) = maxOf(high, total / 3, FLOOR)

    /** Con questi lux l'esposizione automatica fa l'immagine a metà: con più luce si vede più chiara, con meno più scura. */
    const val MIDDLE = 800.0

    /**
     * I lux per cui si disegna l'immagine esposta per [lux]. La camera compensa la potenza solo in parte, così alzando o
     * abbassando una lampada si vede la differenza; per la Sony vale sempre l'esposizione giusta, [lux].
     */
    fun seen(lux: Double) = lux / (lux / MIDDLE).pow(0.25).coerceIn(0.75, 1.2)

    /** L'ISO che ci vuole a f/2.8 e 1/50 perché un foglio bianco con [lux] lux sia appena sotto il massimo. */
    fun iso(lux: Double) = 250 * 2.8 * 2.8 * 50 / lux

    /** Come regolare la Sony: gli ISO della scala vera, o il diaframma se la luce è troppa. */
    fun setting(lux: Double): String {
        val iso = iso(lux)
        if (iso < 90) {
            val stop = F_STOPS.minByOrNull { abs(ln(it / (2.8 * sqrt(100 / iso)))) }!!
            return if (iso < 1.5) "1/50 · f/22 · ISO 100 · serve un ND" else "1/50 · f/${trim(stop)} · ISO 100"
        }
        if (iso > 30000) return "1/50 · f/2.8 · troppo buio"
        return "1/50 · f/2.8 · ISO ${ISOS.minByOrNull { abs(ln(it / iso)) }}"
    }

    private fun trim(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()
    private val F_STOPS = listOf(2.8, 3.2, 3.5, 4.0, 4.5, 5.0, 5.6, 6.3, 7.1, 8.0, 9.0, 10.0, 11.0, 13.0, 14.0, 16.0, 18.0, 20.0, 22.0)
    private val ISOS = listOf(100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800,
        16000, 20000, 25600)

    /** Sotto questa luce esposta (1 = foglio bianco) i toni scendono verso il nero. */
    const val TOE = 0.08

    /**
     * Il piede della curva, come in una camera vera: le ombre profonde vanno al nero, così una luce debole (una lampada
     * all'1%) si vede debole. Sopra [TOE] non cambia niente.
     */
    fun toe(v: Double): Double {
        if (v >= TOE) return v
        val r = v / TOE
        return TOE * r * r * (2 - r)
    }

    /** Quanti stop c'è fra due luci. */
    fun stops(a: Double, b: Double) = ln(a / b) / ln(2.0)
}

/** Il set: le quattro lampade, il soggetto, il bianco della camera e l'esposizione bloccata (o null: automatica). */
data class LightSet(val lights: List<Placed>, val subject: Stage.Subject = Stage.Subject.PERSON, val white: Int = 5600, val locked: Double? = null) {

    /** «Uomo» o «Donna» scelti nei movimenti valgono anche qui; chi sta provando un oggetto resta sull'oggetto. */
    fun follow(model: People.Model) = if (subject == Stage.Subject.THING) this else copy(subject = if (model == People.Model.WOMAN) Stage.Subject.WOMAN else Stage.Subject.PERSON)

    fun text() = listOf(subject.name, white, locked ?: "auto").joinToString(",") + ";" + lights.joinToString(";") { it.text() }

    /** La lampada che illumina lo sfondo (la più forte, se sono di più), o null. */
    val background get() = lights.filter { it.on && it.wall }.maxByOrNull { it.strength }?.lamp

    /**
     * Lo sfondo lo illumina [lamp] (o nessuna): si accende, va dietro il soggetto, di lato e fuori dall'inquadratura, con la
     * potenza che aveva: non si abbassa da sola. Sul soggetto non la si può più usare. Quelle che lo illuminavano prima si spengono.
     */
    fun withBackground(lamp: Lamp?): LightSet {
        return copy(lights = lights.map { l ->
            when {
                l.lamp == lamp && l.on && l.wall -> l
                // il softbox si toglie; con la griglia montata resta tutto com'è
                l.lamp == lamp -> l.copy(on = true, wall = true, az = 140.0, dist = 1.0, up = -0.2, box = l.gridded)
                l.wall -> l.copy(on = false, wall = false)
                else -> l
            }
        })
    }

    /** Cosa si vede e cosa conviene cambiare, in parole semplici. */
    fun advice(): List<String> {
        val out = ArrayList<String>()
        val on = lights.filter { it.lux > 0 }.sortedByDescending { it.lux }
        val walls = lights.filter { it.on && it.wall }
        // chi è sullo sfondo non c'è per il soggetto: che sia chiaro, e cosa resta
        val taken = walls.filter { it.lamp.key }.map { it.lamp.short }
        if (taken.size == 1) out += "${taken[0]} è sullo sfondo: non la puoi usare per il soggetto. Come luce principale ti resta ${Lamp.entries.first { it.key && it.short != taken[0] }.short}."
        else if (taken.size > 1) out += "${taken.joinToString(" e ")} sono sullo sfondo: per il soggetto restano solo le luci d'effetto, troppo deboli."
        if (on.isEmpty()) {
            out += if (walls.isEmpty()) "Le lampade sono tutte spente: accendine una."
                else "È illuminato solo lo sfondo: il soggetto resta scuro, una sagoma."
            return out
        }
        val main = on.first()
        if (!main.lamp.key) out += "${main.lamp.short} è una luce d'effetto, debole come principale: per il soggetto usa LS 60d o P60x."
        if (main.lux < LightMath.FLOOR && on.all { abs(it.az) <= 115 })
            out += "Il soggetto ha poca luce: l'immagine viene scura. Avvicina ${main.lamp.short} o alza la potenza."
        val second = on.getOrNull(1)
        if (second == null) out += "Una luce sola: ${main.lamp.short}, ${main.lux.roundToInt()} lux sul soggetto."
        else {
            val gap = LightMath.stops(main.lux, second.lux).roundToInt()
            out += "La più forte è ${main.lamp.short} (${main.lux.roundToInt()} lux). " + if (gap == 0) "${second.lamp.short} è forte uguale." + (if (abs(main.az) < 65 && abs(second.az) < 65) " Così l'immagine è piatta: abbassane una." else "")
                else "${second.lamp.short} è $gap stop sotto."
        }
        if (on.all { abs(it.az) > 115 }) out += "Le luci sono tutte dietro: si vede il bordo e il viso resta scuro."
        out += if (main.spread < 6) "Ombre nette: ${main.lamp.short} è piccola vista dal soggetto." + (if (main.lamp.boxed != null && !main.box) " Metti il softbox o avvicinala per ammorbidirle." else "")
            else "Ombre morbide: ${main.lamp.short} è grande vista dal soggetto."
        for (l in on.drop(1)) if (LightMath.stops(main.lux, l.lux) > 5)
            out += "${l.lamp.short} quasi non si vede (${l.lux.roundToInt()} lux): avvicinala, o abbassa ${main.lamp.short}."
        for (l in lights) if (Stage.inFrame(l, subject)) out += "${l.lamp.short} entra nell'inquadratura: spostala di lato o più in alto."
        return out
    }

    companion object {
        fun parse(text: String?): LightSet? = runCatching {
            val p = text!!.split(";")
            val head = p[0].split(",")
            val lights = p.drop(1).mapNotNull { Placed.parse(it) }
            if (lights.map { it.lamp } != Lamp.entries.toList()) return null
            LightSet(lights, Stage.Subject.valueOf(head[0]), head[1].toInt().takeIf { it in WHITES } ?: 5600, head[2].toDoubleOrNull())
        }.getOrNull()

        val WHITES = listOf(3200, 4300, 5600)
        private val L = Lamp.LS60D
        private val P = Lamp.P60X
        private val M = Lamp.ALMC
        private val T = Lamp.PT1C

        val SCHEMES = listOf(
            Scheme("Tre punti", "Lo schema classico, per interviste e video parlati: una luce principale, una che schiarisce le ombre, una dietro che stacca dallo sfondo.", listOf(
                Placed(L, az = 42.0, dist = 1.3, up = 0.5, power = 45, box = true), Placed(P, az = -48.0, dist = 1.5, up = 0.1, power = 25, box = true),
                Placed(M, on = false, az = 90.0, dist = 1.0), Placed(T, az = -130.0, dist = 0.8, up = 0.35))),
            Scheme("Rembrandt", "Luce alta e di lato: sulla guancia in ombra resta un triangolo di luce. Drammatica, da ritratto.", listOf(
                Placed(L, az = 52.0, dist = 1.2, up = 0.85, power = 12), Placed(P, on = false, az = -60.0, dist = 1.8, up = 0.0, power = 5, box = true),
                Placed(M, on = false, az = -120.0, dist = 0.8), Placed(T, on = false, az = -150.0, dist = 0.8, up = 0.4))),
            Scheme("Farfalla", "Luce davanti e in alto, con una più debole dal basso: l'ombra sotto il naso sembra una farfalla. Da bellezza e moda.", listOf(
                Placed(L, az = 0.0, dist = 1.1, up = 0.8, power = 40, box = true), Placed(P, az = 0.0, dist = 0.9, up = -0.5, power = 12, box = true),
                Placed(M, on = false, az = 120.0, dist = 0.9), Placed(T, on = false, az = 180.0, dist = 0.9, up = 0.6))),
            Scheme("Metà e metà", "Luce solo di lato: metà viso acceso e metà nel buio. Da thriller.", listOf(
                Placed(L, az = 90.0, dist = 1.2, up = 0.1, power = 20, box = true), Placed(P, on = false, az = -60.0, dist = 1.5, power = 5, box = true),
                Placed(M, on = false, az = -120.0, dist = 0.8), Placed(T, on = false, az = -140.0, dist = 0.8, up = 0.3))),
            Scheme("Controluce", "La luce forte è dietro e disegna il bordo; davanti ne basta pochissima.", listOf(
                Placed(L, az = 145.0, dist = 1.4, up = 0.7, power = 25), Placed(P, az = -35.0, dist = 1.4, up = 0.2, power = 25, box = true),
                Placed(M, on = false, az = -140.0, dist = 0.8, up = 0.4), Placed(T, on = false, az = -140.0, dist = 0.8, up = 0.4))),
            Scheme("Sagoma", "Luce solo sullo sfondo: il soggetto è una sagoma nera.", listOf(
                Placed(L, on = false, az = 45.0, dist = 1.3), Placed(P, az = 140.0, dist = 1.0, up = -0.2, power = 8, wall = true),
                Placed(M, on = false, az = 120.0, dist = 0.8), Placed(T, on = false, az = -140.0, dist = 0.8, up = 0.3))),
            Scheme("Blu e arancio", "Luce calda sul viso e blu dietro: il contrasto di colore del cinema.", listOf(
                Placed(L, on = false, az = 45.0, dist = 1.3), Placed(P, az = 45.0, dist = 1.3, up = 0.4, power = 60, kelvin = 3200, box = true),
                Placed(M, az = -150.0, dist = 1.1, up = -0.3, hue = 215, wall = true), Placed(T, az = -130.0, dist = 0.75, up = 0.25, hue = 215)), white = 4300),
            Scheme("Prodotto", "Due luci grandi ai lati fanno due strisce chiare sui bordi, una dall'alto: per bottiglie e oggetti lucidi.", listOf(
                Placed(L, az = 100.0, dist = 0.9, up = 0.2, power = 25, box = true), Placed(P, az = -100.0, dist = 0.9, up = 0.2, power = 45, box = true),
                Placed(M, az = 140.0, dist = 1.1, up = -0.2, wall = true), Placed(T, az = 0.0, dist = 0.45, up = 0.5))))

        val START = LightSet(SCHEMES[0].lights)
    }
}

/** Gli esempi di modella da guardare in «Luci», fra cui è stata scelta la B1 (`assets/visi`, `tools/persona/esempi`). */
object ModelExamples {
    data class Example(val name: String, val about: String) {
        val file get() = "visi/$name.webp"
    }

    val ALL = listOf(
        Example("A1", "prima immagine, capelli lunghi"),
        Example("A2", "prima immagine, capelli alle spalle"),
        Example("B1", "seconda immagine, capelli alle spalle"),
        Example("B2", "seconda immagine, capelli lunghi")
    )
}
