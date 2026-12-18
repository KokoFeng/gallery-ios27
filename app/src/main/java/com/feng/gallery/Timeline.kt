package com.feng.gallery

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import java.util.Calendar

/** Tampilan Years dan Months ala iOS (kartu tahun besar, mosaik per bulan dengan tile tanggal). */
class Timeline(val a: MainActivity, val onDay: (Long) -> Unit, val onYear: (Int) -> Unit) {
    val yearsList = ListView(a)
    val monthsList = ListView(a)

    private class YearSec(val year: Int, val count: Int, val cover: Media)
    private class DayTile(val day: Int, val start: Long, val cover: Media)
    private class MonthSec(val title: String, val year: Int, val tiles: List<DayTile>)

    private var years = listOf<YearSec>()
    private var months = listOf<MonthSec>()

    private val yAdapter = object : BaseAdapter() {
        override fun getCount() = years.size
        override fun getItem(i: Int): Any = years[i]
        override fun getItemId(i: Int) = years[i].year.toLong()
        override fun getView(i: Int, cv: View?, p: ViewGroup?): View = yearRow(years[i], cv as? FrameLayout)
    }
    private val mAdapter = object : BaseAdapter() {
        override fun getCount() = months.size
        override fun getItem(i: Int): Any = months[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, cv: View?, p: ViewGroup?): View = monthRow(months[i], cv as? LinearLayout)
    }

