package app.ciak

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle

/** Il menu dell'omino: l'aggiornamento, le idee da mandare, il link per un altro telefono, le informazioni. */
class MenuActivity : Activity() {

    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var page: Ui.Page
    private var checking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = Store.get(this)
        page = ui.page("Menu", "Ciak ${Updater.installed(this)}")
    }

    override fun onResume() {
        super.onResume()
        render()
        check()
    }

    private fun check() {
        checking = true
        Updater.check(this) {
            checking = false
            if (!isFinishing && !isDestroyed) render()
        }
    }

    private fun render() {
        val body = page.body
        body.removeAllViews()
        val installed = Updater.installed(this)
        val offer = Updater.last

        offer?.let { o ->
            val card = ui.card(body, "Aggiorna l'app")
            card.addView(ui.text("È uscita la versione ${o.version} (sul telefono hai la $installed). Tocca Aggiorna: la " +
                "scarico io da GitHub e Android ti chiede solo «Installa».", 14f, ui.color(R.color.muted)))
            card.addView(ui.button("Aggiorna alla ${o.version}") { Updater.start(this, o) }, ui.lp(top = 12, bottom = 6))
        }

        val app = ui.card(body, "L'app")
        ui.menuRow(app, "Versione $installed", when {
            checking && offer == null -> "Controllo se ce n'è una nuova…"
            offer != null -> "C'è la ${offer.version}: tocca per aggiornare"
            else -> "È la più recente"
        }, R.drawable.ic_refresh, subtitleColor = ui.color(if (offer != null) R.color.badge else R.color.muted)) {
            if (offer != null) {
                Updater.start(this, offer)
            } else {
                check()
                render()
            }
        }
        val ideas = IdeasActivity.pending(store)
        ui.menuRow(app, "Idee e richieste", if (ideas == 0) "Scrivi cosa cambiare o aggiungere, poi mandalo su WhatsApp"
            else "$ideas da mandare", R.drawable.ic_edit, divider = true) {
            startActivity(Intent(this, IdeasActivity::class.java))
        }
        ui.menuRow(app, "Installa su un altro telefono", "Manda il link per scaricare l'app", R.drawable.ic_share,
            divider = true) { share() }
        ui.menuRow(app, "Informazioni", "Da dove arrivano i dati, dove restano i progetti", R.drawable.ic_info,
            divider = true) { about() }
    }

    private fun share() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Ciak")
            putExtra(Intent.EXTRA_TEXT, "Ciak, per pianificare le riprese: scarica ciak.apk da ${Updater.PAGE}")
        }
        runCatching { startActivity(Intent.createChooser(send, "Manda il link")) }
    }

    private fun about() {
        AlertDialog.Builder(this)
            .setTitle("Ciak ${Updater.installed(this)}")
            .setMessage("Per pianificare le riprese: posti, luce, riprese da fare e clip girate.\n\n" +
                "La luce (alba, tramonto, ora d'oro e ora blu) si calcola sul telefono, senza internet.\n" +
                "La Sony col cavo: Ciak le parla in PTP, come un computer col «Remoto PC»; i comandi Sony sono quelli " +
                "documentati da libgphoto2, non da Sony. Delle clip legge solo i file XML, i video restano sulla scheda.\n\n" +
                "I progetti restano su questo telefono.")
            .setPositiveButton("OK", null)
            .setNeutralButton("Pagina dell'app") { _, _ -> Updater.browser(this) }
            .show()
    }
}
