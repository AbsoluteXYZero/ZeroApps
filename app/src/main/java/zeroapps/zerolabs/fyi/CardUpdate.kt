package zeroapps.zerolabs.fyi

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.text.Html
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import zeroapps.zerolabs.fyi.uikit.Haptics

/** The update part of an app card: the star, the collapsed "What's new" section, skip and ignore. */
internal class CardUpdate private constructor(
    private val pkg: String,
    /** The pending update, also when the user skipped or ignored it; null when there is none. */
    val update: AppUpdate?,
    private val lists: UpdateLists,
    /** New permissions that Android asks the user about, as readable names. */
    private val newPermissions: List<String>,
    private val minorPermissions: Int,
) {
    companion object {
        /** Read the state of one app. Null for apps that Google Play did not install. Reads the disk. */
        fun load(ctx: Context, pkg: String): CardUpdate? {
            val packages = ctx.packageManager
            val info = runCatching { packages.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS) }.getOrNull() ?: return null
            val app = Apps.info(packages, info) ?: return null
            if (app.source != Source.PLAY) return null
            val update = UpdateStore.updates(ctx).firstOrNull { it.pkg == pkg }
            val added = if (update == null) emptyList()
            else UpdateRules.newPermissions(update, info.requestedPermissions.orEmpty().toList())
            val important = added.mapNotNull { importantName(packages, it) }.distinct()
            return CardUpdate(pkg, update, UpdateStore.lists(ctx), important, added.size - important.size)
        }

        /** Readable name of a permission that Android asks the user about; null for all others. */
        private fun importantName(packages: PackageManager, permission: String): String? {
            val info = try { packages.getPermissionInfo(permission, 0) } catch (e: PackageManager.NameNotFoundException) { return null }
            if (info.protection != PermissionInfo.PROTECTION_DANGEROUS) return null
            return info.loadLabel(packages).toString().replaceFirstChar { it.uppercase() }
        }
    }

    private val skipped get() = update != null && lists.skipped[pkg] == update.newCode
    val ignored get() = pkg in lists.ignored

    /** Star that puts the app on the priority list. It changes at once and the card stays open. */
    fun star(a: Activity): View = TextView(a).apply {
        var on = pkg in lists.priority
        fun draw() {
            text = if (on) "★" else "☆"
            contentDescription = a.getString(if (on) R.string.up_star_on else R.string.up_star_off)
        }
        draw()
        textSize = 27f
        gravity = Gravity.CENTER
        setTextColor(Ui.WARN)
        background = Ui.ripple(a, 100f)
        setOnClickListener {
            on = !on
            draw()
            Haptics.play(Haptics.Kind.TICK)
            UpdateStore.change(a) { it.copy(priority = if (on) it.priority + pkg else it.priority - pkg) }
        }
    }

    /** "What's new" with the release notes, permissions, date and size. Collapsed until the user taps it. */
    fun whatsNew(a: Activity, update: AppUpdate): View {
        fun px(v: Float) = Ui.dp(a, v).toInt()
        val body = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        fun text(value: CharSequence, color: Int) {
            if (value.isBlank()) return
            body.addView(TextView(a).apply {
                text = value
                textSize = 13.5f
                setTextColor(color)
                setLineSpacing(0f, 1.12f)
                setPadding(0, px(4f), 0, px(2f))
            })
        }
        val notes = Html.fromHtml(update.notes, Html.FROM_HTML_MODE_COMPACT).trim()
        text(notes.ifEmpty { a.getString(R.string.up_no_notes) }, if (notes.isEmpty()) Ui.TEXT3 else Ui.TEXT)
        if (newPermissions.isNotEmpty()) text(a.getString(R.string.up_permissions, newPermissions.joinToString(", ")), Ui.WARN)
        if (minorPermissions > 0)
            text(a.resources.getQuantityString(R.plurals.up_minor_permissions, minorPermissions, minorPermissions), Ui.TEXT3)
        val size = if (update.size > 0) a.getString(R.string.up_size, (update.size + 500_000) / 1_000_000) else ""
        val released = if (update.released.isNotEmpty()) a.getString(R.string.up_released, update.released) else ""
        text(listOf(released, size).filter { it.isNotEmpty() }.joinToString(" · "), Ui.TEXT2)

        val title = FitTextView(a, 15f).apply { typeface = Ui.medium; setTextColor(Ui.primary) }
        fun draw() { title.text = a.getString(R.string.up_whats_new) + if (body.visibility == View.VISIBLE) "  ▴" else "  ▾" }
        draw()
        val head = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(44f)
            foreground = Ui.ripple(a, 12f)
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            // Visible while the section is closed, because new permissions matter for the decision.
            if (newPermissions.isNotEmpty()) addView(TextView(a).apply {
                text = a.resources.getQuantityString(R.plurals.up_new_permissions, newPermissions.size, newPermissions.size)
                textSize = 12.5f
                maxLines = 1
                setTextColor(Ui.WARN)
            })
            setOnClickListener {
                body.setVisible(body.visibility != View.VISIBLE)
                Haptics.play(Haptics.Kind.TICK)
                draw()
            }
        }
        return LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            addView(head)
            addView(body)
        }
    }

    /** Icon, title and effect of the actions for this app. */
    fun actions(a: Activity): List<Triple<Int, Int, () -> Unit>> {
        val actions = ArrayList<Triple<Int, Int, () -> Unit>>()
        if (update != null && !ignored) {
            val title = if (skipped) R.string.up_unskip else R.string.up_skip
            actions += Triple(R.drawable.ic_skip, title) {
                UpdateStore.change(a) {
                    it.copy(skipped = if (skipped) it.skipped - pkg else it.skipped + (pkg to update.newCode))
                }
            }
        }
        actions += Triple(R.drawable.ic_ignore, if (ignored) R.string.up_unignore else R.string.up_ignore) {
            UpdateStore.change(a) { it.copy(ignored = if (ignored) it.ignored - pkg else it.ignored + pkg) }
        }
        return actions
    }
}
