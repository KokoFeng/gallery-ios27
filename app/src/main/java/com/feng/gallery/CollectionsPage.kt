package com.feng.gallery

import android.app.AlertDialog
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

/** Heuristik kategori media (berdasarkan nama/folder file, tanpa AI). */
object Cat {
    private fun has(m: Media, vararg k: String): Boolean {
        val s = (m.name + "/" + m.path + "/" + m.bucket).lowercase()
        return k.any { s.contains(it) }
    }

    fun shot(m: Media) = has(m, "screenshot")
    fun rec(m: Media) = m.video && has(m, "screenrecord", "screen_record", "screen record", "screen-record", "recorder")
    fun cam(m: Media) = m.path.contains("DCIM/Camera", true) || m.bucket.equals("Camera", true)
    fun timelapse(m: Media) = has(m, "timelapse", "time_lapse", "time-lapse")
    fun selfie(m: Media) = has(m, "selfie", "front")
    fun live(m: Media) = !m.video && has(m, "mvimg", "motionphoto", "_mp.", "motion")
    fun portrait(m: Media) = has(m, "portrait")
    fun animated(m: Media) = m.mime.contains("gif") || m.name.lowercase().endsWith(".gif") || m.mime.contains("webp")
    fun imported(m: Media) = !cam(m) && !shot(m) && !rec(m)
    fun duplicates(l: List<Media>): List<Media> =
        l.groupBy { "${it.size}_${it.w}x${it.h}_${it.dur}" }.values.filter { it.size > 1 }.flatten()
}

class ListScreen(val a: MainActivity, val title: String, val build: (LinearLayout) -> Unit) : FrameLayout(a) {
    private val sv = ScrollView(a)
    private val box = LinearLayout(a)
    private val back = GlassBtn(a, sv, 46, 46, listOf("back"))
    private val ttl = a.tv(title, 17f, a.cFg, true)

