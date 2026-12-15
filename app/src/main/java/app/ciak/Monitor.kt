package app.ciak

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import android.view.RoundedCorner
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Le lenti anamorfiche schiacciano l'immagine in orizzontale: per vederla giusta la si allarga dello stesso numero
 * («desqueeze»). Solo i conti, senza Android, per le prove.
 */
object Anamorphic {
    /** 1 = lente normale; poi le lenti che si usano. */
    val LENSES = listOf(1f, 1.33f, 1.6f)

    fun label(squeeze: Float): String = if (squeeze == 1f) "Normale" else "$squeeze×".replace('.', ',')

    /** Larghezza su altezza dell'immagine allargata. */
    fun aspect(width: Int, height: Int, squeeze: Float): Float = width * squeeze / height

    /** La misura più grande con quelle proporzioni che sta in [maxWidth] × [maxHeight]. */
    fun fit(maxWidth: Float, maxHeight: Float, aspect: Float): Pair<Float, Float> =
        if (maxWidth / aspect <= maxHeight) maxWidth to maxWidth / aspect else maxHeight * aspect to maxHeight
}

/** Il tempo di registrazione come su una fotocamera: «00:04:12». */
fun timecode(seconds: Long): String = "%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)

/**
 * La zebra: le righe sulle parti più luminose di una soglia. I conti sono sul JPEG del video dal vivo (255 = 100%),
 * senza Android, per le prove.
 */
object Zebra {
    /** Le soglie fra cui si sceglie. */
    val LEVELS = (60..100 step 5).toList()
    /** In S-Log3 il bianco bruciato sta sul 94%: con 100 non si vedrebbe mai. */
    const val DEFAULT = 90

    /** La luminosità da 0 a 255 (BT.709). */
    fun luma(argb: Int): Int = (54 * (argb shr 16 and 255) + 183 * (argb shr 8 and 255) + 19 * (argb and 255)) shr 8

    /** Da quale luminosità partono le righe; al 100% si lascia un filo di gioco per la compressione del JPEG. */
    fun limit(level: Int): Int = minOf(252, (255 * level + 99) / 100)

    /**
     * Un punto ogni [step] in orizzontale e in verticale: opaco dove va la zebra, trasparente altrove; null se non
     * c'è niente sopra la soglia. [read] riempie una riga dell'immagine.
     */
    fun mask(width: Int, height: Int, level: Int, step: Int, read: (y: Int, row: IntArray) -> Unit): IntArray? {
        val w = width / step
        val h = height / step
        val limit = limit(level)
        val row = IntArray(width)
        val out = IntArray(w * h)
        var any = false
        for (y in 0 until h) {
            read(y * step, row)
            for (x in 0 until w) if (luma(row[x * step]) >= limit) {
                out[y * w + x] = 0xFF000000.toInt()
                any = true
            }
        }
        return if (any) out else null
    }

    /** La zebra di un fotogramma, grande la metà (si fa nel thread di lavoro). */
    fun of(image: Bitmap, level: Int): Bitmap? =
        mask(image.width, image.height, level, 2) { y, row -> image.getPixels(row, 0, image.width, 0, y, image.width, 1) }
            ?.let { Bitmap.createBitmap(it, image.width / 2, image.height / 2, Bitmap.Config.ARGB_8888) }
}

/** Le linee sopra il video: nessuna, una orizzontale e una verticale in mezzo, o quelle dei terzi. */
enum class Lines(val label: String) {
    NONE("Linee"), HORIZON("Orizzonte"), THIRDS("Terzi");

    fun next(): Lines = entries[(ordinal + 1) % entries.size]

    /** Dove passano, in parti della larghezza e dell'altezza. */
    val at: List<Float> get() = when (this) {
        NONE -> emptyList()
        HORIZON -> listOf(1 / 2f)
        THIRDS -> listOf(1 / 3f, 2 / 3f)
    }
}

/**
 * Il video dal vivo: il fotogramma intero, in mezzo, allargato di [squeeze] se la lente è anamorfica. Sopra, se si
 * vuole, la zebra, le linee e il mirino: stanno sull'immagine, non sui bordi neri.
 */
