package com.feng.gallery

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.Interpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.graphics.drawable.Drawable
import kotlin.math.max

/** Pegas ala iOS: [response] (detik) dan [damping] (0..1). durMs = lama animasi sampai tenang. */
class SpringInterpolator(response: Float, private val damping: Float, private val durMs: Long) : Interpolator {
    private val wn = (2.0 * Math.PI / response).toFloat()
    private val wd = wn * Math.sqrt(max(0.0001, 1.0 - damping * damping)).toFloat()

    override fun getInterpolation(f: Float): Float {
        if (f >= 1f) return 1f
        val t = f * durMs / 1000f
        return if (damping >= 1f) {
            (1.0 - Math.exp((-wn * t).toDouble()) * (1.0 + wn * t)).toFloat()
        } else {
            (1.0 - Math.exp((-damping * wn * t).toDouble()) *
                    (Math.cos((wd * t).toDouble()) + (damping * wn / wd) * Math.sin((wd * t).toDouble()))).toFloat()
        }
    }
}

object Spring {
    fun gentle() = SpringInterpolator(0.55f, 0.825f, 520)   // sheet
    fun snappy() = SpringInterpolator(0.30f, 0.80f, 380)    // menu / popover
    fun bouncy() = SpringInterpolator(0.50f, 0.65f, 650)
    fun stiff() = SpringInterpolator(0.25f, 1.0f, 260)      // alert
}

class Sheet(val content: FrameLayout, val dismiss: () -> Unit)

/** Sheet iOS 27: melayang, sudut 34dp, muncul dengan pegas "gentle" 0,5 dtk, tutup 0,3 dtk, bisa ditarik turun. */
fun openSheet(a: MainActivity, hFrac: Float): Sheet {
    val dm = a.resources.displayMetrics
    val layer = FrameLayout(a)
    layer.isClickable = true
    val dim = View(a)
    dim.setBackgroundColor(0x59000000)
    layer.addView(dim, FrameLayout.LayoutParams(MP, MP))
    val rad = a.dpf(34)
    val hh = (dm.heightPixels * hFrac).toInt()
    val sh = FrameLayout(a)
    sh.background = GradientDrawable().apply { setColor(a.cGroupBg); cornerRadius = rad }
    sh.round(rad)
    val lp = FrameLayout.LayoutParams(MP, hh, Gravity.BOTTOM)
    lp.setMargins(a.dp(6), 0, a.dp(6), a.dp(6))
    layer.addView(sh, lp)
    var closed = false
    val holder = arrayOfNulls<() -> Unit>(1)
    val dismiss: () -> Unit = {
        if (!closed) {
            closed = true
            a.sheetStack.remove(holder[0])
            sh.animate().translationY((hh + a.dp(12)).toFloat()).setDuration(300).setInterpolator(AccelerateInterpolator(1.3f)).start()
            dim.animate().alpha(0f).setDuration(300).withEndAction { a.root.removeView(layer) }.start()
        }
    }
    holder[0] = dismiss
    a.sheetStack.add(dismiss)
    dim.setOnClickListener { dismiss() }

    var dragging = false
    var y0 = 0f
    var vt: VelocityTracker? = null
    sh.setOnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = e.y < a.dp(76)
                y0 = e.rawY
                if (dragging) {
                    vt = VelocityTracker.obtain(); vt?.addMovement(e)
                }
                dragging
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) {
                    vt?.addMovement(e)
                    sh.translationY = max(0f, e.rawY - y0)
                    true
                } else false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    vt?.computeCurrentVelocity(1000)
                    val vy = vt?.yVelocity ?: 0f
                    vt?.recycle(); vt = null
                    dragging = false
                    if (sh.translationY > hh * 0.22f || vy > 1400f) dismiss()
                    else sh.animate().translationY(0f).setDuration(420).setInterpolator(Spring.gentle()).start()
                    true
                } else false
            }
            else -> false
        }
    }
    a.root.addView(layer, FrameLayout.LayoutParams(MP, MP))
    dim.alpha = 0f
    dim.animate().alpha(1f).setDuration(280).start()
    sh.translationY = (hh + a.dp(12)).toFloat()
    sh.animate().translationY(0f).setDuration(520).setInterpolator(Spring.gentle()).start()
    return Sheet(sh, dismiss)
}

fun circleBtn(a: MainActivity, icon: String, fill: Int, tint: Int, border: Boolean): FrameLayout {
    val f = FrameLayout(a)
    f.background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        if (border) setStroke(a.dp(1), 0x1F000000)
    }
    val iv = IconView(a, icon)
    iv.color = tint
    iv.padDp = 11f
    f.addView(iv, FrameLayout.LayoutParams(MP, MP))
    f.springPress(0.9f)
    return f
}

fun sheetHeader(a: MainActivity, title: String, left: View?, right: View?): FrameLayout {
    val h = FrameLayout(a)
    val t = a.tv(title, 17f, a.cFg, true)
    h.addView(t, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))
    if (left != null) h.addView(left, FrameLayout.LayoutParams(a.dp(46), a.dp(46), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = a.dp(16) })
    if (right != null) h.addView(right, FrameLayout.LayoutParams(a.dp(46), a.dp(46), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = a.dp(16) })
    return h
}

