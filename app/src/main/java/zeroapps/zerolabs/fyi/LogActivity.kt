package zeroapps.zerolabs.fyi

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import zeroapps.zerolabs.fyi.uikit.Haptics

/** The event log: installs, updates and removals by day, with search, type filters and the full scan. */
class LogActivity : Activity() {
    companion object {
        /** Show only the history of this package. */
        const val EXTRA_PACKAGE = "package"
    }

    private val io = Executors.newSingleThreadExecutor()
    private val sources = SourceNames(this)
    private var events: List<LogEvent>? = null
    private var filter: EventType? = null
    private var query = ""

    /** Set while the screen shows the history of one app. A change of the search text ends it. */
    private var historyOf = ""

    private lateinit var chips: LinearLayout
    private lateinit var list: ListView
    private lateinit var scanButton: TextView
    private lateinit var scanBar: ProgressBar
    private lateinit var scanText: TextView
    private val adapter = Adapter()

    private val onLogChanged: () -> Unit = { load() }

    private val dayFormat by lazy {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMMyyyy"), Locale.getDefault())
    }
    private val timeFormat by lazy { DateFormat.getTimeFormat(this) }

    private fun dp(v: Float) = Ui.dp(this, v).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        applyAppTheme()
        super.onCreate(savedInstanceState)
        historyOf = savedInstanceState?.getString("historyOf") ?: intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        query = savedInstanceState?.getString("query") ?: historyOf
        filter = EventType.entries.firstOrNull { it.name == savedInstanceState?.getString("filter") }
        setupEdgeToEdge()
        setContentView(buildScreen())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", query)
        outState.putString("historyOf", historyOf)
        outState.putString("filter", filter?.name)
    }

    override fun onStart() {
        super.onStart()
        EventLog.addListener(onLogChanged)
        ScanState.listener = { showScan() }
        showScan()
        load()
    }

    override fun onStop() {
        EventLog.removeListener(onLogChanged)
        ScanState.listener = null
        super.onStop()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun load() {
        io.execute {
            val loaded = EventLog.all(this, pkg = historyOf)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                events = loaded
                render()
            }
        }
    }

    // ---------- screen ----------

    private fun buildScreen(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(buildBar())
        root.addView(buildSearch(), LinearLayout.LayoutParams(-1, dp(48f)).apply {
            leftMargin = dp(16f); rightMargin = dp(16f); topMargin = dp(6f)
        })
        chips = LinearLayout(this).apply { setPadding(dp(12f), dp(6f), dp(8f), dp(2f)) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })

        scanBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(Ui.primary)
        }
        scanText = TextView(this).apply { textSize = 13f; setTextColor(Ui.TEXT2) }
        val scanParams = LinearLayout.LayoutParams(-1, -2).apply { leftMargin = dp(20f); rightMargin = dp(20f) }
        root.addView(scanBar, scanParams)
        root.addView(scanText, scanParams)

        list = ListView(this).apply {
            divider = null
            clipToPadding = false
            selector = ColorDrawable(0)
            adapter = this@LogActivity.adapter
            setOnItemClickListener { _, _, position, _ ->
                val event = this@LogActivity.adapter.getItem(position) as? LogEvent ?: return@setOnItemClickListener
                Haptics.play(Haptics.Kind.TAP)
                showDetails(event)
            }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))

        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            root.setPadding(bars.left, bars.top, bars.right, 0)
            list.setPadding(0, 0, 0, bars.bottom + dp(16f))
            insets
        }
        return root
    }

    private fun buildBar(): View {
        val bar = titleBar(R.string.log_title)
        scanButton = textButton(getString(R.string.scan_now)) { ScanService.fullScan(this, manual = true) }
        bar.addView(scanButton, LinearLayout.LayoutParams(-2, dp(40f)))
        bar.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_more)
            imageTintList = ColorStateList.valueOf(Ui.TEXT)
            contentDescription = getString(R.string.more)
            background = Ui.ripple(this@LogActivity, 100f)
            setOnClickListener { showMenu() }
            Haptics.onClick(this)
        }, LinearLayout.LayoutParams(dp(48f), dp(48f)))
        return bar
    }

    private fun buildSearch() = EditText(this).apply {
        setText(query)
        setHint(R.string.log_search)
        setHintTextColor(Ui.TEXT3)
        setTextColor(Ui.TEXT)
        textSize = 16f
        maxLines = 1
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        background = GlassDrawable(this@LogActivity, 24f)
        setPadding(dp(18f), 0, dp(18f), 0)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty().trim()
                if (query != historyOf) historyOf = ""
                render()
            }
        })
    }

    private fun showScan() {
        val running = ScanState.running
        scanButton.isEnabled = !running
        scanButton.alpha = if (running) 0.5f else 1f
        val visibility = if (running) View.VISIBLE else View.GONE
        scanBar.visibility = visibility
        scanText.visibility = visibility
        if (running) {
            scanBar.max = ScanState.total.coerceAtLeast(1)
            scanBar.progress = ScanState.done
            scanText.text = getString(R.string.scan_progress, ScanState.done, ScanState.total)
        }
        val result = ScanState.result ?: return
        ScanState.result = null
        val dialog = AlertDialog.Builder(this).setTitle(R.string.scan_finished).setMessage(result)
            .setPositiveButton(android.R.string.ok, null).show()
        Ui.glassDialog(dialog)
    }

    // ---------- list ----------

    private fun render() {
        val all = events
        if (all == null) {
            adapter.show(listOf(getString(R.string.loading)))
            return
        }
        // The history compares the whole package name: "com.app" must not show "com.app.pro".
        val found = if (historyOf.isNotEmpty()) all.filter { it.pkg == historyOf }
        else all.filter { EventRules.matches(it, query) }
        renderChips(found)
        val type = filter
        val shown = if (type == null) found else found.filter { it.type == type }
        val rows = ArrayList<Any>()
        var day = ""
        for (event in shown) {
            val eventDay = dayFormat.format(Date(event.time))
            if (eventDay != day) {
                day = eventDay
                rows += day
            }
            rows += event
        }
        if (rows.isEmpty()) rows += getString(R.string.nothing_found)
        adapter.show(rows)
    }

    private fun renderChips(found: List<LogEvent>) {
        chips.removeAllViews()
        addChip(getString(R.string.all), found.size, null)
        for (type in EventType.entries) addChip(getString(type.title), found.count { it.type == type }, type)
    }

    private fun addChip(title: String, count: Int, type: EventType?) {
        chips.addView(optionLabel("$title · $count", selected = filter == type) {
            filter = type
            render()
        }, optionParams())
    }

    private fun colorOf(type: EventType) = when (type) {
        EventType.INSTALLED -> Ui.OK
        EventType.UPDATED -> Ui.primary
        EventType.REMOVED -> Ui.HOT
    }

    private fun versionText(event: LogEvent): String {
        val changed = event.oldVersion.isNotEmpty() && event.oldVersion != event.versionName
        return if (changed) event.oldVersion + " → " + event.versionName else event.versionName
    }

    private inner class Adapter : BaseAdapter() {
        private var rows: List<Any> = emptyList()

        fun show(newRows: List<Any>) {
            rows = newRows
            notifyDataSetChanged()
        }

        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position] is LogEvent) 1 else 0
        override fun isEnabled(position: Int) = rows[position] is LogEvent

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = rows[position]
            if (row is LogEvent) {
                val view = convertView as? EventView ?: EventView()
                view.show(row)
                return view
            }
            val header = convertView as? TextView ?: FitTextView(this@LogActivity, 15f).apply {
                typeface = Ui.bold
                setTextColor(Ui.primary)
                setPadding(dp(24f), dp(16f), dp(24f), dp(6f))
            }
            header.text = row as String
            return header
        }
    }

    /* [ZeroLabs] 2026-12-19 11:35 PM - edited: event mark on the app icon */
    private fun markOf(type: EventType) = when (type) {
        EventType.INSTALLED -> R.drawable.ic_mark_installed
        EventType.UPDATED -> R.drawable.ic_mark_updated
        EventType.REMOVED -> R.drawable.ic_mark_removed
    }

    private inner class EventView : LinearLayout(this@LogActivity) {
        private val icon = ImageView(context)
        private val markCircle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            // A border in the background color separates the mark from the app icon.
            setStroke(dp(2.5f), Ui.base)
        }
        private val mark = ImageView(context).apply {
            background = markCircle
            setPadding(dp(5.5f), dp(5.5f), dp(5.5f), dp(5.5f))
            imageTintList = ColorStateList.valueOf(Ui.base)
        }
        private val name = FitTextView(context, 16f).apply { typeface = Ui.medium; setTextColor(Ui.TEXT) }
        private val time = TextView(context).apply { textSize = 12.5f; maxLines = 1; setTextColor(Ui.TEXT3) }
        private val type = TextView(context).apply { textSize = 13f; maxLines = 1; typeface = Ui.medium }
        /* [ZeroLabs] 2026-12-21 12:35 PM - edited: long versions keep their size and scroll */
        private val details = ScrollText(context, 13f).apply { setTextColor(Ui.TEXT2) }

        init {
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.ripple(context, 18f)
            setPadding(dp(20f), dp(8f), dp(20f), dp(8f))
            val picture = FrameLayout(context).apply {
                addView(icon, FrameLayout.LayoutParams(dp(42f), dp(42f), Gravity.TOP or Gravity.START))
                addView(mark, FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.BOTTOM or Gravity.END))
            }
            addView(picture, LayoutParams(dp(48f), dp(48f)))
            val firstLine = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(name, LayoutParams(0, -2, 1f))
                addView(time, LayoutParams(-2, -2).apply { leftMargin = dp(10f) })
            }
            /* [ZeroLabs] 2026-12-19 11:37 PM - edited: version and source under the time */
            val rightSide = FrameLayout(context).apply {
                addView(details, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
            }
            val secondLine = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(type)
                addView(rightSide, LayoutParams(0, -2, 1f).apply { leftMargin = dp(10f) })
            }
            val texts = LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(dp(12f), 0, 0, 0)
                addView(firstLine)
                addView(secondLine)
            }
            addView(texts, LayoutParams(0, -2, 1f))
        }

        fun show(event: LogEvent) {
            val color = colorOf(event.type)
            val installed = event.type != EventType.REMOVED || Apps.isInstalled(context, event.pkg)
            val bitmap = if (installed) Icons.get(context, event.pkg, dp(42f)) { adapter.notifyDataSetChanged() } else null
            icon.setImageBitmap(bitmap)
            icon.background = if (bitmap == null) Ui.pill(context, Ui.withAlpha(color, 0.25f), radiusDp = 12f) else null
            markCircle.setColor(color)
            mark.setImageResource(markOf(event.type))

            name.text = event.label
            time.text = timeFormat.format(Date(event.time))
            type.setText(event.type.title)
            type.setTextColor(color)
            details.text = listOf(versionText(event), sources.of(event)).filter { it.isNotEmpty() }.joinToString(" · ")
        }
    }

    // ---------- dialogs ----------

    private fun showDetails(event: LogEvent) {
        val date = Date(event.time)
        val version = versionText(event) + if (event.versionCode > 0) " (${event.versionCode})" else ""
        val app = AppInfo(event.label, event.pkg, installer = event.installer, initiator = event.initiator, system = event.system)
        AppCard.show(this, CardSubject(
            id = event.pkg,
            title = event.label,
            subtitle = event.pkg,
            info = listOf(
                R.string.log_event to getString(event.type.title),
                R.string.log_time to dayFormat.format(date) + ", " + timeFormat.format(date),
                R.string.d_version to version.trim(),
                R.string.d_source to sources.of(event),
            ),
            openStore = { Store.open(this, app) },
            extra = if (event.hashes.known) (R.string.log_copy_hash to { pickHash(event) }) else null,
            offerHistory = historyOf != event.pkg,
        ))
    }

    private fun pickHash(event: LogEvent) {
        val hashes = event.hashes.named()
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.log_copy_hash)
            .setItems(hashes.map { it.first }.toTypedArray()) { _, index ->
                val (name, value) = hashes[index]
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(name, value))
                Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }

    private fun showMenu() {
        val titles = arrayOf(getString(R.string.rs_title), getString(R.string.log_delete))
        val dialog = AlertDialog.Builder(this)
            .setItems(titles) { _, index -> if (index == 0) Rescan.showDialog(this) else confirmDelete() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }

    private fun confirmDelete() {
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.log_delete)
            .setMessage(R.string.log_delete_text)
            .setPositiveButton(R.string.delete) { _, _ -> io.execute { EventLog.clear(this) } }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }
}
