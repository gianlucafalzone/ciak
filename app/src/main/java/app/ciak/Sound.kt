package app.ciak

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import kotlin.math.abs
import kotlin.math.log10

/** I conti dell'indicatore del suono, senza Android, per le prove. */
object Sound {
    const val FLOOR = -60f
    /** Da qui giallo, e da qui rosso: 0 è il massimo, oltre il suono si rovina. */
    const val LOUD = -10f
    const val HOT = -3f
    /** I numeri sotto le barre, e dove stanno: in alto, dove serve, la scala è più larga. */
    val TICKS = listOf(-45f to 0f, -30f to 0.16f, -20f to 0.34f, -10f to 0.62f, -6f to 0.76f, -3f to 0.88f, 0f to 1f)

    /** Dove arriva la barra, da 0 a 1. */
    fun place(db: Float): Float {
        if (db <= TICKS.first().first) return 0f
        for (i in 1 until TICKS.size) {
            val (high, end) = TICKS[i]
            val (low, start) = TICKS[i - 1]
            if (db <= high) return start + (end - start) * (db - low) / (high - low)
        }
        return 1f
    }

    /** Il picco di ogni canale, in decibel sotto il massimo, nei primi [count] campioni (i canali sono alternati). */
    fun peaks(samples: ShortArray, count: Int, channels: Int): FloatArray {
        val top = IntArray(channels)
        for (i in 0 until count) top[i % channels] = maxOf(top[i % channels], abs(samples[i].toInt()))
        return FloatArray(channels) { if (top[it] == 0) FLOOR else (20 * log10(top[it] / 32768f)).coerceIn(FLOOR, 0f) }
    }

    /** La barra sale subito e scende piano (20 dB al secondo), così si riesce a leggerla. */
    fun fall(shown: Float, now: Float, seconds: Float): Float = maxOf(now, shown - 20 * seconds, FLOOR)
}

/**
 * Ascolta il microfono del telefono (o quello attaccato al telefono) e dice quanto è forte. Non registra e non salva
 * niente: i campioni si guardano e si buttano. La fotocamera il suo livello col cavo non lo manda.
 */
