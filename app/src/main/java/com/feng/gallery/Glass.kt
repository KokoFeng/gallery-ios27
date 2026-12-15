package com.feng.gallery

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Bitmap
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
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.9f
    }
    private val path = Path()
    private val rf = RectF()

    private fun poly(cv: Canvas, vararg pts: Float) {
        path.reset()
        path.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) {
            path.lineTo(pts[i], pts[i + 1])
            i += 2
        }
        cv.drawPath(path, p)
    }

    private fun dot(cv: Canvas, x: Float, y: Float, r: Float) {
        p.style = Paint.Style.FILL
        cv.drawCircle(x, y, r, p)
        p.style = Paint.Style.STROKE
    }

    private fun ln(cv: Canvas, a: Float, b: Float, c: Float, d: Float) = cv.drawLine(a, b, c, d, p)

    override fun onDraw(cv: Canvas) {
        val pad = context.dpf(9)
        val sz = min(width, height) - 2 * pad
        if (sz <= 0) return
        cv.save()
        cv.translate((width - sz) / 2f, (height - sz) / 2f)
        cv.scale(sz / 24f, sz / 24f)
        p.color = color
        p.style = Paint.Style.STROKE
        when (kind) {
            "back" -> poly(cv, 15f, 5f, 8f, 12f, 15f, 19f)
            "chev" -> poly(cv, 9f, 5f, 16f, 12f, 9f, 19f)
            "close" -> {
                ln(cv, 6f, 6f, 18f, 18f); ln(cv, 18f, 6f, 6f, 18f)
            }
            "more" -> {
                dot(cv, 5f, 12f, 1.7f); dot(cv, 12f, 12f, 1.7f); dot(cv, 19f, 12f, 1.7f)
            }
            "filter" -> {
                ln(cv, 4f, 7f, 20f, 7f); ln(cv, 7f, 12f, 17f, 12f); ln(cv, 10f, 17f, 14f, 17f)
            }
            "share" -> {
                poly(cv, 12f, 15f, 12f, 4f); poly(cv, 8f, 8f, 12f, 4f, 16f, 8f)
                poly(cv, 8f, 11f, 6f, 11f, 6f, 20f, 18f, 20f, 18f, 11f, 16f, 11f)
            }
            "trash", "del" -> {
                rf.set(7f, 8f, 17f, 20f); cv.drawRoundRect(rf, 2f, 2f, p)
                ln(cv, 5f, 6f, 19f, 6f); ln(cv, 10f, 4f, 14f, 4f); ln(cv, 10f, 11f, 10f, 17f); ln(cv, 14f, 11f, 14f, 17f)
            }
            "heart", "fav" -> {
                path.reset()
                path.moveTo(12f, 20f)
                path.cubicTo(4f, 14f, 3f, 9f, 6.5f, 6.5f)
                path.cubicTo(9f, 4.5f, 11.5f, 6f, 12f, 8f)
                path.cubicTo(12.5f, 6f, 15f, 4.5f, 17.5f, 6.5f)
                path.cubicTo(21f, 9f, 20f, 14f, 12f, 20f)
                if (filled) p.style = Paint.Style.FILL_AND_STROKE
                cv.drawPath(path, p)
            }
            "info" -> {
                cv.drawCircle(12f, 12f, 8.5f, p); ln(cv, 12f, 11f, 12f, 16.5f); dot(cv, 12f, 7.8f, 1.1f)
            }
            "edit" -> {
                ln(cv, 5f, 8f, 19f, 8f); ln(cv, 5f, 16f, 19f, 16f)
                cv.drawCircle(9f, 8f, 2.2f, p); cv.drawCircle(15f, 16f, 2.2f, p)
            }
            "search" -> {
                cv.drawCircle(11f, 11f, 6f, p); ln(cv, 15.5f, 15.5f, 20f, 20f)
            }
            "lib" -> {
                rf.set(4f, 5f, 20f, 19f); cv.drawRoundRect(rf, 3f, 3f, p)
                poly(cv, 4f, 16f, 9f, 12f, 13f, 15f, 16f, 12f, 20f, 16f)
            }
            "col" -> {
                rf.set(4f, 8f, 20f, 19f); cv.drawRoundRect(rf, 3f, 3f, p); ln(cv, 7f, 5f, 17f, 5f)
            }
            "check" -> poly(cv, 6f, 12.5f, 10.5f, 17f, 18f, 8f)
            "play" -> {
                p.style = Paint.Style.FILL
                path.reset(); path.moveTo(8f, 5f); path.lineTo(19f, 12f); path.lineTo(8f, 19f); path.close()
                cv.drawPath(path, p)
            }
            "hid" -> {
                rf.set(3f, 7f, 21f, 17f); cv.drawOval(rf, p); cv.drawCircle(12f, 12f, 2.5f, p); ln(cv, 4f, 20f, 20f, 4f)
            }
            "cam" -> {
                rf.set(3f, 7f, 21f, 19f); cv.drawRoundRect(rf, 3f, 3f, p); cv.drawCircle(12f, 13f, 3.5f, p)
            }
            "id" -> {
                rf.set(3f, 6f, 21f, 18f); cv.drawRoundRect(rf, 2f, 2f, p); cv.drawCircle(9f, 11f, 2f, p)
                ln(cv, 14f, 10f, 18f, 10f); ln(cv, 14f, 13f, 18f, 13f)
            }
            "rec" -> {
                rf.set(6f, 3f, 18f, 21f); cv.drawRoundRect(rf, 1.5f, 1.5f, p)
                ln(cv, 9f, 8f, 15f, 8f); ln(cv, 9f, 12f, 15f, 12f); ln(cv, 9f, 16f, 13f, 16f)
            }
            "hw" -> {
                ln(cv, 6f, 18f, 16f, 6f); ln(cv, 16f, 6f, 19f, 9f); ln(cv, 5f, 20f, 9f, 20f)
            }
            "ill" -> {
                path.reset(); path.moveTo(4f, 16f); path.cubicTo(8f, 2f, 12f, 22f, 16f, 8f); path.lineTo(20f, 12f)
                cv.drawPath(path, p)
            }
        }
        cv.restore()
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

/** Menu popup kaca cair (muncul dari pojok tombol). */
fun showGlassMenu(root: FrameLayout, src: View, anchor: View, items: List<Pair<String, () -> Unit>>) {
    val c = root.context
    val layer = FrameLayout(c)
    layer.isClickable = true
    val box = FrameLayout(c)
    val g = GlassView(c)
    g.source = src
    g.radius = c.dpf(24)
    g.tint = if (c.isDark) 0x88101014.toInt() else 0x99F4F4F8.toInt()
    box.addView(g, FrameLayout.LayoutParams(MP, MP))
    val col = LinearLayout(c)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(c.dp(6), c.dp(8), c.dp(6), c.dp(8))
    box.addView(col, FrameLayout.LayoutParams(WC, WC))
    fun dismiss() {
        box.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(160).withEndAction { root.removeView(layer) }.start()
    }
    for ((label, act) in items) {
        val t = c.tv(label, 17f, c.cFg)
        t.gravity = Gravity.CENTER_VERTICAL
        t.setPadding(c.dp(18), 0, c.dp(26), 0)
        t.setOnClickListener { dismiss(); act() }
        col.addView(t, LinearLayout.LayoutParams(WC, c.dp(48)))
    }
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
