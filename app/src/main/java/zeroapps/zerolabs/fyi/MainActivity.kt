package zeroapps.zerolabs.fyi

import zeroapps.zerolabs.fyi.uikit.Expressive
import zeroapps.zerolabs.fyi.uikit.EdgeBlur
import zeroapps.zerolabs.fyi.uikit.Haptics
import zeroapps.zerolabs.fyi.uikit.Help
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

class MainActivity : Activity() {
    internal lateinit var prefs: Prefs
    private lateinit var list: ListView
    private lateinit var topBar: View
    private lateinit var topScrim: View
    /** Мягкий край списка сверху (под панелью) — плавное размытие. */
    private lateinit var edges: EdgeBlur
    private lateinit var searchBox: View
    private lateinit var searchField: EditText
    private lateinit var summary: LinearLayout
    private lateinit var chipsBox: LinearLayout
    private lateinit var chipsScroll: View

    /** Открыт поиск: сводка и фильтры скрыты, найденное — сразу под строкой поиска. */
    private val searching get() = searchBox.visibility == View.VISIBLE
    private val adapter = Adapter()
    internal val io = Executors.newSingleThreadExecutor()
    internal val main = Handler(Looper.getMainLooper())

    /** Все установленные приложения (null — ещё загружаются). */
    internal var installed: List<AppInfo>? = null
        private set
    private var filter: Source? = null
    /* [ZeroLabs] 2026-12-19 11:29 PM - added: filter by the Play library */
    /** Apps that the Google account owns on Play; empty when the library was never synced. */
    private var owned: Set<String> = emptySet()
    /** true: only apps that are owned on Play, false: only the others, null: all. */
    private var ownedFilter: Boolean? = null
    private var libraryRead = false
    /** Выбор нескольких приложений (долгое нажатие на строку): отмеченные пакеты. */
    private val selected = LinkedHashSet<String>()
    private val selecting get() = selected.isNotEmpty()
    private lateinit var selBar: LinearLayout
    private lateinit var selTitle: TextView
    /** Строки, видимые сейчас (для «Все»). */
    private var shownApps: List<AppInfo> = emptyList()

    private var query = ""
    private val sources = SourceNames(this)
    private var insetBottom = 0

