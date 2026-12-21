package zeroapps.zerolabs.fyi

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.util.Date
import zeroapps.zerolabs.fyi.play.LibraryItem
import zeroapps.zerolabs.fyi.play.LibraryStore
import zeroapps.zerolabs.fyi.uikit.Haptics

/** What a screen knows about the item that its card shows. */
class CardSubject(
    /** Package name of an app, or the library id of another item. */
    val id: String,
    val title: String,
    val subtitle: String,
    /** False for movies, books and other items that cannot be installed. */
    val isApp: Boolean = true,
    /** Picture for an item that is not installed. */
    val iconUrl: String = "",
    /** Label and value lines. Lines with an empty value do not show. */
    val info: List<Pair<Int, String>>,
    /** Opens the store page; null when there is none. */
    val openStore: (() -> Unit)?,
    /** An action that only this screen offers. */
    val extra: Pair<Int, () -> Unit>? = null,
    /** False when the screen already shows the history of this app. */
    val offerHistory: Boolean = true,
    /** True when [info] already has the details from the Play library. */
    val hasPlayDetails: Boolean = false,
)

/**
 * The card of one item, with its notes and actions. The app list, the event log and the Play library all use it, so an
 * app has the same options everywhere.
 */
object AppCard {
    /** The version that a new note belongs to. */
    private class Version(val name: String, val code: Long)

    /** [changed] runs after a note was saved, so that the screen can refresh its rows. */
    fun show(a: Activity, subject: CardSubject, changed: () -> Unit = {}) {
        // The event log knows the last version of an app that is not installed. The log and the library read the disk.
        Thread {
            val installed = if (subject.isApp) installed(a, subject.id) else null
            val version = when {
                installed != null -> Version(installed.versionName.orEmpty(), installed.longVersionCode)
                subject.isApp -> EventLog.lastKnown(a, subject.id)?.let { Version(it.versionName, it.versionCode) }
                else -> null
            }
            val owned = if (subject.isApp) LibraryStore.find(a, subject.id) else null
            val lines = subject.info + if (subject.hasPlayDetails) emptyList() else playDetails(a, subject, owned, installed)
            val iconUrl = subject.iconUrl.ifEmpty { owned?.iconUrl.orEmpty() }
            val update = if (installed != null) CardUpdate.load(a, subject.id) else null
            a.runOnUiThread {
                if (!a.isDestroyed) build(a, subject, withNewVersion(lines, update), iconUrl, installed, version ?: Version("", 0), update, changed)
            }
        }.start()
    }

    /* [ZeroLabs] 2026-12-20 1:30 PM - added: update details on the card */
    /** Show "old → new" in the version line while an update is waiting. */
    private fun withNewVersion(lines: List<Pair<Int, String>>, card: CardUpdate?): List<Pair<Int, String>> {
        val update = card?.update ?: return lines
        return lines.map { (label, value) ->
            if (label == R.string.d_version) label to update.oldVersion + " → " + update.newVersion else label to value
        }
    }

