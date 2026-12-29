package com.snaix.gitmark

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class Progress(val block: Int = 0, val offset: Int = 0, val percent: Int = 0)
data class Reading(val file: Location, val position: Progress = Progress())

/** Local metadata only. A file's identity includes both ref and path. */
class Library(context: Context) {
    private val prefs = context.getSharedPreferences("gitmark", Context.MODE_PRIVATE)

    init {
        if (!prefs.contains("migrated")) {
            migrate(context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE))
        }
    }

    private fun migrate(old: SharedPreferences) {
        // shared_preferences_android stores string lists as prefixed JSON.
        val entries = old.all
        val stored = entries["flutter.recent_repos"] as? String
        val array = stored?.substringAfter("VGhpcyBpcyB0aGUgcHJlZml4IGZvciBhIGxpc3Qu!", "[]")
        val names = records(array) { GitLink.parse(it.toString())?.repo }
            .distinctBy { it.lowercase(Locale.ROOT) }.take(10)
        prefs.edit {
            if (names.isNotEmpty()) {
                putString("recent", JSONArray(names.map { JSONObject().put("repo", it) }).toString())
            }
            val prefix = "flutter.branch_"
            entries.forEach { (key, value) ->
                if (key.startsWith(prefix) && value is String && value.isNotEmpty()) {
                    GitLink.parse(key.removePrefix(prefix))?.let { putString(branchKey(it.repo), value) }
                }
            }
            putBoolean("migrated", true)
        }
    }

    private fun <T : Any> records(value: String?, decode: (Any) -> T?): List<T> {
        val values = runCatching { JSONArray(value ?: "[]") }.getOrNull() ?: return emptyList()
        return (0 until values.length()).mapNotNull { index ->
            runCatching { decode(values.get(index)) }.getOrNull()
        }
    }

    private fun branchKey(repo: String) = "branch/${repo.lowercase(Locale.ROOT)}"
    fun branch(repo: String) = prefs.getString(branchKey(repo), null)
    fun rememberBranch(repo: String, ref: String) {
        prefs.edit { putString(branchKey(repo), ref) }
    }

    val recent get() = records(prefs.getString("recent", null)) {
        val json = it as JSONObject
        Repository(json.getString("repo"), json.optString("branch"), json.optLong("ownerId"))
            .takeIf { row -> validRepository(row.name) }
    }

    fun remember(repo: Repository) {
        saveRecent((listOf(repo) + recent.filterNot { it.name.equals(repo.name, true) }).take(10))
    }

    fun forget(repo: Repository) {
        saveRecent(recent.filterNot { it.name == repo.name })
    }

    private fun saveRecent(items: List<Repository>) {
        val data = JSONArray(items.map {
            JSONObject().put("repo", it.name).put("branch", it.defaultBranch).put("ownerId", it.ownerId)
        })
        prefs.edit { putString("recent", data.toString()) }
    }

    private fun load(key: String) = records(prefs.getString(key, null)) {
        val json = it as JSONObject
        val file = Location(json.getString("repo"), json.getString("ref"), json.getString("path"))
        if (!validRepository(file.repo) || file.ref.isEmpty() || !file.path.isMarkdown()) return@records null
        Reading(file, Progress(json.optInt("block").coerceAtLeast(0), json.optInt("offset"),
            json.optInt("percent").coerceIn(0, 100)))
    }

    private fun save(key: String, items: List<Reading>) {
        val json = JSONArray(items.map { (file, position) ->
            JSONObject().put("repo", file.repo).put("ref", file.ref).put("path", file.path)
                .put("block", position.block).put("offset", position.offset).put("percent", position.percent)
        })
        prefs.edit { putString(key, json.toString()) }
    }

    val history get() = load("history")
    val bookmarks get() = load("bookmarks")
    fun bookmarked(file: Location) = bookmarks.any { it.file == file }
    fun position(file: Location): Progress = history.find { it.file == file }?.position
        ?: bookmarks.find { it.file == file }?.position ?: Progress()

    fun toggleBookmark(file: Location): Boolean {
        val before = bookmarks
        val add = before.none { it.file == file }
        save("bookmarks", if (add) listOf(Reading(file, position(file))) + before else before.filterNot { it.file == file })
        return add
    }

    fun update(file: Location, position: Progress) {
        val row = Reading(file, position)
        save("history", (listOf(row) + history.filterNot { it.file == file }).take(30))
        val saved = bookmarks
        if (saved.any { it.file == file }) {
            save("bookmarks", saved.map { if (it.file == file) row else it })
        }
    }

    fun clearHistory() {
        prefs.edit {
            remove("history")
            remove("recent")
            prefs.all.keys.filter { it.startsWith("branch/") }.forEach { remove(it) }
        }
    }

    var mode: Int
        get() = prefs.getInt("mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        set(value) { prefs.edit { putInt("mode", value) } }
    var usePalette: Boolean
        get() = prefs.getBoolean("palette", false)
        set(value) { prefs.edit { putBoolean("palette", value) } }
    var images: Boolean
        get() = prefs.getBoolean("images", true)
        set(value) { prefs.edit { putBoolean("images", value) } }
    var fontSize: Int
        get() = prefs.getInt("size", 17).coerceIn(MIN_FONT, MAX_FONT)
        set(value) { prefs.edit { putInt("size", value.coerceIn(MIN_FONT, MAX_FONT)) } }

    companion object {
        const val MIN_FONT = 14
        const val MAX_FONT = 24
    }
}
