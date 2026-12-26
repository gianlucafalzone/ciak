package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalTime

/**
 * Un posto: dove sta (dal GPS, da coordinate o da un link di Google Maps), la luce di ogni giorno del progetto
 * (ora blu, ora d'oro, alba e tramonto con la direzione del sole) e le riprese da fare lì.
 */
class SpotActivity : CiakActivity() {

    companion object {
        fun open(activity: Activity, projectId: String, spotId: String) {
            activity.startActivity(Intent(activity, SpotActivity::class.java).putExtra("progetto", projectId).putExtra("posto", spotId))
        }

        /** Un posto nuovo: il nome, poi si apre la sua pagina per segnare la posizione. */
        fun add(activity: Activity, projectId: String) {
            val ui = Ui(activity)
            val box = ui.column().apply { setPadding(ui.dp(22), ui.dp(4), ui.dp(22), 0) }
            val name = ui.field(box, "Nome del posto", "", hint = "Es.: Trocadéro, la terrazza")
            AlertDialog.Builder(activity)
                .setTitle("Nuovo posto")
                .setView(box)
                .setPositiveButton("Aggiungi") { _, _ ->
                    val spot = Spot(newId(), name.text.toString().trim().ifEmpty { "Nuovo posto" })
                    Store.get(activity).update(projectId) { it.copy(spots = it.spots + spot) }
                    open(activity, projectId, spot.id)
                }
                .setNegativeButton("Annulla", null)
                .show()
            name.requestFocus()
        }
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var projectId: String
    private lateinit var spotId: String
    private var day: LocalDate? = null
    private var locating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        projectId = intent.getStringExtra("progetto") ?: ""
        spotId = intent.getStringExtra("posto") ?: ""
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun change(f: (Spot) -> Spot) {
        store.update(projectId) { p -> p.copy(spots = p.spots.map { if (it.id == spotId) f(it) else it }) }
        render()
    }

    /** I giorni da mostrare: quelli del progetto, altrimenti da oggi per una settimana. */
    private fun days(project: Project): List<LocalDate> =
        project.days().ifEmpty { (0L until 7L).map { LocalDate.now().plusDays(it) } }

    private fun render() {
        val project = store.project(projectId)
        val spot = project?.spot(spotId)
        if (project == null || spot == null) {
            finish()
            return
        }
        val page = ui.page(spot.name, if (spot.located) Coords.text(spot.lat!!, spot.lon!!) else "Posizione da segnare")
        val body = page.body

        val where = ui.card(body, "Dove")
        if (spot.note.isNotEmpty()) where.addView(ui.text(spot.note, 14.5f), ui.lp(bottom = 6))
        var first = true
        fun divider(): Boolean = (!first).also { first = false }
        if (spot.located) {
            ui.menuRow(where, "Apri nelle mappe", "Per arrivarci o guardarlo dall'alto", R.drawable.ic_navigation,
                divider = divider()) {
                val uri = Uri.parse("geo:${spot.lat},${spot.lon}?q=${spot.lat},${spot.lon}(${Uri.encode(spot.name)})")
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    .onFailure { Toast.makeText(this, "Nessuna app di mappe.", Toast.LENGTH_SHORT).show() }
            }
        }
        if (Photos.ideaAt(spot.name) != null) {
            ui.menuRow(where, "Le foto del posto", "Com'è, prima di andarci", R.drawable.ic_eye, divider = divider()) {
                PlaceActivity.open(this, projectId, spot.name)
            }
        }
        ui.menuRow(where, if (spot.located) "Cambia la posizione" else "Segna la posizione",
            if (locating) "Cerco dove sei…" else "Dove sei adesso, coordinate o un link di Google Maps",
            R.drawable.ic_my_location, divider = divider(),
            tint = ui.color(if (spot.located) R.color.accent_text else R.color.warn)) { position() }
        ui.menuRow(where, "Nome e note", "Accesso, permessi, da che parte stare", R.drawable.ic_edit, divider = divider()) { edit(spot) }

        val light = ui.card(body, "La luce")
        if (!spot.located) {
            light.addView(ui.text("Segna la posizione e ti dico per ogni giorno alba e tramonto, ora d'oro e ora blu, e " +
                "da che parte sta il sole.", 14f, ui.color(R.color.muted)))
        } else {
            val days = days(project)
            val chosen = day?.takeIf { it in days } ?: days.firstOrNull { !it.isBefore(LocalDate.now()) } ?: days.first()
            day = chosen
            val labels = days.map { Dates.short(it) }
            val list = ui.column()
            ui.choices(light, labels, Dates.short(chosen), optional = false) { label ->
                day = days[labels.indexOf(label).coerceAtLeast(0)]
                sun(list, project, spot, day!!)
            }
            light.addView(list, ui.lp())
            sun(list, project, spot, chosen)
        }

        val shots = project.shots.filter { it.spot == spot.id }.sortedWith(compareBy<Shot>({ it.day ?: LocalDate.MAX },
            { Sun.planned(project, it) ?: LocalTime.MAX }))
        val card = ui.card(body, "Riprese qui")
        shots.forEachIndexed { i, s -> Rows.shot(this, ui, card, project, s, divider = i > 0, withSpot = false) }
        card.addView(ui.button("Aggiungi una ripresa qui") {
            ShotActivity.open(this, project.id, null, spot = spot.id, day = day?.takeIf { it in project.days() })
        }, ui.lp(top = if (shots.isEmpty()) 0 else 12, bottom = 4))

        val other = ui.card(body)
        ui.menuRow(other, "Cancella il posto", if (shots.isEmpty()) "" else "Le sue riprese restano, senza posto",
            R.drawable.ic_delete, tint = ui.color(R.color.error)) {
            Rows.confirm(this, "Cancellare «${spot.name}»?", "Il posto sparisce dal progetto.", "Cancella") {
                store.update(projectId) { p ->
                    p.copy(spots = p.spots.filter { it.id != spot.id },
                        shots = p.shots.map { if (it.spot == spot.id) it.copy(spot = "") else it })
                }
                finish()
            }
        }
    }

    /** La luce di un giorno in quel posto. */
    private fun sun(list: LinearLayout, project: Project, spot: Spot, day: LocalDate) {
        list.removeAllViews()
        val sun = Sun.day(day, spot.lat!!, spot.lon!!, project.zoneId())
        fun t(m: Sun.Moment?) = m?.let { Dates.hm(it.time) } ?: "—"
        fun span(a: Sun.Moment?, b: Sun.Moment?) = if (a == null) "—" else "${t(a)}–${t(b)}"
        fun dir(m: Sun.Moment?) = m?.let { "a ${Sun.direction(it.azimuth)} (${Math.round(it.azimuth)}°)" }
        val blue = ui.color(R.color.light_blue)
        val gold = ui.color(R.color.light_gold)
        val dayColor = ui.color(R.color.light_day)
        if (sun.sunrise == null && sun.noonAltitude < 0) {
            list.addView(ui.text("Il sole non sorge in questo giorno.", 14f, ui.color(R.color.muted)), ui.lp(top = 4))
            return
        }
        if (sun.sunrise == null) {
            list.addView(ui.text("Il sole non tramonta in questo giorno.", 14f, ui.color(R.color.muted)), ui.lp(top = 4))
        }
        LightBar.of(ui, sun, LocalTime.now(project.zoneId()).takeIf { day == LocalDate.now(project.zoneId()) })
            ?.let { list.addView(it, ui.lp(height = ui.dp(14), top = 2, bottom = 8)) }
        ui.line(list, ui.dot(blue), "Ora blu", "Luce fredda e morbida, prima dell'alba", span(sun.blueMorning, sun.goldMorning))
        ui.line(list, ui.dot(gold), "Ora d'oro", "Luce calda e radente", span(sun.goldMorning, sun.goldMorningEnd))
        ui.line(list, ui.dot(gold, 16), "Alba", null, t(sun.sunrise), dir(sun.sunrise))
        ui.line(list, ui.dot(dayColor), "Sole più alto", null, Dates.hm(sun.noon.time), "${Math.round(sun.noonAltitude)}° sull'orizzonte")
        ui.line(list, ui.dot(gold, 16), "Tramonto", null, t(sun.sunset), dir(sun.sunset))
        ui.line(list, ui.dot(gold), "Ora d'oro", "Luce calda, ombre lunghe", span(sun.goldEvening, sun.blueEvening),
            dir(sun.goldEvening)?.let { "il sole $it" })
        ui.line(list, ui.dot(blue), "Ora blu", "Il cielo blu e le luci accese", span(sun.blueEvening, sun.night))
    }

    private fun edit(spot: Spot) {
        val box = ui.column().apply { setPadding(ui.dp(22), ui.dp(4), ui.dp(22), 0) }
        val name = ui.field(box, "Nome", spot.name)
        val note = ui.field(box, "Note", spot.note, multiline = true, hint = "Es.: si sale dalla scala a destra, meglio il mattino presto")
        AlertDialog.Builder(this)
            .setTitle("Il posto")
            .setView(box)
            .setPositiveButton("Salva") { _, _ ->
                change { it.copy(name = name.text.toString().trim().ifEmpty { it.name }, note = note.text.toString().trim()) }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun position() {
        AlertDialog.Builder(this)
            .setTitle("La posizione")
            .setItems(arrayOf("Dove sono adesso", "Incolla coordinate o un link di Google Maps")) { _, i ->
                if (i == 0) here() else paste()
            }
            .show()
    }

    private fun here() {
        if (!Where.allowed(this)) {
            Where.ask(this)
            return
        }
        locating = true
        render()
        Where.once(this) { l ->
            locating = false
            if (isFinishing || isDestroyed) return@once
            if (l == null) {
                Toast.makeText(this, "Non trovo dove sei: accendi la posizione e riprova all'aperto.", Toast.LENGTH_LONG).show()
                render()
            } else {
                change { it.copy(lat = l.latitude, lon = l.longitude) }
                Toast.makeText(this, "Posizione segnata (precisione ${Math.round(l.accuracy)} m).", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == Where.REQUEST && Where.allowed(this)) here()
    }

    private fun paste() {
        val clip = runCatching {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
        }.getOrNull().orEmpty()
        val box = ui.column().apply { setPadding(ui.dp(22), ui.dp(4), ui.dp(22), 0) }
        box.addView(ui.text("Da Google Maps: tieni premuto sul posto e copia le coordinate, oppure «Condividi» › Copia link.",
            13.5f, ui.color(R.color.muted)))
        val field = ui.field(box, "Coordinate o link", if (Coords.parse(clip) != null || Coords.link(clip) != null) clip.trim() else "",
            multiline = true, hint = "41.89021, 12.49223")
        AlertDialog.Builder(this)
            .setTitle("Incolla la posizione")
            .setView(box)
            .setPositiveButton("Usa") { _, _ ->
                val text = field.text.toString()
                locating = true
                render()
                Locate.find(text) { found ->
                    locating = false
                    if (isFinishing || isDestroyed) return@find
                    if (found == null) {
                        Toast.makeText(this, "Non trovo coordinate in quello che hai incollato.", Toast.LENGTH_LONG).show()
                        render()
                    } else {
                        change { it.copy(lat = found.lat, lon = found.lon) }
                    }
                }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }
}