class LiveView(context: Context) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()
    private var image: Bitmap? = null
    private var zebra: Bitmap? = null

    private val density = resources.displayMetrics.density
    private val path = Path()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** Righe nere oblique: sul bianco si vedono bene, e fra una e l'altra si vede l'immagine. */
    private val stripes = Paint().apply {
        val side = 5 * density
        shader = LinearGradient(0f, 0f, side, side, intArrayOf(0xE6000000.toInt(), 0xE6000000.toInt(), 0, 0),
            floatArrayOf(0f, 0.5f, 0.5f, 1f), Shader.TileMode.REPEAT)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    }

    var lines = Lines.NONE
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Il mirino: gli angoli dell'inquadratura e il riquadro in mezzo. */
    var reticle = false
        set(value) { if (field != value) { field = value; invalidate() } }

    private var touchX = 0f
    private var touchY = 0f
    /** Il punto messo a fuoco, in parti dell'immagine. */
    private var focus: PointF? = null
    private var focusGrow = 1f
    private val SEARCHING = context.getColor(R.color.accent)
    private var focusColor = SEARCHING
    private var focusAnimator: ValueAnimator? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        touchX = event.x
        touchY = event.y
        return super.onTouchEvent(event)
    }

    /** Dove si è toccato, da 0 a 1 dentro l'immagine; null se si è toccato fuori. */
    fun touched(): PointF? {
        if (image == null || !target.contains(touchX, touchY)) return null
        return PointF((touchX - target.left) / target.width(), (touchY - target.top) / target.height())
    }

    /** Il quadratino sul punto messo a fuoco, che si stringe come sulla fotocamera; null lo toglie. */
    fun showFocus(point: PointF?) {
        focus = point
        focusColor = SEARCHING
        focusAnimator?.cancel()
        if (point != null) focusAnimator = ValueAnimator.ofFloat(1.7f, 1f).apply {
            duration = 240
            addUpdateListener {
                focusGrow = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        invalidate()
    }

    private fun drawFocus(canvas: Canvas) {
        val point = focus ?: return
        val side = 26 * density * focusGrow
        path.rewind()
        corners(target.left + target.width() * point.x, target.top + target.height() * point.y, side, side, side * 0.45f)
        trace(canvas, 2f, focusColor)
    }

    /** Com'è andata: verde a fuoco, arancio se la fotocamera non ci riesce. */
    fun focusResult(result: Sony.Focus) {
        focusColor = when (result) {
            Sony.Focus.FOUND -> 0xFF4ADE80.toInt()
            Sony.Focus.FAILED -> 0xFFF59E0B.toInt()
            Sony.Focus.UNKNOWN -> SEARCHING
        }
        invalidate()
    }

    /** Quanto è coperto in alto e in basso dalle due strisce: le linee e gli angoli del mirino restano fuori da lì. */
    var covered = 0
        set(value) { if (field != value) { field = value; invalidate() } }
    var coveredBelow = 0
        set(value) { if (field != value) { field = value; invalidate() } }

    /** A sinistra, quanto ne copre la ghiera aperta: lì linee e mirino non si disegnano, se no passano dietro i numeri. */
    var dialWidth = 0
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Quanto può essere alto quando l'altezza la decide lui (nella scheda). */
    var maxHeight = Int.MAX_VALUE
        set(value) { if (field != value) { field = value; requestLayout() } }

    var squeeze = 1f
        set(value) { if (field != value) { field = value; requestLayout(); invalidate() } }

    init {
        setBackgroundColor(0xFF000000.toInt())
        contentDescription = "Quello che vede la fotocamera"
    }

    private fun aspect(): Float = image?.let { Anamorphic.aspect(it.width, it.height, squeeze) } ?: (16f / 9f * squeeze)

    fun show(bitmap: Bitmap?, zebra: Bitmap? = null) {
        val before = aspect()
        image = bitmap
        this.zebra = zebra
        if (aspect() != before) requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec)
            else (width / aspect()).toInt().coerceAtMost(maxHeight)
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bitmap = image ?: return
        val (w, h) = Anamorphic.fit(width.toFloat(), height.toFloat(), aspect())
        val left = (width - w) / 2
        val top = (height - h) / 2
        target.set(left, top, left + w, top + h)
        canvas.drawBitmap(bitmap, null, target, paint)
        drawGuides(canvas, w, h)
        drawFocus(canvas)
    }

    private fun drawGuides(canvas: Canvas, w: Float, h: Float) {
        zebra?.let {
            val layer = canvas.saveLayer(target, null)
            canvas.drawBitmap(it, null, target, paint)
            canvas.drawRect(target, stripes)
            canvas.restoreToCount(layer)
        }
        val before = canvas.save()
        canvas.clipRect(dialWidth.toFloat(), covered.toFloat(), width.toFloat(), (height - coveredBelow).toFloat())
        if (lines != Lines.NONE) {
            path.rewind()
            for (part in lines.at) {
                line(target.left, target.top + h * part, target.right, target.top + h * part)
                line(target.left + w * part, target.top, target.left + w * part, target.bottom)
            }
            trace(canvas, 1f, 0xB3FFFFFF.toInt())
        }
        if (reticle) {
            path.rewind()
            val cx = target.centerX()
            val cy = target.centerY()
            val edge = 12 * density
            val halfHeight = minOf(h / 2, height / 2f - maxOf(covered, coveredBelow)) - edge
            corners(cx, cy, w / 2 - edge, halfHeight, h * 0.07f)
            corners(cx, cy, h * 0.2f, h * 0.13f, h * 0.045f)
            corners(cx, cy, h * 0.075f, h * 0.05f, h * 0.02f)
            val arm = h * 0.018f
            line(cx - arm, cy, cx + arm, cy)
            line(cx, cy - arm, cx, cy + arm)
            // le tacche ai lati del riquadro
            for (i in -3..3) {
                val tick = h * if (i == 0) 0.022f else 0.011f
                val dx = i * h * 0.028f
                val dy = i * h * 0.02f
                line(cx + dx, cy - h * 0.13f, cx + dx, cy - h * 0.13f + tick)
                line(cx + dx, cy + h * 0.13f, cx + dx, cy + h * 0.13f - tick)
                line(cx - h * 0.2f, cy + dy, cx - h * 0.2f + tick, cy + dy)
                line(cx + h * 0.2f, cy + dy, cx + h * 0.2f - tick, cy + dy)
            }
            trace(canvas, 1.4f, 0xE6FFFFFF.toInt())
        }
        canvas.restoreToCount(before)
    }

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
        path.moveTo(x1, y1)
        path.lineTo(x2, y2)
    }

    /** I quattro angoli di un riquadro in mezzo a ([cx], [cy]). */
    private fun corners(cx: Float, cy: Float, halfWidth: Float, halfHeight: Float, arm: Float) {
        for (sx in SIDES) for (sy in SIDES) {
            val x = cx + sx * halfWidth
            val y = cy + sy * halfHeight
            path.moveTo(x - sx * arm, y)
            path.lineTo(x, y)
            path.lineTo(x, y - sy * arm)
        }
    }

    /** Bianco con un'ombra sotto: si vede sul chiaro e sullo scuro. */
    private fun trace(canvas: Canvas, width: Float, color: Int) {
        pen.strokeWidth = (width + 1.4f) * density
        pen.color = 0x59000000
        canvas.drawPath(path, pen)
        pen.strokeWidth = width * density
        pen.color = color
        canvas.drawPath(path, pen)
    }

    private companion object {
        val SIDES = floatArrayOf(-1f, 1f)
    }
}

