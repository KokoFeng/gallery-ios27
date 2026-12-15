package com.feng.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------------- algoritma ----------------

/** Clean Up: isi area yang disapu dengan warna sekitarnya (onion-peel + haluskan). Bukan AI generatif. */
fun inpaint(src: Bitmap, mask: Bitmap): Bitmap {
    val w = src.width
    val h = src.height
    val sc = min(1f, 420f / max(w, h))
    val sw = max(2, (w * sc).toInt())
    val sh = max(2, (h * sc).toInt())
    val small = Bitmap.createScaledBitmap(src, sw, sh, true)
    val mk = Bitmap.createScaledBitmap(mask, sw, sh, true)
    val px = IntArray(sw * sh)
    small.getPixels(px, 0, sw, 0, 0, sw, sh)
    val mp = IntArray(sw * sh)
    mk.getPixels(mp, 0, sw, 0, 0, sw, sh)
    var unk = BooleanArray(sw * sh) { (mp[it] ushr 24) > 30 }
    repeat(2) {
        val n = unk.copyOf()
        for (y in 0 until sh) for (x in 0 until sw) {
            if (!unk[y * sw + x]) continue
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx
                val ny = y + dy
                if (nx in 0 until sw && ny in 0 until sh) n[ny * sw + nx] = true
            }
        }
        unk = n
    }
    val orig = unk.copyOf()
    var left = unk.count { it }
    var guard = 0
    while (left > 0 && guard++ < 600) {
        val idx = ArrayList<Int>()
        val col = ArrayList<Int>()
        for (y in 0 until sh) for (x in 0 until sw) {
            val i = y * sw + x
            if (!unk[i]) continue
            var r = 0; var g = 0; var b = 0; var c = 0
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = x + dx
                val ny = y + dy
                if (nx < 0 || ny < 0 || nx >= sw || ny >= sh) continue
                val j = ny * sw + nx
                if (unk[j]) continue
                val p = px[j]
                r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255; c++
            }
            if (c > 0) {
                idx.add(i); col.add(Color.rgb(r / c, g / c, b / c))
            }
        }
        if (idx.isEmpty()) break
        for (k in idx.indices) {
            px[idx[k]] = col[k]; unk[idx[k]] = false
        }
        left -= idx.size
    }
    repeat(6) {
        val t = px.copyOf()
        for (y in 1 until sh - 1) for (x in 1 until sw - 1) {
            val i = y * sw + x
            if (!orig[i]) continue
            var r = 0; var g = 0; var b = 0
            for (dy in -1..1) for (dx in -1..1) {
                val p = t[(y + dy) * sw + x + dx]
                r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255
            }
            px[i] = Color.rgb(r / 9, g / 9, b / 9)
        }
    }
    val fill = Bitmap.createBitmap(px, sw, sh, Bitmap.Config.ARGB_8888)
    val up = Bitmap.createScaledBitmap(fill, w, h, true)
    val soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(mask, sw, sh, true), w, h, true)
    val layer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val lc = Canvas(layer)
    lc.drawBitmap(up, 0f, 0f, null)
    val pm = Paint()
    pm.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    lc.drawBitmap(soft, 0f, 0f, pm)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val oc = Canvas(out)
    oc.drawBitmap(src, 0f, 0f, null)
    oc.drawBitmap(layer, 0f, 0f, null)
    return out
}

/** Extend: perluas kanvas, tepi diisi pantulan yang diburamkan. */
fun extendBitmap(src: Bitmap, f: Float): Bitmap {
    val w = src.width
    val h = src.height
    val nw = (w * (1 + 2 * f)).toInt()
    val nh = (h * (1 + 2 * f)).toInt()
    val ox = (nw - w) / 2f
    val oy = (nh - h) / 2f
    val bg = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
    val bc = Canvas(bg)
    bc.drawColor(Color.BLACK)
    fun mir(sx: Float, sy: Float, px: Float, py: Float) {
        bc.save(); bc.scale(sx, sy, px, py); bc.drawBitmap(src, ox, oy, null); bc.restore()
    }
    mir(-1f, 1f, ox, 0f); mir(-1f, 1f, ox + w, 0f); mir(1f, -1f, 0f, oy); mir(1f, -1f, 0f, oy + h)
    mir(-1f, -1f, ox, oy); mir(-1f, -1f, ox + w, oy); mir(-1f, -1f, ox, oy + h); mir(-1f, -1f, ox + w, oy + h)
    val tiny = Bitmap.createScaledBitmap(bg, max(2, nw / 24), max(2, nh / 24), true)
    val out = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawBitmap(tiny, null, Rect(0, 0, nw, nh), Paint(Paint.FILTER_BITMAP_FLAG))
    c.drawBitmap(src, ox, oy, null)
    return out
}

