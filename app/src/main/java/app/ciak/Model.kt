package app.ciak

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

/** La luce in cui girare una ripresa: decide l'ora quando il posto ha le coordinate e la ripresa il giorno. */
enum class Light(val key: String, val label: String) {
    ANY("", "Qualsiasi"),
    BLUE_MORNING("blu-mattina", "Ora blu del mattino"),
    SUNRISE("alba", "Alba"),
    GOLDEN_MORNING("oro-mattina", "Ora d'oro del mattino"),
    DAY("giorno", "Di giorno"),
    GOLDEN_EVENING("oro-sera", "Ora d'oro della sera"),
    SUNSET("tramonto", "Tramonto"),
    BLUE_EVENING("blu-sera", "Ora blu della sera"),
    NIGHT("notte", "Di notte");

    companion object {
        fun of(key: String): Light = entries.firstOrNull { it.key == key } ?: ANY
    }
}

/** Un posto dove girare; senza coordinate non si sa calcolare la luce. */
data class Spot(val id: String, val name: String, val lat: Double? = null, val lon: Double? = null, val note: String = "") {
    val located: Boolean get() = lat != null && lon != null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("nome", name).put("note", note).apply {
        if (lat != null && lon != null) put("lat", lat).put("lon", lon)
    }

    companion object {
        fun parse(o: JSONObject) = Spot(o.getString("id"), o.optString("nome"),
            if (o.has("lat")) o.optDouble("lat") else null, if (o.has("lon")) o.optDouble("lon") else null, o.optString("note"))
    }
}

/**
 * Una ripresa da fare. [takes] sono i «ciak» battuti sul posto (l'ora in millisecondi): le clip lette dopo dalla
 * fotocamera si abbinano alla ripresa del ciak battuto subito prima ([Matcher]).
 */
data class Shot(
    val id: String,
    val title: String,
    val spot: String = "",
    val day: LocalDate? = null,
    val light: Light = Light.ANY,
    /** «HH:mm», vuota se conta solo la luce */
    val time: String = "",
    val framing: String = "",
    val movement: String = "",
    val lens: String = "",
    val fps: String = "",
    val profile: String = "",
    val seconds: Int = 0,
    val note: String = "",
    val done: Boolean = false,
    val takes: List<Long> = emptyList(),
) {
    fun at(): LocalTime? = runCatching { LocalTime.parse(time) }.getOrNull()

    fun toJson(): JSONObject = JSONObject().put("id", id).put("titolo", title).put("posto", spot)
        .put("giorno", day?.toString() ?: "").put("luce", light.key).put("ora", time).put("inquadratura", framing)
        .put("movimento", movement).put("obiettivo", lens).put("fps", fps).put("profilo", profile).put("secondi", seconds)
        .put("note", note).put("fatta", done).put("ciak", JSONArray().apply { takes.forEach { put(it) } })

    companion object {
        fun parse(o: JSONObject): Shot {
            val takes = o.optJSONArray("ciak")
            return Shot(o.getString("id"), o.optString("titolo"), o.optString("posto"),
                o.optString("giorno").takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                Light.of(o.optString("luce")), o.optString("ora"), o.optString("inquadratura"), o.optString("movimento"),
                o.optString("obiettivo"), o.optString("fps"), o.optString("profilo"), o.optInt("secondi"), o.optString("note"),
                o.optBoolean("fatta"), if (takes == null) emptyList() else (0 until takes.length()).map { takes.getLong(it) })
        }
    }
}

/**
 * Una clip girata, letta dal file XML che la Sony scrive accanto al video (C0001M01.XML). [shot] è la ripresa a cui
 * appartiene ("" se nessuna); [manual] se l'ha scelta la persona (allora i ciak non la spostano).
 */
