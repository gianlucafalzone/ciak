package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import java.time.LocalDate

/**
 * La pagina iniziale: la Sony col cavo e i progetti. Riceve anche un posto condiviso da Google Maps
 * («Condividi» › Ciak): lo mette in un progetto.
 */
class MainActivity : Activity() {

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
        val (menu, dot) = ui.menuButton(ui.color(R.color.on_header), ui.color(R.color.on_header_chip)) {
            startActivity(Intent(this, MenuActivity::class.java))
        }
        // il pallino: un aggiornamento da installare o una novità da leggere
        dot.visibility = if (offer != null || News.unseen(this)) android.view.View.VISIBLE else android.view.View.GONE
        val projects = store.projects().sortedWith(compareByDescending<Project> { it.start ?: LocalDate.MIN }.thenByDescending { it.created })
        val page = ui.page("Le tue riprese", if (projects.isEmpty()) "Pianifica, gira, ritrova le clip"
            else if (projects.size == 1) "1 progetto" else "${projects.size} progetti", back = false, label = "CIAK", trail = menu)
        val body = page.body

        val sony = ui.card(body)
        ui.menuRow(sony, "La Sony", "Col cavo o col Wi-Fi: impostazioni, registrazione e clip",
            R.drawable.ic_usb) { startActivity(Intent(this, CameraActivity::class.java)) }

        val card = ui.card(body, "Progetti")
        if (projects.isEmpty()) {
            card.addView(ui.text("Un progetto è un viaggio, un evento, un corto: i posti dove girare con la luce di ogni " +
                "giorno, le riprese da fare e, dopo, le clip girate.", 14.5f, ui.color(R.color.muted)), ui.lp(bottom = 4))
        }
        val today = LocalDate.now()
        projects.forEachIndexed { i, p ->
            val done = p.shots.count { p.isDone(it) }
            val shots = when (p.shots.size) {
                0 -> "nessuna ripresa"
                1 -> "1 ripresa" + if (done == 1) ", girata" else ""
                else -> "${p.shots.size} riprese" + if (done > 0) ", $done girate" else ""
            }
            val now = p.start != null && !today.isBefore(p.start) && !today.isAfter(p.end ?: p.start)
            ui.menuRow(card, p.name, "${Dates.range(p.start, p.end)} · $shots", R.drawable.ic_movie, divider = i > 0,
                tint = ui.color(if (now) R.color.rec else R.color.accent_text),
                trail = if (now) ui.pill("Adesso", ui.color(R.color.rec), ui.color(R.color.on_header)) else null) {
                ProjectActivity.open(this, p.id)
            }
        }
        card.addView(ui.button("Nuovo progetto") {
            ProjectEditor.edit(this, null) { ProjectActivity.open(this, it.id) }
        }, ui.lp(top = 12, bottom = 4))
    }
}
