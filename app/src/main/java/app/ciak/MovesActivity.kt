package app.ciak

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.animation.AnimationUtils
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import java.net.URLEncoder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Le preferenze della sezione: col gimbal, a mano o col drone, e i movimenti «da provare». */
object MovePrefs {
    private const val MODE = "movimentiModo"
    private const val WANT = "movimentiDaProvare"

    /** Come riprendi, il filtro dell'elenco: null vuol dire tutti (gimbal, mano e drone insieme). */
    fun listRig(store: Store): Rig? = when (store.prefs.getString(MODE, "gimbal")) { "tutti" -> null; "mano" -> Rig.HAND; "drone" -> Rig.DRONE; else -> Rig.GIMBAL }
    fun setListRig(store: Store, rig: Rig?) = store.prefs.edit().putString(MODE, when (rig) { null -> "tutti"; Rig.HAND -> "mano"; Rig.DRONE -> "drone"; Rig.GIMBAL -> "gimbal" }).apply()
    fun rig(store: Store) = listRig(store) ?: Rig.GIMBAL
    /** Il modo scelto in un movimento diventa il filtro dell'elenco, se non è su «Tutti». */
    fun setRig(store: Store, rig: Rig) { if (listRig(store) != null) setListRig(store, rig) }
    fun gimbal(store: Store) = rig(store) == Rig.GIMBAL

    /** L'ora del giorno dei disegni: vale per tutti i movimenti. */
    fun light(store: Store) = store.prefs.getString(LIGHT, null).let { s -> Daylight.entries.firstOrNull { it.name == s } } ?: Daylight.DAY
    fun setLight(store: Store, light: Daylight) = store.prefs.edit().putString(LIGHT, light.name).apply()
    private const val LIGHT = "movimentiLuce"

    /** La lente nei disegni, una di [Anamorphic.LENSES]: vale per tutti i movimenti (il video dal vivo ha la sua). */
    fun squeeze(store: Store) = store.prefs.getFloat(SQUEEZE, 1f).takeIf { it in Anamorphic.LENSES } ?: 1f
    fun setSqueeze(store: Store, squeeze: Float) = store.prefs.edit().putFloat(SQUEEZE, squeeze).apply()
    private const val SQUEEZE = "movimentiLente"

    /** Chi fa il soggetto nei disegni, l'uomo o la donna: vale per tutti i movimenti. */
    fun model(store: Store) = store.prefs.getString(MODEL, null).let { s -> People.Model.entries.firstOrNull { it.name == s } } ?: People.Model.MAN
    fun setModel(store: Store, model: People.Model) = store.prefs.edit().putString(MODEL, model.name).apply()
    private const val MODEL = "movimentiModello"
    /** Se fra uomo e donna si è già scelto. */
    fun hasModel(store: Store) = store.prefs.contains(MODEL)

    /** Cosa si vuole riprendere, per filtrare l'elenco; null: tutto. */
    fun subject(store: Store) = store.prefs.getString(SUBJECT, null)?.let { s -> Subject.entries.firstOrNull { it.name == s } }
    fun setSubject(store: Store, subject: Subject?) = store.prefs.edit().putString(SUBJECT, subject?.name).apply()
    private const val SUBJECT = "movimentiSoggetto"

    /** I preferiti, segnati con la stella: all'inizio nessuno, li scegli tu. */
    fun favorites(store: Store): List<String> = store.prefs.getString(FAVORITES, "").orEmpty().split(',').filter { Moves.byId(it) != null }
    fun favorite(store: Store, id: String) = id in favorites(store)
    fun setFavorite(store: Store, id: String, on: Boolean) {
        val now = favorites(store).filter { it != id } + listOfNotNull(id.takeIf { on })
        store.prefs.edit().putString(FAVORITES, now.joinToString(",")).apply()
    }
    private const val FAVORITES = "movimentiPreferiti"
    fun wanted(store: Store): List<String> = store.prefs.getString(WANT, "").orEmpty().split(',').filter { Moves.byId(it) != null }
    fun want(store: Store, id: String, on: Boolean) {
        val now = wanted(store).filter { it != id } + listOfNotNull(id.takeIf { on })
        store.prefs.edit().putString(WANT, now.joinToString(",")).apply()
    }

}

/**
 * I movimenti di ripresa, divisi in parti; in cima quelli segnati «da provare». Col gimbal, a mano o col drone vale per
 * tutti: col drone restano solo quelli che col drone si fanno. Scrivendo in «Cerca» restano solo i movimenti trovati,
 * fra tutti, qualunque siano i filtri.
 */
class MovesActivity : CiakActivity() {

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var page: Ui.Page
    /** Cosa si sta cercando; vuoto: l'elenco intero. */
    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        query = savedInstanceState?.getString(QUERY).orEmpty()
        page = ui.page("Movimenti", "Come si fanno, col gimbal, a mano e col drone")
        // la tastiera si apre solo toccando il campo
        page.body.isFocusableInTouchMode = true
        // con la tastiera aperta, in fondo resta il posto per scorrere fino all'ultimo movimento
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) page.body.setOnApplyWindowInsetsListener { body, insets ->
            val bottom = max(ui.bars(insets).second, insets.getInsets(WindowInsets.Type.ime()).bottom)
            body.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(24) + bottom)
            insets
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(QUERY, query)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val body = page.body
        body.removeAllViews()
        val rig = MovePrefs.listRig(store)
        val subject = MovePrefs.subject(store)
        val shown = { m: Move -> (rig != Rig.DRONE || m.drone != null) && (subject == null || subject in m.subjects) }

        DroneActivity.entry(this, ui, body)
        val search = ui.field(ui.card(body), "Cerca un movimento", query, hint = "es. carrellata, zoom, orbit")
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        search.setOnEditorActionListener { _, _, _ ->
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
            page.body.requestFocus()
            true
        }
        // sotto il campo: l'elenco intero o, cercando, i movimenti trovati
        val whole = ui.column()
        val found = ui.column()
        body.addView(whole, ui.lp())
        body.addView(found, ui.lp())
        fun results() {
            whole.visibility = if (query.isBlank()) View.VISIBLE else View.GONE
            found.removeAllViews()
            if (query.isBlank()) return
            val moves = Moves.search(query)
            val card = ui.card(found, when (moves.size) { 0 -> "Nessun movimento"; 1 -> "1 movimento"; else -> "${moves.size} movimenti" })
            if (moves.isEmpty()) card.addView(ui.text("Prova con un'altra parola, o con meno lettere.", 13f, ui.color(R.color.muted)))
            moves.forEachIndexed { i, m -> row(card, m, rig, i > 0) }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                query = s.toString()
                results()
            }
        })
        // i filtri, in ordine: come riprendi, cosa riprendi; riquadri squadrati, larghi uguali
        val filters = ui.card(whole)
        ui.caption(filters, "Come riprendi")
        ui.tiles(filters, listOf(ALL_RIGS) + Rig.entries.map { it.short }, rig?.short ?: ALL_RIGS, 4) { label ->
            MovePrefs.setListRig(store, Rig.entries.firstOrNull { it.short == label })
            render()
        }
        ui.caption(filters, "Cosa riprendi", top = 12)
        ui.tiles(filters, listOf(ALL) + Subject.entries.map { tag(it) }, subject?.let { tag(it) } ?: ALL, 3) { label ->
            MovePrefs.setSubject(store, Subject.entries.firstOrNull { tag(it) == label })
            render()
        }
        if (rig == Rig.DRONE || subject != null)
            filters.addView(ui.text("${Moves.ALL.count(shown)} movimenti su ${Moves.ALL.size}" +
                listOfNotNull(if (rig == Rig.DRONE) "col drone" else null, subject?.per).joinToString(" e ", prefix = " "),
                12.5f, ui.color(R.color.muted)), ui.lp(top = 8))

        val favorites = MovePrefs.favorites(store).mapNotNull { Moves.byId(it) }.filter(shown)
        if (favorites.isNotEmpty()) {
            val card = ui.card(whole, "★ Preferiti")
            favorites.forEachIndexed { i, m -> row(card, m, rig, i > 0) }
        }
        val wanted = MovePrefs.wanted(store).mapNotNull { Moves.byId(it) }.filter(shown)
        if (wanted.isNotEmpty()) {
            val card = ui.card(whole, "Da provare")
            wanted.forEachIndexed { i, m -> row(card, m, rig, i > 0) }
        }
        for (part in Part.entries) {
            val moves = Moves.ALL.filter { it.part == part && shown(it) }
            if (moves.isEmpty()) continue
            val card = ui.card(whole, part.title)
            card.addView(ui.text(part.subtitle, 13f, ui.color(R.color.muted)), ui.lp(bottom = 4).apply { topMargin = -ui.dp(6) })
            moves.forEachIndexed { i, m -> row(card, m, rig, i > 0) }
        }
        results()
    }

    /** Il nome corto di cosa riprendi, che sta in un riquadro. */
    private fun tag(s: Subject) = when (s) { Subject.OBJECT -> "Oggetto"; Subject.VEHICLE -> "Mezzo"; else -> s.short }

    /** Con «Tutti»: la difficoltà col gimbal, a mano e col drone, una dopo l'altra; «–» dove non si fa. */
    private fun allLevels(m: Move): CharSequence = android.text.SpannableStringBuilder().apply {
        Rig.entries.forEachIndexed { i, r ->
            if (i > 0) append(" · ")
            append("${r.short}\u00A0")
            val way = m.way(r)?.takeIf { !m.needsDrone || r == Rig.DRONE }
            val start = length
            append(way?.level?.label ?: "–")
            if (i < Rig.entries.size - 1) append("\u00A0")
            setSpan(android.text.style.ForegroundColorSpan(way?.let { levelColor(ui, it.level) } ?: ui.color(R.color.muted)), start, length, 0)
            if (way != null) setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, length, 0)
        }
    }

    private fun row(parent: LinearLayout, m: Move, rig: Rig?, divider: Boolean) {
        if (divider) parent.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1).apply { leftMargin = ui.dp(124) })
        val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(10), ui.dp(2), ui.dp(10)) }
        row.addView(MoveView.thumb(this, m, 12, rig == Rig.HAND), LinearLayout.LayoutParams(ui.dp(112), ui.dp(63)).apply { rightMargin = ui.dp(12) })
        val texts = ui.column()
        val title = ui.row()
        title.addView(ui.medium(ui.text(m.name, 15.5f)), LinearLayout.LayoutParams(0, ui.wrap, 1f))
        if (MovePrefs.favorite(store, m.id))
            title.addView(ui.text("★", 15f, ui.color(R.color.accent_text)), LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { leftMargin = ui.dp(6) })
        texts.addView(title, ui.lp())
        texts.addView(ui.text(m.italian, 12.5f, ui.color(R.color.muted)))
        val way = rig?.let { m.way(it) }
        val label = if (rig == null) ui.text("", 12.5f, ui.color(R.color.muted)).apply { text = allLevels(m) }
            else if (m.needsDrone && rig != Rig.DRONE) ui.text("Serve il drone", 12.5f, ui.color(R.color.accent_text), bold = true)
            else ui.text("${rig.label}: ${way?.level?.label ?: "non si fa"}", 12.5f, way?.let { levelColor(ui, it.level) } ?: ui.color(R.color.muted), bold = true)
        texts.addView(label, ui.lp(top = 3))
        row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron)
            imageTintList = ColorStateList.valueOf(ui.color(R.color.muted))
        }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
        ui.touchable(row, 12)
        row.setOnClickListener { MoveActivity.open(this, m.id) }
        parent.addView(row, ui.lp())
    }

    companion object {
        private const val ALL = "Tutto"
        private const val ALL_RIGS = "Tutti"
        private const val QUERY = "cerca"
        fun levelColor(ui: Ui, level: Level) = ui.color(when (level) {
            Level.EASY -> R.color.ok
            Level.MEDIUM -> R.color.accent_text
            Level.HARD -> R.color.warn
        })
    }
}

/**
 * Un movimento: il video d'esempio largo quanto lo schermo (e a schermo intero, [MoveFullActivity]), con che lente, dove
 * si muove la Sony, a cosa serve, come si fa (col gimbal, a mano, col drone se si può: a mano il
 * video trema un po'), la riga in scaletta, la sceneggiatura e lo storyboard, la Sony, gli errori, con cosa si abbina.
 */
class MoveActivity : CiakActivity() {

    companion object {
        private const val ID = "movimento"
        fun open(activity: Activity, id: String) = activity.startActivity(Intent(activity, MoveActivity::class.java).putExtra(ID, id))
    }

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var move: Move
    private lateinit var view: MoveView
    private lateinit var how: LinearLayout
    private lateinit var want: LinearLayout
    private var rig = Rig.GIMBAL
    private lateinit var star: android.widget.TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        move = Moves.byId(intent.getStringExtra(ID)) ?: run {
            finish()
            return
        }
        // col drone se si fa (e quelli solo da drone partono col drone); altrimenti col gimbal
        rig = MovePrefs.rig(store).let { if (move.needsDrone) Rig.DRONE else if (move.way(it) == null) Rig.GIMBAL else it }
        // la stella in alto a destra: tocca per metterlo fra i preferiti
        star = ui.text("☆", 22f).apply {
            gravity = android.view.Gravity.CENTER
            background = ui.rounded(ui.color(R.color.selected), 20)
            ui.touchable(this, 20, ui.color(R.color.selected))
            setOnClickListener { MovePrefs.setFavorite(store, move.id, !MovePrefs.favorite(store, move.id)); paintStar() }
        }
        val page = ui.page(move.name, move.italian, trail = android.widget.FrameLayout(this).apply {
            addView(star, android.widget.FrameLayout.LayoutParams(ui.dp(40), ui.dp(40)))
        })
        paintStar()
        val body = page.body

        // il video va da un bordo all'altro dello schermo, oltre i margini della pagina
        body.clipToPadding = false
        view = MoveView(this, move, full = true, show = MoveView.Show.PLAYER).apply {
            handheld = rig == Rig.HAND
            squeeze = MovePrefs.squeeze(store)
        }
        body.addView(view, ui.lp().apply { leftMargin = -ui.dp(16); rightMargin = -ui.dp(16) })
        val under = ui.row()
        under.addView(ui.text("Tocca per fermare, trascina di lato per andare avanti e indietro.", 12f, ui.color(R.color.muted)),
            LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { rightMargin = ui.dp(10) })
        under.addView(ui.soft("Schermo intero") { MoveFullActivity.open(this, move.id, rig == Rig.HAND) })
        body.addView(under, ui.lp(top = 8, bottom = 12))

        // la lente cambia le proporzioni del video, e quanto si vede di lato
        val lenses = ui.column()
        ui.card(body).apply { ui.caption(this, "Lente") }.addView(lenses, ui.lp())
        fun renderLenses() {
            lenses.removeAllViews()
            ui.tiles(lenses, Anamorphic.LENSES.map(::lensName), lensName(view.squeeze), Anamorphic.LENSES.size, lines = 2) { label ->
                view.squeeze = Anamorphic.LENSES.first { lensName(it) == label }
                MovePrefs.setSqueeze(store, view.squeeze)
                renderLenses()
            }
        }
        renderLenses()

        // sotto, nello stesso momento: dove sta la Sony e dove va
        body.addView(ui.column().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ui.color(R.color.stage_start), ui.color(R.color.stage_end)))
                .apply { cornerRadius = ui.dpf(22f) }
            setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
            addView(MoveView(this@MoveActivity, move, full = true, show = MoveView.Show.PLAN).apply {
                follow = view
                contentDescription = "${move.name}: dove sta la camera e dove va"
            }, ui.lp())
        }, ui.lp(bottom = 12))

        // l'ora del giorno: la luce cambia in tutti i disegni
        val lights = ui.column()
        ui.card(body).apply { ui.caption(this, "Che luce c'è") }.addView(lights, ui.lp())
        fun renderLights() {
            lights.removeAllViews()
            ui.tiles(lights, Daylight.entries.map { it.label }, view.light.label, Daylight.entries.size) { label ->
                view.light = Daylight.entries.first { it.label == label }
                MovePrefs.setLight(store, view.light)
                renderLights()
            }
        }
        renderLights()

        // chi fa il soggetto, in tutti i disegni
        val models = ui.column()
        ui.card(body).apply { ui.caption(this, "Chi c'è davanti") }.addView(models, ui.lp())
        fun renderModels() {
            models.removeAllViews()
            ui.tiles(models, People.Model.entries.map { it.label }, view.model.label, People.Model.entries.size) { label ->
                view.model = People.Model.entries.first { it.label == label }
                MovePrefs.setModel(store, view.model)
                renderModels()
            }
        }
        renderModels()

        val what = ui.card(body, "A cosa serve")
        what.addView(ui.medium(ui.text(move.short, 15f)), ui.lp())
        what.addView(ui.text(move.why, 14.5f, ui.color(R.color.muted)), ui.lp(top = 6, bottom = 4))
        if (move.also.isNotEmpty())
            what.addView(ui.text("Si chiama anche: ${move.also.joinToString(", ")}", 13f, ui.color(R.color.muted)), ui.lp(top = 4, bottom = 4))
        // il disegno spiega il movimento; le riprese vere si guardano su YouTube
        what.addView(ui.soft("Guarda esempi veri su YouTube") {
            val query = URLEncoder.encode(move.english ?: "${move.name} shot", "UTF-8")
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$query")))
            } catch (_: ActivityNotFoundException) {
            }
        }, ui.lp(top = 8, bottom = 4))

        subjects(body)

        val card = ui.card(body, "Come si fa")
        val rigs = Rig.entries.filter { move.way(it) != null }
        val pick = ui.column()
        card.addView(pick, ui.lp(bottom = 12))
        fun renderPick() {
            pick.removeAllViews()
            ui.tiles(pick, rigs.map { it.label }, rig.label, rigs.size) { label ->
                rig = Rig.entries.first { it.label == label }
                MovePrefs.setRig(store, rig)
                view.handheld = rig == Rig.HAND
                renderPick()
                renderHow()
            }
        }
        renderPick()
        how = ui.column()
        card.addView(how, ui.lp())
        renderHow()

        move.notes?.let { line(body, it.line) }
        bullets(ui.card(body, "Sulla Sony"), move.sony)
        bullets(ui.card(body, "Da evitare"), move.mistakes)
        move.notes?.let { prepare(body, it) }

        want = ui.column()
        body.addView(want, ui.lp(top = 4))
        renderWant()
    }

    /** Il nome di una lente, e sotto le proporzioni del video finito: «Anamorfica 1,33×», «2,37:1». */
    private fun lensName(squeeze: Float) =
        (if (squeeze == 1f) "Normale" else "Anamorfica ${Anamorphic.label(squeeze)}") + "\n" + Anamorphic.ratio(squeeze)

    private fun renderHow() {
        how.removeAllViews()
        val way = move.way(rig) ?: return
        how.addView(ui.text("Difficoltà ${rig.with}: ${way.level.label}", 13f,
            MovesActivity.levelColor(ui, way.level), bold = true), ui.lp(bottom = 12))
        // col drone è tutto qui, senza altre pagine: le levette, cosa fare in fila e i consigli
        val flight = if (rig == Rig.DRONE) Flights.of(move.id) else null
        if (flight != null) {
            DroneActivity.hands(this, ui, how, flight)
            how.addView(ui.medium(ui.text("Cosa devi fare", 14.5f)), ui.lp(top = 6, bottom = 8))
            flight.todo().forEachIndexed { i, s -> ui.step(how, i + 1, s) }
            how.addView(ui.medium(ui.text("I consigli", 14.5f)), ui.lp(top = 6, bottom = 4))
            bullets(how, way.steps + flight.tips)
        } else way.steps.forEachIndexed { i, s -> ui.step(how, i + 1, s) }
        val notes = when (rig) {
            Rig.GIMBAL -> listOf("I nomi delle modalità cambiano un po' da un gimbal all'altro: PF segue solo la rotazione, " +
                "PTF anche l'inclinazione, Lock tiene ferma la direzione.")
            Rig.HAND -> listOf("Nel disegno, a mano, l'immagine trema un po': è quello che succede davvero, anche con lo SteadyShot.")
            Rig.DRONE -> listOf(MoveNotes.DRONE_SET, MoveNotes.DRONE_RULES)
        }
        for (n in notes) how.addView(ui.text(n, 12.5f, ui.color(R.color.muted)), ui.lp(bottom = 6))
    }

    /** La stella in alto: piena se è fra i preferiti. */
    private fun paintStar() {
        val on = MovePrefs.favorite(store, move.id)
        star.text = if (on) "★" else "☆"
        star.setTextColor(ui.color(if (on) R.color.accent_text else R.color.muted))
        star.contentDescription = if (on) "Togli dai preferiti" else "Aggiungi ai preferiti"
    }
    /** Per cosa va bene: nel disegno c'è una persona, ma spesso va bene anche una cosa, un mezzo, un posto. */
    private fun subjects(body: LinearLayout) {
        val set = move.subjects
        if (set.isEmpty()) return
        val card = ui.card(body, "Cosa puoi riprendere")
        for (s in Subject.entries) {
            val on = s in set
            val row = ui.row()
            row.addView(ui.text(if (on) "✓" else "–", 15f, ui.color(if (on) R.color.ok else R.color.muted), bold = true),
                LinearLayout.LayoutParams(ui.dp(26), ui.wrap))
            row.addView(ui.text(s.label, 14.5f, if (on) ui.color(R.color.ink) else ui.color(R.color.muted)), LinearLayout.LayoutParams(0, ui.wrap, 1f))
            card.addView(row, ui.lp(top = 2, bottom = 4))
        }
        card.addView(ui.text(MoveNotes.subjectNote(move.id, set), 13.5f, ui.color(R.color.muted)), ui.lp(top = 6, bottom = 4))
    }

    /** La riga in scaletta: taglio, angolazione, movimento, ottica, durata, e il consiglio. */
    private fun line(body: LinearLayout, l: Line) {
        val card = ui.card(body, "La riga in scaletta")
        for ((k, v) in listOf("Taglio" to l.size, "Angolazione" to l.angle, "Movimento" to l.motion, "Ottica" to l.lens, "Durata" to l.time)) {
            val row = ui.row().apply { gravity = android.view.Gravity.TOP }
            row.addView(ui.text(k, 13f, ui.color(R.color.muted)), LinearLayout.LayoutParams(ui.dp(96), ui.wrap))
            row.addView(ui.text(v, 14.5f), LinearLayout.LayoutParams(0, ui.wrap, 1f))
            card.addView(row, ui.lp(top = 2, bottom = 6))
        }
        card.addView(ui.text(l.tip, 13.5f, ui.color(R.color.muted)), ui.lp(top = 4, bottom = 4))
    }

    /** Come lo scrivi in sceneggiatura e lo disegni nello storyboard; con cosa si abbina; dove vederlo. */
    private fun prepare(body: LinearLayout, n: Notes) {
        val card = ui.card(body, "Prima di girare")
        card.addView(ui.medium(ui.text("Sulla pagina", 14f)), ui.lp())
        card.addView(ui.text(n.page, 14.5f, ui.color(R.color.muted)), ui.lp(top = 2, bottom = 10))
        card.addView(ui.medium(ui.text("Nello storyboard", 14f)), ui.lp())
        card.addView(ui.text(n.board, 14.5f, ui.color(R.color.muted)), ui.lp(top = 2, bottom = 4))
        val pairs = n.pairs.mapNotNull { (id, why) -> Moves.byId(id)?.let { it to why } }
        if (pairs.isNotEmpty()) {
            val with = ui.card(body, "Si abbina bene con")
            pairs.forEachIndexed { i, (m, why) ->
                if (i > 0) with.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1))
                val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(8)) }
                val texts = ui.column()
                texts.addView(ui.text(m.name, 15f, ui.color(R.color.accent_text), bold = true))
                texts.addView(ui.text(why, 13.5f, ui.color(R.color.muted)), ui.lp(top = 2))
                row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
                row.addView(ImageView(this).apply {
                    setImageResource(R.drawable.ic_chevron)
                    imageTintList = ColorStateList.valueOf(ui.color(R.color.muted))
                }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
                ui.touchable(row, 12)
                row.setOnClickListener { open(this, m.id) }
                with.addView(row, ui.lp())
            }
        }
        films(body, Films.of(move.id))
    }

    /**
     * I film dove si vede: titolo e anno, la scena, cosa guardare, e due pulsanti per la scena su YouTube e i fotogrammi
     * su Google Immagini (nell'app non ci sono: sono dei film).
     */
    private fun films(body: LinearLayout, films: List<Film>) {
        if (films.isEmpty()) return
        val card = ui.card(body, "Guardalo nei film")
        films.forEachIndexed { i, film ->
            if (i > 0) card.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1, top = 14, bottom = 14))
            card.addView(ui.medium(ui.text(film.title + (film.year?.let { " · $it" } ?: ""), 15f)), ui.lp())
            card.addView(ui.text(film.scene, 14.5f), ui.lp(top = 4))
            card.addView(ui.text(film.look, 14f, ui.color(R.color.muted)), ui.lp(top = 4))
            val buttons = ui.row()
            for ((label, url) in listOf("Scena" to film.video(), "Fotogrammi" to film.frames())) {
                val button = ui.chip(label, ui.color(R.color.ink), ui.color(R.color.bg)) { web(url) }
                ui.paintTile(button, label == "Scena")
                buttons.addView(button, LinearLayout.LayoutParams(ui.wrap, ui.wrap).apply { rightMargin = ui.dp(8) })
            }
            card.addView(buttons, ui.lp(top = 10))
        }
        card.addView(ui.text("«Scena» la cerca su YouTube, «Fotogrammi» su Google Immagini.", 12f, ui.color(R.color.muted)), ui.lp(top = 14))
    }

    private fun web(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
        }
    }

    private fun bullets(card: LinearLayout, items: List<String>) {
        for (item in items) card.addView(ui.text("•  $item", 14.5f), ui.lp(top = 2, bottom = 6))
    }

    private fun renderWant() {
        want.removeAllViews()
        val on = move.id in MovePrefs.wanted(store)
        val button = if (on) ui.soft("Fra quelli da provare · tocca per togliere") { toggle(false) }
            else ui.button("Aggiungi a «Da provare»") { toggle(true) }
        want.addView(button, ui.lp(bottom = 8))
    }

    private fun toggle(on: Boolean) {
        MovePrefs.want(store, move.id, on)
        renderWant()
    }
}

/**
 * Il video d'esempio di un movimento a schermo intero, col telefono sdraiato: il più grande che ci sta, con la lente e la
 * luce scelte nella pagina. Si tocca per fermarlo; indietro (o la X) torna alla pagina.
 */
class MoveFullActivity : CiakActivity() {

    companion object {
        private const val ID = "movimento"
        private const val HAND = "mano"
        fun open(activity: Activity, id: String, handheld: Boolean) =
            activity.startActivity(Intent(activity, MoveFullActivity::class.java).putExtra(ID, id).putExtra(HAND, handheld))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val move = Moves.byId(intent.getStringExtra(ID)) ?: run {
            finish()
            return
        }
        val ui = Ui(this)
        ui.edgeToEdge()
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // anche accanto al foro della fotocamera del telefono
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val root = android.widget.FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        root.addView(MoveView(this, move, full = true, show = MoveView.Show.PLAYER).apply {
            handheld = intent.getBooleanExtra(HAND, false)
            squeeze = MovePrefs.squeeze(Store.get(this@MoveFullActivity))
        }, android.widget.FrameLayout.LayoutParams(ui.match, ui.match))
        root.addView(ui.iconButton(R.drawable.ic_close, 0xFFFFFFFF.toInt(), 0x66000000) { finish() }.apply { contentDescription = "Chiudi lo schermo intero" },
            android.widget.FrameLayout.LayoutParams(ui.dp(40), ui.dp(40), android.view.Gravity.TOP or android.view.Gravity.END).apply {
                topMargin = ui.dp(12)
                rightMargin = ui.dp(16)
            })
        setContentView(root)
    }

    /** Le barre di Android spariscono: tornano un momento strisciando dal bordo. */
    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.insetsController?.run {
            systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(android.view.WindowInsets.Type.systemBars())
        } else window.decorView.let {
            it.systemUiVisibility = it.systemUiVisibility or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }
}

/**
 * Il disegno di un movimento, che si ripete: la scena dall'alto (di lato per l'altezza, da dietro per la rotazione
 * sull'asse) con la Sony, il soggetto e il percorso, oppure quello che vede la Sony, calcolato con la prospettiva
 * dell'obiettivo ([Sight]): sole e foschia, ombre, l'erba che corre, la sfocatura del diaframma, il mosso e, a mano
 * ([handheld]), il tremolio. [full] false: solo quello che vede, piccolo e più semplice, per gli elenchi. [show]: quale dei
 * due disegni; PLAYER è quello che vede la Sony coi dati e la riga del tempo, da toccare (nella guida al drone, SCENE, sta
 * nello schermo del radiocomando). Le proporzioni le dà la lente ([squeeze]).
 */
