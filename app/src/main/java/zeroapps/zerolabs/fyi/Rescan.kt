package zeroapps.zerolabs.fyi

import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView

/** The optional full scan in the background. It is a backup for the package broadcasts and is off by default. */
object Rescan {
    private val MINUTES = listOf(0, 30, 60, 360, 720, 1440)

    private fun alarm(ctx: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getForegroundService(ctx, 0, ScanService.fullScanIntent(ctx), flags)
    }

    /** Set the alarm for one interval from now, or cancel it when the rescan is off. */
    fun scheduleNext(ctx: Context) {
        val prefs = Prefs(ctx)
        prefs.rescanNext = System.currentTimeMillis() + prefs.rescanMinutes * 60_000L
        ensure(ctx)
    }

    /** Set the alarm again without moving its planned time. A missed scan starts in a minute. */
    fun ensure(ctx: Context) {
        val prefs = Prefs(ctx)
        val alarms = ctx.getSystemService(AlarmManager::class.java)
        if (prefs.rescanMinutes == 0) {
            alarms.cancel(alarm(ctx))
            return
        }
        val time = prefs.rescanNext.coerceAtLeast(System.currentTimeMillis() + 60_000L)
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarm(ctx))
    }

    private fun title(ctx: Context, minutes: Int): String = when {
        minutes == 0 -> ctx.getString(R.string.rs_off)
        minutes < 60 -> ctx.getString(R.string.rs_minutes, minutes)
        else -> ctx.resources.getQuantityString(R.plurals.rs_hours, minutes / 60, minutes / 60)
    }

    fun showDialog(a: Activity) {
        val prefs = Prefs(a)
        fun px(v: Float) = Ui.dp(a, v).toInt()
        val tint = ColorStateList.valueOf(Ui.primary)
        var minutes = prefs.rescanMinutes

        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(22f), px(4f), px(22f), 0)
        }
        box.addView(TextView(a).apply {
            setText(R.string.rs_text)
            textSize = 13.5f
            setTextColor(Ui.TEXT2)
            setPadding(0, 0, 0, px(8f))
        })
        val group = RadioGroup(a)
        for (option in MINUTES) {
            group.addView(RadioButton(a).apply {
                id = View.generateViewId()
                text = title(a, option)
                textSize = 16f
                setTextColor(Ui.TEXT)
                buttonTintList = tint
                minHeight = px(46f)
                isChecked = option == minutes
                setOnClickListener { minutes = option }
            })
        }
        box.addView(group)
        val noChange = CheckBox(a).apply {
            setText(R.string.rs_no_change)
            textSize = 15f
            setTextColor(Ui.TEXT)
            buttonTintList = tint
            isChecked = prefs.rescanNoChange
        }
        box.addView(noChange)

        val dialog = AlertDialog.Builder(a)
            .setTitle(R.string.rs_title)
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(android.R.string.ok) { _, _ ->
                prefs.rescanMinutes = minutes
                prefs.rescanNoChange = noChange.isChecked
                scheduleNext(a)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
        Ui.glassDialog(dialog)
    }
}
