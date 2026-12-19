package com.feng.gallery

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
val Context.glassFg: Int get() = if (isDark) 0xFFF2F2F7.toInt() else 0xFF1C1C1E.toInt()

/** Saklar efek Liquid Glass (bisa diubah di Settings). */
object GlassFx {
    @JvmField var refraction = true
    @JvmField var lighting = true
    fun load() {
        refraction = Store.get("fx_refr") != "0"
        lighting = Store.get("fx_light") != "0"
    }
}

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
 * Liquid Glass CLEAR: gambar di belakang tetap tajam (tanpa blur), hanya dibelokkan di tepi kaca
 * (refraksi lewat mesh warp), dengan tint tipis, sheen, dan rim cahaya.
 * [lens] > 1 membesarkan isi di bawah kaca. [blurMode] hanya untuk scrim latar popup.
 */
class GlassView(c: Context) : View(c) {
    var source: View? = null
    var drawSource: ((Canvas) -> Unit)? = null
    var radius = -1f
    var tint: Int = if (c.isDark) 0x241A1F2A else 0x1CFFFFFF
    var lens = 1f
    var strong = 1f
    var blurMode = false
    var blurDp = 2.2f
    /** Warna dasar di belakang kaca; null = ikut tema. Layar yang selalu hitam (Viewer) mengisi hitam. */
    var baseColor: Int? = null

    /** Glass.interactive: kaca bereaksi saat disentuh (cahaya mengikuti jari + sedikit terang). */
    var interactive = false