class MoveView(context: Context, private val move: Move, private val full: Boolean, private val show: Show = Show.SCENE) : View(context) {
    enum class Show { PLAYER, SCENE, PLAN }

    companion object {
        private const val CAMERA = 0xFF3DA9FF.toInt()
        private const val SUBJECT = 0xFFFF7A59.toInt()
        private const val PLAN = 0xFF111A27.toInt()
        /** Quanto prima si aprono le immagini delle persone (millesimi). */
        private const val LOOK_AHEAD = 400L
        /** La rete su cui si stende la donna per muoverle i capelli. */
        private const val HAIR_COLS = 40
        private const val HAIR_ROWS = 64
        /** L'opacità di un istante di uno scatto lungo: dove ci sono tutti si arriva a circa l'85%. */
        private val GHOST = (255 * (1 - 0.15.pow(1.0 / Moves.PHOTO_SAMPLES))).roundToInt()

        /** Il disegno piccolo, con gli angoli tondi. */
        fun thumb(context: Context, move: Move, radius: Int, shaky: Boolean = false): MoveView = MoveView(context, move, false).apply {
            handheld = shaky
            background = GradientDrawable().apply {
                setColor(light.sky.last())
                cornerRadius = radius * resources.displayMetrics.density
            }
            clipToOutline = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        private fun mix(a: Int, b: Int, k: Double): Int {
            val t = k.coerceIn(0.0, 1.0)
            fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt()
            return (a and 0xFF000000.toInt()) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        private fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

        /** Più scuro o più chiaro di [k] volte. */
        private fun scale(c: Int, k: Double): Int {
            fun ch(shift: Int) = (((c shr shift) and 0xFF) * k).toInt().coerceIn(0, 255)
            return (c and 0xFF000000.toInt()) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        /** Che cespuglio è, dal suo [Thing.tone]: più spesso solo verde. */
        private val BUSH_KINDS = intArrayOf(0, 1, 0, 2, 0)
        private val CAR_COLORS = intArrayOf(0xFF5D7186.toInt(), 0xFFD9DADB.toInt(), 0xFF2E4C6D.toInt(), 0xFF8C2F2B.toInt(), 0xFF3B3E43.toInt(), 0xFFC9A24B.toInt())
        private val UP = P3(0.0, 0.0, 1.0)
        /** Quanto è largo l'attico rispetto alla casa, e quanto sporgono i balconi (metri). */
        private const val ATTIC_WIDE = 0.78
        private const val BALCONY = 0.7
        /** Il fianco di un'auto fino ai finestrini: avanti e in alto, dal muso in su e poi verso la coda. */
        private val CAR_SIDE = listOf(2.15 to 0.38, 2.15 to 0.68, 1.98 to 0.8, 1.0 to 0.95, -1.8 to 0.98, -2.12 to 0.88, -2.15 to 0.4, -1.95 to 0.28, 1.95 to 0.28)
        private val SCREEN = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
        private val SKY_STOPS = floatArrayOf(0f, 0.42f, 0.76f, 1f)

        /** Il prato visto da vicino: macchie di verdi diversi, con qualche filo chiaro o scuro, che si ripete senza cuciture. */
        private val grass: Bitmap by lazy {
            noise(256, 7, listOf(4 to 0.34, 8 to 0.24, 16 to 0.17, 32 to 0.13, 64 to 0.12)) { v, r ->
                val c = mix(0xFF3E6A31.toInt(), 0xFF8AAC5E.toInt(), (v - 0.5) * 2.4 + 0.5)
                when {
                    r < 0.05 -> mix(c, 0xFFB8CF88.toInt(), 0.35)
                    r > 0.94 -> mix(c, 0xFF23421D.toInt(), 0.4)
                    else -> c
                }
            }.apply { setHasMipMap(true) }
        }

        /** L'asfalto da vicino: i sassolini, e zone più chiare o più scure dove è consumato. Trasparente: va sopra al colore. */
        private val asphalt: Bitmap by lazy {
            noise(256, 21, listOf(3 to 0.3, 7 to 0.25, 24 to 0.2, 64 to 0.25)) { v, r ->
                val a = ((v - 0.5) * 95).toInt()
                when {
                    r < 0.06 -> 0x26F0EBDD
                    r > 0.93 -> 0x2A000000
                    a > 0 -> alpha(0xFFE9E4D8.toInt(), a.coerceAtMost(70))
                    else -> alpha(0xFF000000.toInt(), (-a).coerceAtMost(80))
                }
            }.apply { setHasMipMap(true) }
        }

        /** La ghiaia: sassi chiari e scuri, e la terra che si vede fra l'uno e l'altro. */
        private val gravel: Bitmap by lazy {
            noise(256, 33, listOf(4 to 0.24, 11 to 0.16, 40 to 0.25, 90 to 0.35)) { v, r ->
                val a = ((v - 0.5) * 200).toInt()
                when {
                    r < 0.08 -> 0x48FFF8E6
                    r > 0.93 -> 0x40423521
                    a > 0 -> alpha(0xFFFFF3D8.toInt(), a.coerceAtMost(60))
                    else -> alpha(0xFF5B4A30.toInt(), (-a).coerceAtMost(64))
                }
            }.apply { setHasMipMap(true) }
        }

        /** La grana: puntini chiari e scuri, appena visibili. */
        private val grain: Bitmap by lazy {
            val random = java.util.Random(11)
            val n = 128
            val px = IntArray(n * n) {
                val a = random.nextInt(16)
                if (random.nextBoolean()) (a shl 24) or 0xFFFFFF else a shl 24
            }
            Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        }

        /** Rumore liscio che si ripete: la somma di griglie sempre più fitte, [n] × [n] pixel colorati da [color] (valore, caso). */
        private fun noise(n: Int, seed: Long, octaves: List<Pair<Int, Double>>, color: (Double, Double) -> Int): Bitmap {
            val random = java.util.Random(seed)
            val grids = octaves.map { (g, amp) -> Triple(g, amp, DoubleArray(g * g) { random.nextDouble() }) }
            val total = octaves.sumOf { it.second }
            fun smooth(t: Double) = t * t * (3 - 2 * t)
            val px = IntArray(n * n)
            for (y in 0 until n) for (x in 0 until n) {
                var v = 0.0
                for ((g, amp, cells) in grids) {
                    val fx = x * g.toDouble() / n
                    val fy = y * g.toDouble() / n
                    val x0 = fx.toInt()
                    val y0 = fy.toInt()
                    val tx = smooth(fx - x0)
                    val ty = smooth(fy - y0)
                    fun c(i: Int, j: Int) = cells[(j % g) * g + (i % g)]
                    val top = c(x0, y0) + (c(x0 + 1, y0) - c(x0, y0)) * tx
                    val bottom = c(x0, y0 + 1) + (c(x0 + 1, y0 + 1) - c(x0, y0 + 1)) * tx
                    v += amp * (top + (bottom - top) * ty)
                }
                px[y * n + x] = color(v / total, random.nextDouble())
            }
            return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        }

        /** I colori delle bombolette. */
        private val SPRAYS = intArrayOf(0xFFFF4D6D.toInt(), 0xFF38C6F4.toInt(), 0xFFFFD23F.toInt(), 0xFF8BE04E.toInt(), 0xFFB983FF.toInt(), 0xFFF4F2EC.toInt())

        /** Il contorno convesso di punti per terra, in senso antiorario. */
        private fun hull(points: List<P3>): List<P3> {
            val sorted = points.sortedWith(compareBy({ it.x }, { it.y }))
            if (sorted.size < 3) return sorted
            fun cross(o: P3, a: P3, b: P3) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
            val lower = ArrayList<P3>()
            for (p in sorted) {
                while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0) lower.removeAt(lower.size - 1)
                lower.add(p)
            }
            val upper = ArrayList<P3>()
            for (p in sorted.asReversed()) {
                while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0) upper.removeAt(upper.size - 1)
                upper.add(p)
            }
            return lower.dropLast(1) + upper.dropLast(1)
        }
    }

    /** Gli assi di una cosa girata verso [facing]: [front] davanti a lei, [side] alla sua destra. */
    private class Basis(val at: P3, facing: Double) {
        val front = P3(sin(facing), cos(facing))
        val side = P3(cos(facing), -sin(facing))
        fun p(u: Double, v: Double, z: Double) = at + side * u + front * v + P3(0.0, 0.0, z)
    }

    private val leafFilters = HashMap<Int, ColorMatrixColorFilter>()
    private val density = resources.displayMetrics.density
    private var start = SystemClock.uptimeMillis()
    /** Fermo a questo punto del movimento (0–1), o null se corre. */
    var held: Double? = null
        set(value) {
            field = value
            invalidate()
        }
    /** L'ora del giorno: il sole e i colori di tutta la scena. */
    var light: Daylight = MovePrefs.light(Store.get(context))
        set(value) {
            field = value
            leafFilters.clear()
            invalidate()
        }
    /** Chi fa il soggetto: l'uomo o la donna. */
    var model: People.Model = MovePrefs.model(Store.get(context))
        set(value) {
            field = value
            invalidate()
        }
    /**
     * Quanto stringe la lente (1: normale). L'anamorfica tiene la stessa altezza e fa entrare più mondo di lato: il
     * video finito è più largo e basso, e le luci fanno la riga di bagliore.
     */
    var squeeze = 1f
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }
    private val anamorphic get() = squeeze != 1f
    /** Il disegno dall'alto ha la lente del video che segue. */
    private val press get() = follow?.squeeze ?: squeeze
    /** La focale che dà lo stesso campo di lato senza anamorfica: con questa si disegna tutto. */
    private fun mmAt(s: Double) = move.mmAt(s) / press
    /** Una faccia girata verso [normal]: più chiara quanto più guarda il sole. */
    private fun lighten(c: Int, normal: P3) = scale(c, 0.6 + 0.45 * max(0.0, normal.dot(light.sun)))

    /** A mano: l'immagine trema un po'. */
    var handheld = false
        set(value) {
            field = value
            invalidate()
        }
    private var downX = 0f
    private var downY = 0f
    private var scrubbing = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
    private val path = Path()
    private val seen = Rect()
    /** Quanto è leggera una persona o un'auto disegnata: meno di 255 quando è un istante di uno scatto lungo. */
    private var ghost = 255
    private val blurs = HashMap<Int, BlurMaskFilter>()
    /** La foschia della cosa che si sta disegnando (0–1) e da che parte arriva il sole (+1 da destra). */
    private var haze = 0.0
    private var lit = 1f
    /** La focale adesso, di lato ([mmAt]): cambia con lo zoom. */
    private var lens = move.mm
    /** Il prato due volte, a scale diverse, perché non si veda dove si ripete. */
    private val lawns = List(2) { spread(grass) }
    private val asphalts by lazy { spread(asphalt) }
    private val gravels by lazy { spread(gravel) }
    private fun spread(texture: Bitmap) = BitmapShader(texture, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
        // il terreno lontano resta nitido senza sfarfallare; nei test (Robolectric) non c'è
        if (Build.VERSION.SDK_INT >= 34 && Build.FINGERPRINT != "robolectric") maxAnisotropy = 8
    }
    private val grainShader = BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    private val grainShift = java.util.Random()
    private val matrix = Matrix()
    private val src = FloatArray(8)
    private val dst = FloatArray(8)
    private val shadows = Path()
    /** Il soggetto adesso: il fuoco è su di lui, e se è un'auto è quella rossa. */
    private var target: Thing? = null
    private val face = Path()

    init {
        if (full) {
            contentDescription = "${move.name}: il disegno del movimento. Tocca per fermarlo o farlo ripartire"
            isClickable = true
        }
    }

    private fun dp(v: Float) = v * density
    private fun cycle(ahead: Long = 0) = ((now + ahead - start).coerceAtLeast(0) % move.clock.cycle) / move.clock.cycle.toDouble()
    /** Il disegno col quale questo va insieme: stesso punto, sempre. */
    var follow: MoveView? = null
    /** A che punto del giro è (0–1), anche nelle parti ferme all'inizio e alla fine. */
    fun turn(): Double = follow?.turn() ?: held?.let { move.clock.cycleAt(it) } ?: cycle()
    /**
     * L'ora del fotogramma che si sta disegnando: quella dello schermo, uguale per tutta la scena. Con l'ora del momento in
     * cui si disegna, che cambia un po' a ogni fotogramma, il movimento non sarebbe uniforme.
     */
    private var now = SystemClock.uptimeMillis()
    /** I secondi della scena, per il vento e il tremolio: fermando il disegno si ferma anche lei, senza salti. */
    private var clock = 0.0
    /** [time] del disegno che si sta facendo. */
    private var air = 0.0
    fun progress(): Double = follow?.progress() ?: held ?: move.clock.progress(cycle())

    /** Un'immagine di una persona è pronta: si ridisegna, anche fermi. */
    private val redraw: () -> Unit = { postInvalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Sprites.ready = redraw
    }

    override fun onDetachedFromWindow() {
        if (Sprites.ready === redraw) Sprites.ready = null
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val frame = (w / Anamorphic.aspect(16, 9, squeeze)).roundToInt()
        val h = when (show) {
            Show.PLAN -> (w * 0.6f).toInt()
            Show.SCENE -> frame
            // col telefono sdraiato il video intero deve starci in altezza
            Show.PLAYER -> min(frame, (resources.displayMetrics.heightPixels * 0.85f).toInt())
        }
        setMeasuredDimension(w, resolveSize(h, heightSpec))
    }

    /** Passa a questo fotogramma. Lo chiama anche il disegno che lo segue, quando questo è fuori dallo schermo. */
    private fun tick() {
        val frame = AnimationUtils.currentAnimationTimeMillis()
        if (held == null) clock += (frame - now).coerceIn(0, 100) / 1000.0
        now = frame
    }

    /** Dove sta il video: il più grande che ci sta con le sue proporzioni, al centro. */
    private fun picture(): RectF {
        val (w, h) = Anamorphic.fit(width.toFloat(), height.toFloat(), Anamorphic.aspect(16, 9, squeeze))
        // un pixel di arrotondamento non deve lasciare un filo ai bordi
        if (width - w < 2 && height - h < 2) return RectF(0f, 0f, width.toFloat(), height.toFloat())
        return RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
    }

    override fun onDraw(canvas: Canvas) {
        follow?.tick()
        tick()
        val s = progress()
        // tutte le immagini da qui al prossimo disegno, non solo una: a ogni disegno il passo può avanzare di più di una
        if (held == null && show != Show.PLAN) for (i in 0..2) prepare(move.clock.progress(cycle(LOOK_AHEAD + i * 6)), passing = i == 0)
        lens = mmAt(s)
        if (show == Show.PLAN) {
            val area = RectF(0f, 0f, width.toFloat(), height.toFloat())
            when (move.diagram) {
                Diagram.TOP -> plan(canvas, area, s)
                Diagram.SIDE -> side(canvas, area, s)
                Diagram.BACK -> back(canvas, area, s)
            }
        } else frame(canvas, picture(), s)
        // si muove solo quando si vede
        if (held == null && getGlobalVisibleRect(seen)) postInvalidateOnAnimation()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (show != Show.PLAYER) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                scrubbing = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                if (!scrubbing && dx > slop && dx > abs(event.y - downY)) {
                    scrubbing = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (scrubbing) held = (event.x / width.toDouble()).coerceIn(0.0, 1.0)
            }
            MotionEvent.ACTION_UP -> if (!scrubbing) performClick()
            MotionEvent.ACTION_CANCEL -> scrubbing = false
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        toggle()
        return true
    }

    /** Si ferma, o riparte da dove era fermo. */
    fun toggle() {
        val now = held
        if (now == null) {
            held = progress()
        } else {
            // riparte da dove era fermo
            start = SystemClock.uptimeMillis() - (move.clock.cycleAt(now) * move.clock.cycle).toLong()
            held = null
        }
    }

    /**
     * Dove sta davvero la camera: a mano trema un po' (rotazioni piccole e lente, che lo SteadyShot non toglie tutte);
     * camminando va su e giù a ogni passo, anche col gimbal, che toglie solo le rotazioni.
     */
    private fun shaken(s: Double): Pose {
        val pose = move.pose(s)
        // l'iperlapse è fatto di foto ferme: niente tremolio e niente passi
        // la Snorricam è legata al corpo: i suoi sobbalzi sono già nella posa, a tempo coi passi
        // il braccio robotico è fermo per terra: non fa passi e non trema
        if (move.flown || move.photos > 0 || move.id == "snorricam" || move.id == "robot-arm") return pose
        // quanto si sta camminando: sale alla partenza e scende all'arrivo; un drone o un'auto non fanno passi
        val a = (s - 0.004).coerceAtLeast(0.0)
        val b = (s + 0.004).coerceAtMost(1.0)
        val speed = (move.pose(b).at - move.pose(a).at).length() / (b - a) * move.clock.let { it.rate(it.cycleAt(s)) }
        val walking = ease(speed / 0.8) * (1 - ease((speed - 3) / 2))
        val step = walking * sin(clock * 2 * PI * 1.8) * (if (handheld) 0.018 else 0.008)
        if (!handheld) return pose.copy(at = pose.at + P3(0.0, 0.0, step))
        val k = (1 + 0.6 * walking) * move.shake
        fun wave(a: Double, b: Double, c: Double) = (0.6 * sin(clock * a + c) + 0.4 * sin(clock * b + 2 * c)) * k
        return Pose(pose.at + P3(0.0, 0.0, step), pose.yaw + 0.0045 * wave(4.1, 9.7, 0.3), pose.pitch + 0.0040 * wave(5.3, 11.9, 1.7),
            pose.roll + 0.0055 * wave(3.1, 7.3, 2.9))
    }

    /** L'ora delle cose che si muovono da sole: nell'iperlapse va a scatti, foto per foto. */
    private fun time(s: Double) = if (move.photos > 0) Moves.photo(s, move.photos) * Moves.PHOTO_GAP else clock

    private fun ease(t: Double) = t.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    /** Il vento in un punto, da -1 a 1: raffiche che attraversano la scena, così le cose vicine si piegano una dopo l'altra. */
    private fun wind(at: P3) = (0.65 * sin(air * 1.3 - at.x * 0.45 - at.y * 0.3) + 0.35 * sin(air * 2.9 - at.x * 1.1 + at.y * 0.7)).toFloat()

    // ---- quello che vede la Sony

