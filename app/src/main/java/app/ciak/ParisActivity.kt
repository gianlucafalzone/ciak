package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** «Dove girare a Parigi»: quattro giornate di idee a mano libera, da aggiungere al progetto tutte o una alla volta. */
class ParisActivity : CiakActivity() {

    companion object {
        fun open(activity: Activity, projectId: String) {
            activity.startActivity(Intent(activity, ParisActivity::class.java).putExtra("progetto", projectId))
        }
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var projectId: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        projectId = intent.getStringExtra("progetto") ?: ""
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    /** Dove si era arrivati: ridisegnando non si torna in cima, la pagina è lunga. */
    private var scrolled = 0

    private fun render() {
        val project = store.project(projectId) ?: run {
            finish()
            return
        }
        val page = ui.page("Parigi in 4 giorni", "A mano libera, per viaggiare leggeri · ${project.name}")
        val body = page.body
        val days = project.days()
        body.addView(ui.text("Tocca un posto per leggere come riprenderlo e aggiungerlo al progetto. " +
            if (days.isEmpty()) "Metti le date al progetto per avere le ore della luce."
            else "Le ore della luce sono quelle dei giorni del progetto.", 14f, ui.color(R.color.muted)), ui.lp(bottom = 12))
        val lenses = ui.card(body, "Le tue lenti")
        Paris.Lens.entries.forEachIndexed { i, lens ->
            lenses.addView(ui.text(lens.label, 14.5f), ui.lp(top = if (i > 0) 10 else 0))
            lenses.addView(ui.text(lens.use, 12.5f, ui.color(R.color.muted)))
        }
        lenses.addView(ui.text("Coi Sirui", 14.5f), ui.lp(top = 10))
        lenses.addView(ui.text(Paris.ANAMORPHIC_TIPS.joinToString("\n") { "• $it" }, 12.5f, ui.color(R.color.muted)),
            ui.lp(bottom = 4))
        if (Paris.missingLenses(project))
            lenses.addView(ui.soft("Scrivi le lenti nelle riprese già aggiunte") {
                store.update(projectId) { Paris.withLenses(it) }
                render()
            }, ui.lp(top = 8, bottom = 4))
        Paris.DAYS.forEachIndexed { index, d ->
            val date = days.getOrNull(index)
            val card = ui.card(body, "Giorno ${index + 1} · ${d.title}")
            if (date != null) card.addView(ui.text(Dates.title(date), 12.5f, ui.color(R.color.muted)), ui.lp(top = -6))
            d.ideas.forEachIndexed { i, idea ->
                val added = Paris.has(project, idea)
                ui.menuRow(card, idea.place, "${light(project, index, idea)}\n${idea.what}\n${idea.glass}",
                    if (added) R.drawable.ic_check else R.drawable.ic_place, divider = i > 0,
                    tint = if (added) ui.color(R.color.ok) else Rows.lightColor(ui, idea.light)) {
                    show(project, index, idea)
                }
            }
            if (d.ideas.any { !Paris.has(project, it) })
                card.addView(ui.soft("Aggiungi la giornata") { add(index, d.ideas) }, ui.lp(top = 12, bottom = 4))
        }
        if (Paris.DAYS.any { d -> d.ideas.any { !Paris.has(project, it) } })
            body.addView(ui.button("Aggiungi tutti e 4 i giorni") {
                Paris.DAYS.forEachIndexed { index, d -> store.update(projectId) { Paris.add(it, index, d.ideas) } }
                render()
                Toast.makeText(this, "Aggiunti al progetto", Toast.LENGTH_SHORT).show()
            }, ui.lp(top = 4, bottom = 16))
        val scroll = body.parent.parent as android.widget.ScrollView
        scroll.post { scroll.scrollTo(0, scrolled) }
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> scrolled = y }
    }

    /** «Alba · dalle 8:27»: l'ora c'è se il progetto ha quel giorno. */
    private fun light(project: Project, index: Int, idea: Paris.Idea): String {
        val date = project.days().getOrNull(index) ?: return idea.light.label
        val from = Sun.day(date, idea.lat, idea.lon, project.zoneId()).window(idea.light)?.first ?: return idea.light.label
        return "${idea.light.label} · dalle ${Dates.hm(from)}"
    }

    private fun show(project: Project, index: Int, idea: Paris.Idea) {
        val move = Moves.byId(idea.move)
        val dialog = AlertDialog.Builder(this)
            .setTitle(idea.place)
            .setMessage("${light(project, index, idea)}\n\n${idea.what}.\n\n" +
                "${idea.framing}${move?.let { " · ${it.name}" } ?: ""}\n${idea.glass}\n\n${idea.tip}")
            .setNegativeButton("Chiudi", null)
        if (!Paris.has(project, idea)) dialog.setPositiveButton("Aggiungi") { _, _ -> add(index, listOf(idea)) }
        if (move != null) dialog.setNeutralButton("Come si fa") { _, _ -> MoveActivity.open(this, move.id) }
        dialog.show()
    }

    private fun add(index: Int, ideas: List<Paris.Idea>) {
        store.update(projectId) { Paris.add(it, index, ideas) }
        render()
    }
}
