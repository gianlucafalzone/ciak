package app.ciak

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** I conti della ghiera, senza Android, per le prove. */
object Wheel {
    /** Il centro di ogni valore, dato lo spazio che prende ciascuno: le scritte lunghe non si sovrappongono. */
    fun places(widths: List<Float>): FloatArray {
        val out = FloatArray(widths.size)
        for (i in 1 until widths.size) out[i] = out[i - 1] + (widths[i - 1] + widths[i]) / 2
        return out
    }

    /** Il valore più vicino a quel punto della ghiera. */
    fun nearest(places: FloatArray, at: Float): Int = places.indices.minByOrNull { abs(places[it] - at) } ?: 0
}

/**
 * La ghiera: i valori in fila su una rotella vista di fronte (al centro più grandi, verso i bordi girano via), da far
 * scorrere col dito come quella della fotocamera. Si può lanciare, o toccare un valore per portarlo al centro. A ogni
 * valore un piccolo scatto e [onTurn]; quando si ferma, [onSettle].
 *
 * [upright]: in piedi, la rotella a sinistra e i valori accanto, da girare in su e in giù.
 *
 * Quando la fotocamera non dice i valori possibili la ghiera gira senza fine ([endless]) e ogni scatto è [onStep].
 */
@SuppressLint("ViewConstructor")
class Dial(context: Context, private val ink: Int, private val accent: Int, private val band: Int,
           private val upright: Boolean, private val onTurn: (Int) -> Unit, private val onSettle: (Int) -> Unit,
           private val onStep: (up: Boolean) -> Unit, private val ruler: Boolean = false) : View(context) {

    private val density = resources.displayMetrics.density
    /** Per le scritte: segue la grandezza scelta. */
    private val sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1f, resources.displayMetrics)
    private val gap = (if (upright) 44 else 62) * density
    private val notch = 9 * density
    private val bandHeight = 30 * density

    private var labels: List<String> = emptyList()
    private var places = FloatArray(0)
    private var endless = false
    /** Il punto della ghiera che sta al centro. */
    private var at = 0f
    private var index = 0

    private var last = 0f
    private var down = 0f
    private var moved = false
    private var touching = false
    private var animator: ValueAnimator? = null
    private var tracker: VelocityTracker? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    /** Mentre gira (col dito o per slancio) la fotocamera non la sposta. */
    val busy: Boolean get() = touching || animator != null

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        // in piedi sta sopra il video: l'ombra stacca i numeri da quello che c'è sotto
        if (upright) setShadowLayer(4 * density, 0f, 0f, 0xE6000000.toInt())
    }
    private val ridge = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.5f * density }
    private val drum = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
        strokeWidth = 3 * density
        strokeCap = Paint.Cap.ROUND
    }
    private val arrow = Path()
    private val box = RectF()

    init {
        isFocusable = true
    }

    /** I valori possibili e quello di adesso. */
    fun set(values: List<String>, current: Int) {
        if (endless || values != labels) {
            stop()
            endless = false
            labels = values
            text.typeface = Typeface.DEFAULT_BOLD
            text.textSize = BIG * sp
            places = Wheel.places(values.map { if (upright) gap else maxOf(gap, text.measureText(it) + 22 * density) })
        }
        index = current.coerceIn(0, (values.size - 1).coerceAtLeast(0))
        at = places.getOrElse(index) { 0f }
        invalidate()
    }

    /** Senza elenco: al centro il valore di adesso, e ogni scatto lo porta avanti o indietro di uno. */
    fun endless(value: String) {
        if (!endless) {
            stop()
            endless = true
            at = 0f
            index = 0
        }
        labels = listOf(value)
        invalidate()
    }

    private fun stop() {
        animator?.cancel()
        animator = null
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec),
            if (upright) MeasureSpec.getSize(heightMeasureSpec) else ((if (ruler) RULER else 78) * density).roundToInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // girandola dal bordo dello schermo non si torna indietro
        if (Build.VERSION.SDK_INT >= 29) systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
        // la rotella è tonda: piena al centro, sfuma dove gira via
        val away = band and 0xFFFFFF
        drum.shader = LinearGradient(0f, 0f, if (upright) 0f else w.toFloat(), if (upright) h.toFloat() else 0f, intArrayOf(away, band, band, away),
            floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
    }

    private fun length() = if (upright) height else width

    private fun radius() = length() * 0.6f

    override fun onDraw(canvas: Canvas) {
        if (labels.isEmpty() || length() == 0) return
        if (upright) {
            drawUpright(canvas)
            return
        }
        if (ruler) {
            drawRuler(canvas)
            return
        }
        val cx = width / 2f
        val r = radius()
        val top = height - bandHeight
        val reach = r * 1.2f
        box.set(0f, top, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(box, 10 * density, 10 * density, drum)

        // le zigrinature della rotella
        ridge.color = ink
        var k = ceil((at - reach) / notch).toInt()
        while (k * notch <= at + reach) {
            val angle = (k * notch - at) / r
            val x = cx + r * sin(angle)
            val c = cos(angle)
            ridge.alpha = (110 * c * c).toInt().coerceIn(0, 255)
            canvas.drawLine(x, top + 7 * density, x, height - 7 * density, ridge)
            k++
        }

        val baseline = top - 16 * density
        if (endless) {
            label(canvas, labels[0], cx, baseline, 1f, 1f)
            label(canvas, "‹", cx - width * 0.3f, baseline, 0.8f, 0f)
            label(canvas, "›", cx + width * 0.3f, baseline, 0.8f, 0f)
        } else for (i in labels.indices) {
            val u = places[i] - at
            if (abs(u) > reach) continue
            label(canvas, labels[i], cx + r * sin(u / r), baseline, cos(u / r), (1 - abs(u) / (gap * 0.7f)).coerceIn(0f, 1f))
        }

        // la tacca fissa al centro
        canvas.drawLine(cx, top + 5 * density, cx, height - 5 * density, mark)
        arrow.rewind()
        arrow.moveTo(cx - 6 * density, top - 8 * density)
        arrow.lineTo(cx + 6 * density, top - 8 * density)
        arrow.lineTo(cx, top - density)
        arrow.close()
        canvas.drawPath(arrow, mark)
    }

    /** Un righello piatto: le tacche, una più lunga a ogni valore, e quello scelto nel riquadro in mezzo. */
    private fun drawRuler(canvas: Canvas) {
        val cx = width / 2f
        val base = height - 8 * density
        fun far(u: Float) = (1 - abs(u) / cx).coerceIn(0f, 1f)
        ridge.color = ink
        fun small(u: Float) {
            ridge.alpha = (110 * far(u)).toInt()
            canvas.drawLine(cx + u, base - 7 * density, cx + u, base, ridge)
        }
        if (endless) {
            var k = ceil((at - cx) / notch).toInt()
            while (k * notch <= at + cx) small(k++ * notch - at)
        } else for (i in 1 until places.size) {
            // fra un valore e l'altro le tacche sono divise in parti uguali
            val wide = places[i] - places[i - 1]
            val parts = (wide / notch).roundToInt().coerceAtLeast(1)
            for (k in 1 until parts) (places[i - 1] + wide * k / parts - at).let { if (abs(it) < cx) small(it) }
        }
        val value = labels[if (endless) 0 else index]
        style(value, 1f, 1f, width * 0.6f)
        val size = text.textSize
        val half = maxOf(32 * density, text.measureText(value) / 2 + 12 * density)
        val bottom = height - 25 * density
        val middle = (3 * density + bottom) / 2
        fun write(label: String, u: Float) {
            style(label, 1f, 0f, Float.MAX_VALUE)
            // vicino al riquadro sparisce, ai bordi sfuma
            val clear = ((abs(u) - half - text.measureText(label) / 2) / (10 * density)).coerceIn(0f, 1f)
            text.alpha = (230 * clear * (far(u) * 2.5f).coerceAtMost(1f)).toInt()
            canvas.drawText(label, cx + u, middle + text.textSize * 0.36f, text)
        }
        if (endless) {
            write("‹", -width * 0.36f)
            write("›", width * 0.36f)
        } else for (i in labels.indices) {
            val u = places[i] - at
            if (abs(u) > cx + gap) continue
            ridge.alpha = (230 * far(u)).toInt()
            canvas.drawLine(cx + u, base - 13 * density, cx + u, base, ridge)
            if (i != index) write(labels[i], u)
        }
        box.set(cx - half, 3 * density, cx + half, bottom)
        drum.shader = null
        drum.style = Paint.Style.FILL
        drum.color = band
        canvas.drawRoundRect(box, 5 * density, 5 * density, drum)
        drum.style = Paint.Style.STROKE
        drum.strokeWidth = density
        drum.color = (ink and 0xFFFFFF) or 0x59000000
        canvas.drawRoundRect(box, 5 * density, 5 * density, drum)
        style(value, 1f, 1f, width * 0.6f)
        text.textSize = size
        text.color = ink
        canvas.drawText(value, cx, middle + size * 0.36f, text)
        canvas.drawLine(cx, bottom + 4 * density, cx, base, mark)
    }

    private fun drawUpright(canvas: Canvas) {
        val cy = height / 2f
        val r = radius()
        val reach = r * 1.2f
        box.set(0f, 0f, bandHeight, height.toFloat())
        canvas.drawRoundRect(box, 10 * density, 10 * density, drum)
        ridge.color = ink
        var k = ceil((at - reach) / notch).toInt()
        while (k * notch <= at + reach) {
            val angle = (k * notch - at) / r
            val y = cy + r * sin(angle)
            val c = cos(angle)
            ridge.alpha = (110 * c * c).toInt().coerceIn(0, 255)
            canvas.drawLine(7 * density, y, bandHeight - 7 * density, y, ridge)
            k++
        }
        val x = bandHeight + 16 * density
        text.textAlign = Paint.Align.LEFT
        fun write(value: String, u: Float, near: Float) {
            val turn = cos(u / r)
            style(value, turn, near, width - x)
            canvas.save()
            // verso i bordi la rotella gira via: le scritte si schiacciano
            canvas.translate(x, cy + r * sin(u / r))
            canvas.scale(1f, turn.coerceIn(0.4f, 1f))
            canvas.drawText(value, 0f, text.textSize * 0.36f, text)
            canvas.restore()
        }
        if (endless) {
            write(labels[0], 0f, 1f)
            write("▲", -gap, 0f)
            write("▼", gap, 0f)
        } else for (i in labels.indices) {
            val u = places[i] - at
            if (abs(u) <= reach) write(labels[i], u, (1 - abs(u) / (gap * 0.8f)).coerceIn(0f, 1f))
        }
        text.textAlign = Paint.Align.CENTER
        canvas.drawLine(5 * density, cy, bandHeight - 5 * density, cy, mark)
        arrow.rewind()
        arrow.moveTo(bandHeight + 8 * density, cy - 6 * density)
        arrow.lineTo(bandHeight + 8 * density, cy + 6 * density)
        arrow.lineTo(bandHeight + density, cy)
        arrow.close()
        canvas.drawPath(arrow, mark)
    }

    /** Come si scrive un valore; se è più lungo di [room] si rimpicciolisce. */
    private fun style(value: String, turn: Float, near: Float, room: Float) {
        text.typeface = if (near > 0.5f) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        text.textSize = (SMALL + (BIG - SMALL) * near) * sp
        text.color = if (near > 0.5f) accent else ink
        text.alpha = (255 * (turn * turn).coerceIn(0.15f, 1f)).toInt()
        val wide = text.measureText(value)
        if (wide > room) text.textSize *= room / wide
    }

    /** [turn]: quanto è di fronte (1) o girato via (0); [near]: 1 al centro (grande e d'oro), 0 lontano. */
    private fun label(canvas: Canvas, value: String, x: Float, y: Float, turn: Float, near: Float) {
        style(value, turn, near, Float.MAX_VALUE)
        text.textScaleX = turn.coerceIn(0.4f, 1f)
        canvas.drawText(value, x, y, text)
        text.textScaleX = 1f
    }

    /** Porta la ghiera in quel punto; a ogni valore passato uno scatto. */
    private fun turn(to: Float) {
        at = if (endless) to else to.coerceIn(-gap / 4, places.last() + gap / 4)
        val now = if (endless) (at / gap * 1.5f).roundToInt() else Wheel.nearest(places, at)
        if (now != index) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val steps = now - index
            index = now
            if (endless) repeat(abs(steps)) { onStep(steps > 0) } else onTurn(now)
        }
        invalidate()
    }

    /** Scivola fino a un valore e si ferma lì. */
    private fun roll(target: Int) {
        val from = at
        val to = places[target]
        val rolling = ValueAnimator.ofFloat(from, to).apply {
            duration = (140 + abs(to - from) / density * 0.6f).toLong().coerceAtMost(600)
            interpolator = DecelerateInterpolator()
            addUpdateListener { turn(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var stopped = false
                override fun onAnimationCancel(animation: Animator) { stopped = true }
                override fun onAnimationEnd(animation: Animator) {
                    if (stopped) return
                    animator = null
                    onSettle(index)
                }
            })
        }
        animator = rolling
        rolling.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!endless && labels.size < 2) return false
        val finger = if (upright) event.y else event.x
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stop()
                touching = true
                moved = false
                down = finger
                last = finger
                tracker = VelocityTracker.obtain().also { it.addMovement(event) }
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(event)
                if (!moved && abs(finger - down) > slop) {
                    moved = true
                    last = finger
                }
                // verso sinistra (in piedi: in su) si va avanti, come girando la rotella
                if (moved) {
                    turn(at - (finger - last))
                    last = finger
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                parent?.requestDisallowInterceptTouchEvent(false)
                val speed = tracker?.run { addMovement(event); computeCurrentVelocity(1000); if (upright) yVelocity else xVelocity } ?: 0f
                tracker?.recycle()
                tracker = null
                if (!endless) roll(Wheel.nearest(places, when {
                    event.actionMasked == MotionEvent.ACTION_CANCEL -> at
                    moved -> at - speed * 0.18f
                    // un tocco su un valore lo porta al centro
                    ruler -> at + finger - length() / 2f
                    else -> at + radius() * asin(((finger - length() / 2f) / radius()).coerceIn(-1f, 1f))
                }))
            }
        }
        return true
    }

    // ---- con TalkBack: avanti e indietro di un valore

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isScrollable = true
        info.text = labels.getOrNull(if (endless) 0 else index)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val up = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> true
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> false
            else -> return super.performAccessibilityAction(action, arguments)
        }
        if (endless) {
            onStep(up)
            return true
        }
        val next = index + if (up) 1 else -1
        if (next !in labels.indices) return false
        stop()
        turn(places[next])
        onSettle(next)
        return true
    }

    companion object {
        /** L'altezza del righello, in dp. */
        const val RULER = 66
        private const val BIG = 22f
        private const val SMALL = 15f
    }
}
