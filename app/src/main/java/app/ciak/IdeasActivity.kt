package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.ZoneId
import java.util.UUID

/**
 * Un'idea o una richiesta per migliorare l'app; [sent] è quando è stata mandata (0 se è ancora da mandare), [issue] il
 * numero della sua Issue su GitHub (0 se è andata in un altro modo). [auto]: si può fare senza revisione; se no è
 * complessa e va fatta insieme.
 */
data class Idea(val id: String, val text: String, val written: Long, val sent: Long = 0, val issue: Int = 0,
                val auto: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("testo", text).put("scritta", written).put("mandata", sent)
        .put("issue", issue).put("sola", auto)

    /** La richiesta come va su GitHub: sotto il testo, chi la fa (le parole che legge l'attività programmata). */
    fun request(): String = text.trim() + "\n\n" +
        if (auto) "Senza revisione: falla e pubblicala da sola." else "Particolare (complessa): va fatta con me presente."

    companion object {
        fun parse(o: JSONObject) = Idea(o.getString("id"), o.optString("testo"), o.optLong("scritta"), o.optLong("mandata"),
            o.optInt("issue"), o.optBoolean("sola"))

        fun list(json: String?): List<Idea> = runCatching {
            val a = JSONArray(json)
            (0 until a.length()).map { parse(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())

        fun json(list: List<Idea>): String = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

        /** Il messaggio da mandare: le richieste numerate, con la versione dell'app e il telefono. */
        fun message(list: List<Idea>, version: String, phone: String, today: LocalDate): String = buildString {
            append("Richieste per l'app Ciak ").append(version).append(" (").append(Dates.long(today)).append(", ")
                .append(phone).append(")\n")
            list.forEachIndexed { i, idea -> append("\n").append(i + 1).append(". ").append(idea.text.trim()).append("\n") }
        }
    }
}

/**
 * Le richieste come Issue del repository dell'app su GitHub, dove Claude le legge («ci sono nuove idee?») e le chiude
 * col commit che le fa. Il repository è pubblico: le Issue le vede chiunque. Per scriverle da sola l'app usa una chiave
 * (token) fatta dall'utente e incollata qui, che resta solo sul telefono; senza, apre la pagina di GitHub già scritta.
 */
object Issues {
    const val API = "https://api.github.com/repos/${Updater.REPO}/issues"

    /** Dove fare la chiave: solo questo repository, solo le Issue (i parametri riempiono il modulo, se GitHub li usa). */
    const val TOKEN_PAGE = "https://github.com/settings/personal-access-tokens/new?name=Ciak&description=" +
        "Richieste%20dall%27app%20Ciak&target_name=gianlucafalzone&expires_in=none&issues=write"

    /** Il titolo: la prima riga, al massimo 70 caratteri. */
    fun title(text: String): String {
        val line = text.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: "Richiesta"
        return if (line.length <= 70) line else line.take(69).trimEnd() + "…"
    }

    /** Il testo della Issue: la richiesta e sotto da dove arriva (versione dell'app, telefono, giorno). */
    fun body(text: String, version: String, phone: String, today: LocalDate): String =
        text.trim() + "\n\n---\nDall'app Ciak $version · $phone · ${Dates.long(today)}"

    /** La richiesta per l'API di GitHub. */
    fun json(text: String, version: String, phone: String, today: LocalDate): String =
        JSONObject().put("title", title(text)).put("body", body(text, version, phone, today)).toString()

    /** Senza chiave: la pagina di una Issue nuova già scritta, con tutte le richieste numerate (la si manda con un tocco). */
    fun page(list: List<Idea>, version: String, phone: String, today: LocalDate): String {
        val title = if (list.size == 1) title(list[0].text) else "${list.size} richieste dall'app"
        val text = if (list.size == 1) list[0].request()
            else list.mapIndexed { i, idea -> "${i + 1}. ${idea.request()}" }.joinToString("\n\n")
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        return "https://github.com/${Updater.REPO}/issues/new?title=${enc(title)}&body=${enc(body(text, version, phone, today))}"
    }

    /** I numeri delle Issue chiuse (cioè fatte) fra quelle di una risposta dell'API. */
    fun closed(json: String): Set<Int> = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("state") == "closed" }.map { it.getInt("number") }.toSet()
    }.getOrDefault(emptySet())

    /** Cosa dire se GitHub non la prende. */
    fun problem(code: Int): String = when (code) {
        401 -> "La chiave non va più (scaduta o cancellata): rifalla e incollala di nuovo."
        403, 404 -> "La chiave non può scrivere le Issue di ciak: rifalla con «Issues: Read and write» sul repository ciak."
        -1 -> "Niente rete: riprova quando sei connesso."
        else -> "GitHub ha risposto $code: riprova fra poco."
    }
}

