package com.feng.gallery

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

class Check(c: Context) : View(c) {
    var on = false
        set(v) {
            field = v
            invalidate()
        }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val r = android.graphics.RectF()
    override fun onDraw(cv: Canvas) {
        val sz = min(width, height).toFloat()
        r.set((width - sz) / 2f, (height - sz) / 2f, (width + sz) / 2f, (height + sz) / 2f)
        if (on) {
            p.colorFilter = null; p.color = Color.WHITE
            cv.drawCircle(width / 2f, height / 2f, sz * 0.40f, p)
            val b = SF.get(context, "checkmark.circle.fill") ?: return
            p.colorFilter = android.graphics.PorterDuffColorFilter(BLUE, android.graphics.PorterDuff.Mode.SRC_IN)
            cv.drawBitmap(b, null, r, p)
        } else {
            val b = SF.get(context, "circle") ?: return
            p.color = 0x44000000
            p.colorFilter = null
            cv.drawCircle(width / 2f, height / 2f, sz * 0.42f, p)
            p.colorFilter = android.graphics.PorterDuffColorFilter(Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN)
            cv.drawBitmap(b, null, r, p)
        }
    }
}

class Cell(c: Context) : FrameLayout(c) {
    val img = ImageView(c)
    private val dur = c.tv("", 11f, Color.WHITE, true)
    private val heart = IconView(c, "heart")
    private val ring = Check(c)
    private val lab = c.tv("", 12f, Color.WHITE, true)
    private var lastId = -1L
    private var lastSel = false

    init {
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        img.setBackgroundColor(c.cCard)
        addView(img, FrameLayout.LayoutParams(MP, MP))
        dur.setShadowLayer(4f, 0f, 1f, Color.BLACK)
        addView(dur, FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, c.dp(5), c.dp(3)) })
        heart.color = Color.WHITE; heart.filled = true
        addView(heart, FrameLayout.LayoutParams(c.dp(26), c.dp(26), Gravity.BOTTOM or Gravity.START).apply { setMargins(c.dp(2), 0, 0, c.dp(1)) })
        lab.setShadowLayer(5f, 0f, 1f, Color.BLACK)
        lab.visibility = View.GONE
        addView(lab, FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(0, 0, 0, c.dp(6)) })
        addView(ring, FrameLayout.LayoutParams(c.dp(26), c.dp(26), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, c.dp(4), c.dp(4)) })
    }

    fun bind(m: Media, selecting: Boolean, selected: Boolean, label: String? = null) {
        Thumbs.load(context, m, img)
        lab.visibility = if (label != null) View.VISIBLE else View.GONE
        if (label != null) lab.text = label
        dur.visibility = if (m.video) View.VISIBLE else View.GONE
        dur.text = fmtDur(m.dur)
        heart.visibility = if (Store.has("fav", m.id)) View.VISIBLE else View.GONE
        ring.visibility = if (selecting) View.VISIBLE else View.GONE
        ring.on = selected
        dur.visibility = if (m.video && !selecting) View.VISIBLE else View.GONE
        val changed = lastId == m.id && lastSel != selected && selecting
        val target = if (selected) 0.88f else 1f
        if (changed) {
            ring.animate().cancel()
            ring.scaleX = 0.3f; ring.scaleY = 0.3f
            ring.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(android.view.animation.OvershootInterpolator(3.2f)).start()
            img.animate().scaleX(target).scaleY(target).setDuration(360).setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
        } else {
            img.animate().cancel()
            img.scaleX = target; img.scaleY = target
            ring.scaleX = 1f; ring.scaleY = 1f
        }
        img.alpha = 1f
        lastId = m.id
        lastSel = selected
    }

    override fun onMeasure(w: Int, h: Int) {
        val s = MeasureSpec.getSize(w)
        super.onMeasure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY))
    }
}

