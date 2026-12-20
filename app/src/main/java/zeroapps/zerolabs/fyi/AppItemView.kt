package zeroapps.zerolabs.fyi

import zeroapps.zerolabs.fyi.uikit.Expressive
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View

/** Что показать в строке: всё уже переведено в текст, чтобы при прокрутке ничего не считать. */
class Row(
    val app: AppInfo,
    val source: String,
    val date: String,
    /** Своя заметка к приложению — её начало видно в строке. */
    val note: String = "",
    /** Отмечена в режиме выбора нескольких приложений. */
    val selected: Boolean = false,
) {
    /** Expressive: первая и последняя строка своей буквы — у группы крупные внешние углы, внутри мелкие. */
    var groupTop = true
    var groupBottom = true
}

/**
 * Строка списка — стеклянная карточка: значок, название и дата, пакет, плашка источника.
 * Рисуется целиком в onDraw — без вложенных View, поэтому длинный список прокручивается плавно.
 */
class AppItemView(ctx: Context) : View(ctx) {
    private fun dp(v: Float) = Ui.dp(context, v)
    private val padH = dp(12f)
    /** Крупный шрифт в настройках: вертикальные размеры строки растут вместе с ним, чтобы строки текста не налезали друг на друга. */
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
    private val r = RectF()

    var row: Row? = null
        set(v) {
            field = v
            // строка рисуется на холсте — без этого TalkBack ничего не прочитает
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
            // группа строк одной буквы: крупные внешние углы, мелкие внутренние, зазор 2 dp
            groupRect.set(card.left, if (rw.groupTop) dp(4f) else dp(1f), card.right, height - if (rw.groupBottom) dp(4f) else dp(1f))
            Expressive.groupPath(groupPath, groupRect, rw.groupTop, rw.groupBottom, dp(26f), dp(6f))
            fill.color = Ui.surfaceContainer
            c.drawPath(groupPath, fill)
            if (rw.selected) { fill.color = Ui.withAlpha(Ui.primary, 0.22f); c.drawPath(groupPath, fill) }
        } else {
            glass.draw(c)
            if (rw.selected) {
                // отмеченная строка: подсветка цветом темы
                fill.color = Ui.withAlpha(Ui.primary, 0.16f)
                c.drawRoundRect(card, dp(22f), dp(22f), fill)
            }
        }

        // значок или буква на цветном кружке (пока значок не прочитан)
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
            // галочка на значке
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

        // справа сверху: дата установки
        val status = rw.date
        dateP.color = Ui.TEXT3
        val y1 = card.top + dp(26f) * grow
        c.drawText(status, right, y1, dateP)
        val statusW = if (status.isEmpty()) 0f else dateP.measureText(status) + dp(10f)

        titleP.color = Ui.TEXT
        /* [ZeroLabs] 2026-12-19 9:55 PM - edited: row texts shrink to fit */
        FitText.draw(c, a.label, x, y1, titleP, right - x - statusW)
        // под датой справа — версия приложения, слева — пакет
        val y2 = y1 + dp(19f) * grow
        val ver = a.versionName.trim()
        val verW = dateP.measureText(ver).coerceAtMost((right - x) * 0.45f)
        FitText.draw(c, ver, right, y2, dateP, verW)
        FitText.draw(c, a.pkg, x, y2, pkgP, right - x - verW - dp(10f))

        // плашка источника: цветная точка и название
        val pillTop = y1 + dp(28f) * grow
        val ph = dp(20f) * grow
        val textW = pillP.measureText(rw.source).coerceAtMost(right - x - dp(28f))
        val pw = textW + dp(26f)
        r.set(x, pillTop, x + pw, pillTop + ph)
        fill.color = Ui.withAlpha(a.source.color, if (Ui.light) 0.14f else 0.20f)
        c.drawRoundRect(r, ph / 2, ph / 2, fill)
        fill.color = a.source.color
        c.drawCircle(x + dp(10f), r.centerY(), dp(3.5f), fill)
        pillP.color = Ui.TEXT
        val y3 = r.centerY() - (pillP.ascent() + pillP.descent()) / 2
        FitText.draw(c, rw.source, x + dp(18f), y3, pillP, textW)
        // заметка — справа от плашки источника; длинная не помещается, тогда только метка, что она есть
        if (rw.note.isNotEmpty()) {
            val nx = r.right + dp(10f)
            val full = "✎ " + rw.note.replace('\n', ' ')
            val fits = FitText.scale(pillP, full, right - nx) >= 0.8f
            pillP.color = Ui.TEXT3
            FitText.draw(c, if (fits) full else "✎", nx, y3, pillP, right - nx)
        }
    }
}
