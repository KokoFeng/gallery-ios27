package com.feng.gallery

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

object AppInfo {
    const val DONATE = "https://sociabuzz.com/feng_ios"
    const val TELEGRAM = "https://t.me/ios_by_Feng84"
    const val YOUTUBE = "https://youtube.com/channel/UCz3MvKY8yi6I3ttBelMQ0ww?si=Gg-HZWDbkaSqDmrs"
    const val DEVELOPER = "Feng iOS on Droid / Feng-Dev"
    const val COFFEE_TEXT =
        "Support Feng iOS on Droid by buying me a coffee. Your support keeps me motivated to create and develop more projects. Thank you for supporting my work!"

    fun version(a: MainActivity): String = try {
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: "1.0"
    } catch (e: Exception) {
        "1.0"
    }
}

fun openUrl(a: MainActivity, url: String) {
    try {
        a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        a.toast("Can't open link")
    }
}

// ---------------------------------------------------------------- Buy Me a Coffee (popup paling atas)
fun showCoffeePopup(a: MainActivity) {
    val layer = FrameLayout(a)
    layer.isClickable = true
    layer.elevation = a.dpf(100)
    layer.translationZ = a.dpf(100)
    val dim = View(a)
    dim.setBackgroundColor(0x66000000)
    layer.addView(dim, FrameLayout.LayoutParams(MP, MP))

    val card = GlassFrame(a)
    card.glass.radius = a.dpf(38)
    card.glass.tint = if (a.isDark) 0xEB1C1C1E.toInt() else 0xEBF6F6F8.toInt()
    val col = LinearLayout(a)
    col.orientation = LinearLayout.VERTICAL
    col.gravity = Gravity.CENTER_HORIZONTAL
    col.setPadding(a.dp(22), a.dp(26), a.dp(22), a.dp(18))
    col.elevation = a.dpf(12)

    // ikon cangkir kopi
    val badge = FrameLayout(a)
    badge.background = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, intArrayOf(0xFFFFB340.toInt(), 0xFFFF7A00.toInt())
    ).apply { cornerRadius = a.dpf(18) }
    val ic = IconView(a, "cup.and.saucer.fill")
    ic.color = Color.WHITE
    ic.padDp = 15f
    badge.addView(ic, FrameLayout.LayoutParams(MP, MP))
    col.addView(badge, LinearLayout.LayoutParams(a.dp(68), a.dp(68)).apply { bottomMargin = a.dp(14) })

    val title = a.tv("Buy Me a Coffee", 21f, a.cFg, true)
    title.gravity = Gravity.CENTER
    col.addView(title, LinearLayout.LayoutParams(MP, WC))
    val msg = a.tv(AppInfo.COFFEE_TEXT, 14f, a.cSub)
    msg.gravity = Gravity.CENTER
    msg.setPadding(0, a.dp(8), 0, a.dp(16))
    col.addView(msg, LinearLayout.LayoutParams(MP, WC))

    // tempat link
    val link = LinearLayout(a)
    link.gravity = Gravity.CENTER
    link.setPadding(a.dp(14), 0, a.dp(14), 0)
    link.background = GradientDrawable().apply {
        setColor(if (a.isDark) 0x33FFFFFF else 0x14000000)
        cornerRadius = a.dpf(24)
    }
    val li = IconView(a, "link")
    li.color = BLUE
    li.padDp = 3f
    link.addView(li, LinearLayout.LayoutParams(a.dp(24), a.dp(24)))
    val lt = a.tv(AppInfo.DONATE, 14f, BLUE, true)
    lt.setPadding(a.dp(6), 0, 0, 0)
    lt.setSingleLine()
    link.addView(lt, LinearLayout.LayoutParams(WC, WC))
    link.springPress(0.97f)
    link.setOnClickListener { openUrl(a, AppInfo.DONATE) }
    col.addView(link, LinearLayout.LayoutParams(MP, a.dp(48)).apply { bottomMargin = a.dp(14) })

    var closed = false
    val holder = arrayOfNulls<() -> Unit>(1)
    val dismiss: () -> Unit = {
        if (!closed) {
            closed = true
            a.sheetStack.remove(holder[0])
            card.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(180).start()
            layer.animate().alpha(0f).setDuration(200).withEndAction { a.root.removeView(layer) }.start()
        }
    }
    holder[0] = dismiss
    a.sheetStack.add(dismiss)

    val br = LinearLayout(a)
    fun btn(label: String, bold: Boolean, act: () -> Unit): TextView {
        val t = a.tv(label, 16f, if (bold) BLUE else a.cFg, bold)
        t.gravity = Gravity.CENTER
        t.background = GradientDrawable().apply {
            setColor(if (a.isDark) 0x33FFFFFF else 0x14000000)
            cornerRadius = a.dpf(24)
        }
        t.springPress(0.95f)
        t.setOnClickListener { act() }
        return t
    }
    br.addView(btn("Not Now", false) { dismiss() }, LinearLayout.LayoutParams(0, a.dp(48), 1f))
    br.addView(btn("Support", true) { openUrl(a, AppInfo.DONATE); dismiss() }, LinearLayout.LayoutParams(0, a.dp(48), 1f).apply { leftMargin = a.dp(8) })
    col.addView(br, LinearLayout.LayoutParams(MP, WC))

    card.addView(col, FrameLayout.LayoutParams(MP, WC))
    layer.addView(card, FrameLayout.LayoutParams((a.resources.displayMetrics.widthPixels * 0.84f).toInt(), WC, Gravity.CENTER))
    a.root.addView(layer, FrameLayout.LayoutParams(MP, MP))
    layer.bringToFront()
    dim.alpha = 0f
    dim.animate().alpha(1f).setDuration(220).start()
    card.alpha = 0f
    card.scaleX = 0.86f; card.scaleY = 0.86f
    card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(Spring.gentle()).start()
    GlassHub.kick(600)
}

