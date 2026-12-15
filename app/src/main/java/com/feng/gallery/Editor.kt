package com.feng.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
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
    private var small: Bitmap? = null
    private val undo = ArrayList<Bitmap>()
    private val cv = EditCanvas(a)
    private val stage = FrameLayout(a)
    private var mode = 0
    private var ext = 0.2f
    private var rot = 0f
    private var vp = 0f
    private var hp = 0f
    private val status = a.tv("Memuat…", 14f, a.cSub)
    private val panels = Array(3) { LinearLayout(a) }
    private val bars = ArrayList<SeekBar>()

    init {
        setBackgroundColor(a.cBg)
        stage.setBackgroundColor(a.cBg)
        stage.setPadding(0, a.insetT + a.dp(72), 0, a.insetB + a.dp(250))
        stage.addView(cv, FrameLayout.LayoutParams(MP, MP))
        addView(stage, FrameLayout.LayoutParams(MP, MP))
        val src = FrameLayout(a)
        // top
        val cancel = GlassBtn(a, stage, 92, 46, emptyList(), "Cancel")
        val undoB = GlassBtn(a, stage, 56, 46, emptyList(), "\u21B6")
        val done = GlassBtn(a, stage, 84, 46, emptyList(), "Done")
        done.tv?.setTextColor(BLUE)
        val t = a.insetT + a.dp(10)
        addView(cancel, cancel.params(Gravity.TOP or Gravity.START, a.dp(16), t))
        addView(undoB, undoB.params(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, t))
        addView(done, done.params(Gravity.TOP or Gravity.END, 0, t, a.dp(16)))
        cancel.setOnClickListener { a.closeEditor() }
        undoB.setOnClickListener { if (undo.isNotEmpty()) setBase(undo.removeAt(undo.lastIndex)) }
        done.setOnClickListener { save() }
        addView(status, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))

        // panels
        val holder = FrameLayout(a)
        for (i in 0..2) {
            panels[i].orientation = LinearLayout.VERTICAL
            panels[i].gravity = Gravity.CENTER_HORIZONTAL
            holder.addView(panels[i], FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM))
        }
        // Clean Up
        panels[0].addView(a.tv("Sapu objek yang ingin dihapus", 14f, a.cSub))
        panels[0].addView(seek(100, 35) { cv.brushPx = a.dpf(8 + it * 0.6f) }, LinearLayout.LayoutParams(a.dp(260), WC))
        val remove = GlassBtn(a, stage, 140, 46, emptyList(), "Remove")
        remove.setOnClickListener { runClean() }
        panels[0].addView(remove, LinearLayout.LayoutParams(a.dp(140), a.dp(46)).apply { topMargin = a.dp(8) })
        // Extend
        val er = LinearLayout(a)
        for (f in listOf(10, 20, 35)) {
            val b = GlassBtn(a, stage, 80, 44, emptyList(), "$f%")
            b.setOnClickListener { ext = f / 100f; preview() }
            er.addView(b, LinearLayout.LayoutParams(a.dp(80), a.dp(44)).apply { setMargins(a.dp(6), 0, a.dp(6), 0) })
        }
        panels[1].addView(er)
        val ap1 = GlassBtn(a, stage, 140, 46, emptyList(), "Apply")
        ap1.setOnClickListener { commit() }
        panels[1].addView(ap1, LinearLayout.LayoutParams(a.dp(140), a.dp(46)).apply { topMargin = a.dp(10) })
        // Reframe
        panels[2].addView(a.tv("Straighten", 13f, a.cSub))
        panels[2].addView(seek(60, 30) { rot = (it - 30) / 1f; preview() }, LinearLayout.LayoutParams(a.dp(280), WC))
        panels[2].addView(a.tv("Vertical", 13f, a.cSub))
        panels[2].addView(seek(60, 30) { vp = (it - 30) / 30f; preview() }, LinearLayout.LayoutParams(a.dp(280), WC))
        panels[2].addView(a.tv("Horizontal", 13f, a.cSub))
        panels[2].addView(seek(60, 30) { hp = (it - 30) / 30f; preview() }, LinearLayout.LayoutParams(a.dp(280), WC))
        val ap2 = GlassBtn(a, stage, 140, 46, emptyList(), "Apply")
        ap2.setOnClickListener { commit() }
        panels[2].addView(ap2, LinearLayout.LayoutParams(a.dp(140), a.dp(46)).apply { topMargin = a.dp(8) })
        addView(holder, FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM).apply { bottomMargin = a.insetB + a.dp(96) })

        val tabs = LiquidTabs(a, listOf("Clean Up", "Extend", "Reframe"), listOf(null, null, null), a.dp(104), a.dp(54), false, { }, { setMode(it) })
        tabs.setSource(stage, null)
        addView(tabs, FrameLayout.LayoutParams(a.dp(312), a.dp(54), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = a.insetB + a.dp(24) })
        setMode(0)
        Thread {
            try {
                val b = Full.decode(a, m, 2048)
                Thumbs.h.post { setBase(b); status.text = "" }
            } catch (e: Throwable) {
                Thumbs.h.post { status.text = "Gagal memuat foto" }
            }
        }.start()
    }

    private fun seek(max: Int, init: Int, cb: (Int) -> Unit): SeekBar {
        val s = SeekBar(a)
        s.max = max; s.progress = init
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                cb(p)
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        bars.add(s)
        return s
    }

    private fun setBase(b: Bitmap) {
        base = b
        val sc = min(1f, 900f / max(b.width, b.height))
        small = Bitmap.createScaledBitmap(b, max(2, (b.width * sc).toInt()), max(2, (b.height * sc).toInt()), true)
        cv.bmp = b
        rot = 0f; vp = 0f; hp = 0f
        for (i in 1 until bars.size) bars[i].progress = 30
    }

    private fun setMode(i: Int) {
        mode = i
        for (k in 0..2) panels[k].visibility = if (k == i) View.VISIBLE else View.GONE
        cv.painting = i == 0
        base?.let { cv.bmp = it }
        if (i == 1) preview()
    }

    private fun preview() {
        val s = small ?: return
        if (mode == 1) cv.bmp = extendBitmap(s, ext)
        if (mode == 2) cv.bmp = reframeBitmap(s, rot, vp, hp)
    }

    private fun commit() {
        val b = base ?: return
        status.text = "Memproses…"
        val md = mode
        Thread {
            val r = if (md == 1) extendBitmap(b, ext) else reframeBitmap(b, rot, vp, hp)
            Thumbs.h.post { undo.add(b); setBase(r); status.text = ""; setMode(md) }
        }.start()
    }

    private fun runClean() {
        val b = base ?: return
        val mk = cv.mask
        if (mk == null) {
            a.toast("Sapu dulu bagian yang mau dihapus"); return
        }
        status.text = "Memproses…"
        Thread {
            val r = inpaint(b, mk)
            Thumbs.h.post { undo.add(b); setBase(r); status.text = "" }
        }.start()
    }

    private fun save() {
        val b = base ?: return
        status.text = "Menyimpan…"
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
