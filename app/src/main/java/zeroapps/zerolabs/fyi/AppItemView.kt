package zeroapps.zerolabs.fyi

import zeroapps.zerolabs.fyi.uikit.Expressive
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View

/** What a row shows. Everything is text already, so that scrolling calculates nothing. */
class Row(
    val app: AppInfo,
    val source: String,
    val date: String,
    /** The user's note for the app. The row shows its beginning. */
    val note: String = "",
    /** Selected while the user selects several apps. */
    val selected: Boolean = false,
) {
    /** Expressive: the first and the last row of a letter. A group has large outer corners and small inner corners. */
    var groupTop = true
    var groupBottom = true
}

/**
 * One row of the list: icon, name and date, package, source.
 * onDraw draws all of it, without nested views, so a long list scrolls smoothly.
 */
class AppItemView(ctx: Context) : View(ctx) {
    private fun dp(v: Float) = Ui.dp(context, v)
    private val padH = dp(12f)
    /** Large font in the settings: the row height grows with the font, so that the lines of text do not overlap. */
    private val grow get() = 1f + (context.resources.configuration.fontScale.coerceIn(1f, 1.8f) - 1f) * 0.7f
    private val card = RectF()
    private val glass = GlassDrawable(ctx, 22f)
    private val groupRect = RectF()
    private val groupPath = android.graphics.Path()
    private val titleP = Ui.textPaint(ctx, 16f, Ui.medium, Ui.TEXT)
    private val pkgP = Ui.textPaint(ctx, 12.5f, Ui.regular, Ui.TEXT2)
    private val dateP = Ui.textPaint(ctx, 12f, Ui.regular, Ui.TEXT3).apply { textAlign = Paint.Align.RIGHT }
    private val pillP = Ui.textPaint(ctx, 11.5f, Ui.medium)
    private val letterP = Ui.textPaint(ctx, 18f, Ui.medium, Ui.TEXT).apply { textAlign = Paint.Align.CENTER }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpP = Paint(Paint.FILTER_BITMAP_FLAG)
    private val iconSize = dp(44f).toInt()
    private val dst = Rect()

    var row: Row? = null
        set(v) {
            field = v
            // The row is drawn on a canvas. Without this, TalkBack has nothing to read.
            contentDescription = v?.let { r ->
                listOfNotNull(r.app.label, r.app.versionName.takeIf { it.isNotBlank() }, r.source,
                    r.note.takeIf { it.isNotBlank() }).joinToString(", ")
            }
            invalidate()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (dp(84f) * grow).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        card.set(padH, dp(4f), w - padH, h - dp(4f))
        glass.setBounds(card.left.toInt(), card.top.toInt(), card.right.toInt(), card.bottom.toInt())
    }

    override fun onDraw(c: Canvas) {
        val rw = row ?: return
        val a = rw.app
        if (Ui.EXPRESSIVE) {
            // A group of rows with one letter: large outer corners, small inner corners, a gap of 2 dp
            groupRect.set(card.left, if (rw.groupTop) dp(4f) else dp(1f), card.right, height - if (rw.groupBottom) dp(4f) else dp(1f))
            Expressive.groupPath(groupPath, groupRect, rw.groupTop, rw.groupBottom, dp(26f), dp(6f))
            fill.color = Ui.surfaceContainer
            c.drawPath(groupPath, fill)
            if (rw.selected) { fill.color = Ui.withAlpha(Ui.primary, 0.22f); c.drawPath(groupPath, fill) }
        } else {
            glass.draw(c)
            if (rw.selected) {
                // A selected row: highlight in the theme color
                fill.color = Ui.withAlpha(Ui.primary, 0.16f)
                c.drawRoundRect(card, dp(22f), dp(22f), fill)
            }
        }

        // The icon, or a letter on a colored circle while the icon is not loaded
        val left = card.left + dp(14f)
        val top = card.centerY() - iconSize / 2f
        val icon = Icons.get(context, a.pkg, iconSize) { invalidate() }
        if (icon != null) {
            dst.set(left.toInt(), top.toInt(), left.toInt() + iconSize, top.toInt() + iconSize)
            c.drawBitmap(icon, null, dst, bmpP)
        } else {
            fill.color = Ui.withAlpha(a.source.color, 0.55f)
            c.drawCircle(left + iconSize / 2f, card.centerY(), iconSize / 2f, fill)
            letterP.color = Ui.TEXT
            c.drawText(a.label.trim().take(1).uppercase(), left + iconSize / 2f,
                card.centerY() - (letterP.ascent() + letterP.descent()) / 2, letterP)
        }

        if (rw.selected) {
            // Check mark on the icon
            val cx = left + iconSize - dp(4f); val cy = top + iconSize - dp(4f)
            fill.color = Ui.primary
            c.drawCircle(cx, cy, dp(10f), fill)
            letterP.color = Ui.ON_ACCENT
            val ts = letterP.textSize
            letterP.textSize = Ui.sp(context, 12f)
            c.drawText("✓", cx, cy - (letterP.ascent() + letterP.descent()) / 2, letterP)
            letterP.textSize = ts
        }

        val x = left + iconSize + dp(14f)
        val right = card.right - dp(16f)

        // Top right: the install date
        val status = rw.date
        dateP.color = Ui.TEXT3
        val y1 = card.top + dp(26f) * grow
        c.drawText(status, right, y1, dateP)
        val statusW = if (status.isEmpty()) 0f else dateP.measureText(status) + dp(10f)

        titleP.color = Ui.TEXT
        /* [ZeroLabs] 2026-12-19 9:55 PM - edited: row texts shrink to fit */
        FitText.draw(c, a.label, x, y1, titleP, right - x - statusW)
        // Below the date: the app version on the right, the package on the left
        val y2 = y1 + dp(19f) * grow
        val ver = a.versionName.trim()
        val verW = dateP.measureText(ver).coerceAtMost((right - x) * 0.45f)
        FitText.draw(c, ver, right, y2, dateP, verW)
        FitText.draw(c, a.pkg, x, y2, pkgP, right - x - verW - dp(10f))

        /* [ZeroLabs] 2026-12-19 11:03 PM - edited: source without a background */
        // The source: a colored dot and the name
        val middle = y1 + dp(38f) * grow
        val y3 = middle - (pillP.ascent() + pillP.descent()) / 2
        val sourceX = x + dp(14f)
        val sourceW = pillP.measureText(rw.source).coerceAtMost(right - sourceX)
        fill.color = a.source.color
        c.drawCircle(x + dp(4f), middle, dp(4f), fill)
        pillP.color = Ui.TEXT
        FitText.draw(c, rw.source, sourceX, y3, pillP, sourceW)
        // The note, right of the source. When a long note does not fit, only the mark shows.
        val noteX = sourceX + sourceW + dp(12f)
        if (rw.note.isNotEmpty() && noteX < right) {
            val full = "✎ " + rw.note.replace('\n', ' ')
            val fits = FitText.scale(pillP, full, right - noteX) >= 0.8f
            pillP.color = Ui.TEXT3
            FitText.draw(c, if (fits) full else "✎", noteX, y3, pillP, right - noteX)
        }
    }
}
