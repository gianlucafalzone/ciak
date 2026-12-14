package app.ciak

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** I progetti (progetti.json nella memoria privata dell'app) e le piccole preferenze. */
class Store private constructor(context: Context) {

    companion object {
        @Volatile private var instance: Store? = null
        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance = it }
        }

        fun json(projects: List<Project>): String =
            JSONObject().put("progetti", JSONArray().apply { projects.forEach { put(it.toJson()) } }).toString()

        fun parse(text: String): List<Project> = runCatching {
            val a = JSONObject(text).getJSONArray("progetti")
            (0 until a.length()).mapNotNull { runCatching { Project.parse(a.getJSONObject(it)) }.getOrNull() }
        }.getOrDefault(emptyList())
    }

    private val file = File(context.filesDir, "progetti.json")
    val prefs: SharedPreferences = context.getSharedPreferences("ciak", Context.MODE_PRIVATE)
    private var cache: List<Project>? = null

    @Synchronized
    fun projects(): List<Project> = cache ?: (if (file.exists()) parse(file.readText()) else emptyList()).also { cache = it }

    fun project(id: String?): Project? = projects().firstOrNull { it.id == id }

    @Synchronized
    private fun write(list: List<Project>) {
        cache = list
        val tmp = File(file.parentFile, "progetti.json.tmp")
        tmp.writeText(json(list))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    @Synchronized
    fun save(project: Project) {
        val list = projects()
        write(if (list.any { it.id == project.id }) list.map { if (it.id == project.id) project else it } else list + project)
    }

    @Synchronized
    fun delete(id: String) = write(projects().filter { it.id != id })

    /** Cambia un progetto letto adesso (non una copia vecchia) e lo salva. */
    @Synchronized
    fun update(id: String, change: (Project) -> Project): Project? {
        val p = project(id) ?: return null
        return change(p).also { save(it) }
    }

    /** Gli obiettivi già scritti nelle riprese, per sceglierli con un tocco. */
    fun lenses(): List<String> = projects().flatMap { p -> p.shots.map { it.lens } }.filter { it.isNotBlank() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(8)
}