// ---------------------------------------------------------------- Settings
fun showSettings(a: MainActivity) {
    val s = ListScreen(a, "Settings") { box -> buildSettings(a, box) }
    s.setBackgroundColor(a.cGroupBg)
    a.push(s)
}

private fun sectionTitle(a: MainActivity, t: String): TextView {
    val v = a.tv(t.uppercase(), 13f, a.cSub)
    v.setPadding(a.dp(18), a.dp(22), a.dp(18), a.dp(8))
    return v
}

private fun footer(a: MainActivity, t: String): TextView {
    val v = a.tv(t, 13f, a.cSub)
    v.setPadding(a.dp(18), a.dp(8), a.dp(18), a.dp(4))
    return v
}

private fun group(a: MainActivity, rows: List<View>): LinearLayout {
    val g = LinearLayout(a)
    g.orientation = LinearLayout.VERTICAL
    g.background = GradientDrawable().apply { setColor(a.cRow); cornerRadius = a.dpf(28) }
    g.round(a.dpf(28))
    for ((i, r) in rows.withIndex()) {
        if (i > 0) {
            val d = View(a)
            d.setBackgroundColor(0x30808080)
            g.addView(d, LinearLayout.LayoutParams(MP, 1).apply { leftMargin = a.dp(64); rightMargin = a.dp(16) })
        }
        g.addView(r, LinearLayout.LayoutParams(MP, WC))
    }
    return g
}

private fun row(
    a: MainActivity, icon: String?, iconBg: Int, title: String, sub: String?, value: String?, chevron: Boolean,
    extra: View? = null, onClick: (() -> Unit)? = null
): LinearLayout {
    val r = LinearLayout(a)
    r.gravity = Gravity.CENTER_VERTICAL
    r.minimumHeight = a.dp(60)
    r.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10))
    if (icon != null) {
        val f = FrameLayout(a)
        f.background = GradientDrawable().apply { setColor(iconBg); cornerRadius = a.dpf(9) }
        val iv = IconView(a, icon)
        iv.color = Color.WHITE
        iv.padDp = 5f
        f.addView(iv, FrameLayout.LayoutParams(MP, MP))
        r.addView(f, LinearLayout.LayoutParams(a.dp(32), a.dp(32)).apply { rightMargin = a.dp(14) })
    }
    val c = LinearLayout(a)
    c.orientation = LinearLayout.VERTICAL
    c.addView(a.tv(title, 17f, a.cFg))
    if (sub != null) c.addView(a.tv(sub, 13f, a.cSub))
    r.addView(c, LinearLayout.LayoutParams(0, WC, 1f))
    if (value != null) r.addView(a.tv(value, 17f, a.cSub))
    if (extra != null) r.addView(extra)
    if (chevron) {
        val ch = IconView(a, "chevron.right")
        ch.color = a.cSub
        ch.padDp = 8f
        r.addView(ch, LinearLayout.LayoutParams(a.dp(26), a.dp(26)))
    }
    if (onClick != null) {
        r.springPress(0.98f)
        r.setOnClickListener { onClick() }
    }
    return r
}

private fun toggleRow(a: MainActivity, icon: String, bg: Int, title: String, key: String, get: () -> Boolean, set: (Boolean) -> Unit): LinearLayout {
    val sw = Switch(a)
    sw.isChecked = get()
    sw.setOnCheckedChangeListener { _, on ->
        set(on)
        Store.put(key, if (on) "1" else "0")
        GlassHub.kick(600)
    }
    return row(a, icon, bg, title, null, null, false, sw) { sw.toggle() }
}

private fun buildSettings(a: MainActivity, box: LinearLayout) {
    // Support
    box.addView(sectionTitle(a, "Support"))
    box.addView(
        group(
            a, listOf(
                row(a, "cup.and.saucer.fill", 0xFFFF9500.toInt(), "Buy Me a Coffee", "sociabuzz.com/feng_ios", null, true) { showCoffeePopup(a) }
            )
        )
    )
    box.addView(footer(a, "Support Feng iOS on Droid by buying me a coffee. Thank you for supporting my work!"))

    // Liquid Glass
    box.addView(sectionTitle(a, "Liquid Glass"))
    box.addView(
        group(
            a, listOf(
                toggleRow(a, "circle.lefthalf.filled", 0xFF5E5CE6.toInt(), "Refraction", "fx_refr", { GlassFx.refraction }) { GlassFx.refraction = it },
                toggleRow(a, "sun.max.fill", 0xFFFF9F0A.toInt(), "Dynamic Lighting", "fx_light", { GlassFx.lighting }) { GlassFx.lighting = it }
            )
        )
    )
    box.addView(footer(a, "Refraction: content behind the glass is subtly distorted.\nDynamic Lighting: reflections and highlights adapt to the background."))

    // About
    box.addView(sectionTitle(a, "About"))
    box.addView(
        group(
            a, listOf(
                row(a, "person.crop.circle", 0xFF0A84FF.toInt(), "Developer", AppInfo.DEVELOPER, null, false),
                row(a, "info.circle", 0xFF8E8E93.toInt(), "App Version", null, AppInfo.version(a), false),
                row(a, "paperplane", 0xFF2AABEE.toInt(), "Telegram", "t.me/ios_by_Feng84", null, true) { openUrl(a, AppInfo.TELEGRAM) },
                row(a, "play.rectangle", 0xFFFF3B30.toInt(), "YouTube", "Feng iOS on Droid", null, true) { openUrl(a, AppInfo.YOUTUBE) }
            )
        )
    )
}
