package io.github.lumiagg.gestureevo.quicknote

import android.content.Context
import kotlinx.coroutines.CoroutineScope

/** Owns the single quick-note overlay and keeps its persisted text/position in sync. */
class QuickNoteOverlayController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private var window: QuickNoteFloatingWindow? = null

    fun show(text: String, x: Int, y: Int) {
        val note = QuickNoteStore.Note(text, x, y)
        QuickNoteStore.save(context, note)
        show(note)
    }

    fun restore() {
        QuickNoteStore.load(context)?.let(::show)
    }

    fun hide() {
        window?.hide()
        window = null
    }

    private fun show(note: QuickNoteStore.Note) {
        val target = window ?: QuickNoteFloatingWindow(
            appContext = context,
            scope = scope,
            onMoved = { x, y -> QuickNoteStore.updatePosition(context, x, y) },
            onClosed = {
                QuickNoteStore.clear(context)
                window = null
            },
        ).also { window = it }
        target.show(note)
    }
}
