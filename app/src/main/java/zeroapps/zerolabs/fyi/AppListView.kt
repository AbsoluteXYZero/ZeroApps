package zeroapps.zerolabs.fyi

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.ListView

/**
 * A list whose fast scroll reacts only at the outer right edge. Android gives the fast scroller a touch area of at
 * least 48 dp and has no setting for it. For a touch that starts left of [EDGE], this list reports a position farther
 * left to the fast scroller, so the touch scrolls or taps as usual. Buttons inside the rows get the real position.
 */
class AppListView(ctx: Context, attrs: AttributeSet? = null) : ListView(ctx, attrs) {
    private companion object {
        /** Width in dp of the area that starts a fast scroll. */
        const val EDGE = 24f
        /** Distance in dp that takes a touch out of the area of the fast scroller. */
        const val SHIFT = 72f
    }

    private var shift = 0f

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val fromRight = width - event.x
            val besideEdge = fromRight > Ui.dp(context, EDGE) && fromRight < Ui.dp(context, EDGE + SHIFT)
            shift = if (besideEdge) Ui.dp(context, SHIFT) else 0f
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean =
        withShift(event) { super.onInterceptTouchEvent(it) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean =
        withShift(event) { super.onTouchEvent(it) }

    private fun withShift(event: MotionEvent, handle: (MotionEvent) -> Boolean): Boolean {
        if (shift == 0f) return handle(event)
        val moved = MotionEvent.obtain(event)
        moved.offsetLocation(-shift, 0f)
        val handled = handle(moved)
        moved.recycle()
        return handled
    }
}
