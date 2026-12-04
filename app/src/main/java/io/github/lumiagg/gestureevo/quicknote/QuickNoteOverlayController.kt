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

    fun onOrientationChanged() {
        windows.values.forEach { it.onOrientationChanged() }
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
        val density = context.resources.displayMetrics.density
        val screenWidth = context.resources.displayMetrics.widthPixels
        val screenHeight = context.resources.displayMetrics.heightPixels
        val index = windows.size
        val placed = if (!note.docked && note.x < 0 && note.y < 0) {
            val step = (24 * density).toInt().coerceAtLeast(1)
            val maxX = (screenWidth - 280 * density).toInt().coerceAtLeast(0)
            val maxY = (screenHeight - 120 * density).toInt().coerceAtLeast(0)
            val columns = ((maxX - 24 * density).toInt() / step).coerceAtLeast(1)
            note.copy(
                x = ((24 * density).toInt() + (index % columns) * step).coerceAtMost(maxX),
                y = ((160 * density).toInt() + (index / columns) * step).coerceAtMost(maxY),
            )
        } else {
            note
        }
        if (placed != note) {
            QuickNoteStore.saveNote(context, placed)
        }
        val window = QuickNoteFloatingWindow(
            appContext = context,
            scope = scope,
            onStateChanged = { x, y, docked, dockedToStart, dockedYRatio ->
                QuickNoteStore.updateState(
                    context = context,
                    id = placed.id,
                    x = x,
                    y = y,
                    docked = docked,
                    dockedToStart = dockedToStart,
                    dockedYRatio = dockedYRatio,
                )
            },
            onClosed = {
                QuickNoteStore.remove(context, placed.id)
                windows.remove(placed.id)
            },
            onAlphaChanged = { value ->
                QuickNoteStore.updateAlpha(context, placed.id, value)
            },
        )
        windows[placed.id] = window
        window.show(placed)
    }
}
