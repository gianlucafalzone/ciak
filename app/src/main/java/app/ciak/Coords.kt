package app.ciak

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * Dove sta un posto, da quello che si incolla o si condivide: coordinate («41.8902, 12.4922», anche in gradi
 * 41°53'24.7"N 12°29'32.0"E), un link di Google Maps (anche quello breve maps.app.goo.gl, che si apre in rete) o geo:.
 */
object Coords {
    data class Found(val lat: Double, val lon: Double, val name: String)

    private const val NUM = "(-?\\d{1,3}(?:\\.\\d+)?)"
    private val patterns = listOf(
        // il luogo vero di Google Maps (la @ è il centro della mappa, viene dopo)
        Regex("!3d$NUM!4d$NUM"),
        Regex("[?&](?:q|query|ll|destination|daddr|center|sll)=$NUM\\s*(?:,|%2C)\\s*\\+?$NUM"),
        Regex("@$NUM,$NUM"),
        Regex("geo:$NUM,$NUM"),
        Regex("(?<![\\d.])(-?\\d{1,2}\\.\\d{3,})\\s*[,;]?\\s+(-?\\d{1,3}\\.\\d{3,})(?![\\d.])"),
        Regex("(?<![\\d.])(-?\\d{1,2}\\.\\d{3,}),(-?\\d{1,3}\\.\\d{3,})(?![\\d.])"),
    )
    private val dms = Regex("(\\d{1,3})°\\s*(\\d{1,2})['′]\\s*(\\d{1,2}(?:[.,]\\d+)?)[\"″]?\\s*([NS])[\\s,]*" +
        "(\\d{1,3})°\\s*(\\d{1,2})['′]\\s*(\\d{1,2}(?:[.,]\\d+)?)[\"″]?\\s*([EOW])")

    private fun ok(lat: Double, lon: Double) = lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)

    /** Le coordinate nel testo, o null. */
    fun parse(raw: String): Pair<Double, Double>? {
        val text = runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw)
        for (t in listOf(text, raw)) {
            dms.find(t)?.let { m ->
                val g = m.groupValues
                fun value(d: String, mi: String, s: String) = d.toDouble() + mi.toDouble() / 60 + s.replace(',', '.').toDouble() / 3600
                val lat = value(g[1], g[2], g[3]) * (if (g[4] == "S") -1 else 1)
                val lon = value(g[5], g[6], g[7]) * (if (g[8] == "W" || g[8] == "O") -1 else 1)
                if (ok(lat, lon)) return lat to lon
            }
            for (p in patterns) {
                for (m in p.findAll(t)) {
                    val lat = m.groupValues[1].toDoubleOrNull() ?: continue
                    val lon = m.groupValues[2].toDoubleOrNull() ?: continue
                    if (ok(lat, lon)) return lat to lon
                }
            }
        }
        return null
    }

    /** Il nome del posto: la prima riga che non è un link né coordinate, o quello nel link di Google Maps. */
    fun name(text: String): String {
        text.lines().map { it.trim().trim('"', '«', '»') }.firstOrNull { line ->
            line.isNotEmpty() && !line.contains("://") && !line.startsWith("geo:") && parse(line) == null
        }?.let { return it.take(80) }
        Regex("/maps/place/([^/@?]+)").find(text)?.let { m ->
            return runCatching { URLDecoder.decode(m.groupValues[1], "UTF-8") }.getOrDefault(m.groupValues[1]).take(80)
        }
        return ""
    }

    fun link(text: String): String? = Regex("https?://\\S+").find(text)?.value

    /** Segue i rimandi di un link breve (in rete, fuori dal thread principale) e restituisce l'indirizzo finale. */
    fun resolve(url: String): String {
        var current = url
        repeat(6) {
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Ciak")
            try {
                val code = connection.responseCode
                val next = connection.getHeaderField("Location")
                if (code in 300..399 && next != null) {
                    current = URL(URL(current), next).toString()
                    if (parse(current) != null) return current
                } else {
                    // a volte le coordinate sono solo nella pagina
                    if (parse(current) == null && code == 200) {
                        val page = connection.inputStream.bufferedReader().use { r -> r.readText().take(400_000) }
                        Regex("https://www\\.google\\.[a-z.]+/maps/[^\"'\\s]+").findAll(page).map { it.value }
                            .firstOrNull { parse(it) != null }?.let { return it }
                    }
                    return current
                }
            } finally {
                connection.disconnect()
            }
        }
        return current
    }

    /** «41.89020, 12.49220» */
    fun text(lat: Double, lon: Double): String = String.format(java.util.Locale.ROOT, "%.5f, %.5f", lat, lon)
}
