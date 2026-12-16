package app.ciak

import android.graphics.Bitmap
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

/**
 * L'assistenza gamma sul telefono. Accendendola la Sony cambia solo il suo schermo: al telefono continua ad arrivare
 * l'immagine in Log, slavata. Qui la si sviluppa come fa lei («S-Log3→709 (800%)»): si torna alla luce vera, si portano i
 * colori dal gamut Sony al BT.709 e si arrotondano le alte luci. Tutti i conti sono senza Android, per le prove.
 */
object Gamma {
    enum class Curve { SLOG2, SLOG3, HLG }

    /** I tre primari (x e y di rosso, verde e blu); il bianco è sempre D65. */
    enum class Gamut(vararg val xy: Double) {
        SGAMUT3(0.730, 0.280, 0.140, 0.855, 0.100, -0.050),
        SGAMUT3_CINE(0.766, 0.275, 0.225, 0.800, 0.089, -0.087),
        BT2020(0.708, 0.292, 0.170, 0.797, 0.131, 0.046),
        BT709(0.640, 0.330, 0.300, 0.600, 0.150, 0.060)
    }

    data class Look(val curve: Curve, val gamut: Gamut)

    /** Cosa sviluppare: dal tipo di assistenza (0xD1FF), o in automatico dal Picture Profile; null se non è un Log. */
    fun look(profile: Long?, type: Long?): Look? {
        val own = when (profile) {
            7L -> Look(Curve.SLOG2, Gamut.SGAMUT3) // l'S-Gamut ha gli stessi primari
            8L -> Look(Curve.SLOG3, Gamut.SGAMUT3)
            9L -> Look(Curve.SLOG3, Gamut.SGAMUT3_CINE)
            10L -> Look(Curve.HLG, Gamut.BT2020)
            else -> null
        }
        val wide = own?.gamut?.takeIf { it != Gamut.BT2020 } ?: Gamut.SGAMUT3
        return when (type) {
            0x302L -> Look(Curve.SLOG2, wide)
            0x303L -> Look(Curve.SLOG3, wide)
            0x401L, 0x402L -> Look(Curve.HLG, Gamut.BT2020)
            else -> own
        }
    }

    // ---- le curve: [v] da 0 a 1 è il livello del JPEG, la luce è 0,18 sul grigio medio e 0,9 sul foglio bianco

    /** Dalla formula di Sony e dal BT.2100. */
    fun light(curve: Curve, v: Double): Double = when (curve) {
        Curve.SLOG3 -> (64 + 876 * v).let { code ->
            if (code >= KNEE3) 10.0.pow((code - 420) / 261.5) * 0.19 - 0.01 else (code - 95) * 0.01125 / (KNEE3 - 95)
        }
        Curve.SLOG2 -> 0.9 * if (v >= 0.030001222851889303) (10.0.pow((v - 0.646596) / 0.432699) - 0.037584) * 219 / 155
            else (v - 0.030001222851889303) / 3.53881278538813
        Curve.HLG -> (if (v <= 0.5) v * v / 3 else (exp((v - HLG_C) / HLG_A) + HLG_B) / 12) * HLG_WHITE
    }

    /** Al contrario: serve alla fotocamera finta per fare un Log vero. */
    fun level(curve: Curve, light: Double): Double = when (curve) {
        Curve.SLOG3 -> ((if (light >= 0.01125) 420 + log10((light + 0.01) / 0.19) * 261.5
            else light * (KNEE3 - 95) / 0.01125 + 95) - 64) / 876
        Curve.SLOG2 -> (light / 0.9).let { if (it >= 0) 0.432699 * log10(155 * it / 219 + 0.037584) + 0.646596 else it * 3.53881278538813 + 0.030001222851889303 }
        Curve.HLG -> (light / HLG_WHITE).let { if (it <= 1.0 / 12) (3 * it.coerceAtLeast(0.0)).pow(0.5) else HLG_A * ln(12 * it - HLG_B) + HLG_C }
    }

    private const val KNEE3 = 171.2102946929
    private const val HLG_A = 0.17883277
    private const val HLG_B = 0.28466892
    private const val HLG_C = 0.55991073
    /** In HLG il foglio bianco sta al 75%, cioè a 0,265. */
    private const val HLG_WHITE = 0.9 / 0.265

    /** La luce sullo schermo: BT.709 fino ai toni medi, poi sale sempre più piano e arriva al bianco con otto volte la luce normale. */
    fun shown(light: Double): Double = when {
        light <= 0 -> 0.0
        light < 0.018 -> 4.5 * light
        light <= BEND -> 1.099 * light.pow(0.45) - 0.099
        light >= TOP -> 1.0
        else -> {
            val bend = 1.099 * BEND.pow(0.45) - 0.099
            fun rise(stops: Double) = 1 - exp(-ROLL * stops)
            bend + (1 - bend) * rise(ln(light / BEND) / ln(2.0)) / rise(ln(TOP / BEND) / ln(2.0))
        }
    }

