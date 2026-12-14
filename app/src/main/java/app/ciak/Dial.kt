package app.ciak

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * La ghiera: i valori in fila (quello scelto al centro, sotto la tacca), da far scorrere col dito come la rotella
 * della fotocamera. A ogni valore una tacca e un piccolo scatto; quando si lascia, [onPick] riceve il valore.
 */
@SuppressLint("ViewConstructor")
class Dial(context: Context, private val ink: Int, private val muted: Int, private val accent: Int, private val line: Int,
           private val onPick: (Int) -> Unit) : View(context) {

    private val density = resources.displayMetrics.density
    private val step = 64 * density
    private var labels: List<String> = emptyList()
    /** Il centro di ogni valore lungo la ghiera: le scritte lunghe hanno più spazio, così non si sovrappongono. */
    private var pos = FloatArray(0)
    private var index = 0
    /** Lo spostamento del dito oltre il valore scelto, in pixel. */
    private var offset = 0f
    private var lastX = 0f
    private var startIndex = 0
    private var animator: ValueAnimator? = null

    /** Mentre il dito la gira, la fotocamera non la sposta. */
    var touching = false
        private set

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 15 * density
    }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.5f * density }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }

    fun set(values: List<String>, current: Int) {
        if (touching) return
        if (values != labels) {
            labels = values
            text.textSize = 17 * density
            text.typeface = Typeface.DEFAULT_BOLD
            val widths = values.map { maxOf(step, text.measureText(it) + 28 * density) }
            pos = FloatArray(values.size)
            for (i in 1 until values.size) pos[i] = pos[i - 1] + (widths[i - 1] + widths[i]) / 2
        }
        index = current.coerceIn(0, (values.size - 1).coerceAtLeast(0))
        if (animator?.isRunning != true) offset = 0f
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (78 * density).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        if (labels.isEmpty()) return
        val cx = width / 2f
        val base = height - 14 * density
        // le tacche piccole fra un valore e l'altro, come le righe della rotella
        for (i in labels.indices) {
            val x = cx + pos[i] - pos[index] + offset
            if (x < -step * 3 || x > width + step * 3) continue
            val distance = abs(x - cx) / cx
            val fade = (1f - distance * 0.8f).coerceIn(0.15f, 1f)
            tick.color = line
            tick.alpha = (255 * fade).toInt()
            if (i < labels.size - 1) {
                val gap = pos[i + 1] - pos[i]
                for (k in 1..3) {
                    val sx = x + k * gap / 4
                    canvas.drawLine(sx, base - 6 * density, sx, base, tick)
                }
            }
            val selected = i == index && abs(offset) < step / 2
            tick.color = if (selected) accent else muted
            tick.alpha = (255 * fade).toInt()
            canvas.drawLine(x, base - 14 * density, x, base, tick)
            text.color = if (selected) accent else ink
            text.alpha = (255 * fade).toInt()
            text.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            text.textSize = (if (selected) 17 else 14) * density
            canvas.drawText(labels[i], x, base - 26 * density, text)
        }
        // la tacca fissa in alto
        val path = Path().apply {
            moveTo(cx - 7 * density, 0f)
            lineTo(cx + 7 * density, 0f)
            lineTo(cx, 9 * density)
            close()
        }
        canvas.drawPath(path, mark)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (labels.size < 2) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.cancel()
                touching = true
                lastX = event.x
                startIndex = index
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                offset += event.x - lastX
                lastX = event.x
                // verso sinistra si va avanti, come girando la rotella
                while (index < labels.size - 1 && offset <= -(pos[index + 1] - pos[index]) / 2) {
                    offset += pos[index + 1] - pos[index]
                    index++
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                while (index > 0 && offset >= (pos[index] - pos[index - 1]) / 2) {
                    offset -= pos[index] - pos[index - 1]
                    index--
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                // ai capi la ghiera si ferma
                offset = offset.coerceIn(if (index == labels.size - 1) -step / 4 else -(pos[index + 1] - pos[index]),
                    if (index == 0) step / 4 else pos[index] - pos[index - 1])
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                parent?.requestDisallowInterceptTouchEvent(false)
                animator = ValueAnimator.ofFloat(offset, 0f).apply {
                    duration = 160
                    addUpdateListener {
                        offset = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
                if (index != startIndex) onPick(index)
            }
        }
        return true
    }
}
