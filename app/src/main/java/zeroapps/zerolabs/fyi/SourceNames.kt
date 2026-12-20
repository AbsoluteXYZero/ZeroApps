package zeroapps.zerolabs.fyi

import android.content.Context

/** The source of an app in words: "Google Play", "APK · via Telegram", or the name of another installer. */
class SourceNames(private val ctx: Context) {
    private val labels = HashMap<String, String>()

    fun of(app: AppInfo): String = of(app.source, app.installer, app.initiator)

    fun of(event: LogEvent): String =
        of(Source.of(event.installer, event.initiator, event.system), event.installer, event.initiator)

    private fun of(source: Source, installer: String, initiator: String): String = when {
        source == Source.APK && initiator.isNotEmpty() -> ctx.getString(R.string.src_apk_via, label(initiator))
        source == Source.OTHER -> label(installer)
        else -> ctx.getString(source.title)
    }

    private fun label(pkg: String) = labels.getOrPut(pkg) { Apps.labelOf(ctx, pkg) }

    /** Forget the names: an installer app can be installed, removed or renamed. */
    fun clear() = labels.clear()
}
