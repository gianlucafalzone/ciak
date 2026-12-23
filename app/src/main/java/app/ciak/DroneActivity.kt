package app.ciak

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * La guida al drone ([Flights]) col radiocomando DJI RC 2: cosa fa ogni comando, la prima ripresa un passo alla volta, e
 * l'elenco dei voli; toccandone uno, le mani sul radiocomando mentre nello schermo si vede la ripresa, e cosa fare in fila.
 */
class DroneActivity : CiakActivity() {

    companion object {
        private const val ID = "volo"
        private const val FIRST = "prima"
        private const val STEP = "passo"
        fun open(activity: Activity, id: String? = null) = activity.startActivity(Intent(activity, DroneActivity::class.java).putExtra(ID, id))

        private fun stage(ui: Ui) = ui.column().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ui.color(R.color.stage_start), ui.color(R.color.stage_end)))
                .apply { cornerRadius = ui.dpf(18f) }
            setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(4))
        }

        /** Le mani sull'RC 2 con quello che vede il drone nello schermo, e sotto dove va il drone. */
        fun hands(activity: Activity, ui: Ui, parent: LinearLayout, flight: Flight) {
            val remote = RcView(activity, flight)
            parent.addView(stage(ui).apply { addView(remote, ui.lp()) }, ui.lp(bottom = 6))
            parent.addView(ui.text("Nello schermo c'è quello che vede il drone. Tocca il disegno per fermarlo.", 12.5f, ui.color(R.color.muted)), ui.lp(bottom = 12))
            parent.addView(ui.medium(ui.text("Dove va il drone", 14.5f)), ui.lp(bottom = 6))
            parent.addView(MoveView(activity, flight.flown.move, full = true, show = MoveView.Show.PLAN).apply {
                follow = remote.scene
                contentDescription = "Il percorso del drone: ${flight.effect}"
            }, ui.lp(bottom = 8))
        }

        /** Il riquadro che porta alla guida, in cima ai movimenti. */
        fun entry(activity: Activity, ui: Ui, body: LinearLayout) {
            ui.menuRow(ui.card(body), "Guida al drone", "${Flights.DRONE} con ${Flights.REMOTE}: dove mettere le dita e cosa vedi", R.drawable.ic_sparkles) { open(activity) }
        }

        /** La prima ripresa: il volo «Avanti», da quando si accende a quando si spegne. */
        private val START = listOf(
            Still("Posa il drone", "Apri i bracci e mettilo a terra in uno spazio aperto, senza persone né alberi vicino. Il retro del drone verso di te: così destra e sinistra sono le tue.", hands = false),
            Still("Accendi", "Sull'RC 2 premi il pulsante di accensione una volta, poi premilo ancora e tienilo premuto. Fai lo stesso sul drone. Aspetta che nello schermo appaia l'immagine.", setOf(Rc.POWER), hands = false),
            Still("Metti l'interruttore su C", "C vuol dire Cine: il drone va piano e i movimenti vengono morbidi. Lascialo sempre lì per riprendere.", setOf(Rc.MODE), hands = false),
            Still("Decolla", "Tocca l'icona del decollo, a sinistra nello schermo, poi tieni premuto per confermare. Il drone si alza poco e resta fermo in aria da solo.", hands = false, icon = Still.Icon.TAKEOFF),
            Still("Sali a 2 o 3 metri", "Pollice sinistro: spingi piano la levetta in su. Quando la lasci, il drone si ferma lì. Non cade.", setOf(Rc.LEFT), Sticks(up = 0.5)),
            Still("Gira verso il soggetto", "Pollice sinistro: spingi appena la levetta di lato, finché il soggetto è al centro dello schermo.", setOf(Rc.LEFT), Sticks(turn = 0.35)),
            Still("Sistema la camera", "Indice sinistro: gira piano la rotella dietro. La camera si alza o si abbassa.", setOf(Rc.TILT), Sticks(tilt = -0.3)),
            Still("Premi REC", "Il pulsante dietro, sotto l'indice sinistro. Nello schermo parte il tempo. Conta fino a 3 senza toccare niente.", setOf(Rc.REC)),
            Still("Vai avanti, piano", "Pollice destro: spingi la levetta un po' in avanti e tienila ferma lì per 3 o 4 secondi. Il soggetto si avvicina. Fermati ad alcuni metri.", setOf(Rc.RIGHT), Sticks(ahead = 0.4), s = 0.5),
            Still("Lascia la levetta", "Lasciala tornare al centro piano. Il drone si ferma. Conta fino a 3.", s = 1.0),
            Still("Premi di nuovo REC", "La ripresa è finita e salvata. Hai fatto il tuo primo volo della guida: si chiama «Avanti».", setOf(Rc.REC), s = 1.0),
            Still("Torna indietro", "Pollice destro indietro per tornare verso di te. Se non sai più dov'è, tieni premuto Pausa finché suona: torna da solo dov'era partito.", setOf(Rc.RIGHT, Rc.PAUSE), Sticks(ahead = -0.4), s = 0.4),
            Still("Atterra", "Sopra un posto piano e libero, tocca l'icona dell'atterraggio, a sinistra nello schermo, e tieni premuto. Quando le eliche sono ferme spegni prima il drone, poi l'RC 2.", hands = false, icon = Still.Icon.LAND),
        )
    }

    private lateinit var ui: Ui
    private var step = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        step = savedInstanceState?.getInt(STEP) ?: 0
        val id = intent.getStringExtra(ID)
        val flight = Flights.byId(id)
        if (id == FIRST) first() else if (flight == null) list() else detail(flight)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STEP, step)
    }

    private fun list() {
        val body = ui.page("Guida al drone", "${Flights.DRONE} con ${Flights.REMOTE}").body

        val begin = ui.card(body, "Comincia da qui")
        begin.addView(ui.text("Dall'accensione alla prima ripresa, un passo alla volta: vedi quale tasto premere.", 14.5f), ui.lp(bottom = 12))
        begin.addView(ui.button("La prima ripresa") { open(this, FIRST) }, ui.lp(bottom = 4))

        val easy = ui.card(body, "I primi 5 voli da provare")
        easy.addView(ui.text("Dal più facile. Tocca un volo: vedi le mani sul radiocomando e insieme quello che riprende.", 13f, ui.color(R.color.muted)), ui.lp(bottom = 4).apply { topMargin = -ui.dp(6) })
        Flights.FIRST.mapNotNull { Flights.byId(it) }.forEachIndexed { i, f -> row(easy, f, i > 0, "${i + 1}. ") }

        remote(ui.card(body, "Il tuo ${Flights.REMOTE}"))

        val before = ui.card(body, "Per riprese fluide")
        Flights.BEFORE.forEachIndexed { i, s -> ui.step(before, i + 1, s) }

        for (group in Flight.Group.entries) {
            val card = ui.card(body, group.title)
            card.addView(ui.text(group.subtitle, 13f, ui.color(R.color.muted)), ui.lp(bottom = 4).apply { topMargin = -ui.dp(6) })
            Flights.ALL.filter { it.group == group }.forEachIndexed { i, f -> row(card, f, i > 0) }
        }

        val rules = ui.card(body, "Le regole")
        for (s in listOf(MoveNotes.DRONE_RULES, Flights.RULES)) rules.addView(ui.text(s, 13.5f, ui.color(R.color.muted)), ui.lp(bottom = 8))
    }

    /** I comandi coi numeri: toccandone uno, nel disegno o nell'elenco, si accende e muove il pollice che lo usa. */
    private fun remote(card: LinearLayout) {
        val view = RcView(this, Flights.byId("avanti")!!)
        card.addView(stage(ui).apply { addView(view, ui.lp()) }, ui.lp(bottom = 12))
        val rows = HashMap<Rc, View>()
        fun show(c: Rc?) {
            view.still = Still(if (c == null) "Tocca un comando" else "${c.ordinal + 1}. ${c.title}", if (c == null) "nel disegno o qui sotto" else "", setOfNotNull(c), hands = false, numbers = true)
            for ((k, row) in rows) row.background = if (k == c) ui.rounded(ui.color(R.color.selected), 12) else null
        }
        for (c in Rc.entries) {
            val row = ui.row().apply { setPadding(ui.dp(6), ui.dp(8), ui.dp(6), ui.dp(8)) }
            row.addView(ui.text("${c.ordinal + 1}", 13f, ui.color(R.color.accent_text), bold = true), LinearLayout.LayoutParams(ui.dp(26), ui.wrap))
            val texts = ui.column()
            texts.addView(ui.medium(ui.text(c.title, 14.5f)))
            texts.addView(ui.text(c.what, 13.5f, ui.color(R.color.muted)))
            row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
            row.setOnClickListener { show(c) }
            rows[c] = row
            card.addView(row, ui.lp())
        }
        view.onPick = ::show
        show(null)
        card.addView(ui.text("È la «Modalità 2», quella di fabbrica: se in DJI Fly l'hai cambiata, le levette sono scambiate.", 12.5f, ui.color(R.color.muted)), ui.lp(top = 8, bottom = 4))
    }

    /** La prima ripresa: un passo per volta, col tasto da premere acceso. */
    private fun first() {
        val body = ui.page("La prima ripresa", "Un passo alla volta, col drone davanti").body
        val card = ui.card(body)
        val view = RcView(this, Flights.byId("avanti")!!)
        card.addView(stage(ui).apply { addView(view, ui.lp()) }, ui.lp(bottom = 14))
        val note = ui.text("", 16f)
        // lo spazio resta uguale: i pulsanti non si spostano da un passo all'altro
        card.addView(note.apply { minLines = 5 }, ui.lp(bottom = 14))
        val buttons = ui.row()
        lateinit var back: TextView
        lateinit var next: TextView
        fun show() {
            val s = START[step]
            view.still = Still(s.title, "passo ${step + 1} di ${START.size}", s.lit, s.sticks, s.s, s.hands, icon = s.icon)
            note.text = s.note
            back.alpha = if (step == 0) 0.4f else 1f
            back.isEnabled = step > 0
            next.text = if (step == START.lastIndex) "Fine" else "Avanti"
        }
        back = ui.soft("Indietro") { if (step > 0) { step--; show() } }
        next = ui.button("Avanti") { if (step < START.lastIndex) { step++; show() } else finish() }
        buttons.addView(back, LinearLayout.LayoutParams(0, ui.wrap, 1f).apply { rightMargin = ui.dp(10) })
        buttons.addView(next, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        card.addView(buttons, ui.lp(bottom = 4))
        show()
        val help = ui.card(body, "Se qualcosa non va")
        help.addView(ui.text("Lascia le levette: il drone si ferma in aria da solo. Oppure premi Pausa.", 14.5f), ui.lp(bottom = 4))
    }

    private fun row(parent: LinearLayout, f: Flight, divider: Boolean, before: String = "") {
        if (divider) parent.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(height = 1).apply { leftMargin = ui.dp(124) })
        val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(10), ui.dp(2), ui.dp(10)) }
        row.addView(MoveView.thumb(this, f.flown.move, 12), LinearLayout.LayoutParams(ui.dp(112), ui.dp(63)).apply { rightMargin = ui.dp(12) })
        val texts = ui.column()
        texts.addView(ui.medium(ui.text(before + f.name, 15.5f)))
        texts.addView(ui.text(f.effect, 12.5f, ui.color(R.color.muted)), ui.lp(top = 2))
        texts.addView(ui.text(f.fingers(), 12.5f, ui.color(R.color.accent_text)), ui.lp(top = 2))
        row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron)
            imageTintList = ColorStateList.valueOf(ui.color(R.color.muted))
        }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
        ui.touchable(row, 12)
        row.setOnClickListener { open(this, f.id) }
        parent.addView(row, ui.lp())
    }

    private fun detail(f: Flight) {
        val body = ui.page(f.name, f.effect).body
        hands(this, ui, ui.card(body), f)
        val how = ui.card(body, "Cosa devi fare")
        f.todo().forEachIndexed { i, s -> ui.step(how, i + 1, s) }
        val tips = ui.card(body, if (f.tips.size > 1) "I consigli" else "Il consiglio")
        for (t in f.tips) tips.addView(ui.text(t, 14.5f), ui.lp(bottom = 6))
        val moves = f.moves.mapNotNull { Moves.byId(it) }
        if (moves.isNotEmpty()) {
            val see = ui.card(body, "Lo stesso effetto nei Movimenti")
            for (m in moves) {
                val row = ui.row().apply { setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(8)) }
                row.addView(MoveView.thumb(this, m, 12), LinearLayout.LayoutParams(ui.dp(112), ui.dp(63)).apply { rightMargin = ui.dp(12) })
                val texts = ui.column()
                texts.addView(ui.medium(ui.text(m.name, 15f)))
                texts.addView(ui.text(m.italian, 12.5f, ui.color(R.color.muted)))
                row.addView(texts, LinearLayout.LayoutParams(0, ui.wrap, 1f))
                ui.touchable(row, 12)
                row.setOnClickListener { MoveActivity.open(this, m.id) }
                see.addView(row, ui.lp())
            }
        }
    }
}
