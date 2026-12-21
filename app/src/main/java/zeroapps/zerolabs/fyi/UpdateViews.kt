package zeroapps.zerolabs.fyi

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import zeroapps.zerolabs.fyi.uikit.Haptics

/** Two-part slider: "All apps" and "Updates". The second part shows a spinner in place of its number during a check. */
@SuppressLint("ViewConstructor")
internal class ModeSlider(private val a: Activity, private val onChange: (Boolean) -> Unit) : FrameLayout(a) {
    private val thumb = View(a)
    private val left = Side()
    private val right = Side()
    private var updates = false

    private inner class Side {
        val label = FitTextView(a, 15f).apply { gravity = Gravity.CENTER }
        val spinner = ProgressBar(a).apply { indeterminateTintList = ColorStateList.valueOf(Ui.primary) }
        val box = LinearLayout(a).apply {
            gravity = Gravity.CENTER
            setPadding(px(8f), 0, px(8f), 0)
            addView(label)
            addView(spinner, LinearLayout.LayoutParams(px(15f), px(15f)).apply { leftMargin = px(5f) })
        }
    }

    private fun px(v: Float) = Ui.dp(a, v).toInt()

    init {
        background = pill(Ui.surfaceContainer)
        thumb.background = pill(Ui.secondaryContainer)
        addView(thumb)
        val sides = LinearLayout(a)
        sides.addView(left.box, LinearLayout.LayoutParams(0, -1, 1f))
        sides.addView(right.box, LinearLayout.LayoutParams(0, -1, 1f))
        addView(sides, LayoutParams(-1, -1))
        left.box.setOnClickListener { choose(false) }
        right.box.setOnClickListener { choose(true) }
    }

    private fun pill(color: Int) = GradientDrawable().apply {
        cornerRadius = Ui.dp(a, 24f)
        setColor(color)
    }

    private fun choose(value: Boolean) {
        if (value == updates) return
        Haptics.play(Haptics.Kind.TICK)
        onChange(value)
    }

    fun show(updates: Boolean, apps: String, updatesLabel: String, checking: Boolean) {
        val moved = this.updates != updates
        this.updates = updates
        left.label.text = apps
        right.label.text = updatesLabel
        left.spinner.setVisible(false)
        right.spinner.setVisible(checking)
        style(left, !updates)
        style(right, updates)
        if (moved) thumb.animate().translationX(thumbX()).setDuration(180).start() else thumb.translationX = thumbX()
    }

    private fun style(side: Side, selected: Boolean) {
        side.label.typeface = if (selected) Ui.bold else Ui.medium
        side.label.setTextColor(if (selected) Ui.onSecondaryContainer else Ui.TEXT2)
        side.box.isSelected = selected
    }

    private fun thumbX() = if (updates) width / 2f else 0f

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val gap = px(4f)
        thumb.layout(gap, gap, width / 2 - gap, height - gap)
        if (changed) thumb.translationX = thumbX()
    }
}

/** One row of the updates list. It has the same container as a row of the app list. */
@SuppressLint("ViewConstructor")
internal class UpdateRow(private val a: Activity, private val onUpdate: (AppUpdate) -> Unit) : FrameLayout(a) {
    private val ring = RingView(a)
    private fun px(v: Float) = Ui.dp(a, v).toInt()
    private val shape = GradientDrawable().apply { setColor(Ui.surfaceContainer) }
    private val icon = ImageView(a)
    private val name = FitTextView(a, 16f).apply { typeface = Ui.medium; setTextColor(Ui.TEXT) }
    private val mark = TextView(a).apply { textSize = 12.5f; typeface = Ui.medium; maxLines = 1 }
    /* [ZeroLabs] 2026-12-21 12:35 PM - edited: long versions keep their size and scroll */
    private val versions = ScrollText(a, 13f).apply { setTextColor(Ui.TEXT2) }
    private val button = ImageView(a).apply {
        setImageResource(R.drawable.ic_update)
        imageTintList = ColorStateList.valueOf(Ui.primary)
        contentDescription = a.getString(R.string.up_update)
        setPadding(px(11f), px(11f), px(11f), px(11f))
        background = Ui.ripple(a, 100f)
    }