class MediaScreen(
    val a: MainActivity, val title: String, val isRoot: Boolean,
    val provider: () -> List<Media>, val trashMode: Boolean = false
) : FrameLayout(a) {
    var items: List<Media> = emptyList()
    val sel = LinkedHashSet<Long>()
    var selecting = false
    private var sortMode = 0
    private var type = 0
    private var cols = Store.get("cols").toIntOrNull()?.coerceIn(1, 15) ?: 5
    var viewMode = 2
    private var lastY = 0
    private var acc = 0
    private val timeline = Timeline(a, { start -> jumpDay(start) }, { y -> jumpYear(y) })
    private var scrolled = false
    val stage = FrameLayout(a)
    private val grid = GridView(a)
    private val adapter = Adp()
    private val scrim = View(a)
    private val titleTv = a.tv(title, 30f, if (isRoot) Color.WHITE else a.cFg, true)
    private val subTv = a.tv("", 13f, if (isRoot) 0xCCFFFFFF.toInt() else a.cSub, true)
    private val empty = a.tv("No Items", 17f, a.cSub)
    private val back = GlassBtn(a, stage, 46, 46, listOf("back"))
    private val rightPill = GlassBtn(a, stage, 96, 46, listOf("filter", "more"))
    private val selBtn = GlassBtn(a, stage, 84, 46, emptyList(), "Select")
    private val closeSel = if (trashMode) GlassBtn(a, stage, 84, 46, emptyList(), "Cancel") else GlassBtn(a, stage, 46, 46, listOf("xmark"))
    private val sortBtn = GlassBtn(a, stage, 52, 52, listOf("arrow.up.arrow.down"))
    private var trashAsc = false
    private val selBar = FrameLayout(a)
    private val shareBtn = GlassBtn(a, stage, 56, 56, listOf(if (trashMode) "arrow.counterclockwise" else "share"))
    private val delBtn = GlassBtn(a, stage, 56, 56, listOf("trash"))
    private val showBtn = GlassBtn(a, stage, 190, 46, emptyList(), "Show Selected (0)")
    private val selLabel: TextView get() = showBtn.tv!!

    inner class Adp : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(i: Int): Any = items[i]
        override fun getItemId(i: Int) = items[i].id
        override fun getView(i: Int, cv: View?, p: ViewGroup?): View {
            val cell = (cv as? Cell) ?: Cell(a)
            val m = items[i]
            cell.bind(m, selecting, sel.contains(m.id), if (trashMode) Store.daysLeft(m.id).let { d -> if (d == 1) "1 day" else "$d days" } else null)
            return cell
        }
    }

    init {
        setBackgroundColor(a.cBg)
        stage.setBackgroundColor(a.cBg)
        grid.numColumns = cols
        grid.horizontalSpacing = a.dp(1)
        grid.verticalSpacing = a.dp(1)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = ColorDrawable(Color.TRANSPARENT)
        grid.setBackgroundColor(a.cBg)
        grid.clipToPadding = false
        grid.isVerticalScrollBarEnabled = false
        grid.overScrollMode = View.OVER_SCROLL_NEVER
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, i, _ -> tap(i) }
        grid.setOnItemLongClickListener { _, _, i, _ ->
            if (selecting) toggle(items[i].id) else a.showPreview(items[i], stage, trashMode)
            true
        }
        grid.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: AbsListView?, s: Int) {}
            override fun onScroll(v: AbsListView?, f: Int, vis: Int, tot: Int) {
                updateSub(f, vis)
                GlassHub.kick(200)
                if (isRoot && viewMode == 2 && !selecting && vis > 0) {
                    val c0 = grid.getChildAt(0)
                    if (c0 != null) {
                        val rowH = c0.height + a.dp(1)
                        val y = (f / max(1, cols)) * rowH - c0.top
                        val dy = y - lastY
                        lastY = y
                        if (Math.abs(dy) < rowH * 3) {
                            if (dy.toLong() * acc < 0) acc = 0
                            acc += dy
                            if (acc < -a.dp(40)) {
                                a.onLibScroll(true); acc = 0
                            } else if (acc > a.dp(40)) {
                                a.onLibScroll(false); acc = 0
                            }
                        }
                    }
                }
            }
        })
        stage.addView(grid, FrameLayout.LayoutParams(MP, MP))
        stage.addView(timeline.yearsList, FrameLayout.LayoutParams(MP, MP))
        stage.addView(timeline.monthsList, FrameLayout.LayoutParams(MP, MP))
        timeline.yearsList.visibility = View.GONE
        timeline.monthsList.visibility = View.GONE
        addView(stage, FrameLayout.LayoutParams(MP, MP))
        addView(empty, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))
        if (isRoot) {
            scrim.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x99000000.toInt(), 0))
            addView(scrim, FrameLayout.LayoutParams(MP, a.dp(150)))
        }
        titleTv.setShadowLayer(if (isRoot) 6f else 0f, 0f, 1f, 0x66000000)
        addView(titleTv, FrameLayout.LayoutParams(WC, WC).apply { leftMargin = a.dp(16) })
        addView(subTv, FrameLayout.LayoutParams(WC, WC).apply { leftMargin = a.dp(16) })
        if (!isRoot) {
            addView(back, back.params(Gravity.TOP or Gravity.START, a.dp(16)))
            back.icons[0].setOnClickListener { if (selecting) enterSelect(false) else a.pop() }
        }
        addView(rightPill, rightPill.params(Gravity.TOP or Gravity.END, 0, 0, a.dp(108)))
        addView(selBtn, selBtn.params(Gravity.TOP or Gravity.END, 0, 0, a.dp(16)))
        addView(closeSel, closeSel.params(Gravity.TOP or Gravity.END, 0, 0, a.dp(16)))
        closeSel.visibility = View.GONE
        closeSel.setOnClickListener { enterSelect(false) }
        if (trashMode) {
            addView(sortBtn, sortBtn.params(Gravity.BOTTOM or Gravity.START, a.dp(16), 0, 0, a.dp(24)))
            sortBtn.icons[0].setOnClickListener { trashAsc = !trashAsc; refresh() }
        }
        rightPill.icons[0].setOnClickListener { filterMenu() }
        rightPill.icons[1].setOnClickListener { moreMenu() }
        selBtn.setOnClickListener { enterSelect(!selecting) }
        buildSelBar()
        applyInsets()
        refresh()
    }

    private fun buildSelBar() {
        selBar.clipChildren = false
        showBtn.tv?.textSize = 15f
        selBar.addView(shareBtn, shareBtn.params(Gravity.START or Gravity.CENTER_VERTICAL))
        selBar.addView(showBtn, showBtn.params(Gravity.CENTER))
        selBar.addView(delBtn, delBtn.params(Gravity.END or Gravity.CENTER_VERTICAL))
        shareBtn.icons[0].setOnClickListener {
            if (trashMode) {
                a.recover(chosen()); enterSelect(false)
            } else a.share(chosen())
        }
        delBtn.icons[0].setOnClickListener {
            if (trashMode) {
                a.deleteForever(chosen()); enterSelect(false)
            } else a.confirmTrash(chosen(), stage, delBtn) { enterSelect(false) }
        }
        showBtn.setOnClickListener { showSelected() }
        selBar.visibility = View.GONE
        addView(selBar, FrameLayout.LayoutParams(MP, a.dp(56), Gravity.BOTTOM).apply { leftMargin = a.dp(16); rightMargin = a.dp(16) })
    }

    fun applyInsets() {
        val t = a.insetT
        // ruang kosong di atas supaya foto paling atas tidak tertutup header/status bar dan mudah diketuk
        grid.setPadding(0, if (isRoot) t + a.dp(104) else t + a.dp(124), 0, a.insetB + a.dp(110))
        timeline.applyInsets()
        (titleTv.layoutParams as FrameLayout.LayoutParams).topMargin = if (isRoot) t + a.dp(8) else t + a.dp(62)
        (subTv.layoutParams as FrameLayout.LayoutParams).topMargin = (if (isRoot) t + a.dp(8) else t + a.dp(62)) + a.dp(38)
        (rightPill.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        (selBtn.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        (closeSel.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        if (trashMode) (sortBtn.layoutParams as FrameLayout.LayoutParams).bottomMargin = a.insetB + a.dp(24)
        if (!isRoot) (back.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        (selBar.layoutParams as FrameLayout.LayoutParams).bottomMargin = a.insetB + a.dp(24)
        if (isRoot) scrim.layoutParams.height = t + a.dp(120)
        requestLayout()
    }

    fun chosen(): List<Media> = items.filter { sel.contains(it.id) }

    private fun tap(i: Int) {
        if (selecting) toggle(items[i].id) else a.openViewer(items, i, false)
    }

    private fun toggle(id: Long) {
        if (!sel.remove(id)) sel.add(id)
        adapter.notifyDataSetChanged()
        selLabel.text = "Show Selected (${sel.size})"
    }

    fun enterSelect(on: Boolean) {
        selecting = on
        if (!on) sel.clear()
        selBtn.visibility = if (on) View.GONE else View.VISIBLE
        closeSel.visibility = if (on) View.VISIBLE else View.GONE
        (rightPill.layoutParams as FrameLayout.LayoutParams).rightMargin = a.dp(if (on && !trashMode) 70 else 108)
        if (trashMode) sortBtn.visibility = if (on) View.GONE else View.VISIBLE
        rightPill.requestLayout()
        selLabel.text = "Show Selected (${sel.size})"
        if (on) {
            selBar.visibility = View.VISIBLE
            selBar.alpha = 0f; selBar.translationY = a.dp(60).toFloat()
            selBar.animate().alpha(1f).translationY(0f).setDuration(380).setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).start()
        } else {
            selBar.animate().alpha(0f).translationY(a.dp(60).toFloat()).setDuration(200).withEndAction { selBar.visibility = View.GONE }.start()
        }
        a.onSelectMode(this, on)
        adapter.notifyDataSetChanged()
        GlassHub.kick(500)
    }

    fun scrollToEnd() {
        grid.post {
            if (items.isNotEmpty()) grid.setSelection(items.lastIndex)
            grid.post { grid.scrollListBy(10_000_000) }
        }
    }

    fun refresh() {
        val base = provider()
        val l = when (type) {
            1 -> base.filter { !it.video }
            2 -> base.filter { it.video }
            3 -> base.filter { Store.has("fav", it.id) }
            else -> base
        }
        // urutan iOS: paling lama di atas, paling baru di bawah
        items = if (trashMode) (if (trashAsc) l.sortedBy { Store.deletedAt(it.id) } else l.sortedByDescending { Store.deletedAt(it.id) })
        else if (sortMode == 1) l.sortedBy { it.added } else l.sortedBy { it.date }
        val ids = items.map { it.id }.toSet()
        sel.retainAll(ids)
        adapter.notifyDataSetChanged()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        if (!scrolled && items.isNotEmpty()) {
            scrolled = true
            grid.post {
                grid.setSelection(items.lastIndex)
                grid.post { grid.scrollListBy(10_000_000) }
            }
        }
        updateSub(grid.firstVisiblePosition, max(1, grid.childCount))
        selLabel.text = "Show Selected (${sel.size})"
        if (viewMode != 2) timeline.build(items)
    }

    /** 0 = Years, 1 = Months, 2 = All */
    fun changeViewMode(m: Int) {
        viewMode = m
        grid.visibility = if (m == 2) View.VISIBLE else View.GONE
        timeline.yearsList.visibility = if (m == 0) View.VISIBLE else View.GONE
        timeline.monthsList.visibility = if (m == 1) View.VISIBLE else View.GONE
        val hv = if (m == 2) View.VISIBLE else View.GONE
        titleTv.visibility = hv; subTv.visibility = hv; rightPill.visibility = hv
        if (!selecting) selBtn.visibility = hv
        scrim.visibility = hv
        if (m != 2) {
            timeline.build(items)
            val l = if (m == 0) timeline.yearsList else timeline.monthsList
            l.post { l.setSelection(max(0, (if (m == 0) timeline.lastYear() else timeline.lastMonth()))) }
        }
        GlassHub.kick(400)
    }

    private fun jumpYear(y: Int) {
        a.setLibraryMode(1)
        val l = timeline.monthsList
        l.post { l.setSelection(timeline.monthIndexForYear(y)) }
    }

    private fun jumpDay(start: Long) {
        a.setLibraryMode(2)
        grid.post {
            val idx = items.indexOfFirst { it.date >= start }
            if (idx >= 0) grid.setSelection(idx)
        }
    }

    private fun updateSub(first: Int, count: Int) {
        if (trashMode) {
            subTv.text = if (items.size == 1) "1 item" else "${items.size} items"
            return
        }
        if (items.isEmpty()) {
            subTv.text = ""
            return
        }
        val i1 = first.coerceIn(0, items.lastIndex)
        val i2 = (first + count - 1).coerceIn(0, items.lastIndex)
        val d1 = items[i1].date
        val d2 = items[i2].date
        subTv.text = rangeText(min(d1, d2), max(d1, d2))
    }

    private fun filterMenu() {
        val l = listOf(
            MI("Sort by Recently Added", sortMode == 1) { sortMode = 1; scrolled = false; refresh() },
            MI("Sort by Date Captured", sortMode == 0) { sortMode = 0; scrolled = false; refresh() },
            MI("-", sep = true),
            MI("Filter", sub = listOf(
                MI("All Items", type == 0) { type = 0; scrolled = false; refresh() },
                MI("Photos", type == 1) { type = 1; scrolled = false; refresh() },
                MI("Videos", type == 2) { type = 2; scrolled = false; refresh() },
                MI("Favorites", type == 3) { type = 3; scrolled = false; refresh() }
            )),
            MI("View Options", sub = (3..8).map { n -> MI("$n Columns", cols == n) { setCols(n) } } +
                    MI("Custom\u2026", cols !in 3..8) { customCols() })
        )
        showGlassMenuMI(a.root, stage, rightPill, l)
    }

    private fun setCols(n: Int) {
        cols = n.coerceIn(1, 15)
        Store.put("cols", cols.toString())
        grid.numColumns = cols
        adapter.notifyDataSetChanged()
    }

    private fun customRetention() {
        val e = android.widget.EditText(a)
        e.hint = "Jumlah hari (1\u2013365)"
        e.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        e.setText(Store.retention().toString())
        android.app.AlertDialog.Builder(a).setTitle("Auto-Delete After").setView(e)
            .setPositiveButton("OK") { _, _ ->
                e.text.toString().toIntOrNull()?.let { Store.put("ret", it.coerceIn(1, 365).toString()); a.refreshAll() }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun customCols() {
        val e = android.widget.EditText(a)
        e.hint = "Jumlah kolom (1\u201315)"
        e.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        e.setText(cols.toString())
        android.app.AlertDialog.Builder(a).setTitle("Custom Columns").setView(e)
            .setPositiveButton("OK") { _, _ ->
                e.text.toString().toIntOrNull()?.let { setCols(it) }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun moreMenu() {
        val l = ArrayList<MI>()
        if (trashMode) {
            if (selecting) {
                l.add(MI("Delete", icon = "trash", danger = true) { a.deleteForever(chosen()); enterSelect(false) })
                l.add(MI("Recover", icon = "arrow.counterclockwise") { a.recover(chosen()); enterSelect(false) })
            } else {
                l.add(MI("Select", icon = "checkmark.circle") { enterSelect(true) })
                l.add(MI("Auto-Delete After", icon = "clock", sub = listOf(7, 14, 30, 60, 90).map { d ->
                    MI("$d days", Store.retention() == d) { Store.put("ret", d.toString()); a.refreshAll() }
                } + MI("Custom\u2026", Store.retention() !in listOf(7, 14, 30, 60, 90)) { customRetention() }))
                l.add(MI("-", sep = true))
                l.add(MI("Recover All", icon = "arrow.counterclockwise") { a.recover(items) })
                l.add(MI("Delete All", icon = "trash", danger = true) { a.deleteForever(items) })
            }
        } else if (selecting) {
            l.add(MI("Favorite", icon = "heart") { chosen().forEach { Store.toggle("fav", it.id) }; enterSelect(false); a.refreshAll() })
            l.add(MI("Pin", icon = "star.fill") { Store.add("pin", chosen().map { it.id }); enterSelect(false); a.refreshAll() })
            l.add(MI("Hide", icon = "eye.slash") { Store.add("hid", chosen().map { it.id }); enterSelect(false); a.refreshAll() })
            l.add(MI("Add to Shared Album", icon = "person.2") { a.pickAlbum(chosen()) { enterSelect(false) } })
            l.add(MI("-", sep = true))
            l.add(MI("Mark as Identity Document", icon = "person.text.rectangle") { mark("cat_id") })
            l.add(MI("Mark as Receipt", icon = "receipt") { mark("cat_rec") })
            l.add(MI("Mark as Handwriting", icon = "pencil.and.outline") { mark("cat_hw") })
            l.add(MI("Mark as Illustration", icon = "scribble.variable") { mark("cat_ill") })
            l.add(MI("-", sep = true))
            l.add(MI("Select All", icon = "checkmark.circle.fill") {
                items.forEach { sel.add(it.id) }; adapter.notifyDataSetChanged(); selLabel.text = "Show Selected (${sel.size})"
            })
        } else {
            l.add(MI("Start Slideshow", icon = "play.rectangle") { if (items.isNotEmpty()) a.openViewer(items, 0, true) })
            l.add(MI("Select", icon = "checkmark.circle") { enterSelect(true) })
            if (isRoot) {
                l.add(MI("-", sep = true))
                l.add(MI("Settings", icon = "gearshape") { a.openSettings() })
            }
        }
        showGlassMenuMI(a.root, stage, rightPill, l)
    }

    private fun mark(k: String) {
        Store.add(k, chosen().map { it.id })
        a.toast("Ditandai")
        enterSelect(false)
        a.refreshAll()
    }

    private fun showSelected() {
        if (sel.isEmpty()) return
        val sheetRoot = FrameLayout(a)
        val dim = View(a)
        dim.setBackgroundColor(0x66000000)
        sheetRoot.addView(dim, FrameLayout.LayoutParams(MP, MP))
        val panel = LinearLayout(a)
        panel.orientation = LinearLayout.VERTICAL
        panel.background = GradientDrawable().apply {
            setColor(a.cBg)
            cornerRadii = floatArrayOf(a.dpf(30), a.dpf(30), a.dpf(30), a.dpf(30), 0f, 0f, 0f, 0f)
        }
        val head = FrameLayout(a)
        val hv = a.tv("${sel.size} Photos Selected", 15f, a.cFg, true)
        head.addView(hv, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))
        val ok = GlassBtn(a, panel, 46, 46, listOf("check"))
        ok.icons[0].color = Color.WHITE
        ok.bg.tint = 0xFF0A84FF.toInt()
        head.addView(ok, ok.params(Gravity.END or Gravity.CENTER_VERTICAL, 0, 0, a.dp(14)))
        panel.addView(head, LinearLayout.LayoutParams(MP, a.dp(72)))
        var cur = chosen()
        val g2 = GridView(a)
        g2.numColumns = 5
        g2.horizontalSpacing = a.dp(1)
        g2.verticalSpacing = a.dp(1)
        g2.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        val ad = object : BaseAdapter() {
            override fun getCount() = cur.size
            override fun getItem(i: Int): Any = cur[i]
            override fun getItemId(i: Int) = cur[i].id
            override fun getView(i: Int, cv: View?, p: ViewGroup?): View {
                val cell = (cv as? Cell) ?: Cell(a)
                cell.bind(cur[i], false, false)
                return cell
            }
        }
        g2.adapter = ad
        panel.addView(g2, LinearLayout.LayoutParams(MP, 0, 1f))
        val ds = a.tv("Deselect All", 16f, a.cFg, true)
        ds.gravity = Gravity.CENTER
        ds.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(26) }
        panel.addView(ds, LinearLayout.LayoutParams(a.dp(170), a.dp(52)).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = a.dp(8); bottomMargin = a.insetB + a.dp(16)
        })
        sheetRoot.addView(panel, FrameLayout.LayoutParams(MP, (a.resources.displayMetrics.heightPixels * 0.82f).toInt(), Gravity.BOTTOM))
        fun close() {
            panel.animate().translationY(panel.height.toFloat()).setDuration(240).withEndAction { removeView(sheetRoot) }.start()
            dim.animate().alpha(0f).setDuration(240).start()
            adapter.notifyDataSetChanged()
            selLabel.text = "Show Selected (${sel.size})"
        }
        dim.setOnClickListener { close() }
        ok.icons[0].setOnClickListener { close() }
        ds.setOnClickListener { sel.clear(); close() }
        g2.setOnItemClickListener { _, _, i, _ ->
            sel.remove(cur[i].id)
            cur = chosen()
            hv.text = "${sel.size} Photos Selected"
            ad.notifyDataSetChanged()
            if (sel.isEmpty()) close()
        }
        addView(sheetRoot, FrameLayout.LayoutParams(MP, MP))
        panel.post {
            panel.translationY = panel.height.toFloat()
            panel.animate().translationY(0f).setDuration(380).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        }
    }
}