    /** Glass.identity: tanpa efek kaca, isi di belakang tidak diubah. */
    var identity = false
    private var pressK = 0f
    private var pressT = 0f
    private var pxT = 0f
    private var pyT = 0f
    private val pTouch = Paint(Paint.ANTI_ALIAS_FLAG)
    private val touchM = android.graphics.Matrix()
    private val touchShader = android.graphics.RadialGradient(
        0f, 0f, 100f, intArrayOf(0xFFFFFFFF.toInt(), 0x66FFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP
    )

    /** Dipanggil parent saat sentuhan: koordinat dalam ruang view ini. */
    fun touch(x: Float, y: Float, down: Boolean) {
        if (!interactive) return
        pxT = x; pyT = y
        pressT = if (down) 1f else 0f
        GlassHub.kick(400)
        invalidate()
    }

    private var bmp: Bitmap? = null
    private val cv = Canvas()
    private val loc = IntArray(2)
    private val sloc = IntArray(2)
    private val pBmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val pBlur = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val pSheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pRim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pEdge = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pInner = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private var verts: FloatArray? = null
    private var mw = 0
    private var mh = 0
    private var px = IntArray(0)
    private var tmp = IntArray(0)

    // Dynamic Lighting: highlight & pantulan menyesuaikan tampilan latar di belakang kaca
    private var dLum = 0.5f
    private var dHx = -0.3f
    private var dHy = -0.6f
    private var dR = 128f
    private var dG = 128f
    private var dB = 128f
    private val pSpec = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pSpecRim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pShade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val specM = android.graphics.Matrix()
    private val specShader = android.graphics.RadialGradient(
        0f, 0f, 100f, intArrayOf(0xFFFFFFFF.toInt(), 0x66FFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
    )
    private var refrOn = true

    init {
        pSpec.shader = specShader
        pTouch.shader = touchShader
        pSpecRim.shader = specShader
        pSpecRim.style = Paint.Style.STROKE
        pShade.style = Paint.Style.STROKE
        val cm = ColorMatrix()
        cm.setSaturation(1.03f)
        pBmp.colorFilter = ColorMatrixColorFilter(cm)
        val cm2 = ColorMatrix()
        cm2.setSaturation(1.25f)
        pBlur.colorFilter = ColorMatrixColorFilter(cm2)
        pRim.style = Paint.Style.STROKE
        pEdge.style = Paint.Style.STROKE
        pEdge.color = 0x0CFFFFFF
        pInner.style = Paint.Style.STROKE
        pInner.color = 0x12FFFFFF
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, rr())
                o.alpha = 0.16f
            }
        }
        elevation = c.dpf(10)
        outlineSpotShadowColor = 0x1A000000
        outlineAmbientShadowColor = 0x0C000000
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
        for (i in bufs.indices) bufs[i] = null
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        pSheen.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(), intArrayOf(0x1CFFFFFF, 0x00FFFFFF, 0x0AFFFFFF),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        pRim.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0x78FFFFFF, 0x2CFFFFFF, 0x0EFFFFFF, 0x0EFFFFFF, 0x2CFFFFFF, 0x66FFFFFF),
            floatArrayOf(0f, 0.16f, 0.36f, 0.64f, 0.84f, 1f), Shader.TileMode.CLAMP
        )
        verts = null
        invalidateOutline()
    }

    private fun bevel(): Float = min(width, height) * 0.28f
    // Refraction: makin besar, makin kuat tepi kaca membelokkan isi di belakangnya
    private var bevelK = 0.42f
    private fun margin(): Int = if (blurMode) 0 else (bevel() * bevelK).toInt() + 3

    // 3 buffer bergilir: UI thread tidak pernah menulis ke bitmap yang masih dibaca RenderThread
    // (penyebab kedutan hitam / kaca hilang sesaat).
    private val bufs = arrayOfNulls<Bitmap>(3)
    private var bi = 0

    private fun capture() {
        val src = source ?: return
        val w = width
        val h = height
        if (w <= 0 || h <= 0 || !src.isAttachedToWindow || src.width <= 0) return
        val m = margin()
        val fw = (w + 2 * m).toFloat()
        val fh = (h + 2 * m).toFloat()
        val s = if (blurMode) 1f / 8f else min(0.45f, Math.sqrt(260_000.0 / (fw * fh)).toFloat())
        val bw = max(1, (fw * s).toInt())
        val bh = max(1, (fh * s).toInt())
        val next = (bi + 1) % 3
        var b = bufs[next]
        if (b == null || b.width != bw || b.height != bh) {
            b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            bufs[next] = b
        }
        cv.setBitmap(b)
        b.eraseColor(baseColor ?: context.cBg)
        getLocationInWindow(loc)
        src.getLocationInWindow(sloc)
        val sx = if (scaleX == 0f) 1f else scaleX
        val sy = if (scaleY == 0f) 1f else scaleY
        val cx = loc[0] - sloc[0] + w * sx / 2f
        val cy = loc[1] - sloc[1] + h * sy / 2f
        val k = lens / sx
        cv.save()
        cv.scale(bw / fw, bh / fh)
        cv.translate(m.toFloat(), m.toFloat())
        cv.translate(w / 2f, h / 2f)
        cv.scale(k, k)
        cv.translate(-cx, -cy)
        var ok = true
        try {
            val d = drawSource
            if (d != null) d(cv) else src.draw(cv)
        } catch (e: Throwable) {
            ok = false
        }
        cv.restore()
        if (!ok) return // pertahankan frame bagus sebelumnya, jangan tampilkan frame setengah jadi
        if (blurMode) {
            blur(b, 2)
            blur(b, 2)
        } else {
            val r = max(1, Math.round(context.dpf(blurDp) * s))
            blur(b, r)
            blur(b, r)
        }
        if (!blurMode && GlassFx.lighting) analyze(b)
        bi = next
        bmp = b
    }

    /** Baca terang-gelap, warna, dan arah sumber terang dari latar (sampel jarang, sangat ringan). */
    private fun analyze(b: Bitmap) {
        val gw = 10
        val gh = 8
        var sum = 0f
        var wx = 0f
        var wy = 0f
        var ws = 0f
        var r = 0f
        var g = 0f
        var bl = 0f
        for (j in 0 until gh) for (i in 0 until gw) {
            val x = (((i + 0.5f) / gw) * b.width).toInt().coerceIn(0, b.width - 1)
            val y = (((j + 0.5f) / gh) * b.height).toInt().coerceIn(0, b.height - 1)
            val p = b.getPixel(x, y)
            val pr = (p shr 16) and 255
            val pg = (p shr 8) and 255
            val pb = p and 255
            val l = (0.2126f * pr + 0.7152f * pg + 0.0722f * pb) / 255f
            sum += l; r += pr; g += pg; bl += pb
            val wgt = l * l
            wx += ((i + 0.5f) / gw * 2f - 1f) * wgt
            wy += ((j + 0.5f) / gh * 2f - 1f) * wgt
            ws += wgt
        }
        val n = (gw * gh).toFloat()
        var tx = -0.3f
        var ty = -0.6f
        if (ws > 0.0001f) {
            tx = wx / ws
            ty = wy / ws * 0.7f - 0.3f
        }
        val len = Math.sqrt((tx * tx + ty * ty).toDouble()).toFloat()
        if (len > 1f) {
            tx /= len; ty /= len
        }
        val a = 0.22f
        dLum += (sum / n - dLum) * a
        dHx += (tx - dHx) * a
        dHy += (ty - dHy) * a
        dR += (r / n - dR) * a
        dG += (g / n - dG) * a
        dB += (bl / n - dB) * a
    }

    /** Mesh refraksi: pita tepi (bevel) menekan isi dari luar sehingga tepi kaca terlihat "membelokkan" gambar. */
    private fun buildMesh() {
        val w = width.toFloat()
        val h = height.toFloat()
        val m = margin().toFloat()
        val fw = w + 2 * m
        val fh = h + 2 * m
        val unit = context.dpf(6)
        mw = (fw / unit).toInt().coerceIn(8, 56)
        mh = (fh / unit).toInt().coerceIn(6, 56)
        val v = FloatArray((mw + 1) * (mh + 1) * 2)
        val r = rr()
        val hx = w / 2f
        val hy = h / 2f
        val bv = bevel()
        val aOut = bv * bevelK
        var idx = 0
        for (j in 0..mh) for (i in 0..mw) {
            val sx = -m + i * (fw / mw)
            val sy = -m + j * (fh / mh)
            val ppx = sx - hx
            val ppy = sy - hy
            val qx = abs(ppx) - (hx - r)
            val qy = abs(ppy) - (hy - r)
            val ox = max(qx, 0f)
            val oy = max(qy, 0f)
            val len = Math.sqrt((ox * ox + oy * oy).toDouble()).toFloat()
            val sd = len + min(max(qx, qy), 0f) - r
            val nx: Float
            val ny: Float
            if (qx > 0f && qy > 0f && len > 0f) {
                nx = (if (ppx < 0) -1f else 1f) * ox / len
                ny = (if (ppy < 0) -1f else 1f) * oy / len
            } else if (qx > qy) {
                nx = if (ppx < 0) -1f else 1f; ny = 0f
            } else {
                nx = 0f; ny = if (ppy < 0) -1f else 1f
            }
            // profil halus: kemiringan kontinu di batas bevel (tidak ada tepi tajam)
            val u = when {
                sd <= -bv -> sd
                sd <= aOut -> {
                    val xx = (sd + bv) / (bv + aOut)
                    -bv + bv * (xx + bevelK * xx * (1f - xx))
                }
                else -> sd - aOut
            }
            v[idx++] = sx + nx * (u - sd)
            v[idx++] = sy + ny * (u - sd)
        }
        verts = v
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (identity) return
        val r = rr()
        rect.set(0f, 0f, w, h)
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)
        if (refrOn != GlassFx.refraction) {
            refrOn = GlassFx.refraction
            bevelK = if (refrOn) 0.42f else 0.10f
            verts = null
        }
        capture()
        val lit = !blurMode && GlassFx.lighting
        val bright = if (lit) ((dLum - 0.55f) / 0.45f).coerceIn(0f, 1f) else 0f
        val dark = if (lit) ((0.40f - dLum) / 0.40f).coerceIn(0f, 1f) else 0f
        c.save()
        c.clipPath(path)
        val b = bmp
        if (b != null) {
            if (blurMode) c.drawBitmap(b, null, rect, pBlur) else {
                if (verts == null) buildMesh()
                c.drawBitmapMesh(b, mw, mh, verts!!, 0, null, 0, pBmp)
            }
        }
        c.drawColor(tint)
        if (lit) {
            // kaca ikut menggelap di atas latar terang, dan sedikit menerang di atas latar gelap
            if (bright > 0f) c.drawColor((bright * 0x16).toInt() shl 24)
            if (dark > 0f) c.drawColor(((dark * 0x12).toInt() shl 24) or 0x00FFFFFF)
        }
        c.drawRect(rect, pSheen)
        if (lit) {
            // highlight spekular bergeser ke sisi latar yang paling terang
            val k = Math.sqrt((dHx * dHx + dHy * dHy).toDouble()).toFloat().coerceAtLeast(0.001f)
            val kk = if (k > 1f) 1f / k else 1f
            val cx = w / 2f + dHx * kk * w * 0.5f
            val cy = h / 2f + dHy * kk * h * 0.5f
            val rad = max(w, h) * 0.62f
            specM.setScale(rad / 100f, rad / 100f)
            specM.postTranslate(cx, cy)
            specShader.setLocalMatrix(specM)
            pSpec.alpha = (255 * (0.10f + 0.16f * (1.1f - dLum)).coerceIn(0f, 0.30f)).toInt()
            c.drawRect(rect, pSpec)
        }
        if (interactive) {
            pressK += (pressT - pressK) * 0.22f
            if (pressK > 0.01f) {
                // reaksi sentuh ala Liquid Glass interactive: cahaya mengikuti jari + kaca sedikit terang
                c.drawColor(((pressK * 0x1A).toInt() shl 24) or 0x00FFFFFF)
                val rad = max(w, h) * 0.75f
                touchM.setScale(rad / 100f, rad / 100f)
                touchM.postTranslate(pxT, pyT)
                touchShader.setLocalMatrix(touchM)
                pTouch.alpha = (255 * 0.38f * pressK).toInt().coerceIn(0, 255)
                c.drawRect(rect, pTouch)
            }
            if (pressK > 0.01f || pressT > 0f) GlassHub.kick(120)
        }
        if (!blurMode) {
            pEdge.strokeWidth = context.dpf(5)
            // pantulan: tepi kaca memantulkan warna latar sekitarnya
            pEdge.color = if (lit) Color.argb(
                0x22, (dR * 0.6f + 255f * 0.4f).toInt(), (dG * 0.6f + 255f * 0.4f).toInt(), (dB * 0.6f + 255f * 0.4f).toInt()
            ) else 0x0CFFFFFF
            c.drawRoundRect(rect, r, r, pEdge)
        }
        c.restore()
        val sw = context.dpf(0.9f)
        pRim.strokeWidth = sw
        val rimK = if (lit) (1.1f - 0.5f * dLum).coerceIn(0.55f, 1f) else 1f
        pRim.alpha = (255 * strong * rimK).toInt().coerceIn(0, 255)
        rect.inset(sw / 2f, sw / 2f)
        val rr2 = max(0f, r - sw / 2f)
        if (lit && bright > 0f) {
            pShade.strokeWidth = sw * 1.4f
            pShade.color = (bright * 0x2C).toInt() shl 24
            c.drawRoundRect(rect, rr2, rr2, pShade)
        }
        c.drawRoundRect(rect, rr2, rr2, pRim)
        if (lit) {
            pSpecRim.strokeWidth = context.dpf(1.6f)
            pSpecRim.alpha = (255 * (0.35f + 0.5f * (1.05f - dLum)).coerceIn(0f, 0.9f) * strong).toInt().coerceIn(0, 255)
            c.drawRoundRect(rect, rr2, rr2, pSpecRim)
        }
        if (!blurMode) {
            val gi = context.dpf(2.0f)
            pInner.strokeWidth = context.dpf(0.6f)
            rect.inset(gi, gi)
            c.drawRoundRect(rect, max(0f, rr2 - gi), max(0f, rr2 - gi), pInner)
        }
    }

    private fun blur(b: Bitmap, r: Int) {
        val w = b.width
        val h = b.height
        val n = w * h
        if (n < 4) return
        if (px.size != n) {
            px = IntArray(n); tmp = IntArray(n)
        }
        b.getPixels(px, 0, w, 0, 0, w, h)
        pass(px, tmp, w, h, r, true)
        pass(tmp, px, w, h, r, false)
        b.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun pass(s: IntArray, d: IntArray, w: Int, h: Int, r: Int, horiz: Boolean) {
        val lines = if (horiz) h else w
        val len = if (horiz) w else h
        val step = if (horiz) 1 else w
        val div = 2 * r + 1
        for (l in 0 until lines) {
            val base = if (horiz) l * w else l
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val p = s[base + min(len - 1, max(0, i)) * step]
                sr += (p shr 16) and 255; sg += (p shr 8) and 255; sb += p and 255
            }
            for (i in 0 until len) {
                d[base + i * step] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = s[base + min(len - 1, i + r + 1) * step]
                val sub = s[base + max(0, i - r) * step]
                sr += ((add shr 16) and 255) - ((sub shr 16) and 255)
                sg += ((add shr 8) and 255) - ((sub shr 8) and 255)
                sb += (add and 255) - (sub and 255)
            }
        }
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
    var padDp = 7f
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
        if (dark) { bg.tint = 0x2AFFFFFF; bg.baseColor = Color.BLACK }
        bg.interactive = true
        addView(bg, FrameLayout.LayoutParams(MP, MP))
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER
        row.elevation = c.dpf(12)
        addView(row, FrameLayout.LayoutParams(MP, MP))
        val col = if (dark) 0xFFF4F4F8.toInt() else c.glassFg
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
            MotionEvent.ACTION_DOWN -> animate().scaleX(1.08f).scaleY(1.08f).setDuration(140).setInterpolator(DecelerateInterpolator()).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(OvershootInterpolator(2.6f)).start()
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> bg.touch(ev.x, ev.y, true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> bg.touch(ev.x, ev.y, false)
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
    private val fg = if (dark || c.isDark) 0xFFEEF0F4.toInt() else 0xFF2A2A2E.toInt()
    private val ev = ArgbEvaluator()

    init {
        clipChildren = false
        clipToPadding = false
        if (dark) { bar.tint = 0x2AFFFFFF; bar.baseColor = Color.BLACK; thumb.baseColor = Color.BLACK }
        thumb.tint = if (dark || c.isDark) 0x40FFFFFF else 0x38FFFFFF
        thumb.strong = 1.0f
        thumb.interactive = true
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
                iv.padDp = 1f
                col.addView(iv, LinearLayout.LayoutParams(c.dp(36), c.dp(32)))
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

    /** Pindah langsung ke tab i tanpa animasi / callback. */
    fun jump(i: Int) {
        sel = i
        x = tabW * (i + 0.5f)
        target = x
        vel = 0f
        render()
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
                thumb.touch(thumb.width / 2f, thumb.height / 2f, true)
            }
            MotionEvent.ACTION_MOVE -> {
                target = clampX(e.x)
                thumb.touch(thumb.width / 2f, thumb.height / 2f, true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                thumb.touch(thumb.width / 2f, thumb.height / 2f, false)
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
    val sub: List<MI>? = null, val sep: Boolean = false, val danger: Boolean = false, val act: () -> Unit = {}
)

/** FrameLayout yang memaksa kaca (anak pertama) mengikuti ukuran isi. */
class GlassFrame(c: Context) : FrameLayout(c) {
    val glass = GlassView(c)

    init {
        addView(glass, FrameLayout.LayoutParams(MP, MP))
    }

    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, h)
        glass.measure(
            MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
        )
    }
}

/** Efek sentuh menu iOS 27: kapsul highlight lembut + pegas saat dilepas. */
fun pressFx(c: Context, row: View) {
    val d = GradientDrawable()
    d.cornerRadius = c.dpf(18)
    d.setColor(0x00FFFFFF)
    row.background = d
    row.setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                d.setColor(if (c.isDark) 0x2AFFFFFF else 0x1E000000)
                v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                d.setColor(0x00FFFFFF)
                v.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(OvershootInterpolator(3f)).start()
            }
        }
        false
    }
}

