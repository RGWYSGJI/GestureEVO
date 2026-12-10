package io.github.lumiagg.gestureevo.quicknote

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.gesture.EventBusManager
import io.github.lumiagg.gestureevo.gesture.InspireEvent
import io.github.lumiagg.gestureevo.inspire.ui.showInspireEditBottomSheet
import io.github.lumiagg.gestureevo.pin.PinPoolCategory
import io.github.lumiagg.gestureevo.pin.PinPoolStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Transparent input activity that saves a quick note to the auto-save category. */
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
                saveToAutoSave(input.trim())
            },
        )
        // The sheet lives in its own window; keep a fallback so back also works when the
        // gesture is delivered to the activity instead of the dialog.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val dialog = editDialog
                    if (dialog != null && dialog.isShowing) {
                        dialog.cancel()
                    } else {
                        finish()
                    }
                }
            }
        )
    }

    /** Saves the confirmed text to the auto-save category. */
    private fun saveToAutoSave(text: String) {
        lifecycleScope.launch {
            val pin = try {
                PinPoolStore.addTextPin(
                    context = this@QuickNoteActivity,
                    text = text,
                    category = PinPoolCategory.SCREEN_CONTENT,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (pin != null) {
                EventBusManager.produceInspireEvent(
                    InspireEvent(text = text, skipAutoPin = true)
                )
            } else {
                Toast.makeText(
                    this@QuickNoteActivity,
                    R.string.quick_note_save_to_auto_save_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            }
            finish()
        }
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