/** Reframe: straighten + perspektif vertikal/horizontal, otomatis di-zoom agar tidak ada sudut kosong. */
fun reframeBitmap(src: Bitmap, rot: Float, v: Float, hz: Float): Bitmap {
    val w = src.width.toFloat()
    val h = src.height.toFloat()
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val s0 = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
    val iv = abs(v) * 0.15f * w
    val ih = abs(hz) * 0.15f * h
    val d = s0.copyOf()
    if (v > 0) {
        d[0] = iv; d[2] = w - iv
    } else if (v < 0) {
        d[4] = w - iv; d[6] = iv
    }
    if (hz > 0) {
        d[1] = ih; d[7] = h - ih
    } else if (hz < 0) {
        d[3] = ih; d[5] = h - ih
    }
    val m = Matrix()
    m.setPolyToPoly(s0, 0, d, 0, 4)
    m.postRotate(rot, w / 2f, h / 2f)
    val th = Math.toRadians(abs(rot).toDouble())
    var s = (cos(th) + sin(th) * max(w / h, h / w)).toFloat()
    s *= 1f + max(abs(v), abs(hz)) * 0.35f
    m.postScale(s, s, w / 2f, h / 2f)
    Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
    return out
}


/** Adjust: exposure/brightness/contrast/saturation + filter preset (ColorMatrix). */
fun adjustBitmap(src: Bitmap, exp: Float, bri: Float, con: Float, sat: Float, fil: Int): Bitmap {
    val cm = ColorMatrix()
    cm.setSaturation(max(0f, 1f + sat))
    val e = Math.pow(2.0, exp.toDouble()).toFloat()
    val k = (1f + con) * e
    val t = 128f * (1f - (1f + con)) + bri * 100f
    cm.postConcat(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, t, 0f, k, 0f, 0f, t, 0f, 0f, k, 0f, t, 0f, 0f, 0f, 1f, 0f)))
    when (fil) {
        1 -> cm.postConcat(ColorMatrix().apply { setSaturation(0f) })
        2 -> {
            cm.postConcat(ColorMatrix().apply { setSaturation(1.45f) })
            cm.postConcat(ColorMatrix(floatArrayOf(1.1f, 0f, 0f, 0f, -8f, 0f, 1.1f, 0f, 0f, -8f, 0f, 0f, 1.1f, 0f, -8f, 0f, 0f, 0f, 1f, 0f)))
        }
        3 -> cm.postConcat(ColorMatrix(floatArrayOf(1.1f, 0f, 0f, 0f, 6f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0.86f, 0f, -6f, 0f, 0f, 0f, 1f, 0f)))
        4 -> cm.postConcat(ColorMatrix(floatArrayOf(0.88f, 0f, 0f, 0f, -4f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1.12f, 0f, 8f, 0f, 0f, 0f, 1f, 0f)))
    }
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val p = Paint(Paint.FILTER_BITMAP_FLAG)
    p.colorFilter = ColorMatrixColorFilter(cm)
    Canvas(out).drawBitmap(src, 0f, 0f, p)
    return out
}

fun rotateBitmap(src: Bitmap): Bitmap {
    val m = Matrix()
    m.postRotate(90f)
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
}

fun flipBitmap(src: Bitmap): Bitmap {
    val m = Matrix()
    m.postScale(-1f, 1f)
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
}

// ---------------- UI ----------------

class EditCanvas(c: Context) : View(c) {
    var bmp: Bitmap? = null
        set(v) {
            field = v; mask = null; invalidate()
        }
    var mask: Bitmap? = null
    var painting = false
    var brushPx = 60f
    private val pm = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pMask = Paint().apply { colorFilter = PorterDuffColorFilter(0xAA3A8DFF.toInt(), PorterDuff.Mode.SRC_IN) }
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private var lx = 0f
    private var ly = 0f