    private fun installed(a: Activity, pkg: String): PackageInfo? = try {
        a.packageManager.getPackageInfo(pkg, 0)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    /* [ZeroLabs] 2026-12-19 11:29 PM - added: Play library details on every card */
    private fun playDetails(a: Activity, subject: CardSubject, owned: LibraryItem?, installed: PackageInfo?): List<Pair<Int, String>> {
        if (!subject.isApp) return emptyList()
        /* [ZeroLabs] 2026-12-20 3:02 PM - edited: say when Play removed the app */
        val gone = owned?.gone == true || (installed != null && subject.id in UpdateStore.pages(a).removed)
        val store = listOf(R.string.lib_store to if (gone) a.getString(R.string.lib_gone) else "", lastRelease(a, subject, installed))
        if (owned == null) {
            // Without a synced library the answer is unknown. For system apps it says nothing useful.
            val system = installed != null && isSystem(installed)
            if (system || LibraryStore.ownedApps(a).isEmpty()) return store
            return listOf(R.string.card_owned to a.getString(R.string.card_not_owned)) + store
        }
        val date = DateFormat.getDateInstance(DateFormat.LONG).format(Date(owned.acquired))
        return listOf(
            R.string.card_owned to if (owned.acquired > 0) a.getString(R.string.card_since, date) else a.getString(R.string.card_yes),
            R.string.lib_price to if (owned.paid) owned.priceText else "",
        ) + store
    }

    /* [ZeroLabs] 2026-12-20 3:15 PM - added: date of the last release of an abandoned app */
    private fun lastRelease(a: Activity, subject: CardSubject, installed: PackageInfo?): Pair<Int, String> {
        val pages = UpdateStore.pages(a)
        val abandoned = installed != null && subject.id in UpdateRules.abandoned(pages, System.currentTimeMillis())
        val date = if (abandoned) pages.released[subject.id] else null
        return R.string.card_released to if (date != null) DateFormat.getDateInstance(DateFormat.LONG).format(Date(date)) else ""
    }

    private fun px(a: Activity, v: Float) = Ui.dp(a, v).toInt()

    private fun build(a: Activity, subject: CardSubject, lines: List<Pair<Int, String>>, iconUrl: String, installed: PackageInfo?,
                      version: Version, update: CardUpdate?, changed: () -> Unit) {
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(a, 22f), px(a, 22f), px(a, 22f), px(a, 8f))
        }
        val dialog = AlertDialog.Builder(a)
            .setView(ScrollView(a).apply { addView(box) })
            .setNegativeButton(R.string.close, null)
            .create()
        val head = head(a, subject, iconUrl, installed != null)
        if (update != null) head.addView(update.star(a), LinearLayout.LayoutParams(px(a, 48f), px(a, 48f)))
        box.addView(head)
        box.addView(info(a, lines), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(a, 16f) })
        update?.update?.let { waiting ->
            addDivider(a, box)
            box.addView(update.whatsNew(a, waiting))
        }
        addNotes(a, box, dialog, subject, version, changed)
        addActions(a, box, dialog, subject, installed, update)
        dialog.show()
        Ui.glassDialog(dialog)
    }

    private fun head(a: Activity, subject: CardSubject, iconUrl: String, installed: Boolean): LinearLayout {
        val head = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        val size = px(a, 60f)
        head.addView(if (installed) localIcon(a, subject.id, size) else PictureView(a, 14f).apply {
            show(iconUrl, subject.title)
        }, LinearLayout.LayoutParams(size, size))
        head.addView(LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(a, 14f), 0, 0, 0)
            /* [ZeroLabs] 2026-12-21 12:37 PM - edited: long titles keep their size and scroll */
            addView(ScrollText(a, 20f).apply { text = subject.title; typeface = Ui.medium; setTextColor(Ui.TEXT) })
            if (subject.subtitle.isNotEmpty())
                addView(FitTextView(a, 13.5f).apply { text = subject.subtitle; setTextColor(Ui.TEXT2) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        return head
    }

    private fun localIcon(a: Activity, pkg: String, size: Int) = ImageView(a).apply {
        fun load() = setImageBitmap(Icons.get(a, pkg, size) { setImageBitmap(Icons.get(a, pkg, size) {}) })
        load()
    }

    private fun info(a: Activity, lines: List<Pair<Int, String>>): View {
        val info = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
        }
        for ((label, value) in lines) {
            if (value.isBlank()) continue
            info.addView(LinearLayout(a).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, px(a, 4f), 0, px(a, 4f))
                addView(FitTextView(a, 13.5f).apply { setText(label); setTextColor(Ui.TEXT2) },
                    LinearLayout.LayoutParams(px(a, 110f), -2))
                /* [ZeroLabs] 2026-12-21 12:35 PM - edited: long versions keep their size and scroll */
                addView(ScrollText(a, 13.5f).apply { text = value; setTextColor(Ui.TEXT) },
                    LinearLayout.LayoutParams(0, -2, 1f))
            })
        }
        return info
    }

    // ---------- notes ----------

    private fun addNotes(a: Activity, box: LinearLayout, dialog: AlertDialog, subject: CardSubject, version: Version,
                         changed: () -> Unit) {
        val notes = NoteStore.get(a, subject.id)
        fun edit(note: Note) {
            dialog.dismiss()
            NoteDialog.show(a, subject.id, subject.title, note) {
                changed()
                show(a, subject, changed)
            }
        }
        addDivider(a, box)
        box.addView(FitTextView(a, 15f).apply {
            setText(R.string.notes)
            typeface = Ui.medium
            setTextColor(Ui.primary)
            setPadding(0, px(a, 12f), 0, px(a, 2f))
        })
        val panel = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
        }
        fun row(onClick: () -> Unit) = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.ripple(a, 14f)
            setPadding(0, px(a, 7f), 0, px(a, 7f))
            setOnClickListener { onClick() }
            panel.addView(this)
        }
        for (note in notes) {
            val row = row { edit(note) }
            row.addView(FitTextView(a, 12.5f).apply {
                text = NoteDialog.versionTitle(a, note)
                typeface = Ui.medium
                setTextColor(Ui.TEXT2)
            })
            // A note is free text of any length, so it uses as many lines as it needs.
            row.addView(TextView(a).apply { text = note.text; textSize = 14.5f; setTextColor(Ui.TEXT) })
        }
        if (notes.none { it.sameVersion(version.name, version.code) }) {
            val title = if (version.name.isEmpty()) a.getString(R.string.note_add)
            else a.getString(R.string.note_add_version, version.name)
            row { edit(Note(version.name, version.code, "", 0)) }.addView(FitTextView(a, 14.5f).apply {
                text = title
                typeface = Ui.medium
                setTextColor(Ui.primary)
            })
        }
        box.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(a, 6f) })
    }

    private fun addDivider(a: Activity, box: LinearLayout) {
        val height = px(a, 1f).coerceAtLeast(1)
        box.addView(a.divider(), LinearLayout.LayoutParams(-1, height).apply { topMargin = px(a, 10f) })
    }

    // ---------- actions ----------

    /* [ZeroLabs] 2026-12-19 11:35 PM - edited: main actions as icon tiles */
    private class Action(val icon: Int, val title: Int, val run: () -> Unit)

    private fun addActions(a: Activity, box: LinearLayout, dialog: AlertDialog, subject: CardSubject, installed: PackageInfo?,
                           update: CardUpdate?) {
        val pkg = subject.id
        val tiles = ArrayList<Action>()
        update?.update?.let { waiting ->
            tiles += Action(R.drawable.ic_update, R.string.up_update) { UpdateRunService.start(a, listOf(waiting)) }
        }
        if (installed != null && a.packageManager.getLaunchIntentForPackage(pkg) != null)
            tiles += Action(R.drawable.ic_open, R.string.open_app) { Store.launch(a, pkg) }
        subject.openStore?.let { open -> tiles += Action(R.drawable.ic_store, R.string.open_store, open) }
        if (installed != null) tiles += Action(R.drawable.ic_info, R.string.app_settings) { Store.details(a, pkg) }
        if (subject.isApp && subject.offerHistory) tiles += Action(R.drawable.ic_event_log, R.string.app_history) {
            a.startActivity(Intent(a, LogActivity::class.java).putExtra(LogActivity.EXTRA_PACKAGE, pkg))
        }
        if (tiles.isNotEmpty()) {
            addDivider(a, box)
            val row = LinearLayout(a).apply { setPadding(0, px(a, 4f), 0, 0) }
            for (tile in tiles) row.addView(tile(a, dialog, tile), LinearLayout.LayoutParams(0, -2, 1f))
            box.addView(row)
        }

        addDivider(a, box)
        for ((icon, title, run) in update?.actions(a).orEmpty()) addRow(a, box, dialog, Action(icon, title, run))
        subject.extra?.let { (title, run) -> addRow(a, box, dialog, Action(R.drawable.ic_copy, title, run)) }
        val copy = if (subject.isApp) Action(R.drawable.ic_copy, R.string.copy_pkg) { copy(a, pkg) }
        else Action(R.drawable.ic_copy, R.string.lib_copy_title) { copy(a, subject.title) }
        addRow(a, box, dialog, copy)
        // Android does not uninstall system apps, and this app does not offer to remove itself.
        if (installed != null && !isSystem(installed) && pkg != a.packageName) {
            val uninstall = Action(R.drawable.ic_delete, R.string.uninstall) { Uninstaller.one(a, pkg, subject.title) }
            addRow(a, box, dialog, uninstall, danger = true)
        }
    }

    /** An icon above its label. */
    private fun tile(a: Activity, dialog: AlertDialog, action: Action) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(px(a, 2f), px(a, 10f), px(a, 2f), px(a, 10f))
        addView(icon(a, action.icon, Ui.primary), LinearLayout.LayoutParams(px(a, 26f), px(a, 26f)))
        addView(FitTextView(a, 12.5f).apply {
            setText(action.title)
            setTextColor(Ui.TEXT)
            setPadding(0, px(a, 6f), 0, 0)
        }, LinearLayout.LayoutParams(-2, -2))   // not the full width of the tile: the text would start at its left edge
        onTap(a, dialog, action)
    }

    /** An icon before its label, over the whole width. */
    private fun addRow(a: Activity, box: LinearLayout, dialog: AlertDialog, action: Action, danger: Boolean = false) {
        val row = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(icon(a, action.icon, if (danger) Ui.HOT else Ui.primary), LinearLayout.LayoutParams(px(a, 22f), px(a, 22f)))
            addView(FitTextView(a, 15f).apply {
                setText(action.title)
                setTextColor(if (danger) Ui.HOT else Ui.TEXT)
                setPadding(px(a, 16f), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            onTap(a, dialog, action)
        }
        box.addView(row, LinearLayout.LayoutParams(-1, px(a, 44f)))
    }

    private fun icon(a: Activity, image: Int, color: Int) = ImageView(a).apply {
        setImageResource(image)
        imageTintList = ColorStateList.valueOf(color)
    }

    private fun View.onTap(a: Activity, dialog: AlertDialog, action: Action) {
        foreground = Ui.ripple(a, 12f)
        contentDescription = a.getString(action.title)
        setOnClickListener {
            dialog.dismiss()
            action.run()
        }
        Haptics.onClick(this)
    }

    private fun isSystem(info: PackageInfo): Boolean {
        val flags = info.applicationInfo?.flags ?: return false
        return flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }

    private fun copy(a: Activity, text: String) {
        a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(text, text))
        Toast.makeText(a, R.string.copied, Toast.LENGTH_SHORT).show()
    }
}
