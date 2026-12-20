package zeroapps.zerolabs.fyi

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.text.DateFormat
import java.util.Date
import zeroapps.zerolabs.fyi.play.ItemKind
import zeroapps.zerolabs.fyi.play.LibraryItem
import zeroapps.zerolabs.fyi.play.LibraryType

/** Describes a Play library item for [AppCard]. */
internal object LibraryCard {
    fun subject(a: Activity, item: LibraryItem): CardSubject {
        val dates = DateFormat.getDateInstance(DateFormat.LONG)
        fun date(time: Long) = if (time > 0) dates.format(Date(time)) else ""
        val repeated = item.purchases > 1
        val page = storePage(item)
        return CardSubject(
            id = item.id,
            title = item.title.ifEmpty { item.id },
            subtitle = item.creator,
            isApp = item.kind == ItemKind.APP,
            iconUrl = item.iconUrl,
            info = listOf(
                R.string.d_type to a.getString(LibraryType.of(item).title),
                R.string.lib_acquired to date(item.acquired),
                R.string.lib_last_purchase to if (repeated) date(item.lastPurchase) else "",
                R.string.lib_purchases to if (repeated) item.purchases.toString() else "",
                R.string.lib_price to if (item.paid) item.priceText else "",
                R.string.d_version to installedVersion(a, item),
                R.string.d_source to installedSource(a, item),
                R.string.lib_store to if (item.gone || item.id in UpdateStore.pages(a).removed) a.getString(R.string.lib_gone) else "",
                (if (item.kind == ItemKind.APP) R.string.log_package else R.string.lib_id) to item.id,
            ),
            hasPlayDetails = true,
            openStore = if (page == null) null else ({ openPage(a, page) }),
        )
    }

    /** The version on this phone, "Not installed", or nothing for items that are not apps. */
    private fun installedVersion(a: Activity, item: LibraryItem): String {
        if (item.kind != ItemKind.APP) return ""
        val info = runCatching { a.packageManager.getPackageInfo(item.id, 0) }.getOrNull()
            ?: return a.getString(R.string.lib_not_installed)
        return info.versionName.orEmpty() + " (" + info.longVersionCode + ")"
    }

    /** Where the installed copy came from. It is not always Google Play, although the account owns the app there. */
    private fun installedSource(a: Activity, item: LibraryItem): String {
        if (item.kind != ItemKind.APP) return ""
        val info = runCatching { a.packageManager.getPackageInfo(item.id, 0) }.getOrNull() ?: return ""
        return Apps.info(a.packageManager, info)?.let { SourceNames(a).of(it) }.orEmpty()
    }

    /** The store page of an item, or null when Google has none. */
    private fun storePage(item: LibraryItem): String? {
        if (item.gone) return null
        val id = item.id.removePrefix(item.kind.prefix)
        return when (item.kind) {
            ItemKind.APP -> "https://play.google.com/store/apps/details?id=$id"
            ItemKind.MOVIE -> "https://play.google.com/store/movies/details?id=$id"
            ItemKind.BOOK -> "https://play.google.com/store/books/details?id=$id"
            else -> item.pageUrl.ifEmpty { null }
        }
    }

    private fun openPage(a: Activity, url: String) {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        // The Play Store app does not open every kind of page. The browser does.
        for (intent in listOf(Intent(view).setPackage("com.android.vending"), view)) {
            try {
                a.startActivity(intent)
                return
            } catch (e: ActivityNotFoundException) {
                continue
            }
        }
        Toast.makeText(a, R.string.no_store, Toast.LENGTH_SHORT).show()
    }
}
