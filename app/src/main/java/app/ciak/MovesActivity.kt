package app.ciak

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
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
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageView
import android.widget.LinearLayout
import java.net.URLEncoder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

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
 * tutti: col drone restano solo quelli che col drone si fanno.
 */
class MovesActivity : CiakActivity() {

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var page: Ui.Page

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        page = ui.page("Movimenti", "Come si fanno, col gimbal, a mano e col drone")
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

        // i filtri, in ordine: come riprendi, cosa riprendi; riquadri squadrati, larghi uguali
        val filters = ui.card(body)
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
            val card = ui.card(body, "★ Preferiti")
            favorites.forEachIndexed { i, m -> row(card, m, rig, i > 0) }
        }
        val wanted = MovePrefs.wanted(store).mapNotNull { Moves.byId(it) }.filter(shown)
        if (wanted.isNotEmpty()) {
            val card = ui.card(body, "Da provare")
            wanted.forEachIndexed { i, m -> row(card, m, rig, i > 0) }
        }
        for (part in Part.entries) {
            val moves = Moves.ALL.filter { it.part == part && shown(it) }
            if (moves.isEmpty()) continue
            val card = ui.card(body, part.title)
            card.addView(ui.text(part.subtitle, 13f, ui.color(R.color.muted)), ui.lp(bottom = 4).apply { topMargin = -ui.dp(6) })
            moves.forEachIndexed { i, m -> row(card, m, rig, i > 0) }
        }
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
        fun levelColor(ui: Ui, level: Level) = ui.color(when (level) {
            Level.EASY -> R.color.ok
            Level.MEDIUM -> R.color.accent_text
            Level.HARD -> R.color.warn
        })
    }
}

/**
 * Un movimento: il disegno che si muove, a cosa serve, come si fa (col gimbal, a mano, col drone se si può: a mano il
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

        val stage = ui.column().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ui.color(R.color.stage_start), ui.color(R.color.stage_end)))
                .apply { cornerRadius = ui.dpf(22f) }
            setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
        }
        view = MoveView(this, move, full = true).apply { handheld = rig == Rig.HAND }
        stage.addView(view, ui.lp())
        stage.addView(ui.text("Tocca per fermare, trascina di lato per andare avanti e indietro.", 12f, ui.color(R.color.on_header_muted)),
            ui.lp(top = 8).apply { leftMargin = ui.dp(4) })
        body.addView(stage, ui.lp(bottom = 12))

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

    private fun renderHow() {
        how.removeAllViews()
        val way = move.way(rig) ?: return
        how.addView(ui.text("Difficoltà ${rig.with}: ${way.level.label}", 13f,
            MovesActivity.levelColor(ui, way.level), bold = true), ui.lp(bottom = 12))
        way.steps.forEachIndexed { i, s -> ui.step(how, i + 1, s) }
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
 * Il disegno di un movimento, che si ripete: sopra la scena dall'alto (di lato per l'altezza, da dietro per la rotazione
 * sull'asse) con la Sony, il soggetto e il percorso; sotto quello che vede la Sony, calcolato con la prospettiva
 * dell'obiettivo ([Sight]): sole e foschia, ombre, l'erba che corre, la sfocatura del diaframma, il mosso e, a mano
 * ([handheld]), il tremolio. [full] false: solo quello che vede, piccolo e più semplice, per gli elenchi.
 */
class MoveView(context: Context, private val move: Move, private val full: Boolean) : View(context) {