fun enterFx(c: Context, row: View, i: Int, fromX: Float = 0f) {
    row.alpha = 0f
    row.translationY = c.dpf(8)
    row.translationX = fromX
    row.animate().alpha(1f).translationY(0f).translationX(0f).setStartDelay(i * 22L).setDuration(300)
        .setInterpolator(DecelerateInterpolator(2f)).start()
}

fun menuRow(c: Context, icon: String?, label: String, checked: Boolean, danger: Boolean, chevron: Boolean, reserve: Boolean): LinearLayout {
    val row = LinearLayout(c)
    row.gravity = Gravity.CENTER_VERTICAL
    row.setPadding(c.dp(12), 0, c.dp(14), 0)
    val col = if (danger) 0xFFFF453A.toInt() else c.cFg
    val ico = icon ?: if (checked) "checkmark" else null
    if (ico != null || reserve) {
        val lead = IconView(c, ico ?: "checkmark")
        lead.color = col
        lead.padDp = 3f
        lead.visibility = if (ico != null) View.VISIBLE else View.INVISIBLE
        row.addView(lead, LinearLayout.LayoutParams(c.dp(28), c.dp(28)))
    }
    val t = c.tv(label, 17f, col)
    t.setPadding(c.dp(12), 0, c.dp(18), 0)
    row.addView(t, LinearLayout.LayoutParams(WC, WC))
    if (chevron) {
        val ch = IconView(c, "chevron.right")
        ch.color = c.cSub
        ch.padDp = 8f
        row.addView(ch, LinearLayout.LayoutParams(c.dp(28), c.dp(28)))
    }
    return row
}

