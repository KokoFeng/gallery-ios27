package com.feng.gallery

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.max

class CollectionsPage(val a: MainActivity) : FrameLayout(a) {
    val stage = FrameLayout(a)
    private val scrolls = Array(3) { ScrollView(a) }
    private val boxes = Array(3) { LinearLayout(a) }
    private val head = View(a)
    private val title = a.tv("Collections", 34f, a.cFg, true)
    private val seg: LiquidTabs

    private class Row(val kind: String, val label: String, val lock: Boolean, val trash: Boolean, val get: () -> List<Media>)

    init {
        setBackgroundColor(a.cBg)
        stage.setBackgroundColor(a.cBg)
        for (i in 0..2) {
            boxes[i].orientation = LinearLayout.VERTICAL
            boxes[i].setPadding(a.dp(16), 0, a.dp(16), a.dp(140))
            scrolls[i].addView(boxes[i], FrameLayout.LayoutParams(MP, WC))
            scrolls[i].clipToPadding = false
            scrolls[i].isVerticalScrollBarEnabled = false
            scrolls[i].overScrollMode = View.OVER_SCROLL_NEVER
            scrolls[i].setOnScrollChangeListener { _, _, _, _, _ -> GlassHub.kick(200) }
            stage.addView(scrolls[i], FrameLayout.LayoutParams(MP, MP))
        }
        addView(stage, FrameLayout.LayoutParams(MP, MP))
        head.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(a.cBg, a.cBg and 0x00FFFFFF))
        addView(head, FrameLayout.LayoutParams(MP, a.dp(200)))
        addView(title, FrameLayout.LayoutParams(WC, WC).apply { leftMargin = a.dp(20) })
        val tw = (a.resources.displayMetrics.widthPixels - a.dp(32)) / 3
        seg = LiquidTabs(a, listOf("Personal", "Shared", "Activity"), listOf(null, null, null), tw, a.dp(48), false, { p -> segProgress(p) }, { })
        seg.setSource(stage, null)
        addView(seg, FrameLayout.LayoutParams(tw * 3, a.dp(48), Gravity.TOP or Gravity.START).apply { leftMargin = a.dp(16) })
        segProgress(0f)
        applyInsets()
        refresh()
    }

    private fun segProgress(p: Float) {
        for (i in 0..2) {
            val al = max(0f, 1f - abs(p - i))
            scrolls[i].alpha = al
            scrolls[i].translationX = (i - p) * a.dp(36)
            scrolls[i].visibility = if (al < 0.01f) View.INVISIBLE else View.VISIBLE
        }
    }

    fun applyInsets() {
        val t = a.insetT
        (title.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        (seg.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(62)
        head.layoutParams.height = t + a.dp(150)
        for (s in scrolls) s.setPadding(0, t + a.dp(126), 0, 0)
        requestLayout()
    }

    fun refresh() {
        personal(); shared(); activity()
    }

    private fun sec(t: String): TextView {
        val v = a.tv(t, 22f, a.cFg, true)
        v.setPadding(a.dp(4), a.dp(18), 0, a.dp(8))
        return v
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(a)
        c.orientation = LinearLayout.VERTICAL
        c.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(18) }
        return c
    }

    private fun divider(): View {
        val v = View(a)
        v.setBackgroundColor(0x22808080)
        v.layoutParams = LinearLayout.LayoutParams(MP, 1).apply { leftMargin = a.dp(56) }
        return v
    }

    private fun cover(m: Media?, size: Int): ImageView {
        val iv = ImageView(a)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(a.cCard)
        iv.round(a.dpf(14))
        if (m != null) Thumbs.load(a, m, iv)
        iv.layoutParams = LinearLayout.LayoutParams(size, size)
        return iv
    }

    private fun personal() {
        val b = boxes[0]
        b.removeAllViews()
        b.addView(sec("Utilities"))
        val rows = listOf(
            Row("fav", "Favorites", false, false) { Repo.visible().filter { Store.has("fav", it.id) } },
            Row("hid", "Hidden", true, false) { Repo.all.filter { Store.has("hid", it.id) } },
            Row("del", "Recently Deleted", true, true) { Repo.all.filter { Store.has("del", it.id) } },
            Row("cam", "Captured by Me", false, false) { Repo.visible().filter { it.path.contains("Camera", true) || it.bucket.equals("Camera", true) } },
            Row("id", "Identity Documents", false, false) { Repo.visible().filter { Store.has("cat_id", it.id) } },
            Row("rec", "Receipts", false, false) { Repo.visible().filter { Store.has("cat_rec", it.id) } },
            Row("hw", "Handwriting", false, false) { Repo.visible().filter { Store.has("cat_hw", it.id) } },
            Row("ill", "Illustrations", false, false) { Repo.visible().filter { Store.has("cat_ill", it.id) } }
        )
        val card = card()
        rows.forEachIndexed { i, r ->
            val row = LinearLayout(a)
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(a.dp(16), a.dp(14), a.dp(12), a.dp(14))
            val ic = IconView(a, r.kind)
            ic.color = BLUE
            row.addView(ic, LinearLayout.LayoutParams(a.dp(30), a.dp(30)))
            val lb = a.tv(r.label, 17f, a.cFg)
            lb.setPadding(a.dp(10), 0, 0, 0)
            row.addView(lb, LinearLayout.LayoutParams(0, WC, 1f))
            if (r.lock) row.addView(a.tv("\uD83D\uDD12", 15f, a.cSub)) else row.addView(a.tv(r.get().size.toString(), 16f, a.cSub))
            val ch = IconView(a, "chev")
            ch.color = a.cSub
            row.addView(ch, LinearLayout.LayoutParams(a.dp(30), a.dp(30)))
            row.setOnClickListener {
                if (r.lock) a.authThen { a.openCollection(r.label, r.get, r.trash) } else a.openCollection(r.label, r.get, r.trash)
            }
            card.addView(row)
            if (i < rows.lastIndex) card.addView(divider())
        }
        b.addView(card)

        b.addView(sec("Albums"))
        val groups = Repo.visible().groupBy { it.bucket.ifEmpty { "Other" } }.entries.sortedByDescending { it.value.size }
        val cw = (a.resources.displayMetrics.widthPixels - a.dp(32) - a.dp(12)) / 2
        var i = 0
        while (i < groups.size) {
            val line = LinearLayout(a)
            for (k in 0..1) {
                val g = groups.getOrNull(i + k)
                val cell = LinearLayout(a)
                cell.orientation = LinearLayout.VERTICAL
                if (g != null) {
                    cell.addView(cover(g.value.first(), cw))
                    val nm = a.tv(g.key, 15f, a.cFg, true)
                    nm.setPadding(a.dp(4), a.dp(6), 0, 0)
                    nm.maxLines = 1
                    cell.addView(nm)
                    cell.addView(a.tv(g.value.size.toString(), 13f, a.cSub).apply { setPadding(a.dp(4), 0, 0, a.dp(14)) })
                    cell.setOnClickListener { a.openCollection(g.key, { Repo.visible().filter { it.bucket.ifEmpty { "Other" } == g.key } }, false) }
                }
                line.addView(cell, LinearLayout.LayoutParams(cw, WC).apply { if (k == 1) leftMargin = a.dp(12) })
            }
            b.addView(line)
            i += 2
        }
    }

    private fun shared() {
        val b = boxes[1]
        b.removeAllViews()
        b.addView(sec("Shared Albums"))
        val add = a.tv("+  New Shared Album", 17f, BLUE, true)
        add.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(16))
        add.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(18) }
        add.setOnClickListener { newAlbumDialog(null) }
        b.addView(add, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(12) })
        val names = Store.albumNames()
        if (names.isEmpty()) {
            b.addView(a.tv("Belum ada album bersama. Pilih foto di Library, lalu menu \u22EF \u2192 Add to Shared Album.", 14f, a.cSub))
        }
        for (n in names) {
            val ids = Store.albumIds(n)
            val row = LinearLayout(a)
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(a.dp(10), a.dp(10), a.dp(12), a.dp(10))
            row.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(18) }
            val first = Repo.all.firstOrNull { it.id in ids }
            row.addView(cover(first, a.dp(60)))
            val col = LinearLayout(a)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(a.dp(12), 0, 0, 0)
            col.addView(a.tv(n, 17f, a.cFg, true))
            col.addView(a.tv("${ids.size} items", 13f, a.cSub))
            row.addView(col, LinearLayout.LayoutParams(0, WC, 1f))
            val ch = IconView(a, "chev")
            ch.color = a.cSub
            row.addView(ch, LinearLayout.LayoutParams(a.dp(30), a.dp(30)))
            row.setOnClickListener {
                a.openCollection(n, { val s = Store.albumIds(n).toSet(); Repo.visible().filter { it.id in s } }, false)
            }
            b.addView(row, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(10) })
        }
    }

    fun newAlbumDialog(then: ((String) -> Unit)?) {
        val e = EditText(a)
        e.hint = "Nama album"
        e.inputType = InputType.TYPE_CLASS_TEXT
        AlertDialog.Builder(a).setTitle("New Shared Album").setView(e)
            .setPositiveButton("Create") { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty()) {
                    Store.newAlbum(n)
                    refresh()
                    then?.invoke(n)
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private val reacts = listOf("", "\u2764\uFE0F", "\uD83D\uDE2E", "\uD83D\uDE02", "\uD83D\uDC4D")

    private fun activity() {
        val b = boxes[2]
        b.removeAllViews()
        b.addView(sec("Activity"))
        val arr = Store.activity()
        if (arr.length() == 0) b.addView(a.tv("Belum ada aktivitas.", 14f, a.cSub))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val c = LinearLayout(a)
            c.orientation = LinearLayout.VERTICAL
            c.setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(12))
            c.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(18) }
            c.addView(a.tv("You shared ${o.optInt("count")} photos to ${o.optString("album")}", 15f, a.cFg, true))
            c.addView(a.tv(ago(o.optLong("t")), 12f, a.cSub))
            val tr = LinearLayout(a)
            val ids = o.optJSONArray("ids") ?: JSONArray()
            for (k in 0 until ids.length()) {
                val m = Repo.all.firstOrNull { it.id == ids.getLong(k) }
                tr.addView(cover(m, a.dp(96)), LinearLayout.LayoutParams(a.dp(96), a.dp(96)).apply { rightMargin = a.dp(6); topMargin = a.dp(8) })
            }
            c.addView(tr)
            val rc = a.tv(o.optString("react").ifEmpty { "\u263A" }, 24f, a.cSub)
            rc.setPadding(0, a.dp(8), 0, a.dp(4))
            rc.setOnClickListener {
                val nx = reacts[(reacts.indexOf(o.optString("react")) + 1) % reacts.size]
                o.put("react", nx)
                Store.saveActivity(arr)
                rc.text = nx.ifEmpty { "\u263A" }
            }
            c.addView(rc)
            val cm = o.optJSONArray("cm") ?: JSONArray().also { o.put("cm", it) }
            for (k in 0 until cm.length()) c.addView(a.tv("You  " + cm.getString(k), 14f, a.cFg))
            val et = EditText(a)
            et.hint = "Add a comment\u2026"
            et.setHintTextColor(a.cSub)
            et.setTextColor(a.cFg)
            et.textSize = 14f
            et.setSingleLine()
            et.imeOptions = EditorInfo.IME_ACTION_SEND
            et.setOnEditorActionListener { v, _, _ ->
                val s = v.text.toString().trim()
                if (s.isNotEmpty()) {
                    cm.put(s)
                    Store.saveActivity(arr)
                    activity()
                }
                true
            }
            c.addView(et)
            b.addView(c, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(12) })
        }
    }
}
