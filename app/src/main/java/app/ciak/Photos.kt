package app.ciak

import org.json.JSONObject
import java.net.URLEncoder

/**
 * Le foto dei posti di Parigi, da Wikimedia Commons (libere, con autore e licenza): cosa cercare e come si legge la
 * risposta (senza Android, nei test).
 */
object Photos {
    /** [image] è la foto da mostrare, [page] la sua pagina su Commons. */
    data class Photo(val image: String, val page: String, val author: String, val license: String) {
        val credit: String get() = listOf(author, license).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /** Quante foto per posto. */
    const val COUNT = 6

    /** Le parole da cercare per ogni posto: poche, se no la ricerca non trova niente. */
    private val SEARCH = mapOf(
        "Trocadéro" to "Eiffel Tower Trocadéro",
        "Ponte di Bir-Hakeim" to "Pont de Bir-Hakeim",
        "Rue de l'Université" to "Rue de l'Université Eiffel",
        "Pont Alexandre III" to "Pont Alexandre III",
        "Champ de Mars" to "Eiffel Tower Champ de Mars",
        "Sacré-Cœur, il sagrato" to "Sacré-Cœur Montmartre",
        "Rue de l'Abreuvoir, La Maison Rose" to "Maison Rose Montmartre",
        "Place du Tertre" to "Place du Tertre",
        "Galeries Lafayette, la terrazza" to "Galeries Lafayette Haussmann",
        "Moulin Rouge" to "Moulin Rouge Paris",
        "Louvre, la piramide" to "Louvre Pyramid",
        "Palais Royal, le colonne di Buren" to "Colonnes de Buren",
        "Galerie Vivienne" to "Galerie Vivienne",
        "Giardino delle Tuileries" to "Jardin des Tuileries",
        "Arco di Trionfo, la terrazza" to "view from Arc de Triomphe",
        "Notre-Dame dal Quai de la Tournelle" to "Notre-Dame Quai de la Tournelle",
        "Sainte-Chapelle" to "Sainte-Chapelle vitraux",
        "Place des Vosges" to "Place des Vosges",
        "Pont des Arts" to "Pont des Arts",
        "Square du Vert-Galant" to "Square du Vert-Galant",
    )

    /** L'idea di Parigi di un posto (dal nome), con la sua giornata da 0. */
    fun ideaAt(place: String): Pair<Int, Paris.Idea>? {
        Paris.DAYS.forEachIndexed { index, day ->
            day.ideas.firstOrNull { it.place.equals(place.trim(), ignoreCase = true) }?.let { return index to it }
        }
        return null
    }

    fun words(idea: Paris.Idea): String = SEARCH[idea.place] ?: idea.place

    /**
     * Le ricerche da fare, in ordine, con quante foto prendere al massimo da ognuna: prima quelle giudicate di qualità,
     * poi quelle con la luce della ripresa, poi tutte le altre.
     */
    fun searches(idea: Paris.Idea): List<Pair<String, Int>> {
        val words = words(idea)
        val light = when (idea.light) {
            Light.SUNRISE -> "sunrise"
            Light.SUNSET, Light.GOLDEN_EVENING -> "sunset"
            Light.BLUE_MORNING, Light.BLUE_EVENING, Light.NIGHT -> "night"
            else -> null
        }
        return listOfNotNull(
            "$words hastemplate:QualityImage" to 4,
            light?.let { "$words $it" to 2 },
            words to COUNT,
        )
    }

    /** L'indirizzo della ricerca: solo immagini, larghe 960 (una delle misure che Commons prepara). */
    fun url(search: String): String =
        "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search" +
            "&gsrnamespace=6&gsrlimit=12&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&iiurlwidth=960" +
            "&iiextmetadatafilter=Artist%7CLicenseShortName&gsrsearch=" +
            URLEncoder.encode("filetype:bitmap $search", "UTF-8")

    /** Le foto trovate su internet, da mostrare nella pagina quando da Commons non ne arriva nessuna. */
    fun webUrl(idea: Paris.Idea): String =
        "https://duckduckgo.com/?iax=images&ia=images&q=" + URLEncoder.encode("${words(idea)} Paris", "UTF-8")

    /**
     * Le foto di una risposta, nell'ordine della ricerca; niente risultati = lista vuota. Un errore di Commons (arriva
     * lo stesso con «200») non è «nessuna foto»: si segnala.
     */
    fun parse(json: String): List<Photo> {
        val answer = JSONObject(json)
        answer.optJSONObject("error")?.let { error("errore ${it.optString("code")}") }
        val pages = answer.optJSONObject("query")?.optJSONArray("pages") ?: return emptyList()
        return (0 until pages.length()).mapNotNull { pages.optJSONObject(it) }
            .sortedBy { it.optInt("index") }
            .mapNotNull { page ->
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
                if (info.optString("mime") != "image/jpeg") return@mapNotNull null
                val image = info.optString("thumburl")
                if (!image.startsWith("https://")) return@mapNotNull null
                val meta = info.optJSONObject("extmetadata")
                fun value(name: String) = plain(meta?.optJSONObject(name)?.optString("value").orEmpty())
                Photo(image, info.optString("descriptionurl"), value("Artist"), value("LicenseShortName"))
            }
    }

    /** L'autore arriva in HTML: resta solo il testo, corto. */
    private fun plain(html: String): String = html.replace(Regex("<[^>]*>"), " ")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ").trim().take(60)

    /** Mette in [found] al massimo [max] foto nuove di [more], senza passare [COUNT]. */
    fun merge(found: List<Photo>, more: List<Photo>, max: Int): List<Photo> {
        val known = found.map { it.image }.toSet()
        return found + more.distinctBy { it.image }.filter { it.image !in known }
            .take(minOf(max, COUNT - found.size))
    }
}
