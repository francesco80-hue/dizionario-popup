package it.francesco.dizionariopopup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import org.json.JSONArray
import java.text.Normalizer
import java.util.Locale

data class Entry(
    val word: String,
    val pos: String,
    val definition: String,
    val synonyms: List<String>,
    val examples: List<String>,
    val encyclopedia: String,
    val aliases: List<String> = emptyList()
) {
    val hasEtymology: Boolean
        get() = encyclopedia.contains("Etimologia", ignoreCase = true) ||
                encyclopedia.contains("Origine", ignoreCase = true) ||
                encyclopedia.contains("Deriva", ignoreCase = true) ||
                encyclopedia.contains("Dal latino", ignoreCase = true) ||
                encyclopedia.contains("Dal greco", ignoreCase = true)
}

object Dictionary {
    private const val DATABASE_NAME = "dictionary.db"
    private const val MISSING_DEF_REPLACEMENT =
        "Definizione non ancora presente nel database offline. Consulta i sinonimi o approfondisci online qui sotto."

    @Synchronized
    fun find(context: Context, query: String): Entry? {
        val q = fold(query)
        if (q.isBlank()) return null
        val database = openDatabase(context)
        return try {
            val escapedPrefix = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            findByKey(database, "SELECT id, word, pos, definition, synonyms, examples, encyclopedia FROM entries WHERE word_key = ? LIMIT 1", q)
                ?: findByKey(database, "SELECT e.id, e.word, e.pos, e.definition, e.synonyms, e.examples, e.encyclopedia FROM aliases a JOIN entries e ON e.id = a.entry_id WHERE a.alias_key = ? LIMIT 1", q)
                ?: findByKey(database, "SELECT id, word, pos, definition, synonyms, examples, encyclopedia FROM entries WHERE word_key LIKE ? ESCAPE '\\' ORDER BY word_key LIMIT 1", escapedPrefix)
        } finally {
            database.close()
        }
    }

    @Synchronized
    fun installDatabase(context: Context, downloaded: File): Boolean {
        val check = SQLiteDatabase.openDatabase(downloaded.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            check.rawQuery("SELECT word_key FROM entries LIMIT 1", null).use { cursor ->
                if (!cursor.moveToFirst()) return false
            }
        } finally {
            check.close()
        }
        val target = context.getDatabasePath(DATABASE_NAME)
        target.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val backup = File(target.parentFile, "$DATABASE_NAME.previous")
        if (target.exists() && !target.renameTo(backup)) return false
        if (!downloaded.renameTo(target)) {
            if (backup.exists()) backup.renameTo(target)
            return false
        }
        backup.delete()
        return true
    }

    private fun openDatabase(context: Context): SQLiteDatabase {
        val target = context.getDatabasePath(DATABASE_NAME)
        if (!target.exists()) {
            target.parentFile?.let { if (!it.exists()) it.mkdirs() }
            context.assets.open(DATABASE_NAME).use { input ->
                target.outputStream().use { output -> input.copyTo(output, bufferSize = 32 * 1024) }
            }
        }
        return SQLiteDatabase.openDatabase(target.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
    }

    private fun findByKey(database: SQLiteDatabase, sql: String, key: String): Entry? {
        database.rawQuery(sql, arrayOf(key)).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val rawDef = cursor.getString(3).orEmpty()
            val cleanDef = if (rawDef.contains("definizione mancante", ignoreCase = true)) {
                MISSING_DEF_REPLACEMENT
            } else {
                rawDef
            }
            val rawEnc = cursor.getString(6).orEmpty()
            val cleanEnc = rawEnc.replace(
                Regex("""(?i)\bPronuncia\s*:"""),
                "Trascrizione fonetica (IPA):"
            )
            return Entry(
                word = cursor.getString(1),
                pos = cursor.getString(2),
                definition = cleanDef,
                synonyms = parseList(cursor.getString(4)),
                examples = parseList(cursor.getString(5)),
                encyclopedia = cleanEnc,
                aliases = emptyList()
            )
        }
    }

    private fun parseList(value: String?): List<String> =
        if (value.isNullOrBlank()) emptyList() else {
            val array = JSONArray(value)
            (0 until array.length()).map { array.getString(it) }
        }

    private fun fold(value: String): String =
        Normalizer.normalize(value.trim().lowercase(Locale.ITALIAN), Normalizer.Form.NFD)
            .replace("\\p{Mn}+".toRegex(), "")
            .replace('’', '\'')
            .trim()
}