    init {
        setBackgroundColor(a.cBg)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(a.dp(16), 0, a.dp(16), a.dp(60))
        sv.addView(box, FrameLayout.LayoutParams(MP, WC))
        sv.isVerticalScrollBarEnabled = false
        sv.clipToPadding = false
        sv.setOnScrollChangeListener { _, _, _, _, _ -> GlassHub.kick(200) }
        addView(sv, FrameLayout.LayoutParams(MP, MP))
        addView(back, back.params(Gravity.TOP or Gravity.START, a.dp(16)))
        back.icons[0].setOnClickListener { a.pop() }
        addView(ttl, FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        applyInsets()
        refresh()
    }

    fun applyInsets() {
        val t = a.insetT
        (back.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(8)
        (ttl.layoutParams as FrameLayout.LayoutParams).topMargin = t + a.dp(20)
        sv.setPadding(0, t + a.dp(70), 0, a.insetB)
    }

    fun refresh() {
        box.removeAllViews()
        build(box)
    }
}

class CollectionsPage(val a: MainActivity) : FrameLayout(a) {
    val stage = FrameLayout(a)
    private val scrolls = Array(3) { ScrollView(a) }
    private val boxes = Array(3) { LinearLayout(a) }
    private val head = View(a)
    private val title = a.tv("Collections", 34f, a.cFg, true)
    private val seg: LiquidTabs
    private var typesOpen = true

    private class UR(val icon: String, val label: String, val lock: Boolean, val trash: Boolean, val get: () -> List<Media>)
    private class Trip(val lo: Long, val hi: Long, val count: Int, val cover: Media)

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

    private fun divider(left: Int = 56): View {
        val v = View(a)
        v.setBackgroundColor(0x22808080)
        v.layoutParams = LinearLayout.LayoutParams(MP, 1).apply { leftMargin = a.dp(left) }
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

    private fun header(t: String, ic: String, click: () -> Unit): View {
        val row = LinearLayout(a)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(a.dp(4), a.dp(16), 0, a.dp(14))
        row.addView(a.tv(t, 22f, a.cFg, true), LinearLayout.LayoutParams(0, WC, 1f))
        val circle = FrameLayout(a)
        circle.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(a.cCard) }
        val iv = IconView(a, ic)
        iv.color = BLUE
        iv.padDp = 11f
        circle.addView(iv, FrameLayout.LayoutParams(MP, MP))
        row.addView(circle, LinearLayout.LayoutParams(a.dp(36), a.dp(36)))
        row.setOnClickListener { click() }
        row.springPress(0.98f)
        return row
    }

    // ---------- Utilities ----------
    private fun utilRows(): List<UR> = listOf(
        UR("heart", "Favorites", false, false) { Repo.visible().filter { Store.has("fav", it.id) } },
        UR("eye.slash", "Hidden", true, false) { Repo.all.filter { Store.has("hid", it.id) } },
        UR("trash", "Recently Deleted", true, true) { Repo.all.filter { Store.has("del", it.id) } },
        UR("camera", "Captured by Me", false, false) { Repo.visible().filter { Cat.cam(it) } },
        UR("person.text.rectangle", "Identity Documents", false, false) { Repo.visible().filter { Store.has("cat_id", it.id) } },
        UR("receipt", "Receipts", false, false) { Repo.visible().filter { Store.has("cat_rec", it.id) } },
        UR("pencil.and.outline", "Handwriting", false, false) { Repo.visible().filter { Store.has("cat_hw", it.id) } },
        UR("scribble.variable", "Illustrations", false, false) { Repo.visible().filter { Store.has("cat_ill", it.id) } },
        UR("viewfinder", "Screenshots", false, false) { Repo.visible().filter { Cat.shot(it) } },
        UR("record.circle", "Screen Recordings", false, false) { Repo.visible().filter { Cat.rec(it) } },
        UR("square.and.arrow.down", "Imports", false, false) { Repo.visible().filter { Cat.imported(it) } },
        UR("plus.square.on.square", "Duplicates", false, false) { Cat.duplicates(Repo.visible()) }
    )

    private fun utilitiesBuild(b: LinearLayout) {
        val card = card()
        val rows = utilRows()
        rows.forEachIndexed { i, r ->
            val row = LinearLayout(a)
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(a.dp(16), a.dp(14), a.dp(14), a.dp(14))
            val ic = IconView(a, r.icon)
            ic.color = a.cFg
            ic.padDp = 4f
            row.addView(ic, LinearLayout.LayoutParams(a.dp(30), a.dp(30)))
            val lb = a.tv(r.label, 17f, a.cFg)
            lb.setPadding(a.dp(12), 0, 0, 0)
            row.addView(lb, LinearLayout.LayoutParams(0, WC, 1f))
            if (r.lock) {
                val lk = IconView(a, "lock.fill")
                lk.color = a.cSub
                lk.padDp = 7f
                row.addView(lk, LinearLayout.LayoutParams(a.dp(28), a.dp(28)))
            } else row.addView(a.tv(r.get().size.toString(), 16f, a.cSub))
            row.springPress(0.98f)
            row.setOnClickListener {
                if (r.lock) a.authThen { a.openCollection(r.label, r.get, r.trash) } else a.openCollection(r.label, r.get, r.trash)
            }
            card.addView(row)
            if (i < rows.lastIndex) card.addView(divider())
        }
        b.addView(card)
    }

    // ---------- Trips ----------
    private fun trips(): List<Trip> {
        val l = Repo.visible().sortedBy { it.date }
        val out = ArrayList<Trip>()
        var cur = ArrayList<Media>()
        fun flush() {
            if (cur.size >= 12 && cur.last().date - cur.first().date >= 86400000L)
                out.add(Trip(cur.first().date, cur.last().date, cur.size, cur[cur.size / 2]))
            cur = ArrayList()
        }
        for (m in l) {
            if (cur.isNotEmpty() && m.date - cur.last().date > 36L * 3600000L) flush()
            cur.add(m)
        }
        flush()
        return out.reversed()
    }

    private fun tripsBuild(b: LinearLayout) {
        val tr = trips()
        if (tr.isEmpty()) b.addView(a.tv("Belum ada perjalanan terdeteksi (butuh minimal 12 foto dalam 2+ hari berurutan).", 14f, a.cSub))
        for (t in tr) {
            val row = LinearLayout(a)
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(a.dp(10), a.dp(10), a.dp(12), a.dp(10))
            row.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(18) }
            row.addView(cover(t.cover, a.dp(70)))
            val col = LinearLayout(a)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(a.dp(12), 0, 0, 0)
            col.addView(a.tv(rangeText(t.lo, t.hi), 17f, a.cFg, true))
            col.addView(a.tv("${t.count} items", 13f, a.cSub))
            row.addView(col, LinearLayout.LayoutParams(0, WC, 1f))
            row.setOnClickListener {
                a.openCollection(rangeText(t.lo, t.hi), { Repo.visible().filter { it.date in t.lo..t.hi } }, false)
            }
            b.addView(row, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(10) })
        }
    }

