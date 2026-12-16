package app.ciak

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Switch

/** L'aspetto scelto nelle Impostazioni: quanto sono grandi le scritte e se il tema è chiaro o scuro. */
object Look {
    /** Le grandezze, rispetto a quella scelta in Android. */
    val SIZES = listOf("Molto piccole" to 0.75f, "Piccole" to 0.85f, "Normali" to 1f, "Grandi" to 1.15f)
    const val SIZE = 0.85f
    val THEMES = listOf("Come il telefono" to "auto", "Chiaro" to "chiaro", "Scuro" to "scuro")

    fun prefs(context: Context) = context.getSharedPreferences("ciak", Context.MODE_PRIVATE)
    fun size(context: Context): Float = prefs(context).getFloat("scritte", SIZE)
    fun theme(context: Context): String = prefs(context).getString("tema", null) ?: "auto"

    /** Cambia quando si cambia qualcosa dell'aspetto. */
    fun key(context: Context) = "${size(context)} ${theme(context)}"

    /** Mette l'aspetto scelto sopra la configurazione di Android ([system]) e lo scrive in [into]. */
    private fun put(context: Context, system: Configuration, into: Configuration) {
        into.fontScale = system.fontScale * size(context)
        val night = when (theme(context)) {
            "chiaro" -> Configuration.UI_MODE_NIGHT_NO
            "scuro" -> Configuration.UI_MODE_NIGHT_YES
            else -> system.uiMode and Configuration.UI_MODE_NIGHT_MASK
        }
        into.uiMode = system.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
    }

    /** Quello che una schermata appena aperta cambia rispetto ad Android. */
    fun over(base: Context): Configuration = Configuration().also { put(base, base.resources.configuration, it) }

    /** Lo stesso su una schermata già aperta, che non si può ricreare (la Sony: cadrebbe il collegamento). */
    @Suppress("DEPRECATION")
    fun refresh(activity: Activity) {
        val now = Configuration(activity.resources.configuration)
        put(activity, activity.applicationContext.resources.configuration, now)
        activity.resources.updateConfiguration(now, activity.resources.displayMetrics)
    }
}

/** Una schermata di Ciak, con l'aspetto scelto nelle Impostazioni. */
open class CiakActivity : Activity() {
    private var look = ""

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        look = Look.key(base)
        applyOverrideConfiguration(Look.over(base))
    }

    override fun onResume() {
        super.onResume()
        val now = Look.key(this)
        if (now != look) {
            look = now
            onLook()
        }
    }

    /** L'aspetto è cambiato mentre questa schermata era sotto. */
    protected open fun onLook() = recreate()
}

/** Le Impostazioni di Ciak: l'aspetto dell'app e il video dal vivo. Quelle della fotocamera stanno nella sua pagina. */
class SettingsActivity : CiakActivity() {

    private lateinit var ui: Ui
    private val prefs by lazy { Look.prefs(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        val body = ui.page("Impostazioni", "Valgono per l'app, non per la fotocamera").body

        val look = ui.card(body, "Aspetto")
        pick(look, "Grandezza delle scritte", Look.SIZES, Look.size(this)) {
            prefs.edit().putFloat("scritte", it).apply()
            recreate()
        }
        pick(look, "Tema", Look.THEMES, Look.theme(this)) {
            prefs.edit().putString("tema", it).apply()
            recreate()
        }

        val video = ui.card(body, "Video dal vivo")
        pick(video, "Lente anamorfica", Anamorphic.LENSES.map { Anamorphic.label(it) to it }, prefs.getFloat("lens", 1f)) {
            prefs.edit().putFloat("lens", it).apply()
        }
        pick(video, "Linee", listOf("Nessuna" to 0, "Orizzonte" to 1, "Terzi" to 2), prefs.getInt("lines", Lines.HORIZON.ordinal)) {
            prefs.edit().putInt("lines", it).apply()
        }
        pick(video, "Zebra", listOf("Spenta" to 0) + Zebra.LEVELS.map { "$it%" to it },
            if (prefs.getBoolean("zebra", false)) prefs.getInt("zebraLevel", Zebra.DEFAULT) else 0) {
            val edit = prefs.edit().putBoolean("zebra", it > 0)
            if (it > 0) edit.putInt("zebraLevel", it)
            edit.apply()
        }
        pick(video, "Effetto contorno", listOf("No" to 0, "Con la messa a fuoco manuale" to 1, "Sempre" to 2), prefs.getInt("contorno", Peaking.Mode.AUTO.ordinal)) {
            prefs.edit().putInt("contorno", it).apply()
        }
        pick(video, "Livello del contorno", Peaking.Level.entries.map { it.label to it.ordinal }, prefs.getInt("contornoLivello", Peaking.Level.MID.ordinal)) {
            prefs.edit().putInt("contornoLivello", it).apply()
        }
        pick(video, "Colore del contorno", Peaking.Tint.entries.map { it.label to it.ordinal }, prefs.getInt("contornoColore", 0)) {
            prefs.edit().putInt("contornoColore", it).apply()
        }
        ui.menuGap(video)
        toggle(video, "Mirino", "Gli angoli dell'inquadratura e il centro", R.drawable.ic_reticle, "reticle")
        toggle(video, "Tocca per mettere a fuoco", "Sul video, in autofocus; in manuale il tocco ingrandisce", R.drawable.ic_focus, "touchFocus")
        toggle(video, "Istogramma", "Quanto c'è di scuro e di chiaro nel video", R.drawable.ic_histogram, "istogramma")
        toggle(video, "Schermo sempre acceso", "Mentre vedi il video o registri, il telefono non si blocca", R.drawable.ic_sun, "awake")
        toggle(video, "Bordo rosso", "Attorno all'app mentre registra", R.drawable.ic_rec, "redFrame")
        toggle(video, "Scatti della ghiera", "Una piccola vibrazione a ogni valore", R.drawable.ic_tune, "haptic")
    }

    private fun <T> pick(card: LinearLayout, label: String, options: List<Pair<String, T>>, now: T, save: (T) -> Unit) {
        ui.label(card, label)
        ui.choices(card, options.map { it.first }, options.firstOrNull { it.second == now }?.first ?: "", optional = false) { name ->
            options.firstOrNull { it.first == name }?.let { save(it.second) }
        }
    }

    /** Una voce accesa o spenta (accesa, se non si è mai toccata). */
    private fun toggle(card: LinearLayout, title: String, subtitle: String, icon: Int, key: String) {
        val switch = Switch(this).apply {
            isChecked = prefs.getBoolean(key, true)
            isClickable = false // si tocca tutta la riga
            isFocusable = false
        }
        ui.menuRow(card, title, subtitle, icon, divider = true, trail = switch) {
            switch.isChecked = !switch.isChecked
            prefs.edit().putBoolean(key, switch.isChecked).apply()
        }
    }
}