private fun rowCard(a: MainActivity): LinearLayout {
    val r = LinearLayout(a)
    r.gravity = Gravity.CENTER_VERTICAL
    r.setPadding(a.dp(22), a.dp(14), a.dp(18), a.dp(14))
    r.background = GradientDrawable().apply { setColor(a.cRow); cornerRadius = a.dpf(30) }
    return r
}

private fun foot(a: MainActivity, t: String): TextView {
    val v = a.tv(t, 13f, a.cSub)
    v.setPadding(a.dp(18), a.dp(8), a.dp(18), a.dp(14))
    return v
}

private fun fieldBox(a: MainActivity, hint: String, text: String): EditText {
    val et = EditText(a)
    et.hint = hint
    et.setHintTextColor(a.cSub)
    et.setTextColor(a.cFg)
    et.textSize = 17f
    et.typeface = android.graphics.Typeface.DEFAULT_BOLD
    et.setSingleLine()
    et.inputType = InputType.TYPE_CLASS_TEXT
    et.setText(text)
    et.setPadding(a.dp(22), 0, a.dp(22), 0)
    et.background = GradientDrawable().apply { setColor(a.cRow); cornerRadius = a.dpf(30) }
    return et
}

private fun coverBox(a: MainActivity, m: Media?): ImageView {
    val iv = ImageView(a)
    iv.scaleType = ImageView.ScaleType.CENTER_CROP
    iv.setBackgroundColor(a.cRow)
    iv.round(a.dpf(30))
    if (m != null) Thumbs.loadBig(a, m, iv)
    return iv
}

// ---------------------------------------------------------------- New Shared Album
fun showNewSharedAlbum(a: MainActivity, items: List<Media>, done: (String) -> Unit) {
    val sh = openSheet(a, 0.93f)
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(40))
    val sv = ScrollView(a)
    sv.isVerticalScrollBarEnabled = false
    sv.addView(col, FrameLayout.LayoutParams(MP, WC))
    sh.content.addView(sv, FrameLayout.LayoutParams(MP, MP).apply { topMargin = a.dp(64) })
    val x = circleBtn(a, "xmark", a.cRow, a.cFg, true)
    val ok = circleBtn(a, "checkmark", BLUE, Color.WHITE, false)
    sh.content.addView(sheetHeader(a, "New Shared Album", x, ok), FrameLayout.LayoutParams(MP, a.dp(64), Gravity.TOP))
    x.setOnClickListener { sh.dismiss() }

    val sz = (a.resources.displayMetrics.widthPixels * 0.41f).toInt()
    col.addView(coverBox(a, items.firstOrNull()), LinearLayout.LayoutParams(sz, sz).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = a.dp(10) })
    if (items.isNotEmpty()) {
        val pill = a.tv(if (items.size == 1) "1 Photo" else "${items.size} Photos", 14f, BLUE, true)
        pill.setPadding(a.dp(16), a.dp(7), a.dp(16), a.dp(7))
        pill.background = GradientDrawable().apply { setColor(if (a.isDark) 0xFF2C2C2E.toInt() else 0xFFE5E5EA.toInt()); cornerRadius = a.dpf(20) }
        col.addView(pill, LinearLayout.LayoutParams(WC, WC).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = a.dp(14); bottomMargin = a.dp(22) })
    }
    val et = fieldBox(a, "Album Name", "")
    col.addView(et, LinearLayout.LayoutParams(MP, a.dp(58)).apply { bottomMargin = a.dp(12) })

    val so = rowCard(a)
    val sc = LinearLayout(a)
    sc.orientation = LinearLayout.VERTICAL
    sc.addView(a.tv("Sharing Options", 17f, a.cFg))
    sc.addView(a.tv("Saved on this device", 17f, a.cSub))
    so.addView(sc, LinearLayout.LayoutParams(0, WC, 1f))
    val ch = IconView(a, "chevron.right")
    ch.color = a.cSub
    ch.padDp = 8f
    so.addView(ch, LinearLayout.LayoutParams(a.dp(28), a.dp(28)))
    so.springPress(0.98f)
    so.setOnClickListener { a.toast("Album bersama hanya tersimpan di perangkat ini") }
    col.addView(so, LinearLayout.LayoutParams(MP, WC))
    col.addView(foot(a, "Shared albums are stored on this device only. No cloud storage is used."))

    val tr = rowCard(a)
    tr.addView(a.tv("Make Album Temporary", 17f, a.cFg), LinearLayout.LayoutParams(0, WC, 1f))
    val sw = Switch(a)
    tr.addView(sw)
    col.addView(tr, LinearLayout.LayoutParams(MP, a.dp(62)))
    col.addView(foot(a, "Allow this album to expire. After 30 days, the album is removed. Photos stay in your library."))

    ok.setOnClickListener {
        val n = et.text.toString().trim().ifEmpty { "Untitled Album" }
        Store.newAlbum(n)
        if (items.isNotEmpty()) Store.addToAlbum(n, items.map { it.id })
        if (sw.isChecked) Store.put("exp_$n", (System.currentTimeMillis() + 30L * 86400000L).toString())
        sh.dismiss()
        done(n)
    }
}

