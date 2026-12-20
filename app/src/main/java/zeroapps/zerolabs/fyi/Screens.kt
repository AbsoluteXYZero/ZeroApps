package zeroapps.zerolabs.fyi

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowInsetsController
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import zeroapps.zerolabs.fyi.uikit.Haptics

/* Shared parts of the screens that open from the main screen: the event log and the Play library. */

/** Call before super.onCreate(). */
internal fun Activity.applyAppTheme() {
    val theme = Prefs(this).theme()
    Kit.init(this)
    if (!Ui.isCurrent(this, theme)) Ui.apply(this, theme)
    setTheme(if (Ui.light) R.style.AppTheme_Light else R.style.AppTheme)
}

/** Draw behind the system bars, with icons that stay visible on the theme's background. */
@Suppress("DEPRECATION")
internal fun Activity.setupEdgeToEdge() {
    window.setBackgroundDrawable(if (Ui.aurora) AuroraDrawable() else ColorDrawable(Ui.base))
    window.setDecorFitsSystemWindows(false)
    window.isNavigationBarContrastEnforced = false
    window.isStatusBarContrastEnforced = false
    val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
    window.decorView.windowInsetsController?.setSystemBarsAppearance(if (Ui.light) lightBars else 0, lightBars)
}

/** Top row with a back arrow and a title. The caller adds its own buttons at the end. */
internal fun Activity.titleBar(title: Int): LinearLayout {
    fun px(v: Float) = Ui.dp(this, v).toInt()
    val bar = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(8f), px(8f), px(8f), 0)
    }
    /* [ZeroLabs] 2026-12-20 3:30 PM - edited: chevron without a container */
    bar.addView(ImageView(this).apply {
        setImageResource(R.drawable.ic_back)
        imageTintList = ColorStateList.valueOf(Ui.TEXT)
        val inset = px(10f)
        setPadding(inset, inset, inset, inset)
        foreground = Ui.ripple(this@titleBar, 100f)
        contentDescription = getString(R.string.back)
        setOnClickListener { finish() }
        Haptics.onClick(this)
    }, LinearLayout.LayoutParams(px(48f), px(48f)).apply { rightMargin = px(8f) })
    bar.addView(FitTextView(this, 22f).apply {
        setText(title)
        typeface = Ui.medium
        setTextColor(Ui.TEXT)
        setPadding(px(4f), 0, px(8f), 0)
    }, LinearLayout.LayoutParams(0, -2, 1f))
    return bar
}

/* [ZeroLabs] 2026-12-19 11:13 PM - edited: labels without a background */
/** A button that is only a label in the accent color. It gets smaller when its space is too narrow. */
internal fun Activity.textButton(title: String, color: Int = Ui.primary, onClick: () -> Unit): TextView =
    FitTextView(this, 15f).apply {
        text = title
        typeface = Ui.medium
        gravity = Gravity.CENTER
        setTextColor(color)
        val side = Ui.dp(context, 10f).toInt()
        setPadding(side, 0, side, 0)
        foreground = Ui.ripple(context, 12f)
        setOnClickListener { onClick() }
        Haptics.onClick(this)
    }

/* [ZeroLabs] 2026-12-19 11:22 PM - added: outlined button */
/** A button with a thin outline, an icon and a label. For the few places that lead to another screen. */
internal fun Activity.outlineButton(title: String, icon: Int, onClick: () -> Unit): View {
    fun px(v: Float) = Ui.dp(this, v).toInt()
    return LinearLayout(this).apply {
        gravity = Gravity.CENTER
        setPadding(px(10f), 0, px(10f), 0)
        background = GradientDrawable().apply {
            cornerRadius = Ui.dp(context, 13f)
            setStroke(px(1.3f).coerceAtLeast(1), Ui.withAlpha(Ui.primary, 0.55f))
        }
        foreground = Ui.ripple(context, 13f)
        addView(ImageView(context).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(Ui.primary)
        }, LinearLayout.LayoutParams(px(22f), px(22f)).apply { rightMargin = px(8f) })
        addView(FitTextView(context, 15f).apply {
            text = title
            typeface = Ui.medium
            setTextColor(Ui.primary)
        })
        contentDescription = title
        setOnClickListener {
            Haptics.play(Haptics.Kind.TAP)
            onClick()
        }
        // Not Haptics.onClick: its press effect would change the corners of the outline.
    }
}

/** One filter or sort option. The selected one is bold and in the accent color. [dot] is the color of a source. */
internal fun Activity.optionLabel(title: String, selected: Boolean, dot: Int? = null, onClick: () -> Unit): TextView =
    TextView(this).apply {
        text = title
        textSize = 14f
        typeface = if (selected) Ui.bold else Ui.medium
        gravity = Gravity.CENTER
        maxLines = 1
        isSelected = selected
        setTextColor(if (selected) Ui.primary else Ui.TEXT2)
        val side = Ui.dp(context, 9f).toInt()
        setPadding(side, 0, side, 0)
        foreground = Ui.ripple(context, 12f)
        if (dot != null) {
            val size = Ui.dp(context, 8f).toInt()
            val circle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(dot)
                setSize(size, size)
            }
            setCompoundDrawablesRelativeWithIntrinsicBounds(circle, null, null, null)
            compoundDrawablePadding = Ui.dp(context, 7f).toInt()
        }
        setOnClickListener { onClick() }
        Haptics.onClick(this, Haptics.Kind.TICK)
    }

/** Height of a row of [optionLabel]s. */
internal fun Activity.optionParams() = LinearLayout.LayoutParams(-2, Ui.dp(this, 36f).toInt())

/** A thin line between two parts of a card. */
internal fun Activity.divider() = View(this).apply { setBackgroundColor(Ui.ink(0x1F)) }

internal fun View.setVisible(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}
