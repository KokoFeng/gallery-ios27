package com.feng.gallery

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

class PhotoPager(
    val a: MainActivity, var items: MutableList<Media>, var index: Int,
    val onChange: (Int) -> Unit, val onTap: () -> Unit
) : FrameLayout(a) {
    private var cur = ImageView(a)
    private var nxt = ImageView(a)
    private var zoom = 1f
    private var tx = 0f
    private var ty = 0f
    private var drag = 0f
    private var lx = 0f
    private var ly = 0f
    private var vt: VelocityTracker? = null
    private var anim: ValueAnimator? = null
    private var nbIdx = -1

    private val sd = ScaleGestureDetector(a, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoom = (zoom * d.scaleFactor).coerceIn(1f, 5f)
            clampPan(); render()
            return true
        }
    })
    private val gd = GestureDetector(a, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            onTap(); return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            animateZoom(if (zoom > 1.1f) 1f else 2.5f, e.x, e.y); return true
        }
    })

    init {
        for (v in listOf(nxt, cur)) {
            v.scaleType = ImageView.ScaleType.FIT_CENTER
            addView(v, FrameLayout.LayoutParams(MP, MP))
        }
        nxt.visibility = View.INVISIBLE
        show(index, false)
    }

    fun current(): Media? = items.getOrNull(index)

    fun show(i: Int, notify: Boolean = true) {
        index = i
        zoom = 1f; tx = 0f; ty = 0f; drag = 0f
        cur.alpha = 1f; cur.translationX = 0f
        nxt.visibility = View.INVISIBLE
        nbIdx = -1
        render()
        if (items.isNotEmpty()) {
            setImg(cur, items[i])
            preload(i + 1); preload(i - 1)
        }
        if (notify) onChange(i)
    }

    private fun setImg(v: ImageView, m: Media) {
        v.tag = m.id
        val full = Full.cache.get(m.id)
        if (full != null) {
            v.setImageBitmap(full); return
        }
        val th = Thumbs.cache.get(m.id)
        if (th != null) v.setImageBitmap(th) else v.setImageDrawable(null)
        Full.load(a, m) { b ->
            if (v.tag == m.id) v.setImageBitmap(b)
            GlassHub.kick(200)
        }
    }

    private fun preload(i: Int) {
        if (i in items.indices) Full.load(a, items[i]) { }
    }

    private fun render() {
        cur.scaleX = zoom; cur.scaleY = zoom
        cur.translationX = tx + drag; cur.translationY = ty
        GlassHub.kick(200)
    }

    private fun clampPan() {
        val mx = width * (zoom - 1f) / 2f
        val my = height * (zoom - 1f) / 2f
        tx = tx.coerceIn(-mx, mx); ty = ty.coerceIn(-my, my)
    }

    private fun animateZoom(target: Float, fx: Float, fy: Float) {
        val z0 = zoom; val x0 = tx; val y0 = ty
        val tx1 = if (target > 1f) (width / 2f - fx) * (target - 1f) else 0f
        val ty1 = if (target > 1f) (height / 2f - fy) * (target - 1f) else 0f
        anim?.cancel()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener {
                val f = it.animatedValue as Float
                zoom = z0 + (target - z0) * f
                tx = x0 + (tx1 - x0) * f; ty = y0 + (ty1 - y0) * f
                clampPan(); render()
            }
            start()
        }
    }

    private fun prepNeighbor() {
        val ni = if (drag < 0) index + 1 else index - 1
        if (ni !in items.indices) {
            nxt.visibility = View.INVISIBLE; nbIdx = -1; return
        }
        if (ni != nbIdx) {
            nbIdx = ni
            nxt.scaleX = 1f; nxt.scaleY = 1f; nxt.translationY = 0f; nxt.alpha = 1f
            setImg(nxt, items[ni])
        }
        nxt.visibility = View.VISIBLE
        nxt.translationX = drag + (if (drag < 0) width else -width)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        sd.onTouchEvent(e); gd.onTouchEvent(e)
        if (vt == null) vt = VelocityTracker.obtain()
        vt?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                anim?.cancel(); lx = e.x; ly = e.y
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                lx = e.x; ly = e.y
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val k = if (e.actionIndex == 0) 1 else 0
                lx = e.getX(k); ly = e.getY(k)
            }
            MotionEvent.ACTION_MOVE -> if (!sd.isInProgress && e.pointerCount == 1) {
                val dx = e.x - lx
                val dy = e.y - ly
                lx = e.x; ly = e.y
                if (zoom > 1.01f) {
                    tx += dx; ty += dy; clampPan(); render()
                } else {
                    drag += dx; render(); prepNeighbor()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                var vx = 0f
                vt?.let { it.computeCurrentVelocity(1000); vx = it.xVelocity }
                vt?.recycle(); vt = null
                if (zoom <= 1.02f) {
                    zoom = 1f; settle(vx)
                }
            }
        }
        return true
    }

    private fun settle(vx: Float) {
        val w = width.toFloat()
        val dir = if (drag < 0) 1 else -1
        val ni = index + dir
        val go = ni in items.indices && (abs(drag) > w * 0.25f || (abs(vx) > 1000f && (vx < 0) == (dir == 1)))
        anim?.cancel()
        anim = ValueAnimator.ofFloat(drag, if (go) -dir * w else 0f).apply {
            duration = 280
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                drag = it.animatedValue as Float
                render()
                if (nxt.visibility == View.VISIBLE) nxt.translationX = drag + dir * w
            }
            addListener(object : AnimatorListenerAdapter() {
                var canceled = false
                override fun onAnimationCancel(an: Animator) {
                    canceled = true
                }

                override fun onAnimationEnd(an: Animator) {
                    if (canceled) return
                    if (go) commit(dir) else {
                        drag = 0f; render(); nxt.visibility = View.INVISIBLE; nbIdx = -1
                    }
                }
            })
            start()
        }
    }

    private fun commit(dir: Int) {
        val t = cur; cur = nxt; nxt = t
        index += dir
        zoom = 1f; tx = 0f; ty = 0f; drag = 0f
        cur.translationX = 0f; cur.alpha = 1f
        nxt.visibility = View.INVISIBLE; nxt.translationX = 0f
        bringChildToFront(cur)
        nbIdx = -1
        render()
        preload(index + 1); preload(index - 1)
        onChange(index)
    }

    fun advance() {
        if (items.size < 2) return
        val ni = (index + 1) % items.size
        nbIdx = ni
        setImg(nxt, items[ni])
        nxt.scaleX = 1f; nxt.scaleY = 1f; nxt.translationX = 0f; nxt.translationY = 0f
        nxt.alpha = 0f; nxt.visibility = View.VISIBLE
        nxt.bringToFront()
        nxt.animate().alpha(1f).setDuration(800).withEndAction {
            val t = cur; cur = nxt; nxt = t
            nxt.visibility = View.INVISIBLE; nxt.alpha = 1f
            index = ni; zoom = 1f; tx = 0f; ty = 0f; drag = 0f
            render(); preload(index + 1); onChange(index)
        }.start()
        GlassHub.kick(900)
    }
}

