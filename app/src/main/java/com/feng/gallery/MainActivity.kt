package com.feng.gallery

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast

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
    private lateinit var libCircle: GlassBtn
    private lateinit var segTabs: LiquidTabs
    private lateinit var xBtn: GlassBtn
    private var barMode = 0
    var insetT = 0
    var insetB = 0
    var imeB = 0
    private val stack = ArrayList<View>()
    private var viewer: Viewer? = null
    private var editor: Editor? = null
    private var player: VideoPlayer? = null
    val sheetStack = ArrayList<() -> Unit>()
    private var pendingPerm: List<Media>? = null
    private var expiryAsked = false
    private var pending: (() -> Unit)? = null
    private var pendingDel: List<Media> = emptyList()
    private var pageP = 0f

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Store.init(this)
        GlassFx.load()
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION

        root = FrameLayout(this)
        root.setBackgroundColor(cBg)
        setContentView(root)
        root.setOnApplyWindowInsetsListener { _, ins: WindowInsets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val sb = ins.getInsets(WindowInsets.Type.systemBars())
                insetT = sb.top
                insetB = sb.bottom
                imeB = ins.getInsets(WindowInsets.Type.ime()).bottom
            } else {
                insetT = ins.systemWindowInsetTop
                insetB = ins.stableInsetBottom
                imeB = ins.systemWindowInsetBottom
            }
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
        // bar alternatif: [Library] [Years | Months | All] [Search] / [Years | Months | All] [X]
        val ds: (Canvas) -> Unit = { c -> if (pageP < 0.5f) lib.stage.draw(c) else col.stage.draw(c) }
        val sw = resources.displayMetrics.widthPixels
        val segTab = Math.min(dp(90) * 3, sw - dp(158)) / 3
        libCircle = GlassBtn(this, pages, 52, 52, listOf("photo.on.rectangle"))
        libCircle.bg.drawSource = ds
        libCircle.icons[0].color = BLUE
        libCircle.icons[0].padDp = 11f
        segTabs = LiquidTabs(this, listOf("Years", "Months", "All"), listOf(null, null, null), segTab, dp(52), false, { }, { i -> setLibraryMode(i) })
        segTabs.setSource(pages, ds)
        segTabs.jump(2)
        xBtn = GlassBtn(this, pages, 52, 52, listOf("xmark"))
        xBtn.bg.drawSource = ds
        tabLayer.addView(libCircle, libCircle.params(Gravity.BOTTOM or Gravity.START, dp(14), 0, 0, dp(16)))
        tabLayer.addView(segTabs, FrameLayout.LayoutParams(segTab * 3, dp(52), Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = dp(74); bottomMargin = dp(16)
        })
        tabLayer.addView(xBtn, xBtn.params(Gravity.BOTTOM or Gravity.END, 0, 0, dp(14), dp(16)))
        for (v in listOf<View>(libCircle, segTabs, xBtn)) {
            v.alpha = 0f; v.visibility = View.INVISIBLE; v.scaleX = 0.85f; v.scaleY = 0.85f
        }
        libCircle.icons[0].setOnClickListener { barMode = 0; applyBar() }
        xBtn.icons[0].setOnClickListener { segTabs.select(2); setLibraryMode(2) }
        baseLayer.addView(tabLayer, FrameLayout.LayoutParams(MP, MP))

        root.addView(baseLayer, FrameLayout.LayoutParams(MP, MP))
        root.addView(screens, FrameLayout.LayoutParams(MP, MP))
        root.addView(viewerLayer, FrameLayout.LayoutParams(MP, MP))
        onPage(0f)

        if (hasPerm()) {
            reload()
            runSetup()
        } else askMediaAccess(true)
    }

    /** Urutan setup: izin file (sekali) -> popup Buy Me a Coffee (sekali). */
    private fun runSetup() {
        askFilesAccessOnce { askCoffeeOnce() }
    }

    /** Popup dukungan tampil paling atas, hanya sekali saat setup. Bisa dibuka lagi dari Settings. */
    private fun askCoffeeOnce() {
        if (Store.get("setup_coffee") == "1") return
        Store.put("setup_coffee", "1")
        root.postDelayed({ showCoffeePopup(this) }, 500)
    }

    fun openSettings() {
        if (stack.any { it is ListScreen && it.title == "Settings" }) return
        showSettings(this)
    }

    /** Setup awal: alert izin ala iOS (ikon aplikasi + Don't Allow / Allow) sebelum dialog izin sistem. */
    private fun askMediaAccess(first: Boolean) {
        root.post {
            if (first) {
                showAlert(
                    this, "\u201CPhotos\u201D Would Like to Access Your Photos",
                    "Photos needs access to your photos and videos to show your Library, Collections, and Search.",
                    listOf(
                        AlertBtn("Don't Allow", act = { askMediaAccess(false) }),
                        AlertBtn("Allow", bold = true) { requestPermissions(permList(), 1) }
                    ), true
                )
            } else {
                showAlert(
                    this, "Access Needed",
                    "Photos can't show your library without access. You can allow it in Settings.",
                    listOf(
                        AlertBtn("Not Now"),
                        AlertBtn("Open Settings", bold = true) {
                            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                        }
                    ), true
                )
            }
        }
    }

    /** Setup tahap 2 (sekali saja): izin "Akses semua file" supaya hapus permanen tanpa dialog sistem. */
    private fun askFilesAccessOnce(next: () -> Unit) {
        if (Build.VERSION.SDK_INT < 30 || android.os.Environment.isExternalStorageManager() || Store.get("setup_files") == "1") {
            next()
            return
        }
        Store.put("setup_files", "1")
        root.postDelayed({
            showAlert(
                this, "Delete Without Prompts?",
                "Allow access to all files so Photos can delete permanently without the system dialog. You can skip this.",
                listOf(
                    AlertBtn("Not Now") { next() },
                    AlertBtn("Allow", bold = true) {
                        startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                        next()
                    }
                ), true
            )
        }, 1200)
    }

    fun showSaved(b: android.graphics.Bitmap) {
        showSavedSheet(this, b) { goToLibraryEnd() }
    }

    fun goToLibraryEnd() {
        closeViewer()
        while (stack.isNotEmpty()) pop()
        lib.changeViewMode(2)
        barMode = 0
        applyBar()
        tabs.select(0)
        segTabs.jump(2)
        lib.scrollToEnd()
    }

    private fun relayout() {
        (tabs.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetB + dp(16)
        (searchBtn.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetB + dp(16)
        (libCircle.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetB + dp(16)
        (segTabs.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetB + dp(16)
        (xBtn.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetB + dp(16)
        lib.applyInsets()
        col.applyInsets()
        for (v in stack) {
            if (v is MediaScreen) v.applyInsets()
            if (v is ListScreen) v.applyInsets()
            if (v is SearchScreen) v.applyInsets()
        }
        tabLayer.requestLayout()
    }

    private fun permList(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO")
        else arrayOf("android.permission.READ_EXTERNAL_STORAGE")

    private fun hasPerm() = permList().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (hasPerm()) {
            reload()
            runSetup()
        } else askMediaAccess(false)
    }

    fun reload() {
        Thread {
            Repo.load(this)
            Thumbs.h.post { refreshAll(); checkExpired() }
        }.start()
    }

    fun refreshAll() {
        Store.pruneExpiredAlbums()
        lib.refresh()
        col.refresh()
        for (v in stack) {
            if (v is MediaScreen) v.refresh()
            if (v is ListScreen) v.refresh()
        }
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

    private fun fade(v: View, on: Boolean) {
        v.animate().cancel()
        if (on) {
            v.visibility = View.VISIBLE
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(OvershootInterpolator(1.4f)).start()
        } else {
            v.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(180).withEndAction { v.visibility = View.INVISIBLE }.start()
        }
    }

    private fun applyBar() {
        val m = barMode
        fade(tabs, m == 0)
        fade(libCircle, m == 1)
        fade(segTabs, m >= 1)
        fade(searchBtn, m <= 1)
        fade(xBtn, m == 2)
        segTabs.animate().translationX(if (m == 2) -dp(60).toFloat() else 0f).setDuration(320).setInterpolator(DecelerateInterpolator(2f)).start()
        GlassHub.kick(500)
    }

    /** Dipanggil saat Library di-scroll: ke atas (foto lama) -> bar Years/Months/All, ke bawah -> tab biasa. */
    fun onLibScroll(up: Boolean) {
        if (stack.isNotEmpty() || pageP > 0.5f || lib.selecting) return
        if (barMode == 0 && up) {
            barMode = 1; applyBar()
        } else if (barMode == 1 && !up) {
            barMode = 0; applyBar()
        }
    }

    /** 0 = Years, 1 = Months, 2 = All */
    fun setLibraryMode(i: Int) {
        lib.changeViewMode(i)
        val nm = if (i == 2) 1 else 2
        if (barMode != nm) {
            barMode = nm; applyBar()
        }
        if (segTabs.sel != i) segTabs.select(i)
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
        v.animate().translationX(0f).setDuration(400).setInterpolator(DecelerateInterpolator(2.4f))
            .withEndAction { if (stack.isNotEmpty()) baseLayer.visibility = View.INVISIBLE }.start()
        val under: View = if (stack.size >= 2) stack[stack.size - 2] else baseLayer
        under.animate().translationX(-root.width * 0.24f).alpha(0.88f).setDuration(400).setInterpolator(DecelerateInterpolator(2.4f)).start()
        GlassHub.kick(450)
    }

    fun pop() {
        if (stack.isEmpty()) return
        val v = stack.removeAt(stack.lastIndex)
        if (v is SearchScreen) v.hideKeyboard()
        val under: View = if (stack.isNotEmpty()) stack.last() else baseLayer
        under.visibility = View.VISIBLE
        under.animate().translationX(0f).alpha(1f).setDuration(380).setInterpolator(DecelerateInterpolator(2.2f)).start()
        v.animate().translationX(root.width.toFloat()).setDuration(380).setInterpolator(DecelerateInterpolator(2.2f))
            .withEndAction { screens.removeView(v) }.start()
        GlassHub.kick(400)
    }

    fun openCollection(title: String, provider: () -> List<Media>, trash: Boolean): MediaScreen {
        val s = MediaScreen(this, title, false, provider, trash)
        push(s)
        return s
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

    fun openPlayer(m: Media) {
        if (player != null) return
        val p = VideoPlayer(this, m)
        player = p
        viewerLayer.addView(p, FrameLayout.LayoutParams(MP, MP))
        p.alpha = 0f
        p.animate().alpha(1f).setDuration(240).start()
    }

    fun closePlayer() {
        val p = player ?: return
        player = null
        p.release()
        p.animate().alpha(0f).setDuration(180).withEndAction { viewerLayer.removeView(p) }.start()
    }

    override fun onPause() {
        super.onPause()
        player?.pause()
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
            sheetStack.isNotEmpty() -> sheetStack.last().invoke()
            player != null -> closePlayer()
            editor != null -> closeEditor()
            viewer != null -> viewer!!.onBack()
            top is MediaScreen && top.selecting -> top.enterSelect(false)
            top != null -> pop()
            lib.selecting -> lib.enterSelect(false)
            else -> super.onBackPressed()
        }
    }

    // ---- popup preview foto (tekan tahan) ----
    fun showPreview(m: Media, src: View, trashMode: Boolean = false) {
        val layer = FrameLayout(this)
        layer.isClickable = true
        val bg = GlassView(this)
        bg.source = src
        bg.radius = 0f
        bg.blurMode = true
        bg.tint = 0xB8000000.toInt()
        bg.strong = 0f
        bg.elevation = 0f
        layer.addView(bg, FrameLayout.LayoutParams(MP, MP))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.elevation = dpf(12)
        val dm = resources.displayMetrics
        val mw = if (m.w > 0) m.w.toFloat() else 1f
        val mh = if (m.h > 0) m.h.toFloat() else 1f
        val sc = Math.min(dm.widthPixels * 0.72f / mw, dm.heightPixels * 0.33f / mh)
        val card = ImageView(this)
        card.scaleType = ImageView.ScaleType.CENTER_CROP
        card.round(dpf(28))
        val first = Full.cache.get(m.id) ?: Thumbs.cache.get(m.id)
        if (first != null) card.setImageBitmap(first)
        if (first == null || Full.cache.get(m.id) == null) Full.load(this, m) { b -> card.setImageBitmap(b) }
        col.addView(card, LinearLayout.LayoutParams((mw * sc).toInt(), (mh * sc).toInt()))

        val menu = GlassFrame(this)
        menu.glass.source = src
        menu.glass.radius = dpf(28)
        menu.glass.tint = glassPanelTint(this)
        val mc = LinearLayout(this)
        mc.orientation = LinearLayout.VERTICAL
        mc.setPadding(dp(4), dp(6), dp(4), dp(6))
        mc.elevation = dpf(12)
        menu.addView(mc, FrameLayout.LayoutParams(MP, WC))
        fun dismiss() {
            col.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(160).start()
            layer.animate().alpha(0f).setDuration(180).withEndAction { root.removeView(layer) }.start()
        }
        val fav = Store.has("fav", m.id)
        val acts: List<Array<Any>> = if (trashMode) listOf(
            arrayOf("arrow.counterclockwise", "Recover", false, { recover(listOf(m)) }),
            arrayOf("trash", "Delete Permanently", true, { deleteForever(listOf(m)) })
        ) else listOf(
            arrayOf("document.on.document", "Copy", false, {
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newUri(contentResolver, "media", m.uri))
                toast("Disalin")
            }),
            arrayOf("square.and.arrow.up", "Share", false, { share(listOf(m)) }),
            arrayOf("heart", if (fav) "Unfavorite" else "Favorite", false, { Store.toggle("fav", m.id); refreshAll() }),
            arrayOf("plus.square.on.square", "Duplicate", false, {
                Thread {
                    val ok = Repo.duplicate(this, m)
                    Thumbs.h.post { toast(if (ok) "Diduplikasi" else "Gagal menduplikasi"); if (ok) reload() }
                }.start()
            }),
            arrayOf("eye.slash", "Hide", false, { Store.add("hid", listOf(m.id)); refreshAll() }),
            arrayOf("person.2", "Add to Shared Album", false, { pickAlbum(listOf(m)) { } }),
            arrayOf("trash", "Delete", true, { trash(listOf(m)) })
        )
        for ((i, ac) in acts.withIndex()) {
            if (i > 0) mc.addView(menuDivider(this, false))
            val row = menuRow(this, ac[0] as String, ac[1] as String, false, ac[2] as Boolean, false, true)
            @Suppress("UNCHECKED_CAST")
            val fn = ac[3] as () -> Unit
            pressFx(this, row)
            row.setOnClickListener { row.postDelayed({ dismiss(); fn() }, 120) }
            mc.addView(row, LinearLayout.LayoutParams(MP, dp(46)))
            enterFx(this, row, i)
        }
        col.addView(menu, LinearLayout.LayoutParams(dp(256), WC).apply { topMargin = dp(14) })
        layer.addView(col, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))
        layer.setOnClickListener { dismiss() }
        root.addView(layer, FrameLayout.LayoutParams(MP, MP))
        layer.alpha = 0f
        layer.animate().alpha(1f).setDuration(200).start()
        col.scaleX = 0.82f; col.scaleY = 0.82f
        col.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(android.view.animation.OvershootInterpolator(1.3f)).start()
        GlassHub.kick(700)
    }

    // ---- aksi ----
    fun share(l: List<Media>) {
        if (l.isEmpty()) return
        showShareSheet(this, l)
    }

    fun trash(l: List<Media>) {
        if (l.isEmpty()) return
        val now = System.currentTimeMillis().toString()
        for (m in l) Store.put("dt_${m.id}", now)
        Store.add("del", l.map { it.id })
        toast("Dipindah ke Recently Deleted")
        refreshAll()
    }

    /** Popup konfirmasi hapus (liquid glass clear) di dekat tombol trash. */
    fun confirmTrash(l: List<Media>, stage: View, anchor: View, after: () -> Unit) {
        if (l.isEmpty()) return
        val d = Store.retention()
        val one = l.size == 1
        val msg = if (one) "This photo will be moved to Recently Deleted for $d days." else "These photos will be moved to Recently Deleted for $d days."
        showDeletePopup(this, stage, anchor, msg, if (one) "Delete Photo" else "Delete ${l.size} Photos") {
            trash(l); after()
        }
    }

    fun recover(l: List<Media>) {
        Store.remove("del", l.map { it.id })
        refreshAll()
    }

    /** Hapus permanen: action sheet konfirmasi, lalu hapus. */
    fun deleteForever(l: List<Media>) {
        if (l.isEmpty()) return
        val msg = if (l.size == 1) "This photo will be permanently deleted from this device. This action cannot be undone."
        else "These ${l.size} photos will be permanently deleted from this device. This action cannot be undone."
        showActionSheet(this, msg, if (l.size == 1) "Delete Photo" else "Delete ${l.size} Photos") { performDelete(l) }
    }

    fun performDelete(l: List<Media>) {
        if (l.isEmpty()) return
        val ids = l.map { it.id }
        if (Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
            pendingPerm = l
            showAlert(
                this, "Allow Access to All Files",
                "Izinkan akses semua file agar foto bisa dihapus permanen tanpa dialog sistem. Tanpa izin ini Android akan menampilkan dialog konfirmasi.",
                listOf(
                    AlertBtn("Use System Dialog") { pendingPerm = null; systemDelete(l) },
                    AlertBtn("Allow", bold = true) {
                        try {
                            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                        } catch (e: Exception) {
                            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                    }
                ), true
            )
            return
        }
        Thread {
            for (m in l) try {
                contentResolver.delete(m.uri, null, null)
            } catch (e: Exception) {
            }
            Thumbs.h.post {
                Store.remove("del", ids)
                toast("Dihapus permanen")
                reload()
            }
        }.start()
    }

    private fun systemDelete(l: List<Media>) {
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

    override fun onResume() {
        super.onResume()
        val p = pendingPerm
        if (p != null && Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager()) {
            pendingPerm = null
            performDelete(p)
        }
    }

    /** Foto yang melewati masa simpan Recently Deleted (default 30 hari, bisa diubah). */
    fun expired(): List<Media> {
        val ret = Store.retention() * 86400000L
        val now = System.currentTimeMillis()
        return Repo.all.filter { Store.has("del", it.id) && Store.deletedAt(it.id) in 1 until (now - ret) }
    }

    private fun checkExpired() {
        if (expiryAsked) return
        val ex = expired()
        if (ex.isEmpty()) return
        expiryAsked = true
        showAlert(
            this, "Recently Deleted",
            "${ex.size} foto sudah lebih dari ${Store.retention()} hari di Recently Deleted. Hapus permanen sekarang?",
            listOf(AlertBtn("Later"), AlertBtn("Delete", bold = true, danger = true) { performDelete(ex) })
        )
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
        showAlbumPicker(this, l, done)
    }

    private fun search() {
        if (stack.any { it is SearchScreen }) return
        push(SearchScreen(this))
    }
}
