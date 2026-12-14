package app.ciak

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import java.time.LocalDate
import java.time.LocalTime

/** Un progetto: le riprese giorno per giorno (con la luce), i posti, le clip lette e i dati del progetto. */
class ProjectActivity : Activity() {

    companion object {
        fun open(activity: Activity, id: String) {
            activity.startActivity(Intent(activity, ProjectActivity::class.java).putExtra("id", id))
        }
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var id: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        id = intent.getStringExtra("id") ?: ""
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    /** Il posto con la posizione da cui prendere la luce di un giorno: quello delle sue riprese, o il primo. */
    private fun lightSpot(project: Project, shots: List<Shot>): Spot? =
        shots.mapNotNull { project.spot(it.spot) }.firstOrNull { it.located } ?: project.spots.firstOrNull { it.located }

    private fun lightLine(project: Project, day: LocalDate, spot: Spot): String {
        val sun = Sun.day(day, spot.lat!!, spot.lon!!, project.zoneId())
        val parts = listOfNotNull(
            sun.sunrise?.let { "alba ${Dates.hm(it.time)}" },
            sun.goldEvening?.let { "ora d'oro ${Dates.hm(it.time)}" },
            sun.sunset?.let { "tramonto ${Dates.hm(it.time)}" },
            sun.blueEvening?.let { "ora blu ${Dates.hm(it.time)}" },
        )
        return parts.joinToString(" · ") + " (${spot.name})"
    }

    private fun render() {
        val project = store.project(id) ?: run {
            finish()
            return
        }
        val page = ui.page(project.name, "${Dates.range(project.start, project.end)} · ${Dates.zone(project.zone, project.start ?: LocalDate.now())}")
        val body = page.body

        // ---- le riprese, giorno per giorno
        val card = ui.card(body, "Riprese")
        val days = project.days()
        val groups: List<Pair<LocalDate?, List<Shot>>> = (days.map { d -> d to project.shots.filter { it.day == d } } +
            project.shots.mapNotNull { it.day }.filter { it !in days }.distinct().sorted().map { d -> d to project.shots.filter { it.day == d } } +
            listOf(null to project.shots.filter { it.day == null }))
            .map { (d, list) -> d to list.sortedBy { Sun.planned(project, it) ?: LocalTime.MAX } }
            .filter { it.first != null || it.second.isNotEmpty() }
        if (project.shots.isEmpty()) {
            card.addView(ui.text("Ancora nessuna ripresa. Scrivi cosa vuoi girare: dove, in che luce, con che obiettivo. " +
                "Sul posto tocca «Ciak!» quando giri, e le clip lette dopo si abbinano da sole.", 14f, ui.color(R.color.muted)),
                ui.lp(bottom = 4))
        }
        if (project.shots.isNotEmpty() || days.size > 1) groups.forEachIndexed { g, (day, shots) ->
            if (day == null && project.shots.isEmpty()) return@forEachIndexed
            card.addView(ui.text(day?.let { Dates.title(it) } ?: "Giorno da decidere", 15f, bold = true),
                ui.lp(top = if (g == 0) 4 else 16))
            if (day != null) lightSpot(project, shots)?.let { spot ->
                card.addView(ui.text(lightLine(project, day, spot), 12.5f, ui.color(R.color.light_gold)), ui.lp(top = 2))
            }
            if (shots.isEmpty()) {
                val add = ui.text("+ Aggiungi una ripresa per questo giorno", 13.5f, ui.color(R.color.accent_text)).apply {
                    setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8))
                }
                ui.touchable(add, 10)
                add.setOnClickListener { ShotActivity.open(this, project.id, null, day = day) }
                card.addView(add, ui.lp())
            }
            shots.forEachIndexed { i, s -> Rows.shot(this, ui, card, project, s, divider = i > 0) }
        }
        card.addView(ui.button("Aggiungi una ripresa") { ShotActivity.open(this, project.id, null) }, ui.lp(top = 12, bottom = 4))

        // ---- i posti
        val spots = ui.card(body, "Posti")
        if (project.spots.isEmpty()) {
            spots.addView(ui.text("Dove girare: con la posizione ti dico alba, tramonto, ora d'oro e ora blu di ogni giorno. " +
                "Puoi anche condividere un posto da Google Maps a Ciak.", 14f, ui.color(R.color.muted)), ui.lp(bottom = 4))
        }
        project.spots.forEachIndexed { i, s ->
            val n = project.shots.count { it.spot == s.id }
            ui.menuRow(spots, s.name, listOfNotNull(if (s.located) null else "manca la posizione",
                when (n) { 0 -> null; 1 -> "1 ripresa"; else -> "$n riprese" }).joinToString(" · ").ifEmpty { "Con la posizione" },
                R.drawable.ic_place, divider = i > 0, tint = ui.color(if (s.located) R.color.accent_text else R.color.muted),
                subtitleColor = ui.color(if (s.located) R.color.muted else R.color.warn)) {
                SpotActivity.open(this, project.id, s.id)
            }
        }
        spots.addView(ui.button("Aggiungi un posto") { SpotActivity.add(this, project.id) }, ui.lp(top = 12, bottom = 4))

        // ---- le clip
        val clips = ui.card(body, "Clip girate")
        val matched = project.clips.count { it.shot.isNotEmpty() }
        ui.menuRow(clips, "Le clip", if (project.clips.isEmpty()) "Leggile dalla Sony col cavo o dalla scheda"
            else "${project.clips.size} lette · $matched abbinate alle riprese", R.drawable.ic_videocam) {
            ClipsActivity.open(this, project.id)
        }

        // ---- il progetto
        val about = ui.card(body, "Il progetto")
        if (project.note.isNotEmpty()) about.addView(ui.text(project.note, 14.5f), ui.lp(bottom = 6))
        ui.menuRow(about, "Nome, giorni e fuso orario", Dates.range(project.start, project.end), R.drawable.ic_edit) {
            ProjectEditor.edit(this, project) { render() }
        }
        ui.menuRow(about, "Cancella il progetto", "Con posti, riprese e clip lette (i video restano sulla scheda)",
            R.drawable.ic_delete, divider = true, tint = ui.color(R.color.error)) {
            Rows.confirm(this, "Cancellare «${project.name}»?", "Posti, riprese e l'elenco delle clip spariscono da " +
                "questo telefono.", "Cancella") {
                store.delete(project.id)
                finish()
            }
        }
    }
}
