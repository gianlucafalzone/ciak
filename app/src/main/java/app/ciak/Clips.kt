package app.ciak

import java.time.OffsetDateTime

/**
 * Il file XML che la Sony scrive accanto a ogni video (PRIVATE/M4ROOT/CLIP/C0001M01.XML): quando è iniziata la
 * registrazione, quanto dura, fotogrammi, risoluzione, profilo (gamma), obiettivo e fotocamera.
 */
object SonyXml {
    /** «C0001M01.XML» → «C0001»; null se non è il file di una clip. */
    fun clipName(file: String): String? =
        Regex("^(.+?)M\\d{2}\\.XML$", RegexOption.IGNORE_CASE).find(file.substringAfterLast('/'))?.groupValues?.get(1)

    private fun tag(xml: String, name: String): String? = Regex("<$name\\b[^>]*>").find(xml)?.value

    private fun attr(tag: String?, name: String): String? =
        tag?.let { Regex("\\b$name=\"([^\"]*)\"").find(it)?.groupValues?.get(1) }

    private fun item(xml: String, name: String): String? =
        Regex("<Item\\s+name=\"$name\"\\s+value=\"([^\"]*)\"").find(xml)?.groupValues?.get(1)

    /** «50p» → 50.0, «23.98p» → 23.98 */
    fun rate(fps: String): Double = Regex("[\\d.]+").find(fps)?.value?.toDoubleOrNull() ?: 0.0

    fun parse(name: String, xml: String): Clip? {
        val date = attr(tag(xml, "CreationDate"), "value") ?: return null
        val start = runCatching { OffsetDateTime.parse(date).toInstant().toEpochMilli() }.getOrNull() ?: return null
        val frame = tag(xml, "VideoFrame")
        val fps = attr(frame, "formatFps") ?: attr(frame, "captureFps") ?: ""
        val capture = attr(frame, "captureFps") ?: ""
        val frames = attr(tag(xml, "Duration"), "value")?.toLongOrNull() ?: 0L
        val layout = tag(xml, "VideoLayout")
        val lens = attr(tag(xml, "Lens"), "modelName") ?: item(xml, "LensModelName") ?: ""
        return Clip(
            name = name,
            start = start,
            seconds = if (rate(fps) > 0) frames / rate(fps) else 0.0,
            fps = fps,
            capture = if (capture != fps) capture else "",
            width = attr(layout, "pixel")?.toIntOrNull() ?: 0,
            height = attr(layout, "numOfVerticalLine")?.toIntOrNull() ?: 0,
            gamma = item(xml, "CaptureGammaEquation") ?: "",
            lens = lens,
            camera = attr(tag(xml, "Device"), "modelName") ?: "",
        )
    }

    /** «S-Log3», «S-Cinetone», «HLG» dal nome che scrive la fotocamera. */
    fun gamma(value: String): String {
        val v = value.lowercase()
        return when {
            v.isEmpty() -> ""
            "s-log3" in v || "slog3" in v -> "S-Log3"
            "s-log2" in v || "slog2" in v -> "S-Log2"
            "cinetone" in v -> "S-Cinetone"
            "hlg" in v -> "HLG"
            "709" in v -> "Standard"
            else -> value
        }
    }

    /** «4K 50p · S-Cinetone», «Full HD 100p → 25p» */
    fun describe(clip: Clip): String {
        val size = when {
            clip.width >= 3800 -> "4K"
            clip.width >= 1900 -> "Full HD"
            clip.width > 0 -> "${clip.width}×${clip.height}"
            else -> ""
        }
        val fps = if (clip.capture.isNotEmpty()) "${clip.capture} → ${clip.fps}" else clip.fps
        return listOf("$size $fps".trim(), gamma(clip.gamma)).filter { it.isNotEmpty() }.joinToString(" · ")
    }
}

/** Le clip e i ciak: ogni clip va alla ripresa del ciak battuto subito prima. */
object Matcher {
    /** L'orologio del telefono e quello della fotocamera possono essere un po' diversi. */
    const val EARLY = 3 * 60_000L
    /** Dopo mezz'ora un ciak non vale più. */
    const val LATE = 30 * 60_000L

    fun match(shots: List<Shot>, clips: List<Clip>): List<Clip> {
        val takes = shots.flatMap { s -> s.takes.map { it to s.id } }.sortedBy { it.first }
        val ids = shots.map { it.id }.toSet()
        return clips.map { c ->
            if (c.manual && (c.shot.isEmpty() || c.shot in ids)) c
            else c.copy(shot = takes.lastOrNull { it.first <= c.start + EARLY && c.start - it.first <= LATE }?.second ?: "",
                manual = false)
        }
    }

    /** Aggiunge le clip lette a quelle del progetto (le stesse non si ripetono e tengono la ripresa scelta a mano). */
    fun merge(project: Project, read: List<Clip>): Project {
        val old = project.clips.associateBy { it.key }
        val all = project.clips + read.filter { it.key !in old }
        return project.copy(clips = match(project.shots, all.sortedBy { it.start }))
    }
}
