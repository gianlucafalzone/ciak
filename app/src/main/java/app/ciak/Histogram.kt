package app.ciak

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View

/** L'istogramma del video dal vivo: quanti punti scuri (a sinistra) e chiari (a destra) ci sono, per rosso, verde e blu. */
object Histogram {
    const val BINS = 64

    /**
     * Tre curve alte da 0 a 1. Si guarda un punto ogni [step]: [read] riempie una riga coi colori. Il tutto nero e il
     * tutto bianco non contano per l'altezza, se no un bordo nero schiaccerebbe il resto.
     */
    fun of(width: Int, height: Int, step: Int, read: (y: Int, row: IntArray) -> Unit): Array<FloatArray> {
        val counts = Array(3) { IntArray(BINS) }
        val row = IntArray(width)
        for (y in 0 until height step step) {
            read(y, row)
            for (x in 0 until width step step) {
                val c = row[x]
                counts[0][(c shr 16 and 255) * BINS / 256]++
                counts[1][(c shr 8 and 255) * BINS / 256]++
                counts[2][(c and 255) * BINS / 256]++
            }
        }
        val top = counts.maxOf { it.slice(1 until BINS - 1).max() }.takeIf { it > 0 } ?: counts.maxOf { it.max() }.coerceAtLeast(1)
        return Array(3) { i -> FloatArray(BINS) { (counts[i][it] / top.toFloat()).coerceAtMost(1f) } }
    }

    fun of(image: Bitmap): Array<FloatArray> =
        of(image.width, image.height, 6) { y, row -> image.getPixels(row, 0, image.width, 0, y, image.width, 1) }
}

/** Il disegno dell'istogramma: dove i colori si sovrappongono diventa chiaro, come sulle cineprese. [glass]: sopra il video. */
class HistogramView(context: Context, private val glass: Boolean = false) : View(context) {
    /** Spento resta vuoto e lo dice. */
    var on = true
        set(value) {
            field = value
            contentDescription = "Istogramma del video: ${if (value) "acceso" else "spento"}"
            invalidate()
        }
    private var curves: Array<FloatArray>? = null
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colour = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val box = RectF()
    private val path = Path()
    private val sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1f, resources.displayMetrics)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        color = 0xFFF2F5FA.toInt()
    }

    init {
        contentDescription = "Istogramma del video"
    }

    fun show(values: Array<FloatArray>?) {
        if (values == null && curves == null) return
        curves = values
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        fill.color = if (glass) 0xB3060A10.toInt() else 0xFF141B27.toInt()
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(box, 6 * density, 6 * density, fill)
        val left = 8 * density
        val right = width - 8 * density
        val title = if (on) "Istogramma" else "Istogramma spento"
        text.textSize = 10 * sp
        text.measureText(title).let { if (it > right - left) text.textSize *= (right - left) / it }
        canvas.drawText(title, left + 2 * density, 3 * density + 9 * sp, text)
        val top = 6 * density + 10 * sp
        val bottom = height - 7 * density
        // i quarti, per orientarsi
        fill.color = 0x26FFFFFF
        for (i in 0..4) (left + (right - left) * i / 4).let { canvas.drawRect(it - density / 2, top, it + density / 2, bottom, fill) }
        fill.color = 0x80FFFFFF.toInt()
        canvas.drawRect(left, bottom, right, bottom + density, fill)
        val values = curves.takeIf { on } ?: return
        val layer = canvas.saveLayer(left, top, right, bottom, null)
        for ((i, tint) in TINTS.withIndex()) {
            path.rewind()
            path.moveTo(left, bottom)
            values[i].forEachIndexed { k, v -> path.lineTo(left + (right - left) * k / (values[i].size - 1), bottom - (bottom - top) * v) }
            path.lineTo(right, bottom)
            path.close()
            colour.color = tint
            canvas.drawPath(path, colour)
        }
        canvas.restoreToCount(layer)
    }

    private companion object {
        val TINTS = intArrayOf(0xFFB03030.toInt(), 0xFF308040.toInt(), 0xFF3050B8.toInt())
    }
}
