package io.github.lumiagg.gestureevo.quicknote

import android.content.Context
import io.github.lumiagg.gestureevo.gesture.QuickNoteEvent
import kotlinx.coroutines.CoroutineScope

/** Owns all quick-note overlays and keeps their text/position in sync. */
class QuickNoteOverlayController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val windows = mutableMapOf<String, QuickNoteFloatingWindow>()

    fun show(event: QuickNoteEvent) {
        show(QuickNoteStore.Note(event.id, event.text, event.x, event.y))
    }

    fun restore() {
        QuickNoteStore.loadNotes(context).forEach(::show)
    }

    fun hide() {
        windows.values.forEach { it.hide() }
        windows.clear()
    }

    private fun show(note: QuickNoteStore.Note) {
        windows[note.id]?.let {
            it.show(note)
            return
        }
        val index = windows.size
        val placed = if (note.x == 0 && note.y == 0) {
            note.copy(x = 24 + index * 24, y = 160 + index * 24)
        } else {
            note
        }
        QuickNoteStore.saveNote(context, placed)
        val window = QuickNoteFloatingWindow(
            appContext = context,
            scope = scope,
            onMoved = { x, y -> QuickNoteStore.updatePosition(context, placed.id, x, y) },
            onClosed = {
                QuickNoteStore.remove(context, placed.id)
                windows.remove(placed.id)
            },
        )
        windows[placed.id] = window
        window.show(placed)
    }
}