    private fun frame(canvas: Canvas, r: RectF, s: Double) {
        canvas.save()
        canvas.translate(r.left, r.top)
        val w = r.width().toDouble()
        val h = r.height().toDouble()
        canvas.clipRect(0f, 0f, w.toFloat(), h.toFloat())
        // a foto, tutto il fotogramma è quello del momento dello scatto
        val at = if (move.photos > 0) Moves.photo(s, move.photos).toDouble() / move.photos else s
        val pose = shaken(at)
        scene(canvas, pose, at, w, h)
        // il mosso: le rotazioni velocissime lasciano la scia
        if (move.blur) {
            val a = (s - 0.01).coerceAtLeast(0.0)
            val b = (s + 0.01).coerceAtMost(1.0)
            val from = move.pose(a)
            val to = move.pose(b)
            // gira, si inclina, rolla o zooma in fretta
            val speed = abs(to.yaw - from.yaw) + abs(to.pitch - from.pitch) + abs(to.roll - from.roll) + abs(ln(move.mmAt(b) / move.mmAt(a)))
            // la scia si allunga e si accorcia con la velocità: non si accende e non si spegne di colpo
            val trail = 0.048 * ease(speed / 0.15)
            if (trail > 0.001) {
                // la media di più istanti appena prima, tutti col peso uguale: una scia continua, non copie staccate; le
                // persone in ogni istante con l'immagine scelta da adesso, così braccia e gambe non si sdoppiano
                val steps = 6
                seenFrom = pose
                for (i in 1..steps) {
                    val layer = canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), 255 / (i + 1))
                    val earlier = (s - i * trail / steps).coerceAtLeast(0.0)
                    lens = mmAt(earlier)
                    scene(canvas, move.pose(earlier), earlier, w, h)
                    canvas.restoreToCount(layer)
                }
                seenFrom = null
                lens = mmAt(s)
            }
        }
        // nella Snorricam, girando, il sole entra nell'inquadratura e fa riflesso nell'obiettivo
        if (move.id == "snorricam") flare(canvas, pose, w, h)
        if (full && anamorphic && light.lamps) streaks(canvas, pose, w, h)
        // l'obiettivo scurisce un po' gli angoli
        paint.color = 0xFF000000.toInt()
        paint.shader = RadialGradient(w.toFloat() / 2, h.toFloat() / 2, (w * 0.62).toFloat(), intArrayOf(0, 0, 0x55000000), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        paint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        // la grana, che cambia a ogni fotogramma
        if (full) {
            if (held == null) matrix.setTranslate(grainShift.nextInt(128).toFloat(), grainShift.nextInt(128).toFloat()) else matrix.reset()
            grainShader.setLocalMatrix(matrix)
            paint.shader = grainShader
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        }
        paint.shader = null
        if (show == Show.PLAYER) {
            label(canvas, "COSA VEDE LA SONY · ${Math.round(lens * squeeze)} mm · f/${aperture()}" + if (move.photos > 0) (if (move.exposure > 0) " · ${move.exposure.roundToInt()}″ con ND" else "") + " · foto ${max(1, Moves.photo(s, move.photos))}/${move.photos}" else "", dp(10f), dp(10f), dark = true)
            paint.color = 0x66000000
            canvas.drawRect(0f, h.toFloat() - dp(3f), w.toFloat(), h.toFloat(), paint)
            paint.color = CAMERA
            canvas.drawRect(0f, h.toFloat() - dp(3f), (w * s).toFloat(), h.toFloat(), paint)
        }
        canvas.restore()
    }

    /** Il riflesso del sole nell'obiettivo: l'alone e qualche cerchio dalla parte opposta, che salgono piano da fuori campo. */
    private fun flare(canvas: Canvas, pose: Pose, w: Double, h: Double) {
        val sun = Sight.project(pose, pose.at + light.sun * 1000.0, lens, w, h) ?: return
        val inside = min(min(sun[0], w - sun[0]), min(sun[1], h - sun[1])) / (w * 0.12) + 1
        // la luna abbaglia molto meno del sole
        val k = ease(inside) * if (light == Daylight.NIGHT) 0.35 else 1.0
        if (k <= 0) return
        paint.style = Paint.Style.FILL
        paint.color = 0xFF000000.toInt()
        paint.xfermode = SCREEN
        val r = (w * 0.4).toFloat()
        paint.shader = RadialGradient(sun[0].toFloat(), sun[1].toFloat(), r, intArrayOf(alpha(0xFFFFFFFF.toInt(), (230 * k).toInt()), alpha(light.glow, (90 * k).toInt()), alpha(light.glow, 0)),
            floatArrayOf(0f, 0.18f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(sun[0].toFloat(), sun[1].toFloat(), r, paint)
        paint.shader = null
        for ((along, size, color) in listOf(Triple(0.55, 0.025, 0xFFFFD9A0), Triple(1.3, 0.05, 0xFF9AD0FF), Triple(1.7, 0.018, 0xFFC8FFB0))) {
            paint.color = alpha(color.toInt(), (38 * k).toInt())
            canvas.drawCircle((sun[0] + (w / 2 - sun[0]) * along).toFloat(), (sun[1] + (h / 2 - sun[1]) * along).toFloat(), (w * size).toFloat(), paint)
        }
        paint.xfermode = null
    }

    private fun aperture() = move.aperture.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }

    /** Tutta la scena da [pose]: il roll gira l'immagine, per questo cielo e prato vanno oltre i bordi. */
    private fun scene(canvas: Canvas, pose: Pose, s: Double, w: Double, h: Double) {
        canvas.save()
        if (pose.roll != 0.0) canvas.rotate(-Math.toDegrees(pose.roll).toFloat(), (w / 2).toFloat(), (h / 2).toFloat())
        val mm = lens
        val f = Sight.focal(mm, w)
        val horizon = Sight.horizon(pose, mm, w, h).toFloat()
        val wf = w.toFloat()
        val hf = h.toFloat()
        val big = (w + h).toFloat()
        lit = if (light.sun.dot(pose.right) > 0) 1f else -1f
        paint.style = Paint.Style.FILL
        paint.maskFilter = null
        // il colore dell'ora va su ogni cosa mentre la si disegna, così le luci accese restano chiare
        shade = if (light == Daylight.DAY) null else dim(light.filter, 0.0)
        paint.colorFilter = shade
        stroke.colorFilter = shade
        lettering.colorFilter = shade
        if (seenFrom == null) {
            sources.clear()
            covers.clear()
        }
        // il cielo, più chiaro verso l'orizzonte, e il sole se è davanti
        paint.shader = LinearGradient(0f, horizon - hf * light.skyHigh, 0f, horizon, light.skyBefore, SKY_STOPS, Shader.TileMode.CLAMP)
        canvas.drawRect(-big, -big, wf + big, horizon, paint)
        Sight.project(pose, pose.at + light.sun * 1000.0, mm, w, h)?.let { sun ->
            val x = sun[0].toFloat()
            val y = sun[1].toFloat()
            val halo = (w * if (light == Daylight.DAY) 0.45 else 0.8).toFloat()
            paint.shader = RadialGradient(x, y, halo, intArrayOf(alpha(light.disc, 0xCC), alpha(light.glow, if (light == Daylight.DAY) 0x44 else 0x80), alpha(light.glow, 0)), floatArrayOf(0f, if (light == Daylight.DAY) 0.35f else 0.22f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, halo, paint)
            paint.shader = null
            paint.color = light.disc
            if (light == Daylight.NIGHT) {
                // la luna, col suo colore
                unshaded {
                    canvas.drawCircle(x, y, (w * 0.017).toFloat(), paint)
                    paint.color = 0x50A9B4D6
                    canvas.drawCircle(x - (w * 0.004).toFloat(), y - (w * 0.003).toFloat(), (w * 0.005).toFloat(), paint)
                    canvas.drawCircle(x + (w * 0.005).toFloat(), y + (w * 0.004).toFloat(), (w * 0.0035).toFloat(), paint)
                }
            } else canvas.drawCircle(x, y, (w * if (light == Daylight.DAY) 0.018 else 0.026).toFloat(), paint)
        }
        if (light == Daylight.NIGHT) sky(canvas, pose, w, h, horizon, big)
        // il prato
        paint.shader = LinearGradient(0f, horizon, 0f, horizon + hf, light.groundFar, light.groundNear, Shader.TileMode.CLAMP)
        canvas.drawRect(-big, horizon, wf + big, hf + big, paint)
        lawn(canvas, pose, w, h, big, horizon)
        paint.shader = null
        paint.alpha = 255
        for (t in Moves.ground) if (t.patch) patch(canvas, pose, t, w, h)
        // lontano il prato si perde nella foschia
        val ahead = P3(sin(pose.yaw), cos(pose.yaw))
        val far = Sight.project(pose, P3(pose.at.x, pose.at.y) + ahead * 70.0, mm, w, h)?.get(1)?.toFloat() ?: (horizon + hf * 0.3f)
        paint.shader = LinearGradient(0f, horizon, 0f, far.coerceIn(horizon + 4f, horizon + hf * 0.5f), alpha(light.groundFar, 0xE0), alpha(light.groundFar, 0), Shader.TileMode.CLAMP)
        canvas.drawRect(-big, horizon, wf + big, hf + big, paint)
        paint.shader = null

        target = move.subject(s)
        // chi passa e le auto vanno per conto loro, col tempo vero: non dipendono dal movimento (nelle miniature niente passanti)
        air = time(s)
        // col tempo lungo chi si muove si disegna in tanti istanti dello scatto, ognuno leggero: viene mosso
        val instants = Moves.instants(move, air).let { if (full) it else it.take(1) }
        val passers = if (full) instants.flatMap { Moves.passers(move, it) } else emptyList()
        // chi aspetta l'autobus e gli animali: nelle miniature niente
        val still = if (full) Moves.waiting else emptyList()
        val pets = if (full) Moves.pets(move, air) else emptyList()
        gaits = walkers.at(s) + passers + still
        val cars = instants.map { Moves.traffic(move, it) }
        val moving = if (instants.size > 1) HashSet<Thing>(passers.map { it.first } + cars.flatten()) else emptySet<Thing>()
        // per terra resta solo l'ombra di metà scatto
        val middle = if (instants.size > 1) instants[instants.size / 2].let { t ->
            HashSet<Thing>(Moves.passers(move, t).map { it.first } + cars[instants.size / 2])
        } else emptySet<Thing>()
        val all = move.things(s) + passers.map { it.first } + still.map { it.first } + pets + cars.flatten()
        streets(canvas, pose, all.mapNotNull { it.road }, w, h)
        // i ciuffi dopo le strade: quelli sul bordo del sentiero lo coprono un po'
        if (full) for (t in tufts) tuft(canvas, pose, t, f, w, h)
        for (t in all) if (t.kind == Thing.Kind.MONUMENT) piazza(canvas, pose, t, w, h)
        // le cose solide si vedono anche col centro dietro la camera (l'auto su cui è montata)
        val things = all
            .filter { it.kind != Thing.Kind.ROAD && inView(pose, it, w) }
            .mapNotNull { t ->
                val depth = Sight.local(pose, t.at).z
                if (depth > Sight.NEAR || corners(t)?.any { Sight.local(pose, it).z > Sight.NEAR } == true) t to depth else null
            }
            // l'autobus è lungo: in fila conta il suo punto più vicino alla camera, non il centro
            .sortedByDescending { (t, depth) -> if (t.kind == Thing.Kind.BUS) alongside(pose, t) else depth }
        // le ombre per terra, sotto tutto, tutte insieme perché dove si sovrappongono non diventino più scure
        shadows.reset()
        for ((t, depth) in things) if (depth < 90 && (t !in moving || t in middle)) shadow(pose, t, w, h)
        paint.color = light.shadow
        paint.maskFilter = if (full) blurOf(3f) else null
        canvas.drawPath(shadows, paint)
        paint.maskFilter = null
        // la luce dei lampioni e dei fari per terra
        if (light.lamps) for ((t, depth) in things) if (depth < 80) pool(canvas, pose, t, w, h)
        val subject = things.firstOrNull { it.first == target }?.second ?: 3.0
        for ((t, depth) in things) {
            haze = if (t.kind == Thing.Kind.CLOUD) 0.15 else Sight.haze(depth * light.mist)
            // la sfocatura: il fuoco è sul soggetto
            val soft = if (full && t.kind != Thing.Kind.CLOUD) (Sight.blur(mm * squeeze, move.aperture, subject, depth, w / squeeze) / 2).coerceAtMost(w / squeeze * 0.02) else 0.0
            val filter = if (soft > 0.4) blurOf(soft.toFloat()) else null
            paint.maskFilter = filter
            stroke.maskFilter = filter
            softness = soft
            if (full && light.lamps && seenFrom == null) cover(pose, t, depth, w, h)
            // col tempo lungo il bagliore lo fanno i fari di metà scatto, non quelli di tutti gli istanti
            flaring = t !in moving || t in middle
            if (t !in moving) thing(canvas, pose, t, depth, w, h)
            else if (t.kind == Thing.Kind.PERSON || t.kind == Thing.Kind.PET) {
                ghost = GHOST
                thing(canvas, pose, t, depth, w, h)
                ghost = 255
            } else {
                val box = around(pose, t, w, h)
                val layer = canvas.saveLayerAlpha(box, GHOST)
                thing(canvas, pose, t, depth, w, h)
                canvas.restoreToCount(layer)
            }
            paint.maskFilter = null
            stroke.maskFilter = null
        }
        shade = null
        paint.colorFilter = null
        stroke.colorFilter = null
        lettering.colorFilter = null
        // le stelle e la luna non mettono bagliore caldo nell'obiettivo
        if (light == Daylight.DAWN || light == Daylight.SUNSET) grade(canvas, pose, w, h)
        canvas.restore()
    }

    // ---- le luci della città

    /** Il colore dell'ora sulle cose che si stanno disegnando; null di giorno. */
    private var shade: ColorMatrixColorFilter? = null
    /** Una luce accesa vista sullo schermo, per il bagliore dell'anamorfica. */
    private class Source(val x: Double, val y: Double, val depth: Double, val power: Double, val color: Int)
    private val sources = ArrayList<Source>()
    /** La cosa che si sta disegnando può fare bagliore? */
    private var flaring = true
    private val covers = ArrayList<Night.Cover>()
    private val glows = HashMap<Int, RadialGradient>()
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** Il filtro che moltiplica per [color], lasciato andare verso il bianco di [spared]. */
    private fun dim(color: Int, spared: Double): ColorMatrixColorFilter {
        val c = mix(color, 0xFFFFFFFF.toInt(), spared)
        return ColorMatrixColorFilter(ColorMatrix().apply { setScale(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f, 1f) })
    }

    /** I colori di un'immagine ([matrix]) e poi quello dell'ora. */
    private fun hourly(matrix: ColorMatrix, spared: Double): ColorMatrixColorFilter {
        if (light != Daylight.DAY) {
            val c = mix(light.filter, 0xFFFFFFFF.toInt(), spared)
            matrix.postConcat(ColorMatrix().apply { setScale(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f, 1f) })
        }
        return ColorMatrixColorFilter(matrix)
    }

    /** Disegna [draw] coi suoi colori, senza quello dell'ora (se [on]): sono cose accese. */
    private inline fun unshaded(on: Boolean = true, draw: () -> Unit) {
        if (!on) return draw()
        val before = shade
        val far = haze
        shade = null
        paint.colorFilter = null
        // una luce lontana si spegne meno nell'aria scura
        haze *= 0.3
        draw()
        haze = far
        shade = before
        paint.colorFilter = before
    }

    /** Il colore di una stanza accesa: un po' di foschia, niente colore dell'ora. */
    private fun glowing(c: Int) = mix(c, light.air, haze * 0.3)

    /** Il numero di una casa, dal suo posto. */
    private fun seed(at: P3) = Math.floorMod((at.x * 11).roundToInt() * 131 + (at.y * 7).roundToInt() * 17, 100003)

    /** Un alone tondo di [color], che si somma a quello che c'è sotto. */
    private fun glow(canvas: Canvas, x: Double, y: Double, rx: Double, ry: Double, color: Int, opacity: Double) {
        glowPaint.shader = glows.getOrPut(color) { RadialGradient(0f, 0f, 1f, intArrayOf(alpha(color, 0xFF), alpha(color, 0x55), alpha(color, 0)), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP) }
        glowPaint.alpha = (255 * opacity).toInt().coerceIn(0, 255)
        glowPaint.xfermode = SCREEN
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        canvas.scale(rx.toFloat(), ry.toFloat())
        canvas.drawCircle(0f, 0f, 1f, glowPaint)
        canvas.restore()
    }

    /**
     * Una lampada accesa in ([x], [y]), col vetro di raggio [r]: l'alone e il punto chiaro. Fuori fuoco diventa un disco,
     * che con l'anamorfica è ovale, in piedi.
     * [flare] dice quanto la sua luce entra forte nell'obiettivo (0: niente riga dell'anamorfica).
     */
    private fun bulb(canvas: Canvas, x: Double, y: Double, r: Double, color: Int, depth: Double, power: Double, flare: Double = 0.0) {
        val core = max(dp(0.7f).toDouble(), r)
        val strength = 0.45 + 0.55 * light.city
        glow(canvas, x, y, core * 6, core * 6, color, 0.75 * strength * (0.4 + 0.6 * power))
        val soft = softness
        glowPaint.shader = null
        glowPaint.xfermode = SCREEN
        if (full && soft > 1.5) {
            val wide = core + soft * if (anamorphic) 0.9 else 1.3
            val tall = core + soft * if (anamorphic) 1.7 else 1.3
            glowPaint.color = alpha(color, (110 * strength).toInt())
            canvas.drawOval((x - wide).toFloat(), (y - tall).toFloat(), (x + wide).toFloat(), (y + tall).toFloat(), glowPaint)
        } else {
            glowPaint.color = mix(color, 0xFFFFFFFF.toInt(), 0.55)
            canvas.drawCircle(x.toFloat(), y.toFloat(), core.toFloat(), glowPaint)
        }
        if (seenFrom == null && flaring && flare > 0) sources.add(Source(x, y, depth, power * strength * flare, color))
    }

    /** Il chiarore attorno alle finestre accese di [path]. */
    private fun halo(canvas: Canvas, path: Path, color: Int, wide: Double) {
        haloPaint.color = alpha(color, (60 * light.city).toInt())
        haloPaint.xfermode = SCREEN
        haloPaint.strokeWidth = wide.toFloat()
        haloPaint.maskFilter = blurOf(wide.toFloat().coerceAtMost(24f) / 2)
        canvas.drawPath(path, haloPaint)
    }

    /** Le finestre accese di un palazzo lontano: solo i quadratini di luce. */
    private fun farWindows(canvas: Canvas, pose: Pose, t: Thing, side: Side, eave: Double, w: Double, h: Double) {
        parts[Piece.WARM.ordinal].reset()
        val floors = floors(eave)
        val n = columns(side.half, side.main)
        val step = 2 * side.half / n
        val seed = seed(t.at) + (side.normal.x * 7 + side.normal.y * 13).roundToInt()
        for (i in 0 until floors) for (k in 0 until n) if (Night.window(seed, i, k, light) > 0) {
            val x = -side.half + (k + 0.5) * step
            val z = (i + 0.4) * eave / floors
            piece(pose, side, Piece.WARM, x - step * 0.26, x + step * 0.26, z, z + eave / floors * 0.4, w, h)
        }
        paint.colorFilter = null
        paint.color = glowing(0xFFFFC66A.toInt())
        canvas.drawPath(parts[Piece.WARM.ordinal], paint)
        paint.colorFilter = shade
    }

    /** La luce di una vetrina sul marciapiede, da [x0] a [x1] della facciata [on]. */
    private fun spill(canvas: Canvas, pose: Pose, on: (Double, Double) -> P3, normal: P3, x0: Double, x1: Double, w: Double, h: Double) {
        glowPaint.shader = null
        glowPaint.xfermode = SCREEN
        for (reach in listOf(2.4, 1.2)) {
            face.reset()
            if (!polygon(face, pose, listOf(on(x0, 0.01), on(x1, 0.01), on(x1 + 0.5, 0.01) + normal * reach, on(x0 - 0.5, 0.01) + normal * reach), w, h)) continue
            glowPaint.color = alpha(0xFFFFC66A.toInt(), (34 * light.city).toInt())
            canvas.drawPath(face, glowPaint)
        }
    }

    /** Per terra: il cerchio di luce di un lampione, o il fascio dei fari di un'auto. */
    private fun pool(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        glowPaint.shader = null
        glowPaint.xfermode = SCREEN
        fun patch(points: List<P3>, color: Int, opacity: Int) {
            face.reset()
            if (!polygon(face, pose, points, w, h)) return
            glowPaint.color = alpha(color, (opacity * light.city).toInt())
            canvas.drawPath(face, glowPaint)
        }
        when (t.kind) {
            // tanti cerchi leggeri uno sull'altro: la luce sfuma senza gradini
            Thing.Kind.POLE -> for (k in 1..11) {
                val r = t.height * 0.105 * k
                patch(List(20) { i -> t.at + P3(cos(i * PI / 10) * r, sin(i * PI / 10) * r, 0.008) }, 0xFFFFC870.toInt(), 11)
            }
            Thing.Kind.CAR, Thing.Kind.BUS -> {
                val b = Basis(t.at, t.facing)
                val from = if (t.kind == Thing.Kind.BUS) Moves.BUS_LENGTH / 2 else 2.2
                for (k in 1..3) patch(listOf(b.p(-0.7, from, 0.008), b.p(0.7, from, 0.008), b.p(0.6 + k * 0.35, from + k * 3.2, 0.008), b.p(-0.6 - k * 0.35, from + k * 3.2, 0.008)), 0xFFFFEDC0.toInt(), 24)
            }
            else -> {}
        }
    }

    /** Ricorda dov'è sullo schermo una cosa solida: le luci che ha dietro non fanno bagliore. */
    private fun cover(pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val points = when (t.kind) {
            Thing.Kind.HOUSE, Thing.Kind.WALL, Thing.Kind.BUS, Thing.Kind.CAR -> corners(t)
            Thing.Kind.SUBJECT, Thing.Kind.PERSON -> Basis(t.at, t.facing).let { b -> listOf(-0.18, 0.18).flatMap { listOf(b.p(it, 0.0, 0.0), b.p(it, 0.0, t.height)) } }
            else -> null
        } ?: return
        val seen = points.map { Sight.project(pose, it, lens, w, h) ?: return }
        covers.add(Night.Cover(seen.minOf { it[0] }, seen.minOf { it[1] }, seen.maxOf { it[0] }, seen.maxOf { it[1] }, depth))
    }

    /** Di notte: le stelle e il chiarore della città sopra i tetti. */
    private fun sky(canvas: Canvas, pose: Pose, w: Double, h: Double, horizon: Float, big: Float) {
        unshaded {
            paint.shader = null
            val f = Sight.focal(lens, w)
            for ((dir, bright) in Night.stars) {
                val c = Sight.local(pose, pose.at + dir * 1000.0)
                if (c.z <= 0) continue
                val x = w / 2 + f * c.x / c.z
                val y = h / 2 - f * c.y / c.z
                if (x < -w * 0.2 || x > w * 1.2 || y < -h * 0.5 || y > horizon) continue
                paint.color = alpha(0xFFE8EEFF.toInt(), (60 + 190 * bright).toInt())
                canvas.drawCircle(x.toFloat(), y.toFloat(), dp(0.35f) + dp(0.55f) * (bright * bright).toFloat(), paint)
            }
            paint.shader = LinearGradient(0f, horizon - (h * 0.22).toFloat(), 0f, horizon, 0x00E09A60, 0x55E09A60, Shader.TileMode.CLAMP)
            canvas.drawRect(-big, horizon - (h * 0.22).toFloat(), w.toFloat() + big, horizon, paint)
            paint.shader = null
        }
    }

    /**
     * Il bagliore dell'anamorfica: una riga azzurra, sempre orizzontale, solo quando una luce forte entra nell'obiettivo
     * (un lampione vicino, un faro che lo guarda, il sole basso).
     */
    private fun streaks(canvas: Canvas, pose: Pose, w: Double, h: Double) {
        val all = ArrayList(sources)
        // anche dal sole basso (la luna è troppo debole)
        if (light != Daylight.NIGHT) Sight.project(pose, pose.at + light.sun * 1000.0, lens, w, h)?.let { all.add(Source(it[0], it[1], 1000.0, 1.0, light.disc)) }
        val strongest = all.filter { it.x in -w * 0.05..w * 1.05 && it.y in 0.0..h && !Night.hidden(it.x, it.y, it.depth, covers) }
            .sortedByDescending { it.power / (1 + it.depth / 25) }.take(9)
        if (strongest.isEmpty()) return
        val cos = cos(-pose.roll)
        val sin = sin(-pose.roll)
        for (s in strongest) {
            // la scena è girata col rollio, la riga resta quella del sensore
            val x = w / 2 + (s.x - w / 2) * cos - (s.y - h / 2) * sin
            val y = h / 2 + (s.x - w / 2) * sin + (s.y - h / 2) * cos
            val near = s.power / (1 + s.depth.coerceAtMost(60.0) / 40)
            val long = w * (0.18 + 0.38 * near)
            glow(canvas, x, y, long, max(dp(1f).toDouble(), w * 0.008), 0xFF2F7BFF.toInt(), 0.95 * near.coerceAtMost(1.0))
            glow(canvas, x, y, long * 0.55, max(dp(0.6f).toDouble(), w * 0.0028), 0xFFA8D4FF.toInt(), near.coerceAtMost(1.0))
            glow(canvas, x, y, w * 0.02, w * 0.032, s.color, 0.4 * near.coerceAtMost(1.0))
        }
    }

    private fun alongside(pose: Pose, t: Thing): Double {
        val front = P3(sin(t.facing), cos(t.facing))
        val half = Moves.BUS_LENGTH / 2
        return Sight.local(pose, t.at + front * (pose.at - t.at).dot(front).coerceIn(-half, half)).z
    }

    /** Il riquadro dello schermo dove sta [t]; tutto il fotogramma se un suo angolo è dietro la camera. */
    private fun around(pose: Pose, t: Thing, w: Double, h: Double): RectF {
        val whole = RectF(-w.toFloat(), -h.toFloat(), 2 * w.toFloat(), 2 * h.toFloat())
        val points = corners(t)?.map { Sight.project(pose, it, lens, w, h) ?: return whole } ?: return whole
        val box = RectF(points.minOf { it[0] }.toFloat(), points.minOf { it[1] }.toFloat(), points.maxOf { it[0] }.toFloat(), points.maxOf { it[1] }.toFloat())
        box.inset(-box.width() * 0.15f - 4f, -box.height() * 0.3f - 4f)
        return box
    }

    /** Il bagliore del sole basso che entra nell'obiettivo. */
    private fun grade(canvas: Canvas, pose: Pose, w: Double, h: Double) {
        paint.shader = null
        Sight.project(pose, pose.at + light.sun * 1000.0, lens, w, h)?.let { sun ->
            val r = (w * 0.75).toFloat()
            paint.color = 0xFF000000.toInt()
            paint.xfermode = SCREEN
            paint.shader = RadialGradient(sun[0].toFloat(), sun[1].toFloat(), r, intArrayOf(alpha(light.glow, 0x70), alpha(light.glow, 0x24), alpha(light.glow, 0)), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(sun[0].toFloat(), sun[1].toFloat(), r, paint)
            paint.shader = null
        }
        paint.xfermode = null
    }

    /** Può vedersi, o far vedere la sua ombra? Quello che è tutto dietro o di lato non si disegna. */
    private fun inView(pose: Pose, t: Thing, w: Double): Boolean {
        if (t.kind == Thing.Kind.MOUNTAIN || t.kind == Thing.Kind.CLOUD) return true
        val c = Sight.local(pose, t.at + P3(0.0, 0.0, t.height / 2))
        val reach = max(t.height, if (t.kind == Thing.Kind.BUS) Moves.BUS_LENGTH else t.width) * 0.8 + 2
        // fino agli angoli dell'immagine, anche girata; con l'ombra
        val wide = w * 0.62 / Sight.focal(lens, w)
        val room = reach * hypot(1.0, wide) + t.height * light.stretch
        return c.z > -room && hypot(c.x, c.y) < max(c.z, 0.0) * wide + room
    }

    private fun blurOf(radius: Float): BlurMaskFilter {
        // a passi piccoli, così mettendo a fuoco non si vedono i gradini
        val key = Math.round(radius * 5).coerceAtLeast(1)
        return blurs.getOrPut(key) { BlurMaskFilter(key / 5f, BlurMaskFilter.Blur.NORMAL) }
    }

    private fun tint(c: Int) = mix(c, light.air, haze)

    /** Una macchia del prato: un'ellisse per terra, vista in prospettiva. */
    private fun patch(canvas: Canvas, pose: Pose, t: Tuft, w: Double, h: Double) {
        path.reset()
        for (i in 0 until 10) {
            val a = i * PI / 5
            val p = Sight.project(pose, t.at + P3(cos(a) * t.size, sin(a) * t.size * 0.7), lens, w, h) ?: return
            if (i == 0) path.moveTo(p[0].toFloat(), p[1].toFloat()) else path.lineTo(p[0].toFloat(), p[1].toFloat())
        }
        path.close()
        paint.color = if (t.tone > 0.5) 0x1A1E3A12 else 0x14E8F0C0
        canvas.drawPath(path, paint)
    }

    /** Un ciuffo d'erba: qualche filo verso l'alto, più piccolo e chiaro lontano. */
    private fun tuft(canvas: Canvas, pose: Pose, t: Tuft, f: Double, w: Double, h: Double) {
        val p = Sight.project(pose, t.at, lens, w, h) ?: return
        if (p[2] > 18) return
        val size = (t.size * f / p[2]).toFloat()
        if (size < 1.5f) return
        // compare piano, non di colpo
        val shown = min((18 - p[2]) / 5, (size - 1.5) / 2.5).coerceIn(0.0, 1.0)
        val x = p[0].toFloat()
        val y = p[1].toFloat()
        if (x < -size || x > w + size || y < -size || y > h + size * 2) return
        stroke.color = alpha(mix(if (t.tone > 0.5) 0xFF355E2A.toInt() else 0xFF6E9852.toInt(), light.groundFar, p[2] / 22), (255 * shown).toInt())
        stroke.strokeWidth = max(1f, size * 0.12f)
        val bend = wind(t.at) * size * 0.16f
        canvas.drawLine(x, y, x - size * 0.35f + bend, y - size, stroke)
        canvas.drawLine(x, y, x + size * 0.05f + bend * 1.2f, y - size * 1.2f, stroke)
        canvas.drawLine(x, y, x + size * 0.4f + bend * 0.85f, y - size * 0.85f, stroke)
    }

    /** I ciuffi d'erba di questo movimento: non in mezzo ai suoi sentieri. */
    private val tufts by lazy {
        val roads = move.extras.mapNotNull { it.road }
        Moves.ground.filter { t -> !t.patch && roads.none { it.track.distance(t.at) < it.width / 2 - 0.15 } }
    }

    /**
     * Il prato vero: la texture stesa per terra con la prospettiva giusta.
     */
    private fun lawn(canvas: Canvas, pose: Pose, w: Double, h: Double, big: Float, horizon: Float) {
        for ((i, layer) in listOf(Triple(7.0, 0.0, 255), Triple(23.0, 0.7, 80)).withIndex()) {
            val (tile, turn, opacity) = layer
            if (!lay(lawns[i], pose, tile, turn, w, h)) return
            paint.shader = lawns[i]
            paint.color = 0xFF000000.toInt()
            paint.alpha = opacity
            paint.isFilterBitmap = true
            canvas.drawRect(-big, horizon + 0.5f, w.toFloat() + big, h.toFloat() + big, paint)
        }
    }

    /**
     * Stende per terra una texture che si ripete ogni [tile] metri, girata di [turn]. Quattro punti del terreno davanti alla
     * camera e dove cadono sull'immagine bastano per la trasformazione di tutto il piano; false se la camera guarda altrove.
     */
    private fun lay(texture: BitmapShader, pose: Pose, tile: Double, turn: Double, w: Double, h: Double): Boolean {
        val ahead = P3(sin(pose.yaw), cos(pose.yaw))
        val side = P3(cos(pose.yaw), -sin(pose.yaw))
        val foot = P3(pose.at.x, pose.at.y)
        val px = 256 / tile
        fun u(p: P3) = p.x * cos(turn) - p.y * sin(turn)
        fun v(p: P3) = p.x * sin(turn) + p.y * cos(turn)
        // l'origine sull'angolo di una piastrella: i numeri restano piccoli e la texture non salta
        val u0 = Math.floor(u(foot) / tile) * tile
        val v0 = Math.floor(v(foot) / tile) * tile
        var ok = false
        for ((near, far) in listOf(4.0 to 24.0, 30.0 to 120.0)) {
            ok = true
            listOf(P3(near, -near), P3(near, near), P3(far, far * 0.5), P3(far, -far * 0.5)).forEachIndexed { k, d ->
                val g = foot + ahead * d.x + side * d.y
                val p = Sight.project(pose, g, lens, w, h)
                if (p == null) ok = false else {
                    src[k * 2] = ((u(g) - u0) * px).toFloat()
                    src[k * 2 + 1] = ((v(g) - v0) * px).toFloat()
                    dst[k * 2] = p[0].toFloat()
                    dst[k * 2 + 1] = p[1].toFloat()
                }
            }
            if (ok) break
        }
        if (!ok || !matrix.setPolyToPoly(src, 0, dst, 0, 4)) return false
        texture.setLocalMatrix(matrix)
        return true
    }

    /** Un poligono della scena nel [target]: tagliato dove passa dietro l'obiettivo, poi proiettato; false se non resta niente. */
    private fun polygon(target: Path, pose: Pose, points: List<P3>, w: Double, h: Double): Boolean {
        val f = Sight.focal(lens, w)
        val near = Sight.NEAR * 2
        var n = 0
        fun put(c: P3) {
            val x = (w / 2 + f * c.x / c.z).toFloat()
            val y = (h / 2 - f * c.y / c.z).toFloat()
            if (n++ == 0) target.moveTo(x, y) else target.lineTo(x, y)
        }
        val local = points.map { Sight.local(pose, it) }
        for (i in local.indices) {
            val a = local[i]
            val b = local[(i + 1) % local.size]
            if (a.z >= near) put(a)
            if ((a.z >= near) != (b.z >= near)) put(a + (b - a) * ((near - a.z) / (b.z - a.z)))
        }
        if (n == 0) return false
        target.close()
        return n >= 3
    }

    /** Una riga della scena, tagliata davanti all'obiettivo. */
    private fun line(canvas: Canvas, pose: Pose, from: P3, to: P3, w: Double, h: Double) {
        var a = Sight.local(pose, from)
        var b = Sight.local(pose, to)
        val near = Sight.NEAR * 2
        if (a.z < near && b.z < near) return
        if (a.z < near) a = a + (b - a) * ((near - a.z) / (b.z - a.z))
        else if (b.z < near) b = b + (a - b) * ((near - b.z) / (a.z - b.z))
        val f = Sight.focal(lens, w)
        canvas.drawLine((w / 2 + f * a.x / a.z).toFloat(), (h / 2 - f * a.y / a.z).toFloat(),
            (w / 2 + f * b.x / b.z).toFloat(), (h / 2 - f * b.y / b.z).toFloat(), stroke)
    }

    /** Si vede il lato di una faccia girata verso [normal] che passa per [on]? */
    private fun faces(pose: Pose, on: P3, normal: P3) = normal.dot(pose.at - on) > 1e-6

    /** Una faccia piana: solo se guarda verso la camera, colorata secondo il sole. */
    private fun face(canvas: Canvas, pose: Pose, points: List<P3>, normal: P3, color: Int, w: Double, h: Double): Boolean {
        if (!faces(pose, points[0], normal)) return false
        face.reset()
        if (!polygon(face, pose, points, w, h)) return false
        paint.color = tint(lighten(color, normal))
        canvas.drawPath(face, paint)
        return true
    }

    /** Un rettangolo su una faccia: [on] porta le coordinate della faccia (di lato, in alto) nella scena. */
    private fun panel(canvas: Canvas, pose: Pose, on: (Double, Double) -> P3, x0: Double, x1: Double, z0: Double, z1: Double, color: Int, w: Double, h: Double) {
        face.reset()
        if (!polygon(face, pose, listOf(on(x0, z0), on(x1, z0), on(x1, z1), on(x0, z1)), w, h)) return
        paint.color = tint(color)
        canvas.drawPath(face, paint)
    }

    /** Un parallelepipedo: mezza larghezza [a], mezza profondità [d], da [z0] a [z1]; le facce si vedono senza ordine, è convesso. */
    private fun box(canvas: Canvas, pose: Pose, b: Basis, a: Double, d: Double, z0: Double, z1: Double, color: Int, w: Double, h: Double) {
        face(canvas, pose, listOf(b.p(-a, d, z0), b.p(a, d, z0), b.p(a, d, z1), b.p(-a, d, z1)), b.front, color, w, h)
        face(canvas, pose, listOf(b.p(a, -d, z0), b.p(-a, -d, z0), b.p(-a, -d, z1), b.p(a, -d, z1)), b.front * -1.0, color, w, h)
        face(canvas, pose, listOf(b.p(a, d, z0), b.p(a, -d, z0), b.p(a, -d, z1), b.p(a, d, z1)), b.side, color, w, h)
        face(canvas, pose, listOf(b.p(-a, -d, z0), b.p(-a, d, z0), b.p(-a, d, z1), b.p(-a, -d, z1)), b.side * -1.0, color, w, h)
        face(canvas, pose, listOf(b.p(-a, -d, z1), b.p(a, -d, z1), b.p(a, d, z1), b.p(-a, d, z1)), UP, color, w, h)
        // da sotto, per un architrave sopra la camera
        face(canvas, pose, listOf(b.p(-a, d, z0), b.p(a, d, z0), b.p(a, -d, z0), b.p(-a, -d, z0)), UP * -1.0, color, w, h)
    }

    /** I punti di una casa, di un muro o di una colonna: per l'ombra. */
    private fun corners(t: Thing): List<P3>? {
        val b = Basis(t.at, t.facing)
        fun block(a: Double, d: Double, z: Double) = listOf(b.p(-a, -d, z), b.p(a, -d, z), b.p(a, d, z), b.p(-a, d, z))
        return when (t.kind) {
            Thing.Kind.HOUSE -> {
                val a = t.width / 2
                val d = a * t.house.deep
                block(a, d, 0.0) + block(a, d, t.height * t.house.eave) + when (t.house) {
                    Thing.House.SHOPS, Thing.House.FLATS -> block(a, d, t.height)
                    // l'attico sta indietro
                    Thing.House.ATTIC -> listOf(b.p(-a * ATTIC_WIDE, -d * 0.9, t.height), b.p(a * ATTIC_WIDE, -d * 0.9, t.height),
                        b.p(a * ATTIC_WIDE, d * 0.3, t.height), b.p(-a * ATTIC_WIDE, d * 0.3, t.height))
                }
            }
            Thing.Kind.MONUMENT -> block(t.width / 2, t.width * 0.2, 0.0) + block(t.width / 2, t.width * 0.2, t.height)
            Thing.Kind.WALL -> block(t.width / 2, 0.14, 0.0) + block(t.width / 2, 0.14, t.height)
            Thing.Kind.COLUMN -> block(t.width * 0.65, t.width * 0.65, 0.0) + block(t.width * 0.65, t.width * 0.65, t.height)
            Thing.Kind.CAR -> CarShape.of(t.tone).let { s ->
                block(0.9, 2.15, 0.0) + block(0.9, 2.15, 0.95) + listOf(b.p(-0.68, s.roofBack, s.top), b.p(0.68, s.roofBack, s.top), b.p(0.68, s.roofFront, s.top), b.p(-0.68, s.roofFront, s.top))
            }
            Thing.Kind.BUS -> block(t.width / 2, Moves.BUS_LENGTH / 2, 0.0) + block(t.width / 2, Moves.BUS_LENGTH / 2, t.height)
            Thing.Kind.STOP -> block(1.7, 0.55, 0.0) + block(1.7, 0.55, t.height)
            else -> null
        }
    }

    /** L'ombra per terra, dalla parte opposta al sole: quella vera per case, muri e colonne, un'ombra morbida per il resto. */
    private fun shadow(pose: Pose, t: Thing, w: Double, h: Double) {
        if (t.kind == Thing.Kind.MOUNTAIN || t.kind == Thing.Kind.CLOUD || t.kind == Thing.Kind.ROAD) return
        val box = corners(t)
        if (box != null) {
            polygon(shadows, pose, hull(box.map { P3(it.x, it.y) + light.cast * it.z }), w, h)
            return
        }
        val away = light.cast * (1 / light.stretch)
        val across = P3(-away.y, away.x)
        val long = t.height * 0.31 * light.stretch
        val wide = max(t.width * 0.5, 0.15)
        val center = t.at + away * long
        polygon(shadows, pose, List(12) { i ->
            val a = i * PI / 6
            center + away * (cos(a) * long) + across * (sin(a) * wide)
        }, w, h)
    }

    /** Un lato di una casa: [on] porta le sue coordinate (di lato, in alto) nella scena; largo due volte [half]. */
    private class Side(val half: Double, val normal: P3, val main: Boolean, val on: (Double, Double) -> P3)

    /** I pezzi di una facciata, dal basso in alto nell'ordine in cui si disegnano: ognuno un colore solo, così si disegna in una volta. */
    private enum class Piece { STONE, PANEL, DOOR, FRAME, GLASS, SKY, WARM, COOL, SHUTTER, BARS, SILL }
    private val parts = Array(Piece.entries.size) { Path() }
    private val partColors = IntArray(Piece.entries.size)
    private val lettering = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    /** Un rettangolo di una facciata, da aggiungere a [part]. */
    private fun piece(pose: Pose, side: Side, part: Piece, x0: Double, x1: Double, z0: Double, z1: Double, w: Double, h: Double) {
        polygon(parts[part.ordinal], pose, listOf(side.on(x0, z0), side.on(x1, z0), side.on(x1, z1), side.on(x0, z1)), w, h)
    }

    /** Una casa moderna in 3D, nel suo stile ([Thing.House]): finestre larghe, balconi di vetro, tetto piano e, al piano terra, i negozi. */
    private fun house(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val style = t.house
        val a = t.width / 2
        val d = a * style.deep
        val eave = t.height * style.eave
        val top = t.height
        // quanti pixel è un metro: da lontano meno dettagli
        val px = Sight.focal(lens, w) / max(depth - d, 1.0)
        val tone = Math.floorMod((t.at.x * 3 + t.at.y * 7).toInt(), 4)
        val wall = when (style) {
            Thing.House.SHOPS -> intArrayOf(0xFFF2EFE8.toInt(), 0xFFD8D2C6.toInt(), 0xFFD9BBA6.toInt(), 0xFFC3CCCC.toInt())[tone]
            Thing.House.FLATS -> intArrayOf(0xFFF5F4F0.toInt(), 0xFFCBD0D5.toInt(), 0xFFEADFCB.toInt(), 0xFFB9C6B8.toInt())[tone]
            Thing.House.ATTIC -> intArrayOf(0xFFEDEBE6.toInt(), 0xFFDAD2C6.toInt(), 0xFFAEB7C0.toInt(), 0xFFE8D9C6.toInt())[tone]
        }
        val sides = listOf(
            Side(a, b.front, true) { x, z -> b.p(x, d + 0.02, z) },
            Side(a, b.front * -1.0, false) { x, z -> b.p(-x, -d - 0.02, z) },
            Side(d, b.side, false) { x, z -> b.p(a + 0.02, -x, z) },
            Side(d, b.side * -1.0, false) { x, z -> b.p(-a - 0.02, x, z) })
        // l'attico visto da sotto il terrazzo: prima dei muri, che ne coprono la parte dietro al bordo
        val under = style == Thing.House.ATTIC && pose.at.z < eave
        if (under) penthouse(canvas, pose, b, a, d, eave, top, wall, tone, px, w, h)
        for (side in sides) {
            val c = side.half
            val outline = listOf(side.on(-c, 0.0), side.on(c, 0.0), side.on(c, eave), side.on(-c, eave))
            if (face(canvas, pose, outline, side.normal, wall, w, h)) {
                if (px > 6) facade(canvas, pose, t, side, tone, eave, px, w, h)
                else if (light.lamps && px > 0.8) farWindows(canvas, pose, t, side, eave, w, h)
            }
        }
        if (style == Thing.House.ATTIC) {
            // la soletta, il terrazzo e il parapetto di vetro: prima il lato dietro, poi l'attico, poi il lato davanti
            val floor = eave + 0.15
            band(canvas, pose, b, a + 0.12, d + 0.12, eave, floor, 0xFF5B6068.toInt(), w, h)
            if (pose.at.z > floor) face(canvas, pose, listOf(b.p(-a, -d, floor), b.p(a, -d, floor), b.p(a, d, floor), b.p(-a, d, floor)), UP, 0xFFB9B2A6.toInt(), w, h)
            if (!under) {
                rails(canvas, pose, b, a, d, floor, false, w, h)
                penthouse(canvas, pose, b, a, d, eave, top, wall, tone, px, w, h)
            }
            rails(canvas, pose, b, a, d, floor, true, w, h)
        } else {
            // il parapetto del tetto piano, col suo bordo più scuro; sopra la guaina e i pannelli solari
            band(canvas, pose, b, a + 0.08, d + 0.08, eave, top - 0.08, wall, w, h)
            band(canvas, pose, b, a + 0.14, d + 0.14, top - 0.08, top, 0xFF5B6068.toInt(), w, h)
            if (pose.at.z > top) {
                face(canvas, pose, listOf(b.p(-a + 0.2, -d + 0.2, top), b.p(a - 0.2, -d + 0.2, top), b.p(a - 0.2, d - 0.2, top), b.p(-a + 0.2, d - 0.2, top)), UP, 0xFF8E9296.toInt(), w, h)
                if (px > 4) for (k in -1..1) face(canvas, pose, listOf(b.p(k * a * 0.55 - a * 0.22, -d * 0.6, top + 0.05), b.p(k * a * 0.55 + a * 0.22, -d * 0.6, top + 0.05),
                    b.p(k * a * 0.55 + a * 0.22, 0.0, top + 0.45), b.p(k * a * 0.55 - a * 0.22, 0.0, top + 0.45)), UP, 0xFF27405F.toInt(), w, h)
            }
        }
        // quello che sporge dalla facciata: solo se la si vede
        if (!faces(pose, b.p(0.0, d, 0.0), b.front)) return
        if (style != Thing.House.ATTIC) balconies(canvas, pose, t, b, a, d, eave, px, w, h)
        if (style == Thing.House.SHOPS) awnings(canvas, pose, t, b, a, d, px, w, h)
    }

    /** Solo i fianchi di un parallelepipedo, per quello che corre attorno alla casa: il sotto coprirebbe i muri. */
    private fun band(canvas: Canvas, pose: Pose, b: Basis, a: Double, d: Double, z0: Double, z1: Double, color: Int, w: Double, h: Double) {
        face(canvas, pose, listOf(b.p(-a, d, z0), b.p(a, d, z0), b.p(a, d, z1), b.p(-a, d, z1)), b.front, color, w, h)
        face(canvas, pose, listOf(b.p(a, -d, z0), b.p(-a, -d, z0), b.p(-a, -d, z1), b.p(a, -d, z1)), b.front * -1.0, color, w, h)
        face(canvas, pose, listOf(b.p(a, d, z0), b.p(a, -d, z0), b.p(a, -d, z1), b.p(a, d, z1)), b.side, color, w, h)
        face(canvas, pose, listOf(b.p(-a, -d, z0), b.p(-a, d, z0), b.p(-a, d, z1), b.p(-a, -d, z1)), b.side * -1.0, color, w, h)
    }

    /** Il parapetto di vetro attorno al terrazzo: i lati vicini a chi guarda ([near]) o quelli lontani. */
    private fun rails(canvas: Canvas, pose: Pose, b: Basis, a: Double, d: Double, floor: Double, near: Boolean, w: Double, h: Double) {
        val rails = listOf(
            b.front to { x: Double, z: Double -> b.p(x * a, d, z) },
            b.front * -1.0 to { x: Double, z: Double -> b.p(x * a, -d, z) },
            b.side to { x: Double, z: Double -> b.p(a, x * d, z) },
            b.side * -1.0 to { x: Double, z: Double -> b.p(-a, x * d, z) })
        for ((normal, on) in rails) if (faces(pose, on(0.0, floor), normal) == near) glass(canvas, pose, on, -1.0, 1.0, floor, floor + 1.0, w, h)
    }

    /** L'attico, più indietro della facciata: le vetrate e il tetto a sbalzo. */
    private fun penthouse(canvas: Canvas, pose: Pose, b: Basis, a: Double, d: Double, eave: Double, top: Double, wall: Int, tone: Int, px: Double, w: Double, h: Double) {
        val floor = eave + 0.15
        val at = Basis(b.p(0.0, -d * 0.3, 0.0), atan2(b.front.x, b.front.y))
        val ha = a * ATTIC_WIDE
        val hd = d * 0.6
        val roof = if (tone % 2 == 0) 0xFF4A4F57.toInt() else 0xFFF4F2EC.toInt()
        val oa = ha + 0.3
        val od = hd + 0.35
        // il sotto del tetto, prima dei muri che ne lasciano vedere solo il bordo
        face(canvas, pose, listOf(at.p(-oa, od, top - 0.15), at.p(oa, od, top - 0.15), at.p(oa, -od, top - 0.15), at.p(-oa, -od, top - 0.15)), UP * -1.0, scale(roof, 0.8), w, h)
        band(canvas, pose, at, ha, hd, floor, top - 0.15, scale(wall, 0.92), w, h)
        val glaze = if (light.lamps) 0xFFFFC86E.toInt() else 0xFF2B3D50.toInt()
        val walls = listOf(at.front to { x: Double, z: Double -> at.p(x * ha, hd + 0.01, z) },
            at.side to { x: Double, z: Double -> at.p(ha + 0.01, x * hd, z) },
            at.side * -1.0 to { x: Double, z: Double -> at.p(-ha - 0.01, x * hd, z) })
        for ((normal, on) in walls) if (px > 5 && faces(pose, on(0.0, floor), normal)) {
            panel(canvas, pose, on, -0.82, 0.82, floor + 0.05, top - 0.45, 0xFF3A3F45.toInt(), w, h)
            for (k in 0 until 3) {
                val on3 = light.lamps && Night.window(seed(b.at), 9, k, light) > 0
                unshaded(on3) { panel(canvas, pose, on, -0.79 + k * 0.54, -0.29 + k * 0.54, floor + 0.12, top - 0.52, if (on3) glaze else 0xFF2B3D50.toInt(), w, h) }
            }
        }
        band(canvas, pose, at, oa, od, top - 0.15, top, roof, w, h)
        if (pose.at.z > top) face(canvas, pose, listOf(at.p(-oa, -od, top), at.p(oa, -od, top), at.p(oa, od, top), at.p(-oa, od, top)), UP, roof, w, h)
    }

    /** Una lastra di vetro col corrimano, sul piano [on] (di lato, in alto). */
    private fun glass(canvas: Canvas, pose: Pose, on: (Double, Double) -> P3, x0: Double, x1: Double, z0: Double, z1: Double, w: Double, h: Double) {
        panel(canvas, pose, on, x0, x1, z0, z1, 0x559FC4D8, w, h)
        panel(canvas, pose, on, x0, x1, z1 - 0.07, z1, 0xFF4A4F57.toInt(), w, h)
    }

    /** I balconi dei piani sopra: la soletta che sporge e il parapetto di vetro. */
    private fun balconies(canvas: Canvas, pose: Pose, t: Thing, b: Basis, a: Double, d: Double, eave: Double, px: Double, w: Double, h: Double) {
        if (px < 5) return
        val floors = floors(eave)
        val storey = eave / floors
        // coi negozi un balcone lungo quanto la facciata, nelle palazzine due
        val spans = if (t.house == Thing.House.SHOPS) listOf(-a * 0.92 to a * 0.92) else listOf(-a * 0.93 to -a * 0.3, a * 0.3 to a * 0.93)
        // prima i più lontani dall'altezza di chi guarda, poi quelli davanti
        for (i in (1 until floors).sortedByDescending { abs(it * storey - pose.at.z) }) for ((x0, x1) in spans) {
            val z = i * storey
            val at = Basis(b.p((x0 + x1) / 2, d + BALCONY / 2, 0.0), atan2(b.front.x, b.front.y))
            val half = (x1 - x0) / 2
            box(canvas, pose, at, half, BALCONY / 2, z - 0.06, z + 0.12, 0xFFD5D2CA.toInt(), w, h)
            for (k in listOf(-1.0, 1.0)) if (faces(pose, at.p(k * half, 0.0, z), at.side * k))
                glass(canvas, pose, { y, v -> at.p(k * half, y, v) }, -BALCONY / 2, BALCONY / 2, z + 0.12, z + 1.05, w, h)
            glass(canvas, pose, { x, v -> at.p(x, BALCONY / 2, v) }, -half, half, z + 0.12, z + 1.05, w, h)
        }
    }

    /** Le tende dei negozi e le loro insegne, col nome ([Moves.shops]). */
    private fun awnings(canvas: Canvas, pose: Pose, t: Thing, b: Basis, a: Double, d: Double, px: Double, w: Double, h: Double) {
        if (px < 5) return
        Moves.shops(t).forEachIndexed { k, name ->
            // il primo a sinistra di chi guarda, cioè dal lato positivo
            val x1 = if (k == 0) a - 0.1 else -0.05
            val x0 = if (k == 0) 0.05 else -a + 0.1
            val color = shopColor(name)
            fun cloth(u0: Double, u1: Double, c: Int) {
                face.reset()
                if (!polygon(face, pose, listOf(b.p(u0, d + 0.03, 2.55), b.p(u1, d + 0.03, 2.55), b.p(u1, d + 0.85, 2.22), b.p(u0, d + 0.85, 2.22)), w, h)) return
                // da sotto è in ombra
                paint.color = tint(if (pose.at.z > 2.4) c else scale(c, 0.72))
                canvas.drawPath(face, paint)
                panel(canvas, pose, { x, z -> b.p(x, d + 0.85, z) }, u0, u1, 2.08, 2.22, c, w, h)
            }
            cloth(x0 + 0.1, x1 - 0.1, color)
            if (px > 10) {
                val stripe = (x1 - x0 - 0.2) / 7
                for (i in 1..5 step 2) cloth(x0 + 0.1 + i * stripe, x0 + 0.1 + (i + 1) * stripe, 0xFFF4F1EA.toInt())
            }
            sign(canvas, pose, b, d, x0 + 0.15, x1 - 0.15, name, scale(color, 0.7), px, w, h)
        }
    }

    /** L'insegna: il riquadro col nome, scritto in prospettiva sulla facciata. */
    private fun sign(canvas: Canvas, pose: Pose, b: Basis, d: Double, x0: Double, x1: Double, name: String, color: Int, px: Double, w: Double, h: Double) {
        val z0 = 2.62
        val z1 = 3.12
        val on = { x: Double, z: Double -> b.p(x, d + 0.05, z) }
        panel(canvas, pose, on, x0, x1, z0, z1, color, w, h)
        if (px < 9 || softness > 6) return
        // in alto a sinistra, in alto a destra, in basso a destra, in basso a sinistra di chi legge
        val corners = listOf(on(x1, z1), on(x0, z1), on(x0, z0), on(x1, z0))
        val wide = ((x1 - x0) * 100).toFloat()
        val tall = ((z1 - z0) * 100).toFloat()
        floatArrayOf(0f, 0f, wide, 0f, wide, tall, 0f, tall).copyInto(src)
        corners.forEachIndexed { i, corner ->
            val p = Sight.project(pose, corner, lens, w, h) ?: return
            dst[i * 2] = p[0].toFloat()
            dst[i * 2 + 1] = p[1].toFloat()
        }
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return
        lettering.color = tint(if (light.lamps) 0xFFFFE7B0.toInt() else 0xFFFFFFFF.toInt())
        lettering.colorFilter = if (light.lamps) null else shade
        lettering.maskFilter = paint.maskFilter
        lettering.textScaleX = 1f
        lettering.textSize = tall * 0.78f
        lettering.textScaleX = min(1f, wide * 0.9f / lettering.measureText(name))
        canvas.save()
        canvas.concat(matrix)
        canvas.drawText(name, wide / 2, tall * 0.78f, lettering)
        canvas.restore()
        lettering.colorFilter = shade
    }

    private fun shopColor(name: String) = when (name) {
        "BAR" -> 0xFF8C2F2B.toInt()
        "PANE" -> 0xFFC08A35.toInt()
        "FIORI" -> 0xFFB84E78.toInt()
        "LIBRI" -> 0xFF2E4C6D.toInt()
        "FARMACIA" -> 0xFF2E8B57.toInt()
        "GELATI" -> 0xFF2A9AA8.toInt()
        "MODA" -> 0xFF34363C.toInt()
        "PIZZA" -> 0xFFC2452D.toInt()
        "FRUTTA" -> 0xFF5E8C31.toInt()
        else -> 0xFF5A4A8A.toInt()
    }

    /** Le vetrine dei due negozi, con la merce in mostra, e le porte a vetri. */
    private fun shopfronts(canvas: Canvas, pose: Pose, t: Thing, side: Side, px: Double, w: Double, h: Double) {
        val c = side.half
        Moves.shops(t).forEachIndexed { k, name ->
            val x1 = if (k == 0) c - 0.1 else -0.05
            val x0 = if (k == 0) 0.05 else -c + 0.1
            val color = shopColor(name)
            val glaze = if (light.lamps) 0xFFFFD58A.toInt() else 0xFF33495E.toInt()
            panel(canvas, pose, side.on, x0, x1, 0.0, 2.58, 0xFF3A3F45.toInt(), w, h)
            // la porta verso il centro, la vetrina verso l'angolo
            val cut = if (k == 0) x0 + (x1 - x0) * 0.34 else x1 - (x1 - x0) * 0.34
            val show = if (k == 0) cut to x1 - 0.12 else x0 + 0.12 to cut
            val door = if (k == 0) x0 + 0.12 to cut - 0.1 else cut + 0.1 to x1 - 0.12
            unshaded(light.lamps) {
                panel(canvas, pose, side.on, show.first, show.second, 0.4, 2.15, glaze, w, h)
                panel(canvas, pose, side.on, door.first, door.second, 0.04, 2.15, glaze, w, h)
            }
            // la vetrina accesa illumina il marciapiede
            if (light.lamps) spill(canvas, pose, side.on, side.normal, show.first, show.second, w, h)
            if (px < 14 || softness > 5) return@forEachIndexed
            // la merce su due ripiani
            val step = (show.second - show.first) / 6
            for (shelf in 0..1) {
                val z = 0.55 + shelf * 0.62
                panel(canvas, pose, side.on, show.first, show.second, z - 0.05, z, 0xFFCFC3B0.toInt(), w, h)
                for (i in 0 until 6) {
                    val x = show.first + (i + 0.2) * step
                    val tall = 0.18 + Math.floorMod(i * 5 + shelf * 3 + name.length, 4) * 0.07
                    val goods = if ((i + shelf) % 3 == 0) 0xFFF2E3B8.toInt() else if ((i + shelf) % 3 == 1) color else scale(color, 1.5)
                    panel(canvas, pose, side.on, x, x + step * 0.6, z, z + tall, goods, w, h)
                }
            }
            panel(canvas, pose, side.on, show.first, show.second, 1.95, 2.15, 0x40FFFFFF, w, h)
            val middle = (door.first + door.second) / 2
            panel(canvas, pose, side.on, middle - 0.03, middle + 0.03, 0.04, 2.15, 0xFF3A3F45.toInt(), w, h)
            panel(canvas, pose, side.on, middle + 0.08, middle + 0.14, 0.9, 1.35, 0xFFE8E8E8.toInt(), w, h)
        }
    }

    /** Quanti piani stanno in muri alti [eave]. */
    private fun floors(eave: Double) = max(1, Math.round(eave / 3.1).toInt())

    /** Quante finestre stanno di fila su un lato largo due volte [half]. */
    private fun columns(half: Double, main: Boolean) = max(if (main) 3 else 1, (2 * half / 2.6).toInt())

    /** Porte, finestre e decori di un lato, piano per piano, nello stile della casa. */
    private fun facade(canvas: Canvas, pose: Pose, t: Thing, side: Side, tone: Int, eave: Double, px: Double, w: Double, h: Double) {
        val style = t.house
        val n = side.normal
        for (p in parts) p.reset()
        fun color(part: Piece, c: Int, lit: Boolean = true) { partColors[part.ordinal] = tint(if (lit) lighten(c, n) else c) }
        color(Piece.STONE, 0xFF6E7278.toInt())
        color(Piece.PANEL, intArrayOf(0xFFB5654A.toInt(), 0xFF3F6470.toInt(), 0xFFC99A45.toInt(), 0xFF5A626C.toInt())[tone])
        color(Piece.DOOR, 0xFF2F343B.toInt())
        color(Piece.FRAME, 0xFF3A3F45.toInt())
        color(Piece.GLASS, 0xFF2B3D50.toInt(), false)
        color(Piece.SKY, mix(0xFF7E99B2.toInt(), light.sky[2], if (light.lamps) 0.6 else 0.0), false)
        // le stanze accese: luce calda, o quella fredda di una televisione; il colore dell'ora non le tocca
        partColors[Piece.WARM.ordinal] = glowing(0xFFFFC66A.toInt())
        partColors[Piece.COOL.ordinal] = glowing(0xFFCFE4FF.toInt())
        color(Piece.SHUTTER, 0xFFBFC3C6.toInt())
        color(Piece.BARS, 0xFF3A3F45.toInt())
        color(Piece.SILL, 0xFFE4E1DA.toInt())
        val c = side.half
        val fine = px > 14 && softness < 5
        val floors = floors(eave)
        val storey = eave / floors
        val n0 = columns(c, side.main)
        val step = 2 * c / n0
        val half = min(0.85, step * 0.37)
        val shops = style == Thing.House.SHOPS && side.main
        // cosa c'è dipinto qui: il murale sul fianco, o davanti al piano terra da un lato; la scritta sul fianco o davanti
        val mural = Moves.mural(t)
        val word = Moves.tag(t)
        // di quanto il lato sta a destra o a sinistra: zero davanti e dietro, mezza casa sui fianchi
        val aside = (side.on(0.0, 0.0) - t.at).dot(P3(cos(t.facing), -sin(t.facing)))
        val flank = abs(aside) > 0.1
        val wholeSide = mural != null && flank
        val tagged = word != null && flank && aside * (if (tone % 2 == 0) 1 else -1) > 0
        val front = side.main && style != Thing.House.SHOPS && (mural != null || word != null)
        // lo zoccolo
        piece(pose, side, Piece.STONE, -c, c, 0.0, 0.35, w, h)
        // il riquadro colorato che sale su un lato della facciata
        if (style != Thing.House.SHOPS && side.main) piece(pose, side, Piece.PANEL, -c, -c + step, 0.35, eave, w, h)
        // la fascia fra un piano e l'altro
        for (i in 1 until floors) piece(pose, side, Piece.SILL, -c, c, i * storey - 0.1, i * storey + 0.05, w, h)
        for (i in 0 until floors) for (k in 0 until n0) {
            if (i == 0 && shops) continue
            // dove c'è il dipinto niente finestre
            if (wholeSide || i == 0 && (tagged || front && k == if (mural != null) 0 else n0 - 1)) continue
            val x = -c + (k + 0.5) * step
            val z = i * storey
            if (i == 0 && side.main && k == n0 / 2) {
                // il portone a vetri, con la pensilina e il gradino
                val top = min(2.35, storey - 0.3)
                piece(pose, side, Piece.DOOR, x - 0.62, x + 0.62, 0.06, top, w, h)
                piece(pose, side, Piece.GLASS, x - 0.5, x - 0.06, 0.2, top - 0.15, w, h)
                piece(pose, side, Piece.GLASS, x + 0.06, x + 0.5, 0.2, top - 0.15, w, h)
                // l'androne è sempre acceso
                if (light.lamps) for (e in listOf(-0.5, 0.06)) piece(pose, side, Piece.WARM, x + e, x + e + 0.44, 0.2, top - 0.15, w, h)
                piece(pose, side, Piece.FRAME, x - 0.9, x + 0.9, top + 0.06, top + 0.18, w, h)
                if (fine) piece(pose, side, Piece.SILL, x - 0.85, x + 0.85, 0.0, 0.12, w, h)
                continue
            }
            // sui balconi le porte finestre
            val french = side.main && style != Thing.House.ATTIC && i > 0
            val sill = z + if (french) 0.1 else min(0.85, storey * 0.3)
            val high = z + storey * 0.84
            // ogni tanto la tapparella è un po' abbassata
            val blind = Math.floorMod(i * 7 + k * 3 + tone + (n.x * 5).toInt(), 4).let { if (it < 2) it * 0.2 else 0.0 }
            opening(pose, side, x, sill, high, half, blind, fine, w, h)
            when (if (light.lamps) Night.window(seed(t.at) + (n.x * 7 + n.y * 13).roundToInt(), i, k, light) else 0) {
                1 -> piece(pose, side, Piece.WARM, x - half, x + half, sill + 0.03, high - 0.02, w, h)
                2 -> piece(pose, side, Piece.COOL, x - half, x + half, sill + 0.03, high - 0.02, w, h)
            }
        }
        for (part in Piece.entries) {
            val path = parts[part.ordinal]
            if (path.isEmpty) continue
            paint.color = partColors[part.ordinal]
            val on = part == Piece.WARM || part == Piece.COOL
            if (on) paint.colorFilter = null
            canvas.drawPath(path, paint)
            // il chiarore attorno alla finestra
            if (on && full && fine) halo(canvas, path, paint.color, max(2.0, px * 0.18))
            if (on) paint.colorFilter = shade
        }
        val seed = Math.floorMod((t.at.x * 11).roundToInt() * 5 + (t.at.y * 7).roundToInt() * 3 + (n.x * 3 + n.y * 9).roundToInt(), 997)
        if (mural != null && wholeSide) mural(canvas, pose, side.on, -c + 0.25, c - 0.25, 0.4, eave - 0.45, mural, w, h)
        if (mural != null && front) mural(canvas, pose, side.on, -c + 0.12, -c + step - 0.1, 0.4, storey - 0.2, mural, w, h)
        if (px > 9) wear(canvas, pose, side, seed, eave, fine, w, h)
        if (tagged) spray(canvas, pose, side.on, -c + 0.35, c - 0.35, 0.7, 2.1, word!!, seed, w, h)
        if (word != null && front) spray(canvas, pose, side.on, c - step + 0.1, c - 0.1, 0.6, 1.7, word, seed, w, h)
        if (shops) shopfronts(canvas, pose, t, side, px, w, h)
    }

    /** Il tempo sul muro, appena un accenno: lo sporco in basso, le colature sotto il tetto e qualche rappezzo dell'intonaco. */
    private fun wear(canvas: Canvas, pose: Pose, side: Side, seed: Int, eave: Double, fine: Boolean, w: Double, h: Double) {
        val c = side.half
        fun roll(i: Int, n: Int) = Math.floorMod(seed * 37 + i * 101 + i * i * 13, n)
        // lo sporco che risale dal marciapiede
        for (i in 0 until 3) stain(canvas, pose, side.on, -c + (i + 0.5) * 2 * c / 3, 0.35, c / 2.6, 0.3 + roll(i, 4) * 0.08, seed + i, 0x30382A18, w, h)
        // il rappezzo, più chiaro o più scuro
        stain(canvas, pose, side.on, (roll(7, 100) / 100.0 - 0.5) * c * 1.5, 1.0 + roll(8, 100) / 100.0 * (eave - 2.0).coerceAtLeast(0.0),
            0.35 + roll(9, 4) * 0.12, 0.25 + roll(10, 4) * 0.1, seed, if (seed % 2 == 0) 0x3CF4EBD8 else 0x2C403428, w, h)
        if (!fine) return
        // le colature dal parapetto, più strette in fondo
        for (i in 0 until 5) {
            val x = -c * 0.94 + roll(i + 20, 100) / 100.0 * c * 1.88
            val long = 0.35 + roll(i + 30, 9) * 0.14
            panel(canvas, pose, side.on, x, x + 0.11, eave - long * 0.5, eave, 0x2A302A20, w, h)
            panel(canvas, pose, side.on, x + 0.03, x + 0.08, eave - long, eave, 0x26302A20, w, h)
        }
    }

    /** Una finestra larga al centro [x] di una facciata, dal davanzale [z0] a [z1], larga due volte [half]: telaio scuro, vetro col cielo e tapparella [blind]. */
    private fun opening(pose: Pose, side: Side, x: Double, z0: Double, z1: Double, half: Double, blind: Double, fine: Boolean, w: Double, h: Double) {
        piece(pose, side, Piece.FRAME, x - half - 0.07, x + half + 0.07, z0 - 0.05, z1 + 0.08, w, h)
        piece(pose, side, Piece.GLASS, x - half, x + half, z0 + 0.03, z1 - 0.02, w, h)
        piece(pose, side, Piece.SKY, x - half, x + half, z0 + (z1 - z0) * 0.6, z1 - 0.02, w, h)
        if (blind > 0) piece(pose, side, Piece.SHUTTER, x - half, x + half, z1 - (z1 - z0) * blind, z1 - 0.02, w, h)
        if (!fine) return
        piece(pose, side, Piece.BARS, x - 0.03, x + 0.03, z0, z1, w, h)
        piece(pose, side, Piece.SILL, x - half - 0.12, x + half + 0.12, z0 - 0.12, z0 - 0.04, w, h)
    }

    /**
     * Il monumento: un arco di trionfo di pietra. Prima l'interno del passaggio, poi la facciata con il vano dell'arco, che lo
     * copre dove serve, poi cornicioni, attico e colonne, dal basso in alto.
     */
    private fun monument(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val stone = 0xFFDCCFB6.toInt()
        val a = t.width / 2
        val d = t.width * 0.2
        val z = t.height
        val r = t.width * 0.17
        val spring = z * 0.4
        val cornice = z * 0.7
        val steps = 12
        val px = Sight.focal(lens, w) / max(depth - d, 1.0)
        /** L'arco, da destra a sinistra. */
        fun arc(i: Int, k: Double = r) = (PI * i / steps).let { cos(it) * k to spring + sin(it) * k }
        // la trabeazione, l'attico e il cornicione in cima: quelli sopra la camera si disegnano dall'alto in giù e quelli sotto
        // dal basso in su, così ognuno copre quello che deve
        val floors = listOf<Pair<Double, () -> Unit>>(
            z * 0.665 to { box(canvas, pose, b, a + 0.25, d + 0.9, z * 0.665, cornice, scale(stone, 0.97), w, h) },
            cornice to { box(canvas, pose, b, a + 0.5, d + 1.1, cornice, cornice + z * 0.025, scale(stone, 1.06), w, h) },
            cornice + z * 0.025 to { attic(canvas, pose, b, a - 0.1, d + 0.1, cornice + z * 0.025, z, stone, px, w, h) },
            z * 0.95 to { box(canvas, pose, b, a + 0.25, d + 0.45, z * 0.95, z, scale(stone, 1.06), w, h) })
        for ((from, draw) in floors.reversed()) if (from >= pose.at.z) draw()
        // dentro il passaggio
        for (k in listOf(1.0, -1.0))
            face(canvas, pose, listOf(b.p(r * k, d, 0.0), b.p(r * k, -d, 0.0), b.p(r * k, -d, spring), b.p(r * k, d, spring)), b.side * -k, scale(stone, 0.8), w, h)
        for (i in 0 until steps) {
            val (x0, z0) = arc(i)
            val (x1, z1) = arc(i + 1)
            val m = PI * (i + 0.5) / steps
            face(canvas, pose, listOf(b.p(x0, d, z0), b.p(x0, -d, z0), b.p(x1, -d, z1), b.p(x1, d, z1)), (b.side * cos(m) + UP * sin(m)) * -1.0, scale(stone, 0.72), w, h)
        }
        // i fianchi e le due facciate
        for (k in listOf(1.0, -1.0)) {
            face(canvas, pose, listOf(b.p(a * k, d, 0.0), b.p(a * k, -d, 0.0), b.p(a * k, -d, cornice), b.p(a * k, d, cornice)), b.side * k, stone, w, h)
            val n = b.front * k
            val on = { x: Double, y: Double -> b.p(x, (d + 0.02) * k, y) }
            val outline = listOf(b.p(-a, d * k, 0.0), b.p(-a, d * k, cornice), b.p(a, d * k, cornice), b.p(a, d * k, 0.0), b.p(r, d * k, 0.0)) +
                (0..steps).map { val (x, y) = arc(it); b.p(x, d * k, y) } + b.p(-r, d * k, 0.0)
            if (!face(canvas, pose, outline, n, stone, w, h) || px < 4) continue
            // la ghiera dell'arco
            face.reset()
            if (polygon(face, pose, (0..steps).map { val (x, y) = arc(it, r * 1.2); on(x, y) } + (steps downTo 0).map { val (x, y) = arc(it); on(x, y) }, w, h)) {
                paint.color = tint(lighten(0xFFC7B798.toInt(), n))
                canvas.drawPath(face, paint)
            }
            panel(canvas, pose, on, -r * 0.13, r * 0.13, spring + r * 0.95, spring + r * 1.35, lighten(0xFFEADFC9.toInt(), n), w, h)
            // i rilievi fra le colonne: un riquadro incassato, con la cornice
            for (s in listOf(-1.0, 1.0)) for ((low, high) in listOf(z * 0.17 to z * 0.36, z * 0.42 to z * 0.58)) {
                val x = s * a * 0.68
                panel(canvas, pose, on, x - a * 0.13, x + a * 0.13, low, high, lighten(0xFFEADFC9.toInt(), n), w, h)
                panel(canvas, pose, on, x - a * 0.11, x + a * 0.11, low + 0.18, high - 0.18, lighten(0xFFB7A78A.toInt(), n), w, h)
                if (px > 9) for (j in 0..3) panel(canvas, pose, on, x - a * 0.09 + j * a * 0.048, x - a * 0.06 + j * a * 0.048, low + 0.25, high - 0.35 - (j % 2) * 0.15, lighten(0xFFD5C7AC.toInt(), n), w, h)
            }
        }
        // lo zoccolo, solo ai lati del passaggio, e le colonne
        for (s in listOf(-1.0, 1.0)) box(canvas, pose, Basis(b.p(s * (a + r) / 2, 0.0, 0.0), t.facing), (a - r) / 2 + 0.06, d + 0.1, 0.0, z * 0.05, scale(stone, 0.88), w, h)
        for (k in listOf(-1.0, 1.0)) {
            if (!faces(pose, b.p(0.0, d * k, 0.0), b.front * k)) continue
            for (x in listOf(-0.93, -0.43, 0.43, 0.93)) {
                val at = Basis(b.p(x * a, (d + 0.4) * k, 0.0), t.facing)
                box(canvas, pose, at, 0.5, 0.45, 0.0, z * 0.13, scale(stone, 0.95), w, h)
                box(canvas, pose, at, 0.33, 0.33, z * 0.13, z * 0.63, scale(stone, 1.05), w, h)
                box(canvas, pose, at, 0.47, 0.44, z * 0.63, z * 0.665, scale(stone, 0.96), w, h)
            }
        }
        for ((from, draw) in floors) if (from < pose.at.z) draw()
        // i fari ai piedi delle colonne e le lanterne ai lati dell'arco
        for (k in listOf(-1.0, 1.0)) {
            if (!faces(pose, b.p(0.0, d * k, 0.0), b.front * k)) continue
            for (x in listOf(-0.93, -0.43, 0.43, 0.93)) Sight.project(pose, b.p(x * a, (d + 0.95) * k, 0.2), lens, w, h)?.let {
                if (light.lamps) bulb(canvas, it[0], it[1], Sight.focal(lens, w) * 0.11 / it[2], 0xFFFFE0A0.toInt(), it[2], 0.7)
            }
            for (x in listOf(-0.68, 0.68)) lantern(canvas, pose, Basis(b.p(x * a, (d + 0.25) * k, 0.0), t.facing), z * 0.39, w, h)
        }
    }

    /** Una lanterna all'altezza [z]: di giorno il suo vetro, con le luci accese fa chiaro. */
    private fun lantern(canvas: Canvas, pose: Pose, b: Basis, z: Double, w: Double, h: Double) {
        box(canvas, pose, b, 0.16, 0.16, z - 0.06, z, 0xFF2F343B.toInt(), w, h)
        unshaded(light.lamps) { box(canvas, pose, b, 0.11, 0.11, z, z + 0.32, if (light.lamps) 0xFFFFD58A.toInt() else 0xFFB9C6CF.toInt(), w, h) }
        box(canvas, pose, b, 0.17, 0.17, z + 0.32, z + 0.4, 0xFF2F343B.toInt(), w, h)
        if (light.lamps) Sight.project(pose, b.p(0.0, 0.0, z + 0.16), lens, w, h)?.let { bulb(canvas, it[0], it[1], Sight.focal(lens, w) * 0.14 / it[2], 0xFFFFD58A.toInt(), it[2], 0.8) }
    }

    /** L'attico dell'arco, con l'iscrizione: da [z0], per un monumento alto [z]. */
    private fun attic(canvas: Canvas, pose: Pose, b: Basis, a: Double, d: Double, z0: Double, z: Double, stone: Int, px: Double, w: Double, h: Double) {
        box(canvas, pose, b, a, d, z0, z * 0.95, stone, w, h)
        if (px <= 4) return
        for (k in listOf(-1.0, 1.0)) {
            val n = b.front * k
            if (!faces(pose, b.p(0.0, d * k, 0.0), n)) continue
            val on = { x: Double, y: Double -> b.p(x * k, (d + 0.02) * k, y) }
            panel(canvas, pose, on, -a * 0.62, a * 0.62, z * 0.765, z * 0.915, lighten(0xFFEADFC9.toInt(), n), w, h)
            // l'iscrizione: da lontano sono solo righe
            if (px <= 7) continue
            face.reset()
            for ((i, wide) in listOf(0.5, 0.42, 0.3).withIndex()) {
                val y = z * (0.885 - i * 0.042)
                var x = -a * wide
                while (x < a * wide) {
                    polygon(face, pose, listOf(on(x, y - z * 0.018), on(x + 0.2, y - z * 0.018), on(x + 0.2, y), on(x, y)), w, h)
                    x += 0.34
                }
            }
            paint.color = tint(lighten(0xFF8F8067.toInt(), n))
            canvas.drawPath(face, paint)
        }
    }

    /** La piazza lastricata attorno al monumento, e il viale che ci arriva. */
    private fun piazza(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        haze = Sight.haze((t.at - pose.at).length() * light.mist)
        val r = t.width * 0.95
        for ((k, color) in listOf(1.0 to 0xFFA79C88.toInt(), 0.96 to 0xFFBDB29C.toInt())) {
            face.reset()
            if (!polygon(face, pose, List(28) { i -> (i * 2 * PI / 28).let { b.p(cos(it) * r * k, sin(it) * r * k, 0.004) } }, w, h)) continue
            paint.color = tint(color)
            canvas.drawPath(face, paint)
        }
    }

    /**
     * Un albero: il tronco e i rami in 3D, poi la chioma del suo tipo ([Trees]) stesa dov'è davvero, con la grandezza della sua
     * distanza: con la camera inclinata quella della base è un'altra, e un albero accanto alla camera copriva tutto
     * (Snorricam). Dall'alto la chioma si vede tonda, non schiacciata. Il vento la piega.
     */
    private fun tree(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val kind = t.tree
        val from = t.height * kind.from
        val middle = t.at + P3(0.0, 0.0, (from + t.height) / 2)
        val local = Sight.local(pose, middle)
        // una chioma che la camera attraversa svanisce avvicinandosi, invece di coprire tutto e sparire di colpo
        val solid = ease((local.z - 0.4) / 1.4)
        if (solid <= 0.0) return
        val f = Sight.focal(lens, w)
        val across = t.width / 2 * f / local.z
        if (across < 0.4) return
        val center = Sight.project(pose, middle, lens, w, h) ?: return
        val size = max(across, t.height * f / local.z)
        if (center[0] + size < -w * 0.3 || center[0] - size > w * 1.3 || center[1] + size < -h || center[1] - size > h * 2) return
        val layer = if (solid < 1) canvas.saveLayerAlpha(null, (255 * solid).toInt()) else -1
        trunk(canvas, pose, t, w, h)
        // l'asse della chioma sullo schermo, preso al centro perché non finisca dietro la camera
        val up = min(0.5, local.z * 0.3)
        val above = Sight.project(pose, middle + P3(0.0, 0.0, up), lens, w, h)
        val below = Sight.project(pose, middle - P3(0.0, 0.0, up), lens, w, h)
        if (above != null && below != null) {
            val dx = above[0] - below[0]
            val dy = below[1] - above[1]
            val tall = hypot(dx, dy) / (2 * up) * (t.height - from) / 2
            // guardandola dall'alto o dal basso si vede quanto è larga, non quanto è alta
            val steep = (middle - pose.at).let { it.z / it.length() }
            val high = hypot(tall, across * steep)
            val turn = Math.toDegrees(atan2(dx, dy)) * (tall / across * 4).coerceIn(0.0, 1.0)
            canvas.save()
            canvas.translate(center[0].toFloat(), center[1].toFloat())
            canvas.rotate(turn.toFloat())
            canvas.translate(0f, high.toFloat())
            canvas.skew(-wind(t.at) * 0.022f + 0.006f * sin(air * 2.3 + t.at.x * 3).toFloat(), 0f)
            canvas.translate(0f, -high.toFloat())
            leaves(canvas, Trees.crown(kind) { Sprites.ready?.invoke() }, across, high, light.sun.dot(pose.forward))
            canvas.restore()
        }
        if (layer >= 0) canvas.restoreToCount(layer)
    }

    /** Le foglie di un albero o di un cespuglio ([images], nitida e sfocate) al centro del foglio, larga due volte [across] e alta due volte [high]; [against] quanto si guarda verso il sole. */
    private fun leaves(canvas: Canvas, images: List<Bitmap>?, across: Double, high: Double, against: Double) {
        if (images == null) {
            // le foglie non sono ancora pronte: per un attimo la sagoma
            paint.color = tint(0xFF38582C.toInt())
            canvas.drawOval(-across.toFloat(), -high.toFloat(), across.toFloat(), high.toFloat(), paint)
            return
        }
        val k = 1 / (1 - 2 * Trees.MARGIN)
        crownBox.set((-across * k).toFloat(), (-high * k).toFloat(), (across * k).toFloat(), (high * k).toFloat())
        // controluce la chioma è più scura
        val shade = 1.0 - 0.28 * against.coerceIn(-0.2, 1.0)
        sprite.colorFilter = leafFilter(haze, shade)
        // fuori fuoco: fra le due copie sfocate più vicine, così mettendo a fuoco non si vedono i gradini
        val soft = softness * images[0].width / crownBox.width()
        val level = if (soft <= 0.5) 0.0 else (ln(soft * 2) / ln(2.0)).coerceIn(0.0, Trees.LEVELS - 1.0)
        val i = level.toInt()
        sprite.alpha = 255
        canvas.drawBitmap(images[i], null, crownBox, sprite)
        if (level > i) {
            sprite.alpha = (255 * (level - i)).toInt()
            canvas.drawBitmap(images[i + 1], null, crownBox, sprite)
            sprite.alpha = 255
        }
    }

    private val crownBox = RectF()

    /** I colori delle foglie: più scuri di [shade] volte e poi verso quello dell'aria di [amount]; a passi piccoli, riusati. */
    private fun leafFilter(amount: Double, shade: Double): ColorMatrixColorFilter {
        val a = Math.round(amount * 100).toInt()
        val s = Math.round(shade * 100).toInt()
        return leafFilters.getOrPut(a * 1000 + s) {
            val keep = (1 - a / 100f) * s / 100f
            fun ch(shift: Int) = ((light.air shr shift) and 0xFF) * a / 100f
            hourly(ColorMatrix(floatArrayOf(keep, 0f, 0f, 0f, ch(16), 0f, keep, 0f, 0f, ch(8), 0f, 0f, keep, 0f, ch(0), 0f, 0f, 0f, 1f, 0f)), 0.0)
        }
    }

    /** Il tronco, più stretto in alto e più chiaro dalla parte del sole, e i rami che entrano nella chioma. */
    private fun trunk(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val kind = t.tree
        val top = t.height * (kind.from + (1 - kind.from) * 0.3)
        val thick = t.height * kind.trunk / 2
        val bark = when (kind) {
            Thing.Tree.BIRCH -> 0xFFD9D5CB.toInt()
            Thing.Tree.PINE -> 0xFF8A5B43.toInt()
            Thing.Tree.POPLAR -> 0xFF7A7362.toInt()
            else -> 0xFF5E4736.toInt()
        }
        val right = P3(cos(pose.yaw), -sin(pose.yaw))
        fun strip(from: Double, to: Double, color: Int) {
            val low = thick * 1.25
            val high = thick * 0.65
            val bend = right * (wind(t.at) * 0.012 * t.height)
            val up = P3(0.0, 0.0, top)
            face.reset()
            if (!polygon(face, pose, listOf(t.at + right * (low * from), t.at + right * (low * to), t.at + up + bend + right * (high * to), t.at + up + bend + right * (high * from)), w, h)) return
            paint.color = tint(color)
            canvas.drawPath(face, paint)
        }
        strip(-1.0, 1.0, scale(bark, 0.72))
        // il lato al sole
        val sun = light.sun.dot(right).coerceIn(-1.0, 1.0)
        strip(-0.55 + sun * 0.4, 0.55 + sun * 0.4, bark)
        val depth = Sight.local(pose, t.at + P3(0.0, 0.0, top)).z
        if (depth < Sight.NEAR) return
        val px = Sight.focal(lens, w) / depth
        if (kind == Thing.Tree.OAK || kind == Thing.Tree.PINE || kind == Thing.Tree.BIRCH) {
            stroke.color = tint(scale(bark, 0.8))
            stroke.strokeWidth = max(1f, (thick * px * 0.7).toFloat())
            val fork = t.at + P3(0.0, 0.0, t.height * kind.from * 0.86)
            val high = t.height * (kind.from + (1 - kind.from) * 0.45)
            for (i in 0 until 5) {
                val a = i * 2 * PI / 5 + t.at.x
                line(canvas, pose, fork, t.at + P3(cos(a) * t.width * 0.3, sin(a) * t.width * 0.3, high), w, h)
            }
        }
        // i segni neri della betulla
        if (kind == Thing.Tree.BIRCH && px > 40) {
            stroke.color = tint(0xFF3A3733.toInt())
            stroke.strokeWidth = max(1f, (px * 0.025).toFloat())
            for (i in 0 until 9) {
                val z = t.height * kind.from * (0.08 + i * 0.1)
                val x = thick * (if (i % 2 == 0) -0.9 else 0.1)
                line(canvas, pose, t.at + right * x + P3(0.0, 0.0, z), t.at + right * (x + thick * 0.8) + P3(0.0, 0.0, z + 0.01), w, h)
            }
        }
    }

    /** Un pezzo di muro di mattoni, con le righe della malta. */
    private fun wall(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val a = t.width / 2
        val d = 0.14
        val brick = if (Math.floorMod((t.at.y * 2).toInt(), 2) == 0) 0xFFA0644A.toInt() else 0xFF99604A.toInt()
        box(canvas, pose, b, a, d, 0.0, t.height, brick, w, h)
        val tag = Moves.tag(t)
        // consumato: in basso lo sporco, qua e là l'intonaco rimasto e qualche mattone più scuro
        fun wear() {
            for (k in listOf(1.0, -1.0)) {
                if (!faces(pose, b.p(0.0, d * k, 0.0), b.front * k)) continue
                val on = { x: Double, z: Double -> b.p(x, (d + 0.008) * k, z) }
                val dice = Math.floorMod((t.at.y * 10).roundToInt() * 7 + (t.at.x * 10).roundToInt(), 97)
                panel(canvas, pose, on, -a, a, 0.0, 0.18 + dice % 4 * 0.05, 0x3A2A1C10, w, h)
                panel(canvas, pose, on, -a + dice % 5 * 0.06, -a + dice % 5 * 0.06 + 0.24, 0.48 + dice % 7 * 0.24, 0.6 + dice % 7 * 0.24, 0x40200E08, w, h)
                if (dice % 3 == 0) stain(canvas, pose, on, 0.0, 1.2 + dice % 4 * 0.2, a * 0.8, 0.25, dice, 0x38D9CCBA, w, h)
                if (tag != null) spray(canvas, pose, on, -a * 0.95 * k, a * 0.95 * k, 1.05, 1.55, tag, dice, w, h)
            }
        }
        // le righe compaiono piano avvicinandosi, e le più fini spariscono piano sfocandosi
        val rows = ((Sight.focal(lens, w) / depth * 0.12 - 2.5) / 3).coerceIn(0.0, 1.0)
        if (rows == 0.0) return wear()
        stroke.strokeWidth = max(1f, (Sight.focal(lens, w) / depth * 0.012).toFloat())
        val joints = if (full) rows * (1 - softness / 0.4).coerceIn(0.0, 1.0) else 0.0
        for (k in listOf(1.0, -1.0)) {
            val n = b.front * k
            if (!faces(pose, b.p(0.0, d * k, 0.0), n)) continue
            val mortar = tint(lighten(0xFFC9B8A6.toInt(), n))
            var z = 0.12
            var row = 0
            while (z < t.height) {
                stroke.color = alpha(mortar, (255 * rows).toInt())
                line(canvas, pose, b.p(-a, (d + 0.005) * k, z), b.p(a, (d + 0.005) * k, z), w, h)
                if (joints > 0) {
                    stroke.color = alpha(mortar, (255 * joints).toInt())
                    var u = -a + (row % 2) * 0.13
                    while (u < a) {
                        line(canvas, pose, b.p(u, (d + 0.005) * k, z), b.p(u, (d + 0.005) * k, min(z + 0.12, t.height)), w, h)
                        u += 0.26
                    }
                }
                z += 0.12
                row++
            }
        }
        wear()
    }

    /** Una macchia irregolare su una faccia, attorno a [x], [z], larga [rx] per [rz]: la forma la decide [seed]. */
    private fun stain(canvas: Canvas, pose: Pose, on: (Double, Double) -> P3, x: Double, z: Double, rx: Double, rz: Double, seed: Int, color: Int, w: Double, h: Double) {
        face.reset()
        val points = List(14) { i ->
            val a = i * 2 * PI / 14
            val r = 0.76 + Math.floorMod(seed * 31 + i * 17 + i * i * 7, 9) * 0.03
            on(x + cos(a) * rx * r, z + sin(a) * rz * r)
        }
        if (!polygon(face, pose, points, w, h)) return
        paint.color = tint(color)
        canvas.drawPath(face, paint)
    }

    /** Una scritta a bomboletta su una faccia, da [x0] a [x1] (che chi legge ha a sinistra) e da [z0] a [z1], un po' storta, col bordo scuro. */
    private fun spray(canvas: Canvas, pose: Pose, on: (Double, Double) -> P3, x0: Double, x1: Double, z0: Double, z1: Double, word: String, seed: Int, w: Double, h: Double) {
        if (softness > 6) return
        // in alto a sinistra, in alto a destra, in basso a destra, in basso a sinistra di chi legge
        val corners = listOf(on(x1, z1), on(x0, z1), on(x0, z0), on(x1, z0)).map { Sight.project(pose, it, lens, w, h) ?: return }
        val wide = (abs(x1 - x0) * 100).toFloat()
        val tall = ((z1 - z0) * 100).toFloat()
        floatArrayOf(0f, 0f, wide, 0f, wide, tall, 0f, tall).copyInto(src)
        corners.forEachIndexed { i, p ->
            dst[i * 2] = p[0].toFloat()
            dst[i * 2 + 1] = p[1].toFloat()
        }
        // da troppo lontano non si legge
        if (abs(dst[2] - dst[0]) < 8f || !matrix.setPolyToPoly(src, 0, dst, 0, 4)) return
        val color = SPRAYS[Math.floorMod(seed, SPRAYS.size)]
        lettering.maskFilter = paint.maskFilter
        lettering.textScaleX = 1f
        lettering.textSize = tall * 0.7f
        lettering.textSkewX = -0.25f
        lettering.textScaleX = min(1.4f, wide * 0.86f / lettering.measureText(word))
        canvas.save()
        canvas.concat(matrix)
        canvas.rotate((Math.floorMod(seed, 7) - 3) * 1.5f, wide / 2, tall / 2)
        lettering.style = Paint.Style.STROKE
        lettering.strokeWidth = tall * 0.1f
        lettering.color = tint(0xE61C1A22.toInt())
        canvas.drawText(word, wide / 2, tall * 0.74f, lettering)
        lettering.style = Paint.Style.FILL
        lettering.color = tint(color)
        canvas.drawText(word, wide / 2, tall * 0.74f, lettering)
        canvas.restore()
        lettering.textSkewX = 0f
    }

    /** Un murale dipinto su una faccia, da [x0] a [x1] e da [z0] a [z1]: il tramonto, le onde, le forme o il fiore. */
    private fun mural(canvas: Canvas, pose: Pose, on: (Double, Double) -> P3, x0: Double, x1: Double, z0: Double, z1: Double, which: Int, w: Double, h: Double) {
        fun shape(color: Long, vararg points: Pair<Double, Double>) {
            face.reset()
            if (!polygon(face, pose, points.map { (u, v) -> on(x0 + (x1 - x0) * u, z0 + (z1 - z0) * v) }, w, h)) return
            paint.color = tint(color.toInt())
            canvas.drawPath(face, paint)
        }
        fun all(color: Long) = shape(color, 0.0 to 0.0, 1.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0)
        fun round(color: Long, u: Double, v: Double, ru: Double, rv: Double) =
            shape(color, *Array(12) { u + ru * cos(it * PI / 6) to v + rv * sin(it * PI / 6) })
        when (which) {
            0 -> {
                all(0xFFF08A4B)
                round(0xFFFFD76A, 0.6, 0.55, 0.2, 0.26)
                shape(0xFF7A4A8C, 0.0 to 0.0, 0.0 to 0.35, 0.25 to 0.55, 0.55 to 0.22, 0.8 to 0.42, 1.0 to 0.3, 1.0 to 0.0)
                shape(0xFF3D2B5A, 0.0 to 0.0, 0.0 to 0.14, 0.45 to 0.32, 1.0 to 0.1, 1.0 to 0.0)
            }
            1 -> {
                all(0xFF8FD0E8)
                for ((i, color) in listOf(0xFF3A93C4, 0xFF236A9E, 0xFF174A73).withIndex()) {
                    val top = 0.62 - i * 0.2
                    shape(color, 0.0 to 0.0, 0.0 to top, 0.17 to top + 0.14, 0.34 to top, 0.5 to top + 0.14, 0.67 to top, 0.84 to top + 0.14, 1.0 to top, 1.0 to 0.0)
                }
                round(0xFFFFF4D6, 0.78, 0.82, 0.08, 0.1)
            }
            2 -> {
                all(0xFFF2E9D8)
                shape(0xFFE0483E, 0.04 to 0.05, 0.3 to 0.92, 0.56 to 0.05)
                round(0xFF2D7DD2, 0.68, 0.62, 0.22, 0.3)
                shape(0xFFF4B731, 0.45 to 0.05, 0.96 to 0.05, 0.96 to 0.4, 0.45 to 0.4)
                shape(0xFF2E9E6B, 0.0 to 0.62, 0.62 to 0.0, 0.72 to 0.0, 0.0 to 0.74)
            }
            else -> {
                all(0xFF2E5E4E)
                shape(0xFF8FC46A, 0.47 to 0.0, 0.53 to 0.0, 0.53 to 0.55, 0.47 to 0.55)
                round(0xFF8FC46A, 0.36, 0.24, 0.13, 0.07)
                for (i in 0 until 6) round(0xFFE86FA0, 0.5 + 0.17 * cos(i * PI / 3), 0.62 + 0.21 * sin(i * PI / 3), 0.11, 0.14)
                round(0xFFFFD447, 0.5, 0.62, 0.09, 0.12)
            }
        }
    }

    /**
     * Un solido che di fianco ha il contorno [side] (avanti e in alto, convesso, in senso antiorario), largo due volte [half]:
     * le facce intorno e i due fianchi.
     */
    private fun hulk(canvas: Canvas, pose: Pose, b: Basis, side: List<Pair<Double, Double>>, half: Double, color: Int, w: Double, h: Double) {
        for (i in side.indices) {
            val (v0, z0) = side[i]
            val (v1, z1) = side[(i + 1) % side.size]
            val long = hypot(v1 - v0, z1 - z0)
            val normal = b.front * ((z1 - z0) / long) + UP * ((v0 - v1) / long)
            face(canvas, pose, listOf(b.p(-half, v0, z0), b.p(half, v0, z0), b.p(half, v1, z1), b.p(-half, v1, z1)), normal, color, w, h)
        }
        for (s in listOf(-1.0, 1.0)) face(canvas, pose, side.map { (v, z) -> b.p(half * s, v, z) }, b.side * s, color, w, h)
    }

    /** Un cerchio (o la metà di sopra) su un fianco, a [u] dal centro, [v] avanti e alto [z]. */
    private fun disc(canvas: Canvas, pose: Pose, b: Basis, u: Double, v: Double, z: Double, r: Double, color: Int, w: Double, h: Double, upper: Boolean = false) {
        val n = 14
        face.reset()
        val points = List(if (upper) n / 2 + 1 else n) { val a = it * 2 * PI / n; b.p(u, v + r * cos(a), z + r * sin(a)) }
        if (!polygon(face, pose, points, w, h)) return
        paint.color = tint(color)
        canvas.drawPath(face, paint)
    }

    /** Una ruota col suo passaruota: gomma, cerchio e razze, che girano con la strada fatta. */
    private fun wheel(canvas: Canvas, pose: Pose, b: Basis, u: Double, v: Double, r: Double, turned: Double, fine: Boolean, w: Double, h: Double) {
        disc(canvas, pose, b, u, v, r, r * 1.24, 0xFF121315.toInt(), w, h, upper = true)
        disc(canvas, pose, b, u * 1.004, v, r, r, 0xFF1C1F24.toInt(), w, h)
        disc(canvas, pose, b, u * 1.008, v, r, r * 0.62, 0xFFB9BEC4.toInt(), w, h)
        if (!fine) return
        stroke.color = tint(0xFF5B6067.toInt())
        stroke.strokeWidth = max(1f, (Sight.focal(lens, w) * r * 0.1 / max(Sight.local(pose, b.p(u, v, r)).z, 1.0)).toFloat())
        for (k in 0 until 5) {
            val a = turned / r + k * 2 * PI / 5
            line(canvas, pose, b.p(u * 1.012, v, r), b.p(u * 1.012, v - r * 0.56 * cos(a), r + r * 0.56 * sin(a)), w, h)
        }
        disc(canvas, pose, b, u * 1.016, v, r, r * 0.17, 0xFF4A4E55.toInt(), w, h)
    }

    /** I due fianchi di un mezzo: quelli che si vedono e quelli dall'altra parte. */
    private fun flanks(pose: Pose, b: Basis, half: Double) = listOf(-1.0, 1.0).partition { s -> faces(pose, b.p(half * s, 0.0, 0.5), b.side * s) }

    /** Un rettangolo sul muso ([v] positivo) o sulla coda di un mezzo, se si vede. */
    private fun end(canvas: Canvas, pose: Pose, b: Basis, v: Double, x0: Double, x1: Double, z0: Double, z1: Double, color: Int, w: Double, h: Double) {
        if (!faces(pose, b.p(0.0, v, z0), b.front * Math.signum(v))) return
        panel(canvas, pose, { x, z -> b.p(x, v, z) }, x0, x1, z0, z1, color, w, h)
    }

    /** Il bagliore dei fari accesi, col sole basso. */
    private fun headlights(canvas: Canvas, pose: Pose, b: Basis, v: Double, u: Double, z: Double, w: Double, h: Double) {
        if (!light.lamps) return
        // davanti i fari bianchi, dietro i fanali rossi
        for ((end, color, power) in listOf(Triple(v, 0xFFFFF0C8.toInt(), 0.9), Triple(-v, 0xFFFF3B30.toInt(), 0.35))) {
            if (!faces(pose, b.p(0.0, end, z), b.front * if (end > 0) 1.0 else -1.0)) continue
            for (s in listOf(-1.0, 1.0)) {
                val p = Sight.project(pose, b.p(u * s, end, z), lens, w, h) ?: continue
                // la riga la fanno solo i fari davanti, quando guardano nell'obiettivo
                val flare = if (end == v) Night.beam(b.front * Math.signum(v), b.p(u * s, end, z), pose.at) else 0.0
                bulb(canvas, p[0], p[1], Sight.focal(lens, w) * 0.11 / p[2], color, p[2], power, flare)
            }
        }
    }

    /**
     * Un'auto: berlina, due volumi o SUV. La carrozzeria arrotondata, l'abitacolo coi vetri inclinati, le ruote coi cerchi nei
     * passaruota, gli specchietti, le maniglie, i fari, i fanali e le targhe.
     */
    private fun car(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val shape = CarShape.of(t.tone)
        val body = if (t == target) 0xFFC9452F.toInt() else CAR_COLORS[t.tone % CAR_COLORS.size]
        // da lontano meno dettagli
        val fine = Sight.focal(lens, w) / max(depth, 1.0) > 14
        val turned = t.at.x * b.front.x + t.at.y * b.front.y
        val (near, far) = flanks(pose, b, 0.9)
        for (s in far) {
            for (v in listOf(-1.35, 1.38)) disc(canvas, pose, b, 0.84 * s, v, 0.33, 0.33, 0xFF16181B.toInt(), w, h)
            box(canvas, pose, Basis(b.p(0.97 * s, 0.86, 0.0), t.facing), 0.09, 0.07, 0.96, 1.08, body, w, h)
        }
        hulk(canvas, pose, b, CAR_SIDE, 0.9, body, w, h)
        // il muso: la griglia, i fari, la targa; la coda: i fanali e la targa
        end(canvas, pose, b, 2.155, -0.42, 0.42, 0.42, 0.6, 0xFF22252A.toInt(), w, h)
        for (s in listOf(-1.0, 1.0)) {
            end(canvas, pose, b, 2.16, 0.46 * s, 0.84 * s, 0.56, 0.67, 0xFFF4F0DC.toInt(), w, h)
            end(canvas, pose, b, -2.16, 0.46 * s, 0.85 * s, 0.68, 0.84, 0xFFB3262A.toInt(), w, h)
        }
        for (v in listOf(2.17, -2.17)) end(canvas, pose, b, v, -0.25, 0.25, if (v > 0) 0.43 else 0.62, if (v > 0) 0.54 else 0.74, 0xFFF2F2EC.toInt(), w, h)
        headlights(canvas, pose, b, 2.17, 0.65, 0.61, w, h)
        // l'abitacolo, più stretto in alto: del colore dell'auto, coi vetri inclinati e il montante in mezzo ai lati
        val glass = mix(0xFF2B3A4B.toInt(), light.sky[2], if (light.lamps) 0.3 else 0.12)
        val shine = mix(glass, light.sky[2], 0.35)
        fun ring(a: Double, front: Double, back: Double, z: Double) = listOf(b.p(-a, back, z), b.p(a, back, z), b.p(a, front, z), b.p(-a, front, z))
        val low = ring(0.86, shape.baseFront, shape.baseBack, 0.95)
        val high = ring(0.68, shape.roofFront, shape.roofBack, shape.top)
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val out = listOf(b.front * -1.0, b.side, b.front, b.side * -1.0)[i]
            val normal = (out + UP * 0.45).let { it * (1 / it.length()) }
            fun on(u: Double, v: Double) = (low[i] + (low[j] - low[i]) * u).let { it + (high[i] + (high[j] - high[i]) * u - it) * v }
            if (!face(canvas, pose, listOf(low[i], low[j], high[j], high[i]), normal, body, w, h)) continue
            val panes = if (i % 2 == 0) listOf(0.07 to 0.93) else listOf(0.07 to 0.47, 0.53 to 0.93)
            for ((u0, u1) in panes) {
                face(canvas, pose, listOf(on(u0, 0.1), on(u1, 0.1), on(u1, 0.88), on(u0, 0.88)), normal, glass, w, h)
                // il riflesso del cielo di traverso sul vetro
                if (fine) face(canvas, pose, listOf(on(u0 + (u1 - u0) * 0.2, 0.1), on(u0 + (u1 - u0) * 0.38, 0.1), on(u0 + (u1 - u0) * 0.62, 0.88), on(u0 + (u1 - u0) * 0.44, 0.88)), normal, shine, w, h)
            }
        }
        face(canvas, pose, high, UP, scale(body, 1.06), w, h)
        for (s in near) {
            val on = { v: Double, z: Double -> b.p(0.903 * s, v, z) }
            // il sottoporta scuro, il riflesso lungo la fiancata, le porte e le maniglie
            panel(canvas, pose, on, -0.95, 0.98, 0.29, 0.42, 0xFF26282C.toInt(), w, h)
            if (fine) {
                panel(canvas, pose, on, -2.02, 1.9, 0.8, 0.84, mix(body, 0xFFFFFFFF.toInt(), 0.35), w, h)
                stroke.color = tint(scale(body, 0.55))
                stroke.strokeWidth = 1.2f
                for (v in listOf(-0.95, -0.12, 0.92)) line(canvas, pose, on(v, 0.42), on(v, 0.94), w, h)
                for (v in listOf(-0.82, 0.02)) panel(canvas, pose, on, v, v + 0.18, 0.72, 0.76, 0xFFD5D8DC.toInt(), w, h)
                panel(canvas, pose, on, 1.93, 2.1, 0.6, 0.7, 0xFFE8A23A.toInt(), w, h)
            }
            for (v in listOf(-1.35, 1.38)) wheel(canvas, pose, b, 0.906 * s, v, 0.33, turned, fine, w, h)
            box(canvas, pose, Basis(b.p(0.97 * s, 0.86, 0.0), t.facing), 0.09, 0.07, 0.96, 1.08, body, w, h)
        }
    }

    /** Un autobus di città: i finestroni, le porte sul lato del marciapiede (aperte alla fermata), il numero della linea e le ruote. */
    private fun bus(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val half = t.width / 2
        val l = Moves.BUS_LENGTH / 2
        val body = if (t.tone % 2 == 0) 0xFFE07B28.toInt() else 0xFF2E6DA8.toInt()
        val glass = mix(0xFF26364A.toInt(), light.sky[2], if (light.lamps) 0.3 else 0.15)
        // con le luci accese dentro
        val window = if (light.lamps) mix(glass, 0xFFFFE3A0.toInt(), 0.45) else glass
        val fine = Sight.focal(lens, w) / max(alongside(pose, t), 1.0) > 9
        val turned = t.at.x * b.front.x + t.at.y * b.front.y
        val (near, far) = flanks(pose, b, half)
        for (s in far) for (v in listOf(-2.6, 2.9)) disc(canvas, pose, b, (half - 0.08) * s, v, 0.48, 0.48, 0xFF16181B.toInt(), w, h)
        hulk(canvas, pose, b, listOf(l to 0.45, l to 2.6, l - 0.25 to 3.0, -l + 0.15 to 3.0, -l to 2.8, -l to 0.45, -l + 0.15 to 0.35, l - 0.15 to 0.35), half, body, w, h)
        for (s in near) {
            val on = { v: Double, z: Double -> b.p((half + 0.004) * s, v, z) }
            panel(canvas, pose, on, -l + 0.05, l - 0.05, 2.55, 2.95, 0xFFEDEBE4.toInt(), w, h)
            unshaded(light.lamps) { panel(canvas, pose, on, -l + 0.2, l - 0.2, 1.25, 2.45, window, w, h) }
            var v = -l + 0.2
            while (v <= l - 0.1) {
                panel(canvas, pose, on, v - 0.05, v + 0.05, 1.25, 2.45, body, w, h)
                v += (2 * l - 0.4) / 6
            }
            panel(canvas, pose, on, -l + 0.1, l - 0.1, 0.45, 0.62, 0xFF2A2C30.toInt(), w, h)
            if (fine) panel(canvas, pose, on, -l + 0.1, l - 0.1, 1.08, 1.16, 0xFFEDEBE4.toInt(), w, h)
            // le porte, a destra: davanti e a metà
            if (s > 0) for (door in listOf(3.0, -0.5)) {
                panel(canvas, pose, on, door, door + 1.15, 0.42, 2.45, if (t.doors) 0xFF14161A.toInt() else scale(body, 0.7), w, h)
                if (t.doors) for (e in listOf(door - 0.14, door + 1.15)) panel(canvas, pose, on, e, e + 0.14, 0.42, 2.45, window, w, h)
                else for (e in listOf(door + 0.08, door + 0.62)) panel(canvas, pose, on, e, e + 0.45, 0.62, 2.35, window, w, h)
            }
            for (at in listOf(-2.6, 2.9)) wheel(canvas, pose, b, (half + 0.01) * s, at, 0.48, turned, fine, w, h)
        }
        // davanti il parabrezza, il numero della linea e i fari; dietro il lunotto e i fanali
        val front = l + 0.006
        unshaded(light.lamps) { end(canvas, pose, b, front, -half + 0.1, half - 0.1, 1.1, 2.4, window, w, h) }
        end(canvas, pose, b, front + 0.004, -0.03, 0.03, 1.1, 2.4, 0xFF1E2126.toInt(), w, h)
        end(canvas, pose, b, front, -0.8, 0.8, 2.52, 2.86, 0xFF16181B.toInt(), w, h)
        // la linea 1 o 2, a luci arancio
        for (x in if (t.tone % 2 == 0) listOf(0.0) else listOf(-0.12, 0.12)) end(canvas, pose, b, front + 0.004, x - 0.04, x + 0.04, 2.57, 2.81, 0xFFFFB43C.toInt(), w, h)
        unshaded(light.lamps) { end(canvas, pose, b, -front, -half + 0.3, half - 0.3, 1.5, 2.45, window, w, h) }
        for (s in listOf(-1.0, 1.0)) {
            end(canvas, pose, b, front, 0.68 * s, 1.05 * s, 0.66, 0.84, 0xFFF4F0DC.toInt(), w, h)
            end(canvas, pose, b, -front, 0.85 * s, 1.1 * s, 0.7, 1.25, 0xFFB3262A.toInt(), w, h)
        }
        headlights(canvas, pose, b, front, 0.86, 0.75, w, h)
    }

    /** La fermata: la pensilina col vetro dietro, la panchina e la palina gialla. */
    private fun shelter(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val metal = 0xFF4B525C.toInt()
        face.reset()
        if (polygon(face, pose, listOf(b.p(-1.55, -0.3, 0.25), b.p(1.55, -0.3, 0.25), b.p(1.55, -0.3, 2.3), b.p(-1.55, -0.3, 2.3)), w, h)) {
            paint.color = alpha(tint(0xFFB7D6E6.toInt()), 0x70)
            canvas.drawPath(face, paint)
        }
        for (u in listOf(-1.55, 0.0, 1.55)) box(canvas, pose, Basis(b.p(u, -0.3, 0.0), t.facing), 0.04, 0.04, 0.0, 2.4, metal, w, h)
        for (u in listOf(-0.8, 0.8)) box(canvas, pose, Basis(b.p(u, -0.08, 0.0), t.facing), 0.04, 0.12, 0.0, 0.45, metal, w, h)
        box(canvas, pose, Basis(b.p(0.0, -0.08, 0.0), t.facing), 1.05, 0.18, 0.45, 0.52, 0xFF9A6B42.toInt(), w, h)
        box(canvas, pose, b, 1.7, 0.55, 2.4, 2.5, metal, w, h)
        // la luce sotto la tettoia
        if (light.lamps) Sight.project(pose, b.p(0.0, 0.0, 2.34), lens, w, h)?.let { bulb(canvas, it[0], it[1], Sight.focal(lens, w) * 0.1 / it[2], 0xFFE8F4FF.toInt(), it[2], 0.5) }
        box(canvas, pose, Basis(b.p(1.95, 0.25, 0.0), t.facing), 0.04, 0.04, 0.0, 2.3, metal, w, h)
        box(canvas, pose, Basis(b.p(1.95, 0.25, 0.0), t.facing), 0.04, 0.26, 2.3, 2.85, 0xFFF2C230.toInt(), w, h)
    }

    /**
     * I punti per terra di un contorno, x e y uno dopo l'altro, visti dalla camera e aggiunti al [target]: come [polygon], ma
     * senza creare niente, perché una strada curva ne ha centinaia. Quelli che cadono quasi insieme, lontano, si saltano.
     */
    private inner class Tracer(pose: Pose, w: Double, h: Double) {
        private val at = pose.at
        private val right = pose.right
        private val up = pose.up
        private val ahead = pose.forward
        private val f = Sight.focal(lens, w)
        private val cx = w / 2
        private val cy = h / 2
        private val near = Sight.NEAR * 2
        private var count = 0
        private var lastX = 0f
        private var lastY = 0f
        private var px = 0.0
        private var py = 0.0
        private var pz = 0.0

        private fun put(target: Path, x: Double, y: Double, z: Double) {
            val sx = (cx + f * x / z).toFloat()
            val sy = (cy - f * y / z).toFloat()
            if (count == 0) target.moveTo(sx, sy) else {
                if (abs(sx - lastX) + abs(sy - lastY) < 0.8f) return
                target.lineTo(sx, sy)
            }
            lastX = sx
            lastY = sy
            count++
        }

        private fun point(target: Path, x: Double, y: Double, first: Boolean) {
            val dx = x - at.x
            val dy = y - at.y
            val lx = dx * right.x + dy * right.y - at.z * right.z
            val ly = dx * up.x + dy * up.y - at.z * up.z
            val lz = dx * ahead.x + dy * ahead.y - at.z * ahead.z
            if (!first && (lz >= near) != (pz >= near)) {
                val t = (near - pz) / (lz - pz)
                put(target, px + (lx - px) * t, py + (ly - py) * t, near)
            }
            if (lz >= near) put(target, lx, ly, lz)
            px = lx
            py = ly
            pz = lz
        }

        fun ring(target: Path, xy: DoubleArray) {
            count = 0
            for (i in 0 until xy.size / 2) point(target, xy[i * 2], xy[i * 2 + 1], i == 0)
            point(target, xy[0], xy[1], false)
            if (count > 0) target.close()
        }

        /** Una fascia: chiusa sono due giri, quello di fuori e quello di dentro; se no un contorno solo. */
        fun band(target: Path, b: Road.Band, closed: Boolean) {
            if (closed) {
                ring(target, b.left)
                ring(target, b.right)
                return
            }
            count = 0
            for (i in 0 until b.left.size / 2) point(target, b.left[i * 2], b.left[i * 2 + 1], i == 0)
            for (i in b.right.size / 2 - 1 downTo 0) point(target, b.right[i * 2], b.right[i * 2 + 1], false)
            point(target, b.left[0], b.left[1], false)
            if (count > 0) target.close()
        }
    }
    private val bands = Path().apply { fillType = Path.FillType.EVEN_ODD }

    /**
     * Le strade per terra, a strati perché agli incroci si uniscano: i marciapiedi col cordolo, l'asfalto (o la ghiaia dei
     * sentieri), le toppe, le righe consumate e le strisce, le crepe e i tombini, e sopra tutto la grana dell'asfalto.
     */
    private fun streets(canvas: Canvas, pose: Pose, roads: List<Road>, w: Double, h: Double) {
        val tracer = Tracer(pose, w, h)
        fun band(road: Road, from: Double, to: Double, rough: Double, color: Int) {
            bands.reset()
            tracer.band(bands, road.band(from, to, rough), road.track.closed)
            paint.color = color
            canvas.drawPath(bands, paint)
        }
        fun both(road: Road, a: Double, rough: Double, color: Int) {
            haze = hazeOf(road, pose)
            band(road, -a, a, rough, tint(color))
        }
        /** La grana sopra una strada: da vicino si vedono i sassolini. */
        fun grit(road: Road, a: Double, rough: Double, texture: BitmapShader) {
            bands.reset()
            tracer.band(bands, road.band(-a, a, rough), road.track.closed)
            paint.shader = texture
            paint.color = 0xFF000000.toInt()
            paint.isFilterBitmap = true
            canvas.drawPath(bands, paint)
            paint.shader = null
        }
        val (paths, streets) = roads.partition { it.kind == Road.Kind.PATH }
        for (r in paths) both(r, r.width / 2 + 0.16, 0.22, 0xFF8C9460.toInt())
        for (r in paths) both(r, r.width / 2, 0.16, 0xFFBDAB87.toInt())
        // in mezzo, dove si cammina, la ghiaia è più battuta e chiara
        if (full) for (r in paths) band(r, -0.55, 0.5, 0.3, 0x2CFFF6DE)
        if (full) for (r in paths) flaws(canvas, pose, r, tracer, w, h)
        if (full && paths.isNotEmpty() && lay(gravels, pose, 2.6, 0.3, w, h)) for (r in paths) grit(r, r.width / 2, 0.16, gravels)

        val town = streets.filter { it.kind == Road.Kind.STREET }
        for (r in streets - town.toSet()) both(r, r.width / 2 + 0.42, 0.24, 0xFF8A8A5E.toInt())
        for (r in town) both(r, r.width / 2 + 2.0, 0.0, 0xFF8E8A82.toInt())
        for (r in town) both(r, r.width / 2 + 1.88, 0.0, 0xFFB3AEA3.toInt())
        if (full) for (r in town) slabs(canvas, pose, r, w, h)
        for (r in town) both(r, r.width / 2 + 0.17, 0.0, 0xFFCBC7BC.toInt())
        for (r in streets) both(r, r.width / 2, if (r.kind == Road.Kind.COUNTRY) 0.11 else 0.0, 0xFF62646A.toInt())
        if (full) for (r in streets) {
            // dove passano le ruote l'asfalto è più scuro e liscio
            val lane = r.width / 4
            for (x in listOf(-lane - 0.75, -lane + 0.75, lane - 0.75, lane + 0.75)) band(r, x - 0.24, x + 0.24, 0.05, 0x1A101216)
            flaws(canvas, pose, r, tracer, w, h)
        }
        for (r in streets) marks(canvas, pose, r, tracer, w, h)
        if (full && streets.isNotEmpty() && lay(asphalts, pose, 5.0, 0.4, w, h)) for (r in streets) grit(r, r.width / 2, if (r.kind == Road.Kind.COUNTRY) 0.11 else 0.0, asphalts)
    }

    private val middles = HashMap<Road, DoubleArray>()

    /** Quanto si perde una strada nella foschia: conta il suo punto più vicino. */
    private fun hazeOf(road: Road, pose: Pose): Double {
        val xy = middles.getOrPut(road) { road.band(0.0, 0.0).left }
        var least = Double.MAX_VALUE
        for (i in 0 until xy.size / 2 step 6) least = min(least, hypot(xy[i * 2] - pose.at.x, xy[i * 2 + 1] - pose.at.y))
        return min(0.6, Sight.haze(least * light.mist))
    }

    /** Le toppe, le crepe, le macchie, i tombini: quelli vicini, che svaniscono piano con la distanza. */
    private fun flaws(canvas: Canvas, pose: Pose, road: Road, tracer: Tracer, w: Double, h: Double) {
        val f = Sight.focal(lens, w)
        for (flaw in road.flaws) {
            val away = (flaw.at - pose.at).length()
            if (away > 60) continue
            val z = Sight.local(pose, flaw.at).z
            if (z < -4) continue
            val shown = ((60 - away) / 25).coerceIn(0.0, 1.0)
            haze = Sight.haze(away * light.mist)
            fun see(c: Int, a: Int) = alpha(tint(c), (a * shown).toInt())
            if (flaw.kind == Road.Flaw.Type.CRACK) {
                stroke.strokeWidth = (0.022 * f / max(z, 1.0)).toFloat().coerceIn(0.7f, 7f)
                stroke.color = see(0xFF26282B.toInt(), if (0.022 * f / max(z, 1.0) < 0.7) 110 else 200)
                for (i in 1 until flaw.points.size) line(canvas, pose, flaw.points[i - 1], flaw.points[i], w, h)
                continue
            }
            face.rewind()
            if (!polygon(face, pose, flaw.points, w, h)) continue
            paint.color = when (flaw.kind) {
                Road.Flaw.Type.PATCH -> if (flaw.tone < 0.7) see(0xFF393C41.toInt(), 215) else see(0xFF686A6C.toInt(), 170)
                Road.Flaw.Type.STAIN -> if (road.kind == Road.Kind.PATH) see(if (flaw.tone < 0.6) 0xFF7D6A48.toInt() else 0xFFE2D4B2.toInt(), 62) else see(0xFF17191C.toInt(), 30 + (flaw.tone * 45).toInt())
                else -> see(0xFF34363A.toInt(), 255)
            }
            canvas.drawPath(face, paint)
            if (flaw.kind == Road.Flaw.Type.STAIN) continue
            // il bordo: il catrame attorno alla toppa, la ghiera di ferro del tombino
            stroke.strokeWidth = (0.04 * f / max(z, 1.0)).toFloat().coerceIn(0.6f, 8f)
            stroke.color = if (flaw.kind == Road.Flaw.Type.PATCH) see(0xFF222427.toInt(), 170) else see(0xFF7F7C76.toInt(), 230)
            canvas.drawPath(face, stroke)
            if (flaw.kind == Road.Flaw.Type.DRAIN && away < 25) for (i in 1..4) {
                val (a, b, c, d) = flaw.points
                line(canvas, pose, a + (d - a) * (i / 5.0), b + (c - b) * (i / 5.0), w, h)
            }
        }
    }

    /** Le fughe fra le lastre dei marciapiedi, solo da vicino. */
    private fun slabs(canvas: Canvas, pose: Pose, road: Road, w: Double, h: Double) {
        val here = road.track.near(pose.at)
        val foot = road.track.at(here).first
        val room = 32 * 32 - (foot - pose.at).let { it.dot(it) }
        if (room <= 0) return
        val a = road.width / 2
        haze = 0.0
        stroke.strokeWidth = 1f
        stroke.color = 0x40524E46
        val reach = sqrt(room)
        var d = Math.ceil((here - reach) / 1.5) * 1.5
        while (d < here + reach) {
            if (road.track.closed || d in 0.0..road.track.length) for (side in listOf(-1.0, 1.0))
                line(canvas, pose, road.track.at(d, side = side * (a + 0.17)).first, road.track.at(d, side = side * (a + 1.88)).first, w, h)
            d += 1.5
        }
    }

    /** Le righe dipinte: il tratteggio in mezzo, in campagna quelle ai bordi, e le strisce pedonali. */
    private fun marks(canvas: Canvas, pose: Pose, road: Road, tracer: Tracer, w: Double, h: Double) {
        val track = road.track
        haze = hazeOf(road, pose)
        paint.color = tint(0xFFDDD8C8.toInt())
        if (road.kind == Road.Kind.COUNTRY) for (x in listOf(-road.width / 2 + 0.28, road.width / 2 - 0.28)) {
            bands.reset()
            tracer.band(bands, road.band(x - 0.06, x + 0.06, 0.02), track.closed)
            canvas.drawPath(bands, paint)
        }
        fun quad(target: Path, from: Double, to: Double, a: Double, b: Double) {
            val mid = (from + to) / 2
            polygon(target, pose, listOf(track.at(from, side = a).first, track.at(mid, side = a).first, track.at(to, side = a).first,
                track.at(to, side = b).first, track.at(mid, side = b).first, track.at(from, side = b).first), w, h)
        }
        face.rewind()
        for (dash in road.lines) {
            val p = track.at(dash.start).first
            if (abs(p.x - pose.at.x) + abs(p.y - pose.at.y) < 130) quad(face, dash.start, dash.endInclusive, -0.07, 0.07)
        }
        // le strisce: lunghe come vanno le auto, una accanto all'altra da un marciapiede all'altro
        for (d in road.crossings) for (i in -3..3) quad(face, d - 1.9, d + 1.9, i * 0.9 - 0.24, i * 0.9 + 0.24)
        canvas.drawPath(face, paint)
        // le fermate dell'autobus: il riquadro giallo sull'asfalto
        face.rewind()
        for ((d, side) in road.bays) {
            for (x in listOf(0.35, 3.0)) quad(face, d - 6, d + 6, side * x - 0.06, side * x + 0.06)
            for (end in listOf(-6.0, 5.88)) quad(face, d + end, d + end + 0.12, side * 0.35, side * 3.0)
        }
        paint.color = tint(0xFFE8BE3C.toInt())
        canvas.drawPath(face, paint)
    }

    /** Una colonna di pietra, con la base e il capitello. */
    private fun column(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val stone = 0xFFB3AEA4.toInt()
        val r = t.width / 2
        box(canvas, pose, b, r * 1.3, r * 1.3, 0.0, 0.25, scale(stone, 0.92), w, h)
        box(canvas, pose, b, r, r, 0.25, t.height - 0.3, stone, w, h)
        box(canvas, pose, b, r * 1.3, r * 1.3, t.height - 0.3, t.height, scale(stone, 1.04), w, h)
        // in cima la sua lanterna
        lantern(canvas, pose, b, t.height + 0.06, w, h)
    }

    private fun thing(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        when (t.kind) {
            Thing.Kind.HOUSE -> return house(canvas, pose, t, depth, w, h)
            Thing.Kind.MONUMENT -> {
                // con le luci accese il monumento è illuminato dai fari, color miele
                if (light.lamps) shade = dim(mix(light.filter, 0xFFFFD596.toInt(), light.city * 0.85), 0.0)
                paint.colorFilter = shade
                monument(canvas, pose, t, depth, w, h)
                shade = if (light == Daylight.DAY) null else dim(light.filter, 0.0)
                paint.colorFilter = shade
                return
            }
            Thing.Kind.TREE -> return tree(canvas, pose, t, w, h)
            Thing.Kind.WALL -> return wall(canvas, pose, t, depth, w, h)
            Thing.Kind.COLUMN -> return column(canvas, pose, t, w, h)
            Thing.Kind.CAR -> return car(canvas, pose, t, depth, w, h)
            Thing.Kind.BUS -> return bus(canvas, pose, t, depth, w, h)
            Thing.Kind.STOP -> return shelter(canvas, pose, t, w, h)
            Thing.Kind.ROAD -> return
            Thing.Kind.PET -> return pet(canvas, pose, t, w, h)
            else -> {}
        }
        // le nuvole scorrono piano
        val at = if (t.kind == Thing.Kind.CLOUD) t.at + P3(70 * sin(air / 22 + t.at.y), 0.0) else t.at
        val base = Sight.project(pose, at, lens, w, h) ?: return
        val top = Sight.project(pose, at + P3(0.0, 0.0, t.height), lens, w, h) ?: return
        val k = (Sight.focal(lens, w) / depth).toFloat()
        val bx = base[0].toFloat()
        val by = base[1].toFloat()
        val tx = top[0].toFloat()
        val ty = top[1].toFloat()
        val tall = by - ty
        val half = (t.width / 2).toFloat() * k
        if (half < 0.3f && t.kind != Thing.Kind.MOUNTAIN && t.kind != Thing.Kind.CLOUD) return
        val reach = (w + h).toFloat()
        if (max(bx, tx) + half < -reach || min(bx, tx) - half > w + reach) return
        paint.style = Paint.Style.FILL
        paint.shader = null
        when (t.kind) {
            Thing.Kind.MOUNTAIN -> {
                val right = pose.right
                fun at(side: Double, up: Double) = Sight.project(pose, t.at + right * (side * t.width) + P3(0.0, 0.0, up * t.height), lens, w, h)
                val points = listOf(at(-0.5, 0.0), at(-0.22, 0.55), at(-0.1, 0.62), at(0.05, 1.0), at(0.18, 0.8), at(0.3, 0.68), at(0.5, 0.0))
                if (points.any { it == null }) return
                path.reset()
                points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p!![0].toFloat(), p[1].toFloat()) else path.lineTo(p!![0].toFloat(), p[1].toFloat()) }
                path.close()
                paint.color = tint(if ((t.at.x * 7 + t.at.y).toInt() % 2 == 0) 0xFF6F89A6.toInt() else 0xFF7C93AD.toInt())
                canvas.drawPath(path, paint)
                // la neve in cima
                val snow = listOf(at(-0.1, 0.8), at(0.05, 1.0), at(0.14, 0.84), at(0.03, 0.88))
                if (snow.all { it != null }) {
                    path.reset()
                    snow.forEachIndexed { i, p -> if (i == 0) path.moveTo(p!![0].toFloat(), p[1].toFloat()) else path.lineTo(p!![0].toFloat(), p[1].toFloat()) }
                    path.close()
                    paint.color = tint(0xFFEFF4F8.toInt())
                    canvas.drawPath(path, paint)
                }
            }
            Thing.Kind.CLOUD -> {
                val image = Trees.cloud(t.tone) { Sprites.ready?.invoke() } ?: return
                crownBox.set(bx - half, ty, bx + half, by)
                sprite.colorFilter = cloudFilter()
                sprite.alpha = 240
                canvas.drawBitmap(image, null, crownBox, sprite)
                sprite.alpha = 255
            }
            Thing.Kind.TREE, Thing.Kind.MONUMENT, Thing.Kind.HOUSE, Thing.Kind.WALL, Thing.Kind.COLUMN, Thing.Kind.CAR, Thing.Kind.BUS, Thing.Kind.STOP, Thing.Kind.ROAD, Thing.Kind.PET -> {}
            Thing.Kind.POLE -> {
                paint.color = tint(0xFF3B414C.toInt())
                canvas.drawRect(bx - max(1f, half), ty, bx + max(1f, half), by, paint)
                canvas.drawRect(tx - half * 3, ty, tx + half * 3, ty + max(2f, half * 1.6f), paint)
                paint.color = alpha(0xFFFFF3C8.toInt(), 0xCC)
                canvas.drawRect(tx - half * 2.4f, ty + max(2f, half * 1.6f), tx + half * 2.4f, ty + max(3f, half * 2.2f), paint)
                if (light.lamps) {
                    val y = ty + max(2f, half * 1.9f)
                    bulb(canvas, tx.toDouble(), y.toDouble(), max(dp(2.5f), half * 2.2f).toDouble(), 0xFFFFD58A.toInt(), depth, 1.0, Night.nearLamp(depth))
                }
            }
            Thing.Kind.BUSH -> {
                // dall'alto si vede quanto è largo, non quanto è alto
                val steep = ((pose.at.z - t.at.z) / (t.at - pose.at).length()).coerceIn(0.0, 1.0).toFloat()
                val size = hypot(tall, half * 1.5f * steep)
                canvas.save()
                canvas.translate(bx, by - size * 0.5f)
                canvas.skew(-wind(t.at) * 0.04f, 0f)
                leaves(canvas, Trees.bush(BUSH_KINDS[Math.floorMod(t.tone, BUSH_KINDS.size)]) { Sprites.ready?.invoke() }, half * 1.05, size * 0.54, light.sun.dot(pose.forward))
                canvas.restore()
            }
            Thing.Kind.PLANT -> {
                stroke.strokeCap = Paint.Cap.ROUND
                val sway = wind(t.at) * tall * 0.06f
                for (i in -3..3) {
                    stroke.color = tint(if (i % 2 == 0) 0xFF3F7A3A.toInt() else 0xFF5B8F44.toInt())
                    stroke.strokeWidth = max(1f, half * 0.14f)
                    canvas.drawLine(bx + i * half * 0.18f, by, tx + i * half * 0.75f + sway, ty + abs(i) * tall * 0.1f, stroke)
                }
                stroke.strokeCap = Paint.Cap.BUTT
            }
            Thing.Kind.SUBJECT, Thing.Kind.PERSON -> person(canvas, pose, t, w, h)
        }
    }

    /**
     * Un cane o un gatto: il corpo, la testa, le zampe e la coda come tratti tondi fra punti veri, così si vede bene da ogni
     * lato. Chi va a spasso muove le zampe; chi sta fermo è seduto e ogni tanto muove la coda.
     */
    private fun pet(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val cat = t.height < 0.4
        // la misura: un cane alto 55 cm
        val k = t.height / if (cat) 0.5 else 0.55
        val coats = if (cat) intArrayOf(0xFF8A8F96.toInt(), 0xFFD08A45.toInt(), 0xFF2E2B2A.toInt())
            else intArrayOf(0xFF8B5A33.toInt(), 0xFFD8B47A.toInt(), 0xFF2B2724.toInt(), 0xFFE9E4DA.toInt(), 0xFF6B6660.toInt())
        val coat = coats[t.tone % coats.size]
        stroke.strokeCap = Paint.Cap.ROUND
        fun bone(u0: Double, v0: Double, z0: Double, u1: Double, v1: Double, z1: Double, thick: Double, color: Int) {
            val from = b.p(u0 * k, v0 * k, z0 * k)
            val to = b.p(u1 * k, v1 * k, z1 * k)
            val depth = Sight.local(pose, (from + to) * 0.5).z
            if (depth < Sight.NEAR * 2) return
            stroke.strokeWidth = max(1f, (thick * k * Sight.focal(lens, w) / depth).toFloat())
            stroke.color = alpha(tint(color), ghost)
            line(canvas, pose, from, to, w, h)
        }
        val walks = t.walking
        val swing = if (walks) 0.09 * sin(air * 9 + t.tone) else 0.0
        val wag = 0.07 * sin(air * if (cat) 2.0 else 6.0 + t.tone)
        // il petto e il bacino: seduto il dietro è per terra
        val chest = 0.42
        val hip = if (walks) 0.42 else 0.16
        val back = if (walks) -0.26 else -0.18
        val legs = scale(coat, 0.8)
        fun front() { for (u in listOf(-0.08, 0.08)) bone(u, 0.2, chest - 0.08, u, 0.22 + if (u < 0) swing else -swing, 0.02, 0.065, legs) }
        fun rear() {
            for (u in listOf(-0.1, 0.1)) if (walks) bone(u, back, hip - 0.04, u, back + if (u < 0) -swing else swing, 0.02, 0.07, legs)
            else {
                bone(u, back, hip, u, back + 0.2, 0.09, 0.14, coat)
                bone(u, back + 0.18, 0.05, u, back + 0.3, 0.03, 0.065, legs)
            }
        }
        // prima le zampe e la coda dalla parte lontana, poi il corpo e la testa
        rear()
        front()
        val tail = if (walks) doubleArrayOf(back - 0.16, hip + 0.22) else doubleArrayOf(back - 0.26, if (cat) 0.14 else 0.07)
        bone(0.0, back - 0.04, hip + 0.04, wag, tail[0], tail[1], if (cat) 0.06 else 0.07, coat)
        bone(0.0, back, hip + 0.03, 0.0, 0.14, chest, if (cat) 0.24 else 0.25, coat)
        bone(0.0, 0.16, chest + 0.04, 0.0, 0.29, 0.6, 0.13, coat)
        bone(0.0, 0.3, 0.63, 0.0, 0.34, 0.63, if (cat) 0.24 else 0.19, coat)
        if (cat) for (u in listOf(-0.07, 0.07)) bone(u, 0.31, 0.72, u * 1.25, 0.31, 0.81, 0.055, coat)
        else {
            bone(0.0, 0.38, 0.61, 0.0, 0.48, 0.59, 0.1, coat)
            bone(0.0, 0.5, 0.6, 0.0, 0.5, 0.6, 0.05, 0xFF1A1614.toInt())
            for (u in listOf(-0.09, 0.09)) bone(u, 0.3, 0.7, u * 1.3, 0.3, 0.56, 0.07, scale(coat, 0.65))
        }
        stroke.strokeCap = Paint.Cap.BUTT
    }

    /** L'immagine di una persona da mostrare: quale, e se basta aprirla a metà grandezza ([half]) perché si vede piccola. */
    private class Look(val sprite: People.Sprite, val half: Boolean)

    /** Quanto è grande la persona sullo schermo (pixel per metro della persona di Blender), o null se non si vede. */
    private fun sizeOf(pose: Pose, t: Thing, mm: Double, w: Double): Double? {
        val k = People.scale(t)
        val depth = Sight.local(pose, t.at + P3(0.0, 0.0, k)).z
        if (depth < Sight.NEAR) return null
        return (Sight.focal(mm, w) / depth * k).takeIf { it * 1.75 >= 3 }
    }

    /** L'immagine giusta di [t] per la camera [from]: la posa dal passo ([gait]) e la vista più vicina, una sola. */
    private fun look(from: Pose, t: Thing, gait: People.Gait?, size: Double): Look? {
        if (t.tone > 0) return Sprites.passers(context).getOrNull(t.tone - 1)?.let { People.passer(it, from.at, t, gaits[t] ?: still) }?.let { Look(it, false) }
        if (t.kind == Thing.Kind.SUBJECT && frontal) Sprites.portrait(context, model)?.let { return Look(it, size * 2 < it.pxPerM) }
        val group = Sprites.people(context, model)[t.kind == Thing.Kind.SUBJECT] ?: return null
        val (az, el) = People.seen(from.at, t)
        val sprite = People.nearest(group, (gait ?: still).pose(t), el, az) ?: return null
        return Look(sprite, size * 2 < sprite.pxPerM)
    }

    private val still = People.Gait(0.0, false, 1.45)

    /** Apre le immagini delle persone che serviranno a [s], fra poco: arrivano prima che servano, e il passo non salta. */
    private fun prepare(s: Double, passing: Boolean) {
        val pose = move.pose(s)
        val wide = picture().width().toDouble()
        val gaits = walkers.at(s)
        for (t in listOf(move.subject(s)) + move.crowd(s) + move.extras) {
            if (t.kind != Thing.Kind.SUBJECT && t.kind != Thing.Kind.PERSON) continue
            val size = sizeOf(pose, t, mmAt(s), wide) ?: continue
            look(pose, t, gaits[t], size)?.let { Sprites.load(context, it.sprite.file, it.half) }
        }
        // i passanti in campo, con la posa che avranno
        val ahead = if (move.photos > 0) Moves.instants(move, time(s)) else listOf(clock + LOOK_AHEAD / 1000.0)
        if (full && passing) for ((t, gait) in ahead.flatMap { Moves.passers(move, it) }) {
            if (sizeOf(pose, t, mmAt(s), wide) == null || !inView(pose, t, wide)) continue
            People.passer(Sprites.passers(context).getOrNull(t.tone - 1) ?: continue, pose.at, t, gait)?.let { Sprites.load(context, it.file) }
        }
    }

    /**
     * Una persona: l'immagine della persona vera (vedi [People]) vista da dove sta la camera, ferma o al passo giusto
     * della camminata o della corsa ([People.Gait]): quella più vicina, una sola. Le immagini sono fatte senza
     * prospettiva: la si stende perché i piedi, la testa e un fianco cadano dove li vede la camera, così da vicino e
     * dall'alto la persona ha l'altezza giusta e passando da un'immagine all'altra non cambia misura. È scalata perché gli
     * occhi stiano a [People.EYE] (per chi è alto 1,75 m); di fronte da vicinissimo sopra ci vanno il viso e l'occhio. Le
     * immagini si aprono a parte ([Sprites]) e un po' prima ([prepare]): finché quella giusta non è pronta resta
     * quella accanto (il passo di un attimo prima, o il lato vicino). Fuori fuoco la si disegna piccola e poi la si ingrandisce, e si sfoca; lontano prende il colore dell'aria
     * come il resto.
     */
    private fun person(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val k = People.scale(t)
        val ahead = P3(sin(t.facing), cos(t.facing))
        val right = P3(cos(t.facing), -sin(t.facing))
        val size = sizeOf(pose, t, lens, w) ?: return
        val want = look(seenFrom ?: pose, t, gaits[t], size) ?: return
        var shown = want.sprite
        var bitmap = Sprites.cached(shown.file, want.half)
        // la figura dalla foto non ha immagini accanto che le somiglino: la si apre subito
        if (bitmap == null && shown.group == model.portrait) bitmap = Sprites.now(context, shown.file, want.half) ?: return
        if (bitmap == null) {
            Sprites.load(context, shown.file, want.half)
            val group = (if (t.tone > 0) Sprites.passers(context)[t.tone - 1] else Sprites.people(context, model)[t.kind == Thing.Kind.SUBJECT]) ?: return
            val close = People.similar(shown.pose).filter { it in group.sprites }.mapNotNull { People.nearest(group, it, shown.el.toDouble(), shown.az.toDouble()) }
            val other = (close + People.around(group, shown, 6)).firstNotNullOfOrNull { n -> Sprites.cached(n.file, want.half)?.let { n to it } }
            if (other != null) {
                shown = other.first
                bitmap = other.second
            } else bitmap = Sprites.now(context, shown.file, want.half) ?: return
        }
        // la parte del corpo che la camera ha davanti (il punto dell'asse della persona più vicino al centro
        // dell'immagine) e quanto è larga la zona su cui stenderla: stretta da vicino, dove la prospettiva cambia in fretta
        var center = 0.9
        var best = Double.MAX_VALUE
        fun nearer(z: Double) {
            val p = Sight.project(pose, t.at + P3(0.0, 0.0, z * k), lens, w, h) ?: return
            val d = hypot(p[0] - w / 2, p[1] - h / 2)
            if (d < best) {
                best = d
                center = z
            }
        }
        for (i in 0..17) nearer(i * 0.1)
        // poi più fine, se no la figura si sposta a scatti
        val around = center
        for (i in -9..9) nearer((around + i * 0.01).coerceIn(0.0, 1.7))
        val close = Sight.local(pose, t.at + P3(0.0, 0.0, center * k)).z
        val span = (0.35 * close / k).coerceIn(0.12, 0.85)
        fit = center.coerceIn(span, 1.7 - span) to span
        val m = spriteMatrix(pose, t, shown, k, right, ahead, bitmap, w, h) ?: return
        // col sole basso davanti all'obiettivo la persona è un po' in controluce
        val dark = if (light == Daylight.DAY || light == Daylight.NIGHT) 1.0 else 1 - 0.3 * light.sun.dot(pose.forward).coerceIn(0.0, 1.0)
        // il soggetto prende un po' più di luce da quello che ha attorno
        val spared = if (t.kind == Thing.Kind.SUBJECT) 0.4 * light.city else 0.15 * light.city
        sprite.colorFilter = if (haze > 0.01 || dark < 1 || light != Daylight.DAY) hazeFilter(haze, dark, spared) else null
        sprite.alpha = ghost
        val blur = if (softness > 1.2) min(8.0, softness / 1.2).toFloat() else 1f
        val hair = hairWind(pose, t, shown, bitmap)
        if (blur <= 1f) {
            drawPerson(canvas, bitmap, m, shown, hair)
            // vicinissimi, proprio di fronte: sopra il viso nitido e poi l'occhio (immagini apposta, molto più grandi,
            // fatte dallo stesso lato: cadono negli stessi punti)
            // quanto è ingrandita la testa (da vicino molto più del corpo): il viso e poi l'occhio quando servono
            val headDepth = Sight.local(pose, t.at + P3(0.0, 0.0, 1.6 * k)).z
            val headPx = if (headDepth > Sight.NEAR) Sight.focal(lens, w) / headDepth * k else 0.0
            // per la donna solo sopra la figura presa dalla stessa foto: sulle altre immagini non combaciano
            if (t.kind == Thing.Kind.SUBJECT && shown.pose == "stand" && shown.az == 0 && shown.el == 0 &&
                (model.portrait == null || shown.group == model.portrait)) for (s in Sprites.details(context, model)) {
                if (headPx < s.pxPerM * 0.25) continue
                val b = Sprites.cached(s.file) ?: run { Sprites.load(context, s.file); null } ?: continue
                drawPerson(canvas, b, spriteMatrix(pose, t, s, k, right, ahead, b, w, h) ?: continue, s, hair)
                if (move.id == "eye" && s.group == model.details.last()) eyelid(canvas, pose, t, k, right, ahead, w, h, hair)
            }
            return
        }
        // sfocata: la persona piccola su un foglio a parte, poi ingrandita (il filtro la ammorbidisce)
        val bounds = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()).also { m.mapRect(it) }
        if (!bounds.intersect(-w.toFloat(), -h.toFloat(), 2 * w.toFloat(), 2 * h.toFloat())) return
        val sw = (bounds.width() / blur).toInt() + 2
        val sh = (bounds.height() / blur).toInt() + 2
        val sheet = scratch(sw, sh)
        sheet.eraseColor(0)
        val sheetCanvas = Canvas(sheet)
        sheetCanvas.scale(1 / blur, 1 / blur)
        sheetCanvas.translate(-bounds.left, -bounds.top)
        val filter = sprite.colorFilter
        sprite.colorFilter = null
        sprite.alpha = 255
        drawPerson(sheetCanvas, bitmap, m, shown, hair)
        sprite.alpha = ghost
        sprite.colorFilter = filter
        canvas.drawBitmap(sheet, Rect(0, 0, sw, sh), RectF(bounds.left, bounds.top, bounds.left + sw * blur, bounds.top + sh * blur), sprite)
    }

    /** Il battito di ciglia sull'occhio da vicino: sopra quello aperto il pezzo con la palpebra al punto giusto. */
    private fun eyelid(canvas: Canvas, pose: Pose, t: Thing, k: Double, right: P3, ahead: P3, w: Double, h: Double, hair: Hair?) {
        val lids = Sprites.lids(context, model)
        // si aprono tutti prima, così al momento del battito sono pronti
        for (lid in lids) Sprites.load(context, lid.file)
        val step = People.blink((turn() - People.BLINK_AT) * move.clock.cycle)
        val lid = lids.getOrNull(step - 1) ?: return
        val b = Sprites.now(context, lid.file, false) ?: return
        drawPerson(canvas, b, spriteMatrix(pose, t, lid, k, right, ahead, b, w, h) ?: return, lid, hair)
    }

    /**
     * Da [bitmap] (l'immagine [s]) allo schermo: tre punti della persona, scalata di [k] e
     * girata con [right] e [ahead], vanno dove li vede la camera: due sull'asse del corpo attorno alla parte che la camera
     * ha davanti e uno di fianco ([fit]: da lontano dai piedi alla testa, da vicino stretti attorno al viso); dall'alto a
     * piombo i punti dell'asse nell'immagine coincidono, e allora tre punti all'altezza delle spalle. Null se un punto è
     * dietro la camera o se la persona verrebbe girata al contrario o schiacciata in una riga.
     */
    private fun spriteMatrix(pose: Pose, t: Thing, s: People.Sprite, k: Double, right: P3, ahead: P3,
                             bitmap: Bitmap, w: Double, h: Double): Matrix? {
        val across = People.across(s)
        val (center, span) = fit
        val points = if (s.el < 80) {
            listOf(P3(0.0, 0.0, center - span), P3(0.0, 0.0, center + span), P3(0.0, 0.0, center) + across * span)
        } else {
            val top = P3(0.0, 0.0, 1.4)
            listOf(top, top + across * 0.4, top + People.upward(s) * 0.4)
        }
        val fx = bitmap.width.toDouble() / s.w
        val fy = bitmap.height.toDouble() / s.h
        val src = FloatArray(6)
        val dst = FloatArray(6)
        points.forEachIndexed { i, p ->
            val image = People.at(s, p)
            src[2 * i] = (image[0] * fx).toFloat()
            src[2 * i + 1] = (image[1] * fy).toFloat()
            val world = t.at + right * (p.x * k) + ahead * (p.y * k) + P3(0.0, 0.0, p.z * k)
            val screen = Sight.project(pose, world, lens, w, h) ?: return null
            dst[2 * i] = screen[0].toFloat()
            dst[2 * i + 1] = screen[1].toFloat()
        }
        if (s.el < 80) {
            val middle = Sight.project(pose, t.at + P3(0.0, 0.0, center * k), lens, w, h) ?: return null
            val side = People.level(dst[0] to dst[1], dst[2] to dst[3], dst[4] to dst[5], middle[0].toFloat() to middle[1].toFloat())
            dst[4] = side.first
            dst[5] = side.second
        }
        fun area(q: FloatArray) = (q[2] - q[0]) * (q[5] - q[1]) - (q[4] - q[0]) * (q[3] - q[1])
        val a = area(src)
        val b = area(dst)
        // girata al contrario o schiacciata in una riga: meglio niente
        if (a * b <= 0f) return null
        return spriteMatrixOut.apply { setPolyToPoly(src, 0, dst, 0, 3) }
    }

    /** Il vento sui capelli di chi si sta disegnando: dove stanno la cima della testa e il viso ([People.breeze]). */
    private class Hair(val crownU: Double, val crownV: Double, val face: Double, val seen: Double, val push: Double)

    /** La cima della testa in ogni immagine (metri a destra e in su dal punto per terra). */
    private val crowns = HashMap<String, Pair<Double, Double>>()
    private val strands = FloatArray((HAIR_COLS + 1) * (HAIR_ROWS + 1) * 2)

    /** Null se non c'è niente da muovere: solo il soggetto donna ha i capelli al vento, visto non troppo dall'alto. */
    private fun hairWind(pose: Pose, t: Thing, s: People.Sprite, bitmap: Bitmap): Hair? {
        if (model != People.Model.WOMAN || t.kind != Thing.Kind.SUBJECT || t.tone > 0 || s.el > 40) return null
        val crown = crowns.getOrPut("${s.file} ${bitmap.width}") { crown(s, bitmap) ?: return null }
        // il vento della scena e, per chi cammina o corre, l'aria che gli viene in faccia: i capelli vanno indietro
        val ahead = P3(sin(t.facing), cos(t.facing))
        val gait = gaits[t]
        val speed = if (gait == null) 0.0 else gait.amount * if (gait.running) 1.0 else 0.45
        val air = P3(0.55 + 0.35 * wind(t.at), 0.15, 0.0) - ahead * speed
        val face = P3(0.0, 0.085, 0.0).dot(People.across(s))
        val seen = ((cos(Math.toRadians(s.az.toDouble())) + 0.5) / 0.5).coerceIn(0.0, 1.0)
        return Hair(crown.first, crown.second, face, seen, air.dot(pose.right))
    }

    /** Dalle righe più alte dell'immagine [s]: la cima della testa. */
    private fun crown(s: People.Sprite, bitmap: Bitmap): Pair<Double, Double>? {
        val scale = bitmap.width.toDouble() / s.w
        val rows = min(bitmap.height, (0.4 * s.pxPerM * scale).toInt() + 1)
        val pixels = IntArray(bitmap.width * rows)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, rows)
        val top = pixels.indexOfFirst { (it ushr 24) > 128 }
        if (top < 0) return null
        val y = top / bitmap.width
        var sum = 0.0
        var n = 0
        for (row in y until min(rows, y + (0.04 * s.pxPerM * scale).toInt() + 1)) for (x in 0 until bitmap.width)
            if ((pixels[row * bitmap.width + x] ushr 24) > 128) {
                sum += x
                n++
            }
        return (s.x + sum / n / scale - s.ax) / s.pxPerM to (s.ay - s.y - y / scale) / s.pxPerM
    }

    /** L'immagine [s] di una persona con la matrice [m]; con i capelli al vento la si stende su una rete che li muove. */
    private fun drawPerson(canvas: Canvas, bitmap: Bitmap, m: Matrix, s: People.Sprite, hair: Hair?) {
        if (hair == null) {
            canvas.drawBitmap(bitmap, m, sprite)
            return
        }
        val ppm = s.pxPerM * bitmap.width / s.w
        var i = 0
        for (row in 0..HAIR_ROWS) for (col in 0..HAIR_COLS) {
            val x = bitmap.width * col / HAIR_COLS.toFloat()
            val y = bitmap.height * row / HAIR_ROWS.toFloat()
            val du = (s.x - s.ax) / s.pxPerM + x / ppm - hair.crownU
            val dv = hair.crownV - ((s.ay - s.y) / s.pxPerM - y / ppm)
            val (dx, dy) = People.breeze(du, dv, hair.face, hair.seen, hair.push, air)
            strands[i++] = x + (dx * ppm).toFloat()
            strands[i++] = y + (dy * ppm).toFloat()
        }
        canvas.save()
        canvas.concat(m)
        canvas.drawBitmapMesh(bitmap, HAIR_COLS, HAIR_ROWS, strands, 0, null, 0, sprite)
        canvas.restore()
    }

    private val spriteMatrixOut = Matrix()
    /** Per [spriteMatrix]: l'altezza (m della persona di Blender) attorno a cui stenderla e di quanto in su e in giù. */
    private var fit = 0.85 to 0.85
    /** Mentre si disegna la scia del mosso: da dove scegliere le immagini delle persone (la camera di adesso). */
    private var seenFrom: Pose? = null
    private val sprite = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    /** Quanto è sfocata la cosa che si sta disegnando (pixel), per le persone. */
    private var softness = 0.0
    private var sheet: Bitmap? = null

    /** Il foglio per le persone sfocate: almeno [w] × [h], riusato. */
    private fun scratch(w: Int, h: Int): Bitmap {
        val old = sheet
        if (old != null && old.width >= w && old.height >= h) return old
        return Bitmap.createBitmap(max(w, old?.width ?: 0), max(h, old?.height ?: 0), Bitmap.Config.ARGB_8888).also { sheet = it }
    }

    /** Dal grigio delle nuvole ai colori dell'ora: [Daylight.cloudShade] dove è nero, [Daylight.cloudLight] dove è bianco. */
    private fun cloudFilter() = cloudFilters.getOrPut(light) {
        fun row(shift: Int): Pair<Float, Float> {
            val dark = ((light.cloudShade shr shift) and 0xFF).toFloat()
            return (((light.cloudLight shr shift) and 0xFF) - dark) / 255f to dark
        }
        val (r, r0) = row(16)
        val (g, g0) = row(8)
        val (b, b0) = row(0)
        hourly(ColorMatrix(floatArrayOf(r, 0f, 0f, 0f, r0, 0f, g, 0f, 0f, g0, 0f, 0f, b, 0f, b0, 0f, 0f, 0f, 1f, 0f)), 0.0)
    }

    private val cloudFilters = HashMap<Daylight, ColorMatrixColorFilter>()

    /** I colori verso quello dell'aria di [amount] (0–1), come [tint]; [shade] più scuri, controluce. */
    private fun hazeFilter(amount: Double, shade: Double, spared: Double): ColorMatrixColorFilter {
        val a = amount.toFloat().coerceIn(0f, 1f)
        val keep = (1 - a) * shade.toFloat()
        fun ch(shift: Int) = ((light.air shr shift) and 0xFF) * a
        return hourly(ColorMatrix(floatArrayOf(
            keep, 0f, 0f, 0f, ch(16),
            0f, keep, 0f, 0f, ch(8),
            0f, 0f, keep, 0f, ch(0),
            0f, 0f, 0f, 1f, 0f)), spared)
    }

    /** Come cammina chi si muove, adesso. */
    private var gaits: Map<Thing, People.Gait> = emptyMap()
    private val walkers = People.Gaits(move)
    /** Se il soggetto si vede sempre di fronte: allora la donna è quella della foto ([People.Model.portrait]). */
    private val frontal by lazy { People.frontal(move) }

    // ---- la scena dall'alto

    private fun plan(canvas: Canvas, r: RectF, s: Double) {
        val samples = (0..20).map { move.pose(it / 20.0).at } + (0..20).map { move.subject(it / 20.0).at }
        var minX = samples.minOf { it.x } - 1.6
        var maxX = samples.maxOf { it.x } + 1.6
        var minY = samples.minOf { it.y } - 1.4
        var maxY = samples.maxOf { it.y } + 1.6
        // la stessa scala in tutte e due le direzioni, al centro
        val pad = dp(12f)
        val k = min((r.width() - 2 * pad) / (maxX - minX), (r.height() - 2 * pad - dp(16f)) / (maxY - minY))
        val extraX = ((r.width() - 2 * pad) / k - (maxX - minX)) / 2
        val extraY = ((r.height() - 2 * pad - dp(16f)) / k - (maxY - minY)) / 2
        minX -= extraX; maxX += extraX; minY -= extraY; maxY += extraY
        fun sx(x: Double) = (r.left + pad + (x - minX) * k).toFloat()
        fun sy(y: Double) = (r.top + pad + dp(16f) + (maxY - y) * k).toFloat()

        background(canvas, r)
        stroke.color = 0x14FFFFFF
        stroke.strokeWidth = 1f
        var gx = Math.ceil(minX)
        while (gx < maxX) { canvas.drawLine(sx(gx), r.top, sx(gx), r.bottom, stroke); gx += 1.0 }
        var gy = Math.ceil(minY)
        while (gy < maxY) { canvas.drawLine(r.left, sy(gy), r.right, sy(gy), stroke); gy += 1.0 }

        val m = k.toFloat()
        val things = Moves.world + move.extras
        for (t in things) t.road?.let { road ->
            // la linea in mezzo, larga come la strada: il ritaglio toglie quello che sta fuori
            val xy = road.band(0.0, 0.0).left
            path.rewind()
            for (i in 0 until xy.size / 2) if (i == 0) path.moveTo(sx(xy[0]), sy(xy[1])) else path.lineTo(sx(xy[i * 2]), sy(xy[i * 2 + 1]))
            if (road.track.closed) path.close()
            stroke.color = if (road.kind == Road.Kind.PATH) 0x40C2B18E else 0xFF3A3E46.toInt()
            stroke.strokeWidth = (road.width * k).toFloat()
            canvas.drawPath(path, stroke)
        }
        for (t in things) {
            if (t.kind == Thing.Kind.ROAD || t.at.x < minX - 3 || t.at.x > maxX + 3 || t.at.y < minY - 3 || t.at.y > maxY + 3) continue
            val x = sx(t.at.x)
            val y = sy(t.at.y)
            val radius = (t.width / 2).toFloat() * m
            when (t.kind) {
                Thing.Kind.TREE -> { paint.color = 0xCC2C6E49.toInt(); canvas.drawCircle(x, y, radius, paint) }
                Thing.Kind.BUSH, Thing.Kind.PLANT -> { paint.color = 0xCC3E7A45.toInt(); canvas.drawCircle(x, y, max(radius, dp(3f)), paint) }
                Thing.Kind.COLUMN -> { paint.color = 0xFF8A93A3.toInt(); canvas.drawRect(x - radius, y - radius, x + radius, y + radius, paint) }
                Thing.Kind.WALL, Thing.Kind.CAR, Thing.Kind.BUS, Thing.Kind.STOP -> {
                    // lungo il suo lato, girato secondo facing
                    val along = P3(cos(t.facing), -sin(t.facing)) * (t.width / 2)
                    val car = t.kind == Thing.Kind.CAR || t.kind == Thing.Kind.BUS
                    stroke.color = if (car || t.kind == Thing.Kind.STOP) 0xFF8A93A3.toInt() else 0xFFA0644A.toInt()
                    stroke.strokeWidth = dp(6f)
                    val tip = if (car) P3(sin(t.facing), cos(t.facing)) * (if (t.kind == Thing.Kind.BUS) Moves.BUS_LENGTH / 2 else 2.1) else along
                    canvas.drawLine(sx(t.at.x - tip.x), sy(t.at.y - tip.y), sx(t.at.x + tip.x), sy(t.at.y + tip.y), stroke)
                }
                Thing.Kind.POLE -> { paint.color = 0xFF8A93A3.toInt(); canvas.drawCircle(x, y, dp(2.5f), paint) }
                Thing.Kind.HOUSE, Thing.Kind.MONUMENT -> { paint.color = 0xFFB9A98F.toInt(); canvas.drawRect(x - radius, y - radius * 0.7f, x + radius, y + radius * 0.7f, paint) }
                Thing.Kind.PERSON -> { paint.color = 0xFF8A96A6.toInt(); canvas.drawCircle(x, y, dp(5.5f), paint) }
                else -> {}
            }
        }

        // il percorso del soggetto, se cammina, e quello della Sony
        if (move.subject(0.0).at != move.subject(1.0).at) trail(canvas, { sx(move.subject(it).at.x) }, { sy(move.subject(it).at.y) }, SUBJECT)
        if (move.pose(0.0).at != move.pose(1.0).at || move.id == "orbit" || move.flown) trail(canvas, { sx(move.pose(it).at.x) }, { sy(move.pose(it).at.y) }, CAMERA)

        // la Sony alla partenza, chiara, e adesso col suo campo visivo
        val first = move.pose(0.0)
        planCamera(canvas, sx(first.at.x), sy(first.at.y), first.yaw, m, 0.3f)
        val subject = move.subject(s)
        val now = move.pose(s)
        planCamera(canvas, sx(now.at.x), sy(now.at.y), now.yaw, m, 1f)
        if (subject.kind != Thing.Kind.MONUMENT) planPerson(canvas, sx(subject.at.x), sy(subject.at.y), subject.facing)
        canvas.restore()

        label(canvas, "DALL'ALTO", r.left + dp(10f), r.top + dp(8f), dark = false)
        legend(canvas, r.left + dp(12f), r.bottom - dp(10f))
    }

    /** Il fondo scuro del disegno di sopra, coi bordi tondi; poi si disegna dentro (chiudere con restore). */
    private fun background(canvas: Canvas, r: RectF) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.maskFilter = null
        paint.color = PLAN
        canvas.drawRoundRect(r, dp(12f), dp(12f), paint)
        canvas.save()
        path.reset()
        path.addRoundRect(r, dp(12f), dp(12f), Path.Direction.CW)
        canvas.clipPath(path)
    }

    /** Una linea a puntini dalla partenza all'arrivo, con la freccia. */
    private fun trail(canvas: Canvas, x: (Double) -> Float, y: (Double) -> Float, color: Int) {
        path.reset()
        for (i in 0..60) {
            val s = i / 60.0
            if (i == 0) path.moveTo(x(s), y(s)) else path.lineTo(x(s), y(s))
        }
        stroke.color = alpha(color, 0xAA)
        stroke.strokeWidth = dp(2f)
        stroke.pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(4f)), 0f)
        canvas.drawPath(path, stroke)
        stroke.pathEffect = null
        val ax = x(1.0)
        val ay = y(1.0)
        val bx = x(0.96)
        val by = y(0.96)
        val angle = Math.atan2((ay - by).toDouble(), (ax - bx).toDouble())
        val size = dp(7f)
        path.reset()
        path.moveTo(ax + (cos(angle) * size).toFloat(), ay + (sin(angle) * size).toFloat())
        path.lineTo(ax + (cos(angle + 2.5) * size).toFloat(), ay + (sin(angle + 2.5) * size).toFloat())
        path.lineTo(ax + (cos(angle - 2.5) * size).toFloat(), ay + (sin(angle - 2.5) * size).toFloat())
        path.close()
        paint.color = alpha(color, 0xCC)
        canvas.drawPath(path, paint)
    }

    /** La Sony vista dall'alto, girata verso [yaw], col campo visivo dell'obiettivo. */
    private fun planCamera(canvas: Canvas, x: Float, y: Float, yaw: Double, k: Float, a: Float) {
        val degrees = Math.toDegrees(Math.atan2(-cos(yaw), sin(yaw))).toFloat()
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(degrees)
        wedge(canvas, Sight.hfov(lens) / 2, if (move.flown) dp(46f) else min(2.6f * k, dp(90f)), a, drone = move.flown)
        canvas.restore()
    }

    private fun wedge(canvas: Canvas, half: Double, reach: Float, a: Float, drone: Boolean = false) {
        path.reset()
        path.moveTo(0f, 0f)
        path.lineTo((cos(half) * reach).toFloat(), (sin(half) * reach).toFloat())
        path.lineTo((cos(half) * reach).toFloat(), (-sin(half) * reach).toFloat())
        path.close()
        paint.color = alpha(CAMERA, (0x33 * a).toInt())
        canvas.drawPath(path, paint)
        paint.color = alpha(CAMERA, (0xFF * a).toInt())
        if (drone) {
            // il drone: i quattro bracci con le eliche
            stroke.color = alpha(CAMERA, (0xFF * a).toInt())
            stroke.strokeWidth = dp(1.8f)
            for (y in listOf(-1f, 1f)) canvas.drawLine(-dp(8f), -dp(7f) * y, dp(6f), dp(7f) * y, stroke)
            for (x in listOf(-dp(8f), dp(6f))) for (y in listOf(-dp(7f), dp(7f))) canvas.drawCircle(x, y, dp(3.6f), stroke)
        }
        canvas.drawRoundRect(-dp(7f), -dp(if (drone) 3.2f else 6f), dp(4f), dp(if (drone) 3.2f else 6f), dp(2f), dp(2f), paint)
        canvas.drawRect(dp(4f), -dp(3.5f), dp(8f), dp(3.5f), paint)
    }

    private fun planPerson(canvas: Canvas, x: Float, y: Float, facing: Double) {
        paint.color = SUBJECT
        val r = dp(7f)
        canvas.drawCircle(x, y, r, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(x + (sin(facing) * r * 0.55).toFloat(), y - (cos(facing) * r * 0.55).toFloat(), dp(2.2f), paint)
    }

    private fun legend(canvas: Canvas, left: Float, y: Float, items: List<Pair<Int, String>> = listOf(CAMERA to if (move.flown) "il drone" else "la Sony", SUBJECT to "il soggetto")) {
        text.textSize = dp(10.5f)
        var x = left
        for ((color, name) in items) {
            paint.color = color
            canvas.drawCircle(x + dp(4f), y - dp(3.5f), dp(4f), paint)
            text.color = 0xFFBCC7D6.toInt()
            canvas.drawText(name, x + dp(12f), y, text)
            x += dp(12f) + text.measureText(name) + dp(14f)
        }
    }

    private fun label(canvas: Canvas, value: String, x: Float, y: Float, dark: Boolean) {
        text.textSize = dp(10.5f)
        text.letterSpacing = 0.06f
        val w = text.measureText(value)
        if (dark) {
            paint.color = 0x8C000000.toInt()
            canvas.drawRoundRect(x - dp(6f), y - dp(2f), x + w + dp(6f), y + dp(15f), dp(8f), dp(8f), paint)
        }
        text.color = if (dark) 0xFFFFFFFF.toInt() else 0xFFBCC7D6.toInt()
        canvas.drawText(value, x, y + dp(10.5f), text)
        text.letterSpacing = 0f
    }

    // ---- la scena di lato, per i movimenti in altezza

    private fun side(canvas: Canvas, r: RectF, s: Double) {
        val poses = (0..20).map { move.pose(it / 20.0) }
        var minY = poses.minOf { it.at.y } - 1.0
        var maxY = max(1.6, max(poses.maxOf { it.at.y } + 1, move.subject(0.0).at.y + 1.6))
        var minZ = -0.3
        var maxZ = max(poses.maxOf { it.at.z }, 1.9) + 0.6
        val pad = dp(12f)
        val head = dp(16f)
        val k = min((r.width() - 2 * pad) / (maxY - minY), (r.height() - 2 * pad - head) / (maxZ - minZ))
        val extraY = ((r.width() - 2 * pad) / k - (maxY - minY)) / 2
        val extraZ = ((r.height() - 2 * pad - head) / k - (maxZ - minZ)) / 2
        minY -= extraY; maxY += extraY; minZ -= extraZ; maxZ += extraZ
        fun sx(y: Double) = (r.left + pad + (y - minY) * k).toFloat()
        fun sy(z: Double) = (r.bottom - pad - (z - minZ) * k).toFloat()
        val m = k.toFloat()

        background(canvas, r)
        paint.color = 0xFF1C2B22.toInt()
        canvas.drawRect(r.left, sy(0.0), r.right, r.bottom, paint)
        stroke.color = 0x55AFC4A2
        stroke.strokeWidth = dp(1.5f)
        canvas.drawLine(r.left, sy(0.0), r.right, sy(0.0), stroke)
        // le cose sulla linea della ripresa
        stroke.strokeCap = Paint.Cap.ROUND
        for (t in move.extras) {
            if (abs(t.at.x) > 1.5 && t.kind != Thing.Kind.TREE) continue
            if (t.at.y < minY || t.at.y > maxY) continue
            val x = sx(t.at.y)
            val half = (t.width / 2).toFloat() * m
            val tall = t.height.toFloat() * m
            when (t.kind) {
                Thing.Kind.TREE -> {
                    paint.color = 0x66356B48
                    canvas.drawRect(x - dp(1.5f), sy(0.0) - tall * 0.5f, x + dp(1.5f), sy(0.0), paint)
                    canvas.drawOval(x - half, sy(0.0) - tall, x + half, sy(0.0) - tall * 0.35f, paint)
                }
                Thing.Kind.BUSH -> {
                    paint.color = 0xCC3E7A45.toInt()
                    canvas.drawOval(x - half, sy(0.0) - tall, x + half, sy(0.0) + dp(1f), paint)
                }
                Thing.Kind.WALL, Thing.Kind.COLUMN -> {
                    paint.color = if (t.kind == Thing.Kind.WALL) 0xFFA0644A.toInt() else 0xFF8A93A3.toInt()
                    val thick = max(dp(3f), if (t.kind == Thing.Kind.WALL) min(half * 0.5f, 0.2f * m) else half)
                    canvas.drawRect(x - thick, sy(t.at.z + t.height), x + thick, sy(t.at.z), paint)
                }
                Thing.Kind.PERSON -> {
                    stroke.color = 0xFF8A96A6.toInt()
                    stroke.strokeWidth = max(dp(2f), tall * 0.07f)
                    canvas.drawLine(x, sy(0.0), x, sy(0.0) - tall * 0.82f, stroke)
                    paint.color = 0xFF8A96A6.toInt()
                    canvas.drawCircle(x, sy(0.0) - tall * 0.9f, max(dp(3f), tall * 0.07f), paint)
                }
                else -> {}
            }
        }
        // il soggetto di profilo
        val subject = move.subject(s)
        val px = sx(subject.at.y)
        val body = subject.height.toFloat() * m
        stroke.color = SUBJECT
        stroke.strokeWidth = max(dp(2.5f), body * 0.08f)
        canvas.drawLine(px, sy(0.0), px, sy(0.0) - body * 0.82f, stroke)
        stroke.strokeCap = Paint.Cap.BUTT
        paint.color = SUBJECT
        canvas.drawCircle(px, sy(0.0) - body * 0.9f, max(dp(4f), body * 0.08f), paint)

        trail(canvas, { sx(move.pose(it).at.y) }, { sy(move.pose(it).at.z) }, CAMERA)
        val first = move.pose(0.0)
        sideCamera(canvas, sx(first.at.y), sy(first.at.z), first.pitch, m, 0.3f)
        val now = move.pose(s)
        sideCamera(canvas, sx(now.at.y), sy(now.at.z), now.pitch, m, 1f)
        canvas.restore()

        label(canvas, "DI LATO", r.left + dp(10f), r.top + dp(8f), dark = false)
        legend(canvas, r.right - dp(170f), r.top + dp(if (move.flown) 18.5f else 30f))
    }

    private fun sideCamera(canvas: Canvas, x: Float, y: Float, pitch: Double, k: Float, a: Float) {
        canvas.save()
        canvas.translate(x, y)
        if (move.flown) {
            // il drone di profilo: sta dritto, si inclina solo la camera
            stroke.color = alpha(CAMERA, (0xFF * a).toInt())
            stroke.strokeWidth = dp(1.8f)
            canvas.drawLine(-dp(11f), -dp(4f), dp(11f), -dp(4f), stroke)
            for (x in listOf(-dp(11f), dp(11f))) canvas.drawLine(x - dp(5f), -dp(8f), x + dp(5f), -dp(8f), stroke)
            for (x in listOf(-dp(11f), dp(11f))) canvas.drawLine(x, -dp(4f), x, -dp(8f), stroke)
            paint.color = stroke.color
            canvas.drawRoundRect(-dp(7f), -dp(7f), dp(7f), dp(0f), dp(3f), dp(3f), paint)
            canvas.translate(dp(5f), dp(1f))
        }
        canvas.rotate(-Math.toDegrees(pitch).toFloat())
        if (move.flown) canvas.scale(0.55f, 0.55f)
        wedge(canvas, Sight.vfov(lens * press) / 2, if (move.flown) dp(90f) else min(2.2f * k, dp(90f)), a)
        canvas.restore()
    }

    // ---- da dietro la camera, per la rotazione sull'asse

    private fun back(canvas: Canvas, r: RectF, s: Double) {
        background(canvas, r)
        val roll = move.pose(s).roll
        val cx = r.centerX()
        val cy = r.centerY() + dp(6f)
        val bodyW = min(r.width() * 0.5f, r.height() * 1.05f)
        val bodyH = bodyW * 0.62f
        // l'orizzonte vero, che non gira
        stroke.color = 0x55AFC4A2
        stroke.strokeWidth = dp(1.5f)
        stroke.pathEffect = DashPathEffect(floatArrayOf(dp(6f), dp(5f)), 0f)
        canvas.drawLine(r.left, cy, r.right, cy, stroke)
        stroke.pathEffect = null
        // il giro fatto fin qui
        val ring = bodyW * 0.72f
        if (abs(roll) > 0.01) {
            stroke.color = alpha(CAMERA, 0xCC)
            stroke.strokeWidth = dp(3f)
            stroke.strokeCap = Paint.Cap.ROUND
            canvas.drawArc(cx - ring, cy - ring, cx + ring, cy + ring, -90f, Math.toDegrees(roll).toFloat(), false, stroke)
            stroke.strokeCap = Paint.Cap.BUTT
        }
        // la Sony da dietro, girata del roll
        canvas.save()
        canvas.rotate(Math.toDegrees(roll).toFloat(), cx, cy)
        paint.color = 0xFF2A2F37.toInt()
        canvas.drawRoundRect(cx - bodyW / 2, cy - bodyH / 2, cx + bodyW / 2, cy + bodyH / 2, dp(8f), dp(8f), paint)
        // il mirino sopra e l'impugnatura a destra (da dietro è a sinistra)
        canvas.drawRoundRect(cx - bodyW * 0.12f, cy - bodyH / 2 - bodyH * 0.22f, cx + bodyW * 0.12f, cy - bodyH / 2 + dp(4f), dp(5f), dp(5f), paint)
        paint.color = 0xFF22262D.toInt()
        canvas.drawRoundRect(cx - bodyW / 2 - bodyW * 0.04f, cy - bodyH / 2, cx - bodyW * 0.3f, cy + bodyH / 2, dp(8f), dp(8f), paint)
        // lo schermo: dentro, il mondo resta dritto
        val sl = cx - bodyW * 0.24f
        val st = cy - bodyH * 0.32f
        val sr = cx + bodyW * 0.44f
        val sb = cy + bodyH * 0.4f
        canvas.save()
        path.reset()
        path.addRoundRect(sl, st, sr, sb, dp(3f), dp(3f), Path.Direction.CW)
        canvas.clipPath(path)
        canvas.rotate(-Math.toDegrees(roll).toFloat(), (sl + sr) / 2, (st + sb) / 2)
        val big = bodyW
        paint.color = 0xFF8DB8E0.toInt()
        canvas.drawRect(sl - big, st - big, sr + big, (st + sb) / 2, paint)
        paint.color = 0xFF5E8A4E.toInt()
        canvas.drawRect(sl - big, (st + sb) / 2, sr + big, sb + big, paint)
        paint.color = SUBJECT
        canvas.drawRoundRect((sl + sr) / 2 - dp(3f), (st + sb) / 2 - dp(14f), (sl + sr) / 2 + dp(3f), (st + sb) / 2 + dp(4f), dp(2f), dp(2f), paint)
        canvas.drawCircle((sl + sr) / 2, (st + sb) / 2 - dp(17f), dp(3.5f), paint)
        canvas.restore()
        stroke.color = 0xFF4A515C.toInt()
        stroke.strokeWidth = dp(1.5f)
        canvas.drawRoundRect(sl, st, sr, sb, dp(3f), dp(3f), stroke)
        // il segno in alto: dove è «su» per la camera
        paint.color = CAMERA
        canvas.drawCircle(cx, cy - bodyH / 2 - bodyH * 0.11f, dp(3f), paint)
        canvas.restore()
        canvas.restore()

        label(canvas, "DA DIETRO", r.left + dp(10f), r.top + dp(8f), dark = false)
        text.textSize = dp(13f)
        text.color = 0xFFFFFFFF.toInt()
        val degrees = "${Math.round(Math.toDegrees(roll))}°"
        canvas.drawText(degrees, r.right - dp(12f) - text.measureText(degrees), r.bottom - dp(12f), text)
        legend(canvas, r.left + dp(12f), r.bottom - dp(10f), listOf(CAMERA to "la Sony gira", 0xFFAFC4A2.toInt() to "l'orizzonte"))
    }
}

