package zeroapps.zerolabs.fyi

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast

/** Open an app in the place that can install it again, or open its page in the Android settings. */
object Store {
    /** The page of the app in its store. Without a store: any app that handles market://, or else a web search. */
    fun open(ctx: Context, a: AppInfo) {
        val pkg = a.pkg
        val tries = ArrayList<Intent>()
        fun view(uri: String, app: String? = null) = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply { app?.let { setPackage(it) } }
        when (a.source) {
            Source.FDROID -> {
                for (app in Source.FDROID.stores) tries += view("https://f-droid.org/packages/$pkg/", app)
                tries += view("https://f-droid.org/packages/$pkg/")
            }
            Source.RUSTORE -> tries += view("https://www.rustore.ru/catalog/app/$pkg")
            Source.PLAY, Source.AURORA -> {
                tries += view("market://details?id=$pkg", a.installer)
                tries += view("https://play.google.com/store/apps/details?id=$pkg")
            }
            else -> {
                if (a.installer.isNotEmpty()) tries += view("market://details?id=$pkg", a.installer)
            }
        }
        tries += view("market://details?id=$pkg")
        tries += view("https://www.google.com/search?q=" + Uri.encode("$pkg ${a.label} apk"))
        for (i in tries) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // Try the next method.
            } catch (e: SecurityException) {
            }
        }
        Toast.makeText(ctx, R.string.no_store, Toast.LENGTH_SHORT).show()
    }

    /** The app's page in the Play Store, where its Update button is. */
    fun openPlay(ctx: Context, pkg: String) {
        val page = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).setPackage("com.android.vending")
        try {
            ctx.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.no_store, Toast.LENGTH_SHORT).show()
        }
    }

    /** The "App info" page of Android. */
    fun details(ctx: Context, pkg: String) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.no_store, Toast.LENGTH_SHORT).show()
        }
    }

    fun launch(ctx: Context, pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
