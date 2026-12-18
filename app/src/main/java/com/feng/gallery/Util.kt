package com.feng.gallery

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Outline
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max

val BLUE: Int = 0xFF0A84FF.toInt()
const val MP = ViewGroup.LayoutParams.MATCH_PARENT
const val WC = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Number): Float = v.toFloat() * resources.displayMetrics.density
val Context.isDark: Boolean
    get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
val Context.cBg: Int get() = if (isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
val Context.cFg: Int get() = if (isDark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
val Context.cSub: Int get() = if (isDark) 0xFF9A9AA0.toInt() else 0xFF6E6E73.toInt()
val Context.cGroupBg: Int get() = if (isDark) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt()
val Context.cRow: Int get() = if (isDark) 0xFF2C2C2E.toInt() else 0xFFFFFFFF.toInt()
val Context.cCard: Int get() = if (isDark) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt()

fun Context.tv(t: String, sp: Float, col: Int = cFg, bold: Boolean = false): TextView {
    val v = TextView(this)
    v.text = t
    v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    v.setTextColor(col)
    if (bold) v.typeface = Typeface.DEFAULT_BOLD
    return v
}

/** Umpan balik sentuh iOS 27: mengecil sedikit lalu memantul kembali. */
fun View.springPress(scale: Float = 0.96f) {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(scale).scaleY(scale).setDuration(110).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(android.view.animation.OvershootInterpolator(2.6f)).start()
        }
        false
    }
}

fun View.round(r: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(v: View, o: Outline) {
            o.setRoundRect(0, 0, v.width, v.height, r)
        }
    }
    clipToOutline = true
}

fun fmt(pattern: String, t: Long): String = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(t))

fun fmtDur(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

fun rangeText(lo: Long, hi: Long): String {
    val c1 = Calendar.getInstance().apply { timeInMillis = lo }
    val c2 = Calendar.getInstance().apply { timeInMillis = hi }
    val sameYear = c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR)
    return when {
        sameYear && c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR) -> fmt("MMM d, yyyy", lo)
        sameYear && c1.get(Calendar.MONTH) == c2.get(Calendar.MONTH) -> fmt("MMM d", lo) + "\u2013" + fmt("d, yyyy", hi)
        else -> fmt("MMM d, yyyy", lo) + " \u2013 " + fmt("MMM d, yyyy", hi)
    }
}

fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60000
    return when {
        m < 1 -> "now"
        m < 60 -> "$m min. ago"
        m < 1440 -> "${m / 60} h ago"
        else -> fmt("MMM d, HH:mm", t)
    }
}

class Media(
    val id: Long, val video: Boolean, val date: Long, val added: Long, val dur: Long, val name: String,
    val bucket: String, val path: String, val size: Long, val w: Int, val h: Int, val mime: String
) {
    val uri: Uri
        get() = ContentUris.withAppendedId(
            if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id
        )
}

object Store {
    private lateinit var p: SharedPreferences
    fun init(c: Context) {
        p = c.getSharedPreferences("gal", Context.MODE_PRIVATE)
    }

    private fun raw(k: String): Set<String> = p.getStringSet(k, emptySet()) ?: emptySet()
    fun ids(k: String): Set<Long> = raw(k).mapNotNull { it.toLongOrNull() }.toSet()
    fun has(k: String, id: Long): Boolean = raw(k).contains(id.toString())
    fun toggle(k: String, id: Long): Boolean {
        val s = HashSet<String>(raw(k))
        val on = s.add(id.toString())
        if (!on) s.remove(id.toString())
        p.edit().putStringSet(k, s).apply()
        return on
    }

    fun add(k: String, l: Collection<Long>) {
        val s = HashSet<String>(raw(k))
        l.forEach { s.add(it.toString()) }
        p.edit().putStringSet(k, s).apply()
    }

    fun remove(k: String, l: Collection<Long>) {
        val s = HashSet<String>(raw(k))
        l.forEach { s.remove(it.toString()) }
        p.edit().putStringSet(k, s).apply()
    }

    fun get(k: String): String = p.getString(k, "") ?: ""
    fun put(k: String, v: String) {
        p.edit().putString(k, v).apply()
    }

    fun recent(k: String): List<Long> = get(k).split(",").mapNotNull { it.toLongOrNull() }
    fun pushRecent(k: String, ids: List<Long>) {
        val cur = recent(k).toMutableList()
        for (id in ids) {
            cur.remove(id); cur.add(0, id)
        }
        put(k, cur.take(120).joinToString(","))
    }

