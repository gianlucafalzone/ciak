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
import android.view.ScaleGestureDetector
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

    /** Le proporzioni di un video 16:9 allargato, come si scrivono: «2,37:1» (la 1,33× è un terzo in più: 64/27). */
    fun ratio(squeeze: Float): String = when (squeeze) {
        1f -> "16:9"
        1.33f -> "2,37:1"
        else -> "%.2f:1".format(java.util.Locale.ITALY, aspect(16, 9, squeeze))
    }

    /** La misura più grande con quelle proporzioni che sta in [maxWidth] × [maxHeight]. */
    fun fit(maxWidth: Float, maxHeight: Float, aspect: Float): Pair<Float, Float> =
        if (maxWidth / aspect <= maxHeight) maxWidth to maxWidth / aspect else maxHeight * aspect to maxHeight
}

/** Il tempo di registrazione come su una fotocamera: «00:04:12». */
fun timecode(millis: Long): String =
    (millis / 1000).let { "%02d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) }

/**
 * Da quanto sta registrando, in millesimi. La fotocamera dà solo i secondi interi (0xD261), letti ogni 2 secondi: in
 * mezzo conta il telefono, così i secondi scattano regolari, e a ogni lettura si corregge quanto basta per stare nel secondo che dice la fotocamera.
 */
class RecClock {
    /** Può essere negativo: la registrazione può essere cominciata prima che il telefono si accendesse. */
    private var start = 0L
    private var counted = 0L

    var running = false
        private set

    /** [seconds] è l'ultimo conto letto; [pressed] quando è partita, se l'ha avviata l'app. */
    fun update(recording: Boolean, seconds: Long, now: Long, pressed: Long = now) {
        if (!recording) {
            running = false
            counted = 0
            return
        }
        if (!running) start = pressed
        running = true
        // un conto già visto è vecchio: solo quello nuovo dice a che punto è adesso
        if (seconds > 0 && seconds != counted) start = now - (now - start).coerceIn(seconds * 1000, seconds * 1000 + 999)
        counted = seconds
    }

    fun millis(now: Long): Long = if (running) (now - start).coerceAtLeast(0) else 0
}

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

/** L'ingrandimento per mettere a fuoco a mano. Solo i conti, senza Android, per le prove. */
object Magnify {
    /** Quanto ingrandisce il telefono a ogni tocco; con due dita si va da 1 a [MAX]. */
    val LEVELS = listOf(2f, 4f)
    const val MAX = 8f

    /** Un ingrandimento: del telefono ([level]), o della fotocamera se [camera] (in decimi) non è 0. */
    data class Step(val level: Float, val camera: Int = 0)
    val OFF = Step(1f)

    /** Quello dopo: prima il telefono, poi quelli della fotocamera ([cameras]), poi di nuovo l'immagine intera. */
    fun next(now: Step, cameras: List<Int>): Step {
        if (now.camera == 0) LEVELS.firstOrNull { it > now.level + 0.05f }?.let { return Step(it) }
        return cameras.firstOrNull { it > now.camera }?.let { Step(1f, it) } ?: OFF
    }

    fun label(step: Step): String = when {
        step.camera > 0 -> "Sony " + number(step.camera / 10f)
        step.level > 1f -> number(step.level)
        else -> "No"
    }

    private fun number(v: Float) = String.format(java.util.Locale.ITALIAN, "%.1f", v).removeSuffix(",0") + "×"

    /** Dove comincia un'immagine lunga [size] in uno spazio di [room], col punto [centre] (0–1) in mezzo e senza lasciare vuoti. */
    fun start(room: Float, size: Float, centre: Float): Float =
        if (size <= room) (room - size) / 2 else (room / 2 - centre * size).coerceIn(room - size, 0f)
}

/** Lo schermo della fotocamera messo sopra il video: ci sono i puntini della mappa della messa a fuoco. */
object Overlay {
    /** Si vede attraverso? Se no coprirebbe il video. */
    fun clear(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        var empty = 0
        for (i in 0 until 16) for (j in 0 until 9)
            if (bitmap.getPixel((i * 2 + 1) * bitmap.width / 32, (j * 2 + 1) * bitmap.height / 18) ushr 24 < 128) empty++
        return empty >= 36
    }

    /**
     * Quanto è grande rispetto al video, in larghezza e in altezza: il monitor della Sony è 3:2 e il video ci sta in mezzo,
     * con le bande nere, quindi lo schermo può essere più alto (o più largo) del fotogramma.
     */
    fun scale(video: Float, screen: Float): Pair<Float, Float> = if (screen < video) 1f to video / screen else screen / video to 1f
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
    private var screen: Bitmap? = null
    private var edges: Bitmap? = null
    private val wider = RectF()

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

    // ---- l'ingrandimento: con due dita, e col dito si sposta

    /** Solo a schermo intero: nella pagina le dita servono a scorrere. */
    var zoomable = false
    var zoom = 1f
        private set
    private val centre = PointF(0.5f, 0.5f)
    /** Ingrandisce la fotocamera, di tanto e attorno a questo punto: i fotogrammi arrivano già ingranditi. 0 = no. */
    var outside = 0f
        private set
    private val outsideAt = PointF(0.5f, 0.5f)
    val zoomed: Boolean get() = zoom > 1f || outside > 0f
    /** L'ingrandimento è cambiato con le dita. */
    var onZoom: () -> Unit = {}
    /** Il dito ha spostato l'immagine ingrandita dalla fotocamera: quanto, in parti dell'immagine intera. */
    var onDrag: (dx: Float, dy: Float) -> Unit = { _, _ -> }

    fun zoomTo(level: Float, at: PointF? = null) {
        outside = 0f
        zoom = level.coerceIn(1f, Magnify.MAX)
        if (zoom <= 1f) centre.set(0.5f, 0.5f) else if (at != null) centre.set(at)
        invalidate()
    }

    fun zoomOutside(level: Float, at: PointF) {
        zoomTo(1f)
        outside = level
        outsideAt.set(at)
    }

    /** Il punto dell'immagine in mezzo allo schermo. */
    fun middle(): PointF = when {
        outside > 0f -> PointF(outsideAt.x, outsideAt.y)
        target.isEmpty -> PointF(0.5f, 0.5f)
        else -> PointF((width / 2f - target.left) / target.width(), (height / 2f - target.top) / target.height())
    }

    private var lastX = Float.NaN
    private var lastY = 0f
    private var gesture = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            if (outside > 0f || target.isEmpty) return true
            val (w, h) = Anamorphic.fit(width.toFloat(), height.toFloat(), aspect())
            // il punto fra le dita resta fra le dita
            val px = (d.focusX - target.left) / target.width()
            val py = (d.focusY - target.top) / target.height()
            zoom = (zoom * d.scaleFactor).coerceIn(1f, Magnify.MAX)
            place(d.focusX - px * w * zoom, d.focusY - py * h * zoom, w * zoom, h * zoom)
            onZoom()
            return true
        }

        override fun onScaleEnd(d: ScaleGestureDetector) {
            if (outside > 0f) return
            if (zoom < 1.1f) zoomTo(1f)
            onZoom()
        }
    }).apply { isQuickScaleEnabled = false }

    /** Mette l'immagine ingrandita da [left] e [top], senza lasciare vuoti ai bordi. */
    private fun place(left: Float, top: Float, w: Float, h: Float) {
        val x = Magnify.start(width.toFloat(), w, (width / 2f - left) / w)
        val y = Magnify.start(height.toFloat(), h, (height / 2f - top) / h)
        centre.set((width / 2f - x) / w, (height / 2f - y) / h)
        target.set(x, y, x + w, y + h)
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        touchX = event.x
        touchY = event.y
        if (!zoomable || image == null) return super.onTouchEvent(event)
        scaler.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gesture = false
                lastX = event.x
                lastY = event.y
                // ingrandita, il dito sposta l'immagine e non apre il pannello
                if (zoomed) parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                gesture = true
                lastX = Float.NaN
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_POINTER_UP -> lastX = Float.NaN
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1 && zoomed) {
                val dx = event.x - lastX
                val dy = event.y - lastY
                if (lastX.isNaN()) {
                    lastX = event.x
                    lastY = event.y
                } else if (gesture || abs(dx) > slop || abs(dy) > slop) {
                    gesture = true
                    lastX = event.x
                    lastY = event.y
                    if (outside > 0f) onDrag(-dx / target.width() / outside, -dy / target.height() / outside)
                    else place(target.left + dx, target.top + dy, target.width(), target.height())
                }
            }
        }
        if (!gesture) return super.onTouchEvent(event)
        // non era un tocco: il clic non parte
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.onTouchEvent(cancel)
        cancel.recycle()
        return true
    }

    /** Dove si è toccato, da 0 a 1 dentro l'immagine; null se si è toccato fuori. */
    fun touched(): PointF? {
        if (image == null || !target.contains(touchX, touchY)) return null
        val x = (touchX - target.left) / target.width()
        val y = (touchY - target.top) / target.height()
        return if (outside > 0f) PointF((outsideAt.x + (x - 0.5f) / outside).coerceIn(0f, 1f), (outsideAt.y + (y - 0.5f) / outside).coerceIn(0f, 1f))
            else PointF(x, y)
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
        val x = if (outside > 0f) (point.x - outsideAt.x) * outside + 0.5f else point.x
        val y = if (outside > 0f) (point.y - outsideAt.y) * outside + 0.5f else point.y
        corners(target.left + target.width() * x, target.top + target.height() * y, side, side, side * 0.45f)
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

    fun show(bitmap: Bitmap?, zebra: Bitmap? = null, screen: Bitmap? = null, edges: Bitmap? = null) {
        val before = aspect()
        image = bitmap
        this.zebra = zebra
        this.screen = screen
        this.edges = edges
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
        val (fitW, fitH) = Anamorphic.fit(width.toFloat(), height.toFloat(), aspect())
        val w = fitW * zoom
        val h = fitH * zoom
        val left = Magnify.start(width.toFloat(), w, centre.x)
        val top = Magnify.start(height.toFloat(), h, centre.y)
        target.set(left, top, left + w, top + h)
        canvas.drawBitmap(bitmap, null, target, paint)
        edges?.let { canvas.drawBitmap(it, null, target, paint) }
        drawScreen(canvas, bitmap)
        drawGuides(canvas, w, h)
        drawFocus(canvas)
        if (zoomed) drawMap(canvas, fitW / fitH)
    }

    /** Lo schermo della Sony, sopra l'immagine intera: con l'ingranditore della fotocamera la mappa non c'è. */
    private fun drawScreen(canvas: Canvas, bitmap: Bitmap) {
        val layer = screen ?: return
        if (outside > 0f) return
        val (x, y) = Overlay.scale(bitmap.width.toFloat() / bitmap.height, layer.width.toFloat() / layer.height)
        wider.set(target)
        wider.inset(-target.width() * (x - 1) / 2, -target.height() * (y - 1) / 2)
        val before = canvas.save()
        canvas.clipRect(target)
        canvas.drawBitmap(layer, null, wider, paint)
        canvas.restoreToCount(before)
    }

    /** In alto a destra, in piccolo: quale parte dell'inquadratura si sta guardando. */
    private fun drawMap(canvas: Canvas, aspect: Float) {
        val w = 72 * density
        val h = w / aspect
        val right = width - 14 * density
        val top = covered + 14 * density
        fun part(from: Float, to: Float) = from.coerceIn(0f, 1f) to to.coerceIn(0f, 1f)
        val half = if (outside > 0f) 0.5f / outside else 0f
        val (x1, x2) = if (outside > 0f) part(outsideAt.x - half, outsideAt.x + half)
            else part(-target.left / target.width(), (width - target.left) / target.width())
        val (y1, y2) = if (outside > 0f) part(outsideAt.y - half, outsideAt.y + half)
            else part(-target.top / target.height(), (height - target.top) / target.height())
        path.rewind()
        path.addRect(right - w, top, right, top + h, Path.Direction.CW)
        trace(canvas, 1f, 0xCCFFFFFF.toInt())
        path.rewind()
        path.addRect(right - w + w * x1, top + h * y1, right - w + w * x2, top + h * y2, Path.Direction.CW)
        trace(canvas, 1.8f, SEARCHING)
    }

    private fun drawGuides(canvas: Canvas, w: Float, h: Float) {
        zebra?.let {
            val layer = canvas.saveLayer(target, null)
            canvas.drawBitmap(it, null, target, paint)
            canvas.drawRect(target, stripes)
            canvas.restoreToCount(layer)
        }
        // linee e mirino sono dell'inquadratura intera: su un pezzo ingrandito ingannano
        if (zoomed) return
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