/** Il bordo rosso attorno a tutta l'app mentre la fotocamera registra; segue gli angoli tondi dello schermo. */
class RecFrame(context: Context, red: Int) : View(context) {
    private val stroke = 4 * resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        color = red
    }
    private var radius = 0f

    init {
        visibility = GONE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 31) {
            radius = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
            invalidate()
        }
        return insets
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val half = stroke / 2
        val r = (radius - half).coerceAtLeast(0f)
        canvas.drawRoundRect(half, half, width - half, height - half, r, r, paint)
    }
}

/**
 * Il logo in mezzo ai valori: una videocamera. Toccandola si apre il menu di lato e lei si trasforma in una ×, che lo
 * chiude: il corpo e l'obiettivo sono due quadrilateri, e ognuno diventa una delle due barre.
 */
class LogoButton(context: Context, private val tint: Int, private val back: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    /** 0 = la videocamera, 1 = la ×. */
    private var shape = 0f
    private var animator: ValueAnimator? = null

    var open = false
        set(value) {
            if (field == value) return
            field = value
            describe()
            animator?.cancel()
            animator = ValueAnimator.ofFloat(shape, if (value) 1f else 0f).apply {
                duration = 260
                addUpdateListener {
                    shape = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

    init {
        isClickable = true
        isFocusable = true
        describe()
    }

    private fun describe() {
        contentDescription = if (open) "Chiudi il menu" else "Apri il menu con tutte le impostazioni"
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        alpha = if (isPressed) 0.6f else 1f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        paint.style = Paint.Style.FILL
        paint.color = back
        canvas.drawCircle(width / 2f, height / 2f, side / 2, paint)
        // il disegno è in una griglia di 24, grande sei decimi del tondo
        val unit = side * 0.62f / 24
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.rotate(90 * shape)
        canvas.scale(unit, unit)
        canvas.translate(-12f, -12f)
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.color = tint
        paint.strokeWidth = 2.4f + 0.4f * shape
        for ((from, to) in listOf(BODY to BAR, LENS to OTHER_BAR)) {
            path.rewind()
            for (i in 0 until 4) {
                val x = from[i * 2] + (to[i * 2] - from[i * 2]) * shape
                val y = from[i * 2 + 1] + (to[i * 2 + 1] - from[i * 2 + 1]) * shape
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            canvas.drawPath(path, paint)
        }
        canvas.restore()
    }

    private companion object {
        // i quattro angoli, in senso orario da in alto a sinistra
        val BODY = floatArrayOf(2.5f, 7f, 14f, 7f, 14f, 17f, 2.5f, 17f)
        val LENS = floatArrayOf(18f, 11f, 21.8f, 8f, 21.8f, 16f, 18f, 13f)
        val BAR = floatArrayOf(5f, 5f, 19f, 19f, 19f, 19f, 5f, 5f)
        val OTHER_BAR = floatArrayOf(5f, 19f, 19f, 5f, 19f, 5f, 5f, 19f)
    }
}

/** Il pulsante della registrazione come sulla fotocamera: un tondo rosso nell'anello, quadrato mentre registra. */
class RecButton(context: Context, private val red: Int, private val ring: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val square = RectF()

    var recording = false
        set(value) {
            if (field != value) { field = value; invalidate() }
            contentDescription = if (value) "Ferma la registrazione" else "Avvia la registrazione"
        }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Avvia la registrazione"
    }

    /** Premuto si scurisce un po', così si sente che ha preso il tocco. */
    override fun drawableStateChanged() {
        super.drawableStateChanged()
        alpha = if (isPressed) 0.6f else 1f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.1f
        paint.color = ring
        canvas.drawCircle(cx, cy, r * 0.92f, paint)
        paint.style = Paint.Style.FILL
        paint.color = red
        if (recording) {
            val side = r * 0.42f
            square.set(cx - side, cy - side, cx + side, cy + side)
            canvas.drawRoundRect(square, r * 0.12f, r * 0.12f, paint)
        } else {
            canvas.drawCircle(cx, cy, r * 0.74f, paint)
        }
    }
}

/**
 * Sente lo swipe di lato ovunque cominci, anche sopra un pulsante o un elenco che scorre in su e in giù.
 */
class SwipeLayout(context: Context, private val onSwipe: (right: Boolean) -> Unit) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 2
    private var downX = 0f
    private var downY = 0f
    private var done = false

    private fun follow(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                done = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX
                if (!done && abs(dx) > slop && abs(dx) > abs(e.y - downY) * 1.5f) {
                    done = true
                    onSwipe(dx > 0)
                }
            }
        }
        return done
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = follow(e)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        follow(e)
        return true
    }
}
