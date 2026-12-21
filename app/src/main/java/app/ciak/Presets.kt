package app.ciak

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Un preset: più impostazioni della Sony messe con un tocco solo (profilo, formato, fotogrammi, registrazione, tempo, ISO…). */
class Preset(val name: String, val values: List<Pair<Int, Long>>) {

    fun toJson(): JSONObject = JSONObject().put("nome", name).put("valori", JSONArray().apply {
        values.forEach { (code, value) -> put(JSONObject().put("codice", code).put("valore", value)) }
    })

    /** In breve, per l'elenco: «PP8 S-Log3 · XAVC S 4K · 25p · Registr. massima · 1/50 · ISO 800». */
    fun summary(): String = Presets.sorted(values).joinToString(" · ") { (code, value) -> Presets.brief(code, value) }

    companion object {
        fun parse(o: JSONObject): Preset {
            val a = o.getJSONArray("valori")
            return Preset(o.getString("nome"), (0 until a.length()).map { a.getJSONObject(it).let { v -> v.getInt("codice") to v.getLong("valore") } })
        }
    }
}

object Presets {
    /** La registrazione «la più alta che c'è»: col formato e i fotogrammi del preset cambiano le scelte. */
    const val MAX = -1L

    /** I fotogrammi: la A7 IV li dà con 0xD286, altre fotocamere con 0xD0D0. */
    const val FPS = 0xD286

    /**
     * In che ordine si mandano: il profilo prima dell'ISO (in S-Log3 si parte da 800), il formato e i fotogrammi prima
     * della registrazione (le scelte dipendono da loro).
     */
    val ORDER = listOf(0xD23F, Ptp.GAMMA, 0xD241, FPS, Ptp.RECORDING, Ptp.SUPER35, 0x5007, 0xD20D, 0xD21E, 0x5010, 0x5005, 0xD20F)

    /** Quelli già spuntati quando si salva un preset. */
    val USUAL = setOf(0xD23F, 0xD241, FPS, Ptp.RECORDING, 0xD20D, 0xD21E)

    val names = mapOf(0xD23F to "Profilo", Ptp.GAMMA to "Assistenza gamma", 0xD241 to "Formato", FPS to "Fotogrammi",
        Ptp.RECORDING to "Registrazione", Ptp.SUPER35 to "Super 35", 0x5007 to "Diaframma", 0xD20D to "Tempo", 0xD21E to "ISO",
        0x5010 to "Compensazione", 0x5005 to "Bilanciamento del bianco", 0xD20F to "Temperatura colore")

    /** Quello che hai chiesto: PP8, XAVC S 4K, 25p, la registrazione più alta, 1/50, ISO 800. */
    val FIRST = Preset("S-Log3 4K 25p", listOf(0xD23F to 8L, 0xD241 to 8L, FPS to 6L, Ptp.RECORDING to MAX,
        0xD20D to ((1L shl 16) or 50L), 0xD21E to 800L))

    fun sorted(values: List<Pair<Int, Long>>) = values.sortedBy { ORDER.indexOf(it.first).let { i -> if (i < 0) ORDER.size else i } }

    fun brief(code: Int, value: Long): String = when {
        code == Ptp.RECORDING && value == MAX -> "Registr. massima"
        code == 0xD21E -> "ISO " + Ptp.brief(Ptp.Prop(code, 0, false, true, value))
        code == Ptp.GAMMA -> "Gamma " + Ptp.format(code, value).lowercase()
        code == Ptp.SUPER35 -> "Super 35 " + Ptp.format(code, value).lowercase()
        code == 0x5010 -> Ptp.brief(Ptp.Prop(code, 0, false, true, value)) + " EV"
        else -> Ptp.brief(Ptp.Prop(code, 0, false, true, value))
    }

    /** Il valore scritto per intero, per la scelta di cosa salvare. */
    fun full(code: Int, value: Long): String =
        if (code == Ptp.RECORDING && value == MAX) "la più alta che c'è" else Ptp.format(Ptp.Prop(code, 0, false, true, value))

    /** I megabit di una registrazione («140M 4:2:2 10 bit» = 140), poi 4:2:2 e 10 bit per scegliere fra pari. */
    private fun rank(value: Long): Long {
        val text = Ptp.format(Ptp.RECORDING, value)
        val mega = text.takeWhile { it.isDigit() }.toLongOrNull() ?: return -1
        return mega * 4 + (if ("4:2:2" in text) 2 else 0) + (if ("10 bit" in text) 1 else 0)
    }

    /** La registrazione più alta fra le scelte. */
    fun best(choices: List<Long>): Long? = choices.maxByOrNull { rank(it) }?.takeIf { rank(it) >= 0 }

    /** Il valore da mandare fra le scelte della fotocamera; null se non c'è. */
    fun resolve(p: Ptp.Prop, value: Long): Long? = when {
        p.code == Ptp.RECORDING && value == MAX -> best(p.choices)
        value in p.choices -> value
        // in S-Log3 la A7 IV dà gli ISO con un segno in più: conta il numero
        p.code == 0xD21E -> p.choices.firstOrNull { (it and 0xFFFFFF) == (value and 0xFFFFFF) }
        else -> null
    }

    /** Il preset si legge dai valori di adesso: [codes] quelli scelti, la registrazione «la più alta» se [highest]. */
    fun capture(name: String, props: List<Ptp.Prop>, codes: Set<Int>, highest: Boolean): Preset {
        val values = ORDER.filter { it in codes || (it == Ptp.RECORDING && highest) }.mapNotNull { code ->
            if (code == Ptp.RECORDING && highest) return@mapNotNull code to MAX
            val p = props.firstOrNull { it.code == code } ?: if (code == FPS) props.firstOrNull { it.code == 0xD0D0 } else null
            p?.let { code to it.value }
        }
        return Preset(name, values)
    }

    /** Il nome proposto: profilo, formato e fotogrammi («PP8 S-Log3 · XAVC S 4K · 25p»). */
    fun suggestedName(values: List<Pair<Int, Long>>): String =
        sorted(values).filter { it.first in setOf(0xD23F, 0xD241, FPS) }.joinToString(" · ") { brief(it.first, it.second) }.ifEmpty { "Preset" }

    private const val KEY = "preset"

    /** I preset salvati; la prima volta c'è quello di esempio. */
    fun load(prefs: SharedPreferences): List<Preset> {
        val text = prefs.getString(KEY, null) ?: return listOf(FIRST)
        return runCatching {
            val a = JSONArray(text)
            (0 until a.length()).mapNotNull { runCatching { Preset.parse(a.getJSONObject(it)) }.getOrNull() }
        }.getOrDefault(listOf(FIRST))
    }

    fun save(prefs: SharedPreferences, list: List<Preset>) =
        prefs.edit().putString(KEY, JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()).apply()
}
