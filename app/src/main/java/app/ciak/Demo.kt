package app.ciak

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Una A7 IV finta, per vedere e provare Ciak senza la fotocamera. Parla come quella vera (le stesse transazioni PTP),
 * così girano davvero la ghiera, la registrazione, il fuoco col tocco e lo zoom, non delle schermate a parte.
 * [paint] disegna l'inquadratura (un JPEG) com'è adesso; [clock] dà i millisecondi.
 */
class DemoCamera(private val paint: (Look) -> ByteArray = { DemoScene.jpeg(it) },
                 private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
                 private val dots: (Look) -> ByteArray = { DemoScene.map(it) }) : PtpLink() {

    /** Com'è l'immagine adesso. [exposure] in stop (0 = giusta), [focus] da 0 (il ciak, vicino) a 1 (il mare, lontano). */
    class Look(val seconds: Float, val exposure: Float, val focus: Float, val profile: Int, val white: Int,
               val zoom: Float, val x: Float, val y: Float, val blink: Boolean, val cropped: Boolean, val assist: Boolean,
               val map: Boolean)

    private class Setting(val type: Int, var value: Long, val choices: List<Long> = emptyList(), val writable: Boolean = choices.isNotEmpty())

    override val via = "per prova"
    override val video get() = true

    private val started = clock()
    private val settings = linkedMapOf(
        0x500E to Setting(6, VIDEO),
        0xD23F to Setting(2, 11, (0L..11L).toList()),
        0xD241 to Setting(2, 8, listOf(0xB, 8, 9, 0xE, 0xF)),
        0xD286 to Setting(2, 6, listOf(4, 6)),
        0xD20D to Setting(6, shutter(50), listOf(25, 30, 40, 50, 60, 80, 100, 125, 160, 200, 250, 320, 400, 500, 1000).map { shutter(it) }),
        0x5007 to Setting(4, 400, listOf(280, 320, 350, 400, 450, 500, 560, 630, 710, 800, 900, 1000, 1100, 1300, 1400, 1600)),
        0xD21E to Setting(6, 800, listOf(0xFFFFFF, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200,
            4000, 5000, 6400, 8000, 10000, 12800, 25600, 51200)),
        0x5010 to Setting(3, 0, listOf(3000, 2000, 1000, 700, 300, 0, -300, -700, -1000, -2000, -3000)),
        0x5005 to Setting(4, 4, listOf(2, 4, 0x8011, 0x8010, 6, 0x8001)),
        0x500A to Setting(4, AF_C, listOf(2, AF_C, 1)),
        0x500B to Setting(4, 0x8001, listOf(0x8001, 0x8002, 0x8004)),
        0xD201 to Setting(2, 1, listOf(1, 0x1F, 0x11, 0x12, 0x13)),
        Ptp.FOCUS_AREA to Setting(4, 1, listOf(1, 2, 3, 0x101, 0x102, 0x103)),
        Ptp.MAGNIFIER to Setting(8, ONE, listOf(ONE, 59L shl 32, 117L shl 32)),
        0xD218 to Setting(1, 87),
        Ptp.SUPER35 to Setting(2, 1, listOf(1, 2, 3)),
        Ptp.GAMMA to Setting(2, 1, listOf(1, 2)),
        Ptp.FOCUS_MAP to Setting(2, 1, listOf(1, 2)),
        Ptp.MAGNIFIER_TIME to Setting(2, 0xFF, listOf(2, 5, 0xFF)),
        Ptp.MAGNIFIER_AF to Setting(2, 2, listOf(1, 2)),
        Ptp.MAGNIFIER_START to Setting(4, 10, listOf(10, 59, 117)),
        Ptp.SCREEN_MODE to Setting(2, 0, listOf(0, 1)),
        0xD249 to Setting(6, 3596),
    )

    private var recording = -1L
    private var spent = 0L
    private var touched = false
    private var half = false
    private var shot = -1000L
    /** La messa a fuoco va da [from] a [to] in [MOVE] millisecondi. */
    private var from = 0f
    private var to = 0f
    private var moving = -MOVE

    /** Foto o video: sulla fotocamera vera lo decide la sua ghiera. */
    var photo: Boolean
        @Synchronized get() = settings.getValue(0x500E).value == PHOTO
        @Synchronized set(on) {
            stop()
            settings.getValue(0x500E).value = if (on) PHOTO else VIDEO
        }

    override fun close() {}

    @Synchronized
    override fun call(code: Int, vararg params: Int, send: ByteArray?, timeout: Int): Answer {
        val answer = when (code) {
            Ptp.OPEN_SESSION, Ptp.CLOSE_SESSION, Ptp.SONY_CONNECT -> done()
            Ptp.GET_DEVICE_INFO -> done(info())
            Ptp.SONY_EXT_INFO -> done(Out().u16(300).u16s(settings.keys.toList()).u16s(BUTTONS).bytes())
            Ptp.SONY_ALL_PROPS -> done(props())
            Ptp.GET_OBJECT_INFO -> done()
            Ptp.GET_OBJECT -> done(frame())
            Ptp.SCREEN -> if (settings.getValue(Ptp.SCREEN_MODE).value == 1L) done(screen()) else Answer(0x200F, IntArray(0), ByteArray(0))
            Ptp.SONY_SET_A -> set(params[0], send ?: ByteArray(0))
            Ptp.SONY_SET_B -> press(params[0], send ?: ByteArray(0))
            else -> Answer(0x2005, IntArray(0), ByteArray(0))
        }
        record(code, params, send, answer)
        return answer
    }

    private fun done(data: ByteArray = ByteArray(0)) = Answer(Ptp.OK, IntArray(0), data)

    private fun set(code: Int, send: ByteArray): Answer {
        val s = settings[code] ?: return Answer(0x200A, IntArray(0), ByteArray(0))
        val r = Ptp.Reader(send)
        s.value = when (s.type) {
            1, 2 -> r.u8().toLong()
            3 -> r.u16().toShort().toLong()
            4 -> r.u16().toLong()
            8 -> r.u64()
            else -> r.u32()
        }
        if (code == Ptp.FOCUS_AREA && s.value in Ptp.FIXED_AREAS) aim(0f)
        return done()
    }

    private fun press(code: Int, send: ByteArray): Answer {
        val r = Ptp.Reader(send)
        val auto = settings.getValue(0x500A).value != 1L
        when (code) {
            Ptp.SONY_MOVIE -> if (r.u16() == 2) { if (!photo && recording < 0) recording = clock() } else stop()
            Ptp.SONY_HALF_PRESS -> half = r.u16() == 2
            Ptp.SONY_SHUTTER -> if (r.u16() == 2 && photo) {
                shot = clock()
                settings.getValue(0xD249).value--
            }
            Ptp.SONY_TOUCH, Ptp.SONY_AF_AREA -> if (auto) {
                val y = r.u16() / 480f
                val x = r.u16() / 640f
                touched = code == Ptp.SONY_TOUCH
                aim(if (DemoScene.near(DemoScene.inside(x, cropped()), DemoScene.inside(y, cropped()))) 0f else 1f)
            }
            Ptp.SONY_TOUCH_CANCEL -> if (r.u16() == 2) {
                touched = false
                aim(0f)
            }
        }
        return done()
    }

    /** Usa solo il centro del sensore: se lo si chiede, o in 4K a 50p, come la A7 IV. */
    private fun cropped() = settings.getValue(Ptp.SUPER35).value == 2L ||
        (settings.getValue(0xD286).value == 4L && settings.getValue(0xD241).value in listOf(8L, 0xBL, 0xEL))

    private fun stop() {
        if (recording >= 0) spent += (clock() - recording) / 1000
        recording = -1
    }

    private fun aim(focus: Float) {
        from = focus()
        to = focus
        moving = clock()
    }

    private fun focus(): Float {
        val t = ((clock() - moving) / MOVE.toFloat()).coerceIn(0f, 1f)
        return from + (to - from) * t * t * (3 - 2 * t)
    }

    /** Come 0xD213: 1 = niente, 5 = sta cercando, 6 e 2 = a fuoco. */
    private fun found(): Long = when {
        settings.getValue(0x500A).value == 1L || (photo && !half) -> 1
        clock() - moving < MOVE -> 5
        settings.getValue(0x500A).value == AF_C -> 6
        else -> 2
    }

    /** Quanto è più chiara (o scura) del giusto, in stop; con gli ISO automatici conta solo la compensazione. */
    private fun exposure(): Float {
        val iso = settings.getValue(0xD21E).value
        if (iso == 0xFFFFFFL) return settings.getValue(0x5010).value / 1000f
        fun log2(v: Float) = ln(v) / ln(2f)
        val time = settings.getValue(0xD20D).value and 0xFFFF
        return log2(iso / 800f) + 2 * log2(400f / settings.getValue(0x5007).value) + log2(50f / time)
    }

    private fun look(): Look {
        val zoom = settings.getValue(Ptp.MAGNIFIER).value
        val now = clock()
        return Look((now - started) / 1000f, exposure(), focus(), settings.getValue(0xD23F).value.toInt(),
            settings.getValue(0x5005).value.toInt(), (zoom ushr 32) / 10f, (zoom ushr 16 and 0xFFFF) / 640f, (zoom and 0xFFFF) / 480f,
            now - shot < 150, cropped(), settings.getValue(Ptp.GAMMA).value == 2L,
            !photo && settings.getValue(Ptp.FOCUS_MAP).value == 2L)
    }

    private fun screen(): ByteArray {
        val png = dots(look())
        return Out().u32(16).u32(png.size.toLong()).u32(0).u32(0).raw(png).bytes()
    }

    private fun frame(): ByteArray {
        val jpeg = paint(look())
        return Out().u32(16).u32(jpeg.size.toLong()).u32(0).u32(0).raw(jpeg).bytes()
    }

    private fun info(): ByteArray = Out().u16(100).u32(0x11).u16(100).text("").u16(0)
        .u16s(listOf(Ptp.SONY_CONNECT, Ptp.SONY_EXT_INFO, Ptp.SONY_SET_A, Ptp.SONY_SET_B, Ptp.SONY_ALL_PROPS))
        .u16s(emptyList()).u16s(emptyList()).u16s(emptyList()).u16s(emptyList())
        .text("Sony Corporation").text("ILCE-7M4").text("di prova").text("").bytes()

    private fun props(): ByteArray {
        val seconds = if (recording < 0) 0 else (clock() - recording) / 1000
        val all = settings + mapOf(
            0xD0D0 to Setting(2, settings.getValue(0xD286).value),
            Ptp.CROPPING to Setting(2, if (cropped()) 2 else 1),
            0xD197 to Setting(2, if (recording < 0) 1 else 2),
            0xD261 to Setting(6, seconds),
            0xD24A to Setting(6, (ROOM - spent - seconds).coerceAtLeast(0)),
            Ptp.FOCUS_FOUND to Setting(2, found()),
            Ptp.TOUCH_READY to Setting(2, if (settings.getValue(0x500A).value == 1L) 0 else 1),
            Ptp.TOUCH_ACTIVE to Setting(2, if (touched) 1 else 0),
        )
        val out = Out().u32(all.size.toLong()).u32(0)
        for ((code, s) in all) {
            out.u16(code).u16(s.type).u8(if (s.writable) 1 else 0).u8(if (code == Ptp.FOCUS_MAP && photo) 0 else 1)
            repeat(2) { out.raw(Ptp.value(s.type, s.value)) }
            if (s.choices.isEmpty()) out.u8(0)
            else {
                out.u8(2)
                // come la fotocamera col protocollo 300: l'elenco due volte, quello che si può scrivere e quello che si può leggere
                repeat(2) {
                    out.u16(s.choices.size)
                    s.choices.forEach { out.raw(Ptp.value(s.type, it)) }
                }
            }
        }
        return out.bytes()
    }

    /** Scrive i numeri come li manda la fotocamera. */
    private class Out {
        private val b = ByteArrayOutputStream()
        fun raw(v: ByteArray) = apply { b.write(v, 0, v.size) }
        fun u8(v: Int) = apply { b.write(v) }
        fun u16(v: Int) = raw(Ptp.value(4, v.toLong()))
        fun u32(v: Long) = raw(Ptp.value(6, v))
        fun u16s(v: List<Int>) = apply { u32(v.size.toLong()); v.forEach { u16(it) } }
        fun text(v: String) = apply {
            if (v.isEmpty()) u8(0) else {
                u8(v.length + 1)
                v.forEach { u16(it.code) }
                u16(0)
            }
        }
        fun bytes(): ByteArray = b.toByteArray()
    }

    companion object {
        private const val VIDEO = 0x8053L
        private const val PHOTO = 1L
        private const val AF_C = 0x8004L
        private const val ONE = (10L shl 32) or (320L shl 16) or 240L
        private const val MOVE = 600L
        /** I secondi di video che stanno sulla scheda. */
        private const val ROOM = 4200L
        private val BUTTONS = listOf(Ptp.SONY_HALF_PRESS, Ptp.SONY_SHUTTER, Ptp.SONY_MOVIE, Ptp.SONY_TOUCH, Ptp.SONY_TOUCH_CANCEL, Ptp.SONY_AF_AREA)

        private fun shutter(d: Int): Long = (1L shl 16) or d.toLong()
    }
}