    companion object {
        private const val SKY_TOP = 0xFF3F78BD.toInt()
        private const val SKY_LOW = 0xFFCFE2EF.toInt()
        private const val HAZE = 0xFFC6D8E4.toInt()
        private const val GROUND_FAR = 0xFF94AE80.toInt()
        private const val GROUND_NEAR = 0xFF46703A.toInt()
        private const val CAMERA = 0xFF3DA9FF.toInt()
        private const val SUBJECT = 0xFFFF7A59.toInt()
        private const val PLAN = 0xFF111A27.toInt()
        private const val GAP = 10

        /** Il disegno piccolo, con gli angoli tondi. */
        fun thumb(context: Context, move: Move, radius: Int, shaky: Boolean = false): MoveView = MoveView(context, move, false).apply {
            handheld = shaky
            background = GradientDrawable().apply {
                setColor(SKY_LOW)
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

        /** Una faccia girata verso [normal]: più chiara quanto più guarda il sole. */
        private fun lighten(c: Int, normal: P3) = scale(c, 0.6 + 0.45 * max(0.0, normal.dot(Sight.SUN)))

        /** L'attaccatura dei capelli: l'angolo attorno alla testa dal davanti (gradi) e l'altezza (-1 il mento, 1 la cima). */
        private val HAIRLINE = listOf(0.0 to 0.55, 40.0 to 0.45, 60.0 to 0.32, 70.0 to -0.08, 78.0 to -0.02, 92.0 to 0.24,
            106.0 to 0.14, 122.0 to -0.45, 180.0 to -0.85)

        /** Come [lighten] ma più morbido, con un po' di luce dal cielo sopra: per la testa. */
        private fun shade(c: Int, normal: P3) = scale(c, 0.66 + 0.4 * max(0.0, normal.dot(Sight.SUN)) + 0.07 * normal.z)

        private val UP = P3(0.0, 0.0, 1.0)
        private const val SHADOW = 0x3A101C0A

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

    private val density = resources.displayMetrics.density
    private var start = SystemClock.uptimeMillis()
    /** Fermo a questo punto del movimento (0–1), o null se corre. */
    var held: Double? = null
        set(value) {
            field = value
            invalidate()
        }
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
    private val blurs = HashMap<Int, BlurMaskFilter>()
    /** La foschia della cosa che si sta disegnando (0–1) e da che parte arriva il sole (+1 da destra). */
    private var haze = 0.0
    private var lit = 1f
    /** La focale adesso: cambia con lo zoom. */
    private var lens = move.mm
    /** Il prato due volte, a scale diverse, perché non si veda dove si ripete. */
    private val lawns = List(2) {
        BitmapShader(grass, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            // il prato lontano resta nitido senza sfarfallare; nei test (Robolectric) non c'è
            if (Build.VERSION.SDK_INT >= 34 && Build.FINGERPRINT != "robolectric") maxAnisotropy = 8
        }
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
    private fun cycle() = ((SystemClock.uptimeMillis() - start) % Moves.CYCLE) / Moves.CYCLE.toDouble()
    fun progress() = held ?: Moves.progress(cycle())

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val frame = w * 9 / 16
        val h = if (full) planHeight(w) + dp(GAP.toFloat()).toInt() + frame else frame
        setMeasuredDimension(w, resolveSize(h, heightSpec))
    }

    private fun planHeight(w: Int) = (w * 0.6f).toInt()

    override fun onDraw(canvas: Canvas) {
        val s = progress()
        lens = move.mmAt(s)
        val w = width.toFloat()
        if (full) {
            val top = planHeight(width).toFloat()
            val area = RectF(0f, 0f, w, top)
            when (move.diagram) {
                Diagram.TOP -> plan(canvas, area, s)
                Diagram.SIDE -> side(canvas, area, s)
                Diagram.BACK -> back(canvas, area, s)
            }
            frame(canvas, RectF(0f, top + dp(GAP.toFloat()), w, height.toFloat()), s)
        } else {
            frame(canvas, RectF(0f, 0f, w, height.toFloat()), s)
        }
        // si muove solo quando si vede
        if (held == null && getGlobalVisibleRect(seen)) postInvalidateOnAnimation()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!full) return false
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
        val now = held
        if (now == null) {
            held = progress()
        } else {
            // riparte da dove era fermo
            start = SystemClock.uptimeMillis() - (Moves.cycleAt(now) * Moves.CYCLE).toLong()
            held = null
        }
        return true
    }

    /**
     * Dove sta davvero la camera: a mano trema un po' (rotazioni piccole e lente, che lo SteadyShot non toglie tutte);
     * camminando va su e giù a ogni passo, anche col gimbal, che toglie solo le rotazioni.
     */
    private fun shaken(s: Double): Pose {
        val pose = move.pose(s)
        if (held != null) return pose
        val t = SystemClock.uptimeMillis() / 1000.0
        val walking = s > 0.0 && s < 1.0 && (move.pose((s + 0.01).coerceAtMost(1.0)).at - move.pose((s - 0.01).coerceAtLeast(0.0)).at).length() > 0.02
        val step = if (walking) sin(t * 2 * PI * 1.8) * (if (handheld) 0.018 else 0.008) else 0.0
        if (!handheld) return pose.copy(at = pose.at + P3(0.0, 0.0, step))
        val k = (if (walking) 1.6 else 1.0) * move.shake
        fun wave(a: Double, b: Double, c: Double) = (0.6 * sin(t * a + c) + 0.4 * sin(t * b + 2 * c)) * k
        return Pose(pose.at + P3(0.0, 0.0, step), pose.yaw + 0.0045 * wave(4.1, 9.7, 0.3), pose.pitch + 0.0040 * wave(5.3, 11.9, 1.7),
            pose.roll + 0.0055 * wave(3.1, 7.3, 2.9))
    }

    // ---- quello che vede la Sony

    private fun frame(canvas: Canvas, r: RectF, s: Double) {
        canvas.save()
        canvas.translate(r.left, r.top)
        val w = r.width().toDouble()
        val h = r.height().toDouble()
        path.reset()
        path.addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), if (full) dp(12f) else 0f, if (full) dp(12f) else 0f, Path.Direction.CW)
        canvas.clipPath(path)
        val pose = shaken(s)
        scene(canvas, pose, s, w, h)
        // il mosso: le rotazioni velocissime lasciano la scia
        if (move.blur) {
            val a = (s - 0.01).coerceAtLeast(0.0)
            val b = (s + 0.01).coerceAtMost(1.0)
            val from = move.pose(a)
            val to = move.pose(b)
            // gira, si inclina, rolla o zooma in fretta
            val speed = abs(to.yaw - from.yaw) + abs(to.pitch - from.pitch) + abs(to.roll - from.roll) + abs(ln(move.mmAt(b) / move.mmAt(a)))
            if (speed > 0.05) {
                for (i in 1..4) {
                    val layer = canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), 70)
                    val earlier = (s - i * 0.012).coerceAtLeast(0.0)
                    lens = move.mmAt(earlier)
                    scene(canvas, move.pose(earlier), earlier, w, h)
                    canvas.restoreToCount(layer)
                }
                lens = move.mmAt(s)
            }
        }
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
        if (full) {
            label(canvas, "COSA VEDE LA SONY · ${Math.round(lens)} mm · f/${aperture()}", dp(10f), dp(10f), dark = true)
            paint.color = 0x66000000
            canvas.drawRect(0f, h.toFloat() - dp(3f), w.toFloat(), h.toFloat(), paint)
            paint.color = CAMERA
            canvas.drawRect(0f, h.toFloat() - dp(3f), (w * s).toFloat(), h.toFloat(), paint)
        }
        canvas.restore()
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
        lit = if (Sight.SUN.dot(pose.right) > 0) 1f else -1f
        paint.style = Paint.Style.FILL
        paint.maskFilter = null
        // il cielo, più chiaro verso l'orizzonte, e il sole se è davanti
        paint.shader = LinearGradient(0f, horizon - hf * 0.9f, 0f, horizon, SKY_TOP, SKY_LOW, Shader.TileMode.CLAMP)
        canvas.drawRect(-big, -big, wf + big, horizon, paint)
        Sight.project(pose, pose.at + Sight.SUN * 1000.0, mm, w, h)?.let { sun ->
            val x = sun[0].toFloat()
            val y = sun[1].toFloat()
            paint.shader = RadialGradient(x, y, (w * 0.45).toFloat(), intArrayOf(0xCCFFF6DD.toInt(), 0x44FFE8B8, 0), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, (w * 0.45).toFloat(), paint)
            paint.shader = null
            paint.color = 0xFFFFFBEF.toInt()
            canvas.drawCircle(x, y, (w * 0.018).toFloat(), paint)
        }
        // il prato
        paint.shader = LinearGradient(0f, horizon, 0f, horizon + hf, GROUND_FAR, GROUND_NEAR, Shader.TileMode.CLAMP)
        canvas.drawRect(-big, horizon, wf + big, hf + big, paint)
        lawn(canvas, pose, w, h, big, horizon)
        paint.shader = null
        paint.alpha = 255
        for (t in Moves.ground) if (t.patch) patch(canvas, pose, t, w, h)
        // lontano il prato si perde nella foschia
        val ahead = P3(sin(pose.yaw), cos(pose.yaw))
        val far = Sight.project(pose, P3(pose.at.x, pose.at.y) + ahead * 70.0, mm, w, h)?.get(1)?.toFloat() ?: (horizon + hf * 0.3f)
        paint.shader = LinearGradient(0f, horizon, 0f, far.coerceIn(horizon + 4f, horizon + hf * 0.5f), alpha(GROUND_FAR, 0xE0), alpha(GROUND_FAR, 0), Shader.TileMode.CLAMP)
        canvas.drawRect(-big, horizon, wf + big, hf + big, paint)
        paint.shader = null
        if (full) for (t in Moves.ground) if (!t.patch) tuft(canvas, pose, t, f, w, h)

        target = move.subject(s)
        gaits = gaitsAt(s)
        val all = move.things(s)
        for (t in all) if (t.kind == Thing.Kind.ROAD) road(canvas, pose, t, w, h)
        // le cose solide si vedono anche col centro dietro la camera (l'auto su cui è montata)
        val things = all
            .mapNotNull { t ->
                val depth = Sight.local(pose, t.at).z
                if (depth > Sight.NEAR || corners(t)?.any { Sight.local(pose, it).z > Sight.NEAR } == true) t to depth else null
            }
            .sortedByDescending { it.second }
        // le ombre per terra, sotto tutto, tutte insieme perché dove si sovrappongono non diventino più scure
        shadows.reset()
        for ((t, depth) in things) if (depth < 90) shadow(pose, t, w, h)
        paint.color = SHADOW
        paint.maskFilter = if (full) blurOf(3f) else null
        canvas.drawPath(shadows, paint)
        paint.maskFilter = null
        val subject = things.firstOrNull { it.first == target }?.second ?: 3.0
        for ((t, depth) in things) {
            haze = if (t.kind == Thing.Kind.CLOUD) 0.15 else Sight.haze(depth)
            // la sfocatura: il fuoco è sul soggetto
            val soft = if (full && t.kind != Thing.Kind.CLOUD) (Sight.blur(mm, move.aperture, subject, depth, w) / 2).coerceAtMost(w * 0.02) else 0.0
            val filter = if (soft > 0.7) blurOf(soft.toFloat()) else null
            paint.maskFilter = filter
            stroke.maskFilter = filter
            thing(canvas, pose, t, depth, w, h)
            paint.maskFilter = null
            stroke.maskFilter = null
        }
        canvas.restore()
    }

    private fun blurOf(radius: Float): BlurMaskFilter {
        val key = (radius * 2).toInt().coerceAtLeast(1)
        return blurs.getOrPut(key) { BlurMaskFilter(key / 2f, BlurMaskFilter.Blur.NORMAL) }
    }

    private fun tint(c: Int) = mix(c, HAZE, haze)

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
        val x = p[0].toFloat()
        val y = p[1].toFloat()
        if (x < -size || x > w + size || y < -size || y > h + size * 2) return
        stroke.color = mix(if (t.tone > 0.5) 0xFF355E2A.toInt() else 0xFF6E9852.toInt(), GROUND_FAR, p[2] / 22)
        stroke.strokeWidth = max(1f, size * 0.12f)
        canvas.drawLine(x, y, x - size * 0.35f, y - size, stroke)
        canvas.drawLine(x, y, x + size * 0.05f, y - size * 1.2f, stroke)
        canvas.drawLine(x, y, x + size * 0.4f, y - size * 0.85f, stroke)
    }

    /**
     * Il prato vero: la texture stesa per terra con la prospettiva giusta. Quattro punti del terreno davanti alla camera
     * e dove cadono sull'immagine bastano per la trasformazione di tutto il piano.
     */
    private fun lawn(canvas: Canvas, pose: Pose, w: Double, h: Double, big: Float, horizon: Float) {
        val ahead = P3(sin(pose.yaw), cos(pose.yaw))
        val side = P3(cos(pose.yaw), -sin(pose.yaw))
        val foot = P3(pose.at.x, pose.at.y)
        for ((i, layer) in listOf(Triple(7.0, 0.0, 255), Triple(23.0, 0.7, 80)).withIndex()) {
            val (tile, turn, opacity) = layer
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
            if (!ok || !matrix.setPolyToPoly(src, 0, dst, 0, 4)) return
            lawns[i].setLocalMatrix(matrix)
            paint.shader = lawns[i]
            paint.color = 0xFF000000.toInt()
            paint.alpha = opacity
            paint.isFilterBitmap = true
            canvas.drawRect(-big, horizon + 0.5f, w.toFloat() + big, h.toFloat() + big, paint)
        }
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
            Thing.Kind.HOUSE -> block(t.width / 2, t.width * 0.42, 0.0) + block(t.width / 2, t.width * 0.42, t.height * 0.6) +
                listOf(b.p(0.0, -t.width * 0.42, t.height), b.p(0.0, t.width * 0.42, t.height))
            Thing.Kind.WALL -> block(t.width / 2, 0.14, 0.0) + block(t.width / 2, 0.14, t.height)
            Thing.Kind.COLUMN -> block(t.width * 0.65, t.width * 0.65, 0.0) + block(t.width * 0.65, t.width * 0.65, t.height)
            Thing.Kind.CAR -> block(0.9, 2.15, 0.0) + block(0.9, 2.15, 0.95) + block(0.8, 1.15, 1.45).map { it - b.front * 0.25 }
            else -> null
        }
    }

    /** L'ombra per terra, dalla parte opposta al sole: quella vera per case, muri e colonne, un'ombra morbida per il resto. */
    private fun shadow(pose: Pose, t: Thing, w: Double, h: Double) {
        if (t.kind == Thing.Kind.MOUNTAIN || t.kind == Thing.Kind.CLOUD || t.kind == Thing.Kind.ROAD) return
        val box = corners(t)
        if (box != null) {
            polygon(shadows, pose, hull(box.map { it - Sight.SUN * (it.z / Sight.SUN.z) }), w, h)
            return
        }
        val away = P3(-Sight.SUN.x, -Sight.SUN.y).let { it * (1 / it.length()) }
        val across = P3(-away.y, away.x)
        val long = t.height * 0.55
        val wide = max(t.width * 0.5, 0.15)
        val center = t.at + away * long
        polygon(shadows, pose, List(12) { i ->
            val a = i * PI / 6
            center + away * (cos(a) * long) + across * (sin(a) * wide)
        }, w, h)
    }

    /** Una casa vera, in 3D: muri, tetto di coppi che sporge, finestre con le persiane e la porta. */
    private fun house(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val a = t.width / 2
        val d = t.width * 0.42
        val eave = t.height * 0.6
        val ridge = t.height
        val tone = Math.floorMod((t.at.x * 3 + t.at.y * 7).toInt(), 4)
        val wall = intArrayOf(0xFFE4D6C0.toInt(), 0xFFE3C48F.toInt(), 0xFFE6C3AE.toInt(), 0xFFEDE8DE.toInt())[tone]
        val roof = if (tone % 2 == 0) 0xFFA4553E.toInt() else 0xFFB0644A.toInt()
        val detail = Sight.focal(lens, w) / depth * t.width > 14
        val front = listOf(b.p(-a, d, 0.0), b.p(a, d, 0.0), b.p(a, d, eave), b.p(0.0, d, ridge), b.p(-a, d, eave))
        val back = listOf(b.p(a, -d, 0.0), b.p(-a, -d, 0.0), b.p(-a, -d, eave), b.p(0.0, -d, ridge), b.p(a, -d, eave))
        val sill = min(1.1, eave * 0.36)
        val top = min(sill + 1.3, eave - 0.35)
        if (face(canvas, pose, front, b.front, wall, w, h) && detail) {
            val n = b.front
            val on = { x: Double, z: Double -> b.p(x, d + 0.02, z) }
            for (x in listOf(-0.55 * a, 0.55 * a)) window(canvas, pose, on, x, sill, top, n, w, h)
            panel(canvas, pose, on, -0.5, 0.5, 0.0, min(2.2, eave - 0.3), lighten(0xFF6B4632.toInt(), n), w, h)
        }
        if (face(canvas, pose, back, b.front * -1.0, wall, w, h) && detail)
            window(canvas, pose, { x: Double, z: Double -> b.p(-x, -d - 0.02, z) }, 0.0, sill, top, b.front * -1.0, w, h)
        for (k in listOf(1.0, -1.0)) {
            val n = b.side * k
            val sideWall = listOf(b.p(a * k, d * k, 0.0), b.p(a * k, -d * k, 0.0), b.p(a * k, -d * k, eave), b.p(a * k, d * k, eave))
            if (face(canvas, pose, sideWall, n, wall, w, h) && detail)
                window(canvas, pose, { x: Double, z: Double -> b.p((a + 0.02) * k, -x * k, z) }, 0.0, sill, top, n, w, h)
        }
        // il tetto, un po' più largo dei muri
        val oa = a * 1.1
        val od = d * 1.07
        val low = eave - (ridge - eave) * 0.1
        stroke.color = tint(scale(roof, 0.7))
        stroke.strokeWidth = max(0.8f, (Sight.focal(lens, w) / depth * 0.035).toFloat())
        for (k in listOf(1.0, -1.0)) {
            val n = (b.side * (k * (ridge - low)) + UP * oa).let { it * (1 / it.length()) }
            val plane = listOf(b.p(0.0, -od, ridge), b.p(0.0, od, ridge), b.p(oa * k, od, low), b.p(oa * k, -od, low))
            if (face(canvas, pose, if (k > 0) plane else plane.reversed(), n, roof, w, h) && detail) {
                // le file di coppi
                for (i in 1..5) {
                    val f = i / 6.0
                    line(canvas, pose, b.p(oa * k * f, -od, ridge - (ridge - low) * f), b.p(oa * k * f, od, ridge - (ridge - low) * f), w, h)
                }
            }
        }
    }

    /** Una finestra al centro [x] di una faccia: le persiane verdi aperte, la cornice chiara, il vetro che riflette il cielo. */
    private fun window(canvas: Canvas, pose: Pose, on: (Double, Double) -> P3, x: Double, z0: Double, z1: Double, normal: P3, w: Double, h: Double) {
        val half = 0.42
        panel(canvas, pose, on, x - half - 0.42, x - half, z0, z1, lighten(0xFF4E6B48.toInt(), normal), w, h)
        panel(canvas, pose, on, x + half, x + half + 0.42, z0, z1, lighten(0xFF4E6B48.toInt(), normal), w, h)
        panel(canvas, pose, on, x - half, x + half, z0 - 0.08, z1, lighten(0xFFF3EEE4.toInt(), normal), w, h)
        panel(canvas, pose, on, x - half + 0.08, x + half - 0.08, z0, z1 - 0.08, 0xFF2E4256.toInt(), w, h)
        panel(canvas, pose, on, x - half + 0.08, x + half - 0.08, z0 + (z1 - z0) * 0.55, z1 - 0.08, 0xFF7E99B2.toInt(), w, h)
    }

    /** Un pezzo di muro di mattoni, con le righe della malta. */
    private fun wall(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val a = t.width / 2
        val d = 0.14
        val brick = if (Math.floorMod((t.at.y * 2).toInt(), 2) == 0) 0xFFA0644A.toInt() else 0xFF99604A.toInt()
        box(canvas, pose, b, a, d, 0.0, t.height, brick, w, h)
        if (Sight.focal(lens, w) / depth * 0.12 < 3) return
        stroke.strokeWidth = max(1f, (Sight.focal(lens, w) / depth * 0.012).toFloat())
        val joints = paint.maskFilter == null && full
        for (k in listOf(1.0, -1.0)) {
            val n = b.front * k
            if (!faces(pose, b.p(0.0, d * k, 0.0), n)) continue
            stroke.color = tint(lighten(0xFFC9B8A6.toInt(), n))
            var z = 0.12
            var row = 0
            while (z < t.height) {
                line(canvas, pose, b.p(-a, (d + 0.005) * k, z), b.p(a, (d + 0.005) * k, z), w, h)
                if (joints) {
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
    }

    /** Un'auto: le ruote, la carrozzeria, l'abitacolo coi vetri scuri e il tetto, i fari davanti e i fanali dietro. */
    private fun car(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val body = if (t == target) 0xFFC9452F.toInt() else 0xFF5D7186.toInt()
        for (u in listOf(-0.79, 0.79)) for (v in listOf(-1.35, 1.35)) box(canvas, pose, Basis(b.p(u, v, 0.0), t.facing), 0.11, 0.33, 0.0, 0.64, 0xFF1C1F24.toInt(), w, h)
        box(canvas, pose, b, 0.9, 2.15, 0.3, 0.95, body, w, h)
        for ((v, color) in listOf(2.16 to 0xFFF4F0DC.toInt(), -2.16 to 0xFFB3262A.toInt())) {
            val n = b.front * Math.signum(v)
            if (!faces(pose, b.p(0.0, v, 0.6), n)) continue
            val on = { x: Double, z: Double -> b.p(x * Math.signum(v), v, z) }
            panel(canvas, pose, on, -0.82, -0.5, 0.66, 0.8, color, w, h)
            panel(canvas, pose, on, 0.5, 0.82, 0.66, 0.8, color, w, h)
        }
        val cabin = Basis(b.p(0.0, -0.25, 0.0), t.facing)
        box(canvas, pose, cabin, 0.8, 1.15, 0.95, 1.45, 0xFF2B3A4B.toInt(), w, h)
        face(canvas, pose, listOf(cabin.p(-0.8, -1.15, 1.45), cabin.p(0.8, -1.15, 1.45), cabin.p(0.8, 1.15, 1.45), cabin.p(-0.8, 1.15, 1.45)), UP, body, w, h)
    }

    /** Una strada per terra: l'asfalto e, vicino alla camera, la riga in mezzo a tratti. */
    private fun road(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val a = t.width / 2
        val d = t.height / 2
        haze = 0.0
        face.reset()
        if (polygon(face, pose, listOf(b.p(-a, -d, 0.005), b.p(a, -d, 0.005), b.p(a, d, 0.005), b.p(-a, d, 0.005)), w, h)) {
            paint.color = 0xFF4B4E54.toInt()
            canvas.drawPath(face, paint)
        }
        val here = (pose.at - t.at).dot(b.front)
        var v = Math.floor((here - 20) / 6) * 6
        while (v < min(d, here + 90)) {
            if (v > -d) panel(canvas, pose, { x: Double, z: Double -> b.p(x, z, 0.01) }, -0.07, 0.07, v, v + 3, 0xFFE9E4D2.toInt(), w, h)
            v += 6
        }
        for (x in listOf(-a + 0.25, a - 0.25)) panel(canvas, pose, { u: Double, z: Double -> b.p(u, z, 0.01) }, x - 0.06, x + 0.06,
            max(-d, here - 20), min(d, here + 120), 0xFFE9E4D2.toInt(), w, h)
    }

    /** Una colonna di pietra, con la base e il capitello. */
    private fun column(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val b = Basis(t.at, t.facing)
        val stone = 0xFFB3AEA4.toInt()
        val r = t.width / 2
        box(canvas, pose, b, r * 1.3, r * 1.3, 0.0, 0.25, scale(stone, 0.92), w, h)
        box(canvas, pose, b, r, r, 0.25, t.height - 0.3, stone, w, h)
        box(canvas, pose, b, r * 1.3, r * 1.3, t.height - 0.3, t.height, scale(stone, 1.04), w, h)
    }

    private fun thing(canvas: Canvas, pose: Pose, t: Thing, depth: Double, w: Double, h: Double) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        when (t.kind) {
            Thing.Kind.HOUSE -> return house(canvas, pose, t, depth, w, h)
            Thing.Kind.WALL -> return wall(canvas, pose, t, depth, w, h)
            Thing.Kind.COLUMN -> return column(canvas, pose, t, w, h)
            Thing.Kind.CAR -> return car(canvas, pose, t, w, h)
            Thing.Kind.ROAD -> return
            else -> {}
        }
        val base = Sight.project(pose, t.at, lens, w, h) ?: return
        val top = Sight.project(pose, t.at + P3(0.0, 0.0, t.height), lens, w, h) ?: return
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
                paint.maskFilter = blurOf(max(1.5f, half * 0.12f))
                paint.color = 0xD9FFFFFF.toInt()
                val cy = (by + ty) / 2
                for ((dx, dy, r) in listOf(Triple(-0.5f, 0.1f, 0.32f), Triple(-0.15f, -0.15f, 0.42f), Triple(0.25f, -0.05f, 0.36f), Triple(0.55f, 0.12f, 0.26f)))
                    canvas.drawOval(bx + dx * half * 2 - r * half, cy + dy * tall - r * tall, bx + dx * half * 2 + r * half, cy + dy * tall + r * tall * 0.8f, paint)
                paint.maskFilter = null
            }
            Thing.Kind.TREE -> {
                // il tronco, più stretto in alto
                paint.color = tint(0xFF5C4130.toInt())
                val trunk = max(1f, half * 0.13f)
                path.reset()
                path.moveTo(bx - trunk, by)
                path.lineTo((bx + tx) / 2 - trunk * 0.6f, by - tall * 0.55f)
                path.lineTo((bx + tx) / 2 + trunk * 0.6f, by - tall * 0.55f)
                path.lineTo(bx + trunk, by)
                path.close()
                canvas.drawPath(path, paint)
                // la chioma: tante palle, scure sotto e chiare dalla parte del sole
                // il vento muove un po' la chioma, ogni albero col suo tempo
                val wind = if (held == null) sin(SystemClock.uptimeMillis() / 1000.0 * 1.3 + t.at.x * 0.9 + t.at.y * 0.4).toFloat() * half * 0.04f else 0f
                val cx = tx + wind
                val cy = by - tall * 0.66f
                val blobs = listOf(
                    floatArrayOf(-0.45f, 0.12f, 0.55f), floatArrayOf(0.45f, 0.1f, 0.55f), floatArrayOf(0f, 0.2f, 0.6f),
                    floatArrayOf(-0.25f, -0.25f, 0.55f), floatArrayOf(0.25f, -0.3f, 0.55f), floatArrayOf(0f, -0.5f, 0.45f))
                paint.color = tint(0xFF24502F.toInt())
                for (b in blobs) canvas.drawCircle(cx + b[0] * half, cy + b[1] * tall * 0.4f, b[2] * half * 1.05f, paint)
                paint.color = tint(0xFF2F6B3B.toInt())
                for (b in blobs) canvas.drawCircle(cx + b[0] * half + lit * half * 0.08f, cy + b[1] * tall * 0.4f - half * 0.06f, b[2] * half * 0.88f, paint)
                paint.color = tint(0xFF4A8A4C.toInt())
                for (b in blobs.take(5)) canvas.drawCircle(cx + b[0] * half + lit * half * 0.2f, cy + b[1] * tall * 0.4f - half * 0.16f, b[2] * half * 0.45f, paint)
            }
            Thing.Kind.HOUSE, Thing.Kind.WALL, Thing.Kind.COLUMN, Thing.Kind.CAR, Thing.Kind.ROAD -> {}
            Thing.Kind.POLE -> {
                paint.color = tint(0xFF3B414C.toInt())
                canvas.drawRect(bx - max(1f, half), ty, bx + max(1f, half), by, paint)
                canvas.drawRect(tx - half * 3, ty, tx + half * 3, ty + max(2f, half * 1.6f), paint)
                paint.color = alpha(0xFFFFF3C8.toInt(), 0xCC)
                canvas.drawRect(tx - half * 2.4f, ty + max(2f, half * 1.6f), tx + half * 2.4f, ty + max(3f, half * 2.2f), paint)
            }
            Thing.Kind.BUSH -> {
                paint.color = tint(0xFF2E5E35.toInt())
                canvas.drawOval(bx - half, by - tall, bx + half, by + tall * 0.08f, paint)
                paint.color = tint(0xFF3F7A45.toInt())
                canvas.drawOval(bx - half * 0.8f + lit * half * 0.1f, by - tall * 0.98f, bx + half * 0.6f + lit * half * 0.1f, by - tall * 0.25f, paint)
                paint.color = tint(0xFF5A9654.toInt())
                canvas.drawOval(bx + lit * half * 0.25f - half * 0.3f, by - tall * 0.9f, bx + lit * half * 0.25f + half * 0.2f, by - tall * 0.55f, paint)
            }
            Thing.Kind.PLANT -> {
                stroke.strokeCap = Paint.Cap.ROUND
                for (i in -3..3) {
                    stroke.color = tint(if (i % 2 == 0) 0xFF3F7A3A.toInt() else 0xFF5B8F44.toInt())
                    stroke.strokeWidth = max(1f, half * 0.14f)
                    canvas.drawLine(bx + i * half * 0.18f, by, tx + i * half * 0.75f, ty + abs(i) * tall * 0.1f, stroke)
                }
                stroke.strokeCap = Paint.Cap.BUTT
            }
            Thing.Kind.SUBJECT, Thing.Kind.PERSON -> person(canvas, pose, t, w, h)
        }
    }

    /**
     * Una persona in 3D: anche, ginocchia, caviglie, spalle, gomiti e polsi messi secondo il passo, poi proiettati come
     * tutto il resto, così è giusta di faccia, di lato e dall'alto.
     *
     * Il passo è quello misurato negli studi sulla camminata: l'anca va da 25° avanti a 12° indietro; il ginocchio si
     * piega un po' quando il tallone tocca (15%), torna quasi dritto, poi si piega fino a 60° mentre la gamba passa
     * avanti (72%); la caviglia appoggia il piede, lascia salire il tallone e spinge con la punta (62%). Il bacino ruota
     * un po' a ogni passo e le spalle al contrario, il peso passa da un piede all'altro, il fianco della gamba in aria si
     * abbassa, le braccia vanno con la gamba opposta. Correndo: ginocchia più piegate, braccia a 90°, corpo in avanti.
     * Il corpo scende quanto serve perché il piede più basso tocchi terra: così sale e scende da solo a ogni passo.
     * Quanto è ampio il passo dipende dalla velocità ([Gait]): parte piano e si ferma piano. Da ferma respira appena.
     */
    private fun person(canvas: Canvas, pose: Pose, t: Thing, w: Double, h: Double) {
        val main = t.kind == Thing.Kind.SUBJECT
        val k = t.height / 1.75
        val ahead = P3(sin(t.facing), cos(t.facing))
        val right = P3(cos(t.facing), -sin(t.facing))
        val f = Sight.focal(lens, w)
        val gait = gaits[t] ?: Gait(if (t.walking) 1.0 else 0.0, false, 1.45 * k)
        val amount = gait.amount
        val run = gait.running
        val walked = t.at.dot(ahead) / gait.stride
        val left = walked - Math.floor(walked)
        val time = if (held == null) SystemClock.uptimeMillis() / 1000.0 else 0.0
        fun deg(d: Double) = Math.toRadians(d)

        // gli angoli di una gamba alla fase p (0: il tallone tocca terra), mescolati fra fermo e in cammino
        fun hipAt(p: Double) = amount * if (run) 12 + 30 * cos(2 * PI * (p - 0.9)) else 6.5 + 18.5 * cos(2 * PI * (p - 0.96))
        fun kneeAt(p: Double) = 4 + amount * ((if (run) 22 + 18 * bump(p, 0.15, 0.07) + 85 * bump(p, 0.68, 0.12)
            else 5 + 13 * bump(p, 0.15, 0.06) + 57 * bump(p, 0.72, 0.085)) - 4)
        fun ankleAt(p: Double) = 4 + amount * ((if (run) 8 * bump(p, 0.12, 0.06) - 25 * bump(p, 0.38, 0.06)
            else -7 * bump(p, 0.07, 0.035) + 9 * bump(p, 0.42, 0.09) - 20 * bump(p, 0.62, 0.045) + 3 * bump(p, 0.85, 0.07)) - 4)
        val phases = doubleArrayOf(left, (left + 0.5) % 1.0)

        // il bacino gira e si sposta sul piede a terra, le spalle girano al contrario, il busto si piega in avanti
        val pelvisTurn = -amount * (if (run) 0.1 else 0.07) * cos(2 * PI * (left - 0.96))
        val shouldersTurn = -0.8 * pelvisTurn
        val sway = -amount * (if (run) 0.01 else 0.022) * cos(2 * PI * (left - 0.3)) +
            (1 - min(1.0, amount * 4)) * 0.008 * sin(time * 0.5 + t.at.x * 1.3)
        val lean = amount * if (run) 0.14 else 0.04
        val breath = (1 - min(1.0, amount * 4)) * 0.004 * sin(time * 1.6 + t.at.y)
        fun turn(p: P3, a: Double) = P3(p.x * cos(a) + p.y * sin(a), -p.x * sin(a) + p.y * cos(a), p.z)
        /** Un punto del busto: girato come il bacino in basso e come le spalle in alto, spostato e piegato. */
        fun torso(p: P3): P3 {
            val q = turn(p, pelvisTurn + (shouldersTurn - pelvisTurn) * ((p.z - 0.95) / 0.45).coerceIn(0.0, 1.0))
            val up = max(0.0, q.z - 0.93)
            return P3(q.x + sway, q.y + up * sin(lean), 0.93 + up * cos(lean) + min(0.0, q.z - 0.93) + if (q.z > 1.2) breath else 0.0)
        }
        fun dir(angle: Double, length: Double) = P3(0.0, sin(angle) * length, -cos(angle) * length)

        // le giunture, nelle coordinate della persona: x alla sua destra, y davanti, z in su (in metri, per 1,75 m)
        class Leg(val hip: P3, val knee: P3, val ankle: P3, val heel: P3, val toe: P3)
        class Arm(val shoulder: P3, val elbow: P3, val wrist: P3, val hand: P3)
        val legs = listOf(-1.0, 1.0).mapIndexed { i, side ->
            val p = phases[i]
            val hipA = deg(hipAt(p))
            val shin = hipA - deg(kneeAt(p))
            val foot = shin + deg(ankleAt(p))
            // il fianco della gamba in aria scende un po'
            val hip = torso(P3(side * 0.085, 0.0, 0.93)) + P3(0.0, 0.0, -0.02 * amount * bump(p, 0.75, 0.12))
            val knee = hip + dir(hipA, 0.43)
            val ankle = knee + dir(shin, 0.43)
            val forward = P3(0.0, cos(foot), sin(foot))
            val sole = ankle + dir(foot, 0.07)
            Leg(hip, knee, ankle, sole + forward * -0.06, sole + forward * 0.17)
        }
        val drop = -legs.minOf { min(it.heel.z, it.toe.z) }
        val arms = listOf(-1.0, 1.0).mapIndexed { i, side ->
            // il braccio va con la gamba opposta
            val other = hipAt(phases[1 - i])
            val swing = deg(if (run) 3 + amount * 0.9 * (other - 12) else 2 + amount * 0.75 * (other - 6.5))
            // a riposo il gomito è appena piegato e la mano sta di fianco alla coscia, a metà; il braccio sfiora la vita
            val bend = deg(16 + amount * (if (run) 70 + 0.3 * Math.toDegrees(swing) else 8 + 0.8 * max(0.0, Math.toDegrees(swing))))
            val shoulder = torso(P3(side * 0.172, -0.01, 1.405))
            val elbow = shoulder + turn(dir(swing + lean, 0.3) + P3(side * 0.022, 0.0, 0.0), shouldersTurn)
            val wrist = elbow + turn(dir(swing + bend + lean, 0.255) + P3(side * -0.004, 0.0, 0.0), shouldersTurn)
            Arm(shoulder, elbow, wrist, wrist + turn(dir(swing + bend * 0.85 + lean, 0.17) + P3(side * -0.008, 0.0, 0.0), shouldersTurn))
        }
        fun world(p: P3) = t.at + right * (p.x * k) + ahead * (p.y * k) + P3(0.0, 0.0, (p.z + drop) * k)
        fun at(p: P3) = Sight.project(pose, world(p), lens, w, h)
        fun depth(p: P3) = Sight.local(pose, world(p)).z

        val chest = at(torso(P3(0.0, 0.0, 1.25))) ?: return
        if (f * k / chest[2] * 1.75 < 2) return
        val shirt = tint(if (main) 0xFFD9573C.toInt() else 0xFF6F7B8C.toInt())
        val trousers = tint(if (main) 0xFF27344A.toInt() else 0xFF3A3F47.toInt())
        val skin = tint(0xFFE2B596.toInt())
        val shoes = tint(0xFF1C1F24.toInt())
        // per la luce sul busto: da che parte sta la camera
        val seen = pose.at - t.at

        // un tubo fra due giunture che si assottiglia (largo [ta] in cima e [tb] in fondo), con un filo più chiaro dalla
        // parte del sole perché sembri tondo
        fun limb(a: P3, b: P3, ta: Double, tb: Double, color: Int) {
            val p = at(a) ?: return
            val q = at(b) ?: return
            val wa = (ta * f * k / p[2]).toFloat()
            val wb = (tb * f * k / q[2]).toFloat()
            tube(canvas, p[0].toFloat(), p[1].toFloat(), q[0].toFloat(), q[1].toFloat(), max(0.5f, wa / 2), max(0.5f, wb / 2), color)
            if (max(wa, wb) > 4f) {
                val off = 0.22f * lit
                tube(canvas, p[0].toFloat() + wa * off, p[1].toFloat(), q[0].toFloat() + wb * off, q[1].toFloat(), wa * 0.16f, wb * 0.16f, scale(color, 1.16))
            }
        }
        fun leg(l: Leg) {
            limb(l.hip, l.knee, 0.165, 0.11, trousers)
            limb(l.knee, l.ankle, 0.11, 0.085, trousers)
            // la scarpa: dal tallone alla punta, un po' sopra la suola
            val lift = P3(0.0, 0.0, 0.035)
            limb(l.heel + lift, l.toe + lift, 0.09, 0.08, shoes)
        }
        // la manica corta fino a metà del braccio, poi il braccio, l'avambraccio e la mano, sempre più sottili
        fun arm(a: Arm) {
            val top = a.shoulder + (a.elbow - a.shoulder) * 0.1
            val sleeve = a.shoulder + (a.elbow - a.shoulder) * 0.52
            limb(sleeve, a.elbow, 0.086, 0.074, skin)
            limb(a.elbow, a.wrist, 0.074, 0.054, skin)
            limb(a.wrist, a.hand, 0.074, 0.05, scale(skin, 0.95))
            limb(top, sleeve, 0.118, 0.104, shirt)
        }
        // busto e bacino: il contorno di sezioni ovali (altezza, mezza larghezza, mezza profondità)
        fun trunk(sections: List<Triple<Double, Double, Double>>, color: Int) {
            val points = ArrayList<P3>()
            for ((z, half, deep) in sections) for (i in 0 until 12) {
                val a = i * PI / 6
                val p = at(torso(P3(cos(a) * half, sin(a) * deep, z))) ?: return
                points.add(P3(p[0], p[1]))
            }
            val outline = hull(points)
            path.reset()
            outline.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x.toFloat(), p.y.toFloat()) else path.lineTo(p.x.toFloat(), p.y.toFloat()) }
            path.close()
            // la luce: il fianco al sole più chiaro, quello in ombra più scuro
            val l = at(torso(P3(-0.2, 0.0, sections[0].first)))
            val r = at(torso(P3(0.2, 0.0, sections[0].first)))
            val facingSun = lighten(color, (if (ahead.dot(seen) > 0) ahead else ahead * -1.0))
            if (l != null && r != null && abs(r[0] - l[0]) > 1) {
                paint.shader = LinearGradient(l[0].toFloat(), l[1].toFloat(), r[0].toFloat(), r[1].toFloat(),
                    intArrayOf(lighten(color, right * -1.0), facingSun, lighten(color, right)), null, Shader.TileMode.CLAMP)
            } else paint.color = facingSun
            canvas.drawPath(path, paint)
            paint.shader = null
        }

        val body = depth(torso(P3(0.0, 0.0, 1.2)))
        val (behind, before) = arms.partition { depth(it.elbow) > body }
        behind.forEach { arm(it) }
        legs.sortedByDescending { depth(it.knee) }.forEach { leg(it) }
        trunk(listOf(Triple(0.8, 0.12, 0.09), Triple(0.97, 0.16, 0.11), Triple(1.05, 0.155, 0.1)), trousers)
        // il collo prima della maglietta: il girocollo lo copre in fondo
        limb(torso(P3(0.0, -0.005, 1.43)), torso(P3(0.0, 0.0, 1.54)), 0.11, 0.1, scale(skin, 0.9))
        trunk(listOf(Triple(1.0, 0.165, 0.11), Triple(1.12, 0.155, 0.1), Triple(1.28, 0.18, 0.12), Triple(1.36, 0.2, 0.11), Triple(1.43, 0.17, 0.09), Triple(1.475, 0.08, 0.06)), shirt)
        // la testa resta quasi dritta mentre le spalle girano; i capelli cambiano da persona a persona
        val hairs = intArrayOf(0xFF3B2A21.toInt(), 0xFF1E1A18.toInt(), 0xFF6B4A32.toInt(), 0xFF8C8680.toInt(), 0xFF2C211B.toInt())
        val hair = if (main) hairs[0] else hairs[1 + abs((t.height * 997).toInt() + (t.width * 131).toInt()) % 4]
        head(canvas, pose, torso(P3(0.0, 0.0, 1.615)), shouldersTurn * 0.3, { world(it) }, (0.119 * f * k / chest[2]).toFloat(), hair, w, h)
        before.forEach { arm(it) }
    }

    /** Una campana che si ripete a ogni passo: le curve della camminata sono fatte di queste. */
    private fun bump(p: Double, mu: Double, sigma: Double): Double {
        var d = p - mu
        d -= Math.rint(d)
        return exp(-d * d / (2 * sigma * sigma))
    }

    /** Come cammina una persona adesso: quanto (0 ferma, 1 il passo pieno), se corre, e quanti metri fa ogni due passi. */
    private class Gait(val amount: Double, val running: Boolean, val stride: Double)
    private var gaits: Map<Thing, Gait> = emptyMap()

    /** Chi si muove nel movimento: il soggetto (-1) e le persone di [Move.crowd], per posto nell'elenco. */
    private fun walker(i: Int, s: Double): Thing? = if (i < 0) move.subject(s) else move.crowd(s).getOrNull(i)

    /** Quanta strada fa [i] fra due punti del movimento. */
    private fun walked(i: Int, a: Double, b: Double): Double {
        val from = walker(i, a) ?: return 0.0
        val to = walker(i, b) ?: return 0.0
        return (to.at - from.at).length()
    }

    /** Il disegno va al massimo a questa velocità (parte del movimento al secondo). */
    private val fastest by lazy { (0 until 1000).maxOf { Moves.progress((it + 1) / 1000.0) - Moves.progress(it / 1000.0) } * 1000 / (Moves.CYCLE / 1000.0) }

    /** La velocità più alta di ognuno (m/s): decide se cammina o corre, e la lunghezza del passo. */
    private val tops: Map<Int, Double> by lazy {
        (listOf(-1) + move.crowd(0.0).indices).associateWith { i -> (0 until 50).maxOf { walked(i, it / 50.0, (it + 1) / 50.0) * 50 }.coerceAtMost(15.0) * fastest }
    }

    /** Il passo di ognuno a [s]: dalla velocità vera adesso, che sale alla partenza e scende all'arrivo. */
    private fun gaitsAt(s: Double): Map<Thing, Gait> {
        val now = ((SystemClock.uptimeMillis() - start) % Moves.CYCLE) / Moves.CYCLE.toDouble()
        val rate = if (held != null) null else (Moves.progress(now + 0.002) - Moves.progress(now - 0.002)) / 0.004 / (Moves.CYCLE / 1000.0)
        val result = HashMap<Thing, Gait>()
        for ((i, top) in tops) {
            val who = walker(i, s) ?: continue
            val running = top > 3.4
            val nominal = if (running) 4.0 else 1.4
            val a = (s - 0.004).coerceAtLeast(0.0)
            val b = (s + 0.004).coerceAtMost(1.0)
            val amount = when {
                !who.walking -> 0.0
                rate == null -> 1.0
                else -> (walked(i, a, b) / (b - a) * rate / nominal).coerceIn(0.0, 1.1)
            }
            val stride = (if (running) (top * 0.42).coerceIn(2.0, 3.2) else (top * 0.65).coerceIn(1.25, 1.7)) * who.height / 1.75
            result[who] = Gait(amount, running, stride)
        }
        return result
    }

    /** Un tubo da (ax, ay) a (bx, by), largo [ra] in cima e [rb] in fondo (metà della larghezza), con le punte tonde. */
    private fun tube(canvas: Canvas, ax: Float, ay: Float, bx: Float, by: Float, ra: Float, rb: Float, color: Int) {
        paint.color = color
        val dx = bx - ax
        val dy = by - ay
        val len = kotlin.math.hypot(dx, dy)
        if (len > 0.01f) {
            val nx = -dy / len
            val ny = dx / len
            path.reset()
            path.moveTo(ax + nx * ra, ay + ny * ra)
            path.lineTo(bx + nx * rb, by + ny * rb)
            path.lineTo(bx - nx * rb, by - ny * rb)
            path.lineTo(ax - nx * ra, ay - ny * ra)
            path.close()
            canvas.drawPath(path, paint)
        }
        canvas.drawCircle(ax, ay, ra, paint)
        canvas.drawCircle(bx, by, rb, paint)
    }

    /**
     * La testa in 3D, attorno a [center] (nelle coordinate della persona, che [world] porta nella scena) e girata di [turned]:
     * un uovo più stretto alla mascella e sotto la nuca, fatto di tante facce piccole. Ognuna è pelle o capelli (un po' più
     * fuori, scendono dietro fino alla nuca), prende la luce secondo dove guarda e si disegna dalla più lontana. Poi le
     * orecchie, le ciocche, e dove si vedono gli occhi, le sopracciglia, il naso e la bocca: girando attorno alla persona
     * tutto cambia piano, senza scatti. [size] è mezza altezza della testa in pixel: da lontano basta meno.
     */
    private fun head(canvas: Canvas, pose: Pose, center: P3, turned: Double, world: (P3) -> P3, size: Float, hairColor: Int, w: Double, h: Double) {
        val hx = P3(cos(turned), -sin(turned))
        val hy = P3(sin(turned), cos(turned))
        fun project(p: P3) = Sight.project(pose, p, lens, w, h)
        val skin = tint(0xFFE3B598.toInt())
        val hair = tint(hairColor)
        val middle = world(center)
        if (size < 3.5f) {
            val c = project(middle) ?: return
            val x = c[0].toFloat()
            val y = c[1].toFloat()
            paint.color = skin
            canvas.drawOval(x - size * 0.68f, y - size, x + size * 0.68f, y + size, paint)
            paint.color = hair
            canvas.drawOval(x - size * 0.72f, y - size * 1.06f, x + size * 0.72f, y - size * 0.15f, paint)
            return
        }
        val camera = pose.at

        // un punto della testa a latitudine u e longitudine v (0 davanti, in su e verso la sua destra), [grow] volte più fuori
        fun surface(u: Double, v: Double, grow: Double = 1.0): P3 {
            val sx = cos(u) * sin(v)
            val sy = cos(u) * cos(v)
            val sz = sin(u)
            var x = sx * 0.077
            var y = sy * 0.097
            if (sz < 0) {
                x *= 1 - 0.2 * sz * sz
                // dietro, sotto la nuca, rientra verso il collo
                if (sy < 0) y *= 1 - 0.75 * sz * sz
            }
            return center + hx * (x * grow) + hy * (y * grow + 0.01) + P3(0.0, 0.0, sz * 0.117 * grow)
        }
        // dove cominciano i capelli (la latitudine) girando dal davanti (0°) al dietro (180°): la fronte, la tempia, la
        // basetta davanti all'orecchio, sopra l'orecchio, dietro l'orecchio e giù fino alla nuca
        fun hairline(v: Double): Double {
            val a = Math.toDegrees(abs(Math.IEEEremainder(v, 2 * PI)))
            val i = (1 until HAIRLINE.size).first { HAIRLINE[it].first >= a || it == HAIRLINE.size - 1 }
            val (a0, h0) = HAIRLINE[i - 1]
            val (a1, h1) = HAIRLINE[i]
            return kotlin.math.asin(h0 + (h1 - h0) * ((a - a0) / (a1 - a0)).coerceIn(0.0, 1.0))
        }
        fun hairy(u: Double, v: Double) = u > hairline(v)
        fun unit(p: P3) = p * (1 / max(1e-9, p.length()))
        /** Una direzione della persona, nella scena. */
        fun towards(d: P3) = unit(world(center + d) - middle)
        fun facing(p: P3, normal: P3) = normal.dot(unit(camera - p))

        class Face(val points: List<DoubleArray>, val color: Int, val depth: Double)
        val faces = ArrayList<Face>()
        // le facce in colonne attorno alla testa; in ogni colonna la pelle sotto e i capelli sopra, divisi proprio
        // all'attaccatura perché non venga a scalini. I capelli partono appena staccati e poi prendono il loro spessore
        val (skinRows, hairRows, cols) = when {
            size < 12f || paint.maskFilter != null -> Triple(5, 4, 12)
            size < 30f -> Triple(8, 6, 22)
            else -> Triple(12, 9, 32)
        }
        for (j in 0 until cols) for (part in 0..1) {
            val v0 = 2 * PI * j / cols
            val v1 = 2 * PI * (j + 1) / cols
            val hairs = part == 1
            val rows = if (hairs) hairRows else skinRows
            fun u(v: Double, r: Int) = if (hairs) hairline(v) + (PI / 2 - hairline(v)) * r / rows else -PI / 2 + (hairline(v) + PI / 2) * r / rows
            fun grow(r: Int) = if (hairs) 1.0 + 0.07 * min(1.0, 0.3 + 4.0 * r / rows) else 1.0
            for (i in 0 until rows) {
                val corners = listOf(surface(u(v0, i), v0, grow(i)), surface(u(v1, i), v1, grow(i)), surface(u(v1, i + 1), v1, grow(i + 1)), surface(u(v0, i + 1), v0, grow(i + 1))).map(world)
                val mid = (corners[0] + corners[1] + corners[2] + corners[3]) * 0.25
                val a = corners[2] - corners[0]
                val b = corners[3] - corners[1]
                var n = unit(P3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x))
                if (n.dot(mid - middle) < 0) n = n * -1.0
                val color = if (hairs) scale(hair, 0.9 + 0.2 * (((i * 7349 + j * 1931) xor (i * j * 31)) and 255) / 255.0) else skin
                // tutte, anche quelle dietro: dove i capelli fanno uno scalino sulla pelle, si vede il loro spessore
                faces.add(Face(corners.map { project(it) ?: return }, shade(color, n), Sight.local(pose, mid).z))
            }
        }
        // le orecchie: piatte, sui lati, il bordo dietro un po' staccato. Quella girata verso la camera sopra la testa,
        // l'altra sotto (se ne vede solo quello che sporge)
        val ears = listOf(-1.0, 1.0).map { side ->
            val c = surface(-0.1, side * PI / 2) + hx * (side * 0.003)
            fun ring(k: Double, forward: Double): List<DoubleArray>? = (0 until 10).map { i ->
                val a = 2 * PI * i / 10
                project(world(c + hy * (k * 0.02 * cos(a) - 0.006 + forward) + P3(0.0, 0.0, k * 0.03 * sin(a)) + hx * (side * 0.006 * (1 - cos(a))))) ?: return null
            }
            val normal = towards(hx * side + hy * -0.3)
            Face(ring(1.0, 0.0) ?: return, shade(scale(skin, 0.95), normal), facing(world(c), towards(hx * side))) to
                Face(ring(0.5, 0.004) ?: return, shade(scale(skin, 0.74), normal), 0.0)
        }
        fun draw(face: Face) {
            path.reset()
            face.points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p[0].toFloat(), p[1].toFloat()) else path.lineTo(p[0].toFloat(), p[1].toFloat()) }
            path.close()
            paint.color = face.color
            canvas.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeWidth = 1f
        ears.filter { it.first.depth < 0 }.forEach { draw(it.first) }
        faces.sortedByDescending { it.depth }.forEach { draw(it) }
        // davanti, con l'incavo più scuro dentro, così si stacca dalla pelle
        for ((ear, hollow) in ears) if (ear.depth >= 0) {
            draw(ear)
            if (ear.depth > 0.25 && size > 8f) {
                draw(hollow)
                stroke.color = scale(ear.color, 0.8)
                stroke.strokeWidth = max(1f, size * 0.03f)
                path.reset()
                ear.points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p[0].toFloat(), p[1].toFloat()) else path.lineTo(p[0].toFloat(), p[1].toFloat()) }
                path.close()
                canvas.drawPath(path, stroke)
            }
        }
        paint.style = Paint.Style.FILL
        if (size < 6f || paint.maskFilter != null) return

        fun at(u: Double, v: Double, out: Double = 0.0) = project(world(surface(u, v) + hy * out))
        /** Quanto un punto della faccia guarda la camera (1 dritto, 0 di taglio, meno di 0 dall'altra parte). */
        fun seen(u: Double, v: Double): Double {
            val p = surface(u, v)
            return facing(world(p), unit(world(p) - middle))
        }
        fun x(p: DoubleArray) = p[0].toFloat()
        fun y(p: DoubleArray) = p[1].toFloat()
        val line = max(1f, size * 0.04f)
        stroke.strokeCap = Paint.Cap.ROUND

        // le ciocche: righe un po' più scure che scendono dalla cima della testa, dove si vedono
        if (size > 10f) {
            stroke.strokeWidth = max(1f, size * 0.025f)
            for (j in 0 until 16) {
                val v = 2 * PI * j / 16 + 0.1
                var last: DoubleArray? = null
                var u = 1.35
                while (u > -1.0 && hairy(u - 0.05, v)) {
                    val p = world(surface(u, v + 0.08 * (1.35 - u), 1.075))
                    val q = if (facing(p, unit(p - middle)) > 0.08) project(p) else null
                    if (last != null && q != null) {
                        stroke.color = shade(scale(hair, 0.78), unit(p - middle))
                        canvas.drawLine(x(last), y(last), x(q), y(q), stroke)
                    }
                    last = q
                    u -= 0.22
                }
            }
        }

        // gli occhi: il bianco a mandorla, l'iride e la pupilla dentro, la palpebra sopra; poi le sopracciglia
        for (side in listOf(-1.0, 1.0)) {
            val v0 = side * 0.45
            val u0 = 0.02
            val look = seen(u0, v0)
            if (look < 0.12) continue
            val fade = ((look - 0.12) / 0.25).coerceIn(0.0, 1.0)
            val inner = at(u0, v0 - side * 0.16) ?: continue
            val outer = at(u0 + 0.015, v0 + side * 0.17) ?: continue
            val top = at(u0 + 0.075, v0) ?: continue
            val bottom = at(u0 - 0.06, v0) ?: continue
            val eye = Path().apply {
                moveTo(x(inner), y(inner))
                quadTo(x(top), y(top), x(outer), y(outer))
                quadTo(x(bottom), y(bottom), x(inner), y(inner))
                close()
            }
            paint.color = alpha(tint(0xFFEFEAE4.toInt()), (255 * fade).toInt())
            canvas.drawPath(eye, paint)
            val iris = at(u0, v0, 0.004)
            if (iris != null) {
                val r = (0.36 * kotlin.math.hypot(top[0] - bottom[0], top[1] - bottom[1])).toFloat()
                canvas.save()
                canvas.clipPath(eye)
                paint.color = alpha(tint(0xFF5A4632.toInt()), (255 * fade).toInt())
                canvas.drawCircle(x(iris), y(iris), r, paint)
                paint.color = alpha(0xFF141110.toInt(), (255 * fade).toInt())
                canvas.drawCircle(x(iris), y(iris), r * 0.45f, paint)
                canvas.restore()
            }
            stroke.color = alpha(scale(skin, 0.45), (255 * fade).toInt())
            stroke.strokeWidth = line
            canvas.drawPath(Path().apply { moveTo(x(inner), y(inner)); quadTo(x(top), y(top), x(outer), y(outer)) }, stroke)
            val b1 = at(u0 + 0.19, v0 - side * 0.17)
            val bm = at(u0 + 0.24, v0 + side * 0.02)
            val b2 = at(u0 + 0.18, v0 + side * 0.22)
            if (b1 != null && bm != null && b2 != null) {
                stroke.color = alpha(scale(hair, 0.9), (255 * fade).toInt())
                stroke.strokeWidth = max(1f, size * 0.065f)
                canvas.drawPath(Path().apply { moveTo(x(b1), y(b1)); quadTo(x(bm), y(bm), x(b2), y(b2)) }, stroke)
            }
        }

        // il naso: due facce dalla radice alla punta, illuminate ognuna dalla sua parte, e sotto l'ombra delle narici.
        // Sporge: di profilo esce dalla linea della faccia
        if (seen(-0.3, 0.0) > -0.15) {
            val bridge = world(surface(0.02, 0.0) + hy * 0.004)
            val tip = world(surface(-0.36, 0.0) + hy * 0.03)
            val base = world(surface(-0.46, 0.0) + hy * 0.012)
            val wings = listOf(-1.0, 1.0).map { side -> side to world(surface(-0.43, side * 0.15) + hy * 0.008) }
            for ((side, wing) in wings.sortedByDescending { Sight.local(pose, it.second).z }) {
                val color = shade(skin, towards(hy * 0.6 + hx * (side * 0.8)))
                val a = project(bridge) ?: continue
                val b = project(tip) ?: continue
                val c = project(wing) ?: continue
                val d = project(base) ?: continue
                paint.color = color
                path.reset()
                path.moveTo(x(a), y(a))
                path.lineTo(x(b), y(b))
                path.lineTo(x(d), y(d))
                path.lineTo(x(c), y(c))
                path.close()
                canvas.drawPath(path, paint)
            }
            val l = project(wings[0].second)
            val r = project(wings[1].second)
            val d = project(base)
            val b = project(tip)
            if (l != null && r != null && d != null && b != null) {
                paint.color = scale(skin, 0.7)
                path.reset()
                path.moveTo(x(l), y(l))
                path.lineTo(x(b), y(b))
                path.lineTo(x(r), y(r))
                path.lineTo(x(d), y(d))
                path.close()
                canvas.drawPath(path, paint)
            }
        }

        // la bocca: le labbra, e la riga in mezzo un po' più scura
        val mouth = seen(-0.6, 0.0)
        if (mouth > 0.05) {
            val fade = ((mouth - 0.05) / 0.25).coerceIn(0.0, 1.0)
            val l = at(-0.6, -0.27)
            val r = at(-0.6, 0.27)
            val up = at(-0.5, 0.0, 0.012)
            val down = at(-0.74, 0.0, 0.01)
            val mid = at(-0.6, 0.0, 0.012)
            if (l != null && r != null && up != null && down != null && mid != null) {
                paint.color = alpha(tint(0xFFB46E66.toInt()), (255 * fade).toInt())
                canvas.drawPath(Path().apply {
                    moveTo(x(l), y(l))
                    quadTo(x(up), y(up), x(r), y(r))
                    quadTo(x(down), y(down), x(l), y(l))
                    close()
                }, paint)
                stroke.color = alpha(tint(0xFF6E3A34.toInt()), (255 * fade).toInt())
                stroke.strokeWidth = max(1f, size * 0.03f)
                canvas.drawPath(Path().apply { moveTo(x(l), y(l)); quadTo(x(mid), y(mid), x(r), y(r)) }, stroke)
            }
        }
        stroke.strokeCap = Paint.Cap.BUTT
    }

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
        for (t in Moves.world + move.extras) {
            if (t.at.x < minX - 3 || t.at.x > maxX + 3 || t.at.y < minY - 3 || t.at.y > maxY + 3) continue
            val x = sx(t.at.x)
            val y = sy(t.at.y)
            val half = (t.width / 2).toFloat() * m
            when (t.kind) {
                Thing.Kind.TREE -> { paint.color = 0xCC2C6E49.toInt(); canvas.drawCircle(x, y, half, paint) }
                Thing.Kind.BUSH, Thing.Kind.PLANT -> { paint.color = 0xCC3E7A45.toInt(); canvas.drawCircle(x, y, max(half, dp(3f)), paint) }
                Thing.Kind.COLUMN -> { paint.color = 0xFF8A93A3.toInt(); canvas.drawRect(x - half, y - half, x + half, y + half, paint) }
                Thing.Kind.WALL, Thing.Kind.ROAD, Thing.Kind.CAR -> {
                    // lungo il suo lato, girato secondo facing
                    val along = if (t.kind == Thing.Kind.ROAD) P3(sin(t.facing), cos(t.facing)) * (t.height / 2) else P3(cos(t.facing), -sin(t.facing)) * (t.width / 2)
                    val car = t.kind == Thing.Kind.CAR
                    stroke.color = when (t.kind) { Thing.Kind.ROAD -> 0xFF3A3E46.toInt(); Thing.Kind.CAR -> 0xFF8A93A3.toInt(); else -> 0xFFA0644A.toInt() }
                    stroke.strokeWidth = if (t.kind == Thing.Kind.ROAD) (t.width * k).toFloat() else dp(6f)
                    val tip = if (car) P3(sin(t.facing), cos(t.facing)) * 2.1 else along
                    canvas.drawLine(sx(t.at.x - tip.x), sy(t.at.y - tip.y), sx(t.at.x + tip.x), sy(t.at.y + tip.y), stroke)
                }
                Thing.Kind.POLE -> { paint.color = 0xFF8A93A3.toInt(); canvas.drawCircle(x, y, dp(2.5f), paint) }
                Thing.Kind.HOUSE -> { paint.color = 0xFFB9A98F.toInt(); canvas.drawRect(x - half, y - half * 0.7f, x + half, y + half * 0.7f, paint) }
                Thing.Kind.PERSON -> { paint.color = 0xFF8A96A6.toInt(); canvas.drawCircle(x, y, dp(5.5f), paint) }
                else -> {}
            }
        }

        // il percorso del soggetto, se cammina, e quello della Sony
        if (move.subject(0.0).at != move.subject(1.0).at) trail(canvas, { sx(move.subject(it).at.x) }, { sy(move.subject(it).at.y) }, SUBJECT)
        if (move.pose(0.0).at != move.pose(1.0).at || move.id == "orbit") trail(canvas, { sx(move.pose(it).at.x) }, { sy(move.pose(it).at.y) }, CAMERA)

        // la Sony alla partenza, chiara, e adesso col suo campo visivo
        val first = move.pose(0.0)
        planCamera(canvas, sx(first.at.x), sy(first.at.y), first.yaw, m, 0.3f)
        val subject = move.subject(s)
        val now = move.pose(s)
        planCamera(canvas, sx(now.at.x), sy(now.at.y), now.yaw, m, 1f)
        planPerson(canvas, sx(subject.at.x), sy(subject.at.y), subject.facing)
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
        wedge(canvas, Sight.hfov(lens) / 2, min(2.6f * k, dp(90f)), a)
        canvas.restore()
    }

    private fun wedge(canvas: Canvas, half: Double, reach: Float, a: Float) {
        path.reset()
        path.moveTo(0f, 0f)
        path.lineTo((cos(half) * reach).toFloat(), (sin(half) * reach).toFloat())
        path.lineTo((cos(half) * reach).toFloat(), (-sin(half) * reach).toFloat())
        path.close()
        paint.color = alpha(CAMERA, (0x33 * a).toInt())
        canvas.drawPath(path, paint)
        paint.color = alpha(CAMERA, (0xFF * a).toInt())
        canvas.drawRoundRect(-dp(7f), -dp(6f), dp(4f), dp(6f), dp(2f), dp(2f), paint)
        canvas.drawRect(dp(4f), -dp(3.5f), dp(8f), dp(3.5f), paint)
    }

    private fun planPerson(canvas: Canvas, x: Float, y: Float, facing: Double) {
        paint.color = SUBJECT
        val r = dp(7f)
        canvas.drawCircle(x, y, r, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(x + (sin(facing) * r * 0.55).toFloat(), y - (cos(facing) * r * 0.55).toFloat(), dp(2.2f), paint)
    }

    private fun legend(canvas: Canvas, left: Float, y: Float, items: List<Pair<Int, String>> = listOf(CAMERA to "la Sony", SUBJECT to "il soggetto")) {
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
        var maxY = 1.6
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
                    val thick = max(dp(3f), half * if (t.kind == Thing.Kind.WALL) 0.5f else 1f)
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
        legend(canvas, r.right - dp(170f), r.top + dp(30f))
    }

    private fun sideCamera(canvas: Canvas, x: Float, y: Float, pitch: Double, k: Float, a: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(-Math.toDegrees(pitch).toFloat())
        wedge(canvas, Sight.vfov(lens) / 2, min(2.2f * k, dp(90f)), a)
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
