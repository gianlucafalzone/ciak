package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Le righe e le finestrelle che servono in più schermate. */
object Rows {
    fun lightColor(ui: Ui, light: Light): Int = ui.color(when (light) {
        Light.BLUE_MORNING, Light.BLUE_EVENING -> R.color.light_blue
        Light.SUNRISE, Light.GOLDEN_MORNING, Light.GOLDEN_EVENING, Light.SUNSET -> R.color.light_gold
        Light.DAY -> R.color.light_day
        Light.NIGHT -> R.color.light_night
        Light.ANY -> R.color.muted
    })

    /** La luce di un giorno: la barra disegnata e sotto alba, ora d'oro, tramonto e ora blu. */
    fun light(ui: Ui, parent: LinearLayout, sun: Sun.Day, now: LocalTime?) {
        LightBar.of(ui, sun, now)?.let { parent.addView(it, ui.lp(height = ui.dp(10), top = 10)) }
        val row = LinearLayout(ui.activity).apply { orientation = LinearLayout.HORIZONTAL }
        for ((name, moment, tint) in listOf(Triple("Alba", sun.sunrise, R.color.light_gold), Triple("Ora d'oro", sun.goldEvening, R.color.light_gold),
                Triple("Tramonto", sun.sunset, R.color.light_gold), Triple("Ora blu", sun.blueEvening, R.color.light_blue))) {
            val cell = ui.column()
            cell.addView(ui.text(name, 11.5f, ui.color(R.color.muted)))
            cell.addView(ui.text(moment?.let { Dates.hm(it.time) } ?: "—", 14.5f, ui.color(tint), bold = true))
            row.addView(cell, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        }
        parent.addView(row, ui.lp(top = 8, bottom = 4))
    }

    /** «9:10 · Ora d'oro della sera · Tour Eiffel · 24-70 · 50p S-Log3» */
    fun shotDetail(project: Project, shot: Shot, withSpot: Boolean = true): String {
        val time = Sun.planned(project, shot)?.let { (if (shot.at() == null) "dalle " else "") + Dates.hm(it) }
        val camera = listOf(shot.fps, shot.profile).filter { it.isNotEmpty() }.joinToString(" ")
        return listOfNotNull(time, shot.light.takeIf { it != Light.ANY }?.label,
            if (withSpot) project.spot(shot.spot)?.name else null, shot.framing.ifEmpty { null }, shot.lens.ifEmpty { null },
            camera.ifEmpty { null }).joinToString(" · ").ifEmpty { "Tocca per dire dove, quando e come" }
    }

    fun shot(activity: Activity, ui: Ui, parent: LinearLayout, project: Project, shot: Shot, divider: Boolean,
             withSpot: Boolean = true) {
        val done = project.isDone(shot)
        val clips = project.clipsOf(shot.id).size
        ui.menuRow(parent, shot.title.ifEmpty { "Ripresa" }, shotDetail(project, shot, withSpot),
            if (done) R.drawable.ic_check else if (shot.light != Light.ANY) R.drawable.ic_sun else R.drawable.ic_videocam,
            divider = divider, tint = if (done) ui.color(R.color.ok) else lightColor(ui, shot.light),
            trail = if (clips > 0) ui.text(if (clips == 1) "1 clip" else "$clips clip", 13f, ui.color(R.color.ok), bold = true) else null,
        ) { ShotActivity.open(activity, project.id, shot.id) }
    }

    /** Due date una dopo l'altra (dal, al), con «Senza date». */
    fun pickDates(activity: Activity, start: LocalDate?, end: LocalDate?, done: (LocalDate?, LocalDate?) -> Unit) {
        val first = start ?: LocalDate.now()
        val from = DatePickerDialog(activity, { _, y, m, d ->
            val a = LocalDate.of(y, m + 1, d)
            val second = (end ?: a).coerceAtLeast(a)
            val to = DatePickerDialog(activity, { _, y2, m2, d2 -> done(a, LocalDate.of(y2, m2 + 1, d2).coerceAtLeast(a)) },
                second.year, second.monthValue - 1, second.dayOfMonth)
            to.setTitle("L'ultimo giorno")
            to.datePicker.minDate = a.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            to.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Un giorno solo") { _, _ -> done(a, a) }
            to.show()
        }, first.year, first.monthValue - 1, first.dayOfMonth)
        from.setTitle("Il primo giorno")
        from.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Senza date") { _, _ -> done(null, null) }
        from.show()
    }

    /** L'ora, con «Senza ora» (allora conta la luce). */
    fun pickTime(activity: Activity, current: LocalTime?, done: (String) -> Unit) {
        val t = current ?: LocalTime.of(10, 0)
        val dialog = TimePickerDialog(activity, { _, h, m -> done("%02d:%02d".format(h, m)) }, t.hour, t.minute, true)
        dialog.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Senza ora") { _, _ -> done("") }
        dialog.show()
    }

    fun pickZone(activity: Activity, done: (String) -> Unit) {
        val phone = ZoneId.systemDefault().id
        val ids = listOf(phone) + Zones.list.map { it.first }.filter { it != phone }
        val labels = ids.mapIndexed { i, id -> (if (i == 0) "Del telefono: " else "") + Dates.zone(id) }
        AlertDialog.Builder(activity)
            .setTitle("Il fuso orario delle riprese")
            .setItems(labels.toTypedArray()) { _, i -> done(ids[i]) }
            .show()
    }

    fun confirm(activity: Activity, title: String, message: String, yes: String, action: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(yes) { _, _ -> action() }
            .setNegativeButton("Annulla", null)
            .show()
    }
}

/** Nuovo progetto o i suoi dati: nome, giorni, fuso orario e note. */
object ProjectEditor {
    fun edit(activity: Activity, project: Project?, done: (Project) -> Unit) {
        val ui = Ui(activity)
        var start = project?.start
        var end = project?.end
        var zone = project?.zone ?: ZoneId.systemDefault().id
        val box = ui.column().apply { setPadding(ui.dp(22), ui.dp(4), ui.dp(22), 0) }
        val name = ui.field(box, "Nome", project?.name ?: "", hint = "Es.: Parigi a Natale")
        box.addView(android.view.View(activity), ui.lp(height = ui.dp(8)))
        val days = ui.menuRow(box, "Giorni", Dates.range(start, end), R.drawable.ic_calendar) {}
        days.setOnClickListener {
            Rows.pickDates(activity, start, end) { a, b ->
                start = a
                end = b
                ui.subtitleOf(days).text = Dates.range(a, b)
            }
        }
        val zoneRow = ui.menuRow(box, "Fuso orario", Dates.zone(zone), R.drawable.ic_sun) {}
        zoneRow.setOnClickListener {
            Rows.pickZone(activity) {
                zone = it
                ui.subtitleOf(zoneRow).text = Dates.zone(it)
            }
        }
        val note = ui.field(box, "Note", project?.note ?: "", multiline = true, hint = "L'idea, per chi, cosa non dimenticare")
        AlertDialog.Builder(activity)
            .setTitle(if (project == null) "Nuovo progetto" else "Il progetto")
            .setView(android.widget.ScrollView(activity).apply { addView(box) })
            .setPositiveButton("Salva") { _, _ ->
                val fresh = project?.let { Store.get(activity).project(it.id) } ?: project
                val p = (fresh ?: Project(newId(), "")).copy(
                    name = name.text.toString().trim().ifEmpty { "Progetto" }, start = start, end = end, zone = zone,
                    note = note.text.toString().trim())
                Store.get(activity).save(p)
                done(p)
            }
            .setNegativeButton("Annulla", null)
            .show()
    }
}
