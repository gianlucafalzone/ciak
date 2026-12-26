package app.ciak

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Un posto di Parigi: le foto per vedere com'è, la ripresa da fare e il pulsante per aggiungerlo al progetto. */
class PlaceActivity : CiakActivity() {

    companion object {
        fun open(activity: Activity, projectId: String, place: String) {
            activity.startActivity(Intent(activity, PlaceActivity::class.java).putExtra("progetto", projectId).putExtra("luogo", place))
        }
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var projectId: String
    private var day = 0
    private lateinit var idea: Paris.Idea

    /** Quello che sta sopra le foto e può cambiare (il pulsante «Aggiungi»). */
    private lateinit var actions: LinearLayout

    /** Le foto da internet dentro la pagina, quando da Commons non ne arrivano. */
    private var frame: WebView? = null

    /** Cambia quando si ricaricano le foto: quello che arriva dal giro di prima si butta. */
    @Volatile private var turn = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        projectId = intent.getStringExtra("progetto") ?: ""
        val found = Photos.ideaAt(intent.getStringExtra("luogo") ?: "")
        if (found == null || store.project(projectId) == null) {
            finish()
            return
        }
        day = found.first
        idea = found.second

        val body = ui.page(idea.place, "Giorno ${day + 1} · ${idea.light.label}").body
        val what = ui.card(body, idea.what)
        val move = Moves.byId(idea.move)
        what.addView(ui.text("${idea.framing}${move?.let { " · ${it.name}" } ?: ""}\n${idea.glass}", 14f))
        what.addView(ui.text(idea.tip, 13f, ui.color(R.color.muted)), ui.lp(top = 6, bottom = 4))

        val photos = ui.card(body, "Com'è il posto")
        val list = ui.column()
        photos.addView(list, ui.lp())
        photos.addView(ui.soft("Altre foto su internet") {
            web("https://www.google.com/search?tbm=isch&q=${Uri.encode(Photos.words(idea) + " Paris")}")
        }, ui.lp(top = 10, bottom = 4))

        actions = ui.column()
        body.addView(actions, ui.lp(bottom = 16))
        if (move != null) body.addView(ui.soft("Come si fa") { MoveActivity.open(this, move.id) }, ui.lp(bottom = 16))
        load(list)
    }

    override fun onResume() {
        super.onResume()
        if (!::actions.isInitialized) return
        val project = store.project(projectId) ?: return finish()
        actions.removeAllViews()
        if (Paris.has(project, idea))
            actions.addView(ui.text("È già nel progetto.", 14f, ui.color(R.color.ok)))
        else actions.addView(ui.button("Aggiungi al progetto") {
            store.update(projectId) { Paris.add(it, day, listOf(idea)) }
            onResume()
        }, ui.lp())
    }

    override fun onDestroy() {
        turn++
        frame?.destroy()
        super.onDestroy()
    }

    private fun web(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, "Nessun browser.", Toast.LENGTH_SHORT).show() }
    }

    /** Cerca e scarica le foto una alla volta, mostrandole man mano; quelle già viste restano sul telefono. */
    private fun load(list: LinearLayout) {
        val mine = ++turn
        list.removeAllViews()
        frame?.destroy()
        frame = null
        val status = ui.text("Cerco le foto…", 13.5f, ui.color(R.color.muted))
        list.addView(status)
        val context = applicationContext
        Thread {
            var found = emptyList<Photos.Photo>()
            var shown = 0
            var failed = false
            var reason = ""
            for ((search, max) in Photos.searches(idea)) {
                if (mine != turn) return@Thread
                if (found.size >= Photos.COUNT) break
                val more = runCatching { results(context, Photos.url(search)) }
                    .getOrElse { failed = true; reason = it.message.orEmpty(); emptyList() }
                val before = found.size
                found = Photos.merge(found, more, max)
                for (photo in found.drop(before)) {
                    if (mine != turn) return@Thread
                    val bitmap = runCatching { bitmap(context, photo.image) }.getOrNull()
                    if (bitmap == null) {
                        failed = true
                        reason = "foto non scaricata"
                        continue
                    }
                    shown++
                    runOnUiThread { if (mine == turn) show(list, status, photo, bitmap) }
                }
            }
            runOnUiThread {
                if (mine != turn) return@runOnUiThread
                if (shown > 0) {
                    status.text = "Foto da Wikimedia Commons. Tocca una foto per vederla grande."
                    return@runOnUiThread
                }
                // nessuna foto da Commons: si mostrano subito quelle di internet, col motivo per poterlo segnalare
                status.text = "Foto da internet (DuckDuckGo). Da Wikimedia Commons non ne sono arrivate" +
                    (if (failed) ": $reason." else ".")
                showWeb(list)
                list.addView(ui.soft("Riprova") { load(list) }, ui.lp(top = 8))
            }
        }.start()
    }

    private fun show(list: LinearLayout, status: TextView, photo: Photos.Photo, bitmap: Bitmap) {
        val image = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            contentDescription = "Foto di ${idea.place}"
            setOnClickListener { web(photo.page) }
        }
        // sopra la riga di stato, che resta in fondo
        val at = list.indexOfChild(status)
        list.addView(image, at, ui.lp(top = if (at > 0) 10 else 0))
        list.addView(ui.text(photo.credit, 11f, ui.color(R.color.muted)), at + 1, ui.lp(top = 2, bottom = 2))
    }

    /** La ricerca per immagini di internet in un riquadro, che scorre per conto suo dentro la pagina. */
    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun showWeb(list: LinearLayout) {
        val view = runCatching { WebView(this) }.getOrNull() ?: return
        frame = view
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.webViewClient = object : WebViewClient() {
            // si resta nella pagina; i collegamenti che aprirebbero altre app si ignorano
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest) =
                request.url.scheme != "https"
        }
        view.setOnTouchListener { v, _ ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            false
        }
        list.addView(view, ui.lp(top = 8).apply { height = ui.dp(460) })
        view.loadUrl(Photos.webUrl(idea))
    }

    /** Il risultato di una ricerca: dalla memoria del telefono o da Commons. */
    private fun results(context: Context, url: String): List<Photos.Photo> {
        val file = cached(context, url)
        if (file.exists()) return Photos.parse(file.readText())
        val json = String(download(url), Charsets.UTF_8)
        val photos = Photos.parse(json)
        if (photos.isNotEmpty()) file.writeText(json)
        return photos
    }

    private fun bitmap(context: Context, url: String): Bitmap? {
        val file = cached(context, url)
        if (!file.exists()) {
            // prima in un file a parte: uno scaricato a metà non resta in memoria
            val part = File(file.path + ".parte")
            part.writeBytes(download(url))
            part.renameTo(file)
        }
        // le foto molto alte si rimpiccioliscono, per non riempire la memoria
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = if (bounds.outHeight > 1600) 2 else 1 }
        return BitmapFactory.decodeFile(file.path, options).also { if (it == null) file.delete() }
    }

    private fun cached(context: Context, url: String): File {
        val name = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(File(context.cacheDir, "foto").apply { mkdirs() }, name)
    }

    private fun download(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        // Wikimedia rifiuta chi non dice chi è
        connection.setRequestProperty("User-Agent", "Ciak/1.0 (https://github.com/${Updater.REPO}) Android")
        try {
            if (connection.responseCode != 200) error("risposta ${connection.responseCode}")
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }
}
