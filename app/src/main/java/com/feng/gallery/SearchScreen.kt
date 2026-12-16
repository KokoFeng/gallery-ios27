package com.feng.gallery

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

class SearchScreen(val a: MainActivity) : FrameLayout(a) {
    private val stage = FrameLayout(a)
    private val homeSv = ScrollView(a)
    private val home = LinearLayout(a)
    private val grid = GridView(a)
    private val collSv = ScrollView(a)
    private val colls = LinearLayout(a)
    private val title = a.tv("Search", 34f, a.cFg, true)
    private val head = a.tv("", 16f, a.cFg, true)
    private val et = EditText(a)
    private val clear = IconView(a, "xmark.circle.fill")
    private val barFrame = FrameLayout(a)
    private val closeBtn = GlassBtn(a, stage, 56, 56, listOf("xmark"))
    private val moreBtn = GlassBtn(a, stage, 46, 46, listOf("ellipsis"))
    private val selBtn = GlassBtn(a, stage, 84, 46, emptyList(), "Select")
    private val sugg = FrameLayout(a)
    private val suggCol = LinearLayout(a)
    private val tabs: LiquidTabs
    private var results: List<Media> = emptyList()
    private var collList: List<Pair<String, () -> List<Media>>> = emptyList()

    private val adapter = object : BaseAdapter() {
        override fun getCount() = results.size
        override fun getItem(i: Int): Any = results[i]
        override fun getItemId(i: Int) = results[i].id
        override fun getView(i: Int, cv: View?, p: ViewGroup?): View {
            val cell = (cv as? Cell) ?: Cell(a)
            cell.bind(results[i], false, false)
            return cell
        }
    }

