package com.feng.gallery

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {
    lateinit var root: FrameLayout
    private lateinit var baseLayer: FrameLayout
    private lateinit var pages: FrameLayout
    private lateinit var tabLayer: FrameLayout
    private lateinit var screens: FrameLayout
    private lateinit var viewerLayer: FrameLayout
    lateinit var lib: MediaScreen
    private lateinit var col: CollectionsPage
    private lateinit var tabs: LiquidTabs
    private lateinit var searchBtn: GlassBtn
    var insetT = 0
    var insetB = 0
    private val stack = ArrayList<View>()
    private var viewer: Viewer? = null
    private var editor: Editor? = null
    private var pending: (() -> Unit)? = null
    private var pendingDel: List<Media> = emptyList()
    private var pageP = 0f

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Store.init(this)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION

        root = FrameLayout(this)
        root.setBackgroundColor(cBg)
        setContentView(root)
        root.setOnApplyWindowInsetsListener { _, ins: WindowInsets ->
            insetT = ins.systemWindowInsetTop
            insetB = ins.systemWindowInsetBottom
            relayout()
            ins
        }

        baseLayer = FrameLayout(this)
        pages = FrameLayout(this)
        tabLayer = FrameLayout(this)
        tabLayer.clipChildren = false
        tabLayer.clipToPadding = false
        baseLayer.clipChildren = false
        screens = FrameLayout(this)
        viewerLayer = FrameLayout(this)

        lib = MediaScreen(this, "Library", true, { Repo.visible() })
        col = CollectionsPage(this)
        pages.addView(col, FrameLayout.LayoutParams(MP, MP))
        pages.addView(lib, FrameLayout.LayoutParams(MP, MP))
        baseLayer.addView(pages, FrameLayout.LayoutParams(MP, MP))

        tabs = LiquidTabs(this, listOf("Library", "Collections"), listOf("lib", "col"), dp(128), dp(62), false, { p -> onPage(p) }, { })
        tabs.setSource(pages) { c -> if (pageP < 0.5f) lib.stage.draw(c) else col.stage.draw(c) }
        tabLayer.addView(tabs, FrameLayout.LayoutParams(dp(256), dp(62), Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = dp(20); bottomMargin = dp(16)
        })
        searchBtn = GlassBtn(this, pages, 62, 62, listOf("search"))
        searchBtn.bg.drawSource = { c -> if (pageP < 0.5f) lib.stage.draw(c) else col.stage.draw(c) }
        searchBtn.icons[0].setOnClickListener { search() }
        tabLayer.addView(searchBtn, searchBtn.params(Gravity.BOTTOM or Gravity.END, 0, 0, dp(20), dp(16)))
        baseLayer.addView(tabLayer, FrameLayout.LayoutParams(MP, MP))

        root.addView(baseLayer, FrameLayout.LayoutParams(MP, MP))
        root.addView(screens, FrameLayout.LayoutParams(MP, MP))
        root.addView(viewerLayer, FrameLayout.LayoutParams(MP, MP))
        onPage(0f)

        if (hasPerm()) reload() else requestPermissions(permList(), 1)
    }

    private fun relayout() {
        (tabs.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetB + dp(16)
        (searchBtn.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetB + dp(16)
        lib.applyInsets()
        col.applyInsets()
        for (v in stack) if (v is MediaScreen) v.applyInsets()
        tabLayer.requestLayout()
    }

    private fun permList(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO")
        else arrayOf("android.permission.READ_EXTERNAL_STORAGE")

    private fun hasPerm() = permList().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (hasPerm()) reload() else toast("Izin media diperlukan")
    }

    fun reload() {
        Thread {
            Repo.load(this)
            Thumbs.h.post { refreshAll() }
        }.start()
    }

    fun refreshAll() {
        lib.refresh()
        col.refresh()
        for (v in stack) if (v is MediaScreen) v.refresh()
    }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---- tab / halaman ----
    private fun onPage(p: Float) {
        pageP = p
        lib.alpha = 1f - p
        lib.translationX = -p * dp(60)
        lib.visibility = if (p >= 0.99f) View.INVISIBLE else View.VISIBLE
        col.translationX = (1f - p) * dp(40)
        col.visibility = if (p <= 0.01f) View.INVISIBLE else View.VISIBLE
        val light = p > 0.5f && !isDark
        val f = window.decorView.systemUiVisibility
        val nf = if (light) f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        if (nf != f) window.decorView.systemUiVisibility = nf
    }

    fun onSelectMode(s: MediaScreen, on: Boolean) {
        if (s !== lib) return
        if (on) {
            tabLayer.animate().alpha(0f).translationY(dp(90).toFloat()).setDuration(260)
                .withEndAction { if (lib.selecting) tabLayer.visibility = View.INVISIBLE }.start()
        } else {
            tabLayer.visibility = View.VISIBLE
            tabLayer.animate().alpha(1f).translationY(0f).setDuration(320).start()
        }
    }

    // ---- navigasi ----
    fun push(v: View) {
        screens.addView(v, FrameLayout.LayoutParams(MP, MP))
        stack.add(v)
        v.translationX = root.width.toFloat()
        v.animate().translationX(0f).setDuration(340).setInterpolator(DecelerateInterpolator(2f))
            .withEndAction { if (stack.isNotEmpty()) baseLayer.visibility = View.INVISIBLE }.start()
        GlassHub.kick(450)
    }

    fun pop() {
        if (stack.isEmpty()) return
        val v = stack.removeAt(stack.lastIndex)
        baseLayer.visibility = View.VISIBLE
        v.animate().translationX(root.width.toFloat()).setDuration(300).setInterpolator(DecelerateInterpolator(1.5f))
            .withEndAction { screens.removeView(v) }.start()
        GlassHub.kick(400)
    }

    fun openCollection(title: String, provider: () -> List<Media>, trash: Boolean) {
        push(MediaScreen(this, title, false, provider, trash))
    }

    fun openViewer(list: List<Media>, idx: Int, slide: Boolean) {
        if (viewer != null) return
        val v = Viewer(this, list, idx, slide) { }
        viewer = v
        viewerLayer.addView(v, FrameLayout.LayoutParams(MP, MP))
        v.alpha = 0f; v.scaleX = 0.94f; v.scaleY = 0.94f
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).start()
    }

    fun closeViewer() {
        val v = viewer ?: return
        viewer = null
        v.stop()
        v.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(200).withEndAction { viewerLayer.removeView(v) }.start()
        refreshAll()
    }

    fun openEditor(m: Media) {
        if (editor != null) return
        val e = Editor(this, m) { reload() }
        editor = e
        viewerLayer.addView(e, FrameLayout.LayoutParams(MP, MP))
        e.alpha = 0f
        e.animate().alpha(1f).setDuration(240).start()
    }

    fun closeEditor() {
        val e = editor ?: return
        editor = null
        e.animate().alpha(0f).setDuration(200).withEndAction { viewerLayer.removeView(e) }.start()
    }

    override fun onBackPressed() {
        val top = if (stack.isNotEmpty()) stack.last() else null
        when {
            editor != null -> closeEditor()
            viewer != null -> viewer!!.onBack()
            top is MediaScreen && top.selecting -> top.setSelecting(false)
            top != null -> pop()
            lib.selecting -> lib.setSelecting(false)
            else -> super.onBackPressed()
        }
    }

    // ---- aksi ----
    fun share(l: List<Media>) {
        if (l.isEmpty()) return
        val i = if (l.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, l[0].uri)
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(l.map { it.uri }))
        i.type = "*/*"
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, null))
    }

    fun trash(l: List<Media>) {
        if (l.isEmpty()) return
        Store.add("del", l.map { it.id })
        toast("Dipindah ke Recently Deleted")
        refreshAll()
    }

    fun recover(l: List<Media>) {
        Store.remove("del", l.map { it.id })
        refreshAll()
    }

    fun deleteForever(l: List<Media>) {
        if (l.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 30) {
            pendingDel = l
            val pi = MediaStore.createDeleteRequest(contentResolver, l.map { it.uri })
            startIntentSenderForResult(pi.intentSender, 77, null, 0, 0, 0)
        } else {
            for (m in l) try {
                contentResolver.delete(m.uri, null, null)
            } catch (e: Exception) {
            }
            Store.remove("del", l.map { it.id })
            reload()
        }
    }

    fun authThen(run: () -> Unit) {
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isDeviceSecure) {
            val i = km.createConfirmDeviceCredentialIntent("Photos", "Verifikasi untuk membuka")
            if (i != null) {
                pending = run
                startActivityForResult(i, 88)
                return
            }
        }
        run()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 88) {
            if (res == RESULT_OK) pending?.invoke()
            pending = null
        } else if (req == 77 && res == RESULT_OK) {
            Store.remove("del", pendingDel.map { it.id })
            pendingDel = emptyList()
            reload()
        }
    }

    fun pickAlbum(l: List<Media>, done: () -> Unit) {
        val names = Store.albumNames()
        val items = (names + "New Shared Album\u2026").toTypedArray()
        AlertDialog.Builder(this).setTitle("Add to Shared Album").setItems(items) { _, i ->
            if (i < names.size) {
                Store.addToAlbum(names[i], l.map { it.id })
                toast("Ditambahkan ke ${names[i]}")
                done(); refreshAll()
            } else {
                col.newAlbumDialog { n ->
                    Store.addToAlbum(n, l.map { it.id })
                    done(); refreshAll()
                }
            }
        }.show()
    }

    private fun search() {
        val e = EditText(this)
        e.hint = "Nama, album, bulan, video\u2026"
        e.inputType = InputType.TYPE_CLASS_TEXT
        AlertDialog.Builder(this).setTitle("Search").setView(e)
            .setPositiveButton("Search") { _, _ ->
                val q = e.text.toString().trim().lowercase()
                if (q.isNotEmpty()) openCollection("\u201C$q\u201D", { Repo.visible().filter { matches(it, q) } }, false)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun matches(m: Media, q: String): Boolean {
        if (m.name.lowercase().contains(q) || m.bucket.lowercase().contains(q)) return true
        if (q == "video" || q == "videos") return m.video
        if (q == "foto" || q == "photo" || q == "photos") return !m.video
        val d1 = java.text.SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(java.util.Date(m.date)).lowercase()
        val d2 = java.text.SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(java.util.Date(m.date)).lowercase()
        return d1.contains(q) || d2.contains(q)
    }
}
