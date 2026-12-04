package io.github.lumiagg.gestureevo.quicknote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Persistent quick notes: each note has its own floating window. */
object QuickNoteStore {
    private const val PREFS = "quick_note"
    private const val KEY_NOTES = "key_quick_notes"
    private const val LEGACY_KEY = "key_quick_note"
    private const val ID = "id"
    private const val TEXT = "text"
    private const val X = "x"
    private const val Y = "y"
    private const val DOCKED = "docked"
    private const val DOCKED_TO_START = "dockedToStart"
    private const val DOCKED_Y_RATIO = "dockedYRatio"
    private const val ALPHA = "alpha"

    data class Note(
        val id: String,
        val text: String,
        val x: Int,
        val y: Int,
        val docked: Boolean = false,
        val dockedToStart: Boolean = true,
        val dockedYRatio: Float = 0.5f,
        val alpha: Float = 1f,
    )

    fun newId(): String =
        System.currentTimeMillis().toString(36) + "-" + System.nanoTime().toString(36)

    fun loadNotes(context: Context): List<Note> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_NOTES, null)
        if (raw != null) return parse(raw)
        val legacy = prefs.getString(LEGACY_KEY, null) ?: return emptyList()
        val note = runCatching {
            val json = JSONObject(legacy)
            val text = json.optString(TEXT).trim()
            if (text.isEmpty()) null else Note(
                id = newId(),
                text = text,
                x = json.optInt(X, 0),
                y = json.optInt(Y, 0),
                docked = json.optBoolean(DOCKED, false),
                dockedToStart = json.optBoolean(DOCKED_TO_START, true),
                dockedYRatio = json.optDouble(DOCKED_Y_RATIO, 0.5).toFloat(),
            )
        }.getOrNull() ?: return emptyList()
        persist(context, listOf(note))
        prefs.edit().remove(LEGACY_KEY).apply()
        return listOf(note)
    }

    fun saveNote(context: Context, note: Note) {
        val notes = loadNotes(context).toMutableList()
        val index = notes.indexOfFirst { it.id == note.id }
        if (index >= 0) notes[index] = note else notes += note
        persist(context, notes)
    }

    fun updateState(
        context: Context,
        id: String,
        x: Int,
        y: Int,
        docked: Boolean,
        dockedToStart: Boolean,
        dockedYRatio: Float,
    ) {
        val notes = loadNotes(context).toMutableList()
        val index = notes.indexOfFirst { it.id == id }
        if (index < 0) return
        notes[index] = notes[index].copy(
            x = x,
            y = y,
            docked = docked,
            dockedToStart = dockedToStart,
            dockedYRatio = dockedYRatio,
        )
        persist(context, notes)
    }

    fun updateAlpha(context: Context, id: String, alpha: Float) {
        val notes = loadNotes(context).toMutableList()
        val index = notes.indexOfFirst { it.id == id }
        if (index < 0) return
        notes[index] = notes[index].copy(alpha = alpha.coerceIn(0.1f, 1f))
        persist(context, notes)
    }

    fun remove(context: Context, id: String) {
        persist(context, loadNotes(context).filterNot { it.id == id })
    }

    private fun parse(raw: String): List<Note> = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val json = array.optJSONObject(i) ?: continue
                val text = json.optString(TEXT).trim()
                if (text.isEmpty()) continue
                add(
                    Note(
                        id = json.optString(ID).ifEmpty { newId() },
                        text = text,
                        x = json.optInt(X, 0),
                        y = json.optInt(Y, 0),
                        docked = json.optBoolean(DOCKED, false),
                        dockedToStart = json.optBoolean(DOCKED_TO_START, true),
                        dockedYRatio = json.optDouble(DOCKED_Y_RATIO, 0.5).toFloat(),
                        alpha = json.optDouble(ALPHA, 1.0).toFloat().coerceIn(0.1f, 1f),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persist(context: Context, notes: List<Note>) {
        val array = JSONArray()
        notes.forEach { note ->
            array.put(
                JSONObject()
                    .put(ID, note.id)
                    .put(TEXT, note.text)
                    .put(X, note.x)
                    .put(Y, note.y)
                    .put(DOCKED, note.docked)
                    .put(DOCKED_TO_START, note.dockedToStart)
                    .put(DOCKED_Y_RATIO, note.dockedYRatio)
                    .put(ALPHA, note.alpha.toDouble())
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_NOTES, array.toString()).apply()
    }
}
