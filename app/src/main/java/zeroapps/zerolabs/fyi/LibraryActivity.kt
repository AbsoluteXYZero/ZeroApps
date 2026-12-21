package zeroapps.zerolabs.fyi

import android.accounts.AccountManager
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.concurrent.Executors
import zeroapps.zerolabs.fyi.play.LibraryItem
import zeroapps.zerolabs.fyi.play.LibrarySort
import zeroapps.zerolabs.fyi.play.LibraryStore
import zeroapps.zerolabs.fyi.play.LibrarySyncService
import zeroapps.zerolabs.fyi.play.LibrarySyncState
import zeroapps.zerolabs.fyi.play.LibraryType
import zeroapps.zerolabs.fyi.play.LibraryView
import zeroapps.zerolabs.fyi.play.PlayAccount
import zeroapps.zerolabs.fyi.uikit.Haptics

/** The Play library: everything that the Google account owns, with search, filters and sorting. */
class LibraryActivity : Activity() {
    private companion object {
        const val REQUEST_ACCOUNT = 1
        const val REQUEST_APPROVAL = 2
        const val SYNC_EVERY = 24 * 60 * 60 * 1000L
    }

    private val io = Executors.newSingleThreadExecutor()
    private val account by lazy { PlayAccount(this) }
    private val prefs by lazy { Prefs(this) }
    private val dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)
    private val adapter = Adapter()

    private var items: List<LibraryItem> = emptyList()
    private var installed: Set<String> = emptySet()
    private var view = LibraryView()
    private var autoSyncDone = false
    private var shownStep = ""

    private lateinit var list: ListView
    private lateinit var welcome: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var chips: LinearLayout
    private lateinit var totals: TextView
    private lateinit var status: TextView
    private lateinit var sync: TextView
    private lateinit var more: View

    private fun dp(v: Float) = Ui.dp(this, v).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        applyAppTheme()
        super.onCreate(savedInstanceState)
        view = prefs.libraryView.copy(query = savedInstanceState?.getString("query").orEmpty())
        autoSyncDone = savedInstanceState?.getBoolean("autoSyncDone") ?: false
        setupEdgeToEdge()
        setContentView(buildScreen())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", view.query)
        outState.putBoolean("autoSyncDone", autoSyncDone)
    }

    /** An app was installed or removed: the rows show which apps are on the phone. */
    private val onAppsChanged: () -> Unit = { load() }
    private val onSyncState: () -> Unit = { showState() }

    override fun onStart() {
        super.onStart()
        EventLog.addListener(onAppsChanged)
        LibrarySyncState.listener = onSyncState
        showState()
        load()
        syncWhenOld()
    }

    override fun onStop() {
        EventLog.removeListener(onAppsChanged)
        // The main screen can already have its own listener: it starts before this screen stops.
        if (LibrarySyncState.listener === onSyncState) LibrarySyncState.listener = null
        super.onStop()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    /** One automatic sync for each time the screen opens, when the last one is more than a day old. */
    private fun syncWhenOld() {
        val old = System.currentTimeMillis() - account.lastSync > SYNC_EVERY
        if (account.name.isEmpty() || autoSyncDone || !old || LibrarySyncState.running) return
        autoSyncDone = true
        LibrarySyncService.start(this)
    }

    // ---------- screen ----------

    private fun buildScreen(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = titleBar(R.string.lib_title)
        sync = textButton(getString(R.string.lib_sync)) { LibrarySyncService.start(this) }
        bar.addView(sync, LinearLayout.LayoutParams(-2, dp(40f)))
        more = ImageButton(this).apply {
            setImageResource(R.drawable.ic_more)
            imageTintList = ColorStateList.valueOf(Ui.TEXT)
            contentDescription = getString(R.string.more)
            background = Ui.ripple(context, 100f)
            setOnClickListener { showMenu() }
            Haptics.onClick(this)
        }
        bar.addView(more, LinearLayout.LayoutParams(dp(48f), dp(48f)))
        root.addView(bar)

        status = TextView(this).apply {
            textSize = 14f
            setPadding(dp(20f), dp(6f), dp(20f), dp(2f))
        }
        root.addView(status)
        welcome = buildWelcome()
        root.addView(welcome)
        content = buildContent()
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            root.setPadding(bars.left, bars.top, bars.right, 0)
            list.setPadding(0, 0, 0, bars.bottom + dp(16f))
            insets
        }
        return root
    }

    private fun buildWelcome() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20f), dp(12f), dp(20f), 0)
        addView(TextView(context).apply {
            setText(R.string.lib_intro)
            textSize = 15f
            setTextColor(Ui.TEXT2)
        })
        val button = textButton(getString(R.string.lib_sign_in)) { pickAccount() }
        addView(button, LinearLayout.LayoutParams(-2, dp(44f)).apply { topMargin = dp(8f); leftMargin = -dp(10f) })
    }

    private fun buildContent() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(buildSearch(), LinearLayout.LayoutParams(-1, dp(48f)).apply {
            leftMargin = dp(16f); rightMargin = dp(16f); topMargin = dp(6f)
        })
        chips = LinearLayout(context).apply { setPadding(dp(12f), dp(6f), dp(8f), 0) }
        addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        totals = FitTextView(context, 13f).apply {
            setTextColor(Ui.TEXT2)
            setPadding(dp(20f), dp(4f), dp(20f), dp(4f))
        }
        addView(totals)
        /* [ZeroLabs] 2026-12-20 3:02 PM - edited: narrower fast scroll area */
        list = AppListView(context).apply {
            divider = null
            clipToPadding = false
            selector = ColorDrawable(0)
            isFastScrollEnabled = true
            adapter = this@LibraryActivity.adapter
            setOnItemClickListener { _, _, position, _ ->
                val item = this@LibraryActivity.adapter.getItem(position) as? LibraryItem ?: return@setOnItemClickListener
                Haptics.play(Haptics.Kind.TAP)
                AppCard.show(this@LibraryActivity, LibraryCard.subject(this@LibraryActivity, item))
            }
        }
        addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun buildSearch() = EditText(this).apply {
        setText(view.query)
        setHint(R.string.lib_search)
        setHintTextColor(Ui.TEXT3)
        setTextColor(Ui.TEXT)
        textSize = 16f
        maxLines = 1
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        background = GlassDrawable(context, 24f)
        setPadding(dp(18f), 0, dp(18f), 0)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                view = view.copy(query = s?.toString().orEmpty().trim())
                render()
            }
        })
    }

    // ---------- account and menu ----------

    private fun pickAccount() = startActivityForResult(PlayAccount.pickerIntent(), REQUEST_ACCOUNT)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == REQUEST_ACCOUNT) {
            val name = data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME) ?: return
            if (name != account.name) {
                forgetLibrary()
                account.choose(name)
            }
        }
        autoSyncDone = true
        showState()
        LibrarySyncService.start(this)
    }

    private fun forgetLibrary() {
        account.signOut()
        io.execute {
            LibraryStore.clear(this)
            UpdateStore.clear(this)
        }
        load()
    }

    private fun showMenu() {
        val lastSync = account.lastSync
        val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastSync))
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24f), dp(20f), dp(24f), dp(4f))
            addView(FitTextView(context, 17f).apply { text = account.name; typeface = Ui.medium; setTextColor(Ui.TEXT) })
            if (lastSync > 0) addView(FitTextView(context, 13f).apply {
                text = getString(R.string.lib_last_sync, time)
                setTextColor(Ui.TEXT2)
            })
        }
        val titles = arrayOf(getString(R.string.lib_switch), getString(R.string.lib_sign_out))
        val dialog = AlertDialog.Builder(this)
            .setCustomTitle(head)
            .setItems(titles) { _, index -> if (index == 0) pickAccount() else confirmSignOut() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }

    private fun confirmSignOut() {
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.lib_sign_out)
            .setMessage(R.string.lib_sign_out_text)
            .setPositiveButton(R.string.lib_sign_out) { _, _ ->
                forgetLibrary()
                showState()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }

    // ---------- state ----------

    private fun showState() {
        val signedIn = account.name.isNotEmpty()
        val running = LibrarySyncState.running
        welcome.setVisible(!signedIn)
        content.setVisible(signedIn)
        sync.setVisible(signedIn)
        // A sync of the old account must not mix with a new one.
        more.setVisible(signedIn && !running)
        sync.isEnabled = !running
        sync.alpha = if (running) 0.5f else 1f

        status.text = if (running) LibrarySyncState.step else LibrarySyncState.error
        status.setTextColor(if (running) Ui.primary else Ui.HOT)
        status.setTextIsSelectable(!running)
        status.setVisible(status.text.isNotEmpty())

        // Each step of the sync adds names, so show them as they arrive.
        if (LibrarySyncState.step != shownStep) load()
        shownStep = LibrarySyncState.step

        val approval = LibrarySyncState.approval ?: return
        LibrarySyncState.approval = null
        startActivityForResult(approval, REQUEST_APPROVAL)
    }

    private fun load() {
        io.execute {
            val loaded = LibraryStore.all(this)
            val packages = packageManager.getInstalledPackages(0).mapTo(HashSet()) { it.packageName }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                items = loaded
                installed = packages
                render()
            }
        }
    }

    private fun change(newView: LibraryView) {
        view = newView
        prefs.libraryView = newView
        render()
        list.setSelection(0)
    }

    private fun render() {
        val shown = view.apply(items, installed)
        totals.text = totalsText(shown)
        renderChips()
        adapter.show(shown)
    }

    private fun totalsText(shown: List<LibraryItem>): String {
        if (items.isEmpty()) return getString(if (LibrarySyncState.running) R.string.lib_loading else R.string.lib_empty)
        val paid = shown.filter { it.paid }
        val counts = getString(R.string.lib_totals, shown.size, paid.size, shown.size - paid.size)
        if (paid.isEmpty()) return counts
        val spent = paid.groupBy { it.currency }.map { (currency, group) -> money(currency, group.sumOf { it.priceMicros }) }
        return counts + " · " + getString(R.string.lib_spent, spent.joinToString(" + "))
    }

    private fun money(currency: String, micros: Long): String {
        val format = NumberFormat.getCurrencyInstance()
        runCatching { format.currency = Currency.getInstance(currency) }
        return format.format(micros / 1_000_000.0)
    }

    // ---------- filters ----------

    private fun renderChips() {
        chips.removeAllViews()
        chip(getString(view.sort.title) + " ▾", selected = false) { pickSort() }
        val types = if (view.types.isEmpty()) getString(R.string.lib_types) else getString(R.string.lib_types_some, view.types.size)
        chip("$types ▾", selected = view.types.isNotEmpty()) { pickTypes() }
        chip(getString(R.string.all), selected = !view.filtered) {
            change(view.copy(types = emptySet(), paid = null, installed = null))
        }
        chip(getString(R.string.lib_paid), selected = view.paid == true) {
            change(view.copy(paid = if (view.paid == true) null else true))
        }
        chip(getString(R.string.lib_free), selected = view.paid == false) {
            change(view.copy(paid = if (view.paid == false) null else false))
        }
        chip(getString(R.string.lib_installed), selected = view.installed == true) {
            change(view.copy(installed = if (view.installed == true) null else true))
        }
        chip(getString(R.string.lib_not_installed), selected = view.installed == false) {
            change(view.copy(installed = if (view.installed == false) null else false))
        }
    }

    private fun chip(title: String, selected: Boolean, onClick: () -> Unit) {
        chips.addView(optionLabel(title, selected, onClick = onClick), optionParams())
    }

    private fun pickSort() {
        val sorts = LibrarySort.entries
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.lib_sort)
            .setSingleChoiceItems(sorts.map { getString(it.title) }.toTypedArray(), view.sort.ordinal) { dialog, index ->
                dialog.dismiss()
                change(view.copy(sort = sorts[index]))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }

    /** Only the types that the library has, with their numbers. */
    private fun pickTypes() {
        val types = LibraryType.entries.filter { type -> type in view.types || items.any { type.matches(it) } }
        val titles = types.map { type -> getString(type.title) + " · " + items.count { type.matches(it) } }
        val chosen = view.types.toMutableSet()
        val checked = types.map { it in chosen }.toBooleanArray()
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.lib_types)
            .setMultiChoiceItems(titles.toTypedArray(), checked) { _, index, on ->
                if (on) chosen += types[index] else chosen -= types[index]
            }
            .setPositiveButton(android.R.string.ok) { _, _ -> change(view.copy(types = chosen)) }
            .setNeutralButton(R.string.all) { _, _ -> change(view.copy(types = emptySet())) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }

    // ---------- list ----------

    private inner class Adapter : BaseAdapter() {
        private var shown: List<LibraryItem> = emptyList()

        fun show(newItems: List<LibraryItem>) {
            shown = newItems
            notifyDataSetChanged()
        }

        override fun getCount() = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as? ItemRow ?: ItemRow()
            row.show(shown[position])
            return row
        }
    }

    private inner class ItemRow : LinearLayout(this@LibraryActivity) {
        private val picture = PictureView(context, 11f)
        /* [ZeroLabs] 2026-12-21 12:37 PM - edited: long titles keep their size and scroll */
        private val name = ScrollText(context, 16f).apply { typeface = Ui.medium; setTextColor(Ui.TEXT) }
        private val details = FitTextView(context, 13f).apply { setTextColor(Ui.TEXT2) }
        private val creator = FitTextView(context, 13f).apply { setTextColor(Ui.TEXT3) }
        private val price = TextView(context).apply {
            textSize = 13f
            typeface = Ui.medium
            maxLines = 1
            setTextColor(Ui.primary)
        }

        init {
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.ripple(context, 18f)
            setPadding(dp(20f), dp(8f), dp(20f), dp(8f))
            addView(picture, LayoutParams(dp(48f), dp(48f)))
            val texts = LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(dp(14f), 0, dp(10f), 0)
                addView(name)
                addView(creator)
                addView(details)
            }
            addView(texts, LayoutParams(0, -2, 1f))
            addView(price)
        }

        fun show(item: LibraryItem) {
            val title = item.title.ifEmpty { item.id }
            picture.show(item.iconUrl, title)
            name.text = title
            creator.text = item.creator
            creator.setVisible(item.creator.isNotEmpty())
            val parts = ArrayList<String>()
            parts += getString(LibraryType.of(item).title)
            if (item.acquired > 0) parts += dateFormat.format(Date(item.acquired))
            if (item.id in installed) parts += getString(R.string.lib_installed)
            details.text = parts.joinToString(" · ")
            price.text = if (item.paid) item.priceText else ""
        }
    }
}
