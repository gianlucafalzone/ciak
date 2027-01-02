package app.ciak

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/** «Cortometraggi»: l'elenco, e una pagina per ognuno ([ShortFilm]) da tenere aperta mentre si gira. */
class ShortsActivity : CiakActivity() {
    companion object {
        private const val WHICH = "corto"
        fun open(activity: Activity, s: ShortFilm? = null) =
            activity.startActivity(Intent(activity, ShortsActivity::class.java).putExtra(WHICH, s?.id))

        /** Il riquadro nella pagina iniziale. */
        fun entry(activity: Activity, ui: Ui, body: LinearLayout) {
            ui.menuRow(ui.card(body), "Cortometraggi", "Storie pronte da girare, fotogramma per fotogramma", R.drawable.ic_movie) { open(activity) }
        }
    }

    private lateinit var ui: Ui
    private var short: ShortFilm? = null
    private var button: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        short = ShortFilm.of(intent.getStringExtra(WHICH))
        short?.let { detail(it) } ?: list()
    }

    /** Tornando dal progetto, che può essere stato cancellato, il pulsante dice la cosa giusta. */
    override fun onResume() {
        super.onResume()
        short?.let { project(it) }
    }

    private fun picture(file: String): Bitmap? = runCatching { assets.open(file).use { BitmapFactory.decodeStream(it) } }.getOrNull()

    private fun frame(file: String, label: String): ImageView = ImageView(this).apply {
        adjustViewBounds = true
        background = ui.rounded(0xFF050605.toInt(), 10)
        clipToOutline = true
        setImageBitmap(picture(file))
        contentDescription = label
    }

    private fun about(s: ShortFilm) = "${s.frames.size} inquadrature · circa ${Dates.clock(s.seconds.toDouble())}"

    private fun list() {
        val body = ui.page("Cortometraggi", "Storie pronte da girare, fotogramma per fotogramma").body
        for (s in ShortFilm.ALL) {
            val card = ui.card(body)
            card.addView(frame(s.file(s.frames[1]), s.title), ui.lp())
            card.addView(ui.text(s.title, 18f, bold = true), ui.lp(top = 12))
            card.addView(ui.text(s.line, 14f, ui.color(R.color.muted)), ui.lp(top = 2))
            card.addView(ui.text(about(s), 13f, ui.color(R.color.accent_text)), ui.lp(top = 6, bottom = 4))
            card.isClickable = true
            card.isFocusable = true
            card.setOnClickListener { open(this, s) }
        }
        ui.menuRow(ui.card(body), "Telefono di scena", "Lo schermo si accende da solo, con l'ora, il messaggio e il colore che vuoi", R.drawable.ic_sun) { PropActivity.open(this) }
    }

    private fun detail(s: ShortFilm) {
        val body = ui.page(s.title, about(s)).body

        val story = ui.card(body, "La storia")
        for (x in s.story) story.addView(ui.text(x, 14.5f), ui.lp(bottom = 10))

        button = ui.column().also { body.addView(it, ui.lp(bottom = 14)) }

        s.frames.forEachIndexed { i, f ->
            val card = ui.card(body)
            card.addView(frame(s.file(f), "Fotogramma ${i + 1}: ${f.title}"), ui.lp())
            card.addView(ui.text("${i + 1}. ${f.title}", 17f, bold = true), ui.lp(top = 12))
            card.addView(ui.text("${f.seconds} secondi · ${f.place}", 13f, ui.color(R.color.muted)), ui.lp(top = 1, bottom = 8))
            card.addView(ui.text(f.see, 15f), ui.lp(bottom = 6))
            for ((k, v) in listOf("Lente" to f.lens, "Camera" to f.camera, "Luce" to f.light, "Azione" to f.action, "Suono" to f.sound)) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(ui.text(k, 13f, ui.color(R.color.accent_text), bold = true), LinearLayout.LayoutParams(ui.dp(66), ui.wrap))
                row.addView(ui.text(v, 14f), LinearLayout.LayoutParams(0, ui.wrap, 1f))
                card.addView(row, ui.lp(top = 5, bottom = 2))
            }
            ui.caption(card, "Come si fa", top = 14)
            f.steps.forEachIndexed { n, x -> ui.step(card, n + 1, x) }
            if (f.prop != null) card.addView(ui.soft("Telefono di scena") { PropActivity.open(this, s.propKey(i)) }, ui.lp(top = 10))
        }

        val order = ui.card(body, "In che ordine girare")
        order.addView(ui.text("Per luogo, non come nella storia: così sposti luci e cavalletto poche volte.", 13f, ui.color(R.color.muted)), ui.lp(bottom = 10))
        (listOf(s.before) + s.places.map { "$it: ${s.numbers(it).joinToString(", ")}" }).forEachIndexed { i, x -> ui.step(order, i + 1, x) }

        bullets(body, "La luce", s.light)
        pairs(body, "Le lenti", s.lenses)
        pairs(body, "Impostazioni della Sony", s.settings)
        bullets(body, "Da solo davanti alla camera", s.alone)
        bullets(body, "Suono, montaggio e colore", s.sound)
    }

    private fun bullets(body: LinearLayout, title: String, items: List<String>) {
        val card = ui.card(body, title)
        for (x in items) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(ui.text("•", 14.5f, ui.color(R.color.accent_text)), LinearLayout.LayoutParams(ui.dp(16), ui.wrap))
            row.addView(ui.text(x, 14.5f), LinearLayout.LayoutParams(0, ui.wrap, 1f))
            card.addView(row, ui.lp(bottom = 8))
        }
    }

    private fun pairs(body: LinearLayout, title: String, items: List<Pair<String, String>>) {
        val card = ui.card(body, title)
        items.forEachIndexed { i, (k, v) ->
            if (i > 0) card.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1))
            card.addView(ui.medium(ui.text(k, 15f)), ui.lp(top = 8))
            card.addView(ui.text(v, 13.5f, ui.color(R.color.muted)), ui.lp(top = 1, bottom = 8))
        }
    }

    /** Crea il progetto con le riprese da spuntare; se c'è già lo apre, senza toccare quello che si è segnato. */
    private fun project(s: ShortFilm) {
        val box = button ?: return
        val store = Store.get(this)
        val there = store.project(s.projectId) != null
        box.removeAllViews()
        box.addView(ui.button(if (there) "Apri il progetto" else "Crea il progetto con le ${s.frames.size} riprese") {
            if (store.project(s.projectId) == null) store.save(s.project())
            ProjectActivity.open(this, s.projectId)
        }, ui.lp())
        box.addView(ui.text("Le riprese da spuntare, nell'ordine in cui conviene girarle, con lente, durata e note.", 12.5f, ui.color(R.color.muted)),
            ui.lp(top = 6).apply { leftMargin = ui.dp(4) })
    }
}