    private const val BEND = 0.35
    private const val TOP = 8.0
    /** Scelto perché nel punto dove si piega non ci sia uno spigolo. */
    private const val ROLL = 0.448

    // ---- i colori

    /** Da un gamut alla luce XYZ. */
    private fun toXyz(g: Gamut): Array<DoubleArray> {
        val p = g.xy
        val columns = Array(3) { i -> doubleArrayOf(p[i * 2] / p[i * 2 + 1], 1.0, (1 - p[i * 2] - p[i * 2 + 1]) / p[i * 2 + 1]) }
        val m = Array(3) { r -> DoubleArray(3) { c -> columns[c][r] } }
        val white = doubleArrayOf(0.3127 / 0.3290, 1.0, (1 - 0.3127 - 0.3290) / 0.3290)
        val inverse = invert(m)
        val scale = DoubleArray(3) { r -> (0..2).sumOf { inverse[r][it] * white[it] } }
        return Array(3) { r -> DoubleArray(3) { c -> m[r][c] * scale[c] } }
    }

    private fun invert(m: Array<DoubleArray>): Array<DoubleArray> {
        fun minor(r: Int, c: Int): Double {
            val (r1, r2) = (0..2).filter { it != r }
            val (c1, c2) = (0..2).filter { it != c }
            return (m[r1][c1] * m[r2][c2] - m[r1][c2] * m[r2][c1]) * if ((r + c) % 2 == 0) 1 else -1
        }
        val det = (0..2).sumOf { m[0][it] * minor(0, it) }
        return Array(3) { r -> DoubleArray(3) { c -> minor(c, r) / det } }
    }

    /** Nove numeri, per righe. */
    fun matrix(from: Gamut, to: Gamut): FloatArray {
        val a = invert(toXyz(to))
        val b = toXyz(from)
        return FloatArray(9) { i -> (0..2).sumOf { a[i / 3][it] * b[it][i % 3] }.toFloat() }
    }

    // ---- i fotogrammi, con le tabelle già pronte: si fa nel filo di lavoro, a ogni fotogramma

    /** Da 256 livelli alla luce, i colori mescolati, e dalla luce ([STEPS] gradini fino a [TOP]) al livello finale. */
    private class Table(val enter: FloatArray, val mix: FloatArray, val exit: IntArray) {
        fun run(pixels: IntArray) {
            val scale = STEPS / TOP.toFloat()
            val m = mix
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = enter[c shr 16 and 255] * scale
                val g = enter[c shr 8 and 255] * scale
                val b = enter[c and 255] * scale
                pixels[i] = 0xFF000000.toInt() or
                    (exit[(m[0] * r + m[1] * g + m[2] * b).toInt().coerceIn(0, STEPS)] shl 16) or
                    (exit[(m[3] * r + m[4] * g + m[5] * b).toInt().coerceIn(0, STEPS)] shl 8) or
                    exit[(m[6] * r + m[7] * g + m[8] * b).toInt().coerceIn(0, STEPS)]
            }
        }
    }

    private const val STEPS = 16384
    private val tables = HashMap<Pair<Look, Boolean>, Table>()

    private fun byte(v: Double) = (v * 255 + 0.5).toInt().coerceIn(0, 255)

    private fun table(look: Look, back: Boolean): Table = synchronized(tables) {
        tables.getOrPut(look to back) {
            if (!back) Table(FloatArray(256) { light(look.curve, it / 255.0).toFloat() }, matrix(look.gamut, Gamut.BT709),
                IntArray(STEPS + 1) { byte(shown(it * TOP / STEPS)) })
            else Table(FloatArray(256) { level ->
                var low = 0.0
                var high = TOP
                repeat(30) { ((low + high) / 2).let { if (shown(it) < level / 255.0) low = it else high = it } }
                low.toFloat()
            }, matrix(Gamut.BT709, look.gamut), IntArray(STEPS + 1) { byte(level(look.curve, it * TOP / STEPS)) })
        }
    }

    /** Dal Log ai colori normali, sugli stessi punti; con [back] al contrario. */
    fun develop(pixels: IntArray, look: Look, back: Boolean = false) = table(look, back).run(pixels)

    /** Lo stesso su un'immagine, che deve essere modificabile. */
    fun develop(image: Bitmap, look: Look, back: Boolean = false) {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        develop(pixels, look, back)
        image.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
    }
}