    init {
        val card = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = shape
            setPadding(px(14f), px(12f), px(6f), px(12f))
        }
        card.addView(icon, LinearLayout.LayoutParams(px(44f), px(44f)))
        val firstLine = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(name)
            addView(mark, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(7f) })
        }
        card.addView(LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14f), 0, px(8f), 0)
            addView(firstLine)
            addView(versions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(3f) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(FrameLayout(a).apply {
            addView(button, LayoutParams(-1, -1))
            addView(ring, LayoutParams(px(25f), px(25f), Gravity.CENTER))
        }, LinearLayout.LayoutParams(px(44f), px(44f)))
        addView(card, LayoutParams(-1, -2).apply { leftMargin = px(12f); rightMargin = px(12f); bottomMargin = px(2f) })
    }

    /** [selected] is null while the user does not select apps. */
    fun show(update: AppUpdate, priority: Boolean, hasNote: Boolean, selected: Boolean?, first: Boolean, last: Boolean) {
        val big = Ui.dp(a, 26f)
        val small = Ui.dp(a, 6f)
        val top = if (first) big else small
        val bottom = if (last) big else small
        shape.cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)

        icon.setImageBitmap(Icons.get(a, update.pkg, px(44f)) { icon.setImageBitmap(Icons.get(a, update.pkg, px(44f)) {}) })
        name.text = update.label
        val marks = ArrayList<String>()
        if (priority) marks += "★"
        if (update.beta) marks += a.getString(R.string.up_beta)
        if (update.disabled) marks += a.getString(R.string.up_disabled)
        mark.text = marks.joinToString(" ")
        mark.setTextColor(if (priority) Ui.WARN else if (update.beta) Ui.OK else Ui.TEXT3)
        val change = update.oldVersion + " → " + update.newVersion
        val state = InstallMonitor.state(update.pkg)
        val line = when (state) {
            InstallState.Waiting -> a.getString(R.string.run_waiting)
            is InstallState.Running -> a.getString(R.string.run_progress, state.percent)
            is InstallState.Failed -> a.getString(state.reason)
            null -> change
        }
        versions.text = if (hasNote) "$line · ✎" else line
        versions.setTextColor(if (state is InstallState.Failed) Ui.WARN else Ui.TEXT2)
        showAction(update, state, selected)
    }

    /** The right side: a selection circle, the live state, or the update button. */
    private fun showAction(update: AppUpdate, state: InstallState?, selected: Boolean?) {
        val running = state as? InstallState.Running
        ring.setVisible(running != null && selected == null)
        button.setVisible(running == null || selected != null)
        if (running != null) ring.percent = running.percent
        val (image, color) = when {
            selected == true -> R.drawable.ic_selected to Ui.primary
            selected == false -> R.drawable.ic_unselected to Ui.TEXT3
            state == InstallState.Waiting -> R.drawable.ic_clock to Ui.TEXT2
            state is InstallState.Failed -> R.drawable.ic_warning to Ui.WARN
            else -> R.drawable.ic_update to Ui.primary
        }
        button.setImageResource(image)
        button.imageTintList = ColorStateList.valueOf(color)
        // While selecting, a tap anywhere on the row selects it. A failed update can be tried again.
        if (selected != null || state == InstallState.Waiting) {
            button.setOnClickListener(null)
            button.isClickable = false
            return
        }
        button.setOnClickListener {
            Haptics.play(Haptics.Kind.TAP)
            onUpdate(update)
        }
    }
}

/* [ZeroLabs] 2026-12-20 2:11 PM - added: ring with the real progress */
/** A ring that fills with the progress of an install. */
internal class RingView(ctx: Context) : View(ctx) {
    private val area = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dp(ctx, 3.2f)
        strokeCap = Paint.Cap.ROUND
    }
    var percent = 0
        set(value) {
            field = value
            contentDescription = "$value %"
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val edge = paint.strokeWidth / 2
        area.set(edge, edge, width - edge, height - edge)
        paint.color = Ui.withAlpha(Ui.primary, 0.22f)
        canvas.drawArc(area, 0f, 360f, false, paint)
        paint.color = Ui.primary
        // A short arc at the start shows that the install runs.
        canvas.drawArc(area, -90f, 3.6f * percent.coerceAtLeast(3), false, paint)
    }
}

/** A dialog with the apps of one of the user's lists, each with a button that takes it off the list. */
internal fun Activity.updateListDialog(title: Int, text: Int, entries: List<Pair<String, String>>, remove: (String) -> Unit) {
    fun px(v: Float) = Ui.dp(this, v).toInt()
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(24f), px(4f), px(24f), 0)
    }
    box.addView(TextView(this).apply {
        setText(text)
        textSize = 13.5f
        setTextColor(Ui.TEXT2)
        setPadding(0, 0, 0, px(8f))
    })
    for ((pkg, label) in entries) {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(FitTextView(this, 15.5f).apply { this.text = label; setTextColor(Ui.TEXT) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(textButton(getString(R.string.up_remove)) {
            remove(pkg)
            box.removeView(row)
        }, LinearLayout.LayoutParams(-2, px(46f)))
        box.addView(row)
    }
    val dialog = AlertDialog.Builder(this)
        .setTitle(title)
        .setView(ScrollView(this).apply { addView(box) })
        .setPositiveButton(R.string.close, null)
        .show()
    Ui.glassDialog(dialog)
}