/** Quello che inquadra la fotocamera finta: un ciak in primo piano e dietro il mare al tramonto, con una barca che passa. */
object DemoScene {
    private const val W = 1024
    private const val H = 576
    /** Dove sta il ciak. Senza le classi di Android, che nei test di Gradle sono vuote. */
    private object Slate {
        const val left = 600f
        const val top = 250f
        const val right = 940f
        const val bottom = 530f
    }

    /** Quel punto (da 0 a 1) è sul ciak, che è vicino, o sullo sfondo. */
    fun near(x: Float, y: Float) = x * W in Slate.left..Slate.right && y * H in Slate.top..Slate.bottom

    /** Un punto dell'inquadratura ritagliata, su quella intera: il Super 35 tiene il centro, 1,5 volte più stretto. */
    fun inside(v: Float, cropped: Boolean) = if (cropped) 0.5f + (v - 0.5f) / CROP else v

    private const val CROP = 1.5f

    fun jpeg(look: DemoCamera.Look): ByteArray {
        val picture = draw(look)
        val out = ByteArrayOutputStream(120_000)
        picture.compress(Bitmap.CompressFormat.JPEG, 85, out)
        picture.recycle()
        return out.toByteArray()
    }

    /**
     * Lo schermo della fotocamera finta: solo i puntini della mappa. Azzurri dietro il fuoco, arancioni davanti, niente dove è
     * a fuoco; ingrandendo non ci sono, come sulla Sony.
     */
    fun map(look: DemoCamera.Look): ByteArray {
        val picture = Bitmap.createBitmap(W / 2, H / 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val step = 12f
        if (look.map && look.zoom <= 1f) for (i in 0 until (picture.width / step).toInt()) for (j in 0 until (picture.height / step).toInt()) {
            val x = (i + 0.5f) * step
            val y = (j + 0.5f) * step
            when (depth(inside(x / picture.width, look.cropped), inside(y / picture.height, look.cropped), look.focus)) {
                1 -> canvas.drawCircle(x, y, 1.9f, fill(0xFF35B6FF))
                -1 -> canvas.drawCircle(x, y, 1.9f, fill(0xFFFF8A3C))
            }
        }
        val out = ByteArrayOutputStream(20_000)
        picture.compress(Bitmap.CompressFormat.PNG, 100, out)
        picture.recycle()
        return out.toByteArray()
    }

    /** Quel punto è dietro il fuoco (1), davanti (−1) o a fuoco (0). */
    fun depth(x: Float, y: Float, focus: Float): Int = when {
        near(x, y) -> if (focus > 0.2f) -1 else 0
        else -> if (focus < 0.8f) 1 else 0
    }

    private fun draw(look: DemoCamera.Look): Bitmap {
        val raw = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(raw)
        // l'ingranditore: si ridisegna più grande, quindi resta nitido come quello vero
        val crop = if (look.cropped) CROP else 1f
        val zoom = max(1f, look.zoom) * crop
        fun start(at: Float, size: Int): Float {
            val margin = (size - size / crop) / 2
            return (inside(at, look.cropped) * size - size / zoom / 2).coerceIn(margin, size - margin - size / zoom)
        }
        val left = start(look.x, W)
        val top = start(look.y, H)
        fun view(c: Canvas) {
            c.scale(zoom, zoom)
            c.translate(-left, -top)
        }
        layer(canvas, abs(look.focus - 1) * 7 * zoom, ::view) { far(it, look.seconds) }
        layer(canvas, abs(look.focus) * 9 * zoom, ::view) { near(it, look.seconds) }
        if (look.blink) canvas.drawColor(0xFF000000.toInt())

        val shown = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        Canvas(shown).drawBitmap(raw, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(develop(look)) })
        raw.recycle()
        return shown
    }