fun menuDivider(c: Context, big: Boolean): View {
    val v = View(c)
    v.setBackgroundColor(if (big) 0x44808080 else 0x30808080)
    val lp = LinearLayout.LayoutParams(MP, if (big) c.dp(2) else 1)
    lp.setMargins(c.dp(if (big) 6 else 50), if (big) c.dp(3) else 0, c.dp(if (big) 6 else 12), if (big) c.dp(3) else 0)
    v.layoutParams = lp
    return v
}

fun glassPanelTint(c: Context): Int = if (c.isDark) 0x990A0A0E.toInt() else 0xA8FFFFFF.toInt()

fun showGlassMenu(root: FrameLayout, src: View, anchor: View, items: List<Pair<String, () -> Unit>>) =
    showGlassMenuMI(root, src, anchor, items.map { MI(it.first, act = it.second) })

/** Menu popup kaca cair: ukuran pas isi, ikon, pemisah, centang, submenu. */
fun showGlassMenuMI(root: FrameLayout, src: View, anchor: View, items: List<MI>) {
    val c = root.context
    val layer = FrameLayout(c)
    layer.isClickable = true
    val box = GlassFrame(c)
    box.glass.source = src
    box.glass.radius = c.dpf(26)
    box.glass.tint = glassPanelTint(c)
    val col = LinearLayout(c)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(c.dp(4), c.dp(6), c.dp(4), c.dp(6))
    col.elevation = c.dpf(12)
    box.addView(col, FrameLayout.LayoutParams(WC, WC))
    fun dismiss() {
        box.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(160).withEndAction { root.removeView(layer) }.start()
    }
    fun fill(list: List<MI>, title: String?, back: (() -> Unit)?, fromX: Float = 0f) {
        col.removeAllViews()
        var idx = 0
        if (title != null) {
            val h = LinearLayout(c)
            h.gravity = Gravity.CENTER_VERTICAL
            val ic = IconView(c, "chevron.left")
            ic.padDp = 6f
            h.addView(ic, LinearLayout.LayoutParams(c.dp(30), c.dp(30)))
            h.addView(c.tv(title, 17f, c.cFg, true))
            h.setPadding(c.dp(10), 0, c.dp(20), 0)
            h.setOnClickListener { back?.invoke() }
            col.addView(h, LinearLayout.LayoutParams(WC, c.dp(44)))
            col.addView(menuDivider(c, false))
        }
        val reserve = list.any { it.checked || it.icon != null }
        var prevRow = false
        for (mi in list) {
            if (mi.sep) {
                col.addView(menuDivider(c, true)); prevRow = false
                continue
            }
            if (prevRow) col.addView(menuDivider(c, false))
            val row = menuRow(c, mi.icon, mi.label, mi.checked, mi.danger, mi.sub != null, reserve)
            pressFx(c, row)
            row.setOnClickListener {
                val sb = mi.sub
                if (sb != null) fill(sb, mi.label, { fill(list, title, back, -c.dpf(26)) }, c.dpf(26)) else {
                    row.postDelayed({ dismiss(); mi.act() }, 120)
                }
            }
            col.addView(row, LinearLayout.LayoutParams(WC, c.dp(44)))
            enterFx(c, row, idx++, fromX)
            prevRow = true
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
        box.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380).setInterpolator(Spring.snappy()).start()
        GlassHub.kick(500)
    }
}

