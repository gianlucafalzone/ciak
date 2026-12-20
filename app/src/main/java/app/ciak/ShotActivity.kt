package app.ciak

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate

/**
 * Una ripresa: cosa, dove, quando (giorno, luce o ora), come (inquadratura, movimento, obiettivo, fotogrammi,
 * profilo, durata). Sul posto «Ciak!» segna l'ora: le clip girate subito dopo si abbinano a questa ripresa.
 */
class ShotActivity : CiakActivity() {

    companion object {
        fun open(activity: Activity, projectId: String, shotId: String?, spot: String? = null, day: LocalDate? = null) {
            activity.startActivity(Intent(activity, ShotActivity::class.java).putExtra("progetto", projectId)
                .putExtra("ripresa", shotId).putExtra("posto", spot).putExtra("giorno", day?.toString()))
        }
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var projectId: String
    private lateinit var shot: Shot
    private var isNew = false

    private lateinit var title: EditText
    private lateinit var lens: EditText
    private lateinit var note: EditText
    private lateinit var when_: LinearLayout
    private lateinit var takes: LinearLayout
    private lateinit var moveHelp: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        projectId = intent.getStringExtra("progetto") ?: ""
        val project = store.project(projectId) ?: run {
            finish()
            return
        }
        val existing = intent.getStringExtra("ripresa")?.let { project.shot(it) }
        isNew = existing == null
        shot = existing ?: Shot(newId(), "", spot = intent.getStringExtra("posto") ?: "",
            day = intent.getStringExtra("giorno")?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
        build(project)
    }

    private fun build(project: Project) {
        val (page, bar, _) = ui.pageWithBar(if (isNew) "Nuova ripresa" else "La ripresa", project.name)
        val body = page.body

        val what = ui.card(body)
        title = ui.field(what, "Cosa riprendere", shot.title, multiline = true,
            hint = "Es.: la Tour Eiffel dal Trocadéro, panoramica da sinistra")
        if (isNew) title.requestFocus()

        // ---- dove e quando
        val place = ui.card(body, "Dove e quando")
        ui.label(place, "Posto")
        if (project.spots.isEmpty()) {
            place.addView(ui.text("Nessun posto nel progetto: aggiungili dalla pagina del progetto.", 13.5f,
                ui.color(R.color.muted)), ui.lp())
        } else {
            val names = project.spots.map { it.name }
            ui.choices(place, names, project.spot(shot.spot)?.name ?: "") { n ->
                shot = shot.copy(spot = project.spots.getOrNull(names.indexOf(n))?.id ?: "")
                renderWhen(project)
            }
        }
        val days = (project.days() + listOfNotNull(shot.day)).distinct().sorted()
        if (days.isNotEmpty()) {
            ui.label(place, "Giorno")
            val labels = days.map { Dates.short(it) }
            ui.choices(place, labels, shot.day?.let { Dates.short(it) } ?: "") { l ->
                shot = shot.copy(day = days.getOrNull(labels.indexOf(l)))
                renderWhen(project)
            }
        }
        ui.label(place, "Luce")
        val lights = Light.entries.filter { it != Light.ANY }
        ui.choices(place, lights.map { it.label }, shot.light.takeIf { it != Light.ANY }?.label ?: "") { l ->
            shot = shot.copy(light = lights.firstOrNull { it.label == l } ?: Light.ANY)
            renderWhen(project)
        }
        when_ = ui.column()
        place.addView(when_, ui.lp(top = 4))
        renderWhen(project)

        // ---- come
        val how = ui.card(body, "Come")
        ui.label(how, "Inquadratura")
        ui.choices(how, Choices.framing, shot.framing) { shot = shot.copy(framing = it) }
        ui.label(how, "Movimento")
        // una ripresa vecchia può avere un movimento che non c'è più fra le scelte: resta
        val moves = Choices.movement + listOfNotNull(shot.movement.takeIf { it.isNotEmpty() && it !in Choices.movement })
        ui.choices(how, moves, shot.movement) {
            shot = shot.copy(movement = it)
            renderMoveHelp()
        }
        moveHelp = ui.column()
        how.addView(moveHelp, ui.lp())
        renderMoveHelp()
        lens = ui.field(how, "Obiettivo", shot.lens, hint = "Es.: 24-70 GM II a 35 mm")
        val known = store.lenses().filter { it != shot.lens }
        if (known.isNotEmpty()) {
            val row = ui.chipRow(how)
            known.forEachIndexed { i, l ->
                row.addView(ui.chip(l, ui.color(R.color.ink), ui.color(R.color.selected)) { lens.setText(l) },
                    LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { if (i > 0) leftMargin = ui.dp(8) })
            }
        }
        ui.label(how, "Fotogrammi al secondo (100p e 120p per il rallenty)")
        ui.choices(how, Choices.fps, shot.fps) { shot = shot.copy(fps = it) }
        ui.label(how, "Profilo")
        ui.choices(how, Choices.profile, shot.profile) { shot = shot.copy(profile = it) }
        ui.label(how, "Durata da girare")
        val secs = Choices.seconds.map { if (it < 60) "$it″" else "${it / 60}′" }
        ui.choices(how, secs, Choices.seconds.indexOf(shot.seconds).takeIf { it >= 0 }?.let { secs[it] } ?: "") { s ->
            shot = shot.copy(seconds = Choices.seconds.getOrElse(secs.indexOf(s)) { 0 })
        }
        note = ui.field(how, "Note", shot.note, multiline = true, hint = "Audio, persone, cosa evitare nell'inquadratura")

        // ---- ciak e clip
        takes = ui.card(body, "Ciak e clip")
        renderTakes()

        if (!isNew) {
            val other = ui.card(body)
            ui.menuRow(other, "Cancella la ripresa", "", R.drawable.ic_delete, tint = ui.color(R.color.error)) {
                Rows.confirm(this, "Cancellare la ripresa?", shot.title.ifEmpty { "La ripresa" }, "Cancella") {
                    store.update(projectId) { p ->
                        p.copy(shots = p.shots.filter { it.id != shot.id },
                            clips = p.clips.map { if (it.shot == shot.id) it.copy(shot = "", manual = false) else it })
                    }
                    finish()
                }
            }
        }

        // ---- la barra: Ciak! e Fatto
        val ciak = ui.pillButton("Ciak!", ui.color(R.color.on_header), ui.color(R.color.rec)) { ciak() }
        bar.addView(ciak, LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { rightMargin = ui.dp(6) })
        bar.addView(ui.button("Fatto") {
            save()
            finish()
        }, LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { leftMargin = ui.dp(6) })
    }

    /** Sotto il movimento scelto: come si fa; se non è fra quelli spiegati, la strada per vederli tutti. */
    private fun renderMoveHelp() {
        moveHelp.removeAllViews()
        val move = Moves.byName(shot.movement)
        if (move != null) ui.menuRow(moveHelp, "Come si fa: ${move.name}", move.short, R.drawable.ic_moves) { MoveActivity.open(this, move.id) }
        else ui.menuRow(moveHelp, "Movimenti di ripresa", "Come si fanno, col gimbal e a mano", R.drawable.ic_moves) {
            startActivity(Intent(this, MovesActivity::class.java))
        }
    }

    /** L'ora: quella scritta o, se c'è la luce, quella calcolata col posto e il giorno. */
    private fun renderWhen(project: Project) {
        when_.removeAllViews()
        val p = project.copy(shots = emptyList())
        val spot = p.spot(shot.spot)
        val window = if (shot.light != Light.ANY && shot.day != null && spot?.located == true)
            Sun.day(shot.day!!, spot!!.lat!!, spot.lon!!, p.zoneId()).window(shot.light) else null
        val subtitle = when {
            shot.at() != null -> "Alle ${Dates.hm(shot.at()!!)} · tocca per cambiarla"
            window != null -> "${shot.light.label}: ${Dates.hm(window.first)}" + (window.second?.let { "–${Dates.hm(it)}" } ?: "") +
                " · tocca per un'ora precisa"
            shot.light != Light.ANY && spot?.located != true -> "Per l'ora della luce serve un posto con la posizione"
            shot.light != Light.ANY && shot.day == null -> "Per l'ora della luce serve il giorno"
            else -> "Senza ora · tocca per sceglierla"
        }
        ui.menuRow(when_, "Ora", subtitle, R.drawable.ic_calendar) {
            Rows.pickTime(this, shot.at() ?: window?.first) { t ->
                shot = shot.copy(time = t)
                renderWhen(project)
            }
        }
    }

    private fun renderTakes() {
        takes.removeViews(1, (takes.childCount - 1).coerceAtLeast(0))
        val project = store.project(projectId) ?: return
        val zone = project.zoneId()
        fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).let { z ->
            (if (z.toLocalDate() != LocalDate.now(zone)) Dates.short(z.toLocalDate()) + " " else "") + Dates.hm(z.toLocalTime())
        }
        if (shot.takes.isEmpty()) {
            takes.addView(ui.text("Quando giri questa ripresa tocca «Ciak!» qui sotto: le clip che leggerai dopo dalla " +
                "fotocamera, girate entro mezz'ora, andranno a questa ripresa.", 13.5f, ui.color(R.color.muted)), ui.lp())
        } else {
            takes.addView(ui.text("Ciak: " + shot.takes.sorted().joinToString(", ") { time(it) }, 14.5f), ui.lp())
        }
        val clips = project.clipsOf(shot.id)
        clips.forEachIndexed { i, c ->
            ui.line(takes, ui.dot(ui.color(R.color.ok)), c.name, SonyXml.describe(c).ifEmpty { null }, Dates.clock(c.seconds),
                time(c.start)).apply { if (i == 0) setPadding(0, ui.dp(10), 0, ui.dp(8)) }
        }
        val done = shot.done
        val toggle = ui.text(if (done) "✓ Segnata come girata (tocca per togliere)" else "Segna come girata senza clip",
            13.5f, ui.color(if (done) R.color.ok else R.color.accent_text), bold = done).apply {
            setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(6))
            gravity = Gravity.START
        }
        ui.touchable(toggle, 10)
        toggle.setOnClickListener {
            shot = shot.copy(done = !shot.done)
            renderTakes()
        }
        takes.addView(toggle, ui.lp(top = 4))
    }

    private fun collect() {
        shot = shot.copy(title = title.text.toString().trim(), lens = lens.text.toString().trim(), note = note.text.toString().trim())
    }

    private fun save() {
        collect()
        if (isNew && shot.title.isEmpty() && shot.takes.isEmpty()) return
        store.update(projectId) { p ->
            val shots = if (p.shots.any { it.id == shot.id }) p.shots.map { if (it.id == shot.id) shot else it } else p.shots + shot
            p.copy(shots = shots, clips = Matcher.match(shots, p.clips))
        }
        isNew = false
    }

    private fun ciak() {
        collect()
        val now = System.currentTimeMillis()
        shot = shot.copy(takes = shot.takes + now)
        isNew = false
        save()
        Toast.makeText(this, "Ciak alle ${Dates.hm(java.time.LocalTime.now())}: le clip girate adesso vanno a questa ripresa.",
            Toast.LENGTH_LONG).show()
        renderTakes()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        save()
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }
}
