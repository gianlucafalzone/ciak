package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import java.time.Instant

/**
 * Le clip girate di un progetto, giorno per giorno, con la ripresa a cui vanno. Si leggono dalla Sony col cavo
 * (MTP) o dalla scheda con un lettore: si sceglie la scheda e si cercano i file XML in PRIVATE/M4ROOT/CLIP.
 */
class ClipsActivity : CiakActivity() {

    companion object {
        private const val PICK = 7

        fun open(activity: Activity, projectId: String) {
            activity.startActivity(Intent(activity, ClipsActivity::class.java).putExtra("progetto", projectId))
        }
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var projectId: String
    private var reading = ""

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

    private fun render() {
        val project = store.project(projectId) ?: run {
            finish()
            return
        }
        val page = ui.page("Le clip", project.name)
        val body = page.body
        val zone = project.zoneId()

        val read = ui.card(body, "Leggi le clip")
        if (reading.isNotEmpty()) read.addView(ui.text(reading, 14.5f, ui.color(R.color.accent_text)), ui.lp(bottom = 6))
        ui.menuRow(read, "Dalla Sony col cavo", "In «MTP»: si leggono senza togliere la scheda", R.drawable.ic_usb) {
            startActivity(Intent(this, CameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }
        ui.menuRow(read, "Dalla scheda", "Con un lettore di schede: scegli la scheda (o la cartella CLIP)",
            R.drawable.ic_sd, divider = true) { pick() }

        val days = project.clips.groupBy { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }.toSortedMap()
        if (days.isEmpty()) {
            val empty = ui.card(body)
            empty.addView(ui.text("Ancora nessuna clip. Di ogni clip leggo solo il file XML che la Sony scrive accanto al " +
                "video: ora, durata, fotogrammi e profilo. I video restano dove sono.", 14f, ui.color(R.color.muted)))
        }
        for ((day, clips) in days) {
            val total = clips.sumOf { it.seconds }
            val card = ui.card(body, "${Dates.title(day)} · ${clips.size} clip · ${Dates.clock(total)}")
            clips.sortedBy { it.start }.forEachIndexed { i, c ->
                val shot = project.shot(c.shot)
                val time = Dates.hm(Instant.ofEpochMilli(c.start).atZone(zone).toLocalTime())
                ui.menuRow(card, "${c.name} · $time", listOf(Dates.clock(c.seconds), SonyXml.describe(c)).filter { it.isNotEmpty() }
                    .joinToString(" · "), R.drawable.ic_videocam, divider = i > 0,
                    tint = ui.color(if (shot != null) R.color.ok else R.color.muted),
                    trail = ui.text(shot?.title?.ifEmpty { "Ripresa" }?.take(22) ?: "da abbinare", 13f,
                        ui.color(if (shot != null) R.color.ok else R.color.warn), bold = shot != null)) { assign(project, c) }
            }
        }

        if (project.clips.isNotEmpty()) {
            val other = ui.card(body)
            ui.menuRow(other, "Togli tutte le clip dall'elenco", "I video restano sulla scheda", R.drawable.ic_delete,
                tint = ui.color(R.color.error)) {
                Rows.confirm(this, "Togliere ${project.clips.size} clip?", "Si possono rileggere quando vuoi.", "Togli") {
                    store.update(projectId) { it.copy(clips = emptyList()) }
                    render()
                }
            }
        }
    }

    private fun assign(project: Project, clip: Clip) {
        val shots = project.shots
        val labels = listOf("Automatico (dal ciak)", "Nessuna ripresa") + shots.map { s ->
            s.title.ifEmpty { "Ripresa" } + (project.spot(s.spot)?.let { " · ${it.name}" } ?: "")
        }
        AlertDialog.Builder(this)
            .setTitle("${clip.name}: quale ripresa?")
            .setItems(labels.toTypedArray()) { _, i ->
                store.update(projectId) { p ->
                    val changed = p.clips.map {
                        if (it.key != clip.key) it
                        else when (i) {
                            0 -> it.copy(manual = false, shot = "")
                            1 -> it.copy(manual = true, shot = "")
                            else -> it.copy(manual = true, shot = shots[i - 2].id)
                        }
                    }
                    p.copy(clips = Matcher.match(p.shots, changed))
                }
                render()
            }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun pick() {
        runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK) }
            .onFailure { Toast.makeText(this, "Questo telefono non sa scegliere una cartella.", Toast.LENGTH_LONG).show() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != PICK || resultCode != RESULT_OK || uri == null) return
        readFolder(uri)
    }

    private fun readFolder(uri: Uri) {
        val project = store.project(projectId) ?: return
        val main = Handler(Looper.getMainLooper())
        reading = "Cerco le clip…"
        render()
        Thread {
            val found = ArrayList<Clip>()
            var error = ""
            try {
                val root = DocumentFile.fromTreeUri(this, uri)
                fun walk(dir: DocumentFile, depth: Int) {
                    for (f in dir.listFiles()) {
                        val name = f.name ?: continue
                        if (f.isDirectory) {
                            // le foto (DCIM) non servono e sono tante
                            if (depth < 5 && !name.equals("DCIM", ignoreCase = true)) walk(f, depth + 1)
                        } else {
                            val clip = SonyXml.clipName(name) ?: continue
                            val text = contentResolver.openInputStream(f.uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: continue
                            SonyXml.parse(clip, text)?.let {
                                found += it
                                if (found.size % 10 == 0) main.post { reading = "Lette ${found.size} clip…"; render() }
                            }
                        }
                    }
                }
                if (root != null) walk(root, 0)
            } catch (e: Exception) {
                error = e.message ?: "errore"
            }
            val days = project.days().toSet()
            val zone = project.zoneId()
            val chosen = if (days.isEmpty()) found
                else found.filter { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() in days }
            val before = store.project(projectId)?.clips?.size ?: 0
            val saved = store.update(projectId) { Matcher.merge(it, chosen) }
            main.post {
                reading = ""
                if (isFinishing || isDestroyed) return@post
                render()
                val added = (saved?.clips?.size ?: 0) - before
                AlertDialog.Builder(this)
                    .setTitle(if (found.isEmpty()) "Nessuna clip" else "Clip lette")
                    .setMessage(when {
                        error.isNotEmpty() -> "Non riesco a leggere la cartella: $error"
                        found.isEmpty() -> "Non trovo i file XML delle clip Sony (PRIVATE/M4ROOT/CLIP). Hai scelto la scheda giusta?"
                        else -> "${found.size} clip trovate, $added nuove." + (if (found.size > chosen.size)
                            "\n${found.size - chosen.size} sono di altri giorni e non le ho messe." else "")
                    })
                    .setPositiveButton("OK", null)
                    .show()
            }
        }.start()
    }
}