// ---------------------------------------------------------------- Manage Shared Album
fun showManageAlbum(a: MainActivity, name: String, done: () -> Unit) {
    val sh = openSheet(a, 0.93f)
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(40))
    val sv = ScrollView(a)
    sv.isVerticalScrollBarEnabled = false
    sv.addView(col, FrameLayout.LayoutParams(MP, WC))
    sh.content.addView(sv, FrameLayout.LayoutParams(MP, MP).apply { topMargin = a.dp(64) })
    val ok = circleBtn(a, "checkmark", BLUE, Color.WHITE, false)
    sh.content.addView(sheetHeader(a, "Manage Shared Album", null, ok), FrameLayout.LayoutParams(MP, a.dp(64), Gravity.TOP))

    val ids = Store.albumIds(name).toSet()
    val first = Repo.all.firstOrNull { it.id in ids }
    val sz = (a.resources.displayMetrics.widthPixels * 0.41f).toInt()
    val cf = FrameLayout(a)
    cf.addView(coverBox(a, first), FrameLayout.LayoutParams(sz, sz))
    val badge = FrameLayout(a)
    badge.background = GradientDrawable().apply { setColor(BLUE); cornerRadius = a.dpf(10) }
    val bi = IconView(a, "photo")
    bi.color = Color.WHITE
    bi.padDp = 6f
    badge.addView(bi, FrameLayout.LayoutParams(MP, MP))
    cf.addView(badge, FrameLayout.LayoutParams(a.dp(34), a.dp(34), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, a.dp(8), a.dp(8)) })
    col.addView(cf, LinearLayout.LayoutParams(sz, sz).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = a.dp(10); bottomMargin = a.dp(22) })

    val nameBox = FrameLayout(a)
    val et = fieldBox(a, "Album Name", name)
    nameBox.addView(et, FrameLayout.LayoutParams(MP, a.dp(58)))
    val clr = IconView(a, "xmark.circle.fill")
    clr.color = a.cSub
    clr.padDp = 14f
    clr.setOnClickListener { et.setText("") }
    nameBox.addView(clr, FrameLayout.LayoutParams(a.dp(52), a.dp(58), Gravity.END))
    col.addView(nameBox, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(14) })

    col.addView(a.tv("1 Participant", 17f, a.cSub, true).apply { setPadding(a.dp(18), 0, 0, a.dp(8)) })
    val card = LinearLayout(a)
    card.orientation = LinearLayout.VERTICAL
    card.background = GradientDrawable().apply { setColor(a.cRow); cornerRadius = a.dpf(30) }
    val me = LinearLayout(a)
    me.gravity = Gravity.CENTER_VERTICAL
    me.setPadding(a.dp(18), a.dp(12), a.dp(16), a.dp(12))
    val av = a.tv("Y", 20f, Color.WHITE, true)
    av.gravity = Gravity.CENTER
    av.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF8E8E93.toInt()) }
    me.addView(av, LinearLayout.LayoutParams(a.dp(52), a.dp(52)))
    val mc = LinearLayout(a)
    mc.orientation = LinearLayout.VERTICAL
    mc.setPadding(a.dp(14), 0, 0, 0)
    mc.addView(a.tv("You", 17f, a.cFg))
    mc.addView(a.tv("Owner", 14f, a.cSub))
    me.addView(mc, LinearLayout.LayoutParams(0, WC, 1f))
    card.addView(me)
    val dv = View(a)
    dv.setBackgroundColor(0x22808080)
    card.addView(dv, LinearLayout.LayoutParams(MP, 1).apply { leftMargin = a.dp(18) })
    val inv = LinearLayout(a)
    inv.gravity = Gravity.CENTER_VERTICAL
    inv.setPadding(a.dp(18), a.dp(12), a.dp(16), a.dp(12))
    val pl = FrameLayout(a)
    pl.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (a.isDark) 0xFF3A3A3C.toInt() else 0xFFE5E5EA.toInt()) }
    val pi = IconView(a, "plus")
    pi.color = BLUE
    pi.padDp = 14f
    pl.addView(pi, FrameLayout.LayoutParams(MP, MP))
    inv.addView(pl, LinearLayout.LayoutParams(a.dp(52), a.dp(52)))
    inv.addView(a.tv("Invite Participants", 17f, BLUE).apply { setPadding(a.dp(14), 0, 0, 0) })
    inv.springPress(0.98f)
    inv.setOnClickListener {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Lihat album \u201C$name\u201D di Photos.")
        a.startActivity(Intent.createChooser(i, null))
    }
    card.addView(inv)
    col.addView(card, LinearLayout.LayoutParams(MP, WC))
    col.addView(foot(a, "Album bersama disimpan di perangkat ini. Undangan dikirim sebagai pesan teks."))

    val del = rowCard(a)
    del.addView(a.tv("Delete Shared Album", 17f, 0xFFFF3B30.toInt()))
    del.springPress(0.98f)
    del.setOnClickListener {
        showActionSheet(a, "Album \u201C$name\u201D akan dihapus. Foto tetap ada di Library.", "Delete Album") {
            Store.deleteAlbum(name); sh.dismiss(); done()
        }
    }
    col.addView(del, LinearLayout.LayoutParams(MP, WC).apply { topMargin = a.dp(4) })

    ok.setOnClickListener {
        Store.renameAlbum(name, et.text.toString().trim())
        sh.dismiss()
        done()
    }
}

