package com.feng.gallery

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Loop render ringan: hanya jalan selama ada gerakan, supaya kaca ikut "hidup" saat scroll / drag. */
object GlassHub {
    private val views = ArrayList<GlassView>()
    private var until = 0L
    private var running = false
    fun add(v: GlassView) {
        if (!views.contains(v)) views.add(v)
    }

    fun remove(v: GlassView) {
        views.remove(v)
    }

    private val cb = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            for (v in views) if (v.isShown) v.invalidate()
            if (System.currentTimeMillis() < until) Choreographer.getInstance().postFrameCallback(this) else running = false
        }
    }

    fun kick(ms: Long = 350) {
        until = max(until, System.currentTimeMillis() + ms)
        if (!running) {
            running = true
            Choreographer.getInstance().postFrameCallback(cb)
        }
    }
}

/**
 * Liquid Glass (clear): backdrop diambil dari view [source], diburamkan lewat downscale,
 * lalu diberi saturasi, sheen, dan rim cahaya. [lens] > 1 membesarkan isi di bawah kaca.
 */
class GlassView(c: Context) : View(c) {
    var source: View? = null
    var drawSource: ((Canvas) -> Unit)? = null
    var radius = -1f
    var tint: Int = if (c.isDark) 0x24FFFFFF else 0x10000000
    var lens = 1f
    var strong = 1f

    private var bmp: Bitmap? = null
    private val cv = Canvas()
    private val loc = IntArray(2)
    private val sloc = IntArray(2)
    private val pBmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val pSheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pRim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    init {
        val cm = ColorMatrix()
        cm.setSaturation(1.7f)
        pBmp.colorFilter = ColorMatrixColorFilter(cm)
        pRim.style = Paint.Style.STROKE
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, rr())
                o.alpha = 0.45f
            }
        }
        elevation = c.dpf(10)
    }

    private fun rr(): Float = if (radius < 0) min(width, height) / 2f else radius

    // kaca tidak boleh menentukan ukuran parent (WRAP_CONTENT) -> 0 kecuali ukuran pasti
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(wSpec) else 0
        val h = if (MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(hSpec) else 0
        setMeasuredDimension(w, h)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        GlassHub.add(this)
        GlassHub.kick()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        GlassHub.remove(this)
        bmp = null
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        pSheen.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(), intArrayOf(0x44FFFFFF, 0x00FFFFFF, 0x12FFFFFF),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        pRim.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xE6FFFFFF.toInt(), 0x22FFFFFF, 0x22FFFFFF, 0xB8FFFFFF.toInt()),
            floatArrayOf(0f, 0.4f, 0.6f, 1f), Shader.TileMode.CLAMP
        )
        invalidateOutline()
    }

    private fun capture() {
        val src = source ?: return
        val w = width
        val h = height
        if (w <= 0 || h <= 0 || !src.isAttachedToWindow) return
        val s = 8f
        val bw = max(1, (w / s).toInt())
        val bh = max(1, (h / s).toInt())
        var b = bmp
        if (b == null || b.width != bw || b.height != bh) {
            b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            bmp = b
            cv.setBitmap(b)
        }
        b.eraseColor(context.cBg)
        getLocationInWindow(loc)
        src.getLocationInWindow(sloc)
        val sx = if (scaleX == 0f) 1f else scaleX
        val sy = if (scaleY == 0f) 1f else scaleY
        val cx = loc[0] - sloc[0] + w * sx / 2f
        val cy = loc[1] - sloc[1] + h * sy / 2f
        val k = lens / sx
        cv.save()
        cv.scale(bw / w.toFloat(), bh / h.toFloat())
        cv.translate(w / 2f, h / 2f)
        cv.scale(k, k)
        cv.translate(-cx, -cy)
        try {
            val d = drawSource
            if (d != null) d(cv) else src.draw(cv)
        } catch (e: Throwable) {
        }
        cv.restore()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = rr()
        rect.set(0f, 0f, w, h)
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)
        capture()
        c.save()
        c.clipPath(path)
        val b = bmp
        if (b != null) c.drawBitmap(b, null, rect, pBmp)
        c.drawColor(tint)
        c.drawRect(rect, pSheen)
        c.restore()
        val sw = context.dpf(1.4f)
        pRim.strokeWidth = sw
        pRim.alpha = (255 * strong).toInt().coerceIn(0, 255)
        rect.inset(sw / 2f, sw / 2f)
        val rr2 = max(0f, r - sw / 2f)
        c.drawRoundRect(rect, rr2, rr2, pRim)
    }
}

