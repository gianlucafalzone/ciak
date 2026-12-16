package app.ciak

import android.graphics.Bitmap
import kotlin.math.abs

/**
 * L'effetto contorno («peaking»): un bordo colorato su quello che è nitido, per mettere a fuoco a mano. Dal cavo la A7 IV
 * non lo fa comandare e nel video non c'è, quindi si calcola qui, con qualsiasi lente. I conti sono senza Android, per le prove.
 */
object Peaking {
    /** Quando si vede: mai, da solo con la messa a fuoco manuale, o sempre. */
    enum class Mode(val label: String) {
        OFF("No"), AUTO("Auto"), ON("Sì");

        fun next(): Mode = entries[(ordinal + 1) % entries.size]
        fun shown(manual: Boolean) = this == ON || (this == AUTO && manual)
    }

    /** Come sulla Sony: col livello alto si colora di più. [sharp]: quanto netto deve essere un bordo; [least]: quanto contrasto, da 0 a 255. */
    enum class Level(val label: String, val sharp: Float, val least: Int) {
        LOW("Basso", 0.72f, 60), MID("Medio", 0.62f, 36), HIGH("Alto", 0.50f, 20)
    }

    enum class Tint(val label: String, val color: Int) {
        RED("Rosso", 0xFFFF2D2D.toInt()), YELLOW("Giallo", 0xFFFFE600.toInt()), BLUE("Blu", 0xFF1E90FF.toInt()), WHITE("Bianco", 0xFFFFFFFF.toInt())
    }

    /** Manuale o DMF, come fa la Sony. Le lenti senza contatti risultano in manuale. */
    fun manual(focusMode: Long?) = focusMode == 1L || focusMode == 0x8006L

    /**
     * Un punto è sul contorno se il salto di luce sta quasi tutto in pochi punti: su due punti ce n'è almeno la parte
     * [Level.sharp] di quello che c'è su sei. Di ogni bordo si tiene solo la linea più netta, se no copre l'immagine. Così un bordo forte ma sfocato non conta, e uno debole ma nitido sì. [flat]: è
     * un Log non sviluppato, che ha meno contrasto. null se non c'è niente di nitido.
     */
    fun mask(pixels: IntArray, width: Int, height: Int, level: Level, color: Int, flat: Boolean = false): IntArray? {
        val light = IntArray(pixels.size) { Zebra.luma(pixels[it]) }
        val least = if (flat) level.least * 6 / 10 else level.least
        val sharp = level.sharp
        val out = IntArray(pixels.size)
        var any = false
        fun edge(i: Int, step: Int): Boolean {
            val near = abs(light[i + step] - light[i - step])
            return near >= least && near >= sharp * abs(light[i + 3 * step] - light[i - 3 * step]) &&
                near >= abs(light[i + 2 * step] - light[i]) && near > abs(light[i] - light[i - 2 * step])
        }
        for (y in 3 until height - 3) for (x in 3 until width - 3) {
            val i = y * width + x
            if (edge(i, 1) || edge(i, width)) {
                out[i] = color
                any = true
            }
        }
        return if (any) out else null
    }

    fun of(image: Bitmap, level: Level, tint: Tint, flat: Boolean): Bitmap? {
        val w = image.width
        val h = image.height
        val pixels = IntArray(w * h)
        image.getPixels(pixels, 0, w, 0, 0, w, h)
        return mask(pixels, w, h, level, tint.color, flat)?.let { Bitmap.createBitmap(it, w, h, Bitmap.Config.ARGB_8888) }
    }
}
