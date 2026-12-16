package app.ciak

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import java.util.Locale
import kotlin.math.abs

/** L'esposizione misurata dalla Sony (il suo «M.M.»), in millesimi di stop: 0 giusta, sotto zero scura, sopra zero chiara. */
object Exposure {
    /** Il numero col segno, al decimo: «−0,7», «0,0», «+1,3». */
    fun number(v: Long): String {
        val tenths = Math.round(v / 100.0)
        val sign = if (tenths > 0) "+" else if (tenths < 0) "−" else ""
        return sign + String.format(Locale.ITALIAN, "%.1f", abs(tenths) / 10.0)
    }

    fun word(v: Long): String = when {
        abs(v) < 150 -> "giusta"
        v < 0 -> "sottoesposta"
        else -> "sovraesposta"
    }

    /** Fino a un terzo di stop va bene così. */
    fun fine(v: Long) = abs(v) <= 350

    /** La scala va da −[RANGE] a +[RANGE] stop. */
    const val RANGE = 3

    /** Dove sta la lancetta, da 0 a 1; fuori scala resta in fondo. */
    fun place(v: Long): Float = (0.5f + v / 1000f / (2 * RANGE)).coerceIn(0f, 1f)
}

/** La scala dell'esposizione: la parola e il numero, e sotto la lancetta fra −3 e +3. [glass]: sopra il video. */
class ExposureMeter(context: Context, private val glass: Boolean = false) : View(context) {
    private var value: Long? = 0
    private val density = resources.displayMetrics.density
    private val sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1f, resources.displayMetrics)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val box = RectF()
    private val arrow = Path()

    /** null: la fotocamera adesso non la misura. */
    fun show(v: Long?) {
        if (v == value && contentDescription != null) return
        value = v
        contentDescription = if (v == null) "Esposizione non misurata" else "Esposizione ${Exposure.number(v)}, ${Exposure.word(v)}"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        fill.color = if (glass) 0xB3060A10.toInt() else 0xFF141B27.toInt()
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(box, 6 * density, 6 * density, fill)
        val v = value
        val left = 10 * density
        val right = width - 10 * density
        val tint = if (v == null) MUTED else if (Exposure.fine(v)) GOOD else OFF

        val number = if (v == null) "—" else Exposure.number(v)
        text.textSize = 13 * sp
        text.color = tint
        val base = 3 * density + 12 * sp
        val wide = text.measureText(number)
        canvas.drawText(number, right - wide, base, text)
        text.textSize = 10 * sp
        text.color = 0xFFF2F5FA.toInt()
        val room = right - wide - 6 * density - left
        val title = if (v == null) "Esposizione non misurata" else Exposure.word(v).let { if (it == "giusta") "Esposizione giusta" else it.replaceFirstChar { c -> c.uppercase() } }
        text.measureText(title).let { if (it > room) text.textSize *= room / it }
        canvas.drawText(title, left, base, text)

        // le tacche: gli stop, e in mezzo i terzi
        val bottom = height - 6 * density
        val from = left + 4 * density
        val to = right - 4 * density
        for (i in -Exposure.RANGE * 3..Exposure.RANGE * 3) {
            val x = from + (to - from) * (i + Exposure.RANGE * 3) / (Exposure.RANGE * 6)
            fill.color = if (i == 0) 0xFFF2F5FA.toInt() else if (i % 3 == 0) 0xB3FFFFFF.toInt() else 0x4DFFFFFF
            val tall = (if (i == 0) 9 else if (i % 3 == 0) 6 else 4) * density
            val half = (if (i == 0) 1f else 0.5f) * density
            canvas.drawRect(x - half, bottom - tall, x + half, bottom, fill)
        }
        if (v == null) return
        val x = from + (to - from) * Exposure.place(v)
        val centre = (from + to) / 2
        fill.color = tint
        canvas.drawRect(minOf(x, centre), bottom - 2 * density, maxOf(x, centre), bottom, fill)
        arrow.rewind()
        arrow.moveTo(x, bottom - 3 * density)
        arrow.lineTo(x - 4.5f * density, bottom - 11 * density)
        arrow.lineTo(x + 4.5f * density, bottom - 11 * density)
        arrow.close()
        canvas.drawPath(arrow, fill)
    }

    private companion object {
        val GOOD = 0xFF4ADE80.toInt()
        val OFF = 0xFFFFA733.toInt()
        val MUTED = 0xFFBCC7D6.toInt()
    }
}