/**
 * Tombol kaca ala GlassButtonStyle (.glass) dan GlassProminentButtonStyle (.glassProminent):
 * prominent = kaca ber-tint biru (aksi utama), biasa = kaca bening. Interactive: cahaya mengikuti jari + pegas.
 */
fun glassButton(c: Context, label: String, prominent: Boolean, danger: Boolean = false, onClick: () -> Unit = {}): FrameLayout {
    val f = FrameLayout(c)
    f.clipChildren = false
    val g = GlassView(c)
    g.interactive = true
    g.elevation = c.dpf(1)
    g.tint = when {
        prominent && danger -> 0xE0FF3B30.toInt()
        prominent -> 0xE00A84FF.toInt()
        c.isDark -> 0x33FFFFFF
        else -> 0x1F000000
    }
    f.addView(g, FrameLayout.LayoutParams(MP, MP))
    val col = when {
        prominent -> Color.WHITE
        danger -> 0xFFFF3B30.toInt()
        else -> c.cFg
    }
    val t = c.tv(label, 16f, col, prominent)
    t.gravity = Gravity.CENTER
    t.elevation = c.dpf(4)
    f.addView(t, FrameLayout.LayoutParams(MP, MP))
    f.setOnClickListener { onClick() }
    f.setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                g.touch(e.x, e.y, true)
                v.animate().scaleX(1.05f).scaleY(1.05f).setDuration(140).setInterpolator(DecelerateInterpolator()).start()
            }
            MotionEvent.ACTION_MOVE -> g.touch(e.x, e.y, true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                g.touch(e.x, e.y, false)
                v.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(OvershootInterpolator(2.6f)).start()
            }
        }
        false
    }
    return f
}
