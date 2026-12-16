package com.feng.gallery

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/** Pemutar video (MediaPlayer + TextureView) dengan kontrol liquid glass clear. */
class VideoPlayer(val a: MainActivity, val m: Media) : FrameLayout(a), TextureView.SurfaceTextureListener {
    private val stage = FrameLayout(a)
    private val tv = TextureView(a)
    private var mp: MediaPlayer? = null
    private var ready = false
    private var muted = false
    private var snap: Bitmap? = null
    private val h = Handler(Looper.getMainLooper())
    private val chrome = FrameLayout(a)
    private val n = 9
    private val frames = ArrayList<ImageView>()
    private val strip = LinearLayout(a)
    private val timeTv = a.tv("0:00 / 0:00", 13f, Color.WHITE, true)
    private var lastIdx = -1
    private var hideAt = 0L

    private val ds: (Canvas) -> Unit = { cv ->
        val s = snap
        if (s != null && ready) {
            try {
                tv.getBitmap(s)
                cv.drawBitmap(s, null, RectF(tv.left.toFloat(), tv.top.toFloat(), tv.right.toFloat(), tv.bottom.toFloat()), null)
            } catch (e: Throwable) {
            }
        }
    }

    private fun gb(w: Int, hh: Int, kinds: List<String>, label: String? = null): GlassBtn {
        val b = GlassBtn(a, stage, w, hh, kinds, label, true)
        b.bg.drawSource = ds
        return b
    }

    private val back = gb(46, 46, listOf("back"))
    private val title = gb(180, 50, emptyList(), "")
    private val right = gb(96, 46, listOf("speaker.wave.2.fill", "ellipsis"))
    private val play = gb(78, 78, listOf("pause.fill"))
    private val outBtn = gb(52, 52, listOf("airplay.video"))
    private val stripBtn = gb(52, 52, listOf("timeline.selection"))