/** Il pulsante della pagina iniziale verso i movimenti, col disegno che gira. */
object MovesEntry {
    fun card(activity: Activity, ui: Ui, body: LinearLayout) {
        val card = ui.card(body)
        card.foreground = RippleDrawable(ColorStateList.valueOf(ui.color(R.color.ripple)), null, ui.rounded(0xFFFFFFFF.toInt(), 22))
        card.isClickable = true
        card.setOnClickListener { activity.startActivity(Intent(activity, MovesActivity::class.java)) }
        val row = ui.row()
        row.addView(MoveView.thumb(activity, Moves.byId("orbit")!!, 12), LinearLayout.LayoutParams(ui.dp(96), ui.dp(54)).apply { rightMargin = ui.dp(14) })
        val texts = ui.column()
        texts.addView(ui.text("Movimenti di ripresa", 17f, bold = true))
        texts.addView(ui.text("Panoramiche, carrellate, gru, zoom… come si fanno, a mano, col gimbal e col drone", 13f, ui.color(R.color.muted)), ui.lp(top = 2))
        row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        row.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_chevron)
            imageTintList = ColorStateList.valueOf(ui.color(R.color.muted))
        }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)).apply { leftMargin = ui.dp(6) })
        card.addView(row, ui.lp(top = 2, bottom = 2))
    }
}

