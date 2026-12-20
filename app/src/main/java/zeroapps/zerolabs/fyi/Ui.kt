package zeroapps.zerolabs.fyi

import android.app.AlertDialog
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import zeroapps.zerolabs.fyi.uikit.M3
import zeroapps.zerolabs.fyi.uikit.M3Background
import zeroapps.zerolabs.fyi.uikit.M3Dialog
import zeroapps.zerolabs.fyi.uikit.M3Surface

/**
 * Colors, fonts and look of Zero Apps. Material 3 Expressive itself (colors, surfaces, windows) is in the shared
 * android-ui-kit ([M3]). This file has the Zero Apps themes on top of it, and short names for the other code.
 */
object Ui {
    /** Material 3 Expressive: tonal surfaces and large shapes. */
    const val EXPRESSIVE = true

    val primary get() = M3.primary
    val secondary get() = M3.secondary
    val tertiary get() = M3.tertiary
    val base get() = M3.base
    val light get() = M3.light
    val amoled get() = M3.amoled
    val aurora get() = M3.aurora
    val auroraColors get() = M3.auroraColors
    val auroraStrength get() = M3.auroraStrength
    val translucent get() = M3.translucent
    val primaryContainer get() = M3.primaryContainer
    val onPrimaryContainer get() = M3.onPrimaryContainer
    val secondaryContainer get() = M3.secondaryContainer
    val onSecondaryContainer get() = M3.onSecondaryContainer
    val surfaceContainer get() = M3.surfaceContainer
    val surfaceContainerHigh get() = M3.surfaceContainerHigh
    val TEXT get() = M3.TEXT
    val TEXT2 get() = M3.TEXT2
    val TEXT3 get() = M3.TEXT3
    val ON_ACCENT get() = M3.ON_ACCENT
    val WARN get() = M3.WARN
    val HOT get() = M3.HOT
    val OK get() = M3.OK
    val TRACK get() = M3.TRACK
    val card get() = M3.card
    val dialogBlur get() = M3.dialogBlur
    val dialogSolid get() = M3.dialogSolid
    val surface get() = M3.surface
    val hintFill get() = M3.hintFill
    val hintText get() = M3.hintText
    fun ink(alpha: Int) = M3.ink(alpha)

    val medium: Typeface get() = M3.medium
    val bold: Typeface get() = M3.bold
    val heavy: Typeface get() = M3.heavy
    val regular: Typeface get() = M3.regular

    /** The applied Zero Apps theme (null: none yet). */
    var theme: Theme? = null; private set

    private fun mode(t: Theme) = when (t) {
        Theme.SYSTEM -> M3.Mode.SYSTEM
        Theme.LIGHT -> M3.Mode.LIGHT
        Theme.STANDARD -> M3.Mode.DARK
        Theme.GRAPHITE -> M3.Mode.GRAPHITE
        Theme.AMOLED -> M3.Mode.AMOLED
    }

    fun init(ctx: Context) {
        if (theme == null) apply(ctx, Prefs(ctx).theme())
    }

    /** The theme [t] after a look at the dark mode of Android (for [Theme.SYSTEM]). */
    fun resolve(ctx: Context, t: Theme): Theme = when (M3.resolve(ctx, mode(t))) {
        M3.Mode.LIGHT -> Theme.LIGHT
        M3.Mode.GRAPHITE -> Theme.GRAPHITE
        M3.Mode.AMOLED -> Theme.AMOLED
        else -> Theme.STANDARD
    }

    fun isCurrent(ctx: Context, t: Theme) = theme == t && M3.isCurrent(ctx, mode(t), Prefs(ctx).translucent)

    fun apply(ctx: Context, t: Theme) {
        theme = t
        M3.apply(ctx, mode(t), Prefs(ctx).translucent)
    }

    fun withAlpha(color: Int, a: Float) = M3.withAlpha(color, a)
    fun mix(a: Int, b: Int, t: Float) = M3.mix(a, b, t)
    fun dp(ctx: Context, v: Float) = M3.dp(ctx, v)
    fun sp(ctx: Context, v: Float) = M3.sp(ctx, v)
    fun textPaint(ctx: Context, sizeSp: Float, face: Typeface = regular, color: Int = TEXT) = M3.textPaint(ctx, sizeSp, face, color)
    fun ripple(ctx: Context, radiusDp: Float, insetH: Float = 0f, insetV: Float = 0f) = M3.ripple(ctx, radiusDp, insetH, insetV)
    fun pill(ctx: Context, fill: Int, stroke: Int = 0, radiusDp: Float = 100f) = M3.pill(ctx, fill, stroke, radiusDp)

    val openDialogs get() = M3Dialog.count
    fun forgetDialogs() = M3Dialog.forget()
    var onDialogsClosed: (() -> Unit)?
        get() = M3Dialog.onAllClosed
        set(v) { M3Dialog.onAllClosed = v }

    /** Style a window: tonal background, blur of the screen behind it (Android 12 and newer), clicks, soft edges. */
    fun glassDialog(d: AlertDialog) = M3Dialog.style(d)
}

/** Surface of cards, bars and windows, from the kit ([M3Surface]). */
typealias GlassDrawable = M3Surface
/** Window background with soft colored spots, from the kit ([M3Background]). */
typealias AuroraDrawable = M3Background
