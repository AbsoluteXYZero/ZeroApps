package zeroapps.zerolabs.fyi

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.view.View
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import zeroapps.zerolabs.fyi.uikit.Haptics

/** "Install with": the Android installer, or another installer app on this phone. */
internal fun MainActivity.installWithDialog() {
    val current = prefs.installWith
    var picked = current
    val group = RadioGroup(this).apply { setPadding(dp(20f), dp(6f), dp(20f), 0) }
    group.addView(TextView(this).apply {
        setText(R.string.iw_text)
        textSize = 13.5f
        setTextColor(Ui.TEXT2)
        setPadding(dp(4f), 0, 0, dp(8f))
    })

    fun option(label: String, value: String) = group.addView(RadioButton(this).apply {
        id = View.generateViewId()
        text = label
        textSize = 16f
        setTextColor(Ui.TEXT)
        buttonTintList = ColorStateList.valueOf(Ui.primary)
        minHeight = dp(48f)
        isChecked = value == current
        setOnClickListener {
            Haptics.play(Haptics.Kind.TICK)
            picked = value
        }
    })

    option(getString(R.string.iw_android), "")
    for (choice in ExternalInstaller.choices(this)) {
        option(choice.label, choice.component.flattenToString())
    }

    val dialog = AlertDialog.Builder(this)
        .setTitle(R.string.iw_title)
        .setView(ScrollView(this).apply { addView(group) })
        .setPositiveButton(android.R.string.ok) { _, _ -> prefs.installWith = picked }
        .setNegativeButton(android.R.string.cancel, null)
        .create()
    dialog.setCanceledOnTouchOutside(false)
    dialog.show()
    Ui.glassDialog(dialog)
}
