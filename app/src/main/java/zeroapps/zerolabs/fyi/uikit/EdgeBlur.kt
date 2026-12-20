// Copied from github.com/Xtratter/android-ui-kit (v1.1) — edit there and re-run install.sh
package zeroapps.zerolabs.fyi.uikit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.ScrollView

/**
 * Soft edges like in Telegram: scrolling content near the top and bottom edges is progressively blurred (stronger
 * towards the edge) and fades into the background. The container draws the blur itself in the same frame as the
 * content, so nothing lags behind at any scroll speed. Android 12+; below that — only the fade.
 *
 * Usage: `EdgeBlur.wrap(listView, bandDp = 56f, fadeTop = bgColor)` — replaces the view in its parent with a
 * wrapper; `alwaysTop`/`alwaysBottom` keep the bands even when there is nothing to scroll, `dissolve` makes the
 * edges transparent (for dialogs), `topBand`/`bottomBand` (px) can be changed later, e.g. from window insets.
 */
@SuppressLint("ViewConstructor")
class EdgeBlur(ctx: Context, private val fadeTop: Int, private val fadeBottom: Int) : FrameLayout(ctx),
    android.view.ViewTreeObserver.OnPreDrawListener {

    companion object {
        /** Put the scrollable [target] into a container with soft edges of the height [bandDp]. */
        fun wrap(target: View, bandDp: Float, fadeTop: Int, fadeBottom: Int = fadeTop): EdgeBlur? {
            val parent = target.parent as? ViewGroup ?: return null
            val index = parent.indexOfChild(target)
            val lp = target.layoutParams
            parent.removeView(target)
            val box = EdgeBlur(target.context, fadeTop, fadeBottom)
            val px = (bandDp * target.resources.displayMetrics.density).toInt()
            box.topBand = px; box.bottomBand = px
            box.addView(target, LayoutParams(-1, -1))
            parent.addView(box, index, lp)
            return box
        }

        /**
         * The scrollable list or ScrollView of a window: visible, and the largest one. An AlertDialog has its own hidden
         * ScrollView for the message text, which this function ignores.
         */
        fun findScrollable(v: View): View? {
            var best: View? = null
            fun walk(x: View) {
                if (x.visibility != VISIBLE) return
                if ((x is ScrollView || x is AbsListView) && (best == null || x.height > best!!.height)) best = x
                if (x is ViewGroup) for (i in 0 until x.childCount) walk(x.getChildAt(i))
            }
            walk(v)
            return best?.takeIf { it.height > 0 }
        }
    }

    /** Height of the bands (px). [topBand] is at the top, and its lower [topRamp] is the transition (0: the whole band). The bottom is the same. */
    var topBand = 0
    var topRamp = 0
    var bottomBand = 0
    var bottomRamp = 0
    /** Show the bands always, not only when there is something to scroll. The main list needs this for the blur below the bar. */
    var alwaysTop = false
    /**
     * Windows: the content also becomes transparent at the edges and dissolves into the window, without a hard line at
     * the end of the scroll area (for example above the Close button).
     */
    var dissolve = false
    private val outP = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    var alwaysBottom = false

    private val dp = ctx.resources.displayMetrics.density
    private val blurOk = Build.VERSION.SDK_INT >= 31
    /** Blur steps (dp) that overlap gradually. Two steps need half the work in each frame. */
    private val radii = floatArrayOf(4f, 13f)
    private val content = if (blurOk) RenderNode("edge-content") else null
    private val levels = if (blurOk) radii.map { RenderNode("edge-$it") to RenderNode("edge-$it-b") } else emptyList()
    private val maskP = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val tintP = Paint()

    init {
        setWillNotDraw(false)
        addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnPreDrawListener(this@EdgeBlur)
            override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnPreDrawListener(this@EdgeBlur)
        })
        if (blurOk) levels.forEachIndexed { i, (a, b) ->
            val r = radii[i] * dp
            a.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
            b.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
        }
    }

    /** The bands that are needed now: top if the list can scroll up, bottom if it can scroll down (or always). */
    private fun want(): Int {
        val t = if (childCount > 0) getChildAt(0) else return 0
        return (if (topBand > 0 && (alwaysTop || t.canScrollVertically(-1))) 1 else 0) or
            (if (bottomBand > 0 && (alwaysBottom || t.canScrollVertically(1))) 2 else 0)
    }
    private var drawn = -1

    /**
     * A scroll draws only the inner list again, not this container. Without this check, the decision to show a band
     * kept its old state: the top band did not appear, and the bottom band did not disappear.
     */
    override fun onPreDraw(): Boolean {
        if (want() != drawn) invalidate()
        return true
    }

    override fun dispatchDraw(c: Canvas) {
        drawn = want()
        val w = width; val h = height
        val target = if (childCount > 0) getChildAt(0) else null
        if (w <= 0 || h <= 0 || target == null) return super.dispatchDraw(c)
        val showTop = drawn and 1 != 0
        val showBottom = drawn and 2 != 0
        val node = content
        if (node == null || !c.isHardwareAccelerated || (!showTop && !showBottom)) {
            super.dispatchDraw(c)
            drawTints(c, w, h, showTop, showBottom)
            return
        }
        // Dissolve: draw everything into a layer, and make its edges transparent at the end.
        val layer = if (dissolve) c.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null) else -1
        // Record the content once. Draw it as it is, and at the edges draw blurred copies of the same frame.
        node.setPosition(0, 0, w, h)
        val rc = node.beginRecording(w, h)
        super.dispatchDraw(rc)
        node.endRecording()
        c.drawRenderNode(node)
        if (showTop) band(c, node, w, 0, topBand, if (topRamp in 1 until topBand) topRamp else topBand, top = true)
        if (showBottom) band(c, node, w, h - bottomBand, h, if (bottomRamp in 1 until bottomBand) bottomRamp else bottomBand, top = false)
        drawTints(c, w, h, showTop, showBottom)
        if (layer >= 0) {
            dissolveEdges(c, w, h, showTop, showBottom)
            c.restoreToCount(layer)
        }
    }

    /** Make the layer edges transparent: the last 70 % of the band go gradually from 1 to 0. */
    private fun dissolveEdges(c: Canvas, w: Int, h: Int, showTop: Boolean, showBottom: Boolean) {
        if (showTop) {
            outP.shader = LinearGradient(0f, topBand * 0.7f, 0f, 0f, -1, 0, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), topBand.toFloat(), outP)
        }
        if (showBottom) {
            outP.shader = LinearGradient(0f, h - bottomBand * 0.7f, 0f, h.toFloat(), -1, 0, Shader.TileMode.CLAMP)
            c.drawRect(0f, (h - bottomBand).toFloat(), w.toFloat(), h.toFloat(), outP)
        }
    }

    /** The band [y0, y1): blur steps. Each step appears gradually and covers the previous one nearer to the edge. */
    private fun band(c: Canvas, content: RenderNode, w: Int, y0: Int, y1: Int, ramp: Int, top: Boolean) {
        val n = radii.size
        for ((i, pair) in levels.withIndex()) {
            val node = if (top) pair.first else pair.second
            val margin = (radii[i] * dp * 3).toInt()
            // The layer of a step is wider than the band, so the blur edges (where CLAMP stretches pixels) stay outside it.
            val ny0 = (y0 - margin).coerceAtLeast(0)
            val ny1 = (y1 + margin).coerceAtMost(height)
            node.setPosition(0, ny0, w, ny1)
            val nc = node.beginRecording(w, ny1 - ny0)
            nc.translate(0f, -ny0.toFloat())
            nc.drawRenderNode(content)
            node.endRecording()
            // Where the step appears: from the inner limit of the transition to the edge, with an overlap of the next steps.
            val inner = if (top) y1.toFloat() else y0.toFloat()
            val start = ramp * (i / (n + 0.5f))
            val end = ramp * ((i + 1.5f) / (n + 0.5f))
            val a0 = if (top) inner - start else inner + start
            val a1 = if (top) inner - end else inner + end
            val save = c.saveLayer(0f, y0.toFloat(), w.toFloat(), y1.toFloat(), null)
            c.drawRenderNode(node)
            maskP.shader = LinearGradient(0f, a0, 0f, a1, 0, -1, Shader.TileMode.CLAMP)
            c.drawRect(0f, y0.toFloat(), w.toFloat(), y1.toFloat(), maskP)
            c.restoreToCount(save)
        }
    }

    /** A light fade into the background color at the edge. */
    private fun drawTints(c: Canvas, w: Int, h: Int, showTop: Boolean, showBottom: Boolean) {
        if (showTop) {
            tintP.shader = LinearGradient(0f, topBand.toFloat(), 0f, 0f, fadeTop and 0xFFFFFF, fadeTop, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), topBand.toFloat(), tintP)
        }
        if (showBottom) {
            tintP.shader = LinearGradient(0f, (h - bottomBand).toFloat(), 0f, h.toFloat(), fadeBottom and 0xFFFFFF, fadeBottom, Shader.TileMode.CLAMP)
            c.drawRect(0f, (h - bottomBand).toFloat(), w.toFloat(), h.toFloat(), tintP)
        }
    }
}