    // ---- Shared Albums (lokal) ----
    fun albums(): JSONObject = try {
        JSONObject(get("sa").ifEmpty { "{}" })
    } catch (e: Exception) {
        JSONObject()
    }

    fun albumNames(): List<String> = albums().keys().asSequence().toList()
    fun albumIds(name: String): List<Long> {
        val a = albums().optJSONArray(name) ?: return emptyList()
        return (0 until a.length()).map { a.getLong(it) }
    }

    fun newAlbum(name: String) {
        val o = albums()
        if (!o.has(name)) {
            o.put(name, JSONArray())
            put("sa", o.toString())
        }
    }

    fun renameAlbum(old: String, new: String) {
        if (old == new || new.isBlank()) return
        val o = albums()
        val arr = o.optJSONArray(old) ?: return
        o.remove(old)
        o.put(new, arr)
        put("sa", o.toString())
        val e = get("exp_$old")
        if (e.isNotEmpty()) put("exp_$new", e)
    }

    fun deleteAlbum(name: String) {
        val o = albums()
        o.remove(name)
        put("sa", o.toString())
    }

    fun pruneExpiredAlbums() {
        val now = System.currentTimeMillis()
        for (n in albumNames()) {
            val e = get("exp_$n").toLongOrNull() ?: continue
            if (e in 1 until now) deleteAlbum(n)
        }
    }

    fun retention(): Int = get("ret").toIntOrNull()?.coerceIn(1, 365) ?: 30
    fun deletedAt(id: Long): Long = get("dt_$id").toLongOrNull() ?: 0L
    fun daysLeft(id: Long): Int {
        var t = deletedAt(id)
        if (t == 0L) {
            t = System.currentTimeMillis(); put("dt_$id", t.toString())
        }
        val left = retention() - ((System.currentTimeMillis() - t) / 86400000L).toInt()
        return left.coerceAtLeast(0)
    }

    fun addToAlbum(name: String, ids: List<Long>) {
        val o = albums()
        val cur = albumIds(name).toMutableList()
        val add = ids.filter { it !in cur }
        cur.addAll(add)
        o.put(name, JSONArray(cur))
        put("sa", o.toString())
        if (add.isNotEmpty()) log(name, add)
    }

    fun activity(): JSONArray = try {
        JSONArray(get("act").ifEmpty { "[]" })
    } catch (e: Exception) {
        JSONArray()
    }

    fun saveActivity(a: JSONArray) = put("act", a.toString())

    private fun log(album: String, ids: List<Long>) {
        val old = activity()
        val n = JSONArray()
        n.put(
            JSONObject().put("album", album).put("count", ids.size).put("t", System.currentTimeMillis())
                .put("ids", JSONArray(ids.take(3))).put("react", "").put("cm", JSONArray())
        )
        for (i in 0 until old.length()) n.put(old.get(i))
        saveActivity(n)
    }
}

object Repo {
    @Volatile
    var all: List<Media> = emptyList()

    fun load(c: Context) {
        val out = ArrayList<Media>()
        val proj = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
        )
        val sel = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
        try {
            c.contentResolver.query(MediaStore.Files.getContentUri("external"), proj, sel, arrayOf("1", "3"), null)?.use { q ->
                while (q.moveToNext()) {
                    val taken = q.getLong(3)
                    val added = q.getLong(4)
                    out.add(
                        Media(
                            q.getLong(0), q.getInt(1) == 3, if (taken > 0) taken else added * 1000, added * 1000,
                            q.getLong(5), q.getString(2) ?: "", q.getString(11) ?: "", q.getString(10) ?: "",
                            q.getLong(6), q.getInt(7), q.getInt(8), q.getString(9) ?: ""
                        )
                    )
                }
            }
        } catch (e: Exception) {
        }
        out.sortByDescending { it.date }
        all = out
    }

    fun visible(): List<Media> {
        val h = Store.ids("hid")
        val d = Store.ids("del")
        return all.filter { it.id !in h && it.id !in d }
    }

    fun duplicate(c: Context, m: Media): Boolean {
        return try {
            val v = ContentValues()
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, "COPY_" + System.currentTimeMillis() + "_" + m.name)
            v.put(MediaStore.MediaColumns.MIME_TYPE, m.mime)
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, if (m.video) "Movies/Gallery" else "Pictures/Gallery")
            v.put(MediaStore.MediaColumns.IS_PENDING, 1)
            val base = if (m.video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val uri = c.contentResolver.insert(base, v) ?: return false
            c.contentResolver.openInputStream(m.uri)?.use { i -> c.contentResolver.openOutputStream(uri)?.use { o -> i.copyTo(o) } }
            v.clear()
            v.put(MediaStore.MediaColumns.IS_PENDING, 0)
            c.contentResolver.update(uri, v, null, null)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun saveBitmap(c: Context, bmp: Bitmap): Uri? {
        val v = ContentValues()
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, "IMG_" + System.currentTimeMillis() + ".jpg")
        v.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Gallery")
        v.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val uri = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return null
        c.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        v.clear()
        v.put(MediaStore.MediaColumns.IS_PENDING, 0)
        c.contentResolver.update(uri, v, null, null)
        Store.pushRecent("re", listOf(ContentUris.parseId(uri)))
        return uri
    }
}

