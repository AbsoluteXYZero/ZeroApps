package zeroapps.zerolabs.fyi

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build

/** The installed apps from PackageManager. */
object Apps {
    /** Read fewer changed apps than this in the current thread. A thread pool costs more. */
    private const val INLINE = 8

    /**
     * The entry from [known] if the app did not change since then (same [lastUpdate] and [versionCode]). Then the name
     * and the source do not need a new request to Android. null means: read the app again.
     */
    fun reusable(known: Map<String, AppInfo>, pkg: String, lastUpdate: Long, versionCode: Long): AppInfo? =
        known[pkg]?.takeIf { it.lastUpdate == lastUpdate && it.versionCode == versionCode }

    /**
     * All apps. System apps without a store update are marked with [AppInfo.system].
     * [previous] is the list from the last time. Unchanged apps keep their name and source from it, because reading them
     * is the slowest part of the load. Changed apps are read again, and all apps after a change of language or firmware.
     */
    fun load(ctx: Context, previous: List<AppInfo>? = null): List<AppInfo> {
        val t0 = android.os.SystemClock.elapsedRealtime()
        val pm = ctx.packageManager
        val list = if (Build.VERSION.SDK_INT >= 33) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") pm.getInstalledPackages(0)
        val known = if (previous != null && stampFile(ctx).readTextOrNull() == stamp()) previous.associateBy { it.pkg } else emptyMap()
        val out = arrayOfNulls<AppInfo>(list.size)
        val todo = ArrayList<Int>()
        for ((i, p) in list.withIndex()) {
            val same = reusable(known, p.packageName, p.lastUpdateTime, versionCodeOf(p))
            /* [ZeroLabs] 2026-12-20 3:15 PM - edited: a disabled app has no new version, so its state is always read again */
            if (same != null) out[i] = same.copy(disabled = isDisabled(p)) else todo += i
        }
        // The name and the source need one request to Android for each app. For many apps, several threads do this.
        if (todo.size <= INLINE) for (i in todo) out[i] = info(pm, list[i])
        else {
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
            try {
                val futures = todo.map { i -> pool.submit<AppInfo?> { info(pm, list[i]) } }
                for ((k, i) in todo.withIndex()) out[i] = futures[k].get()
            } finally {
                pool.shutdown()
            }
        }
        android.util.Log.d("ZeroApps", "load: ${list.size} apps, ${todo.size} read, ${android.os.SystemClock.elapsedRealtime() - t0} ms")
        return out.filterNotNull()
    }

    private fun isDisabled(p: PackageInfo) = p.applicationInfo?.enabled == false

    private fun sizeOf(app: ApplicationInfo): Long {
        val files = listOfNotNull(app.sourceDir) + app.splitSourceDirs.orEmpty()
        return files.sumOf { java.io.File(it).length() }
    }

    private fun versionCodeOf(p: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()

    /** The saved names and sources are valid only while this stays the same: the language and the firmware build. */
    /* [ZeroLabs] 2026-12-20 3:06 PM - edited: new last part, so that all sources are read again */
    private fun stamp() = java.util.Locale.getDefault().toLanguageTag() + "|" + Build.FINGERPRINT + "|preloaded|adb"

    private fun stampFile(ctx: Context) = java.io.File(ctx.cacheDir, "apps.stamp")

    private fun java.io.File.readTextOrNull(): String? = runCatching { readText() }.getOrNull()

    private fun cacheFile(ctx: Context) = java.io.File(ctx.cacheDir, "apps.json")

    /** The list from the last start. It shows immediately, while the new list loads in the background. */
    fun cached(ctx: Context): List<AppInfo>? = runCatching {
        val a = org.json.JSONArray(cacheFile(ctx).readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONArray(i)
            AppInfo(o.getString(0), o.getString(1), o.getString(2), o.getLong(3), o.getString(4), o.getString(5),
                o.getLong(6), o.getLong(7), o.getBoolean(8), o.getLong(9), o.getBoolean(10))
        }
    }.getOrNull()

    fun saveCache(ctx: Context, apps: List<AppInfo>) {
        val a = org.json.JSONArray()
        for (x in apps) a.put(org.json.JSONArray().put(x.label).put(x.pkg).put(x.versionName).put(x.versionCode)
            .put(x.installer).put(x.initiator).put(x.firstInstall).put(x.lastUpdate).put(x.system)
            .put(x.size).put(x.disabled))
        runCatching { cacheFile(ctx).writeText(a.toString()); stampFile(ctx).writeText(stamp()) }
    }

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= 33) ctx.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /* [ZeroLabs] 2026-12-20 1:38 PM - added: recognize removable preinstalled apps */
    /**
     * Phone makers install some of their apps like normal apps, so that the user can remove them. Android then reports
     * no installer and no system flag. Such an app has the same signature as a system app.
     */
    private fun isPreloaded(pm: PackageManager, pkg: String): Boolean =
        pm.getInstalledApplications(0).any { other ->
            other.flags and ApplicationInfo.FLAG_SYSTEM != 0 && other.packageName != pkg &&
                pm.checkSignatures(pkg, other.packageName) == PackageManager.SIGNATURE_MATCH
        }

    internal fun info(pm: PackageManager, p: PackageInfo): AppInfo? {
        val ai = p.applicationInfo ?: return null
        val system = ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        var installer = ""
        var initiator = ""
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val s = pm.getInstallSourceInfo(p.packageName)
                installer = s.installingPackageName.orEmpty()
                initiator = s.initiatingPackageName.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                installer = pm.getInstallerPackageName(p.packageName).orEmpty()
            }
        } catch (e: Exception) {
            // The package was removed during the scan, so the source is unknown.
        }
        /* [ZeroLabs] 2026-12-20 3:06 PM - edited: an adb install counts as an APK */
        // adb install records no installer, only the initiator com.android.shell. The next line would clear that too.
        if (installer.isEmpty() && initiator in Source.PACKAGE_INSTALLERS) installer = initiator
        // For an install directly from a store, the initiator is the installer. Do not store it twice.
        if (initiator == installer || initiator in Source.PACKAGE_INSTALLERS) initiator = ""
        if (installer.isEmpty() && initiator.isEmpty() && !system && isPreloaded(pm, p.packageName)) installer = PRELOADED
        return AppInfo(
            label = ai.loadLabel(pm).toString().trim().ifEmpty { p.packageName },
            pkg = p.packageName,
            versionName = p.versionName.orEmpty(),
            versionCode = versionCodeOf(p),
            installer = installer,
            initiator = initiator,
            firstInstall = p.firstInstallTime,
            lastUpdate = p.lastUpdateTime,
            system = system,
            size = sizeOf(ai),
            disabled = isDisabled(p),
        )
    }

    /** The name of an app by its package (for "via Telegram"). The package itself if it is not installed. */
    fun labelOf(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }
}