class Microphone(private val context: Context, private val onLevels: (FloatArray) -> Unit, private val onName: (String) -> Unit,
                 private val onFailure: () -> Unit) {
    @Volatile private var running = true
    private val main = Handler(Looper.getMainLooper())

    init {
        Thread({ listen() }, "microfono").start()
    }

    fun stop() {
        running = false
    }

    @SuppressLint("MissingPermission")
    private fun open(mask: Int): AudioRecord? = runCatching {
        val room = AudioRecord.getMinBufferSize(RATE, mask, AudioFormat.ENCODING_PCM_16BIT)
        if (room <= 0) return null
        val record = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, RATE, mask, AudioFormat.ENCODING_PCM_16BIT, room * 2)
        if (record.state == AudioRecord.STATE_INITIALIZED) record else {
            record.release()
            null
        }
    }.getOrNull()

    private fun listen() {
        val record = open(AudioFormat.CHANNEL_IN_STEREO) ?: open(AudioFormat.CHANNEL_IN_MONO)
        try {
            if (record == null) error("niente microfono")
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) error("microfono occupato")
            val channels = record.channelCount
            val buffer = ShortArray(RATE / 25 * channels) // 25 letture al secondo
            var name = ""
            while (running) {
                val count = record.read(buffer, 0, buffer.size)
                if (count < 0) error("lettura $count")
                val levels = Sound.peaks(buffer, count, channels)
                val now = name(record.routedDevice)
                main.post {
                    if (!running) return@post
                    if (now != name) {
                        name = now
                        onName(now)
                    }
                    onLevels(levels)
                }
            }
        } catch (e: Exception) {
            main.post { if (running) onFailure() }
        } finally {
            runCatching { record?.stop() }
            record?.release()
        }
    }

    private fun name(device: AudioDeviceInfo?): String = when (device?.type) {
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "Microfono USB"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Microfono con filo"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Microfono Bluetooth"
        else -> PHONE
    }

    companion object {
        private const val RATE = 48000
        const val PHONE = "Microfono del telefono"

        fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * L'indicatore: una barra a tacche per canale, verde, gialla e rossa, col picco che resta un momento. [compact]: prende la
 * misura che gli si dà, con meno numeri sotto.
 */
class SoundMeter(context: Context, private val compact: Boolean = false) : View(context) {
    var title = Microphone.PHONE
        set(value) { if (field != value) { field = value; contentDescription = "Livello del suono, $value"; invalidate() } }

    private var shown = floatArrayOf(Sound.FLOOR, Sound.FLOOR)
    private var held = shown.copyOf()
    private var heldAt = LongArray(2)
    private var last = 0L

    private val density = resources.displayMetrics.density
    private val sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1f, resources.displayMetrics)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val box = RectF()

    init {
        contentDescription = "Livello del suono, $title"
    }

    /** Spento: le barre vuote e [why] al posto del nome del microfono. */
    fun rest(why: String) {
        title = why
        shown.fill(Sound.FLOOR)
        held.fill(Sound.FLOOR)
        invalidate()
    }

    /** I livelli di adesso, uno per canale, in decibel. */
    fun show(levels: FloatArray, now: Long = android.os.SystemClock.elapsedRealtime()) {
        if (levels.size != shown.size) {
            shown = levels.copyOf()
            held = levels.copyOf()
            heldAt = LongArray(levels.size)
        }
        val seconds = ((now - last) / 1000f).coerceIn(0f, 1f)
        last = now
        for (i in levels.indices) {
            shown[i] = Sound.fall(shown[i], levels[i], seconds)
            if (levels[i] >= held[i] || now - heldAt[i] > 1500) {
                held[i] = shown[i]
                heldAt[i] = now
            }
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        if (compact) setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
        else setMeasuredDimension((176 * density).toInt(), (26 * density + 22 * sp).toInt() + (10 * density).toInt())

    private fun color(db: Float) = when {
        db < Sound.LOUD -> 0xFF2ECC40.toInt()
        db < Sound.HOT -> 0xFFFFD60A.toInt()
        else -> 0xFFE5484D.toInt()
    }

    override fun onDraw(canvas: Canvas) {
        fill.color = if (compact) 0xFF141B27.toInt() else 0xB3060A10.toInt()
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(box, 8 * density, 8 * density, fill)

        text.color = 0xFFF2F5FA.toInt()
        text.textAlign = Paint.Align.LEFT
        text.textSize = 10 * sp
        val room = width - 18 * density
        text.measureText(title).let { if (it > room) text.textSize *= room / it }
        canvas.drawText(title, 10 * density, (if (compact) 3 else 6) * density + 9 * sp, text)

        val left = (if (compact) 19 else 22) * density
        val right = width - (if (compact) 8 else 12) * density
        val span = right - left
        var top = (if (compact) 7 else 11) * density + 10 * sp
        val bar = 7 * density
        val pitch = 3 * density
        text.textSize = 8 * sp
        val edges = listOf(0f to Sound.place(Sound.LOUD), Sound.place(Sound.LOUD) to Sound.place(Sound.HOT), Sound.place(Sound.HOT) to 1f)
        val tones = listOf(color(-60f), color(Sound.LOUD), color(Sound.HOT))
        for (i in shown.indices) {
            text.color = 0xFFF2F5FA.toInt()
            canvas.drawText("${i + 1}", 10 * density, top + bar / 2 + 2.8f * sp, text)
            val reach = Sound.place(shown[i])
            val peak = Sound.place(held[i])
            for ((zone, tone) in edges.zip(tones)) {
                val (from, to) = zone
                // prima spenta per intero, poi accesa fin dove arriva il suono
                fill.color = tone
                fill.alpha = 60
                canvas.drawRect(left + span * from, top, left + span * to, top + bar, fill)
                fill.alpha = 255
                if (reach > from) canvas.drawRect(left + span * from, top, left + span * minOf(reach, to), top + bar, fill)
                if (peak > from && peak <= to) canvas.drawRect(left + span * peak - 2 * density, top, left + span * peak, top + bar, fill)
            }
            // le tacche
            fill.color = 0x99000000.toInt()
            var x = left + pitch
            while (x < right) {
                canvas.drawRect(x - 0.4f * density, top, x + 0.4f * density, top + bar, fill)
                x += pitch
            }
            top += bar + 2 * density
        }
        text.color = 0xFFC3CBD8.toInt()
        text.textAlign = Paint.Align.CENTER
        for ((db, at) in Sound.TICKS) if (!compact || db !in CROWDED) canvas.drawText(db.toInt().toString(), left + span * at, top + 8 * sp, text)
    }

    private companion object {
        /** I numeri che nello stretto si toccherebbero. */
        val CROWDED = setOf(-45f, -6f)
    }
}