data class Clip(
    val name: String,
    /** inizio della registrazione, in millisecondi */
    val start: Long,
    val seconds: Double = 0.0,
    /** «50p»; con il rallenty quelli della ripresa sono in [capture] («100p») */
    val fps: String = "",
    val capture: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val gamma: String = "",
    val lens: String = "",
    val camera: String = "",
    val shot: String = "",
    val manual: Boolean = false,
) {
    val key: String get() = "$name@$start"

    fun toJson(): JSONObject = JSONObject().put("nome", name).put("inizio", start).put("secondi", seconds).put("fps", fps)
        .put("ripresa_fps", capture).put("larghezza", width).put("altezza", height).put("gamma", gamma).put("obiettivo", lens)
        .put("fotocamera", camera).put("ripresa", shot).put("a_mano", manual)

    companion object {
        fun parse(o: JSONObject) = Clip(o.getString("nome"), o.getLong("inizio"), o.optDouble("secondi", 0.0), o.optString("fps"),
            o.optString("ripresa_fps"), o.optInt("larghezza"), o.optInt("altezza"), o.optString("gamma"), o.optString("obiettivo"),
            o.optString("fotocamera"), o.optString("ripresa"), o.optBoolean("a_mano"))
    }
}

/** Un progetto: un viaggio, un evento, un cortometraggio. I giorni vanno da [start] a [end]. */
data class Project(
    val id: String,
    val name: String,
    val start: LocalDate? = null,
    val end: LocalDate? = null,
    /** il fuso orario del posto delle riprese (le ore della luce sono in quel fuso) */
    val zone: String = ZoneId.systemDefault().id,
    val note: String = "",
    val spots: List<Spot> = emptyList(),
    val shots: List<Shot> = emptyList(),
    val clips: List<Clip> = emptyList(),
    val created: Long = System.currentTimeMillis(),
) {
    fun zoneId(): ZoneId = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.systemDefault())

    /** I giorni del progetto (al massimo 60). */
    fun days(): List<LocalDate> {
        val from = start ?: return emptyList()
        val to = (end ?: from).coerceAtLeast(from)
        return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.take(60).toList()
    }

    fun spot(id: String): Spot? = spots.firstOrNull { it.id == id }
    fun shot(id: String): Shot? = shots.firstOrNull { it.id == id }
    fun clipsOf(shotId: String): List<Clip> = clips.filter { it.shot == shotId }.sortedBy { it.start }
    fun isDone(shot: Shot): Boolean = shot.done || clips.any { it.shot == shot.id }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("nome", name).put("dal", start?.toString() ?: "")
        .put("al", end?.toString() ?: "").put("fuso", zone).put("note", note).put("creato", created)
        .put("posti", JSONArray().apply { spots.forEach { put(it.toJson()) } })
        .put("riprese", JSONArray().apply { shots.forEach { put(it.toJson()) } })
        .put("clip", JSONArray().apply { clips.forEach { put(it.toJson()) } })

    companion object {
        private fun date(s: String): LocalDate? = s.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

        private fun <T> list(a: JSONArray?, f: (JSONObject) -> T): List<T> =
            if (a == null) emptyList() else (0 until a.length()).mapNotNull { runCatching { f(a.getJSONObject(it)) }.getOrNull() }

        fun parse(o: JSONObject) = Project(o.getString("id"), o.optString("nome"), date(o.optString("dal")), date(o.optString("al")),
            o.optString("fuso").ifEmpty { ZoneId.systemDefault().id }, o.optString("note"),
            list(o.optJSONArray("posti")) { Spot.parse(it) }, list(o.optJSONArray("riprese")) { Shot.parse(it) },
            list(o.optJSONArray("clip")) { Clip.parse(it) }, o.optLong("creato"))
    }
}

/** Le scelte pronte delle riprese (si può sempre scrivere altro). */
object Choices {
    val framing = listOf("Totale", "Campo medio", "Piano americano", "Primo piano", "Dettaglio", "Soggettiva", "Dall'alto")
    /** Quelli spiegati nella sezione dei movimenti hanno lo stesso nome, così dalla ripresa si arriva a come si fa. */
    val movement = listOf("Fisso", "Panoramica", "Inclinazione") + Moves.ALL.map { it.name } + listOf("Timelapse", "Iperlapse")
    val fps = listOf("24p", "25p", "30p", "50p", "60p", "100p", "120p")
    val profile = listOf("S-Cinetone", "S-Log3", "HLG", "Standard")
    val seconds = listOf(5, 10, 20, 30, 60)
}