class Viewer(
    val a: MainActivity, list: List<Media>, start: Int, slide: Boolean, val onClosed: () -> Unit
) : FrameLayout(a) {
    private val items = list.toMutableList()
    private val pager = PhotoPager(a, items, start, { i -> changed(i) }, { tapped() })
    private val chrome = FrameLayout(a)
    private val backBtn = GlassBtn(a, pager, 46, 46, listOf("back"), null, true)
    private val moreBtn = GlassBtn(a, pager, 46, 46, listOf("more"), null, true)
    private val datePill = GlassBtn(a, pager, 132, 46, emptyList(), "", true)
    private val shareBtn = GlassBtn(a, pager, 52, 52, listOf("share"), null, true)
    private val midPill = GlassBtn(a, pager, 156, 52, listOf("heart", "info", "edit"), null, true)
    private val trashBtn = GlassBtn(a, pager, 52, 52, listOf("trash"), null, true)
    private val play = GlassBtn(a, pager, 76, 76, listOf("play"), null, true)
    private val h = Handler(Looper.getMainLooper())
    private var sliding = false
    private var info: FrameLayout? = null
    private val tick = object : Runnable {
        override fun run() {
            if (!sliding) return
            val m = pager.current()
            pager.advance()
            h.postDelayed(this, if (m?.video == true) 1500 else 3200)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        addView(pager, FrameLayout.LayoutParams(MP, MP))
        chrome.clipChildren = false
        addView(chrome, FrameLayout.LayoutParams(MP, MP))
        val t = a.insetT + a.dp(8)
        val b = a.insetB + a.dp(18)
        chrome.addView(backBtn, backBtn.params(Gravity.TOP or Gravity.START, a.dp(14), t))
        chrome.addView(moreBtn, moreBtn.params(Gravity.TOP or Gravity.END, 0, t, a.dp(14)))
        chrome.addView(datePill, datePill.params(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, t))
        datePill.tv?.textSize = 12f
        chrome.addView(shareBtn, shareBtn.params(Gravity.BOTTOM or Gravity.START, a.dp(14), 0, 0, b))
        chrome.addView(midPill, midPill.params(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, 0, 0, b))
        chrome.addView(trashBtn, trashBtn.params(Gravity.BOTTOM or Gravity.END, 0, 0, a.dp(14), b))
        chrome.addView(play, play.params(Gravity.CENTER))
        play.icons[0].setOnClickListener { pager.current()?.let { m -> a.openPlayer(m) } }
        backBtn.icons[0].setOnClickListener { a.closeViewer() }
        moreBtn.icons[0].setOnClickListener { menu() }
        shareBtn.icons[0].setOnClickListener { pager.current()?.let { a.share(listOf(it)) } }
        midPill.icons[0].setOnClickListener {
            pager.current()?.let { Store.toggle("fav", it.id); refreshHeart() }
            midPill.icons[0].animate().cancel()
            midPill.icons[0].scaleX = 0.6f; midPill.icons[0].scaleY = 0.6f
            midPill.icons[0].animate().scaleX(1f).scaleY(1f).setDuration(480).setInterpolator(OvershootInterpolator(4f)).start()
        }
        midPill.icons[1].setOnClickListener { pager.current()?.let { showInfo(it) } }
        midPill.icons[2].setOnClickListener {
            pager.current()?.let { m -> if (m.video) a.toast("Edit hanya untuk foto") else a.openEditor(m) }
        }
        trashBtn.icons[0].setOnClickListener {
            val m = pager.current() ?: return@setOnClickListener
            a.confirmTrash(listOf(m), pager, trashBtn) {
                items.remove(m)
                if (items.isEmpty()) a.closeViewer() else pager.show(pager.index.coerceAtMost(items.lastIndex))
            }
        }
        changed(start)
        if (slide) startSlideshow()
    }

    private fun changed(i: Int) {
        val m = items.getOrNull(i) ?: return
        Store.pushRecent("rv", listOf(m.id))
        datePill.tv?.text = fmt("MMMM d", m.date) + "\n" + fmt("HH:mm", m.date)
        play.visibility = if (m.video) View.VISIBLE else View.GONE
        refreshHeart()
    }

    private fun refreshHeart() {
        val m = pager.current() ?: return
        val on = Store.has("fav", m.id)
        midPill.icons[0].filled = on
        midPill.icons[0].color = if (on) 0xFFFF375F.toInt() else Color.WHITE
    }

    private fun tapped() {
        if (sliding) {
            stopSlideshow(); return
        }
        chrome.animate().alpha(if (chrome.alpha > 0.5f) 0f else 1f).setDuration(220).start()
        GlassHub.kick(300)
    }

    private fun startSlideshow() {
        sliding = true
        chrome.alpha = 0f
        h.postDelayed(tick, 2600)
    }

    private fun stopSlideshow() {
        sliding = false
        h.removeCallbacks(tick)
        chrome.animate().alpha(1f).setDuration(220).start()
    }

    fun stop() {
        sliding = false
        h.removeCallbacks(tick)
    }

    fun onBack() {
        if (info != null) closeInfo() else a.closeViewer()
    }

    private fun menu() {
        val m = pager.current() ?: return
        val l = ArrayList<MI>()
        l.add(MI("Copy", icon = "document.on.document") {
            val cm = a.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newUri(a.contentResolver, "media", m.uri))
            a.toast("Disalin")
        })
        l.add(MI("Duplicate", icon = "plus.square.on.square") {
            Thread {
                val ok = Repo.duplicate(a, m)
                Thumbs.h.post { a.toast(if (ok) "Diduplikasi" else "Gagal menduplikasi"); if (ok) a.reload() }
            }.start()
        })
        l.add(MI("Hide", icon = "eye.slash") {
            Store.add("hid", listOf(m.id)); items.remove(m)
            a.refreshAll()
            if (items.isEmpty()) a.closeViewer() else pager.show(pager.index.coerceAtMost(items.lastIndex))
        })
        l.add(MI("Pin", icon = "star.fill") { Store.add("pin", listOf(m.id)); a.toast("Disematkan"); a.refreshAll() })
        l.add(MI("-", sep = true))
        l.add(MI("Start Slideshow", icon = "play.rectangle") { startSlideshow() })
        l.add(MI("Add to Shared Album", icon = "person.2") { a.pickAlbum(listOf(m)) { } })
        l.add(MI("-", sep = true))
        l.add(MI("Delete", icon = "trash", danger = true) {
            a.confirmTrash(listOf(m), pager, trashBtn) {
                items.remove(m)
                if (items.isEmpty()) a.closeViewer() else pager.show(pager.index.coerceAtMost(items.lastIndex))
            }
        })
        l.add(MI("-", sep = true))
        l.add(MI("Mark as", sub = listOf(
            MI("Identity Document", icon = "person.text.rectangle") { Store.add("cat_id", listOf(m.id)); a.toast("Ditandai"); a.refreshAll() },
            MI("Receipt", icon = "receipt") { Store.add("cat_rec", listOf(m.id)); a.toast("Ditandai"); a.refreshAll() },
            MI("Handwriting", icon = "pencil.and.outline") { Store.add("cat_hw", listOf(m.id)); a.toast("Ditandai"); a.refreshAll() },
            MI("Illustration", icon = "scribble.variable") { Store.add("cat_ill", listOf(m.id)); a.toast("Ditandai"); a.refreshAll() }
        )))
        showGlassMenuMI(a.root, pager, moreBtn, l)
    }

    // ---------- Info / metadata ----------
    private fun row(l: String, r: String): View {
        val ll = LinearLayout(a)
        ll.orientation = LinearLayout.VERTICAL
        ll.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10))
        ll.addView(a.tv(l, 15f, a.cFg, true))
        if (r.isNotEmpty()) ll.addView(a.tv(r, 13f, a.cSub))
        return ll
    }

    private fun sep(): View {
        val v = View(a)
        v.setBackgroundColor(0x22808080)
        v.layoutParams = LinearLayout.LayoutParams(MP, 1).apply { leftMargin = a.dp(16) }
        return v
    }

    private fun field(hint: String, key: String): EditText {
        val e = EditText(a)
        e.hint = hint
        e.setHintTextColor(a.cSub)
        e.setTextColor(a.cFg)
        e.textSize = 15f
        e.inputType = InputType.TYPE_CLASS_TEXT
        e.setText(Store.get(key))
        e.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12))
        e.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(16) }
        return e
    }

    private fun showInfo(m: Media) {
        if (info != null) return
        val root = FrameLayout(a)
        val dim = View(a)
        dim.setBackgroundColor(0x88000000.toInt())
        root.addView(dim, FrameLayout.LayoutParams(MP, MP))
        val panel = FrameLayout(a)
        panel.background = GradientDrawable().apply {
            setColor(a.cBg)
            cornerRadii = floatArrayOf(a.dpf(30), a.dpf(30), a.dpf(30), a.dpf(30), 0f, 0f, 0f, 0f)
        }
        val sv = ScrollView(a)
        val col = LinearLayout(a)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(a.dp(16), a.dp(22), a.dp(16), a.insetB + a.dp(24))
        val cap = field("Add a Caption", "cap_${m.id}")
        col.addView(cap, LinearLayout.LayoutParams(MP, WC))

        var exif: ExifInterface? = null
        if (!m.video) try {
            a.contentResolver.openInputStream(m.uri)?.use { exif = ExifInterface(it) }
        } catch (e: Exception) {
        }
        val ex = exif
        val card = LinearLayout(a)
        card.orientation = LinearLayout.VERTICAL
        card.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(16) }
        card.addView(row(fmt("EEEE \u2022 MMM d, yyyy \u2022 h:mma", m.date), m.name))
        card.addView(sep())
        val make = ex?.getAttribute("Make") ?: ""
        val model = ex?.getAttribute("Model") ?: ""
        val dev = (make + " " + model).trim()
        card.addView(row(if (dev.isEmpty()) "Unknown Device" else dev, m.mime.substringAfter('/').uppercase()))
        card.addView(sep())
        val mp = Math.round(m.w * m.h / 1_000_000f)
        val mb = String.format("%.1f MB", m.size / 1048576.0)
        val lens = ex?.getAttribute("LensModel") ?: ""
        card.addView(row(if (lens.isEmpty()) "${m.w} \u00D7 ${m.h}" else lens, "$mp MP \u2022 ${m.w} \u00D7 ${m.h} \u2022 $mb"))
        if (ex != null) {
            val iso = ex.getAttribute("ISOSpeedRatings") ?: "-"
            val fl = ex.getAttributeDouble("FocalLength", 0.0)
            val fn = ex.getAttributeDouble("FNumber", 0.0)
            val et = ex.getAttributeDouble("ExposureTime", 0.0)
            val ev = ex.getAttributeDouble("ExposureBiasValue", 0.0)
            val ets = if (et > 0 && et < 1) "1/" + Math.round(1.0 / et) + " s" else if (et > 0) "$et s" else "-"
            card.addView(sep())
            card.addView(row(
                "ISO $iso   \u2022   ${if (fl > 0) Math.round(fl).toString() + " mm" else "-"}   \u2022   ${Math.round(ev)} ev   \u2022   \u0192${if (fn > 0) String.format("%.2f", fn) else "-"}   \u2022   $ets", ""
            ))
        }
        col.addView(card, LinearLayout.LayoutParams(MP, WC).apply { topMargin = a.dp(12) })
        val kw = field("Add Keywords", "kw_${m.id}")
        col.addView(kw, LinearLayout.LayoutParams(MP, WC).apply { topMargin = a.dp(12) })
        sv.addView(col, FrameLayout.LayoutParams(MP, WC))
        panel.addView(sv, FrameLayout.LayoutParams(MP, MP))
        root.addView(panel, FrameLayout.LayoutParams(MP, (a.resources.displayMetrics.heightPixels * 0.72f).toInt(), Gravity.BOTTOM))
        dim.setOnClickListener { closeInfo() }
        infoSave = { Store.put("cap_${m.id}", cap.text.toString()); Store.put("kw_${m.id}", kw.text.toString()) }
        info = root
        addView(root, FrameLayout.LayoutParams(MP, MP))
        panel.post {
            panel.translationY = panel.height.toFloat()
            panel.animate().translationY(0f).setDuration(380).setInterpolator(DecelerateInterpolator(2f)).start()
        }
    }

    private var infoSave: (() -> Unit)? = null

    private fun closeInfo() {
        val r = info ?: return
        infoSave?.invoke()
        info = null
        r.animate().alpha(0f).setDuration(200).withEndAction { removeView(r) }.start()
    }
}