object SF {
    private val cache = HashMap<String, Bitmap>()
    private val miss = HashSet<String>()
    val alias = mapOf(
        "back" to "chevron.left", "chev" to "chevron.right", "close" to "xmark", "more" to "ellipsis",
        "filter" to "line.3.horizontal.decrease", "share" to "square.and.arrow.up", "del" to "trash",
        "fav" to "heart", "info" to "info.circle", "edit" to "slider.horizontal.3", "search" to "magnifyingglass",
        "lib" to "photo.on.rectangle", "col" to "square.stack", "check" to "checkmark", "play" to "play.fill",
        "hid" to "eye.slash", "cam" to "camera", "id" to "person.text.rectangle", "rec" to "receipt",
        "hw" to "pencil.and.outline", "ill" to "scribble.variable"
    )

    fun get(c: Context, kind: String): Bitmap? {
        val n = alias[kind] ?: kind
        cache[n]?.let { return it }
        if (miss.contains(n)) return null
        return try {
            val b = c.assets.open("sf/$n.png").use { BitmapFactory.decodeStream(it) }
            cache[n] = b
            b
        } catch (e: Exception) {
            miss.add(n)
            null
        }
    }
}

/** Ikon SF Symbols (PNG dari repo SF-Symbols-Composer-PNG), diwarnai saat runtime. */
class IconView(c: Context, var kind: String) : View(c) {
    var color: Int = c.cFg
        set(v) {
            field = v
            invalidate()
        }
    var filled = false
        set(v) {
            field = v
            invalidate()
        }
    var padDp = 9f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    fun set(k: String) {
        kind = k
        invalidate()
    }

    override fun onDraw(cv: Canvas) {
        val k = if (filled && (kind == "heart" || kind == "fav")) "heart.fill" else kind
        val b = SF.get(context, k) ?: return
        val pad = context.dpf(padDp)
        val box = min(width, height) - 2 * pad
        if (box <= 0) return
        val s = box / max(b.width, b.height)
        val w = b.width * s
        val h = b.height * s
        dst.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
        p.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        cv.drawBitmap(b, null, dst, p)
    }
}

/** Tombol kaca dengan efek "pop" cair saat disentuh. */
class GlassBtn(
    c: Context, src: View, val wDp: Int, val hDp: Int, kinds: List<String>,
    label: String? = null, dark: Boolean = false
) : FrameLayout(c) {
    val bg = GlassView(c)
    val icons = ArrayList<IconView>()
    var tv: TextView? = null

    init {
        clipChildren = false
        bg.source = src
        if (dark) bg.tint = 0x2AFFFFFF
        addView(bg, FrameLayout.LayoutParams(MP, MP))
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER
        row.elevation = c.dpf(12)
        addView(row, FrameLayout.LayoutParams(MP, MP))
        val col = if (dark) Color.WHITE else c.cFg
        for (k in kinds) {
            val iv = IconView(c, k)
            iv.color = col
            icons.add(iv)
            row.addView(iv, LinearLayout.LayoutParams(c.dp(44), c.dp(44)))
        }
        if (label != null) {
            val t = c.tv(label, 16f, col, true)
            t.gravity = Gravity.CENTER
            tv = t
            row.addView(t, LinearLayout.LayoutParams(WC, WC))
        }
    }

    fun params(g: Int, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): FrameLayout.LayoutParams {
        val lp = FrameLayout.LayoutParams(context.dp(wDp), context.dp(hDp), g)
        lp.setMargins(l, t, r, b)
        return lp
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> animate().scaleX(1.12f).scaleY(1.12f).setDuration(120).setInterpolator(DecelerateInterpolator()).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(OvershootInterpolator(3f)).start()
        }
        GlassHub.kick(500)
        return super.dispatchTouchEvent(ev)
    }
}

/**
 * Tab liquid glass: thumb kaca melayang yang mengikuti jari (fisika pegas, melar saat cepat,
 * membesar + lensa saat disentuh), lalu snap ke tab terdekat.
 */
