package zeroapps.zerolabs.fyi

/**
 * One app in the list.
 * [installer] is the package that installed the app (Google Play, F-Droid). [initiator] is the app that started the
 * installation of the APK (a browser, Telegram, a file manager). Both can be empty.
 * The dates are milliseconds since 1970 (0 means unknown).
 */
data class AppInfo(
    val label: String,
    val pkg: String,
    val versionName: String = "",
    val versionCode: Long = 0,
    val installer: String = "",
    val initiator: String = "",
    val firstInstall: Long = 0,
    val lastUpdate: Long = 0,
    val system: Boolean = false,
    /* [ZeroLabs] 2026-12-20 3:15 PM - added: size and disabled state */
    /** Bytes of all APK files of the app, without its data. */
    val size: Long = 0,
    val disabled: Boolean = false,
) {
    val source: Source get() = Source.of(installer, initiator, system)
}

/** Stands in for the installer of a removable app that came with the phone. Android records no installer for it. */
const val PRELOADED = "preinstalled"

/** Where the app comes from: a store, an APK, preinstalled, or unknown. */
enum class Source(val title: Int, val color: Int, val stores: List<String> = emptyList()) {
    PLAY(R.string.src_play, 0xFF34A853.toInt(), listOf("com.android.vending")),
    FDROID(R.string.src_fdroid, 0xFF1976D2.toInt(), listOf(
        "org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiav3lli.fdroid",
        "in.sunilpaulmathew.izzyondroid")),
    AURORA(R.string.src_aurora, 0xFF7E57C2.toInt(), listOf("com.aurora.store")),
    OBTAINIUM(R.string.src_obtainium, 0xFF00897B.toInt(), listOf("dev.imranr.obtainium", "dev.imranr.obtainium.fdroid")),
    RUSTORE(R.string.src_rustore, 0xFF0077FF.toInt(), listOf("ru.vk.store")),
    GETAPPS(R.string.src_getapps, 0xFFFF6900.toInt(), listOf("com.xiaomi.market", "com.xiaomi.mipicks")),
    GALAXY(R.string.src_galaxy, 0xFF1428A0.toInt(), listOf("com.sec.android.app.samsungapps")),
    APPGALLERY(R.string.src_appgallery, 0xFFCF0A2C.toInt(), listOf("com.huawei.appmarket")),
    AMAZON(R.string.src_amazon, 0xFFFF9900.toInt(), listOf("com.amazon.venezia")),
    APK(R.string.src_apk, 0xFFF9A825.toInt()),
    PREINSTALLED(R.string.src_preinstalled, 0xFF78909C.toInt(), listOf(PRELOADED)),
    OTHER(R.string.src_other, 0xFF8D6E63.toInt()),
    UNKNOWN(R.string.src_unknown, 0xFF9E9E9E.toInt());

    companion object {
        /** The package installers of Android: the app was installed from a file. */
        val PACKAGE_INSTALLERS = setOf(
            "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.miui.packageinstaller", "com.samsung.android.packageinstaller",
            "com.android.shell",   // adb install
        )

        fun of(installer: String, initiator: String, system: Boolean): Source {
            entries.firstOrNull { installer in it.stores }?.let { return it }
            return when {
                installer in PACKAGE_INSTALLERS -> APK
                installer.isNotEmpty() -> OTHER
                system -> PREINSTALLED
                initiator.isNotEmpty() -> APK
                else -> UNKNOWN
            }
        }
    }
}