    init {
        setBackgroundColor(a.cBg)
        stage.setBackgroundColor(a.cBg)
        home.orientation = LinearLayout.VERTICAL
        home.setPadding(a.dp(16), 0, a.dp(16), a.dp(160))
        homeSv.addView(home, FrameLayout.LayoutParams(MP, WC))
        homeSv.isVerticalScrollBarEnabled = false
        homeSv.clipToPadding = false
        colls.orientation = LinearLayout.VERTICAL
        colls.setPadding(a.dp(16), 0, a.dp(16), a.dp(160))
        collSv.addView(colls, FrameLayout.LayoutParams(MP, WC))
        collSv.isVerticalScrollBarEnabled = false
        collSv.clipToPadding = false
        grid.numColumns = 3
        grid.horizontalSpacing = a.dp(2)
        grid.verticalSpacing = a.dp(2)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = ColorDrawable(Color.TRANSPARENT)
        grid.clipToPadding = false
        grid.isVerticalScrollBarEnabled = false
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, i, _ -> hideKeyboard(); sugg.visibility = View.GONE; a.openViewer(results, i, false) }
        grid.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: android.widget.AbsListView?, s: Int) {}
            override fun onScroll(v: android.widget.AbsListView?, f: Int, vis: Int, tot: Int) {
                GlassHub.kick(200)
            }
        })
        stage.addView(homeSv, FrameLayout.LayoutParams(MP, MP))
        stage.addView(grid, FrameLayout.LayoutParams(MP, MP))
        stage.addView(collSv, FrameLayout.LayoutParams(MP, MP))
        addView(stage, FrameLayout.LayoutParams(MP, MP))

        addView(title, FrameLayout.LayoutParams(WC, WC).apply { leftMargin = a.dp(20) })
        addView(moreBtn, moreBtn.params(Gravity.TOP or Gravity.END, 0, 0, a.dp(108)))
        addView(selBtn, selBtn.params(Gravity.TOP or Gravity.END, 0, 0, a.dp(16)))
        val tw = (a.resources.displayMetrics.widthPixels - a.dp(32)) / 2
        tabs = LiquidTabs(a, listOf("Photos (0)", "Collections (0)"), listOf(null, null), tw, a.dp(48), false, { p -> tabProgress(p) }, { })
        tabs.setSource(stage, null)
        addView(tabs, FrameLayout.LayoutParams(tw * 2, a.dp(48), Gravity.TOP or Gravity.START).apply { leftMargin = a.dp(16) })
        addView(head, FrameLayout.LayoutParams(WC, WC).apply { leftMargin = a.dp(20) })

        // popup saran
        val sg = GlassView(a)
        sg.source = stage
        sg.radius = a.dpf(24)
        sg.tint = if (a.isDark) 0x99101014.toInt() else 0xAAF4F4F8.toInt()
        sugg.addView(sg, FrameLayout.LayoutParams(MP, MP))
        suggCol.orientation = LinearLayout.VERTICAL
        suggCol.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8))
        suggCol.elevation = a.dpf(12)
        sugg.addView(suggCol, FrameLayout.LayoutParams(WC, WC))
        sugg.minimumWidth = a.dp(280)
        sugg.visibility = View.GONE
        addView(sugg, FrameLayout.LayoutParams(a.dp(300), WC, Gravity.BOTTOM or Gravity.START).apply { leftMargin = a.dp(16) })

        // bar pencarian kaca
        val bg = GlassView(a)
        bg.source = stage
        barFrame.addView(bg, FrameLayout.LayoutParams(MP, MP))
        val row = LinearLayout(a)
        row.gravity = Gravity.CENTER_VERTICAL
        row.elevation = a.dpf(12)
        val si = IconView(a, "magnifyingglass")
        si.color = a.cSub
        si.padDp = 14f
        row.addView(si, LinearLayout.LayoutParams(a.dp(48), a.dp(56)))
        et.hint = "Search your library\u2026"
        et.setHintTextColor(a.cSub)
        et.setTextColor(a.cFg)
        et.textSize = 17f
        et.setSingleLine()
        et.background = null
        et.imeOptions = EditorInfo.IME_ACTION_SEARCH
        row.addView(et, LinearLayout.LayoutParams(0, MP, 1f))
        clear.color = a.cSub
        clear.padDp = 15f
        clear.visibility = View.INVISIBLE
        clear.setOnClickListener { et.setText("") }
        row.addView(clear, LinearLayout.LayoutParams(a.dp(48), a.dp(56)))
        barFrame.addView(row, FrameLayout.LayoutParams(MP, MP))
        addView(barFrame, FrameLayout.LayoutParams(MP, a.dp(56), Gravity.BOTTOM))
        addView(closeBtn, closeBtn.params(Gravity.BOTTOM or Gravity.END, 0, 0, a.dp(16), 0))
        closeBtn.icons[0].setOnClickListener { close() }
        moreBtn.icons[0].setOnClickListener {
            showGlassMenuMI(a.root, stage, moreBtn, listOf(
                MI("Select", icon = "checkmark.circle") { selectAll() },
                MI("Start Slideshow", icon = "play.rectangle") { if (results.isNotEmpty()) a.openViewer(results, 0, true) }
            ))
        }
        selBtn.setOnClickListener { selectAll() }

        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                onText(s?.toString() ?: "")
            }
        })
        et.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(); sugg.visibility = View.GONE; true
            } else false
        }
        buildHome()
        setMode(0)
        applyInsets()
        post { et.requestFocus(); (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(et, 0) }
    }

    private fun bottomBase() = max(a.imeB, a.insetB) + a.dp(12)

    fun applyInsets() {
        val t = a.insetT
        (title.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        (moreBtn.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        (selBtn.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        (tabs.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(66)
        (head.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(126)
        val bb = bottomBase()
        (barFrame.layoutParams as FrameLayout.LayoutParams).apply { leftMargin = a.dp(16); rightMargin = a.dp(82); bottomMargin = bb }
        (closeBtn.layoutParams as FrameLayout.LayoutParams).bottomMargin = bb - a.dp(0)
        (sugg.layoutParams as FrameLayout.LayoutParams).bottomMargin = bb + a.dp(66)
        homeSv.setPadding(0, t + a.dp(66), 0, 0)
        grid.setPadding(a.dp(0), t + a.dp(156), 0, bb + a.dp(70))
        collSv.setPadding(0, t + a.dp(130), 0, 0)
        requestLayout()
    }

    // ---------- home ----------
    private fun recentCard(label: String, key: String, w: Int): View {
        val f = FrameLayout(a)
        val cover = ImageView(a)
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        cover.setBackgroundColor(a.cCard)
        val ids = Store.recent(key)
        val m = ids.firstNotNullOfOrNull { id -> Repo.all.firstOrNull { it.id == id } }
        if (m != null) Thumbs.load(a, m, cover)
        f.addView(cover, FrameLayout.LayoutParams(MP, MP))
        val shade = View(a)
        shade.background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xAA000000.toInt(), 0))
        f.addView(shade, FrameLayout.LayoutParams(MP, MP))
        val t = a.tv(label, 14f, Color.WHITE, true)
        t.setShadowLayer(4f, 0f, 1f, Color.BLACK)
        f.addView(t, FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.START).apply { setMargins(a.dp(10), 0, a.dp(6), a.dp(8)) })
        f.round(a.dpf(22))
        f.setOnClickListener {
            hideKeyboard()
            a.openCollection(label, { Store.recent(key).mapNotNull { id -> Repo.visible().firstOrNull { it.id == id } } }, false)
        }
        f.layoutParams = LinearLayout.LayoutParams(w, a.dp(104))
        return f
    }

    private fun chip(text: String): View {
        val t = a.tv(text, 17f, a.cFg)
        t.setPadding(a.dp(18), a.dp(11), a.dp(18), a.dp(11))
        t.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(24) }
        t.setOnClickListener { et.setText(text); et.setSelection(text.length); hideKeyboard(); sugg.visibility = View.GONE }
        return t
    }

    fun buildHome() {
        home.removeAllViews()
        home.addView(a.tv("Recents", 20f, a.cFg, true).apply { setPadding(a.dp(4), a.dp(10), 0, a.dp(10)) })
        val w = (a.resources.displayMetrics.widthPixels - a.dp(32) - a.dp(20)) / 3
        val row = LinearLayout(a)
        row.addView(recentCard("Recently Viewed", "rv", w))
        row.addView(recentCard("Recently Edited", "re", w), LinearLayout.LayoutParams(w, a.dp(104)).apply { leftMargin = a.dp(10) })
        row.addView(recentCard("Recently Shared", "rs", w), LinearLayout.LayoutParams(w, a.dp(104)).apply { leftMargin = a.dp(10) })
        home.addView(row)
        val year = Calendar.getInstance().get(Calendar.YEAR)
        val newest = Repo.visible().maxByOrNull { it.date }
        val sug = ArrayList<String>()
        sug.add("One Year Ago")
        sug.add("Trips in ${year - 1}")
        if (newest != null) sug.add(SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(Date(newest.date)))
        sug.add("Videos"); sug.add("Screenshots"); sug.add("Favorites"); sug.add("Selfies")
        for (s in sug) home.addView(chip(s), LinearLayout.LayoutParams(WC, WC).apply { topMargin = a.dp(12) })
    }

    // ---------- query ----------
    private val months: List<String> = (0..11).flatMap { m ->
        val c = Calendar.getInstance(); c.set(2020, m, 1)
        listOf(SimpleDateFormat("MMMM", Locale.ENGLISH).format(c.time).lowercase(), SimpleDateFormat("MMMM", Locale.getDefault()).format(c.time).lowercase())
    }
    private val stop = setOf("in", "of", "the", "with", "from", "on", "at", "a", "an", "and", "trips", "trip")

    private fun tokenMatch(m: Media, t: String): Boolean {
        if (m.name.lowercase().contains(t) || m.bucket.lowercase().contains(t) || m.mime.lowercase().contains(t)) return true
        val c = Calendar.getInstance(); c.timeInMillis = m.date
        if (t.length == 4 && t.all { it.isDigit() }) return c.get(Calendar.YEAR) == t.toInt()
        if (t.length >= 3 && months.any { it.startsWith(t) && it == SimpleDateFormat("MMMM", Locale.ENGLISH).format(Date(m.date)).lowercase() ||
                    it.startsWith(t) && it == SimpleDateFormat("MMMM", Locale.getDefault()).format(Date(m.date)).lowercase() }) return true
        return when (t) {
            "video", "videos" -> m.video
            "photo", "photos", "foto" -> !m.video
            "screenshot", "screenshots" -> Cat.shot(m)
            "selfie", "selfies" -> Cat.selfie(m)
            "favorite", "favorites", "favorit" -> Store.has("fav", m.id)
            "live" -> Cat.live(m)
            "portrait" -> Cat.portrait(m)
            else -> false
        }
    }

    private fun query(q: String): List<Media> {
        var l = q.trim().lowercase()
        if (l.isEmpty()) return emptyList()
        val vis = Repo.visible()
        val now = Calendar.getInstance()
        if (l == "one year ago") {
            val c = Calendar.getInstance(); c.add(Calendar.YEAR, -1)
            val lo = c.timeInMillis - 15L * 86400000L
            val hi = c.timeInMillis + 15L * 86400000L
            return vis.filter { it.date in lo..hi }.sortedBy { it.date }
        }
        var yearFilter = -1
        if (l.contains("last year")) {
            yearFilter = now.get(Calendar.YEAR) - 1; l = l.replace("last year", "")
        }
        val toks = l.split(" ").filter { it.isNotBlank() && it !in stop }
        return vis.filter { m ->
            val c = Calendar.getInstance(); c.timeInMillis = m.date
            (yearFilter < 0 || c.get(Calendar.YEAR) == yearFilter) && toks.all { tokenMatch(m, it) }
        }.sortedBy { it.date }
    }

    private fun matchCollections(q: String): List<Pair<String, () -> List<Media>>> {
        val l = q.trim().lowercase()
        val out = ArrayList<Pair<String, () -> List<Media>>>()
        if (l.isEmpty()) return out
        Repo.visible().map { it.bucket.ifEmpty { "Other" } }.distinct().filter { it.lowercase().contains(l) }
            .forEach { b -> out.add(b to { Repo.visible().filter { it.bucket.ifEmpty { "Other" } == b } }) }
        Store.albumNames().filter { it.lowercase().contains(l) }.forEach { n ->
            out.add(n to { val s = Store.albumIds(n).toSet(); Repo.visible().filter { it.id in s } })
        }
        val types: List<Pair<String, () -> List<Media>>> = listOf(
            "Videos" to { Repo.visible().filter { it.video } },
            "Screenshots" to { Repo.visible().filter { Cat.shot(it) } },
            "Favorites" to { Repo.visible().filter { Store.has("fav", it.id) } },
            "Selfies" to { Repo.visible().filter { Cat.selfie(it) } },
            "Receipts" to { Repo.visible().filter { Store.has("cat_rec", it.id) } },
            "Identity Documents" to { Repo.visible().filter { Store.has("cat_id", it.id) } },
            "Handwriting" to { Repo.visible().filter { Store.has("cat_hw", it.id) } },
            "Illustrations" to { Repo.visible().filter { Store.has("cat_ill", it.id) } }
        )
        types.filter { it.first.lowercase().contains(l) }.forEach { out.add(it) }
        return out
    }

    private fun onText(q: String) {
        clear.visibility = if (q.isEmpty()) View.INVISIBLE else View.VISIBLE
        if (q.isBlank()) {
            setMode(0); sugg.visibility = View.GONE; return
        }
        results = query(q)
        collList = matchCollections(q)
        adapter.notifyDataSetChanged()
        tabs.setLabel(0, "Photos (${results.size})")
        tabs.setLabel(1, "Collections (${collList.size})")
        head.text = "${results.size} Results"
        buildColls()
        setMode(1)
        showSugg(q)
    }

    private fun buildColls() {
        colls.removeAllViews()
        if (collList.isEmpty()) colls.addView(a.tv("No Collections", 15f, a.cSub))
        for ((n, get) in collList) {
            val row = LinearLayout(a)
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(a.dp(16), a.dp(14), a.dp(14), a.dp(14))
            row.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(16) }
            val ic = IconView(a, "rectangle.stack")
            ic.color = BLUE
            ic.padDp = 4f
            row.addView(ic, LinearLayout.LayoutParams(a.dp(30), a.dp(30)))
            row.addView(a.tv(n, 17f, a.cFg).apply { setPadding(a.dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, WC, 1f))
            row.addView(a.tv(get().size.toString(), 16f, a.cSub))
            row.setOnClickListener { hideKeyboard(); a.openCollection(n, get, false) }
            colls.addView(row, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(8) })
        }
    }

    private fun setMode(m: Int) {
        homeSv.visibility = if (m == 0) View.VISIBLE else View.GONE
        val r = if (m == 1) View.VISIBLE else View.GONE
        tabs.visibility = r; head.visibility = r; moreBtn.visibility = r; selBtn.visibility = r
        grid.visibility = r; collSv.visibility = r
        title.visibility = if (m == 0) View.VISIBLE else View.VISIBLE
        if (m == 1) tabProgress(tabs.progressNow())
        GlassHub.kick(400)
    }

    private fun tabProgress(p: Float) {
        grid.alpha = 1f - p
        collSv.alpha = p
        grid.visibility = if (p >= 0.99f) View.INVISIBLE else View.VISIBLE
        collSv.visibility = if (p <= 0.01f) View.INVISIBLE else View.VISIBLE
        head.alpha = 1f - p
    }

    // ---------- saran ----------
    private fun showSugg(q: String) {
        val l = q.trim().lowercase()
        val last = l.split(" ").last()
        val vis = Repo.visible()
        val rows = ArrayList<Triple<String, String, String>>() // icon, label, count
        val typeList = listOf(
            Triple("video", "Videos", vis.count { it.video }),
            Triple("photo", "Photos", vis.count { !it.video }),
            Triple("viewfinder", "Screenshots", vis.count { Cat.shot(it) }),
            Triple("person.crop.square", "Selfies", vis.count { Cat.selfie(it) }),
            Triple("heart", "Favorites", vis.count { Store.has("fav", it.id) })
        )
        for (t in typeList) if (last.length >= 2 && t.second.lowercase().startsWith(last) && t.third > 0) rows.add(Triple(t.first, t.second, t.third.toString()))
        if (last.length >= 2) {
            val seen = HashSet<String>()
            for (mm in 0..11) {
                val c = Calendar.getInstance(); c.set(2020, mm, 1)
                val name = SimpleDateFormat("MMMM", Locale.ENGLISH).format(c.time)
                if (name.lowercase().startsWith(last) && seen.add(name)) {
                    val n = vis.count { val cc = Calendar.getInstance(); cc.timeInMillis = it.date; cc.get(Calendar.MONTH) == mm }
                    if (n > 0) rows.add(Triple("calendar", name, n.toString()))
                }
            }
            vis.map { it.bucket.ifEmpty { "Other" } }.distinct().filter { it.lowercase().startsWith(last) || it.lowercase().contains(l) }.take(2).forEach { b ->
                rows.add(Triple("rectangle.stack", b, vis.count { it.bucket.ifEmpty { "Other" } == b }.toString()))
            }
        }
        rows.add(Triple("magnifyingglass", q.trim(), if (results.size > 9) "${results.size}+" else results.size.toString()))
        suggCol.removeAllViews()
        for (r in rows.take(4)) {
            val row = LinearLayout(a)
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(a.dp(10), 0, a.dp(12), 0)
            val ic = IconView(a, r.first)
            ic.color = a.cFg
            ic.padDp = 5f
            row.addView(ic, LinearLayout.LayoutParams(a.dp(30), a.dp(30)))
            val sp = SpannableString(r.second)
            val n = abs(minOf(last.length, r.second.length))
            sp.setSpan(StyleSpan(Typeface.BOLD), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sp.setSpan(ForegroundColorSpan(a.cSub), n, r.second.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sp.setSpan(ForegroundColorSpan(a.cFg), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val t = TextView(a)
            t.text = sp
            t.textSize = 17f
            t.setPadding(a.dp(12), 0, a.dp(24), 0)
            row.addView(t, LinearLayout.LayoutParams(0, WC, 1f))
            row.addView(a.tv(r.third, 16f, a.cSub))
            row.setOnClickListener { et.setText(r.second); et.setSelection(r.second.length); hideKeyboard(); sugg.visibility = View.GONE }
            suggCol.addView(row, LinearLayout.LayoutParams(MP, a.dp(46)))
        }
        sugg.visibility = View.VISIBLE
        GlassHub.kick(500)
    }

    private fun selectAll() {
        hideKeyboard()
        if (results.isEmpty()) return
        val s = a.openCollection("\u201C" + et.text.toString().trim() + "\u201D", { results }, false)
        s.enterSelect(true)
    }

    fun hideKeyboard() {
        (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(et.windowToken, 0)
    }

    private fun close() {
        hideKeyboard()
        a.pop()
    }
}