    private val tick = object : Runnable {
        override fun run() {
            val p = mp ?: return
            if (ready) {
                val dur = max(1, p.duration)
                val pos = p.currentPosition
                timeTv.text = fmtDur(pos.toLong()) + " / " + fmtDur(dur.toLong())
                val idx = min(n - 1, (pos.toFloat() / dur * n).toInt())
                if (idx != lastIdx) highlight(idx)
                if (p.isPlaying && hideAt > 0 && System.currentTimeMillis() > hideAt) showChrome(false)
            }
            GlassHub.kick(300)
            h.postDelayed(this, 120)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        stage.setBackgroundColor(Color.BLACK)
        tv.surfaceTextureListener = this
        stage.addView(tv, FrameLayout.LayoutParams(MP, MP, Gravity.CENTER))
        addView(stage, FrameLayout.LayoutParams(MP, MP))
        tv.setOnClickListener { showChrome(chrome.visibility != View.VISIBLE || chrome.alpha < 0.5f) }
        addView(chrome, FrameLayout.LayoutParams(MP, MP))
        chrome.clipChildren = false

        val t = a.insetT + a.dp(8)
        val b = a.insetB + a.dp(18)
        chrome.addView(back, back.params(Gravity.TOP or Gravity.START, a.dp(14), t))
        chrome.addView(title, title.params(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, t))
        title.tv?.textSize = 12f
        title.tv?.text = m.name + "\n" + fmt("d MMM yyyy", m.date)
        chrome.addView(right, right.params(Gravity.TOP or Gravity.END, 0, t, a.dp(14)))
        chrome.addView(play, play.params(Gravity.CENTER))
        chrome.addView(outBtn, outBtn.params(Gravity.BOTTOM or Gravity.START, a.dp(14), 0, 0, b))
        chrome.addView(stripBtn, stripBtn.params(Gravity.BOTTOM or Gravity.END, 0, 0, a.dp(14), b))

        // filmstrip
        val stripW = a.resources.displayMetrics.widthPixels - a.dp(28)
        val fw = stripW / n
        strip.gravity = Gravity.CENTER_VERTICAL
        for (i in 0 until n) {
            val iv = ImageView(a)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setBackgroundColor(0xFF222226.toInt())
            iv.round(a.dpf(8))
            iv.alpha = 0.7f
            frames.add(iv)
            strip.addView(iv, LinearLayout.LayoutParams(fw - a.dp(3), a.dp(58)).apply { setMargins(a.dp(1), 0, a.dp(1), 0) })
        }
        strip.setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) {
                val f = (e.x / v.width).coerceIn(0f, 1f)
                mp?.let { if (ready) it.seekTo((f * it.duration).toInt()) }
                hideAt = System.currentTimeMillis() + 3500
            }
            true
        }
        chrome.addView(strip, FrameLayout.LayoutParams(stripW, a.dp(62), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = b + a.dp(66) })
        chrome.addView(timeTv, FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = b + a.dp(132) })
        timeTv.setShadowLayer(4f, 0f, 1f, Color.BLACK)

        back.icons[0].setOnClickListener { a.closePlayer() }
        play.icons[0].setOnClickListener { toggle() }
        right.icons[0].setOnClickListener {
            muted = !muted
            mp?.setVolume(if (muted) 0f else 1f, if (muted) 0f else 1f)
            right.icons[0].set(if (muted) "speaker.slash.fill" else "speaker.wave.2.fill")
        }
        right.icons[1].setOnClickListener { menu() }
        outBtn.icons[0].setOnClickListener { external() }
        stripBtn.icons[0].setOnClickListener {
            val vis = strip.visibility == View.VISIBLE
            strip.visibility = if (vis) View.INVISIBLE else View.VISIBLE
            timeTv.visibility = strip.visibility
        }
        loadFrames()
    }

    private fun toggle() {
        val p = mp ?: return
        if (!ready) return
        if (p.isPlaying) {
            p.pause(); play.icons[0].set("play.fill"); hideAt = 0
        } else {
            if (p.currentPosition >= p.duration - 200) p.seekTo(0)
            p.start(); play.icons[0].set("pause.fill"); hideAt = System.currentTimeMillis() + 3000
        }
    }

    private fun showChrome(on: Boolean) {
        if (on) {
            chrome.visibility = View.VISIBLE
            chrome.animate().alpha(1f).setDuration(220).start()
            if (mp?.isPlaying == true) hideAt = System.currentTimeMillis() + 3000
        } else {
            hideAt = 0
            chrome.animate().alpha(0f).setDuration(220).withEndAction { if (chrome.alpha < 0.05f) chrome.visibility = View.INVISIBLE }.start()
        }
        GlassHub.kick(300)
    }

    private fun highlight(idx: Int) {
        lastIdx = idx
        for (i in frames.indices) {
            val f = frames[i]
            val on = i == idx
            f.animate().alpha(if (on) 1f else 0.7f).scaleY(if (on) 1.18f else 1f).scaleX(if (on) 1.12f else 1f).setDuration(160).start()
            if (on) f.bringToFront()
        }
    }

    private fun loadFrames() {
        Thread {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(a, m.uri)
                val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: m.dur) * 1000L
                for (i in 0 until n) {
                    val t = dur / n * i + dur / (2 * n)
                    val bmp = r.getScaledFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 180, 240)
                    if (bmp != null) Thumbs.h.post { frames[i].setImageBitmap(bmp) }
                }
            } catch (e: Throwable) {
            } finally {
                try {
                    r.release()
                } catch (e: Throwable) {
                }
            }
        }.start()
    }

    private fun menu() {
        val speeds = listOf(0.5f, 1f, 1.5f, 2f)
        val l = ArrayList<MI>()
        l.add(MI("Speed", icon = "timelapse", sub = speeds.map { sp ->
            MI(if (sp == 1f) "Normal" else "${sp}x") { setSpeed(sp) }
        }))
        l.add(MI("Share", icon = "square.and.arrow.up") { a.share(listOf(m)) })
        l.add(MI("Open with\u2026", icon = "airplay.video") { external() })
        showGlassMenuMI(a.root, stage, right, l)
    }

    private fun setSpeed(sp: Float) {
        val p = mp ?: return
        try {
            val was = p.isPlaying
            p.playbackParams = p.playbackParams.setSpeed(sp)
            if (!was) p.pause()
        } catch (e: Throwable) {
        }
    }

    private fun external() {
        try {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(m.uri, m.mime.ifEmpty { "video/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            a.startActivity(Intent.createChooser(i, null))
        } catch (e: Exception) {
            a.toast("Tidak ada aplikasi pemutar lain")
        }
    }

    fun pause() {
        mp?.let { if (ready && it.isPlaying) it.pause() }
        play.icons[0].set("play.fill")
    }

    fun release() {
        h.removeCallbacks(tick)
        ready = false
        try {
            mp?.release()
        } catch (e: Throwable) {
        }
        mp = null
    }

    // ---- TextureView ----
    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, hh: Int) {
        val p = MediaPlayer()
        mp = p
        try {
            p.setDataSource(a, m.uri)
            p.setSurface(Surface(st))
            p.setOnVideoSizeChangedListener { _, vw, vh -> fit(vw, vh) }
            p.setOnPreparedListener {
                ready = true
                fit(it.videoWidth, it.videoHeight)
                it.start()
                hideAt = System.currentTimeMillis() + 3000
                play.icons[0].set("pause.fill")
            }
            p.setOnCompletionListener {
                play.icons[0].set("play.fill")
                showChrome(true)
                hideAt = 0
            }
            p.setOnErrorListener { _, _, _ ->
                a.toast("Video tidak bisa diputar di sini, membuka pemutar lain")
                external(); a.closePlayer(); true
            }
            p.prepareAsync()
            h.post(tick)
        } catch (e: Exception) {
            a.toast("Video tidak bisa diputar")
            external(); a.closePlayer()
        }
    }

    private fun fit(vw: Int, vh: Int) {
        if (vw <= 0 || vh <= 0) return
        val dm = a.resources.displayMetrics
        val s = min(dm.widthPixels.toFloat() / vw, dm.heightPixels.toFloat() / vh)
        val lp = FrameLayout.LayoutParams((vw * s).toInt(), (vh * s).toInt(), Gravity.CENTER)
        tv.layoutParams = lp
        snap = Bitmap.createBitmap(max(2, (vw * s / 3).toInt()), max(2, (vh * s / 3).toInt()), Bitmap.Config.ARGB_8888)
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, hh: Int) {}
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
}