// ---------------------------------------------------------------- Album picker
fun showAlbumPicker(a: MainActivity, items: List<Media>, done: () -> Unit) {
    val sh = openSheet(a, 0.62f)
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(a.dp(16), a.dp(4), a.dp(16), a.dp(30))
    val sv = ScrollView(a)
    sv.isVerticalScrollBarEnabled = false
    sv.addView(col, FrameLayout.LayoutParams(MP, WC))
    sh.content.addView(sv, FrameLayout.LayoutParams(MP, MP).apply { topMargin = a.dp(64) })
    val x = circleBtn(a, "xmark", a.cRow, a.cFg, true)
    sh.content.addView(sheetHeader(a, "Add to Shared Album", x, null), FrameLayout.LayoutParams(MP, a.dp(64), Gravity.TOP))
    x.setOnClickListener { sh.dismiss() }
    val add = rowCard(a)
    val pi = IconView(a, "plus")
    pi.color = BLUE
    pi.padDp = 3f
    add.addView(pi, LinearLayout.LayoutParams(a.dp(26), a.dp(26)))
    add.addView(a.tv("New Shared Album", 17f, BLUE, true).apply { setPadding(a.dp(12), 0, 0, 0) })
    add.springPress(0.98f)
    add.setOnClickListener {
        sh.dismiss()
        showNewSharedAlbum(a, items) { done(); a.refreshAll() }
    }
    col.addView(add, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(10) })
    for (n in Store.albumNames()) {
        val ids = Store.albumIds(n).toSet()
        val row = rowCard(a)
        row.setPadding(a.dp(12), a.dp(10), a.dp(18), a.dp(10))
        val cv = coverBox(a, Repo.all.firstOrNull { it.id in ids })
        cv.round(a.dpf(14))
        row.addView(cv, LinearLayout.LayoutParams(a.dp(54), a.dp(54)))
        val tc = LinearLayout(a)
        tc.orientation = LinearLayout.VERTICAL
        tc.setPadding(a.dp(14), 0, 0, 0)
        tc.addView(a.tv(n, 17f, a.cFg, true))
        tc.addView(a.tv("${ids.size} items", 13f, a.cSub))
        row.addView(tc, LinearLayout.LayoutParams(0, WC, 1f))
        row.springPress(0.98f)
        row.setOnClickListener {
            Store.addToAlbum(n, items.map { it.id })
            a.toast("Ditambahkan ke $n")
            sh.dismiss(); done(); a.refreshAll()
        }
        col.addView(row, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = a.dp(10) })
    }
}