class LiquidTabs(
    c: Context, private val labels: List<String>, private val icons: List<String?>,
    private val tabW: Int, private val barH: Int, private val dark: Boolean,
    private val onProgress: (Float) -> Unit, private val onSelect: (Int) -> Unit
) : FrameLayout(c) {
    private val n = labels.size
    private val bar = GlassView(c)
    private val thumb = GlassView(c)
    private val txt = ArrayList<TextView>()
    private val ico = ArrayList<IconView?>()
    private var x = tabW / 2f
    private var vel = 0f
    private var target = x
    private var grab = false
    private var pop = 1f
    private var popT = 1f
    private var running = false
    private var last = 0L
    var sel = 0
    private val fg = if (dark) Color.WHITE else c.cFg
    private val ev = ArgbEvaluator()

    init {
        clipChildren = false
        clipToPadding = false
        if (dark) bar.tint = 0x2AFFFFFF
        thumb.tint = if (dark || c.isDark) 0x40FFFFFF else 0x1F000000
        thumb.strong = 1.3f
        thumb.elevation = c.dpf(16)
        addView(bar, FrameLayout.LayoutParams(MP, MP))
        val m = c.dp(4)
        val tlp = FrameLayout.LayoutParams(tabW - 2 * m, barH - 2 * m)
        tlp.leftMargin = m
        tlp.topMargin = m
        addView(thumb, tlp)
        for (i in 0 until n) {
            val col = LinearLayout(c)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER
            col.elevation = c.dpf(24)
            val ic = icons[i]
            if (ic != null) {
                val iv = IconView(c, ic)
                iv.color = fg
                col.addView(iv, LinearLayout.LayoutParams(c.dp(30), c.dp(28)))
                ico.add(iv)
            } else ico.add(null)
            val t = c.tv(labels[i], if (ic != null) 10.5f else 15f, fg, true)
            col.addView(t, LinearLayout.LayoutParams(WC, WC))
            txt.add(t)
            val lp = FrameLayout.LayoutParams(tabW, barH)
            lp.leftMargin = i * tabW
            addView(col, lp)
        }
        render()
    }

    fun setSource(ref: View, draw: ((Canvas) -> Unit)?) {
        bar.source = ref; bar.drawSource = draw
        thumb.source = ref; thumb.drawSource = draw
    }

    fun setLabel(i: Int, t: String) {
        txt[i].text = t
    }

    fun progressNow(): Float = (x - tabW / 2f) / tabW

    fun select(i: Int) {
        sel = i
        target = tabW * (i + 0.5f)
        start()
    }

    private fun render() {
        val sp = abs(vel)
        val stretch = min(0.35f, sp / 45f)
        thumb.scaleX = pop * (1f + stretch)
        thumb.scaleY = pop * (1f - stretch * 0.3f)
        thumb.lens = 1f + (pop - 1f) * 1.6f
        thumb.translationX = x - tabW / 2f
        thumb.translationY = -(pop - 1f) * barH * 0.35f
        val p = (x - tabW / 2f) / tabW
        for (i in 0 until n) {
            val w = max(0f, 1f - abs(p - i))
            val col = if (dark) fg else ev.evaluate(w, fg, BLUE) as Int
            txt[i].setTextColor(col)
            ico[i]?.color = col
        }
        onProgress(p)
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            val dt = if (last == 0L) 16.6f else min(50f, (t - last) / 1_000_000f)
            last = t
            val steps = max(1, (dt / 16.6f).roundToInt())
            repeat(steps) {
                vel += (target - x) * 0.16f
                vel *= 0.80f
                x += vel
            }
            pop += (popT - pop) * 0.22f
            render()
            GlassHub.kick(120)
            val rest = !grab && abs(target - x) < 0.4f && abs(vel) < 0.4f && abs(popT - pop) < 0.003f
            if (rest) {
                x = target; vel = 0f; pop = popT
                render()
                running = false
                last = 0L
                GlassHub.kick()
            } else Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun start() {
        if (!running) {
            running = true
            Choreographer.getInstance().postFrameCallback(frame)
        }
    }

    private fun clampX(v: Float) = v.coerceIn(tabW * 0.5f, tabW * (n - 0.5f))

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                grab = true; popT = 1.22f; target = clampX(e.x); start()
            }
            MotionEvent.ACTION_MOVE -> target = clampX(e.x)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                grab = false; popT = 1f
                val p = (target - tabW / 2f) / tabW + vel * 0.12f
                sel = p.roundToInt().coerceIn(0, n - 1)
                target = tabW * (sel + 0.5f)
                onSelect(sel)
                start()
            }
        }
        return true
    }
}

