package app.ciak

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * La fotocamera dietro del telefono per «Foto coi maestri» (Camera2, senza librerie): il video dal vivo su una
 * [SurfaceTexture], qualche volta al secondo una lettura in piccolo ([Scene], coi volti che trova il telefono) e la foto intera.
 * Se ne fa una nuova ogni volta che si apre la schermata: [start], poi [stop]. [mega] sono i megapixel voluti: se il telefono non
 * li dà alle app si usa la misura normale ([sizes]).
 */
class PhotoCamera(context: Context, mega: Int, private val onScene: (Scene, Gray) -> Unit, private val onFollow: (Gray) -> Unit,
                  private val onError: (String) -> Unit) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val id: String? = runCatching {
        manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraMetadata.LENS_FACING_BACK }
            ?: manager.cameraIdList.firstOrNull()
    }.getOrNull()
    private val info: CameraCharacteristics? = id?.let { runCatching { manager.getCameraCharacteristics(it) }.getOrNull() }
    private val sensor = info?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
    private val active: Rect? = info?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
    private val map = info?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)

    val preview: Size = pick(map?.getOutputSizes(SurfaceTexture::class.java)) { it.width <= 1920 && it.height <= 1440 }
    private val small: Size = pick(map?.getOutputSizes(ImageFormat.YUV_420_888)) { it.width <= 720 }

    /** Una misura della foto; [raw] se per averla il sensore deve leggere ogni pixel da solo invece che a gruppi. */
    class Mega(val size: Size, val raw: Boolean) {
        /** Come li chiama il telefono: 12, 50, 200. */
        val label get() = (size.width.toLong() * size.height / 1e6).let { if (it < 13) it.toInt() else (it / 2).roundToInt() * 2 }
    }

    /** Le misure che il telefono dà a questa app, dalla normale alla più grande. Tanti telefoni tengono le più grandi per la loro fotocamera. */
    val sizes: List<Mega> = run {
        val normal = Mega(pick(map?.getOutputSizes(ImageFormat.JPEG)) { pixels(it) <= NORMAL }, false)
        val more = runCatching {
            jpegs(map).map { Mega(it, false) } + whole()
        }.getOrDefault(emptyList())
        listOf(normal) + more.filter { pixels(it.size) > NORMAL && abs(it.size.width / it.size.height.toFloat() - 4 / 3f) < 0.02f }
            .groupBy { it.label }.map { (_, same) -> same.minByOrNull { it.raw }!! }.sortedBy { it.label }
    }
    /** La misura in uso. */
    val chosen: Mega = sizes.firstOrNull { it.label == mega } ?: sizes[0]
    /** Si scatta con più pixel del normale: solo con la lente principale, senza zoom. */
    val big = chosen !== sizes[0]
    private val full get() = chosen.size

    private fun jpegs(m: StreamConfigurationMap?): List<Size> =
        listOfNotNull(m?.getOutputSizes(ImageFormat.JPEG), m?.getHighResolutionOutputSizes(ImageFormat.JPEG)).flatMap { it.toList() }

    private fun pixels(s: Size) = s.width.toLong() * s.height

    /** Le misure a sensore pieno: valgono solo se il telefono dichiara di saperle dare davvero. */
    private fun whole(): List<Mega> {
        if (Build.VERSION.SDK_INT < 31) return emptyList()
        val able = info?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: return emptyList()
        if (CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR !in able) return emptyList()
        val m = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION) ?: return emptyList()
        return jpegs(m).map { Mega(it, true) }
    }

    /** Quanto si può allargare e stringere con le lenti del telefono (1 = la lente principale). */
    val zooms: ClosedFloatingPointRange<Float> = info?.let {
        if (Build.VERSION.SDK_INT >= 30) it.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { r -> r.lower..r.upper } else null
    } ?: 1f..1f

    private val thread = HandlerThread("foto").apply { start() }
    private val handler = Handler(thread.looper)
    private val eye = HandlerThread("foto-occhio").apply { start() }
    private val eyeHandler = Handler(eye.looper)
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var request: CaptureRequest.Builder? = null
    private var surface: Surface? = null
    private var reader: ImageReader? = null
    private var jpeg: ImageReader? = null
    private var opening = false
    @Volatile private var closed = false
    @Volatile private var faces: List<Box> = emptyList()
    @Volatile private var turn = 90
    /** Il punto toccato, da 0 a 1 nell'immagine dritta; lo legge anche la messa a fuoco. */
    @Volatile var touch: Pair<Float, Float>? = null
        private set
    /** Si sta inseguendo una parte della scena: servono immagini più fitte e solo in bianco e nero. */
    @Volatile var following = false
    /** C'è una proposta da tenere attaccata alla scena: le letture complete si diradano e fra l'una e l'altra si segue e basta. */
    @Volatile var holding = false
    private var zoom = 1f
    private var last = 0L
    private var whole = 0L
    private var before: Scene? = null
    private var waiting: ((ByteArray?) -> Unit)? = null

    /** La misura più grande fra quelle 4:3 (il sensore intero) che vanno bene, o la più vicina al 4:3. */
    private fun pick(all: Array<Size>?, ok: (Size) -> Boolean): Size {
        val fit = all.orEmpty().filter(ok).ifEmpty { all.orEmpty().toList() }
        val best = fit.minOfOrNull { abs(it.width / it.height.toFloat() - 4 / 3f) } ?: return Size(640, 480)
        return fit.filter { abs(it.width / it.height.toFloat() - 4 / 3f) < best + 0.01f }.maxByOrNull { it.width.toLong() * it.height }!!
    }

    /** Di quanto è girato lo schermo (0, 90, 180, 270). */
    fun screen(degrees: Int) { turn = (sensor - degrees + 360) % 360 }

    // il permesso lo controlla la schermata prima di chiamare
    @SuppressLint("MissingPermission")
    fun start(texture: SurfaceTexture) {
        handler.post {
            if (closed) return@post
            val camera = id ?: return@post onError("Non trovo la fotocamera del telefono.")
            texture.setDefaultBufferSize(preview.width, preview.height)
            surface = Surface(texture)
            reader = ImageReader.newInstance(small.width, small.height, ImageFormat.YUV_420_888, 3).apply {
                setOnImageAvailableListener({ r -> look(r) }, eyeHandler)
            }
            jpeg = ImageReader.newInstance(full.width, full.height, ImageFormat.JPEG, if (big) 1 else 2).apply {
                setOnImageAvailableListener({ r ->
                    val bytes = runCatching {
                        r.acquireNextImage()?.use { image -> image.planes[0].buffer.let { b -> ByteArray(b.remaining()).also { b.get(it) } } }
                    }.getOrNull()
                    give(bytes)
                }, handler)
            }
            opening = true
            try {
                manager.openCamera(camera, object : CameraDevice.StateCallback() {
                    override fun onOpened(d: CameraDevice) {
                        opening = false
                        device = d
                        if (closed) clean() else connect(d)
                    }
                    override fun onDisconnected(d: CameraDevice) = lost(d, "La fotocamera la sta usando un'altra app.")
                    override fun onError(d: CameraDevice, error: Int) = lost(d, "La fotocamera non risponde (errore $error).")
                }, handler)
            } catch (e: Exception) {
                opening = false
                onError("Non riesco ad aprire la fotocamera.")
            }
        }
    }

    private fun lost(d: CameraDevice, message: String) {
        opening = false
        d.close()
        device = null
        session = null
        give(null)
        if (closed) clean() else onError(message)
    }

    @Suppress("DEPRECATION")
    private fun connect(d: CameraDevice) {
        val live = surface ?: return
        val look = reader?.surface ?: return
        val photo = jpeg?.surface ?: return
        try {
            request = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(live)
                addTarget(look)
                common(this)
                faceMode()?.let { set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, it) }
            }
            val state = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    if (closed || device == null) return
                    session = s
                    repeat()
                }
                override fun onConfigureFailed(s: CameraCaptureSession) = onError("Non riesco ad avviare la fotocamera.")
            }
            if (Build.VERSION.SDK_INT >= 31 && chosen.raw) {
                val outputs = listOf(OutputConfiguration(live), OutputConfiguration(look),
                    OutputConfiguration(photo).apply { addSensorPixelModeUsed(CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION) })
                d.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, { handler.post(it) }, state))
            } else d.createCaptureSession(listOf(live, look, photo), state, handler)
        } catch (e: Exception) {
            onError("Non riesco ad avviare la fotocamera.")
        }
    }

    private fun faceMode(): Int? = info?.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
        ?.filter { it != CameraMetadata.STATISTICS_FACE_DETECT_MODE_OFF }?.minOrNull()

    private fun common(b: CaptureRequest.Builder) {
        val modes = info?.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
        if (CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE in modes)
            b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        if (Build.VERSION.SDK_INT >= 30) b.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        // dove si è toccato si mette a fuoco e si misura la luce; senza tocco fa il telefono
        val spot = touch?.let { area(it) }?.let { arrayOf(it) }
        if ((info?.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0) > 0) b.set(CaptureRequest.CONTROL_AF_REGIONS, spot)
        if ((info?.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0) > 0) b.set(CaptureRequest.CONTROL_AE_REGIONS, spot)
    }

    /** Il quadratino attorno al punto toccato, nelle coordinate del sensore. */
    private fun area(p: Pair<Float, Float>): MeteringRectangle? {
        val a = seen() ?: return null
        val b = Box(p.first, p.second, p.first, p.second).turned(360 - turn)
        val side = a.width() / 10
        val x = (a.left + b.l * a.width() - side / 2).toInt().coerceIn(a.left, a.right - side)
        val y = (a.top + b.t * a.height() - side / 2).toInt().coerceIn(a.top, a.bottom - side)
        return MeteringRectangle(x, y, side, side, MeteringRectangle.METERING_WEIGHT_MAX - 1)
    }

    /** La parte del sensore che finisce nell'immagine 4:3. */
    private fun seen(): Rect? {
        val a = active ?: return null
        val ratio = small.width / small.height.toFloat()
        val w = minOf(a.width().toFloat(), a.height() * ratio)
        val h = w / ratio
        val x = (a.width() - w) / 2
        val y = (a.height() - h) / 2
        return Rect(x.toInt(), y.toInt(), (x + w).toInt(), (y + h).toInt())
    }

    private fun repeat() {
        val r = request ?: return
        runCatching {
            common(r)
            session?.setRepeatingRequest(r.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(s: CameraCaptureSession, q: CaptureRequest, result: TotalCaptureResult) {
                    val a = seen() ?: return
                    faces = result.get(CaptureResult.STATISTICS_FACES).orEmpty().filter { it.score >= 40 }.map {
                        val b = it.bounds
                        Box(((b.left - a.left) / a.width().toFloat()).coerceIn(0f, 1f), ((b.top - a.top) / a.height().toFloat()).coerceIn(0f, 1f),
                            ((b.right - a.left) / a.width().toFloat()).coerceIn(0f, 1f), ((b.bottom - a.top) / a.height().toFloat()).coerceIn(0f, 1f)).turned(turn)
                    }.filter { it.w > 0.03f && it.h > 0.02f }
                }
            }, handler)
        }
    }

    fun zoom(value: Float) = handler.post { if (!closed) { zoom = value.coerceIn(zooms.start, zooms.endInclusive); repeat() } }

    /** Il soggetto scelto col dito, o null per lasciar fare all'app. */
    fun point(p: Pair<Float, Float>?) {
        touch = p
        handler.post { if (!closed) repeat() }
    }

    /** Legge il fotogramma in piccolo: tutto al massimo sei volte al secondo (meno, se la proposta è già decisa), venti in bianco e nero quando si insegue. */
    private fun look(r: ImageReader) {
        val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return
        val now = SystemClock.elapsedRealtime()
        if (closed || now - last < (if (following || holding) 48 else 160)) { image.close(); return }
        last = now
        if (following || holding && now - whole < (if (touch == null) 600 else 160)) {
            val gray = runCatching { image.use { gray(it) } }.getOrNull() ?: return
            if (following) before = null
            if (!closed) onFollow(gray)
            return
        }
        whole = now
        val (scene, gray) = runCatching { image.use { read(it) to gray(it) } }.getOrNull() ?: return
        // il soggetto toccato si insegue, se si muove lui o il telefono
        val finger = touch
        val old = before
        if (finger != null && old?.touch != null) {
            val moved = Scene.follow(old, scene, finger)
            if (touch == finger) touch = moved
        }
        before = scene
        if (!closed) onScene(scene, gray)
    }

    private fun gray(image: Image): Gray {
        val w = image.width
        val h = image.height
        val p = image.planes[0]
        val b = p.buffer
        val deg = turn
        return Gray.read(deg, max(w, h) / minOf(w, h).toFloat(), deg % 180 == 0) { u, v ->
            (b.get((v * h).toInt().coerceIn(0, h - 1) * p.rowStride + (u * w).toInt().coerceIn(0, w - 1) * p.pixelStride).toInt() and 255) / 255f
        }
    }

    private fun read(image: Image): Scene {
        val w = image.width
        val h = image.height
        val (py, pu, pv) = image.planes
        val by = py.buffer
        val bu = pu.buffer
        val bv = pv.buffer
        val deg = turn
        return Scene.read(deg, max(w, h) / minOf(w, h).toFloat(), deg % 180 == 0, faces, touch) { u, v, out ->
            val x = (u * w).toInt().coerceIn(0, w - 1)
            val y = (v * h).toInt().coerceIn(0, h - 1)
            out[0] = (by.get(y * py.rowStride + x * py.pixelStride).toInt() and 255) / 255f
            val k = y / 2 * pu.rowStride + x / 2 * pu.pixelStride
            out[1] = ((bu.get(k).toInt() and 255) - 128) / 255f
            out[2] = ((bv.get(y / 2 * pv.rowStride + x / 2 * pv.pixelStride).toInt() and 255) - 128) / 255f
        }
    }

    /** Scatta: in [done] arriva il JPEG intero, o null se non è riuscita. */
    fun shoot(done: (ByteArray?) -> Unit) {
        handler.post {
            val d = device
            val s = session
            val target = jpeg?.surface
            if (closed || d == null || s == null || target == null || waiting != null) return@post done(null)
            waiting = done
            try {
                val b = d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                b.addTarget(target)
                common(b)
                if (Build.VERSION.SDK_INT >= 31 && chosen.raw) {
                    b.set(CaptureRequest.SENSOR_PIXEL_MODE, CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                    // a sensore pieno le coordinate sono altre: il fuoco e la luce restano quelli già trovati dal video
                    b.set(CaptureRequest.CONTROL_AF_REGIONS, null)
                    b.set(CaptureRequest.CONTROL_AE_REGIONS, null)
                }
                b.set(CaptureRequest.JPEG_ORIENTATION, turn)
                b.set(CaptureRequest.JPEG_QUALITY, 97.toByte())
                s.capture(b.build(), object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureFailed(s: CameraCaptureSession, q: CaptureRequest, f: CaptureFailure) = give(null)
                }, handler)
                // una foto enorme ci mette un po', ma non per sempre
                handler.postDelayed({ if (waiting === done) give(null) }, 20_000)
            } catch (e: Exception) {
                give(null)
            }
        }
    }

    private fun give(bytes: ByteArray?) {
        val done = waiting ?: return
        waiting = null
        done(bytes)
    }

    fun stop() {
        closed = true
        // se la fotocamera si sta ancora aprendo la chiude onOpened, appena arriva
        handler.post { if (!opening) clean() }
    }

    private fun clean() {
        runCatching { session?.close() }
        runCatching { device?.close() }
        session = null
        device = null
        give(null)
        // le letture si chiudono nel loro filo, quando nessuno le sta usando
        val r = reader
        reader = null
        eyeHandler.post { runCatching { r?.close() } }
        eye.quitSafely()
        runCatching { jpeg?.close() }
        jpeg = null
        runCatching { surface?.release() }
        surface = null
        thread.quitSafely()
    }

    private companion object {
        /** Fin qui è la misura normale (12 megapixel o poco più); oltre, lo scatto è lento e pesa tanto. */
        const val NORMAL = 17_000_000L
    }
}