    private fun fit(): FloatArray {
        val b = bmp ?: return floatArrayOf(1f, 0f, 0f)
        val s = min(width / b.width.toFloat(), height / b.height.toFloat())
        return floatArrayOf(s, (width - b.width * s) / 2f, (height - b.height * s) / 2f)
    }

    override fun onDraw(cv: Canvas) {
        val b = bmp ?: return
        val f = fit()
        cv.save()
        cv.translate(f[1], f[2]); cv.scale(f[0], f[0])
        cv.drawBitmap(b, 0f, 0f, pm)
        mask?.let { cv.drawBitmap(it, 0f, 0f, pMask) }
        cv.restore()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!painting) return false
        val b = bmp ?: return false
        val f = fit()
        val x = (e.x - f[1]) / f[0]
        val y = (e.y - f[2]) / f[0]
        var mk = mask
        if (mk == null) {
            mk = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888); mask = mk
        }
        val c = Canvas(mk)
        pStroke.strokeWidth = brushPx / f[0]
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                c.drawPoint(x, y, pStroke); lx = x; ly = y
            }
            MotionEvent.ACTION_MOVE -> {
                c.drawLine(lx, ly, x, y, pStroke); lx = x; ly = y
            }
        }
        invalidate()
        return true
    }
}

class Editor(val a: MainActivity, val m: Media, val onSaved: () -> Unit) : FrameLayout(a) {
    private var base: Bitmap? = null
    private var first: Bitmap? = null
    private var small: Bitmap? = null
    private val undo = ArrayList<Bitmap>()
    private val redo = ArrayList<Bitmap>()
    private val cv = EditCanvas(a)
    private val stage = FrameLayout(a)
    private var mode = 0
    private var ext = 0.2f
    private var rot = 0f
    private var vp = 0f
    private var hp = 0f
    private var exp = 0f
    private var bri = 0f
    private var con = 0f
    private var sat = 0f
    private var fil = 0
    private val status = a.tv("Memuat\u2026", 14f, a.cSub)
    private val panels = Array(4) { LinearLayout(a) }
    private val adjBars = ArrayList<SeekBar>()
    private val refBars = ArrayList<SeekBar>()

    init {
        setBackgroundColor(a.cBg)
        stage.setBackgroundColor(a.cBg)
        stage.setPadding(0, a.insetT + a.dp(72), 0, a.insetB + a.dp(390))
        stage.addView(cv, FrameLayout.LayoutParams(MP, MP))
        addView(stage, FrameLayout.LayoutParams(MP, MP))
        val t = a.insetT + a.dp(10)
        val cancel = GlassBtn(a, stage, 56, 46, listOf("xmark"))
        val hist = GlassBtn(a, stage, 150, 46, listOf("arrow.uturn.backward", "arrow.uturn.forward", "arrow.counterclockwise"))
        val done = GlassBtn(a, stage, 56, 46, listOf("checkmark"))
        done.icons[0].color = BLUE
        addView(cancel, cancel.params(Gravity.TOP or Gravity.START, a.dp(16), t))
        addView(hist, hist.params(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, t))
        addView(done, done.params(Gravity.TOP or Gravity.END, 0, t, a.dp(16)))
        cancel.icons[0].setOnClickListener { a.closeEditor() }
        hist.icons[0].setOnClickListener {
            val b = base
            if (undo.isNotEmpty() && b != null) {
                redo.add(b); setBase(undo.removeAt(undo.lastIndex))
            }
        }
        hist.icons[1].setOnClickListener {
            val b = base
            if (redo.isNotEmpty() && b != null) {
                undo.add(b); setBase(redo.removeAt(redo.lastIndex))
            }
        }
        hist.icons[2].setOnClickListener {
            val b = base
            val f = first
            if (b != null && f != null && b !== f) {
                undo.add(b); redo.clear(); setBase(f)
            }
        }
        done.icons[0].setOnClickListener { save() }
        addView(status, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))

