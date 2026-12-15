package app.ciak

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import java.time.LocalTime

/** La luce di un giorno disegnata, da mezzanotte a mezzanotte: notte, blu, oro, giorno e ritorno. */
class LightBar(context: Context, private val stops: List<Pair<Float, Int>>, private val now: Float?) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val area = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w > 0) paint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, stops.map { it.second }.toIntArray(),
            stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        area.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(area, height / 2f, height / 2f, paint)
        // adesso
        now?.let {
            val x = (it * width).coerceIn(2 * density, width - 2 * density)
            area.set(x - 1.5f * density, 0f, x + 1.5f * density, height.toFloat())
            canvas.drawRoundRect(area, 1.5f * density, 1.5f * density, mark)
        }
    }

    companion object {
        private fun part(t: LocalTime) = t.toSecondOfDay() / 86400f

        /**
         * Dove cambia la luce, in parti del giorno: ora blu, alba, giorno, ora d'oro, tramonto, notte; null dove non
         * si sa disegnare (al nord, d'estate o d'inverno, manca qualche passaggio).
         */
        fun moments(day: Sun.Day): List<Float>? {
            val all = listOf(day.blueMorning, day.sunrise, day.goldMorningEnd, day.goldEvening, day.sunset, day.night)
            if (all.any { it == null }) return null
            return all.map { part(it!!.time) }.takeIf { list -> list.zipWithNext().all { (a, b) -> a < b } }
        }

        fun of(ui: Ui, day: Sun.Day, now: LocalTime? = null): LightBar? {
            val m = moments(day) ?: return null
            val dark = ui.color(R.color.sky_night)
            val cold = ui.color(R.color.sky_blue)
            val gold = ui.color(R.color.sky_gold)
            val sky = ui.color(R.color.sky_day)
            return LightBar(ui.activity, listOf(0f to dark, m[0] to dark, (m[0] + m[1]) / 2 to cold, m[1] to gold, m[2] to sky,
                m[3] to sky, m[4] to gold, (m[4] + m[5]) / 2 to cold, m[5] to dark, 1f to dark), now?.let { part(it) })
        }
    }
}