// ---------------------------------------------------------------- Share sheet
fun showShareSheet(a: MainActivity, list: List<Media>) {
    if (list.isEmpty()) return
    val sh = openSheet(a, 0.9f)
    val sel = LinkedHashSet<Long>()
    list.forEach { sel.add(it.id) }
    fun chosen() = list.filter { sel.contains(it.id) }
    val sv = ScrollView(a)
    sv.isVerticalScrollBarEnabled = false
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(0, 0, 0, a.dp(30))
    sv.addView(col, FrameLayout.LayoutParams(MP, WC))
    sh.content.addView(sv, FrameLayout.LayoutParams(MP, MP))

    // header: thumb + judul + X
    val head = LinearLayout(a)
    head.gravity = Gravity.CENTER_VERTICAL
    head.setPadding(a.dp(18), a.dp(18), a.dp(16), a.dp(10))
    val th = ImageView(a)
    th.scaleType = ImageView.ScaleType.CENTER_CROP
    th.round(a.dpf(16))
    Thumbs.load(a, list[0], th)
    head.addView(th, LinearLayout.LayoutParams(a.dp(60), a.dp(60)))
    val tc = LinearLayout(a)
    tc.orientation = LinearLayout.VERTICAL
    tc.setPadding(a.dp(14), 0, 0, 0)
    val title = a.tv("", 17f, a.cFg, true)
    val sub = a.tv("", 14f, a.cSub)
    tc.addView(title)
    tc.addView(sub)
    head.addView(tc, LinearLayout.LayoutParams(0, WC, 1f))
    val x = circleBtn(a, "xmark", a.cRow, a.cFg, true)
    x.setOnClickListener { sh.dismiss() }
    head.addView(x, LinearLayout.LayoutParams(a.dp(44), a.dp(44)))
    col.addView(head)
    fun refreshHead() {
        val c = chosen()
        title.text = if (c.size == 1) "1 Photo Selected" else "${c.size} Photos Selected"
        val mb = c.sumOf { it.size } / 1048576.0
        sub.text = String.format("%.1f MB", mb)
    }
    refreshHead()

    // carousel foto
    val hs = HorizontalScrollView(a)
    hs.isHorizontalScrollBarEnabled = false
    val row = LinearLayout(a)
    row.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6))
    val dm = a.resources.displayMetrics
    val cw = (dm.widthPixels * 0.74f).toInt()
    val chh = Math.min((dm.heightPixels * 0.36f).toInt(), (cw * 1.15f).toInt())
    for (m in list) {
        val f = FrameLayout(a)
        val iv = ImageView(a)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setBackgroundColor(a.cRow)
        Thumbs.loadBig(a, m, iv)
        f.addView(iv, FrameLayout.LayoutParams(MP, MP))
        val ck = Check(a)
        ck.on = true
        f.addView(ck, FrameLayout.LayoutParams(a.dp(30), a.dp(30), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, a.dp(10), a.dp(10)) })
        f.round(a.dpf(26))
        f.setOnClickListener {
            if (sel.contains(m.id) && sel.size > 1) {
                sel.remove(m.id); ck.on = false
            } else if (!sel.contains(m.id)) {
                sel.add(m.id); ck.on = true
            }
            refreshHead()
        }
        f.springPress(0.97f)
        row.addView(f, LinearLayout.LayoutParams(cw, chh).apply { rightMargin = a.dp(10) })
    }
    hs.addView(row)
    col.addView(hs, LinearLayout.LayoutParams(MP, WC))

    // baris aplikasi
    fun send(ri: ResolveInfo?) {
        val l = chosen()
        val i = if (l.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, l[0].uri)
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l.map { it.uri }))
        i.type = if (l.all { !it.video }) "image/*" else "*/*"
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Store.pushRecent("rs", l.map { it.id })
        try {
            if (ri != null) {
                i.setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                a.startActivity(i)
            } else a.startActivity(Intent.createChooser(i, null))
        } catch (e: Exception) {
            a.toast("Tidak bisa membuka aplikasi tujuan")
        }
    }

    fun tile(icon: Drawable?, sfIcon: String?, label: String, click: () -> Unit): View {
        val t = LinearLayout(a)
        t.orientation = LinearLayout.VERTICAL
        t.gravity = Gravity.CENTER_HORIZONTAL
        t.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(6))
        if (icon != null) {
            val iv = ImageView(a)
            iv.setImageDrawable(icon)
            iv.round(a.dpf(14))
            t.addView(iv, LinearLayout.LayoutParams(a.dp(58), a.dp(58)))
        } else {
            val c = FrameLayout(a)
            c.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (a.isDark) 0xFF2C2C2E.toInt() else 0xFFE9E9EE.toInt()) }
            val iv = IconView(a, sfIcon ?: "ellipsis")
            iv.color = a.cFg
            iv.padDp = 15f
            c.addView(iv, FrameLayout.LayoutParams(MP, MP))
            t.addView(c, LinearLayout.LayoutParams(a.dp(58), a.dp(58)))
        }
        val lb = a.tv(label, 12f, a.cFg)
        lb.gravity = Gravity.CENTER
        lb.maxLines = 2
        lb.setPadding(0, a.dp(6), 0, 0)
        t.addView(lb, LinearLayout.LayoutParams(a.dp(70), WC))
        t.springPress(0.92f)
        t.setOnClickListener { click() }
        return t
    }

    val pm = a.packageManager
    val apps: List<ResolveInfo> = try {
        pm.queryIntentActivities(Intent(Intent.ACTION_SEND).setType("image/*"), 0).filter { it.activityInfo.packageName != a.packageName }.take(14)
    } catch (e: Exception) {
        emptyList()
    }
    val ah = HorizontalScrollView(a)
    ah.isHorizontalScrollBarEnabled = false
    val ar = LinearLayout(a)
    ar.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8))
    for (ri in apps) ar.addView(tile(ri.loadIcon(pm), null, ri.loadLabel(pm).toString()) { send(ri) })
    ar.addView(tile(null, "ellipsis", "More") { send(null) })
    ah.addView(ar)
    col.addView(ah, LinearLayout.LayoutParams(MP, WC).apply { topMargin = a.dp(6) })

    val dv = View(a)
    dv.setBackgroundColor(0x22808080)
    col.addView(dv, LinearLayout.LayoutParams(MP, 1).apply { setMargins(a.dp(18), a.dp(6), a.dp(18), a.dp(6)) })

    // baris aksi
    val xh = HorizontalScrollView(a)
    xh.isHorizontalScrollBarEnabled = false
    val xr = LinearLayout(a)
    xr.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8))
    xr.addView(tile(null, "document.on.document", "Copy Photos") {
        val l = chosen()
        val cm = a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val cd = ClipData.newUri(a.contentResolver, "media", l[0].uri)
        for (k in 1 until l.size) cd.addItem(ClipData.Item(l[k].uri))
        cm.setPrimaryClip(cd)
        a.toast("Disalin")
        sh.dismiss()
    })
    xr.addView(tile(null, "person.2", "Add to Shared Album") {
        val l = chosen()
        sh.dismiss()
        showAlbumPicker(a, l) { }
    })
    xr.addView(tile(null, "plus.square.on.square", "Duplicate") {
        val l = chosen()
        Thread {
            var ok = 0
            for (m in l) if (Repo.duplicate(a, m)) ok++
            Thumbs.h.post { a.toast("$ok diduplikasi"); a.reload() }
        }.start()
        sh.dismiss()
    })
    xr.addView(tile(null, "heart", "Favorite") {
        chosen().forEach { if (!Store.has("fav", it.id)) Store.toggle("fav", it.id) }
        a.refreshAll(); sh.dismiss()
    })
    xr.addView(tile(null, "eye.slash", "Hide") {
        Store.add("hid", chosen().map { it.id }); a.refreshAll(); sh.dismiss()
    })
    xh.addView(xr)
    col.addView(xh, LinearLayout.LayoutParams(MP, WC))
}

// ---------------------------------------------------------------- Alert kaca
class AlertBtn(val label: String, val bold: Boolean = false, val danger: Boolean = false, val act: () -> Unit = {})

