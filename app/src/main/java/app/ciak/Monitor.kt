package app.ciak

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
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

/** Il video dal vivo: il fotogramma intero, in mezzo, allargato di [squeeze] se la lente è anamorfica. */
class LiveView(context: Context) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()
    private var image: Bitmap? = null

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

    fun show(bitmap: Bitmap?) {
        val before = aspect()
        image = bitmap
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