        val holder = FrameLayout(a)
        for (i in 0..3) {
            panels[i].orientation = LinearLayout.VERTICAL
            panels[i].gravity = Gravity.CENTER_HORIZONTAL
            holder.addView(panels[i], FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM))
        }
        // 0 Adjust
        val aw = LinearLayout.LayoutParams(a.dp(300), a.dp(36))
        panels[0].addView(slider("sun.max", 40, 20, adjBars) { exp = (it - 20) / 20f; preview() }, aw)
        panels[0].addView(slider("sun.max.fill", 40, 20, adjBars) { bri = (it - 20) / 20f; preview() }, aw)
        panels[0].addView(slider("circle.lefthalf.filled", 40, 20, adjBars) { con = (it - 20) / 40f; preview() }, aw)
        panels[0].addView(slider("drop.fill", 40, 20, adjBars) { sat = (it - 20) / 20f; preview() }, aw)
        val tools = LinearLayout(a)
        tools.gravity = Gravity.CENTER_VERTICAL
        val rotB = GlassBtn(a, stage, 48, 44, listOf("rotate.right"))
        rotB.icons[0].setOnClickListener { transform { rotateBitmap(it) } }
        val flipB = GlassBtn(a, stage, 48, 44, listOf("arrow.left.and.right"))
        flipB.icons[0].setOnClickListener { transform { flipBitmap(it) } }
        tools.addView(rotB, LinearLayout.LayoutParams(a.dp(48), a.dp(44)).apply { rightMargin = a.dp(6) })
        tools.addView(flipB, LinearLayout.LayoutParams(a.dp(48), a.dp(44)).apply { rightMargin = a.dp(10) })
        val fi = IconView(a, "camera.filters")
        fi.color = a.cSub
        tools.addView(fi, LinearLayout.LayoutParams(a.dp(34), a.dp(34)))
        val hs = HorizontalScrollView(a)
        hs.isHorizontalScrollBarEnabled = false
        val fr = LinearLayout(a)
        for ((idx, nm) in listOf("Original", "Mono", "Vivid", "Warm", "Cool").withIndex()) {
            val c = a.tv(nm, 14f, a.cFg, true)
            c.setPadding(a.dp(14), a.dp(9), a.dp(14), a.dp(9))
            c.background = GradientDrawable().apply { setColor(a.cCard); cornerRadius = a.dpf(20) }
            c.setOnClickListener { fil = idx; preview() }
            fr.addView(c, LinearLayout.LayoutParams(WC, WC).apply { rightMargin = a.dp(6) })
        }
        hs.addView(fr)
        tools.addView(hs, LinearLayout.LayoutParams(a.dp(190), WC))
        panels[0].addView(tools, LinearLayout.LayoutParams(MP, a.dp(52)).apply { topMargin = a.dp(6); leftMargin = a.dp(12) })
        panels[0].addView(applyBtn(), LinearLayout.LayoutParams(a.dp(140), a.dp(46)).apply { topMargin = a.dp(8) })
        // 1 Clean Up
        panels[1].addView(a.tv("Sapu objek yang ingin dihapus", 14f, a.cSub))
        val bsb = SeekBar(a)
        bsb.max = 100; bsb.progress = 35
        bsb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                cv.brushPx = a.dpf(8 + p * 0.6f)
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        panels[1].addView(bsb, LinearLayout.LayoutParams(a.dp(260), WC))
        val remove = GlassBtn(a, stage, 140, 46, emptyList(), "Remove")
        remove.setOnClickListener { runClean() }
        panels[1].addView(remove, LinearLayout.LayoutParams(a.dp(140), a.dp(46)).apply { topMargin = a.dp(8) })
        // 2 Extend
        val er = LinearLayout(a)
        for (f in listOf(10, 20, 35)) {
            val b = GlassBtn(a, stage, 80, 44, emptyList(), "$f%")
            b.setOnClickListener { ext = f / 100f; preview() }
            er.addView(b, LinearLayout.LayoutParams(a.dp(80), a.dp(44)).apply { setMargins(a.dp(6), 0, a.dp(6), 0) })
        }
        panels[2].addView(er)
        panels[2].addView(applyBtn(), LinearLayout.LayoutParams(a.dp(140), a.dp(46)).apply { topMargin = a.dp(10) })
        // 3 Reframe
        panels[3].addView(slider("rotate.right", 60, 30, refBars) { rot = (it - 30).toFloat(); preview() }, aw)
        panels[3].addView(slider("arrow.up.arrow.down", 60, 30, refBars) { vp = (it - 30) / 30f; preview() }, aw)
        panels[3].addView(slider("arrow.left.and.right", 60, 30, refBars) { hp = (it - 30) / 30f; preview() }, aw)
        panels[3].addView(applyBtn(), LinearLayout.LayoutParams(a.dp(140), a.dp(46)).apply { topMargin = a.dp(8) })
        addView(holder, FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM).apply { bottomMargin = a.insetB + a.dp(104) })

        val tabs = LiquidTabs(
            a, listOf("Adjust", "Clean Up", "Extend", "Reframe"),
            listOf("slider.horizontal.3", "sparkles", "arrow.up.left.and.arrow.down.right", "crop.rotate"),
            a.dp(84), a.dp(62), false, { }, { setMode(it) }
        )
        tabs.setSource(stage, null)
        addView(tabs, FrameLayout.LayoutParams(a.dp(336), a.dp(62), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = a.insetB + a.dp(24) })
        setMode(0)
        Thread {
            try {
                val b = Full.decode(a, m, 2048)
                Thumbs.h.post { first = b; setBase(b); status.text = "" }
            } catch (e: Throwable) {
                Thumbs.h.post { status.text = "Gagal memuat foto" }
            }
        }.start()
    }

    private fun applyBtn(): GlassBtn {
        val b = GlassBtn(a, stage, 140, 46, emptyList(), "Apply")
        b.setOnClickListener { commit() }
        return b
    }

    private fun slider(icon: String, max: Int, init: Int, into: ArrayList<SeekBar>, cb: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(a)
        row.gravity = Gravity.CENTER_VERTICAL
        val ic = IconView(a, icon)
        ic.color = a.cSub
        ic.padDp = 6f
        row.addView(ic, LinearLayout.LayoutParams(a.dp(32), a.dp(32)))
        val s = SeekBar(a)
        s.max = max; s.progress = init
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                cb(p)
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        into.add(s)
        row.addView(s, LinearLayout.LayoutParams(0, WC, 1f))
        return row
    }

    private fun resetParams() {
        rot = 0f; vp = 0f; hp = 0f; exp = 0f; bri = 0f; con = 0f; sat = 0f; fil = 0
        refBars.forEach { it.progress = 30 }
        adjBars.forEach { it.progress = 20 }
        fil = 0
    }

    private fun setBase(b: Bitmap) {
        base = b
        val sc = min(1f, 900f / max(b.width, b.height))
        small = Bitmap.createScaledBitmap(b, max(2, (b.width * sc).toInt()), max(2, (b.height * sc).toInt()), true)
        cv.bmp = b
        resetParams()
        cv.bmp = b
    }

    private fun setMode(i: Int) {
        mode = i
        for (k in 0..3) panels[k].visibility = if (k == i) View.VISIBLE else View.GONE
        cv.painting = i == 1
        base?.let { cv.bmp = it }
        preview()
    }

    private fun preview() {
        val s = small ?: return
        when (mode) {
            0 -> cv.bmp = adjustBitmap(s, exp, bri, con, sat, fil)
            2 -> cv.bmp = extendBitmap(s, ext)
            3 -> cv.bmp = reframeBitmap(s, rot, vp, hp)
        }
    }

    private fun transform(f: (Bitmap) -> Bitmap) {
        val b = base ?: return
        undo.add(b); redo.clear()
        setBase(f(b))
    }

    private fun commit() {
        val b = base ?: return
        status.text = "Memproses\u2026"
        val md = mode
        val e = exp; val br = bri; val c = con; val sa = sat; val fl = fil
        Thread {
            val r = when (md) {
                0 -> adjustBitmap(b, e, br, c, sa, fl)
                2 -> extendBitmap(b, ext)
                else -> reframeBitmap(b, rot, vp, hp)
            }
            Thumbs.h.post { undo.add(b); redo.clear(); setBase(r); status.text = ""; setMode(md) }
        }.start()
    }

    private fun runClean() {
        val b = base ?: return
        val mk = cv.mask
        if (mk == null) {
            a.toast("Sapu dulu bagian yang mau dihapus"); return
        }
        status.text = "Memproses\u2026"
        Thread {
            val r = inpaint(b, mk)
            Thumbs.h.post { undo.add(b); redo.clear(); setBase(r); status.text = ""; setMode(1) }
        }.start()
    }

    private fun save() {
        val b = base ?: return
        status.text = "Menyimpan\u2026"
        Thread {
            val u = Repo.saveBitmap(a, b)
            Thumbs.h.post {
                a.toast(if (u != null) "Tersimpan sebagai foto baru" else "Gagal menyimpan")
                a.closeEditor()
                onSaved()
            }
        }.start()
    }
}