    init {
        for (l in listOf(yearsList, monthsList)) {
            l.divider = null
            l.dividerHeight = 0
            l.setBackgroundColor(a.cBg)
            l.isVerticalScrollBarEnabled = false
            l.selector = ColorDrawable(Color.TRANSPARENT)
            l.clipToPadding = false
            l.overScrollMode = View.OVER_SCROLL_NEVER
            l.setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(v: AbsListView?, s: Int) {}
                override fun onScroll(v: AbsListView?, f: Int, vis: Int, tot: Int) {
                    GlassHub.kick(200)
                }
            })
        }
        yearsList.adapter = yAdapter
        monthsList.adapter = mAdapter
    }

    fun applyInsets() {
        val t = a.insetT
        for (l in listOf(yearsList, monthsList)) l.setPadding(0, t + a.dp(28), 0, a.insetB + a.dp(110))
    }

    /** [items] harus urut naik berdasarkan tanggal. */
    fun build(items: List<Media>) {
        val cal = Calendar.getInstance()
        val ys = LinkedHashMap<Int, ArrayList<Media>>()
        val ms = LinkedHashMap<Int, ArrayList<Media>>()
        for (m in items) {
            cal.timeInMillis = m.date
            val y = cal.get(Calendar.YEAR)
            ys.getOrPut(y) { ArrayList() }.add(m)
            ms.getOrPut(y * 100 + cal.get(Calendar.MONTH)) { ArrayList() }.add(m)
        }
        years = ys.map { (y, l) -> YearSec(y, l.size, l.firstOrNull { Store.has("fav", it.id) } ?: l[l.size / 2]) }
        months = ms.map { (k, l) ->
            val days = LinkedHashMap<Int, ArrayList<Media>>()
            for (m in l) {
                cal.timeInMillis = m.date
                days.getOrPut(cal.get(Calendar.DAY_OF_MONTH)) { ArrayList() }.add(m)
            }
            val tiles = days.map { (d, dl) ->
                val c2 = Calendar.getInstance()
                c2.timeInMillis = dl[0].date
                c2.set(Calendar.HOUR_OF_DAY, 0); c2.set(Calendar.MINUTE, 0); c2.set(Calendar.SECOND, 0); c2.set(Calendar.MILLISECOND, 0)
                DayTile(d, c2.timeInMillis, dl[0])
            }
            MonthSec(fmt("MMM yyyy", l[0].date), k / 100, tiles)
        }
        yAdapter.notifyDataSetChanged()
        mAdapter.notifyDataSetChanged()
    }

    fun monthIndexForYear(y: Int): Int = months.indexOfFirst { it.year == y }.coerceAtLeast(0)
    fun lastYear() = years.size - 1
    fun lastMonth() = months.size - 1

    private fun yearRow(y: YearSec, recycled: FrameLayout?): View {
        val w = a.resources.displayMetrics.widthPixels - a.dp(28)
        val row = recycled ?: FrameLayout(a)
        row.removeAllViews()
        row.setPadding(a.dp(14), a.dp(7), a.dp(14), a.dp(7))
        val card = FrameLayout(a)
        val iv = ImageView(a)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(a.cCard)
        Thumbs.loadBig(a, y.cover, iv)
        card.addView(iv, FrameLayout.LayoutParams(MP, MP))
        val t = a.tv(y.year.toString(), 28f, Color.WHITE, true)
        t.setShadowLayer(8f, 0f, 1f, 0x99000000.toInt())
        card.addView(t, FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.START).apply { setMargins(a.dp(18), a.dp(14), 0, 0) })
        card.round(a.dpf(28))
        card.setOnClickListener { onYear(y.year) }
        card.springPress(0.97f)
        row.addView(card, FrameLayout.LayoutParams(w, (w * 0.82f).toInt()))
        row.layoutParams = AbsListView.LayoutParams(MP, WC)
        return row
    }

    private fun tile(t: DayTile, w: Int, h: Int, big: Boolean): View {
        val f = FrameLayout(a)
        val iv = ImageView(a)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(a.cCard)
        if (big) Thumbs.loadBig(a, t.cover, iv) else Thumbs.load(a, t.cover, iv)
        f.addView(iv, FrameLayout.LayoutParams(MP, MP))
        val d = a.tv(t.day.toString(), 16f, Color.WHITE, true)
        d.setShadowLayer(6f, 0f, 1f, 0x99000000.toInt())
        f.addView(d, FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.START).apply { setMargins(a.dp(10), a.dp(8), 0, 0) })
        f.round(a.dpf(16))
        f.setOnClickListener { onDay(t.start) }
        f.springPress(0.95f)
        f.layoutParams = LinearLayout.LayoutParams(w, h)
        return f
    }

    private fun monthRow(m: MonthSec, recycled: LinearLayout?): View {
        val root = recycled ?: LinearLayout(a)
        root.removeAllViews()
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(14))
        root.addView(a.tv(m.title, 20f, a.cFg, true).apply { setPadding(a.dp(4), a.dp(8), 0, a.dp(10)) })
        val gap = a.dp(6)
        val W = a.resources.displayMetrics.widthPixels - a.dp(28)
        val u = (W - 2 * gap) / 3
        var i = 0
        var p = 0
        val tl = m.tiles
        while (i < tl.size) {
            val rem = tl.size - i
            val kind = when {
                p % 3 == 0 && rem >= 3 -> 0
                p % 3 <= 1 && rem >= 2 -> 1
                else -> 2
            }
            val row = LinearLayout(a)
            when (kind) {
                0 -> {
                    row.addView(tile(tl[i], 2 * u + gap, 2 * u + gap, true))
                    val col = LinearLayout(a)
                    col.orientation = LinearLayout.VERTICAL
                    col.addView(tile(tl[i + 1], u, u, false))
                    col.addView(tile(tl[i + 2], u, u, false).also { (it.layoutParams as LinearLayout.LayoutParams).topMargin = gap })
                    row.addView(col, LinearLayout.LayoutParams(u, WC).apply { leftMargin = gap })
                    i += 3
                }
                1 -> {
                    val hw = (W - gap) / 2
                    row.addView(tile(tl[i], hw, hw, false))
                    row.addView(tile(tl[i + 1], hw, hw, false).also { (it.layoutParams as LinearLayout.LayoutParams).leftMargin = gap })
                    i += 2
                }
                else -> {
                    row.addView(tile(tl[i], W, (W * 0.6f).toInt(), true))
                    i += 1
                }
            }
            root.addView(row, LinearLayout.LayoutParams(MP, WC).apply { if (p > 0) topMargin = gap })
            p++
        }
        root.layoutParams = AbsListView.LayoutParams(MP, WC)
        return root
    }
}
