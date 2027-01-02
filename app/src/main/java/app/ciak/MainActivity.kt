package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import java.time.LocalDate

/**
 * La pagina iniziale: la Sony col cavo e i progetti. Riceve anche un posto condiviso da Google Maps
 * («Condividi» › Ciak): lo mette in un progetto.
 */
class MainActivity : CiakActivity() {

    private lateinit var ui: Ui
    private lateinit var store: Store
    private var offer: Release.Offer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        render()
        Updater.check(this) {
            if (it != offer) {
                offer = it
                if (!isFinishing && !isDestroyed) render()
            }
        }
    }

    /** Un posto condiviso da Google Maps o un testo con le coordinate. */
    private fun handle(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        intent.action = null
        Toast.makeText(this, "Cerco la posizione…", Toast.LENGTH_SHORT).show()
        Locate.find(text) { found ->
            if (isFinishing || isDestroyed) return@find
            if (found == null) {
                AlertDialog.Builder(this)
                    .setTitle("Posizione non trovata")
                    .setMessage("In quello che hai condiviso non trovo le coordinate. Da Google Maps tocca il posto, poi " +
                        "«Condividi» › Ciak; oppure incolla le coordinate nella pagina del posto.")
                    .setPositiveButton("OK", null)
                    .show()
                return@find
            }
            val projects = store.projects().sortedByDescending { it.start ?: LocalDate.MIN }
            fun add(p: Project) {
                val spot = Spot(newId(), found.name.ifEmpty { "Nuovo posto" }, found.lat, found.lon)
                store.update(p.id) { it.copy(spots = it.spots + spot) }
                SpotActivity.open(this, p.id, spot.id)
            }
            when {
                projects.isEmpty() -> ProjectEditor.edit(this, null) { add(it) }
                projects.size == 1 -> add(projects[0])
                else -> AlertDialog.Builder(this)
                    .setTitle("«${found.name.ifEmpty { "Il posto" }}» in quale progetto?")
                    .setItems(projects.map { it.name }.toTypedArray()) { _, i -> add(projects[i]) }
                    .show()
            }
        }
    }

    private fun render() {
        val (menu, dot) = ui.menuButton(ui.color(R.color.ink), ui.color(R.color.selected)) {
            startActivity(Intent(this, MenuActivity::class.java))
        }
        // il pallino: un aggiornamento da installare o una novità da leggere
        dot.visibility = if (offer != null || News.unseen(this)) android.view.View.VISIBLE else android.view.View.GONE
        val projects = store.projects().sortedWith(compareByDescending<Project> { it.start ?: LocalDate.MIN }.thenByDescending { it.created })
        val page = ui.page("Le tue riprese", if (projects.isEmpty()) "Pianifica, gira, ritrova le clip"
            else if (projects.size == 1) "1 progetto" else "${projects.size} progetti", back = false, label = "CIAK", trail = menu)
        val body = page.body

        sonyCard(body)
        MovesEntry.card(this, ui, body)
        LightsActivity.entry(this, ui, body)
        PhotoActivity.entry(this, ui, body)
        ShortsActivity.entry(this, ui, body)

        fun create() = ProjectEditor.edit(this, null) { ProjectActivity.open(this, it.id) }
        val head = ui.row()
        head.addView(ui.text("Progetti", 20f, bold = true), LinearLayout.LayoutParams(0, ui.wrap, 1f))
        if (projects.isNotEmpty()) head.addView(ui.chip("+  Nuovo", ui.color(R.color.on_primary), ui.color(R.color.primary)) { create() })
        body.addView(head, ui.lp(top = 10, bottom = 12).apply { leftMargin = ui.dp(4) })

        if (projects.isEmpty()) {
            val card = ui.card(body)
            card.addView(ui.badge(R.drawable.ic_movie, ui.color(R.color.accent_text), 52), LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)))
            card.addView(ui.text("Comincia dal primo", 19f, bold = true), ui.lp(top = 12))
            card.addView(ui.text("Un progetto è un viaggio, un evento, un corto: i posti dove girare con la luce di ogni " +
                "giorno, le riprese da fare e, dopo, le clip girate.", 14.5f, ui.color(R.color.muted)), ui.lp(top = 4))
            card.addView(ui.button("Nuovo progetto") { create() }, ui.lp(top = 16, bottom = 4))
        }
        for (p in projects) projectCard(body, p)
    }

    /** La Sony in primo piano: scura nei due temi, col diaframma disegnato dietro. */
    private fun sonyCard(body: LinearLayout) {
        val white = ui.color(R.color.on_header)
        val box = FrameLayout(this)
        val back = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ui.color(R.color.stage_start), ui.color(R.color.stage_end)))
            .apply { cornerRadius = ui.dpf(26f) }
        box.background = RippleDrawable(ColorStateList.valueOf(ui.color(R.color.ripple)), back, ui.rounded(0xFFFFFFFF.toInt(), 26))
        box.clipToOutline = true
        box.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_aperture)
            imageTintList = ColorStateList.valueOf(0x334DB5FF)
        }, FrameLayout.LayoutParams(ui.dp(190), ui.dp(190), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = -ui.dp(44) })
        val texts = ui.column().apply { setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20)) }
        texts.addView(ui.text("La tua Sony", 22f, white, bold = true))
        texts.addView(ui.text("Video dal vivo, registrazione, impostazioni e clip, col cavo o col Wi-Fi", 14f, ui.color(R.color.on_header_muted)),
            ui.lp(top = 4).apply { rightMargin = ui.dp(90) })
        val buttons = ui.row()
        buttons.addView(ui.pillButton("Collega", ui.color(R.color.on_primary), ui.color(R.color.primary)) { openSony() },
            LinearLayout.LayoutParams(ui.wrap, ui.wrap))
        buttons.addView(ui.pillButton("Prova senza", white, ui.color(R.color.on_header_chip)) {
            startActivity(camera().putExtra(CameraActivity.DEMO, true))
        }.apply { contentDescription = "Prova senza fotocamera" }, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { leftMargin = ui.dp(8) })
        texts.addView(buttons, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { topMargin = ui.dp(16) })
        box.addView(texts)
        box.setOnClickListener { openSony() }
        body.addView(box, ui.lp(bottom = 16))
    }

    private fun openSony() = startActivity(camera())

    /** Se la fotocamera è già aperta sotto (si è venuti da «Progetti») si torna a quella: due insieme si ruberebbero il cavo. */
    private fun camera() = Intent(this, CameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)

    /** Un progetto: quando, quanto manca e quante riprese sono già girate. */
    private fun projectCard(body: LinearLayout, p: Project) {
        val card = ui.card(body)
        card.foreground = RippleDrawable(ColorStateList.valueOf(ui.color(R.color.ripple)), null, ui.rounded(0xFFFFFFFF.toInt(), 22))
        card.isClickable = true
        card.setOnClickListener { ProjectActivity.open(this, p.id) }
        val top = ui.row()
        val texts = ui.column()
        texts.addView(ui.text(p.name, 18f, bold = true))
        texts.addView(ui.text(Dates.range(p.start, p.end), 13.5f, ui.color(R.color.muted)), ui.lp(top = 2))
        top.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        val left = Dates.countdown(p.start, p.end, LocalDate.now())
        if (left.isNotEmpty()) {
            val now = left == "Adesso"
            top.addView(ui.pill(left, ui.color(if (now) R.color.primary else R.color.selected), ui.color(if (now) R.color.on_primary else R.color.ink)),
                LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { leftMargin = ui.dp(10) })
        }
        card.addView(top, ui.lp())
        val total = p.shots.size
        val done = p.shots.count { p.isDone(it) }
        if (total > 0) {
            val bar = LinearLayout(this).apply { background = ui.rounded(ui.color(R.color.selected), 3) }
            if (done > 0) bar.addView(View(this).apply { background = ui.rounded(ui.color(R.color.accent), 3) },
                LinearLayout.LayoutParams(0, ui.match, done.toFloat()))
            if (done < total) bar.addView(View(this), LinearLayout.LayoutParams(0, ui.match, (total - done).toFloat()))
            card.addView(bar, ui.lp(height = ui.dp(6), top = 14))
        }
        card.addView(ui.text(when {
            total == 0 -> "Ancora nessuna ripresa"
            done == total -> "Tutto girato ($total)"
            else -> "$done di $total girate"
        }, 12.5f, ui.color(R.color.muted)), ui.lp(top = if (total > 0) 8 else 10))
    }
}