class MI(
    val label: String, val checked: Boolean = false, val icon: String? = null,
    val sub: List<MI>? = null, val sep: Boolean = false, val act: () -> Unit = {}
)

fun showGlassMenu(root: FrameLayout, src: View, anchor: View, items: List<Pair<String, () -> Unit>>) =
    showGlassMenuMI(root, src, anchor, items.map { MI(it.first, act = it.second) })

/** Menu popup kaca cair: centang, ikon, pemisah, dan submenu. */
fun showGlassMenuMI(root: FrameLayout, src: View, anchor: View, items: List<MI>) {
    val c = root.context
    val layer = FrameLayout(c)
    layer.isClickable = true
    val box = FrameLayout(c)
    val g = GlassView(c)
    g.source = src
    g.radius = c.dpf(24)
    g.tint = if (c.isDark) 0x99101014.toInt() else 0xAAF4F4F8.toInt()
    box.addView(g, FrameLayout.LayoutParams(MP, MP))
    val col = LinearLayout(c)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(c.dp(6), c.dp(8), c.dp(6), c.dp(8))
    col.elevation = c.dpf(12)
    box.addView(col, FrameLayout.LayoutParams(WC, WC))
    fun dismiss() {
        box.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(160).withEndAction { root.removeView(layer) }.start()
    }
    fun fill(list: List<MI>, title: String?, back: (() -> Unit)?) {
        col.removeAllViews()
        if (title != null) {
            val h = LinearLayout(c)
            h.gravity = Gravity.CENTER_VERTICAL
            val ic = IconView(c, "chevron.left")
            ic.padDp = 6f
            h.addView(ic, LinearLayout.LayoutParams(c.dp(30), c.dp(30)))
            h.addView(c.tv(title, 17f, c.cFg, true))
            h.setPadding(c.dp(8), 0, c.dp(20), 0)
            h.setOnClickListener { back?.invoke() }
            col.addView(h, LinearLayout.LayoutParams(WC, c.dp(48)))
        }
        for (mi in list) {
            if (mi.sep) {
                val v = View(c)
                v.setBackgroundColor(0x33808080)
                col.addView(v, LinearLayout.LayoutParams(MP, c.dp(1)).apply { setMargins(c.dp(12), c.dp(4), c.dp(12), c.dp(4)) })
                continue
            }
            val row = LinearLayout(c)
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(c.dp(8), 0, c.dp(14), 0)
            val lead = IconView(c, if (mi.checked) "checkmark" else (mi.icon ?: "checkmark"))
            lead.padDp = 6f
            lead.visibility = if (mi.checked || mi.icon != null) View.VISIBLE else View.INVISIBLE
            row.addView(lead, LinearLayout.LayoutParams(c.dp(30), c.dp(30)))
            val t = c.tv(mi.label, 17f, c.cFg)
            t.setPadding(c.dp(6), 0, c.dp(24), 0)
            row.addView(t, LinearLayout.LayoutParams(WC, WC))
            if (mi.sub != null) {
                val ch = IconView(c, "chevron.right")
                ch.padDp = 8f
                row.addView(ch, LinearLayout.LayoutParams(c.dp(28), c.dp(28)))
            }
            row.setOnClickListener {
                val sb = mi.sub
                if (sb != null) fill(sb, mi.label) { fill(list, title, back) } else {
                    dismiss(); mi.act()
                }
            }
            col.addView(row, LinearLayout.LayoutParams(WC, c.dp(46)))
        }
        GlassHub.kick(300)
    }
    fill(items, null, null)
    layer.setOnClickListener { dismiss() }
    val a = IntArray(2)
    val r = IntArray(2)
    anchor.getLocationInWindow(a)
    root.getLocationInWindow(r)
    val lp = FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.END)
    lp.topMargin = a[1] - r[1] + anchor.height + c.dp(8)
    lp.rightMargin = max(c.dp(12), root.width - (a[0] - r[0] + anchor.width))
    layer.addView(box, lp)
    root.addView(layer, FrameLayout.LayoutParams(MP, MP))
    box.post {
        box.pivotX = box.width.toFloat()
        box.pivotY = 0f
        box.scaleX = 0.3f; box.scaleY = 0.3f; box.alpha = 0f
        box.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320).setInterpolator(OvershootInterpolator(1.4f)).start()
        GlassHub.kick(500)
    }
}