fun showAlert(a: MainActivity, title: String, message: String, btns: List<AlertBtn>, withIcon: Boolean = false) {
    val layer = FrameLayout(a)
    layer.isClickable = true
    val dim = View(a)
    dim.setBackgroundColor(0x4D000000)
    layer.addView(dim, FrameLayout.LayoutParams(MP, MP))
    val card = GlassFrame(a)
    card.glass.radius = a.dpf(34)
    card.glass.tint = if (a.isDark) 0xEB1C1C1E.toInt() else 0xEBF6F6F8.toInt()
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(a.dp(20), a.dp(20), a.dp(20), a.dp(16))
    col.elevation = a.dpf(12)
    if (withIcon) {
        val ic = ImageView(a)
        ic.setImageDrawable(a.packageManager.getApplicationIcon(a.packageName))
        col.addView(ic, LinearLayout.LayoutParams(a.dp(52), a.dp(52)).apply { bottomMargin = a.dp(12) })
    }
    col.addView(a.tv(title, 17f, a.cFg, true))
    col.addView(a.tv(message, 14f, a.cSub).apply { setPadding(0, a.dp(6), 0, a.dp(16)) })
    var closed = false
    val holder = arrayOfNulls<() -> Unit>(1)
    val dismiss: () -> Unit = {
        if (!closed) {
            closed = true
            a.sheetStack.remove(holder[0])
            card.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(180).start()
            layer.animate().alpha(0f).setDuration(200).withEndAction { a.root.removeView(layer) }.start()
        }
    }
    holder[0] = dismiss
    a.sheetStack.add(dismiss)
    val horizontal = btns.size <= 2
    val br = LinearLayout(a)
    br.orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
    for ((i, b) in btns.withIndex()) {
        val t = a.tv(b.label, 16f, if (b.danger) 0xFFFF3B30.toInt() else if (b.bold) BLUE else a.cFg, b.bold)
        t.gravity = Gravity.CENTER
        t.background = GradientDrawable().apply { setColor(if (a.isDark) 0x33FFFFFF else 0x14000000); cornerRadius = a.dpf(24) }
        t.springPress(0.95f)
        t.setOnClickListener { dismiss(); b.act() }
        val lp = if (horizontal) LinearLayout.LayoutParams(0, a.dp(48), 1f) else LinearLayout.LayoutParams(MP, a.dp(48))
        if (i > 0) {
            if (horizontal) lp.leftMargin = a.dp(8) else lp.topMargin = a.dp(8)
        }
        br.addView(t, lp)
    }
    col.addView(br)
    card.addView(col, FrameLayout.LayoutParams(MP, WC))
    layer.addView(card, FrameLayout.LayoutParams((a.resources.displayMetrics.widthPixels * 0.76f).toInt(), WC, Gravity.CENTER))
    a.root.addView(layer, FrameLayout.LayoutParams(MP, MP))
    dim.alpha = 0f
    dim.animate().alpha(1f).setDuration(200).start()
    card.alpha = 0f
    card.scaleX = 0.88f; card.scaleY = 0.88f
    card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(Spring.stiff()).start()
    GlassHub.kick(400)
}

// ---------------------------------------------------------------- Action sheet (hapus permanen)
fun showActionSheet(a: MainActivity, message: String, destructive: String, onConfirm: () -> Unit) {
    val layer = FrameLayout(a)
    layer.isClickable = true
    val dim = View(a)
    dim.setBackgroundColor(0x59000000)
    layer.addView(dim, FrameLayout.LayoutParams(MP, MP))
    val box = LinearLayout(a)
    box.orientation = LinearLayout.VERTICAL
    val c1 = GlassFrame(a)
    c1.glass.radius = a.dpf(26)
    c1.glass.tint = if (a.isDark) 0xF01C1C1E.toInt() else 0xF0F4F4F6.toInt()
    val c1c = LinearLayout(a)
    c1c.orientation = LinearLayout.VERTICAL
    c1c.elevation = a.dpf(12)
    val msg = a.tv(message, 13f, a.cSub)
    msg.gravity = Gravity.CENTER
    msg.setPadding(a.dp(20), a.dp(16), a.dp(20), a.dp(16))
    c1c.addView(msg)
    val ln = View(a)
    ln.setBackgroundColor(0x33808080)
    c1c.addView(ln, LinearLayout.LayoutParams(MP, 1))
    val del = a.tv(destructive, 20f, 0xFFFF3B30.toInt())
    del.gravity = Gravity.CENTER
    del.springPress(0.98f)
    c1c.addView(del, LinearLayout.LayoutParams(MP, a.dp(58)))
    c1.addView(c1c, FrameLayout.LayoutParams(MP, WC))
    box.addView(c1, LinearLayout.LayoutParams(MP, WC))
    val cancel = a.tv("Cancel", 20f, BLUE, true)
    cancel.gravity = Gravity.CENTER
    cancel.background = GradientDrawable().apply { setColor(a.cRow); cornerRadius = a.dpf(26) }
    cancel.springPress(0.98f)
    box.addView(cancel, LinearLayout.LayoutParams(MP, a.dp(58)).apply { topMargin = a.dp(8) })
    layer.addView(box, FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM).apply { setMargins(a.dp(10), 0, a.dp(10), a.insetB + a.dp(10)) })
    var closed = false
    val holder = arrayOfNulls<() -> Unit>(1)
    val dismiss: () -> Unit = {
        if (!closed) {
            closed = true
            a.sheetStack.remove(holder[0])
            box.animate().translationY((box.height + a.dp(30)).toFloat()).setDuration(260).setInterpolator(AccelerateInterpolator(1.3f)).start()
            dim.animate().alpha(0f).setDuration(260).withEndAction { a.root.removeView(layer) }.start()
        }
    }
    holder[0] = dismiss
    a.sheetStack.add(dismiss)
    dim.setOnClickListener { dismiss() }
    cancel.setOnClickListener { dismiss() }
    del.setOnClickListener { dismiss(); onConfirm() }
    a.root.addView(layer, FrameLayout.LayoutParams(MP, MP))
    dim.alpha = 0f
    dim.animate().alpha(1f).setDuration(240).start()
    box.visibility = View.INVISIBLE
    box.post {
        box.visibility = View.VISIBLE
        box.translationY = (box.height + a.dp(30)).toFloat()
        box.animate().translationY(0f).setDuration(480).setInterpolator(Spring.gentle()).start()
    }
}