    internal fun dp(v: Float) = Ui.dp(this, v).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        Kit.init(this)
        // тема может смениться и без нас: «как в системе» при переключении тёмного режима
        if (!Ui.isCurrent(this, prefs.theme())) Ui.apply(this, prefs.theme())
        setTheme(if (Ui.light) R.style.AppTheme_Light else R.style.AppTheme)
        super.onCreate(savedInstanceState)
        Ui.forgetDialogs()
        restoreState(savedInstanceState)
        buildUi()
        Notifier.createChannels(this)
        Rescan.ensure(this)
    }

    /* [ZeroLabs] 2026-12-19 11:03 PM - added: shared card for one app */
    private fun showCard(app: AppInfo) {
        val code = if (app.versionCode > 0) " (${app.versionCode})" else ""
        val showInstaller = app.installer.isNotEmpty() && app.source != Source.OTHER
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

    // ---------- состояние при пересоздании экрана (поворот, язык, системная тема, нехватка памяти) ----------

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", query)
        outState.putBoolean("searchOpen", searchOpen)
        outState.putString("filter", filter?.name)
        outState.putString("ownedFilter", ownedFilter?.toString())
        outState.putStringArrayList("selected", ArrayList(selected))
    }

    private fun restoreState(b: Bundle?) {
        if (b == null) return
        query = b.getString("query").orEmpty()
        searchOpen = b.getBoolean("searchOpen")
        filter = b.getString("filter")?.let { n -> Source.entries.firstOrNull { it.name == n } }
        ownedFilter = b.getString("ownedFilter")?.toBooleanStrictOrNull()
        selected.addAll(b.getStringArrayList("selected").orEmpty())
    }

    /** Весь экран заново в текущих цветах: при запуске и при смене темы (без пересоздания экрана — без вспышки). */
    internal fun buildUi() {
        setupWindow()
        setContentView(R.layout.activity_main)

        list = findViewById(R.id.list)
        topBar = findViewById(R.id.topBar)
        topScrim = findViewById(R.id.topScrim)
        // вместо простого затемнения — мягкий край: список сам размывается у верхнего края
        edges = EdgeBlur.wrap(list, 0f, Ui.withAlpha(Ui.base, 0.55f), Ui.withAlpha(Ui.base, 0.35f))!!
        /* [ZeroLabs] 2026-12-19 9:55 PM - removed: blur at the bottom edge */
        edges.alwaysTop = true   // размытие под шапкой — всегда, и до прокрутки
        topScrim.visibility = View.GONE
        searchBox = findViewById(R.id.searchBox)
        searchField = findViewById(R.id.searchField)
        val barFill = Ui.withAlpha(Ui.mix(Ui.base, Ui.surface, 0.6f), 0.9f)
        findViewById<View>(R.id.bar).background = GlassDrawable(this, 24f, barFill)
        searchBox.background = GlassDrawable(this, 23f, barFill)
        topScrim.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Ui.withAlpha(Ui.base, 0.94f), Ui.withAlpha(Ui.base, 0.7f), Ui.withAlpha(Ui.base, 0f)))

        applyThemeToViews()
        setupTopBar()
        buildHeader()
        setupInsets()
        list.adapter = adapter
        list.setOnItemClickListener { parent, view, pos, _ ->
            val r = parent.getItemAtPosition(pos) as? Row ?: return@setOnItemClickListener
            if (selecting) { toggleSelected(r.app.pkg); return@setOnItemClickListener }
            Haptics.play(Haptics.Kind.TAP)
            showCard(r.app)
        }
        // долгое нажатие — выбор нескольких приложений
        list.setOnItemLongClickListener { parent, _, pos, _ ->
            val r = parent.getItemAtPosition(pos) as? Row ?: return@setOnItemLongClickListener false
            toggleSelected(r.app.pkg)
            true
        }
        buildSelectionBar()
        // при смене темы и пересоздании: поиск собираем заново из сохранённого состояния
        if (searchOpen) {
            searchBox.visibility = View.VISIBLE
            summary.visibility = View.GONE
            chipsScroll.visibility = View.GONE
            searchField.setText(query)
        }
        render()
    }

    override fun onDestroy() {
        io.shutdown()   // фоновый поток этого экрана не должен жить после него
        super.onDestroy()
    }

    /* [ZeroLabs] 2026-12-19 9:55 PM - added: live list while the screen is open */
    private val onLogChanged: () -> Unit = { reload() }

    override fun onStart() {
        super.onStart()
        EventLog.addListener(onLogChanged)
        reload()
    }

    override fun onStop() {
        EventLog.removeListener(onLogChanged)
        super.onStop()
    }

    // ---------- окно и панель ----------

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

    /** Цвета из разметки — под текущую тему; в светлой теме значки строки состояния тёмные. */
    private fun applyThemeToViews() {
        if (Build.VERSION.SDK_INT >= 30) {
            val light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (Ui.light) light else 0, light)
        }
        val tint = android.content.res.ColorStateList.valueOf(Ui.TEXT)
        for (id in intArrayOf(R.id.btnSearch, R.id.btnMore, R.id.btnSearchClose))
            findViewById<ImageButton>(id).imageTintList = tint
        findViewById<android.widget.ImageView>(R.id.searchIcon).imageTintList = tint
        findViewById<TextView>(R.id.title).setTextColor(Ui.TEXT3)   // подсказка в строке поиска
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
        // список начинается под плавающей панелью и прокручивается под неё
        topBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateListPadding() }
    }

    /** Шапка списка (сводка и чипы); отступ под панель — у неё, а не у самого списка. */
    private lateinit var headerBox: LinearLayout

    private fun updateListPadding() {
        // сверху: под панелью — полное размытие, плавный переход — сразу под ней
        edges.topBand = topBar.height + dp(48f)
        edges.topRamp = dp(64f)
        val top = topBar.height + dp(10f)
        val bottom = insetBottom + dp(16f) + (if (::selBar.isInitialized && selBar.visibility == View.VISIBLE) selBar.height + dp(12f) else 0)
        // отступ под панель — внутри шапки: ListView при смене своего paddingTop держит первую строку на старом
        // месте, и сводка уезжала под панель при запуске (список с прошлого запуска показывается раньше раскладки)
        if (headerBox.paddingTop != top || list.paddingTop != 0 || list.paddingBottom != bottom) list.post {
            headerBox.setPadding(headerBox.paddingLeft, top, headerBox.paddingRight, headerBox.paddingBottom)
            list.setPadding(list.paddingLeft, 0, list.paddingRight, bottom)
        }
    }

    private fun setupTopBar() {
        // вся панель, кроме кнопки ⋮, — поиск приложений: название, пустое место и лупа (тема — в меню ⋮)
        val toggleSearch = View.OnClickListener { showSearch(searchBox.visibility != View.VISIBLE) }
        findViewById<View>(R.id.bar).apply {
            setOnClickListener(toggleSearch)
            foreground = Ui.ripple(this@MainActivity, 24f)
        }
        findViewById<TextView>(R.id.title).setOnClickListener(toggleSearch)
        findViewById<View>(R.id.btnSearch).setOnClickListener { showSearch(searchBox.visibility != View.VISIBLE) }
        findViewById<View>(R.id.btnSearchClose).setOnClickListener { showSearch(false) }
        findViewById<View>(R.id.btnMore).setOnClickListener { showMenu(it) }
        // справка по удержанию
        Help.attach(findViewById(R.id.bar), R.string.search_apps, R.string.h_search)
        Help.attach(findViewById(R.id.title), R.string.search_apps, R.string.h_search)
        Help.attach(findViewById(R.id.btnSearch), R.string.search_apps, R.string.h_search)
        Help.attach(findViewById(R.id.btnMore), R.string.more, R.string.h_more)
        // щелчок вибрацией на кнопках панели
        for (id in intArrayOf(R.id.bar, R.id.title, R.id.btnSearch, R.id.btnSearchClose, R.id.btnMore))
            Haptics.onClick(findViewById(id))
        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty().trim(); render() }
        })
    }

    private var searchOpen = false

    private fun showSearch(show: Boolean) {
        searchOpen = show
        val imm = getSystemService(InputMethodManager::class.java)
        /** Сводка и фильтры на время поиска прячутся (сам заголовок списка при этом сжимается до нуля). */
        fun layoutFor(searchOn: Boolean) {
            summary.visibility = if (searchOn) View.GONE else View.VISIBLE
            chipsScroll.visibility = summary.visibility
            render()
            list.setSelection(0)
        }
        if (show) {
            searchBox.visibility = View.VISIBLE
            layoutFor(true)
            searchField.requestFocus()
            imm.showSoftInput(searchField, 0)
        } else {
            imm.hideSoftInputFromWindow(searchField.windowToken, 0)
            searchBox.visibility = View.GONE
            searchField.setText("")
            layoutFor(false)
        }
    }

    private fun buildHeader() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headerBox = box
        summary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Expressive: сводка — «герой» в тональном контейнере акцента, с крупными скруглениями
            background = if (Ui.EXPRESSIVE) Expressive.pill(this@MainActivity, Ui.primaryContainer, 32f) else GlassDrawable(this@MainActivity, 28f)
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
        }
        box.addView(summary, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(12f); rightMargin = dp(12f); bottomMargin = dp(12f)
        })
        chipsBox = LinearLayout(this).apply { setPadding(dp(12f), 0, dp(12f), 0) }
        chipsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipsBox)
        }
        box.addView(chipsScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6f) })
        Help.attach(summary, R.string.h_summary_t, R.string.h_summary)
        list.addHeaderView(box, null, false)
    }

    // ---------- данные ----------

    private fun reload() {
        // первый показ — сразу список с прошлого запуска (сохранять и записывать журнал будем только по свежему)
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
            // у неизменившихся приложений название и источник берём из прошлого списка (в памяти или из кэша на диске)
            val apps = Apps.load(this, before ?: Apps.cached(this))
            Apps.saveCache(this, apps)
            /* [ZeroLabs] 2026-12-19 9:55 PM - edited: the event log replaces History */
            // Finds changes that no broadcast reported, for example while Android had stopped the app.
            Notifier.show(this, EventLog.sync(this))
            val library = LibraryStore.ownedApps(this)
            main.post {
                if (isDestroyed) return@post
                installed = apps
                owned = library
                libraryRead = true
                sources.clear()
                Icons.forgetMissing()
                render()
            }
        }
    }

    // ---------- выбор нескольких приложений ----------

    private fun toggleSelected(pkg: String) {
        if (!selected.remove(pkg)) selected += pkg
        Haptics.play(Haptics.Kind.TICK)
        render()
    }

    private fun clearSelection() {
        selected.clear()
        render()
    }

    /** Стеклянная панель снизу: «Выбрано: N» и действия с отмеченными приложениями. */
    private fun buildSelectionBar() {
        val root = findViewById<android.widget.FrameLayout>(R.id.root)
        selBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(14f))
            background = GlassDrawable(this@MainActivity, 28f, Ui.withAlpha(Ui.mix(Ui.base, Ui.surface, 0.6f), 0.92f))
            elevation = Ui.dp(this@MainActivity, 8f)
            visibility = View.GONE
            isClickable = true   // касания не проходят к списку под панелью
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
        selBar.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f) })
        root.addView(selBar, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            leftMargin = dp(12f); rightMargin = dp(12f); bottomMargin = insetBottom + dp(12f)
        })
        selBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateListPadding() }
    }

    /** Показать или спрятать панель выбора и обновить её надписи. */
    private fun updateSelectionBar() {
        if (!::selBar.isInitialized) return
        val show = selecting
        if (show) {
            selTitle.text = getString(R.string.sel_count, selected.size)
            val lp = selBar.layoutParams as android.widget.FrameLayout.LayoutParams
            if (lp.bottomMargin != insetBottom + dp(12f)) { lp.bottomMargin = insetBottom + dp(12f); selBar.layoutParams = lp }
        }
        if ((selBar.visibility == View.VISIBLE) != show) {
            selBar.visibility = if (show) View.VISIBLE else View.GONE
            updateListPadding()
        }
    }

    private fun selectedApps() = installed.orEmpty().filter { it.pkg in selected }

    /** Поделиться отмеченными: текстом, с заметками. */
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

    /** Удалить отмеченные: одно подтверждение здесь, дальше Android спрашивает про каждое по очереди. */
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

    /** Обновить список и сводку (например, после изменения заметки). */
    fun refresh() { if (!isDestroyed) render() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // «назад»: сначала снять выбор, потом закрыть поиск, потом — из приложения
        when {
            selecting -> clearSelection()
            searchBox.visibility == View.VISIBLE -> showSearch(false)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    /** Приложения, которые мы показываем: без системных, если они скрыты. */
    private fun visible(apps: List<AppInfo>) = if (prefs.showSystem) apps else apps.filter { !it.system }

    private fun current(): List<AppInfo>? = installed?.let { visible(it) }

    /** То же, что [current], но по алфавиту: сортировка запоминается, фильтры порядок не меняют. */
    private fun currentSorted(): List<AppInfo>? =
        installed?.let { visible(model.sorted(it)) }

    private val model = ListModel()

    internal fun render() {
        renderSummary()
        val apps = currentSorted() ?: run { adapter.update(emptyList()); renderChips(emptyList()); return }
        renderChips(apps)
        var shown = apps
        // при поиске фильтры не видны — ищем среди всех
        if (!searching) {
            filter?.let { f -> shown = shown.filter { it.source == f } }
            ownedFilter?.let { wanted -> shown = shown.filter { (it.pkg in owned) == wanted } }
        }
        if (query.isNotEmpty()) {
            val q = query.lowercase()
            // ищем и по названию, и по пакету, и по своим заметкам
            shown = shown.filter { model.matches(it, q) { NoteStore.searchText(this, it.pkg) } }
        }
        shownApps = shown
        // отмеченные, которых больше нет, из выбора убираем
        val have = installed?.mapTo(HashSet()) { it.pkg }
        if (have != null) selected.retainAll(have)
        updateSelectionBar()
        updateListPadding()
        val items = ArrayList<Any>()
        var section = ""
        for (a in shown) {
            val s = AppSort.section(a.label)
            if (s != section) { section = s; items += s }
            items += Row(a, sources.of(a), dateText(a.firstInstall), selected = a.pkg in selected,
                note = NoteStore.newest(this, a.pkg))
        }
        // Expressive: строки одной буквы — общая группа (первая и последняя — с крупными углами)
        for (i in items.indices) {
            val r = items[i] as? Row ?: continue
            r.groupTop = items.getOrNull(i - 1) !is Row
            r.groupBottom = items.getOrNull(i + 1) !is Row
        }
        if (items.isEmpty()) items += getString(R.string.nothing_found)
        adapter.update(items)
    }

    private val dayFmt by lazy { SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }
    fun dateText(ms: Long) = if (ms <= 0) "" else dayFmt.format(Date(ms))

    // ---------- шапка: сводка и фильтры ----------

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
        fun chip(label: String, sel: Boolean, dot: Int?, onClick: () -> Unit) {
            val option = optionLabel(label, sel, dot, onClick)
            Help.attach(option, label.substringBefore(" · "), getString(if (dot == null) R.string.h_chip_play else R.string.h_chip))
            chipsBox.addView(option, optionParams())
        }
        chip(getString(R.string.all) + " · " + apps.size, filter == null && ownedFilter == null, null) {
            filter = null
            ownedFilter = null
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
        for ((src, count) in counts) {
            chip(getString(src.title) + " · " + count, filter == src, src.color) {
                filter = if (filter == src) null else src; render()
            }
        }
    }

    // ---------- список ----------

    private inner class Adapter : BaseAdapter() {
        private var items: List<Any> = emptyList()

        fun update(newItems: List<Any>) { items = newItems; notifyDataSetChanged() }

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (items[position] is Row) 1 else 0
        override fun isEnabled(position: Int) = items[position] is Row

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = items[position]
            if (item is Row) {
                val v = convertView as? AppItemView ?: AppItemView(this@MainActivity)
                v.row = item
                return v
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