/**
 * Ogni quanto Claude controlla da solo se ci sono richieste: ogni [every] minuti (30 o 60), fermo fino a [pause] (ora di
 * Roma) se c'è. Il comando è una Issue col titolo [TITLE], sempre la stessa: i controlli nel cloud ne leggono le righe
 * prima di tutto (le parole contano: sono scritte anche nelle loro istruzioni) e se non tocca a loro si fermano subito.
 */
data class Checks(val every: Int = 30, val pause: LocalDateTime? = null) {
    fun paused(now: LocalDateTime) = pause != null && now < pause

    fun body(today: LocalDate): String = buildString {
        append("Ritmo: ").append(every).append('\n')
        if (pause != null) append("Pausa fino a: ").append(pause.format(STAMP)).append('\n')
        append("Scritto: ").append(today).append("\n\nÈ il comando dell'app Ciak per i controlli automatici, non una richiesta: non chiuderla.")
    }

    fun json(today: LocalDate): String = JSONObject().put("title", TITLE).put("body", body(today)).toString()

    companion object {
        const val TITLE = "Controlli automatici"
        /** I controlli vanno dalle 8 alle 22. */
        const val FIRST = 8
        val ROME: ZoneId = ZoneId.of("Europe/Rome")
        private val STAMP = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        fun parse(text: String): Checks? {
            fun line(name: String) = text.lineSequence().firstOrNull { it.startsWith("$name: ") }?.substringAfter(": ")?.trim()
            val every = line("Ritmo")?.toIntOrNull()?.takeIf { it == 30 || it == 60 } ?: return null
            return Checks(every, line("Pausa fino a")?.let { runCatching { LocalDateTime.parse(it, STAMP) }.getOrNull() })
        }

        /** Fino a questo giorno, senza un comando più nuovo, i controlli sono ogni 30 minuti; dopo solo alle 9, 14 e 20. */
        val OFTEN: LocalDate = LocalDate.of(2027, 1, 11)

        /** Il comando [text] vale ancora [today]? */
        fun holds(text: String?, today: LocalDate): Boolean = today <= OFTEN ||
            text?.lineSequence()?.firstOrNull { it.startsWith("Scritto: ") }?.let { runCatching { LocalDate.parse(it.substringAfter(": ").trim()) }.getOrNull() }?.let { it > OFTEN } == true

        /** Domattina, quando ripartono; di notte, prima delle 8, è la mattina che viene. */
        fun morning(now: LocalDateTime): LocalDateTime =
            (if (now.hour < FIRST) now.toLocalDate() else now.toLocalDate().plusDays(1)).atTime(FIRST, 0)
    }
}

/**
 * Le idee e richieste per l'app, dal menu dell'omino: si scrivono un po' alla volta, poi si mandano a Claude come Issue
 * su GitHub ([Issues]): da sola se l'app è collegata con una chiave, se no dalla pagina di GitHub già scritta; resta
 * WhatsApp. Fra quelle mandate, «Fatta» quando la sua Issue è chiusa.
 */
class IdeasActivity : CiakActivity() {

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var page: Ui.Page
    /** Tornando da WhatsApp o da GitHub: chiedere se sono partite, e cosa dire. */
    private var askAfterSend: String? = null
    private var sending = false
    /** Le Issue chiuse, chieste a GitHub aprendo la pagina. */
    private var done: Set<Int> = emptySet()