// ---------------------------------------------------------------- Popup hapus (liquid glass clear, dekat tombol trash)
fun showDeletePopup(a: MainActivity, stage: View, anchor: View, message: String, label: String, onConfirm: () -> Unit) {
    val layer = FrameLayout(a)
    layer.isClickable = true
    val dim = View(a)
    dim.setBackgroundColor(0x24000000)
    layer.addView(dim, FrameLayout.LayoutParams(MP, MP))
    val card = GlassFrame(a)
    card.glass.source = stage
    card.glass.radius = a.dpf(36)
    card.glass.tint = glassPanelTint(a)
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(a.dp(22), a.dp(22), a.dp(22), a.dp(18))
    col.elevation = a.dpf(12)
    col.addView(a.tv(message, 16f, a.cFg))
    val btn = a.tv(label, 17f, 0xFFFF3B30.toInt(), true)
    btn.gravity = Gravity.CENTER
    btn.background = GradientDrawable().apply { setColor(if (a.isDark) 0x33FFFFFF else 0x1F000000); cornerRadius = a.dpf(26) }
    btn.springPress(0.96f)
    col.addView(btn, LinearLayout.LayoutParams(MP, a.dp(52)).apply { topMargin = a.dp(18) })
    card.addView(col, FrameLayout.LayoutParams(MP, WC))
    val loc = IntArray(2)
    val rl = IntArray(2)
    anchor.getLocationInWindow(loc)
    a.root.getLocationInWindow(rl)
    val rightGap = Math.max(a.dp(12), a.root.width - (loc[0] - rl[0] + anchor.width))
    val bottomGap = Math.max(a.dp(12), a.root.height - (loc[1] - rl[1]) + a.dp(12))
    layer.addView(card, FrameLayout.LayoutParams(a.dp(268), WC, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, rightGap, bottomGap) })
    var closed = false
    val holder = arrayOfNulls<() -> Unit>(1)
    val dismiss: () -> Unit = {
        if (!closed) {
            closed = true
            a.sheetStack.remove(holder[0])
            card.animate().alpha(0f).scaleX(0.5f).scaleY(0.5f).setDuration(200).start()
            layer.animate().alpha(0f).setDuration(220).withEndAction { a.root.removeView(layer) }.start()
        }
    }
    holder[0] = dismiss
    a.sheetStack.add(dismiss)
    layer.setOnClickListener { dismiss() }
    btn.setOnClickListener { dismiss(); onConfirm() }
    a.root.addView(layer, FrameLayout.LayoutParams(MP, MP))
    card.post {
        card.pivotX = card.width * 0.85f
        card.pivotY = card.height.toFloat()
        card.scaleX = 0.25f; card.scaleY = 0.25f; card.alpha = 0f
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380).setInterpolator(Spring.snappy()).start()
        GlassHub.kick(600)
    }
    dim.alpha = 0f
    dim.animate().alpha(1f).setDuration(220).start()
}


/** Sheet "Saved to Photos" ala iOS (X abu di kanan atas, gambar, judul, tombol biru "Go to Photos"). */
fun showSavedSheet(a: MainActivity, bmp: Bitmap?, onGo: () -> Unit) {
    val sh = openSheet(a, 0.52f)
    val root = FrameLayout(a)
    sh.content.addView(root, FrameLayout.LayoutParams(MP, MP))
    val x = circleBtn(a, "xmark", a.cGroupBg, a.cFg, false)
    root.addView(x, FrameLayout.LayoutParams(a.dp(44), a.dp(44), Gravity.TOP or Gravity.END).apply { setMargins(0, a.dp(16), a.dp(16), 0) })
    x.setOnClickListener { sh.dismiss() }
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.gravity = Gravity.CENTER_HORIZONTAL
    if (bmp != null) {
        val iv = ImageView(a)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.setImageBitmap(bmp)
        iv.round(a.dpf(22))
        val w = a.dp(112)
        val h = (w * bmp.height.toFloat() / bmp.width).toInt().coerceIn(a.dp(100), a.dp(170))
        col.addView(iv, LinearLayout.LayoutParams(w, h))
        iv.scaleX = 0.6f
        iv.scaleY = 0.6f
        iv.alpha = 0f
        iv.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(160).setDuration(520).setInterpolator(Spring.gentle()).start()
    }
    col.addView(a.tv("Saved to Photos", 25f, a.cFg, true).apply { setPadding(0, a.dp(18), 0, a.dp(6)) })
    col.addView(a.tv("Your edited photo was added to the Library.", 14f, a.cSub))
    root.addView(col, FrameLayout.LayoutParams(MP, MP).apply { topMargin = a.dp(70); bottomMargin = a.dp(92) })
    val go = a.tv("Go to Photos", 17f, Color.WHITE, true)
    go.gravity = Gravity.CENTER
    go.background = GradientDrawable().apply { setColor(BLUE); cornerRadius = a.dpf(26) }
    go.springPress(0.97f)
    go.setOnClickListener { sh.dismiss(); onGo() }
    root.addView(go, FrameLayout.LayoutParams(MP, a.dp(52), Gravity.BOTTOM).apply { setMargins(a.dp(18), 0, a.dp(18), a.dp(18)) })
}