/** Le immagini delle persone (vedi [People]): gli indici letti una volta, le immagini tenute in memoria finché c'è posto. */
private object Sprites {
    private val people = HashMap<People.Model, Map<Boolean, People.Group>>()
    private val details = HashMap<People.Model, List<People.Sprite>>()
    /** Le immagini già aperte: un quarto della memoria dell'app, fino a 192 MB. */
    private val cache = object : android.util.LruCache<String, Bitmap>(min(Runtime.getRuntime().maxMemory() / 4, 192L shl 20).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val loading = HashSet<String>()
    private val worker = java.util.concurrent.Executors.newFixedThreadPool(2) { r -> Thread(r, "persona").apply { isDaemon = true } }

    /** Chi ridisegnare quando un'immagine chiesta con [load] è pronta. */
    @Volatile var ready: (() -> Unit)? = null

    private fun index(context: Context, name: String) =
        runCatching { context.assets.open("persona/$name.txt").bufferedReader().use { it.readText() } }.getOrDefault("")

    /** Tutte le immagini del soggetto (true) e delle altre persone (false). */
    fun people(context: Context, model: People.Model): Map<Boolean, People.Group> = people.getOrPut(model) {
        People.Tier.entries.groupBy { it.main }
            .mapNotNull { (main, tiers) -> People.parse(*tiers.map { index(context, model.group(it)) }.toTypedArray())?.let { main to it } }
            .toMap()
    }

    /** Le immagini dei passanti, uno per posto ([People.PASSERS]). */
    fun passers(context: Context): List<People.Group> = passers ?: People.PASSERS.mapNotNull { People.parse(index(context, it)) }.also { passers = it }
    private var passers: List<People.Group>? = null

    /** La figura intera dalla foto, per chi ce l'ha ([People.Model.portrait]). */
    fun portrait(context: Context, model: People.Model): People.Sprite? {
        val name = model.portrait ?: return null
        return portraits.getOrPut(model) { People.parse(index(context, name))?.all?.firstOrNull() ?: return null }
    }
    private val portraits = HashMap<People.Model, People.Sprite>()

    /** Il viso e poi l'occhio, per i primissimi piani di fronte. */
    fun details(context: Context, model: People.Model): List<People.Sprite> = details.getOrPut(model) {
        model.details.mapNotNull { People.parse(index(context, it))?.all?.firstOrNull() }
    }

    /** La palpebra che scende, dal primo gradino (appena socchiusa) all'ultimo (chiusa). */
    fun lids(context: Context, model: People.Model): List<People.Sprite> = lids.getOrPut(model) {
        val group = People.parse(index(context, model.lids)) ?: return@getOrPut emptyList()
        (1..People.BLINK_STEPS).mapNotNull { group.sprites["blink$it"]?.firstOrNull() }
    }
    private val lids = HashMap<People.Model, List<People.Sprite>>()

    private fun key(file: String, half: Boolean) = if (half) "$file/2" else file

    /** L'immagine se è già aperta; [half] a metà grandezza. */
    fun cached(file: String, half: Boolean = false): Bitmap? = cache.get(key(file, half))

    /** Apre l'immagine a parte, senza fermare il disegno; poi chiama [ready]. */
    fun load(context: Context, file: String, half: Boolean = false) {
        val key = key(file, half)
        if (cache.get(key) != null) return
        synchronized(loading) { if (!loading.add(key)) return }
        val app = context.applicationContext
        worker.execute {
            decode(app, file, half)?.let { cache.put(key, it) }
            synchronized(loading) { loading.remove(key) }
            ready?.invoke()
        }
    }

    /** L'immagine subito, aprendola qui se serve: solo quando non c'è niente da mostrare intanto. */
    fun now(context: Context, file: String, half: Boolean): Bitmap? =
        cached(file, half) ?: decode(context, file, half)?.also { cache.put(key(file, half), it) }

    private fun decode(context: Context, file: String, half: Boolean): Bitmap? = runCatching {
        val options = BitmapFactory.Options().apply { inSampleSize = if (half) 2 else 1 }
        context.assets.open(file).use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()
}
