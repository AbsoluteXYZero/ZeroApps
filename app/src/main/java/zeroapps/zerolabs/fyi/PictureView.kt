package zeroapps.zerolabs.fyi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Outline
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/** A rounded square with a picture from [RemoteIcons], or the first letter of the name while there is none. */
@SuppressLint("ViewConstructor")
class PictureView(ctx: Context, private val radiusDp: Float) : FrameLayout(ctx) {
    private val image = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val letter = TextView(ctx).apply {
        gravity = Gravity.CENTER
        textSize = 18f
        typeface = Ui.medium
        setTextColor(Ui.TEXT2)
    }
    private var url = ""

    init {
        setBackgroundColor(Ui.withAlpha(Ui.primary, 0.14f))
        addView(letter, LayoutParams(-1, -1))
        addView(image, LayoutParams(-1, -1))
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, Ui.dp(context, radiusDp))
        }
    }

    fun show(newUrl: String, name: String) {
        url = newUrl
        letter.text = name.trim().take(1).uppercase()
        val cached = RemoteIcons.cached(newUrl)
        set(cached)
        if (cached != null) return
        // List rows are reused: ignore a picture that arrives after the row shows another item.
        RemoteIcons.load(context, newUrl) { if (url == newUrl) set(it) }
    }

    private fun set(bitmap: Bitmap?) {
        image.setImageBitmap(bitmap)
        letter.setVisible(bitmap == null)
    }
}