    companion object {
        private const val KEY = "richieste"
        private const val TOKEN = "github_token"
        private const val CHECKS = "controlli"
        private const val CHECKS_ISSUE = "controlliIssue"
        fun pending(store: Store): Int = Idea.list(store.prefs.getString(KEY, null)).count { it.sent == 0L }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        page = ui.page("Idee e richieste", "Cosa cambiare o aggiungere all'app")
        refreshDone()
    }

    override fun onResume() {
        super.onResume()
        render()
        val question = askAfterSend ?: return
        askAfterSend = null
        AlertDialog.Builder(this)
            .setTitle(question)
            .setMessage("Le sposto fra «Già mandate», così la prossima volta mandi solo quelle nuove.")
            .setPositiveButton("Sì, spostale") { _, _ ->
                val now = System.currentTimeMillis()
                save(load().map { if (it.sent == 0L) it.copy(sent = now) else it })
                render()
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun load(): List<Idea> = Idea.list(store.prefs.getString(KEY, null))

    private fun save(list: List<Idea>) {
        store.prefs.edit().putString(KEY, Idea.json(list)).apply()
    }

    private fun token(): String? = store.prefs.getString(TOKEN, null)?.takeIf { it.isNotBlank() }

    private fun render() {
        val body = page.body
        body.removeAllViews()
        val all = load()
        val pending = all.filter { it.sent == 0L }
        val sent = all.filter { it.sent > 0L }.sortedByDescending { it.sent }

        val intro = ui.card(body)
        intro.addView(ui.text("Scrivi qui cosa vorresti cambiare o aggiungere, anche un po' alla volta: una richiesta per " +
            "volta, con parole tue (dove, cosa non va, come lo vorresti). Quando sei soddisfatto, mandale a Claude: vanno " +
            "su GitHub, fra le «Issues» di Ciak, e a Claude basta chiedere «ci sono nuove idee?». Il repository è pubblico: " +
            "quello che scrivi lo può leggere chiunque. Per ognuna scegli «Falla da solo», se la può pubblicare " +
            "senza di te, o «Con me», se è complessa.", 14.5f, ui.color(R.color.muted)), ui.lp())
        intro.addView(ui.button("Scrivi una richiesta") { edit(null) }, ui.lp(top = 14, bottom = 4))

        if (pending.isNotEmpty()) {
            val card = ui.card(body, "Da mandare (${pending.size})")
            pending.forEachIndexed { i, idea ->
                ui.menuRow(card, "${i + 1}. ${idea.text.trim()}", "${if (idea.auto) "Fa da solo" else "Con me"} · scritta ${whenText(idea.written)} · tocca per cambiarla",
                    R.drawable.ic_edit, divider = i > 0) { edit(idea) }
            }
            card.addView(ui.button(if (sending) "Sto mandando…" else "Manda a Claude") { if (!sending) send(pending) },
                ui.lp(top = 14, bottom = 4))
            card.addView(ui.soft("Manda su WhatsApp") { whatsapp(pending) }, ui.lp(top = 6, bottom = 4))
        }

        checksCard(body)

        val github = ui.card(body, "GitHub")
        if (token() != null) {
            github.addView(ui.text("Collegata: le richieste partono da sole, una Issue ciascuna.", 14.5f, ui.color(R.color.muted)), ui.lp())
            github.addView(ui.soft("Scollega") {
                store.prefs.edit().remove(TOKEN).apply()
                render()
            }, ui.lp(top = 14, bottom = 4))
        } else {
            github.addView(ui.text("Non collegata: «Manda a Claude» apre la pagina di GitHub già scritta e tocchi «Create». " +
                "Collegala una volta e partono da sole, con un tocco.", 14.5f, ui.color(R.color.muted)), ui.lp())
            github.addView(ui.soft("Collega a GitHub") { connect() }, ui.lp(top = 14, bottom = 4))
        }

        if (sent.isNotEmpty()) {
            val card = ui.card(body, "Già mandate (${sent.size})")
            sent.forEachIndexed { i, idea ->
                val where = when {
                    idea.issue in done -> " · #${idea.issue} · fatta"
                    idea.issue > 0 -> " · #${idea.issue}"
                    else -> ""
                }
                ui.menuRow(card, idea.text.trim(), "Mandata ${whenText(idea.sent)}$where", R.drawable.ic_share, divider = i > 0,
                    tint = ui.color(if (idea.issue in done) R.color.accent_text else R.color.muted)) { sentMenu(idea) }
            }
        }

        body.addView(ui.text("Grazie per l'idea", 14.5f, ui.color(R.color.muted)).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }, ui.lp(top = 14, bottom = 4))
    }

    /** Ogni quanto Claude guarda se ci sono richieste nuove, e la pausa. */
    private fun checksCard(body: android.widget.LinearLayout) {
        val now = LocalDateTime.now(Checks.ROME)
        val written = store.prefs.getString(CHECKS, null)
        val checks = written?.let { Checks.parse(it) } ?: Checks()
        val holds = Checks.holds(written, now.toLocalDate())
        val paused = checks.paused(now)
        val card = ui.card(body, "Controlli automatici")
        card.addView(ui.text(when {
            ordering -> "Sto mandando il comando…"
            paused -> "In pausa fino a ${whenText(checks.pause!!.atZone(Checks.ROME).toInstant().toEpochMilli())}. Poi riprendono ogni ${if (checks.every == 60) "ora" else "30 minuti"}."
            !holds -> "Claude guarda alle 9, alle 14 e alle 20 se hai mandato richieste. Se ti serve più spesso, sceglilo qui."
            checks.every == 60 -> "Claude guarda ogni ora, dalle 8 alle 22, se hai mandato richieste."
            else -> "Claude guarda ogni 30 minuti, dalle 8 alle 22, se hai mandato richieste."
        }, 14.5f, ui.color(R.color.muted)), ui.lp(bottom = 10))
        val half = "Ogni 30 min"
        val hour = "Ogni ora"
        ui.tiles(card, listOf(half, hour), if (paused || !holds) "" else if (checks.every == 60) hour else half, 2) { order(Checks(if (it == hour) 60 else 30)) }
        ui.label(card, "Se non ti servono, mettili in pausa")
        val six = "Per 6 ore"
        ui.tiles(card, listOf(six, "Fino a domattina"), "", 2) {
            order(checks.copy(pause = if (it == six) now.plusHours(6).withSecond(0).withNano(0) else Checks.morning(now)))
        }
        card.addView(ui.text("Vale dal controllo seguente. Le richieste mandate durante la pausa aspettano la ripresa.", 12.5f, ui.color(R.color.muted)), ui.lp(top = 8))
    }

    private var ordering = false

    /** Manda il comando: aggiorna la sua Issue, o la crea la prima volta. Senza chiave apre la pagina di GitHub già scritta. */
    private fun order(checks: Checks) {
        if (ordering) return
        val today = LocalDate.now(Checks.ROME)
        val key = token()
        fun keep(number: Int) = store.prefs.edit().putString(CHECKS, checks.body(today)).putInt(CHECKS_ISSUE, number).apply()
        if (key == null) {
            fun enc(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
            val url = "https://github.com/${Updater.REPO}/issues/new?title=${enc(Checks.TITLE)}&body=${enc(checks.body(today))}"
            if (runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isFailure) return
            AlertDialog.Builder(this)
                .setTitle("Hai toccato «Create»?")
                .setMessage("Il comando vale solo se la pagina di GitHub è stata mandata.")
                .setPositiveButton("Sì") { _, _ -> keep(0); render() }
                .setNegativeButton("No", null)
                .show()
            return
        }
        ordering = true
        render()
        val number = store.prefs.getInt(CHECKS_ISSUE, 0)
        Thread {
            var code = 0
            var answer = ""
            if (number > 0) call("PATCH", "${Issues.API}/$number", key, checks.json(today)).let { code = it.first; answer = it.second }
            // la prima volta, o se quella di prima non si può cambiare: vale sempre quella col numero più alto
            if (number == 0 || code == 404 || code == 410 || code == -2) call("POST", Issues.API, key, checks.json(today)).let { code = it.first; answer = it.second }
            val made = runCatching { JSONObject(answer).getInt("number") }.getOrDefault(0)
            runOnUiThread {
                ordering = false
                val ok = code == 200 || code == 201
                if (ok) keep(made)
                if (isFinishing || isDestroyed) return@runOnUiThread
                render()
                if (!ok) AlertDialog.Builder(this)
                    .setTitle("Il comando non è partito")
                    .setMessage(Issues.problem(code))
                    .setPositiveButton("Ok", null)
                    .show()
            }
        }.start()
    }

    private fun whenText(millis: Long): String {
        val t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        val time = "%d:%02d".format(t.hour, t.minute)
        return when (val day = t.toLocalDate()) {
            LocalDate.now() -> "oggi alle $time"
            LocalDate.now().minusDays(1) -> "ieri alle $time"
            LocalDate.now().plusDays(1) -> "domani alle $time"
            else -> "${Dates.long(day)} alle $time"
        }
    }

    private fun edit(idea: Idea?) {
        val box = ui.column().apply { setPadding(ui.dp(22), 0, ui.dp(22), 0) }
        val field = ui.field(box, "La richiesta", idea?.text ?: "", multiline = true,
            hint = "Es.: nella ripresa vorrei segnare anche il microfono usato")
        field.minLines = 4
        val alone = "Falla da solo"
        val together = "Con me"
        var auto = idea?.auto ?: true
        ui.label(box, "Chi la fa? «Falla da solo»: senza revisione. «Con me»: è complessa.")
        ui.choices(box, listOf(alone, together), if (auto) alone else together, optional = false) { auto = it == alone }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (idea == null) "Nuova richiesta" else "Richiesta")
            .setView(box)
            .setPositiveButton("Salva") { _, _ ->
                val text = field.text.toString().trim()
                val list = load()
                save(when {
                    text.isEmpty() && idea != null -> list.filter { it.id != idea.id }
                    text.isEmpty() -> list
                    idea == null -> list + Idea(UUID.randomUUID().toString(), text, System.currentTimeMillis(), auto = auto)
                    else -> list.map { if (it.id == idea.id) it.copy(text = text, auto = auto) else it }
                })
                render()
            }
            .setNegativeButton("Annulla", null)
        if (idea != null) dialog.setNeutralButton("Cancella") { _, _ ->
            save(load().filter { it.id != idea.id })
            render()
        }
        dialog.show()
        field.requestFocus()
    }

    private fun sentMenu(idea: Idea) {
        val dialog = AlertDialog.Builder(this)
            .setMessage(idea.text)
            .setPositiveButton("Rimettila fra quelle da mandare") { _, _ ->
                save(load().map { if (it.id == idea.id) it.copy(sent = 0, issue = 0) else it })
                render()
            }
            .setNegativeButton("Chiudi", null)
        if (idea.issue > 0) dialog.setNeutralButton("Apri su GitHub") { _, _ ->
            Updater.browser(this, "https://github.com/${Updater.REPO}/issues/${idea.issue}")
        } else dialog.setNeutralButton("Cancella") { _, _ ->
            save(load().filter { it.id != idea.id })
            render()
        }
        dialog.show()
    }

    private fun phone() = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"

    /** A Claude: con la chiave una Issue per richiesta, da sola; senza, la pagina di GitHub già scritta. */
    private fun send(list: List<Idea>) {
        val key = token()
        val version = Updater.installed(this)
        if (key == null) {
            val url = Issues.page(list, version, phone(), LocalDate.now())
            if (runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isSuccess) askAfterSend = "L'hai creata?"
            return
        }
        sending = true
        render()
        val phone = phone()
        Thread {
            var problem: String? = null
            val made = HashMap<String, Int>()
            for (idea in list) {
                val (code, answer) = call("POST", Issues.API, key, Issues.json(idea.request(), version, phone, LocalDate.now()))
                if (code != 201) {
                    problem = Issues.problem(code)
                    break
                }
                made[idea.id] = runCatching { JSONObject(answer).getInt("number") }.getOrDefault(0)
            }
            runOnUiThread {
                sending = false
                val now = System.currentTimeMillis()
                save(load().map { idea -> made[idea.id]?.let { idea.copy(sent = now, issue = it) } ?: idea })
                if (isFinishing || isDestroyed) return@runOnUiThread
                render()
                if (problem != null) AlertDialog.Builder(this)
                    .setTitle(if (made.isEmpty()) "Non sono partite" else "Ne sono partite ${made.size}")
                    .setMessage(problem)
                    .setPositiveButton("Ok", null)
                    .show()
            }
        }.start()
    }

    private fun whatsapp(list: List<Idea>) {
        val text = Idea.message(list, Updater.installed(this), phone(), LocalDate.now())
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        // WhatsApp se c'è, altrimenti si sceglie l'app
        val whatsapp = Intent(send).setPackage("com.whatsapp")
        val ok = runCatching { startActivity(whatsapp) }.isSuccess ||
            runCatching { startActivity(Intent.createChooser(send, "Manda le richieste")) }.isSuccess
        if (ok) askAfterSend = "Le hai mandate?"
    }

    /** Collegare l'app a GitHub: la chiave si fa sul sito e si incolla qui; si prova prima di tenerla. */
    private fun connect() {
        val box = ui.column().apply { setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0) }
        ui.step(box, 1, "Tocca «Apri GitHub» ed entra col tuo account.")
        ui.step(box, 2, "Token name: Ciak. Expiration: quella che vuoi, anche «No expiration».")
        ui.step(box, 3, "Repository access: «Only select repositories», scegli ciak.")
        ui.step(box, 4, "Permissions, Repository permissions: Issues su «Read and write».")
        ui.step(box, 5, "«Generate token», copia il codice (inizia con github_pat_) e incollalo qui sotto.")
        box.addView(ui.soft("Apri GitHub") { Updater.browser(this, Issues.TOKEN_PAGE) }, ui.lp(top = 4, bottom = 4))
        val field = ui.field(box, "La chiave", "", hint = "github_pat_…")
        field.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        AlertDialog.Builder(this)
            .setTitle("Collega a GitHub")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton("Collega") { _, _ ->
                val key = field.text.toString().trim()
                if (key.isEmpty()) return@setPositiveButton
                Thread {
                    // chi è: dice solo se la chiave è buona (i permessi si vedono alla prima richiesta)
                    val (code, _) = call("GET", "https://api.github.com/user", key, null)
                    runOnUiThread {
                        if (code == 200) store.prefs.edit().putString(TOKEN, key).apply()
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        render()
                        AlertDialog.Builder(this)
                            .setTitle(if (code == 200) "Collegata" else "Non va")
                            .setMessage(if (code == 200) "D'ora in poi «Manda a Claude» le manda da sola." else Issues.problem(code))
                            .setPositiveButton("Ok", null)
                            .show()
                    }
                }.start()
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    /** Le Issue chiuse fra quelle mandate, per scrivere «fatta» (le Issue sono pubbliche: la chiave non serve). */
    private fun refreshDone() {
        if (load().none { it.issue > 0 }) return
        val key = token()
        Thread {
            val (code, answer) = call("GET", "${Issues.API}?state=closed&per_page=100", key, null)
            if (code != 200) return@Thread
            val closed = Issues.closed(answer)
            runOnUiThread {
                done = closed
                if (!isFinishing && !isDestroyed) render()
            }
        }.start()
    }

    /** Una chiamata all'API di GitHub: il codice della risposta (-1 senza rete, -2 se il telefono non sa fare [method]) e il testo. */
    private fun call(method: String, url: String, key: String?, json: String?): Pair<Int, String> = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        if (key != null) connection.setRequestProperty("Authorization", "Bearer $key")
        try {
            if (json != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(json.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            code to (stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            connection.disconnect()
        }
    } catch (e: java.net.ProtocolException) {
        // questo Android non sa fare [method]
        -2 to ""
    } catch (e: java.io.IOException) {
        -1 to ""
    }
}
