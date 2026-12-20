package zeroapps.zerolabs.fyi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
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

    /** Draw [text] on one line within [width]. */
    fun draw(canvas: Canvas, text: String, x: Float, y: Float, paint: Paint, width: Float) {
        val size = paint.textSize
        paint.textSize = size * scale(paint, text, width)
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
        setTextSize(TypedValue.COMPLEX_UNIT_SP, maxSizeSp)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val full = Ui.sp(context, maxSizeSp)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, full)
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            // One pixel of reserve, because the measured width is rounded.
            val width = (available - 1).coerceAtLeast(1)
            // Not paint.measureText: parts of the text can have their own typeface, which changes the width.
            val scale = width / Layout.getDesiredWidth(text, paint).coerceAtLeast(1f)
            if (scale < 1f) setTextSize(TypedValue.COMPLEX_UNIT_PX, full * scale)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
