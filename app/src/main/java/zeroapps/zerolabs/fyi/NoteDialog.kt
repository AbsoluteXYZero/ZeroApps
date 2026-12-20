package zeroapps.zerolabs.fyi

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout

/** Editor for the note of one version of an app. */
object NoteDialog {
    /** [note] holds the version and the text so far. [done] runs after the editor closes. */
    fun show(a: Activity, id: String, label: String, note: Note, done: () -> Unit) {
        fun px(v: Float) = Ui.dp(a, v).toInt()
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(22f), px(22f), px(22f), px(4f))
        }
        box.addView(FitTextView(a, 20f).apply {
            text = label
            typeface = Ui.medium
            setTextColor(Ui.TEXT)
        })
        box.addView(FitTextView(a, 13.5f).apply {
            text = versionTitle(a, note)
            setTextColor(Ui.TEXT2)
            setPadding(0, px(2f), 0, px(12f))
        })
        val field = EditText(a).apply {
            setText(note.text)
            setHint(R.string.note_hint)
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            maxLines = 8
            gravity = Gravity.TOP
            background = GlassDrawable(a, 16f, Ui.ink(0x10))
            setPadding(px(14f), px(10f), px(14f), px(10f))
        }
        box.addView(field)

        fun save(text: String) {
            NoteStore.set(a, id, note.copy(text = text, time = System.currentTimeMillis()))
            done()
        }
        val builder = AlertDialog.Builder(a)
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ -> save(field.text.toString()) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> done() }
            .setCancelable(false)
        if (note.text.isNotEmpty()) builder.setNeutralButton(R.string.delete) { _, _ -> save("") }
        val dialog = builder.create()
        dialog.show()
        Ui.glassDialog(dialog)
        field.requestFocus()
        field.setSelection(field.text.length)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    fun versionTitle(a: Activity, note: Note): String =
        if (note.versionName.isEmpty()) a.getString(R.string.note_no_version)
        else a.getString(R.string.note_version, note.versionName)
}
