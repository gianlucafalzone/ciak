package app.ciak

import kotlin.math.abs
import kotlin.math.floor

/**
 * Le persone vere dei disegni dei movimenti: immagini fatte prima in Blender con una persona di MakeHuman (CC0), da
 * tutti i lati, con la camera a più altezze, ferma, mentre cammina e mentre corre (gli script sono in tools/persona).
 * In assets/persona ci sono tre gruppi: «m» il soggetto, «l» il soggetto da vicino (solo fermo), «c» le altre persone.
 * Per ogni gruppo un indice (<gruppo>.txt) e le immagini ritagliate attorno alla persona.
 *
 * Qui niente Android: leggere l'indice e scegliere l'immagine giusta, così si prova nei test.
 */
object People {
    const val WALK = 12
    const val RUN = 8

    /** Gli occhi della persona di Blender sono a questa altezza (m): la si scala perché stiano dove li cercano i movimenti. */
    const val MODEL_EYE = 1.7107

    /** Dove i movimenti cercano gli occhi di una persona alta 1,75 m, ferma e girata verso -y. */
    val EYE = P3(0.029, -0.142, 1.613)

    /**
     * Un'immagine: la [pose], l'elevazione [el] e il lato [az] della camera (gradi, 0 di fronte, 90 alla sua sinistra);
     * il ritaglio ([x], [y], [w], [h]) nell'immagine intera e dove cade lì il punto per terra sotto la persona ([ax], [ay]).
     */
    class Sprite(val group: String, val pose: String, val el: Int, val az: Int, val x: Int, val y: Int, val w: Int, val h: Int,
                 val ax: Float, val ay: Float) {
        val file get() = "persona/$group/${pose}_e${el}_a$az.webp"
    }

    /** Un gruppo: [pxPerM] pixel per metro delle immagini, e le immagini per posa → elevazione → lato. */
    class Group(val name: String, val pxPerM: Double, val sprites: Map<String, Map<Int, List<Sprite>>>)

    fun parse(text: String): Group? {
        var name = ""
        var pxPerM = 0.0
        val all = HashMap<String, HashMap<Int, ArrayList<Sprite>>>()
        for (line in text.lines()) {
            val p = line.trim().split(" ")
            if (p.size == 6 && p[0] == "SET") {
                name = p[1]
                pxPerM = p[4].toDouble()
            } else if (p.size == 9) {
                val s = Sprite(name, p[0], p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(), p[5].toInt(), p[6].toInt(),
                    p[7].toFloat(), p[8].toFloat())
                all.getOrPut(s.pose) { HashMap() }.getOrPut(s.el) { ArrayList() }.add(s)
            }
        }
        if (name.isEmpty() || all.isEmpty()) return null
        return Group(name, pxPerM, all.mapValues { (_, byEl) -> byEl.mapValues { (_, list) -> list.sortedBy { it.az } } })
    }

    /** La posa: ferma se si muove poco, se no il passo della camminata o della corsa a [phase] (0–1, un ciclo di due passi). */
    fun pose(amount: Double, running: Boolean, phase: Double): String {
        if (amount < 0.3) return "stand"
        val frames = if (running) RUN else WALK
        val i = (floor((phase - floor(phase)) * frames).toInt()).coerceIn(0, frames - 1)
        return (if (running) "run" else "walk") + i.toString().padStart(2, '0')
    }

    /**
     * Le due immagini più vicine di lato a [az] (con quanto pesa la seconda, per sfumarle) all'elevazione più vicina a [el];
     * se il gruppo non ha la posa, la persona ferma.
     */
    fun pick(group: Group, pose: String, el: Double, az: Double): Triple<Sprite, Sprite, Double>? {
        val byEl = group.sprites[pose] ?: group.sprites["stand"] ?: return null
        val level = byEl.keys.minByOrNull { abs(it - el) } ?: return null
        val list = byEl[level] ?: return null
        if (list.isEmpty()) return null
        val turn = ((az % 360) + 360) % 360
        val step = 360.0 / list.size
        val i = floor(turn / step).toInt() % list.size
        val next = (i + 1) % list.size
        val weight = (turn - list[i].az) / step
        return Triple(list[i], list[next], weight.coerceIn(0.0, 1.0))
    }
}
