package zeroapps.zerolabs.fyi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.TextPaint
import android.util.TypedValue
import android.widget.TextView

/** One-line text that gets smaller until it fits. Nothing is cut off. */
object FitText {
    /** Factor (at most 1) that makes [text] fit in [width]. */
    fun scale(paint: Paint, text: String, width: Float): Float {
        val needed = paint.measureText(text)
        if (needed <= width || needed <= 0f) return 1f
        return (width / needed).coerceAtLeast(0.01f)
    }

    /* [ZeroLabs] 2026-12-19 11:54 PM - added: measure again after each size change */
    /**
     * Make the text size of [paint] smaller until [measure] is at most [width]. One calculation is not enough: letter
     * widths are rounded at each size, so a text that is only a little too wide can stay too wide.
     */
    fun shrink(paint: Paint, width: Float, measure: () -> Float) {
        if (width <= 0f) return
        for (attempt in 1..12) {
            val needed = measure()
            if (needed <= width) return
            paint.textSize *= (width / needed).coerceAtMost(0.99f)
        }
    }

    /** Draw [text] on one line within [width]. */
    fun draw(canvas: Canvas, text: String, x: Float, y: Float, paint: Paint, width: Float) {
        val size = paint.textSize
        shrink(paint, width) { paint.measureText(text) }
        canvas.drawText(text, x, y, paint)
        paint.textSize = size
    }
}

/** A TextView on one line that gets smaller until its text fits. Set the size with [maxSizeSp], not with textSize. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class FitTextView(ctx: Context, private val maxSizeSp: Float) : TextView(ctx) {
    init {
        maxLines = 1
        setHorizontallyScrolling(true)
        // Exact letter widths, so that the width follows the text size.
        paintFlags = paintFlags or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
        setTextSize(TypedValue.COMPLEX_UNIT_SP, maxSizeSp)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val full = Ui.sp(context, maxSizeSp)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, full)
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            // One pixel of reserve, because the measured width is rounded.
            val width = (available - 1).coerceAtLeast(1).toFloat()
            val trial = TextPaint(paint)
            FitText.shrink(trial, width) { Layout.getDesiredWidth(text, trial) }
            setTextSize(TypedValue.COMPLEX_UNIT_PX, trial.textSize)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** Dialogs measure their content several times with different widths. Measure again if the last size does not fit. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val tooWide = Layout.getDesiredWidth(text, paint) > w - paddingLeft - paddingRight
        if (tooWide) post { requestLayout() }
    }
}