object Dates {
    /** Quanto manca: «Domani», «Fra 5 giorni», «Adesso»; vuoto se è passato o senza giorni. */
    fun countdown(start: LocalDate?, end: LocalDate?, today: LocalDate): String {
        if (start == null || today.isAfter(end ?: start)) return ""
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, start)
        return if (days <= 0) "Adesso" else if (days == 1L) "Domani" else "Fra $days giorni"
    }

    private val it = Locale.ITALIAN

    fun weekday(day: LocalDate): String = day.dayOfWeek.getDisplayName(TextStyle.FULL, it)
    fun month(day: LocalDate): String = day.month.getDisplayName(TextStyle.FULL, it)

    /** «mercoledì 6 gennaio» */
    fun long(day: LocalDate): String = "${weekday(day)} ${day.dayOfMonth} ${month(day)}"

    /** «Mercoledì 6 gennaio» */
    fun title(day: LocalDate): String = long(day).replaceFirstChar { c -> c.titlecase(it) }

    /** «mer 6» */
    fun short(day: LocalDate): String = "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, it).trimEnd('.')} ${day.dayOfMonth}"

    /** «6–9 gennaio 2027», «30 dicembre 2026 – 2 gennaio 2027» */
    fun range(from: LocalDate?, to: LocalDate?): String {
        if (from == null) return "Date da decidere"
        val end = to ?: from
        return when {
            end == from -> "${from.dayOfMonth} ${month(from)} ${from.year}"
            from.year == end.year && from.month == end.month -> "${from.dayOfMonth}–${end.dayOfMonth} ${month(end)} ${end.year}"
            from.year == end.year -> "${from.dayOfMonth} ${month(from)} – ${end.dayOfMonth} ${month(end)} ${end.year}"
            else -> "${from.dayOfMonth} ${month(from)} ${from.year} – ${end.dayOfMonth} ${month(end)} ${end.year}"
        }
    }

    fun hm(t: LocalTime): String = "%d:%02d".format(t.hour, t.minute)

    /** «0:14», «1:05:30» */
    fun clock(seconds: Double): String {
        val s = Math.round(seconds).toInt()
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** «Roma (UTC+1)» */
    fun zone(id: String, day: LocalDate = LocalDate.now()): String {
        val zone = runCatching { ZoneId.of(id) }.getOrNull() ?: return id
        val offset = zone.rules.getOffset(day.atStartOfDay(zone).toInstant()).totalSeconds
        val h = offset / 3600
        val m = Math.abs(offset / 60 % 60)
        val utc = "UTC" + (if (offset >= 0) "+" else "-") + Math.abs(h) + (if (m != 0) ":%02d".format(m) else "")
        return "${Zones.name(id)} ($utc)"
    }
}

/** I fusi orari da scegliere per un progetto, col nome della città in italiano. */
object Zones {
    val list = listOf(
        "Europe/Rome" to "Roma", "Europe/London" to "Londra", "Europe/Lisbon" to "Lisbona", "Atlantic/Canary" to "Canarie",
        "Atlantic/Reykjavik" to "Reykjavík", "Europe/Paris" to "Parigi", "Europe/Madrid" to "Madrid", "Europe/Berlin" to "Berlino",
        "Europe/Athens" to "Atene", "Europe/Helsinki" to "Helsinki", "Europe/Istanbul" to "Istanbul", "Europe/Moscow" to "Mosca",
        "Africa/Cairo" to "Il Cairo", "Africa/Casablanca" to "Casablanca", "Africa/Nairobi" to "Nairobi",
        "Africa/Johannesburg" to "Johannesburg", "Asia/Dubai" to "Dubai", "Asia/Kolkata" to "India", "Asia/Kathmandu" to "Kathmandu",
        "Asia/Bangkok" to "Bangkok", "Asia/Singapore" to "Singapore", "Asia/Shanghai" to "Cina", "Asia/Tokyo" to "Tokyo",
        "Australia/Sydney" to "Sydney", "Pacific/Auckland" to "Auckland", "America/New_York" to "New York",
        "America/Chicago" to "Chicago", "America/Denver" to "Denver", "America/Los_Angeles" to "Los Angeles",
        "America/Mexico_City" to "Città del Messico", "America/Havana" to "L'Avana", "America/Bogota" to "Bogotá",
        "America/Lima" to "Lima", "America/Sao_Paulo" to "San Paolo", "America/Argentina/Buenos_Aires" to "Buenos Aires",
    )

    fun name(id: String): String = list.firstOrNull { it.first == id }?.second
        ?: id.substringAfterLast('/').replace('_', ' ')
}
