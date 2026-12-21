package it.francesco.dizionariopopup

import android.content.Context
import org.json.JSONArray

object SearchHistory {
    private const val PREFS = "dictionary_search_history"
    private const val KEY_ITEMS = "recent_words"
    private const val MAX_ITEMS = 5

    fun add(context: Context, word: String) {
        val clean = word.trim()
        if (clean.isBlank()) return
        val current = getAll(context).toMutableList()
        current.removeAll { it.equals(clean, ignoreCase = true) }
        current.add(0, clean)
        val trimmed = current.take(MAX_ITEMS)
        val array = JSONArray()
        trimmed.forEach { array.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, array.toString())
            .apply()
    }

    fun getAll(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optString(it).takeIf { s -> s.isNotBlank() } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ITEMS)
            .apply()
    }
}