    /** Sfocato: si disegna in piccolo e si ingrandisce. */
    private fun layer(canvas: Canvas, blur: Float, view: (Canvas) -> Unit, draw: (Canvas) -> Unit) {
        if (blur < 1.2f) {
            canvas.save()
            view(canvas)
            draw(canvas)
            canvas.restore()
            return
        }
        val small = Bitmap.createBitmap((W / blur).toInt().coerceAtLeast(8), (H / blur).toInt().coerceAtLeast(5), Bitmap.Config.ARGB_8888)
        Canvas(small).apply {
            scale(small.width / W.toFloat(), small.height / H.toFloat())
            view(this)
            draw(this)
        }
        canvas.drawBitmap(small, null, RectF(0f, 0f, W.toFloat(), H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        small.recycle()
    }

    /** L'esposizione, il bianco e il profilo: coi Log l'immagine è slavata, come dal vero, se non c'è l'assistenza gamma. */
    private fun develop(look: DemoCamera.Look): ColorMatrix {
        val light = 2f.pow(look.exposure / 2.2f).coerceIn(0.05f, 6f)
        val (red, blue) = when (look.white) {
            0x8011 -> 1.12f to 0.86f
            0x8010 -> 1.06f to 0.93f
            6 -> 0.74f to 1.3f
            0x8001 -> 0.82f to 1.2f
            else -> 1f to 1f
        }
        val log = look.profile in 7..10 && !look.assist
        val matrix = ColorMatrix().apply { setSaturation(if (log) 0.5f else if (look.profile == 0) 1.1f else 1f) }
        val contrast = if (log) 0.6f else 1f
        val lift = if (log) 62f else 0f
        matrix.postConcat(ColorMatrix(floatArrayOf(
            light * red * contrast, 0f, 0f, 0f, lift,
            0f, light * contrast, 0f, 0f, lift,
            0f, 0f, light * blue * contrast, 0f, lift,
            0f, 0f, 0f, 1f, 0f)))
        return matrix
    }

    private fun fill(color: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt() }

    private fun far(c: Canvas, t: Float) {
        val sea = 330f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, sea, intArrayOf(0xFF1D3F73.toInt(), 0xFF6E7FA8.toInt(), 0xFFF0A36B.toInt(), 0xFFFFD79A.toInt()),
            floatArrayOf(0f, 0.45f, 0.82f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), sea, p)
        // il sole, che è quello che fa scattare la zebra
        p.shader = RadialGradient(330f, 262f, 170f, intArrayOf(0xFFFFFBEA.toInt(), 0xCCFFE2A8.toInt(), 0x00FFC070), floatArrayOf(0f, 0.22f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(330f, 262f, 170f, p)
        p.shader = null
        c.drawCircle(330f, 262f, 30f, fill(0xFFFFFFF4))
        // le nuvole, che vanno piano
        for (i in 0 until 5) {
            val x = ((i * 270 + t * (5 + i)) % (W + 320)) - 160
            val y = 60f + i * 31 % 110
            for (k in 0 until 4) c.drawOval(x - 90 + k * 38, y - 9 - (k % 2) * 7, x + 20 + k * 38, y + 10, fill(0x66FFE3CC))
        }
        // le colline
        c.drawPath(Path().apply {
            moveTo(0f, sea); lineTo(0f, 282f); quadTo(90f, 238f, 190f, 296f); quadTo(240f, 318f, 300f, sea); close()
        }, fill(0xFF41506F))
        c.drawPath(Path().apply {
            moveTo(560f, sea); quadTo(700f, 250f, 820f, 268f); quadTo(930f, 222f, 1024f, 250f); lineTo(1024f, sea); close()
        }, fill(0xFF344261))
        // il faro
        c.drawPath(Path().apply { moveTo(112f, 268f); lineTo(118f, 196f); lineTo(138f, 196f); lineTo(144f, 268f); close() }, fill(0xFFE9E4DA))
        c.drawRect(116f, 214f, 140f, 226f, fill(0xFFB5403C))
        c.drawRect(114f, 240f, 142f, 252f, fill(0xFFB5403C))
        c.drawRect(119f, 184f, 137f, 196f, fill(if (t % 3 < 0.5f) 0xFFFFF6C4 else 0xFF6E6A60))
        c.drawPath(Path().apply { moveTo(116f, 184f); lineTo(128f, 173f); lineTo(140f, 184f); close() }, fill(0xFF8E2F2C))
        // il mare, col riflesso del sole che trema
        p.shader = LinearGradient(0f, sea, 0f, H.toFloat(), 0xFF8B7C8C.toInt(), 0xFF14304F.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, sea, W.toFloat(), H.toFloat(), p)
        p.shader = null
        for (i in 0 until 26) {
            val y = sea + 5 + i * 9.2f
            val half = 16 + i * 3.2f + 12 * sin(t * 2.1f + i * 1.7f)
            val x = 330 + 9 * sin(t * 1.3f + i * 0.9f)
            c.drawRoundRect(x - half, y, x + half, y + 2.6f, 2f, 2f, fill(if (i < 7) 0xE6FFE9BE else 0x99FFD9A0))
        }
        for (i in 0 until 40) {
            val x = (i * 137 + t * 6) % W
            val y = sea + 14 + i * 53 % 220
            c.drawRoundRect(x, y, x + 26 + i % 5 * 8, y + 1.6f, 1f, 1f, fill(0x40FFFFFF))
        }
        // la barca a vela
        c.save()
        c.translate((t * 9 + 420) % (W + 160) - 80, sea + 18 + 2 * sin(t * 1.6f))
        c.rotate(2 * sin(t * 1.1f))
        c.drawPath(Path().apply { moveTo(-30f, 0f); lineTo(32f, 0f); lineTo(22f, 12f); lineTo(-22f, 12f); close() }, fill(0xFF5A2F2A))
        c.drawRect(-1f, -62f, 1f, 0f, fill(0xFF3A2A26))
        c.drawPath(Path().apply { moveTo(3f, -60f); lineTo(3f, -5f); lineTo(30f, -5f); close() }, fill(0xFFFDF6EA))
        c.drawPath(Path().apply { moveTo(-3f, -52f); lineTo(-3f, -5f); lineTo(-24f, -5f); close() }, fill(0xFFE9DCC8))
        c.restore()
    }

    /** Il ciak appoggiato su un muretto: le scritte piccole servono a vedere se il fuoco è giusto. */
    private fun near(c: Canvas, t: Float) {
        c.drawRect(540f, 524f, W.toFloat(), H.toFloat(), fill(0xFF6B5647))
        c.drawRect(540f, 524f, W.toFloat(), 531f, fill(0xFF8F7562))
        c.drawRoundRect(606f, 528f, 946f, 538f, 4f, 4f, fill(0x55000000))
        val body = RectF(Slate.left, Slate.top + 62, Slate.right, Slate.bottom)
        c.drawRoundRect(body, 8f, 8f, fill(0xFF1B1F26))
        // l'asta, che ogni tanto batte
        fun stripes(top: Float) {
            c.save()
            c.clipRect(Slate.left, top, Slate.right, top + 28)
            c.drawRect(Slate.left, top, Slate.right, top + 28, fill(0xFFF4F1EA))
            for (i in -1..7) c.drawPath(Path().apply {
                val x = Slate.left + i * 52
                moveTo(x, top + 28); lineTo(x + 26, top + 28); lineTo(x + 50, top); lineTo(x + 24, top); close()
            }, fill(0xFF15181D))
            c.restore()
        }
        stripes(Slate.top + 34)
        val beat = t % 8
        c.save()
        c.rotate(if (beat < 0.25f) -14 * (1 - beat * 4) else if (beat > 7) -14 * (beat - 7) else 0f, Slate.left + 6, Slate.top + 34)
        stripes(Slate.top + 5)
        c.restore()

        val line = fill(0x66FFFFFF)
        val write = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4F1EA.toInt(); typeface = Typeface.DEFAULT_BOLD }
        fun field(label: String, value: String, x: Float, y: Float, size: Float) {
            write.textSize = 10f
            write.alpha = 170
            c.drawText(label, x, y, write)
            write.textSize = size
            write.alpha = 255
            c.drawText(value, x, y + size + 1, write)
        }
        val x = Slate.left + 16
        field("PRODUZIONE", "CIAK · prova senza fotocamera", x, Slate.top + 82, 19f)
        c.drawRect(Slate.left + 10, Slate.top + 112, Slate.right - 10, Slate.top + 113.5f, line)
        field("SCENA", "12", x, Slate.top + 130, 46f)
        field("RIPRESA", "3", x + 120, Slate.top + 130, 46f)
        field("RULLO", "A001", x + 200, Slate.top + 130, 46f)
        c.drawRect(Slate.left + 10, Slate.top + 190, Slate.right - 10, Slate.top + 191.5f, line)
        field("REGIA", "Tu", x, Slate.top + 206, 18f)
        field("FOTOCAMERA", "A7 IV finta", x + 120, Slate.top + 206, 18f)
        // la mira per il fuoco
        c.drawRect(Slate.left + 10, Slate.top + 236, Slate.right - 10, Slate.top + 237.5f, line)
        for (i in 0 until 60) c.drawRect(x + i * 2.6f, Slate.top + 246, x + i * 2.6f + 1.2f, Slate.top + 266, write)
        write.textSize = 7f
        c.drawText("Se leggi questa riga il fuoco è sul ciak", x + 170, Slate.top + 259, write)
    }
}
