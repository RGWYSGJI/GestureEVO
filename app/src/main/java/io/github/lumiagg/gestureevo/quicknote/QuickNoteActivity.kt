package io.github.lumiagg.gestureevo.quicknote

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.gesture.EventBusManager
import io.github.lumiagg.gestureevo.gesture.QuickNoteEvent
import io.github.lumiagg.gestureevo.inspire.ui.showInspireEditBottomSheet
import kotlinx.coroutines.launch

/** Transparent input activity for creating a quick note. */
class QuickNoteActivity : AppCompatActivity() {

    private var editDialog: BottomSheetDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editDialog = showInspireEditBottomSheet(
            context = this,
            title = getString(R.string.quick_note_title),
            hint = getString(R.string.quick_note_hint),
            scopeText = null,
            defaultText = savedInstanceState?.getString(STATE_DRAFT).orEmpty(),
            showCancelButton = true,
            heightFraction = 0.7f,
            confirmValidator = { input ->
                val empty = input.trim().isEmpty()
                if (empty) {
                    Toast.makeText(this, R.string.quick_note_empty, Toast.LENGTH_SHORT).show()
                }
                !empty
            },
            onCancel = { finish() },
            onConfirm = { input ->
                val text = input.trim()
                val note = QuickNoteStore.Note(
                    id = QuickNoteStore.newId(),
                    text = text,
                    x = -1,
                    y = -1,
                )
                QuickNoteStore.saveNote(this, note)
                lifecycleScope.launch {
                    EventBusManager.produceQuickNoteEvent(
                        QuickNoteEvent(note.id, note.text, note.x, note.y)
                    )
                    finish()
                }
            },
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // The input dialog lives in its own window, so its text is not saved automatically.
        val draft = editDialog?.findViewById<TextView>(R.id.input_field)?.text?.toString()
        if (!draft.isNullOrEmpty()) {
            outState.putString(STATE_DRAFT, draft)
        }
    }

    companion object {
        private const val STATE_DRAFT = "quick_note_draft"
    }
}
