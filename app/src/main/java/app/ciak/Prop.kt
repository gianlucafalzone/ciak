package app.ciak

import org.json.JSONObject

/**
 * Il telefono di scena: cosa compare sullo schermo di un telefono ripreso in un film, e quando. Parte nero, dopo [delay]
 * secondi si accende da solo e, se [off] non è 0, dopo [off] secondi si spegne.
 */
data class Prop(
    val kind: Kind,
    /** l'ora che si legge: la scrivi tu, non è quella vera */
    val time: String = "",
    val sender: String = "",
    val text: String = "",
    val color: Int = RAIN,
    val rain: Boolean = false,
    val delay: Int = 5,
    val off: Int = 0,
    /** luminosità dello schermo, in percento */
    val light: Int = 40,
    val buzz: Boolean = false,
    /** coricato su un lato: le scritte restano dritte */
    val wide: Boolean = true,
    /** l'indirizzo della foto in Galleria */
    val photo: String = "",
) {
    enum class Kind(val label: String) { CLOCK("Ora"), MESSAGE("Messaggio"), PHOTO("Foto"), LIGHT("Solo luce") }

    /** Quanto è acceso (0 nero, 1 tutto) [ms] millisecondi dopo l'avvio. */
    fun lit(ms: Long): Float {
        val t = ms - delay * 1000L
        if (t < 0) return 0f
        val on = (t / FADE).coerceAtMost(1f)
        return if (off == 0) on else minOf(on, ((off * 1000L + FADE - t) / FADE).coerceIn(0f, 1f))
    }

    fun toJson(): JSONObject = JSONObject().put("tipo", kind.name).put("ora", time).put("da", sender).put("testo", text).put("colore", color)
        .put("pioggia", rain).put("attesa", delay).put("spegni", off).put("luce", light).put("vibra", buzz).put("coricato", wide).put("foto", photo)

    companion object {
        private const val FADE = 180f
        val RAIN = 0xFF1F5FD0.toInt()
        val ICE = 0xFF9FCBFF.toInt()
        val WHITE = 0xFFFFFFFF.toInt()
        val COLORS = listOf("Blu pioggia" to RAIN, "Ghiaccio" to ICE, "Bianco" to WHITE, "Verde" to 0xFF1E9E58.toInt(),
            "Rosso" to 0xFFC4162A.toInt(), "Ambra" to 0xFFFF9A2E.toInt(), "Viola" to 0xFF7440E0.toInt(), "Grigio" to 0xFF7C8790.toInt())
        val DELAYS = listOf(0, 3, 5, 10, 20, 30)
        val OFFS = listOf(0, 4, 6, 10, 20)

        /** Quello salvato, o [base] se non c'è o non si legge. */
        fun parse(s: String?, base: Prop): Prop = runCatching {
            val o = JSONObject(s!!)
            Prop(Kind.valueOf(o.getString("tipo")), o.getString("ora"), o.getString("da"), o.getString("testo"), o.getInt("colore"),
                o.getBoolean("pioggia"), o.getInt("attesa"), o.getInt("spegni"), o.getInt("luce").coerceIn(1, 100), o.getBoolean("vibra"),
                o.getBoolean("coricato"), o.getString("foto"))
        }.getOrDefault(base)
    }
}