// ---------------------------------------------------------------- Alert dengan kolom input (ala iOS)
fun showInputAlert(
    a: MainActivity, title: String, message: String, hint: String, initial: String,
    number: Boolean, okLabel: String, onOk: (String) -> Unit
) {
    val layer = FrameLayout(a)
    layer.isClickable = true
    val dim = View(a)
    dim.setBackgroundColor(0x4D000000)
    layer.addView(dim, FrameLayout.LayoutParams(MP, MP))
    val card = GlassFrame(a)
    card.glass.radius = a.dpf(34)
    card.glass.tint = if (a.isDark) 0xEB1C1C1E.toInt() else 0xEBF6F6F8.toInt()
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(a.dp(20), a.dp(22), a.dp(20), a.dp(16))
    col.elevation = a.dpf(12)
    val t = a.tv(title, 17f, a.cFg, true)
    t.gravity = Gravity.CENTER
    col.addView(t, LinearLayout.LayoutParams(MP, WC))
    val m = a.tv(message, 14f, a.cSub)
    m.gravity = Gravity.CENTER
    m.setPadding(0, a.dp(6), 0, a.dp(14))
    col.addView(m, LinearLayout.LayoutParams(MP, WC))
    val et = EditText(a)
    et.hint = hint
    et.setHintTextColor(a.cSub)
    et.setTextColor(a.cFg)
    et.textSize = 17f
    et.setSingleLine()
    et.inputType = if (number) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    et.setText(initial)
    et.setSelection(et.text.length)
    et.gravity = Gravity.CENTER_VERTICAL
    et.setPadding(a.dp(16), 0, a.dp(16), 0)
    et.background = GradientDrawable().apply {
        setColor(if (a.isDark) 0x33FFFFFF else 0x14000000)
        cornerRadius = a.dpf(22)
    }
    try {
        et.textCursorDrawable = GradientDrawable().apply { setColor(BLUE); setSize(a.dp(2), a.dp(22)) }
    } catch (e: Throwable) {
    }
    col.addView(et, LinearLayout.LayoutParams(MP, a.dp(46)).apply { bottomMargin = a.dp(16) })

    var closed = false
    val holder = arrayOfNulls<() -> Unit>(1)
    val imm = a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
    val dismiss: () -> Unit = {
        if (!closed) {
            closed = true
            a.sheetStack.remove(holder[0])
            imm.hideSoftInputFromWindow(et.windowToken, 0)
            card.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(180).start()
            layer.animate().alpha(0f).setDuration(200).withEndAction { a.root.removeView(layer) }.start()
        }
    }
    holder[0] = dismiss
    a.sheetStack.add(dismiss)

    val br = LinearLayout(a)
    fun btn(label: String, bold: Boolean, act: () -> Unit): TextView {
        val b = a.tv(label, 16f, if (bold) BLUE else a.cFg, bold)
        b.gravity = Gravity.CENTER
        b.background = GradientDrawable().apply { setColor(if (a.isDark) 0x33FFFFFF else 0x14000000); cornerRadius = a.dpf(24) }
        b.springPress(0.95f)
        b.setOnClickListener { act() }
        return b
    }
    br.addView(btn("Cancel", false) { dismiss() }, LinearLayout.LayoutParams(0, a.dp(48), 1f))
    br.addView(btn(okLabel, true) { val v = et.text.toString(); dismiss(); onOk(v) }, LinearLayout.LayoutParams(0, a.dp(48), 1f).apply { leftMargin = a.dp(8) })
    col.addView(br, LinearLayout.LayoutParams(MP, WC))
    card.addView(col, FrameLayout.LayoutParams(MP, WC))
    layer.addView(card, FrameLayout.LayoutParams((a.resources.displayMetrics.widthPixels * 0.78f).toInt(), WC, Gravity.CENTER))
    a.root.addView(layer, FrameLayout.LayoutParams(MP, MP))
    dim.alpha = 0f
    dim.animate().alpha(1f).setDuration(200).start()
    card.alpha = 0f
    card.scaleX = 0.88f; card.scaleY = 0.88f
    card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(Spring.stiff()).start()
    GlassHub.kick(400)
    et.requestFocus()
    et.postDelayed({ imm.showSoftInput(et, 0) }, 250)
}