object Thumbs {
    val h = Handler(Looper.getMainLooper())
    val cache = object : LruCache<Long, Bitmap>(24 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount / 1024
    }
    private val pool = Executors.newFixedThreadPool(3)
    private val poolBig = Executors.newFixedThreadPool(2)
    val big = object : LruCache<Long, Bitmap>(24 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount / 1024
    }

    /** Thumbnail lebih besar (untuk kartu Years / tile besar). */
    fun loadBig(c: Context, m: Media, iv: ImageView) {
        iv.tag = m.id
        val hit = big.get(m.id)
        if (hit != null) {
            iv.setImageBitmap(hit)
            return
        }
        val small = cache.get(m.id)
        if (small != null) iv.setImageBitmap(small) else iv.setImageDrawable(null)
        poolBig.execute {
            try {
                val raw = c.contentResolver.loadThumbnail(m.uri, Size(720, 720), null)
                val b = if (raw.config == Bitmap.Config.HARDWARE) (raw.copy(Bitmap.Config.ARGB_8888, false) ?: raw) else raw
                big.put(m.id, b)
                h.post {
                    if (iv.tag == m.id) {
                        iv.setImageBitmap(b)
                        GlassHub.kick(150)
                    }
                }
            } catch (e: Throwable) {
            }
        }
    }

    fun load(c: Context, m: Media, iv: ImageView) {
        iv.tag = m.id
        val hit = cache.get(m.id)
        if (hit != null) {
            iv.setImageBitmap(hit)
            return
        }
        iv.setImageDrawable(null)
        pool.execute {
            try {
                val raw = c.contentResolver.loadThumbnail(m.uri, Size(300, 300), null)
                val b = if (raw.config == Bitmap.Config.HARDWARE) (raw.copy(Bitmap.Config.ARGB_8888, false) ?: raw) else raw
                cache.put(m.id, b)
                h.post {
                    if (iv.tag == m.id) {
                        iv.setImageBitmap(b)
                        GlassHub.kick(150)
                    }
                }
            } catch (e: Throwable) {
            }
        }
    }
}

object Full {
    val cache = object : LruCache<Long, Bitmap>(64 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount / 1024
    }
    private val pool = Executors.newFixedThreadPool(2)

    fun decode(c: Context, m: Media, maxPx: Int): Bitmap {
        val src = ImageDecoder.createSource(c.contentResolver, m.uri)
        return ImageDecoder.decodeBitmap(src) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val mx = max(info.size.width, info.size.height)
            if (mx > maxPx) dec.setTargetSampleSize(mx / maxPx + 1)
        }
    }

    fun load(c: Context, m: Media, cb: (Bitmap) -> Unit) {
        val hit = cache.get(m.id)
        if (hit != null) {
            cb(hit)
            return
        }
        pool.execute {
            try {
                val b = if (m.video) {
                    val raw = c.contentResolver.loadThumbnail(m.uri, Size(1280, 1280), null)
                    if (raw.config == Bitmap.Config.HARDWARE) (raw.copy(Bitmap.Config.ARGB_8888, false) ?: raw) else raw
                } else decode(c, m, 2400)
                cache.put(m.id, b)
                Thumbs.h.post { cb(b) }
            } catch (e: Throwable) {
            }
        }
    }
}
