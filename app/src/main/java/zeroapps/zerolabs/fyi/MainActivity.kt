package zeroapps.zerolabs.fyi

import zeroapps.zerolabs.fyi.uikit.Expressive
import zeroapps.zerolabs.fyi.uikit.EdgeBlur
import zeroapps.zerolabs.fyi.uikit.Haptics
import zeroapps.zerolabs.fyi.uikit.Help
import android.accounts.AccountManager
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import zeroapps.zerolabs.fyi.play.LibraryStore
import zeroapps.zerolabs.fyi.play.LibrarySyncService
import zeroapps.zerolabs.fyi.play.LibrarySyncState
import zeroapps.zerolabs.fyi.play.PlayAccount

/* [ZeroLabs] 2026-12-20 3:15 PM - added: filters for the state of an app */
/** States of an app that have their own filter. The filter shows only when there are such apps. */
private enum class AppState(val title: Int, val help: Int) {
    REMOVED(R.string.removed_chip, R.string.h_chip_removed),
    ABANDONED(R.string.abandoned_chip, R.string.h_chip_abandoned),
    DISABLED(R.string.disabled_chip, R.string.h_chip_disabled),
}

class MainActivity : Activity() {
    private companion object {
        const val REQUEST_ACCOUNT = 1
        const val REQUEST_APPROVAL = 2
    }

    internal lateinit var prefs: Prefs
    private lateinit var list: ListView
    private lateinit var topBar: View
    private lateinit var topScrim: View
    /** Soft edge at the top of the list, below the bar: a gradual blur. */
    private lateinit var edges: EdgeBlur
    private lateinit var searchField: EditText
    private lateinit var summary: LinearLayout
    private lateinit var chipsBox: LinearLayout
    private lateinit var chipsScroll: View
    /* [ZeroLabs] 2026-12-20 1:30 PM - added: updates list on the main screen */
    private lateinit var slider: ModeSlider
    /** Line with the time of the last check, in place of the filters. */
    private lateinit var checkLine: LinearLayout
    private lateinit var checkText: TextView
    private lateinit var selectAllButton: View
    private lateinit var selAppsRow: LinearLayout
    private lateinit var selUpdatesRow: LinearLayout
    /** Links to the ignored, deferred and priority apps, below the updates. */
    private lateinit var updateLinks: LinearLayout
    private var updatesMode = false
    private var updates: List<AppUpdate> = emptyList()

    /** The search is open: the summary and the filters are hidden, and the results start below the search field. */
    private val searching get() = searchOpen
    private val adapter = Adapter()
    internal val io = Executors.newSingleThreadExecutor()
    internal val main = Handler(Looper.getMainLooper())

    /** All installed apps (null while they load). */
    internal var installed: List<AppInfo>? = null
        private set
    private var filter: Source? = null
    /* [ZeroLabs] 2026-12-19 11:29 PM - added: filter by the Play library */
    /** Apps that the Google account owns on Play; empty when the library was never synced. */
    private var owned: Set<String> = emptySet()
    /** true: only apps that are owned on Play, false: only the others, null: all. */
    private var ownedFilter: Boolean? = null
    private var libraryRead = false
    /* [ZeroLabs] 2026-12-20 3:15 PM - edited: filters for the state of an app */
    /** Installed apps that have no page on Play any more. */
    private var removed: Set<String> = emptySet()
    /** Installed apps without a release on Play in the last two years. */
    private var abandoned: Set<String> = emptySet()
    private var stateFilter: AppState? = null
    /** Selection of several apps (long press on a row): the selected packages. */
    private val selected = LinkedHashSet<String>()
    private val selecting get() = selected.isNotEmpty()
    private lateinit var selBar: LinearLayout
    private lateinit var selTitle: TextView
    /** The rows that show now, for the "All" button. */
    private var shownApps: List<AppInfo> = emptyList()

    private var query = ""
    private val sources = SourceNames(this)
    private var insetBottom = 0

