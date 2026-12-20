package zeroapps.zerolabs.fyi

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.ProgressBar

/**
 * The button run: opens the Play page of each chosen app, presses Update (after Enable, when the app is disabled), and
 * returns to this app at the end. Play does the real update. The service reads only the Play Store, and only during a run.
 */
class UpdateRunService : AccessibilityService() {
    companion object {
        private const val PLAY = "com.android.vending"
        private const val LOOK_EVERY = 350L
        /** Time for a page to open. */
        private const val PAGE_LIMIT = 15_000L
        /** The buttons appear later than the name of the app. Only after this time is a missing button certain. */
        private const val BUTTON_LIMIT = 4_000L
        /** After Enable, Play needs time until it offers the update. */
        private const val ENABLE_LIMIT = 10_000L
        private const val AFTER_PRESS = 900L
        private const val DEFER_FOR = 24 * 60 * 60 * 1000L

        private var service: UpdateRunService? = null

        /** Update [updates] through Play. Without the accessibility permission, ask for it. */
        internal fun start(a: Activity, updates: List<AppUpdate>) {
            if (updates.isEmpty()) return
            val ready = service
            if (ready == null) askForPermission(a, updates.first()) else ready.begin(updates)
        }

        private fun askForPermission(a: Activity, first: AppUpdate) {
            val dialog = AlertDialog.Builder(a)
                .setTitle(R.string.run_permission)
                .setMessage(R.string.run_permission_text)
                .setPositiveButton(R.string.run_open_settings) { _, _ ->
                    a.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                .setNeutralButton(R.string.run_only_open) { _, _ -> Store.openPlay(a, first.pkg) }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            Ui.glassDialog(dialog)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var queue: List<AppUpdate> = emptyList()
    private var position = 0
    private var pageOpened = 0L
    /** When the name of the app was first on the screen; 0 before that. */
    private var pageSeen = 0L
    private var enablePressed = 0L
    private var panel: LinearLayout? = null
    private var panelTitle: FitTextView? = null
    private var panelCount: FitTextView? = null

    override fun onServiceConnected() {
        service = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        end(returnToApp = false)
        service = null
        return super.onUnbind(intent)
    }

    /** The run looks at the screen on its own clock, so it needs no events. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    // ---------- the run ----------

    private fun begin(updates: List<AppUpdate>) {
        if (queue.isNotEmpty()) return
        InstallMonitor.start(this)
        queue = updates
        position = 0
        showPanel()
        openPage()
    }

    private fun openPage() {
        val update = queue[position]
        panelTitle?.text = getString(R.string.run_updating, update.label)
        panelCount?.text = getString(R.string.run_count, position + 1, queue.size)
        pageOpened = SystemClock.elapsedRealtime()
        pageSeen = 0
        enablePressed = 0
        val page = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + update.pkg)).setPackage(PLAY)
        try {
            startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            main.postDelayed(look, LOOK_EVERY)
        } catch (e: android.content.ActivityNotFoundException) {
            InstallMonitor.failed(update.pkg, R.string.no_store)
            end(returnToApp = true)
        }
    }

    private val look = Runnable { lookAtPage() }

    private fun lookAtPage() {
        val update = queue.getOrNull(position) ?: return
        val now = SystemClock.elapsedRealtime()
        val nodes = playNodes()
        val items = nodes.map { PageItem(textOf(it), topOf(it), it.isEnabled) }
        val step = PlayPage.read(items, listOf(update.title, update.label), enablePressed > 0)
        if (step != PageStep.Loading && pageSeen == 0L) pageSeen = now

        when (step) {
            PageStep.Loading -> {
                if (now - pageOpened < PAGE_LIMIT) return lookAgain()
                // Unknown page or no network. That is no proof of a missing button, so the app is not deferred.
                InstallMonitor.failed(update.pkg, R.string.run_no_page)
                next()
            }
            is PageStep.Press -> {
                val pressed = press(nodes[step.index])
                if (step.enable) {
                    if (pressed) enablePressed = now
                    return lookAgain()
                }
                if (!pressed) {
                    if (now - pageSeen < BUTTON_LIMIT) return lookAgain()
                    InstallMonitor.failed(update.pkg, R.string.run_press_failed)
                } else {
                    InstallMonitor.pressed(update.pkg)
                }
                main.postDelayed({ next() }, AFTER_PRESS)
            }
            PageStep.AlreadyRunning -> {
                InstallMonitor.pressed(update.pkg)
                next()
            }
            PageStep.NoButton -> {
                val waitUntil = if (enablePressed > 0) enablePressed + ENABLE_LIMIT else pageSeen + BUTTON_LIMIT
                if (now < waitUntil) return lookAgain()
                defer(update)
                next()
            }
        }
    }

    private fun lookAgain() {
        main.postDelayed(look, LOOK_EVERY)
    }

    private fun defer(update: AppUpdate) {
        InstallMonitor.forget(update.pkg)
        val deferral = Deferral(update.newCode, System.currentTimeMillis() + DEFER_FOR)
        UpdateStore.change(this) { it.copy(deferred = it.deferred + (update.pkg to deferral)) }
    }

    private fun next() {
        if (queue.isEmpty()) return
        position++
        if (position < queue.size) openPage() else end(returnToApp = true)
    }

    private fun end(returnToApp: Boolean) {
        main.removeCallbacksAndMessages(null)
        queue = emptyList()
        panel?.let { getSystemService(WindowManager::class.java).removeView(it) }
        panel = null
        if (!returnToApp) return
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(Notifier.EXTRA_UPDATES, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ---------- the Play screen ----------

    /** All visible elements of the Play Store with a text. Empty while another app is in front. */
    private fun playNodes(): List<AccessibilityNodeInfo> {
        val root = rootInActiveWindow ?: return emptyList()
        if (root.packageName != PLAY) return emptyList()
        val found = ArrayList<AccessibilityNodeInfo>()
        val open = ArrayDeque<AccessibilityNodeInfo>()
        open += root
        while (open.isNotEmpty()) {
            val node = open.removeFirst()
            if (node.isVisibleToUser && textOf(node).isNotBlank()) found += node
            for (index in 0 until node.childCount) node.getChild(index)?.let { open += it }
        }
        return found
    }

    private fun textOf(node: AccessibilityNodeInfo): String =
        (node.text ?: node.contentDescription ?: "").toString()

    private fun topOf(node: AccessibilityNodeInfo): Int = Rect().also { node.getBoundsInScreen(it) }.top

    /** Press the element itself or the button around its text. When Play refuses both, tap the place on the screen. */
    private fun press(node: AccessibilityNodeInfo): Boolean {
        var target: AccessibilityNodeInfo? = node
        for (level in 0..4) {
            val current = target ?: break
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            target = current.parent
        }
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        if (bounds.isEmpty) return false
        val point = Path().apply { moveTo(bounds.exactCenterX(), bounds.exactCenterY()) }
        val tap = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(point, 0, 60)).build()
        return dispatchGesture(tap, null, null)
    }

    // ---------- the panel over Play ----------

    private fun showPanel() {
        Ui.init(this)
        fun px(v: Float) = Ui.dp(this, v).toInt()
        val title = FitTextView(this, 15.5f).apply { typeface = Ui.medium; setTextColor(Ui.TEXT) }
        val count = FitTextView(this, 13f).apply { setTextColor(Ui.TEXT2) }
        val view = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(18f), px(14f), px(10f), px(14f))
            background = Ui.pill(context, Ui.surface, Ui.ink(0x33), 22f)
        }
        view.addView(ProgressBar(this).apply { indeterminateTintList = ColorStateList.valueOf(Ui.primary) },
            LinearLayout.LayoutParams(px(26f), px(26f)))
        view.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14f), 0, px(8f), 0)
            addView(title)
            addView(count)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        view.addView(FitTextView(this, 16f).apply {
            setText(R.string.run_stop)
            typeface = Ui.bold
            gravity = Gravity.CENTER
            setTextColor(Ui.HOT)
            setPadding(px(14f), px(12f), px(14f), px(12f))
            setOnClickListener { end(returnToApp = true) }
        })
        val params = WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels.coerceAtMost(px(520f)) - px(24f),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Not focusable: Play must stay the active window, or the run cannot read it.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = px(28f)
        }
        getSystemService(WindowManager::class.java).addView(view, params)
        panel = view
        panelTitle = title
        panelCount = count
    }
}
