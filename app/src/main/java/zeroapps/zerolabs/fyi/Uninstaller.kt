package zeroapps.zerolabs.fyi

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.widget.Toast

/** Удаление приложений, в том числе несколькими: следующее — когда Android ответил про предыдущее. */
object Uninstaller {
    /** Очередь удаления нескольких приложений: следующее — когда Android ответил про предыдущее. */
    private val queue = ArrayDeque<Pair<String, String>>()

    fun all(ctx: Context, apps: List<Pair<String, String>>) {
        queue.clear()
        queue.addAll(apps)
        next(ctx)
    }

    /** Следующее из очереди (или ничего). [stop] — пользователь отменил: остальные не трогаем. */
    fun next(ctx: Context, stop: Boolean = false) {
        if (stop) { queue.clear(); return }
        val (pkg, label) = queue.removeFirstOrNull() ?: return
        one(ctx, pkg, label)
    }

    /** Удалить приложение: Android сам спросит подтверждение; ответ — в [UninstallReceiver]. */
    fun one(ctx: Context, pkg: String, label: String) {
        val intent = Intent(ctx, UninstallReceiver::class.java).putExtra(UninstallReceiver.EXTRA_LABEL, label)
        /* [ZeroLabs] 2026-12-19 9:47 PM - edited: PendingIntent flags (moved from: InstallUi.kt) */
        // PackageInstaller adds its status to the intent, so the intent must be mutable.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        try {
            ctx.packageManager.packageInstaller.uninstall(pkg,
                PendingIntent.getBroadcast(ctx, pkg.hashCode(), intent, flags).intentSender)
        } catch (e: Exception) {
            Toast.makeText(ctx, ctx.getString(R.string.uninstall_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
        }
    }
}