    internal fun dp(v: Float) = Ui.dp(this, v).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        Kit.init(this)
        // The theme can change from outside: "as in the system" follows the dark mode of Android.
        if (!Ui.isCurrent(this, prefs.theme())) Ui.apply(this, prefs.theme())
        setTheme(if (Ui.light) R.style.AppTheme_Light else R.style.AppTheme)
        super.onCreate(savedInstanceState)
        Ui.forgetDialogs()
        restoreState(savedInstanceState)
        openUpdatesFrom(intent)
        openRemovedFrom(intent)
        buildUi()
        Notifier.createChannels(this)
        Rescan.ensure(this)
    }

    /* [ZeroLabs] 2026-12-20 2:12 PM - added: ask for the Google account at the first start */
    /**
     * Ask once for the Google account. The notification prompt of Android appears first and takes the focus, so this
     * waits a moment and asks only when no other window is in front.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || prefs.accountAsked || PlayAccount(this).name.isNotEmpty()) return
        main.postDelayed({ if (!isDestroyed && hasWindowFocus() && !prefs.accountAsked) askForAccount() }, 800)
    }

    private fun askForAccount() {
        prefs.accountAsked = true
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.lib_sign_in)
            .setMessage(R.string.account_text)
            .setPositiveButton(R.string.account_choose) { _, _ -> pickAccount() }
            .setNegativeButton(R.string.account_later, null)
            .setCancelable(false)
            .show()
        Ui.glassDialog(dialog)
    }

    private fun pickAccount() = startActivityForResult(PlayAccount.pickerIntent(), REQUEST_ACCOUNT)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == REQUEST_ACCOUNT) {
            val name = data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME) ?: return
            PlayAccount(this).choose(name)
        }
        // The first connection registers the phone with Play. The update check waits for it, so that it happens once.
        LibrarySyncService.start(this)
    }

    /** State of the library sync: the first one can need the user's approval and ends with an update check. */
    private val onLibrarySync: () -> Unit = {
        val approval = LibrarySyncState.approval
        if (approval != null) {
            LibrarySyncState.approval = null
            startActivityForResult(approval, REQUEST_APPROVAL)
        } else if (!LibrarySyncState.running && LibrarySyncState.error.isEmpty()) {
            reload()
            io.execute { UpdateService.checkWhenOld(this) }
        }
    }

    /* [ZeroLabs] 2026-12-20 3:15 PM - added: the notification of a removed app opens its filter */
    private fun openRemovedFrom(intent: Intent?): Boolean {
        if (intent?.getBooleanExtra(Notifier.EXTRA_REMOVED, false) != true) return false
        intent.removeExtra(Notifier.EXTRA_REMOVED)
        updatesMode = false
        searchOpen = false
        query = ""
        selected.clear()
        filter = null
        ownedFilter = null
        stateFilter = AppState.REMOVED
        // The loaded list can be older than the notification. Until the next load, an empty filter stays on.
        libraryRead = false
        return true
    }

    /** The notification of a starred app opens the updates list. */
    private fun openUpdatesFrom(intent: Intent?) {
        if (intent?.getBooleanExtra(Notifier.EXTRA_UPDATES, false) != true) return
        intent.removeExtra(Notifier.EXTRA_UPDATES)
        updatesMode = true
        searchOpen = false
        query = ""
        selected.clear()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val wasUpdates = updatesMode
        openUpdatesFrom(intent)
        if (updatesMode && !wasUpdates) buildUi()
        if (openRemovedFrom(intent)) {
            buildUi()
            reload()
        }
    }

    /* [ZeroLabs] 2026-12-19 11:03 PM - added: shared card for one app */
    private fun showCard(app: AppInfo) {
        val code = if (app.versionCode > 0) " (${app.versionCode})" else ""
        val showInstaller = app.installer.isNotEmpty() && app.source != Source.OTHER && app.source != Source.PREINSTALLED
        val updated = app.lastUpdate > app.firstInstall + 60_000
        AppCard.show(this, CardSubject(
            id = app.pkg,
            title = app.label,
            subtitle = app.pkg,
            info = listOf(
                R.string.d_source to sources.of(app),
                R.string.d_installer to if (showInstaller) app.installer else "",
                R.string.d_version to (app.versionName + code).trim(),
                R.string.d_installed to dateText(app.firstInstall),
                R.string.d_updated to if (updated) dateText(app.lastUpdate) else "",
                R.string.d_type to if (app.system) getString(R.string.d_system) else "",
            ),
            openStore = { Store.open(this, app) },
        ), changed = { refresh() })
    }

    internal fun openLibrary() = startActivity(Intent(this, LibraryActivity::class.java))
    internal fun openLog() = startActivity(Intent(this, LogActivity::class.java))

    // ---------- state while Android recreates the screen (rotation, language, system theme, low memory) ----------

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", query)
        outState.putBoolean("searchOpen", searchOpen)
        outState.putString("filter", filter?.name)
        outState.putBoolean("updatesMode", updatesMode)
        outState.putString("ownedFilter", ownedFilter?.toString())
        outState.putString("stateFilter", stateFilter?.name)
        outState.putStringArrayList("selected", ArrayList(selected))
    }

    private fun restoreState(b: Bundle?) {
        if (b == null) return
        query = b.getString("query").orEmpty()
        searchOpen = b.getBoolean("searchOpen")
        filter = b.getString("filter")?.let { n -> Source.entries.firstOrNull { it.name == n } }
        updatesMode = b.getBoolean("updatesMode")
        ownedFilter = b.getString("ownedFilter")?.toBooleanStrictOrNull()
        stateFilter = b.getString("stateFilter")?.let { name -> AppState.entries.firstOrNull { it.name == name } }
        selected.addAll(b.getStringArrayList("selected").orEmpty())
    }

    /** Build the whole screen in the current colors, at the start and after a theme change. This avoids a flash. */
    internal fun buildUi() {
        setupWindow()
        setContentView(R.layout.activity_main)

        list = findViewById(R.id.list)
        topBar = findViewById(R.id.topBar)
        topScrim = findViewById(R.id.topScrim)
        // A soft edge instead of a plain shade: the list itself blurs at the top.
        edges = EdgeBlur.wrap(list, 0f, Ui.withAlpha(Ui.base, 0.55f), Ui.withAlpha(Ui.base, 0.35f))!!
        /* [ZeroLabs] 2026-12-19 9:55 PM - removed: blur at the bottom edge */
        edges.alwaysTop = true   // The blur below the bar always shows, also before scrolling.
        topScrim.visibility = View.GONE
        searchField = findViewById(R.id.searchField)
        val barFill = Ui.withAlpha(Ui.mix(Ui.base, Ui.surface, 0.6f), 0.9f)
        findViewById<View>(R.id.bar).background = GlassDrawable(this, 24f, barFill)
        topScrim.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Ui.withAlpha(Ui.base, 0.94f), Ui.withAlpha(Ui.base, 0.7f), Ui.withAlpha(Ui.base, 0f)))

        applyThemeToViews()
        setupTopBar()
        buildHeader()
        setupInsets()
        list.adapter = adapter
        list.setOnItemClickListener { parent, view, pos, _ ->
            val update = parent.getItemAtPosition(pos) as? AppUpdate
            if (update != null) {
                if (selecting) { toggleSelected(update.pkg); return@setOnItemClickListener }
                Haptics.play(Haptics.Kind.TAP)
                installed?.firstOrNull { it.pkg == update.pkg }?.let { showCard(it) }
                return@setOnItemClickListener
            }
            val r = parent.getItemAtPosition(pos) as? Row ?: return@setOnItemClickListener
            if (selecting) { toggleSelected(r.app.pkg); return@setOnItemClickListener }
            Haptics.play(Haptics.Kind.TAP)
            showCard(r.app)
        }
        // A long press selects several apps.
        list.setOnItemLongClickListener { parent, _, pos, _ ->
            val item = parent.getItemAtPosition(pos)
            val pkg = (item as? Row)?.app?.pkg ?: (item as? AppUpdate)?.pkg ?: return@setOnItemLongClickListener false
            toggleSelected(pkg)
            true
        }
        buildSelectionBar()
        // After a theme change or a new start of the screen: restore the search from the saved state.
        if (searchOpen) {
            showSearchField(true)
            summary.visibility = View.GONE
            searchField.setText(query)
        }
        render()
    }

    override fun onDestroy() {
        io.shutdown()   // The background thread of this screen must end with the screen.
        super.onDestroy()
    }

    /* [ZeroLabs] 2026-12-19 9:55 PM - added: live list while the screen is open */
    private val onLogChanged: () -> Unit = { reload() }

    override fun onStart() {
        super.onStart()
        EventLog.addListener(onLogChanged)
        UpdateState.listener = { loadUpdates() }
        LibrarySyncState.listener = onLibrarySync
        InstallMonitor.start(this)
        InstallMonitor.listener = { adapter.notifyDataSetChanged() }
        reload()
        io.execute {
            UpdateService.schedule(this)
            UpdateService.checkWhenOld(this)
        }
    }

    override fun onStop() {
        EventLog.removeListener(onLogChanged)
        UpdateState.listener = null
        // The library screen can already have its own listener: it starts before this screen stops.
        if (LibrarySyncState.listener === onLibrarySync) LibrarySyncState.listener = null
        InstallMonitor.listener = null
        super.onStop()
    }

    // ---------- window and bar ----------

    @Suppress("DEPRECATION")
    private fun setupWindow() {
        window.setBackgroundDrawable(if (Ui.aurora) AuroraDrawable() else android.graphics.drawable.ColorDrawable(Ui.base))
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            (if (Ui.light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
    }

    /** Set the colors of the layout for the current theme. The light theme has dark status bar icons. */
    private fun applyThemeToViews() {
        if (Build.VERSION.SDK_INT >= 30) {
            val light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (Ui.light) light else 0, light)
        }
        val tint = android.content.res.ColorStateList.valueOf(Ui.TEXT)
        for (id in intArrayOf(R.id.btnSearch, R.id.btnMore, R.id.btnSearchClose))
            findViewById<ImageButton>(id).imageTintList = tint
        findViewById<TextView>(R.id.title).setTextColor(Ui.TEXT3)   // hint in the search bar
        searchField.setTextColor(Ui.TEXT)
        searchField.setHintTextColor(Ui.TEXT3)
    }

    @Suppress("DEPRECATION")
    private fun setupInsets() {
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { _, ins ->
            val top: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                top = bars.top; insetBottom = bars.bottom
                topBar.setPadding(dp(12f) + bars.left, bars.top + dp(4f), dp(12f) + bars.right, 0)
                list.setPadding(bars.left, list.paddingTop, bars.right, list.paddingBottom)
            } else {
                top = ins.systemWindowInsetTop; insetBottom = ins.systemWindowInsetBottom
                topBar.setPadding(dp(12f), top + dp(8f), dp(12f), 0)
            }
            updateListPadding()
            ins
        }
        // The list starts below the floating bar and scrolls under it.
        topBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateListPadding() }
    }

    /** Header of the list (summary and filters). The space for the bar belongs to it, not to the list. */
    private lateinit var headerBox: LinearLayout

    private fun updateListPadding() {
        // At the top: full blur behind the bar, and a gradual transition directly below it.
        edges.topBand = topBar.height + dp(48f)
        edges.topRamp = dp(64f)
        val top = topBar.height + dp(10f)
        val bottom = insetBottom + dp(16f) + (if (::selBar.isInitialized && selBar.visibility == View.VISIBLE) selBar.height + dp(12f) else 0)
        // The header holds the space for the bar. When the paddingTop of a ListView changes, the first row keeps its old
        // position. The summary then moved under the bar at the start, because the saved list shows before the layout.
        if (headerBox.paddingTop != top || list.paddingTop != 0 || list.paddingBottom != bottom) list.post {
            headerBox.setPadding(headerBox.paddingLeft, top, headerBox.paddingRight, headerBox.paddingBottom)
            list.setPadding(list.paddingLeft, 0, list.paddingRight, bottom)
        }
    }

    private fun setupTopBar() {
        // The whole bar except the menu button opens the search: the title, the empty space and the magnifier.
        val toggleSearch = View.OnClickListener { if (!searchOpen) showSearch(true) }
        findViewById<View>(R.id.bar).apply {
            setOnClickListener(toggleSearch)
            foreground = Ui.ripple(this@MainActivity, 24f)
        }
        findViewById<TextView>(R.id.title).setOnClickListener(toggleSearch)
        findViewById<View>(R.id.btnSearch).setOnClickListener(toggleSearch)
        findViewById<View>(R.id.btnSearchClose).setOnClickListener { showSearch(false) }
        findViewById<View>(R.id.btnMore).setOnClickListener { showMenu(it) }
        // Help on a long press
        Help.attach(findViewById(R.id.bar), R.string.search_apps, R.string.h_search)
        Help.attach(findViewById(R.id.title), R.string.search_apps, R.string.h_search)
        Help.attach(findViewById(R.id.btnSearch), R.string.search_apps, R.string.h_search)
        Help.attach(findViewById(R.id.btnMore), R.string.more, R.string.h_more)
        // Vibration click on the buttons of the bar
        for (id in intArrayOf(R.id.bar, R.id.title, R.id.btnSearch, R.id.btnSearchClose, R.id.btnMore))
            Haptics.onClick(findViewById(id))
        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty().trim(); render() }
        })
    }

    private var searchOpen = false

    /* [ZeroLabs] 2026-12-20 1:43 PM - added: the bar itself is the search field */
    private fun showSearchField(show: Boolean) {
        searchField.setVisible(show)
        findViewById<View>(R.id.btnSearchClose).setVisible(show)
        findViewById<View>(R.id.title).setVisible(!show)
        findViewById<View>(R.id.btnMore).setVisible(!show)
    }

    private fun showSearch(show: Boolean) {
        searchOpen = show
        val imm = getSystemService(InputMethodManager::class.java)
        /** The summary and the filters hide during a search. The list header then shrinks to zero. */
        fun layoutFor(searchOn: Boolean) {
            summary.visibility = if (searchOn) View.GONE else View.VISIBLE
            render()
            list.setSelection(0)
        }
        if (show) {
            showSearchField(true)
            layoutFor(true)
            searchField.requestFocus()
            imm.showSoftInput(searchField, 0)
        } else {
            imm.hideSoftInputFromWindow(searchField.windowToken, 0)
            showSearchField(false)
            searchField.setText("")
            layoutFor(false)
        }
    }

    private fun buildHeader() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headerBox = box
        summary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Expressive: the summary sits in a tonal container with large corners.
            background = if (Ui.EXPRESSIVE) Expressive.pill(this@MainActivity, Ui.primaryContainer, 32f) else GlassDrawable(this@MainActivity, 28f)
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
        }
        box.addView(summary, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(12f); rightMargin = dp(12f); bottomMargin = dp(12f)
        })
        slider = ModeSlider(this) { toUpdates ->
            updatesMode = toUpdates
            selected.clear()
            render()
        }
        box.addView(slider, LinearLayout.LayoutParams(-1, dp(46f)).apply {
            leftMargin = dp(12f); rightMargin = dp(12f); bottomMargin = dp(8f)
        })
        buildUpdateLines()
        box.addView(checkLine)
        chipsBox = LinearLayout(this).apply { setPadding(dp(12f), 0, dp(12f), 0) }
        chipsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipsBox)
        }
        box.addView(chipsScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6f) })
        Help.attach(summary, R.string.h_summary_t, R.string.h_summary)
        list.addHeaderView(box, null, false)
        // ListView does not shrink a footer that is gone, only its content: the links sit in their own frame.
        /* [ZeroLabs] 2026-12-20 11:07 PM - edited: the links scroll when the words of a language are too long for one row */
        list.addFooterView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(updateLinks)
        }, null, false)
    }

    private fun buildUpdateLines() {
        checkText = FitTextView(this, 13f).apply { setTextColor(Ui.TEXT3) }
        checkLine = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22f), 0, dp(12f), dp(4f))
            addView(checkText, LinearLayout.LayoutParams(0, -2, 1f))
            selectAllButton = textButton(getString(R.string.up_select_all)) { selectAllUpdates() }
            addView(selectAllButton, LinearLayout.LayoutParams(-2, dp(38f)))
            addView(textButton(getString(R.string.up_check_now)) { checkUpdatesNow() }, LinearLayout.LayoutParams(-2, dp(38f)))
        }
        updateLinks = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(8f), dp(12f), 0)
        }
    }

    private fun shownUpdates() = UpdateRules.shown(updates, UpdateStore.lists(this), System.currentTimeMillis())

    private fun selectAllUpdates() {
        selected.addAll(shownUpdates().map { it.pkg })
        Haptics.play(Haptics.Kind.TICK)
        render()
    }

    private fun updateSelected() {
        val chosen = shownUpdates().filter { it.pkg in selected }
        clearSelection()
        UpdateRunService.start(this, chosen)
    }

    private fun checkUpdatesNow() {
        if (PlayAccount(this).name.isEmpty()) pickAccount() else UpdateService.check(this)
    }

    /** Read the stored updates again. [UpdateState] calls this when a check starts or ends and when a list changes. */
    private fun loadUpdates() {
        io.execute {
            val found = UpdateStore.updates(this)
            val pages = UpdateStore.pages(this)
            main.post {
                if (isDestroyed) return@post
                updates = found
                showPages(pages)
                render()
            }
        }
    }

    private fun showPages(pages: PageCheck) {
        removed = pages.removed
        abandoned = UpdateRules.abandoned(pages, System.currentTimeMillis())
    }

    private fun isIn(app: AppInfo, state: AppState) = when (state) {
        AppState.REMOVED -> app.pkg in removed
        AppState.ABANDONED -> app.pkg in abandoned
        AppState.DISABLED -> app.disabled
    }

    // ---------- data ----------

    private fun reload() {
        // The first view is the list from the last start. Only the new list is saved and written to the event log.
        if (installed == null) Thread {
            val old = Apps.cached(this) ?: return@Thread
            main.post {
                if (isDestroyed || installed != null) return@post
                installed = old
                render()
            }
        }.start()
        val before = installed
        io.execute {
            // Unchanged apps keep their name and source from the previous list (from memory or from the cache on disk).
            val apps = Apps.load(this, before ?: Apps.cached(this))
            Apps.saveCache(this, apps)
            /* [ZeroLabs] 2026-12-19 9:55 PM - edited: the event log replaces History */
            // Finds changes that no broadcast reported, for example while Android had stopped the app.
            Notifier.show(this, EventLog.sync(this))
            val library = LibraryStore.ownedApps(this)
            val found = UpdateStore.updates(this)
            val pages = UpdateStore.pages(this)
            main.post {
                if (isDestroyed) return@post
                installed = apps
                owned = library
                updates = found
                showPages(pages)
                libraryRead = true
                sources.clear()
                Icons.forgetMissing()
                render()
            }
        }
    }

    // ---------- selection of several apps ----------

    private fun toggleSelected(pkg: String) {
        if (!selected.remove(pkg)) selected += pkg
        Haptics.play(Haptics.Kind.TICK)
        render()
    }

    private fun clearSelection() {
        selected.clear()
        render()
    }

    /** The bar at the bottom: "Selected: N" and the actions for the selected apps. */
    private fun buildSelectionBar() {
        val root = findViewById<android.widget.FrameLayout>(R.id.root)
        selBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(14f))
            background = GlassDrawable(this@MainActivity, 28f, Ui.withAlpha(Ui.mix(Ui.base, Ui.surface, 0.6f), 0.92f))
            elevation = Ui.dp(this@MainActivity, 8f)
            visibility = View.GONE
            isClickable = true   // Touches do not go through the bar to the list.
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        selTitle = text(16f, Ui.TEXT, Ui.medium)
        head.addView(selTitle, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(TextView(this).apply {
            text = "✕"; textSize = 18f; setTextColor(Ui.TEXT2); gravity = Gravity.CENTER
            background = Ui.ripple(this@MainActivity, 100f)
            setOnClickListener { clearSelection() }
            Haptics.onClick(this)
        }, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        selBar.addView(head)
        val row = LinearLayout(this).apply { isBaselineAligned = false }
        fun act(label: String, color: Int, block: () -> Unit) =
            row.addView(textButton(label, color, block), LinearLayout.LayoutParams(0, dp(42f), 1f))
        act(getString(R.string.sel_all), Ui.primary) {
            selected.addAll(shownApps.map { it.pkg }); render()
        }
        /* [ZeroLabs] 2026-12-19 9:41 PM - removed: leave-out button */
        act(getString(R.string.sel_share), Ui.primary) { shareSelected() }
        act(getString(R.string.sel_uninstall), Ui.HOT) { uninstallSelected() }
        selAppsRow = row
        selBar.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f) })
        selUpdatesRow = LinearLayout(this).apply {
            addView(textButton(getString(R.string.sel_all)) { selectAllUpdates() }, LinearLayout.LayoutParams(0, dp(42f), 1f))
            addView(textButton(getString(R.string.up_update_selected)) { updateSelected() }, LinearLayout.LayoutParams(0, dp(42f), 2f))
        }
        selBar.addView(selUpdatesRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f) })
        root.addView(selBar, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            leftMargin = dp(12f); rightMargin = dp(12f); bottomMargin = insetBottom + dp(12f)
        })
        selBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateListPadding() }
    }

    /** Show or hide the selection bar and update its texts. */
    private fun updateSelectionBar() {
        if (!::selBar.isInitialized) return
        val show = selecting
        if (show) {
            selTitle.text = getString(R.string.sel_count, selected.size)
            val inUpdates = updatesMode && !searching
            selAppsRow.setVisible(!inUpdates)
            selUpdatesRow.setVisible(inUpdates)
            val lp = selBar.layoutParams as android.widget.FrameLayout.LayoutParams
            if (lp.bottomMargin != insetBottom + dp(12f)) { lp.bottomMargin = insetBottom + dp(12f); selBar.layoutParams = lp }
        }
        if ((selBar.visibility == View.VISIBLE) != show) {
            selBar.visibility = if (show) View.VISIBLE else View.GONE
            updateListPadding()
        }
    }

    private fun selectedApps() = installed.orEmpty().filter { it.pkg in selected }

    /** Share the selected apps as text, with the notes. */
    private fun shareSelected() {
        val apps = AppSort.sorted(selectedApps())
        if (apps.isEmpty()) return
        val text = apps.joinToString("\n") { a ->
            val note = NoteStore.newest(this, a.pkg)
            "• ${a.label} — ${a.pkg} — ${sources.of(a)}" +
                (if (note.isNotEmpty()) " — $note" else "")
        }
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }, getString(R.string.share_list)))
    }

    /** Uninstall the selected apps: one confirmation here, and then Android asks for each app. */
    private fun uninstallSelected() {
        val apps = AppSort.sorted(selectedApps()).filter { !it.system && it.pkg != packageName }
        if (apps.isEmpty()) { Toast.makeText(this, R.string.sel_nothing_to_remove, Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this)
            .setTitle(resources.getQuantityString(R.plurals.sel_uninstall_title, apps.size, apps.size))
            .setMessage(apps.joinToString(", ") { it.label } + "\n\n" + getString(R.string.sel_uninstall_text))
            .setPositiveButton(R.string.sel_uninstall) { _, _ ->
                Uninstaller.all(this, apps.map { it.pkg to it.label })
                clearSelection()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show().also { Ui.glassDialog(it) }
    }

    /** Refresh the list and the summary, for example after a note changed. */
    fun refresh() { if (!isDestroyed) render() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Back: first clear the selection, then close the search, then leave the app.
        when {
            selecting -> clearSelection()
            searchOpen -> showSearch(false)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    /** The apps that the list shows: without the system apps when they are hidden. */
    private fun visible(apps: List<AppInfo>) = if (prefs.showSystem) apps else apps.filter { !it.system }

    private fun current(): List<AppInfo>? = installed?.let { visible(it) }

    /** The same as [current], in the chosen order. The order is kept, and the filters do not change it. */
    private fun currentSorted(): List<AppInfo>? =
        installed?.let { visible(model.sorted(it, prefs.appOrder)) }

    private val model = ListModel()

    internal fun render() {
        renderSummary()
        val showUpdates = updatesMode && !searching
        renderUpdateParts(showUpdates)
        if (showUpdates) {
            shownApps = emptyList()
            val shown = shownUpdates()
            selected.retainAll(shown.mapTo(HashSet()) { it.pkg })
            selectAllButton.setVisible(shown.isNotEmpty())
            updateSelectionBar()
            updateListPadding()
            adapter.update(shown.ifEmpty { listOf(emptyUpdatesText()) })
            return
        }
        val apps = currentSorted() ?: run { adapter.update(emptyList()); renderChips(emptyList()); return }
        renderChips(apps)
        var shown = apps
        // The filters are hidden during a search, so it looks at all apps.
        if (!searching) {
            filter?.let { f -> shown = shown.filter { it.source == f } }
            ownedFilter?.let { wanted -> shown = shown.filter { (it.pkg in owned) == wanted } }
            stateFilter?.let { state -> shown = shown.filter { isIn(it, state) } }
        }
        if (query.isNotEmpty()) {
            val q = query.lowercase()
            // Search in the name, in the package and in the notes.
            shown = shown.filter { model.matches(it, q) { NoteStore.searchText(this, it.pkg) } }
        }
        shownApps = shown
        // Remove apps from the selection that no longer exist.
        val have = installed?.mapTo(HashSet()) { it.pkg }
        if (have != null) selected.retainAll(have)
        updateSelectionBar()
        updateListPadding()
        val items = ArrayList<Any>()
        var section = ""
        val order = prefs.appOrder
        for (a in shown) {
            val s = sectionOf(a, order)
            if (s != section) { section = s; items += s }
            items += Row(a, sources.of(a), detailOf(a, order), selected = a.pkg in selected,
                note = NoteStore.newest(this, a.pkg))
        }
        // Expressive: the rows of one letter form a group. The first and the last row have large corners.
        for (i in items.indices) {
            val r = items[i] as? Row ?: continue
            r.groupTop = items.getOrNull(i - 1) !is Row
            r.groupBottom = items.getOrNull(i + 1) !is Row
        }
        if (items.isEmpty()) items += getString(R.string.nothing_found)
        adapter.update(items)
    }

    private fun emptyUpdatesText(): String = getString(when {
        UpdateState.running -> R.string.up_checking
        UpdateStore.lastCheck(this) == 0L -> R.string.up_never
        else -> R.string.up_none
    })

    /** The slider, the line with the last check, and the links to the user's lists. */
    private fun renderUpdateParts(showUpdates: Boolean) {
        slider.setVisible(!searching)
        chipsScroll.setVisible(!searching && !showUpdates)
        checkLine.setVisible(showUpdates)
        updateLinks.setVisible(showUpdates)

        val lists = UpdateStore.lists(this)
        val now = System.currentTimeMillis()
        val checking = UpdateState.running
        val count = UpdateRules.shown(updates, lists, now).size
        val apps = getString(R.string.up_all_apps) + " · " + (current()?.size ?: 0)
        val label = getString(R.string.up_title) + " ·" + if (checking) "" else " $count"
        slider.show(updatesMode, apps, label, checking)
        if (!showUpdates) return

        val last = UpdateStore.lastCheck(this)
        checkText.text = when {
            checking -> getString(R.string.up_checking)
            UpdateState.error.isNotEmpty() -> getString(R.string.up_failed, UpdateState.error)
            last == 0L -> getString(R.string.up_not_checked)
            else -> getString(R.string.up_checked, android.text.format.DateUtils.getRelativeTimeSpanString(
                last, now, android.text.format.DateUtils.MINUTE_IN_MILLIS))
        }
        updateLinks.removeAllViews()
        val hidden = lists.ignored.size + lists.skipped.size
        link(R.string.up_ignored, hidden) { showIgnored() }
        val deferred = updates.filter { UpdateRules.status(it, lists, now) == UpdateStatus.DEFERRED }
        link(R.string.up_deferred, deferred.size) {
            updateListDialog(R.string.up_deferred, R.string.up_deferred_text, deferred.map { it.pkg to it.label }) { pkg ->
                UpdateStore.change(this) { it.copy(deferred = it.deferred - pkg) }
            }
        }
        link(R.string.up_priority, lists.priority.size) {
            updateListDialog(R.string.up_priority, R.string.up_priority_text, named(lists.priority)) { pkg ->
                UpdateStore.change(this) { it.copy(priority = it.priority - pkg) }
            }
        }
    }

    private fun link(title: Int, count: Int, onClick: () -> Unit) {
        if (count == 0) return
        updateLinks.addView(optionLabel(getString(title) + " · " + count, selected = false, onClick = onClick), optionParams())
    }

    /** Package and name, in the order of the names. */
    private fun named(packages: Collection<String>): List<Pair<String, String>> {
        val labels = installed.orEmpty().associate { it.pkg to it.label }
        return packages.map { it to (labels[it] ?: it) }.sortedBy { it.second.lowercase() }
    }

    private fun showIgnored() {
        val lists = UpdateStore.lists(this)
        val skipped = named(lists.skipped.keys).map { (pkg, label) -> pkg to getString(R.string.up_skipped_entry, label) }
        updateListDialog(R.string.up_ignored, R.string.up_ignored_text, named(lists.ignored) + skipped) { pkg ->
            UpdateStore.change(this) { it.copy(ignored = it.ignored - pkg, skipped = it.skipped - pkg) }
        }
    }

    /* [ZeroLabs] 2026-12-20 11:07 PM - edited: dates in the order of the chosen language */
    private val dayFmt by lazy { dateFormat("dMMMyyyy") }
    /** A date format with the parts of [parts], in the order that the language uses. */
    private fun dateFormat(parts: String): SimpleDateFormat {
        val locale = Locale.getDefault()
        return SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, parts), locale)
    }
    fun dateText(ms: Long) = if (ms <= 0) "" else dayFmt.format(Date(ms))

    // ---------- header: summary and filters ----------

    private fun text(size: Float, color: Int, face: android.graphics.Typeface = Ui.regular) = TextView(this).apply {
        textSize = size; setTextColor(color); typeface = face; setLineSpacing(0f, 1.1f)
    }

    /* [ZeroLabs] 2026-12-19 9:41 PM - edited: summary without save and restore */
    internal fun renderSummary() {
        summary.removeAllViews()
        val apps = current()
        if (apps == null) {
            summary.addView(text(15f, Ui.TEXT2).apply { setText(R.string.loading) })
            return
        }
        val count = if (Ui.EXPRESSIVE) {
            text(64f, Ui.onPrimaryContainer, Ui.heavy).apply { includeFontPadding = false }
        } else {
            text(44f, Ui.primary, Ui.bold)
        }
        count.text = apps.size.toString()
        val big = LinearLayout(this).apply { gravity = Gravity.BOTTOM }
        big.addView(count)
        big.addView(text(18f, Ui.TEXT2, Ui.medium).apply {
            text = resources.getQuantityString(R.plurals.apps, apps.size)
            setPadding(dp(8f), 0, 0, dp(8f))
        })
        summary.addView(big)

        // The most common sources. Non-breaking spaces keep a name and its number together, as in "F-Droid 14".
        val bySource = apps.groupingBy { it.source }.eachCount().entries.sortedByDescending { it.value }
        val top = bySource.take(4).joinToString(" · ") { (getString(it.key.title) + " " + it.value).replace(' ', '\u00A0') }
        val rest = if (bySource.size > 4) " · " + getString(R.string.more_sources, bySource.size - 4) else ""
        summary.addView(text(14f, Ui.TEXT2).apply {
            text = top + rest
            setPadding(0, dp(2f), 0, 0)
        })
        /* [ZeroLabs] 2026-12-19 11:22 PM - edited: outlined buttons with icons */
        val links = LinearLayout(this)
        val log = outlineButton(getString(R.string.log_title), R.drawable.ic_event_log) { openLog() }
        val library = outlineButton(getString(R.string.lib_title), R.drawable.ic_play_library) { openLibrary() }
        links.addView(log, LinearLayout.LayoutParams(0, dp(42f), 1f).apply { rightMargin = dp(12f) })
        links.addView(library, LinearLayout.LayoutParams(0, dp(42f), 1f))
        summary.addView(links, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14f) })
    }

    private fun renderChips(apps: List<AppInfo>) {
        chipsBox.removeAllViews()
        if (apps.isEmpty()) return
        val counts = apps.groupingBy { it.source }.eachCount().entries.sortedByDescending { it.value }
        if (filter != null && counts.none { it.key == filter }) filter = null
        // The user signed out of the library. Before the list is read, the library is not known yet.
        if (installed != null && libraryRead && owned.isEmpty()) ownedFilter = null
        /* [ZeroLabs] 2026-12-20 3:15 PM - edited: order of the list, and filters for the state of an app */
        val stateCounts = AppState.entries.associateWith { state -> apps.count { isIn(it, state) } }
        if (libraryRead && stateCounts[stateFilter] == 0) stateFilter = null
        fun chip(label: String, sel: Boolean, dot: Int?, help: Int = if (dot == null) R.string.h_chip_play else R.string.h_chip,
                 onClick: () -> Unit) {
            val option = optionLabel(label, sel, dot, onClick)
            Help.attach(option, label.substringBefore(" · "), getString(help))
            chipsBox.addView(option, optionParams())
        }
        chip(getString(prefs.appOrder.title) + " ▾", false, null, R.string.h_sort) { pickOrder() }
        chip(getString(R.string.all) + " · " + apps.size, filter == null && ownedFilter == null && stateFilter == null, null) {
            filter = null
            ownedFilter = null
            stateFilter = null
            render()
        }
        if (owned.isNotEmpty()) {
            val count = apps.count { it.pkg in owned }
            chip(getString(R.string.owned_chip) + " · " + count, ownedFilter == true, null) {
                ownedFilter = if (ownedFilter == true) null else true
                render()
            }
            chip(getString(R.string.not_owned_chip) + " · " + (apps.size - count), ownedFilter == false, null) {
                ownedFilter = if (ownedFilter == false) null else false
                render()
            }
        }
        for ((state, count) in stateCounts) {
            if (count == 0) continue
            chip(getString(state.title) + " · " + count, stateFilter == state, null, state.help) {
                stateFilter = if (stateFilter == state) null else state
                render()
            }
        }
        for ((src, count) in counts) {
            chip(getString(src.title) + " · " + count, filter == src, src.color) {
                filter = if (filter == src) null else src; render()
            }
        }
    }

    /* [ZeroLabs] 2026-12-20 3:15 PM - added: order of the app list */
    private fun pickOrder() {
        val orders = AppOrder.entries
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.lib_sort)
            .setSingleChoiceItems(orders.map { getString(it.title) }.toTypedArray(), prefs.appOrder.ordinal) { dialog, index ->
                dialog.dismiss()
                prefs.appOrder = orders[index]
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }

    /* [ZeroLabs] 2026-12-20 11:07 PM - edited: dates in the order of the chosen language */
    private val monthFmt by lazy { dateFormat("LLLLyyyy") }

    /** Header above a group of rows. Empty: the order has no groups. */
    private fun sectionOf(app: AppInfo, order: AppOrder): String = when (order) {
        AppOrder.NAME -> AppSort.section(app.label)
        AppOrder.INSTALLED -> monthFmt.format(Date(app.firstInstall))
        AppOrder.UPDATED -> monthFmt.format(Date(app.lastUpdate))
        AppOrder.SIZE -> ""
    }

    /** Text at the top right of a row: the value that the list is sorted by. */
    private fun detailOf(app: AppInfo, order: AppOrder): String = when (order) {
        AppOrder.NAME, AppOrder.INSTALLED -> dateText(app.firstInstall)
        AppOrder.UPDATED -> dateText(app.lastUpdate)
        AppOrder.SIZE -> android.text.format.Formatter.formatShortFileSize(this, app.size)
    }

    // ---------- list ----------

    private inner class Adapter : BaseAdapter() {
        private var items: List<Any> = emptyList()

        fun update(newItems: List<Any>) { items = newItems; notifyDataSetChanged() }

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 3
        override fun getItemViewType(position: Int) = when (items[position]) {
            is Row -> 1
            is AppUpdate -> 2
            else -> 0
        }
        override fun isEnabled(position: Int) = items[position] !is String

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = items[position]
            if (item is Row) {
                val v = convertView as? AppItemView ?: AppItemView(this@MainActivity)
                v.row = item
                return v
            }
            if (item is AppUpdate) {
                val row = convertView as? UpdateRow ?: UpdateRow(this@MainActivity) { UpdateRunService.start(this@MainActivity, listOf(it)) }
                val starred = item.pkg in UpdateStore.lists(this@MainActivity).priority
                val hasNote = NoteStore.get(this@MainActivity, item.pkg).isNotEmpty()
                val chosen = if (selecting) item.pkg in selected else null
                row.show(item, starred, hasNote, chosen, first = position == 0, last = position == items.size - 1)
                return row
            }
            val v = convertView as? TextView ?: TextView(this@MainActivity).apply {
                textSize = if (Ui.EXPRESSIVE) 22f else 15f
                typeface = if (Ui.EXPRESSIVE) Ui.heavy else Ui.bold
                setTextColor(Ui.primary)
                setPadding(dp(28f), dp(if (Ui.EXPRESSIVE) 18f else 14f), dp(28f), dp(6f))
            }
            v.text = item as String
            return v
        }
    }
}
