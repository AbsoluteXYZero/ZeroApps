package zeroapps.zerolabs.fyi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.text.Layout
import android.text.TextPaint
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.AdapterView
import android.widget.HorizontalScrollView
import android.widget.TextView
import kotlin.math.abs

/**
 * One line of text that the user can drag to the left and right. A text that is only a little too wide gets smaller
 * and fits, as in [FitTextView]. A much longer text, such as the version of Google Messages, would become unreadable,
 * so it keeps its normal size and scrolls.
 */
@SuppressLint("ViewConstructor")
class ScrollText(ctx: Context, private val sizeSp: Float) : HorizontalScrollView(ctx) {
    private companion object {
        /** Below this part of its normal size, a text is too small to read. */
        const val SMALLEST = 0.8f
    }

    private val line = TextView(ctx).apply {
        maxLines = 1
        // Exact letter widths, so that the width follows the text size.
        paintFlags = paintFlags or TextPaint.SUBPIXEL_TEXT_FLAG or TextPaint.LINEAR_TEXT_FLAG
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    }
    private var scrolls = false

    var text: CharSequence
        get() = line.text
        set(value) {
            // A list shows its rows again for many reasons. The position stays while the text is the same.
            if (value.toString() == line.text.toString()) return
            line.text = value
            scrollTo(0, 0)
        }

    init {
        addView(line, LayoutParams(-2, -2))
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        // The faded edge shows that there is more text.
        isHorizontalFadingEdgeEnabled = true
        setFadingEdgeLength(Ui.dp(ctx, 18f).toInt())
        // A list does not react to taps on a row that has a focusable view in it.
        isFocusable = false
    }

    var typeface: Typeface?
        get() = line.typeface
        set(value) { line.typeface = value }

    fun setTextColor(color: Int) = line.setTextColor(color)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            val full = Ui.sp(context, sizeSp)
            val trial = TextPaint(line.paint).apply { textSize = full }
            // One pixel of reserve, because the measured width is rounded.
            val width = (MeasureSpec.getSize(widthMeasureSpec) - 1).coerceAtLeast(1).toFloat()
            FitText.shrink(trial, width) { Layout.getDesiredWidth(line.text, trial) }
            scrolls = trial.textSize < full * SMALLEST
            val size = if (scrolls) full else trial.textSize
            if (abs(line.textSize - size) > 0.01f) line.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    // ---------- touch ----------

    /** A text that fits leaves all touches to the row. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean = scrolls && super.dispatchTouchEvent(event)

    /** The scrolling text takes the touches of its row, so it passes taps and long presses on to the list. */
    private val taps = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            inList { list, row, position -> list.performItemClick(row, position, list.getItemIdAtPosition(position)) }
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            inList { list, row, position ->
                list.onItemLongClickListener?.onItemLongClick(list, row, position, list.getItemIdAtPosition(position))
            }
        }
    })

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        taps.onTouchEvent(event)
        return super.onTouchEvent(event)
    }

    /** Find the list and the row that contain this text. Outside a list, nothing happens. */
    private fun inList(action: (AdapterView<*>, View, Int) -> Unit) {
        var row: View = this
        while (true) {
            val parent = row.parent as? View ?: return
            if (parent is AdapterView<*>) {
                val position = parent.getPositionForView(row)
                if (position != AdapterView.INVALID_POSITION) action(parent, row, position)
                return
            }
            row = parent
        }
    }
}