    // ---------- Personal ----------
    private fun personal() {
        val b = boxes[0]
        b.removeAllViews()
        val vis = Repo.visible()

        b.addView(sec("Albums"))
        val groups = vis.groupBy { it.bucket.ifEmpty { "Other" } }.entries.sortedByDescending { it.value.size }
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
                    cell.springPress(0.96f)
                    cell.setOnClickListener { a.openCollection(g.key, { Repo.visible().filter { it.bucket.ifEmpty { "Other" } == g.key } }, false) }
                }
                line.addView(cell, LinearLayout.LayoutParams(cw, WC).apply { if (k == 1) leftMargin = a.dp(12) })
            }
            b.addView(line)
            i += 2
        }

        b.addView(header("Recent Days", "chevron.right") {
            val lim = System.currentTimeMillis() - 7L * 86400000L
            a.openCollection("Recent Days", { Repo.visible().filter { it.date >= lim } }, false)
        })
        b.addView(divider(4))
        b.addView(header("Pinned", "chevron.right") {
            a.openCollection("Pinned", { Repo.visible().filter { Store.has("pin", it.id) } }, false)
        })
        b.addView(divider(4))
        b.addView(header("Trips", "chevron.right") { a.push(ListScreen(a, "Trips") { tripsBuild(it) }) })
        b.addView(divider(4))
        b.addView(header("Media Types", if (typesOpen) "chevron.down" else "chevron.right") {
            typesOpen = !typesOpen; personal()
        })
        if (typesOpen) {
            val types: List<Triple<String, String, () -> List<Media>>> = listOf(
                Triple("video", "Videos", { Repo.visible().filter { it.video } }),
                Triple("timelapse", "Time-lapse", { Repo.visible().filter { Cat.timelapse(it) } }),
                Triple("person.crop.square", "Selfies", { Repo.visible().filter { Cat.selfie(it) } }),
                Triple("rectangle.dashed", "Screenshots", { Repo.visible().filter { Cat.shot(it) } }),
                Triple("livephoto", "Live Photos", { Repo.visible().filter { Cat.live(it) } }),
                Triple("record.circle", "Screen Recordings", { Repo.visible().filter { Cat.rec(it) } }),
                Triple("camera.macro", "Portrait", { Repo.visible().filter { Cat.portrait(it) } }),
                Triple("play.rectangle", "Animated", { Repo.visible().filter { Cat.animated(it) } })
            )
            val chipW = (a.resources.displayMetrics.widthPixels - a.dp(32) - a.dp(10)) / 2
            var j = 0
            while (j < types.size) {
                val line = LinearLayout(a)
                for (k in 0..1) {
                    val t = types[j + k]
                    val chip = LinearLayout(a)
                    chip.gravity = Gravity.CENTER_VERTICAL
                    chip.setPadding(a.dp(14), 0, a.dp(8), 0)
                    chip.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(14) }
                    val ic = IconView(a, t.first)
                    ic.color = a.cSub
                    ic.padDp = 3f
                    chip.addView(ic, LinearLayout.LayoutParams(a.dp(26), a.dp(26)))
                    val lb = a.tv(t.second, 16f, a.cFg)
                    lb.setPadding(a.dp(10), 0, 0, 0)
                    lb.maxLines = 1
                    chip.addView(lb)
                    chip.setOnClickListener { a.openCollection(t.second, t.third, false) }
                    chip.springPress(0.95f)
                    line.addView(chip, LinearLayout.LayoutParams(chipW, a.dp(52)).apply { if (k == 1) leftMargin = a.dp(10) })
                }
                b.addView(line, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(10) })
                j += 2
            }
        }
        b.addView(divider(4))
        b.addView(header("Utilities", "chevron.right") { a.push(ListScreen(a, "Utilities") { utilitiesBuild(it) }) })
        b.addView(divider(4))
        b.addView(header("Wallpaper Suggestions", "chevron.right") {
            a.openCollection("Wallpaper Suggestions", { Repo.visible().filter { !it.video && it.h > it.w && it.w >= 1000 } }, false)
        })
    }

    // ---------- Shared ----------
    private fun shared() {
        val b = boxes[1]
        b.removeAllViews()
        b.addView(sec("Shared Albums"))
        val add = LinearLayout(a)
        add.gravity = Gravity.CENTER_VERTICAL
        add.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(16))
        add.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(18) }
        val pl = IconView(a, "plus")
        pl.color = BLUE
        pl.padDp = 3f
        add.addView(pl, LinearLayout.LayoutParams(a.dp(24), a.dp(24)))
        add.addView(a.tv("New Shared Album", 17f, BLUE, true).apply { setPadding(a.dp(10), 0, 0, 0) })
        add.springPress(0.98f)
        add.setOnClickListener { showNewSharedAlbum(a, emptyList()) { a.refreshAll() } }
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
            val mo = IconView(a, "ellipsis")
            mo.color = a.cSub
            mo.padDp = 9f
            mo.setOnClickListener { showManageAlbum(a, n) { a.refreshAll() } }
            row.addView(mo, LinearLayout.LayoutParams(a.dp(44), a.dp(44)))
            row.springPress(0.98f)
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
