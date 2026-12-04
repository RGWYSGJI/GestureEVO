package io.github.lumiagg.gestureevo.quicknote

import android.content.Context
import org.json.JSONObject

/** Single persistent quick note: text plus the floating window position. */
object QuickNoteStore {
    private const val PREFS = "quick_note"
    private const val KEY = "key_quick_note"
    private const val X = "x"
    private const val Y = "y"

    data class Note(val text: String, val x: Int, val y: Int)

    fun load(context: Context): Note? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val text = json.optString("text").trim()
            if (text.isEmpty()) null else Note(text, json.optInt(X, 0), json.optInt(Y, 0))
        }.getOrNull()
    }

    fun save(context: Context, note: Note) {
        val json = JSONObject()
            .put("text", note.text)
            .put(X, note.x)
            .put(Y, note.y)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, json.toString()).apply()
    }

    fun updatePosition(context: Context, x: Int, y: Int) {
        val note = load(context) ?: return
        save(context, note.copy(x = x, y = y))
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
