package com.fullcolors.player

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.text.TextUtils
import android.graphics.drawable.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.*
import android.widget.*
import androidx.core.view.*
import java.util.Locale
import kotlin.math.*

object PlayerUi {
    fun dp(c: Context, v: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics).roundToInt()

    fun dim(c: Context, n: String, fb: Float) =
        c.resources.getIdentifier(n, "dimen", "android").let { if (it > 0) c.resources.getDimensionPixelSize(it) else dp(c, fb) }

    fun box(c: Context, fill: Int, stroke: Int, sw: Int, r: Float) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(c, r).toFloat()
        if (sw > 0) setStroke(dp(c, sw.toFloat()), stroke)
    }

    private var navVisFlag = false
    private var navEmit: (() -> Unit)? = null

    fun barFadeTop() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(0xCC000000.toInt(), 0x8C000000.toInt(), 0x2E000000, 0x00000000)
    )

    fun barFadeBot() = GradientDrawable(
        GradientDrawable.Orientation.BOTTOM_TOP,
        intArrayOf(0xD4000000.toInt(), 0x90000000.toInt(), 0x33000000, 0x00000000)
    )

    fun panelGlass(c: Context, fill: Int, stroke: Int, land: Boolean) = GradientDrawable().apply {
        setColor(fill)
        val r = dp(c, 12f).toFloat()
        cornerRadius = r
        setStroke(dp(c, 1f), stroke)
    }

    fun noteCard(c: Context, p: LinearLayout, title: String?, body: String, compact: Boolean = false) {
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val px = dp(c, if (compact) 8f else 10f)
            val py = dp(c, if (compact) 6f else 8f)
            setPadding(px, py, px, py)
            background = box(c, 0x1AFFFFFF, 0x22FFFFFF, 1, 6f)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(c, if (compact) 5f else 7f)
            }
        }
        if (!title.isNullOrBlank()) {
            card.addView(TextView(c).apply {
                text = title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 10.5f else 11.5f)
                paint.isFakeBoldText = true
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 2f) }
            })
        }
        card.addView(TextView(c).apply {
            text = body
            setTextColor(0xFFD0D0D0.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 9.5f else 10.5f)
            setLineSpacing(dp(c, 1.5f).toFloat(), 1f)
        })
        p.addView(card)
    }

    fun infoCard(
        c: Context,
        p: LinearLayout,
        title: String,
        what: String,
        whenOk: String,
        whenNo: String,
        perf: String
    ) {
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(c, 12f)
            setPadding(pad, dp(c, 10f), pad, dp(c, 10f))
            background = box(c, 0xFF0A0A0C.toInt(), 0x26FFFFFF, 1, 8f)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 10f) }
        }
        card.addView(TextView(c).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 6f) }
        })
        fun row(lbl: String, valText: String, mb: Float = 4f) {
            val tv = TextView(c).apply {
                text = "$lbl: $valText"
                setTextColor(0xFFD8D8D8.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setLineSpacing(dp(c, 2f).toFloat(), 1f)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, mb) }
            }
            card.addView(tv)
        }
        row("Qué hace", what)
        row("Cuándo se nota", whenOk)
        row("Cuándo no aplica", whenNo)
        row("Impacto en fluidez", perf, 0f)
        p.addView(card)
    }

    fun infoSection(c: Context, p: LinearLayout, title: String, desc: String) {
        p.addView(TextView(c).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c, 10f); bottomMargin = dp(c, 2f) }
        })
        p.addView(TextView(c).apply {
            text = desc
            setTextColor(0xFFB8B8B8.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(dp(c, 2f).toFloat(), 1f)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 8f) }
        })
        p.addView(View(c).apply {
            setBackgroundColor(0x16FFFFFF)
            layoutParams = LinearLayout.LayoutParams(-1, dp(c, 1f)).apply { bottomMargin = dp(c, 4f) }
        })
    }

    fun immersive(w: Window, root: View) {
        WindowCompat.setDecorFitsSystemWindows(w, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsControllerCompat(w, root).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN)
        }
        navVisFlag = false
        navEmit?.invoke()
    }

    fun fallbackInsets(c: Context): IntArray {
        val land = c.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val rawSt = if (land) 0 else dim(c, "status_bar_height", 24f)
        val st = if (land) 0 else max(0, rawSt - dp(c, 10f))
        return if (land) intArrayOf(0, 0, 0, 0) else intArrayOf(st, 0, 0, 0)
    }

    fun watchInsets(act: Activity, root: View, onUpd: (Int, Int, Int, Int, Boolean) -> Unit) {
        var lastIns: WindowInsetsCompat? = null
        fun emit() {
            val ins = lastIns
            val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val navFb = dim(act, "navigation_bar_height", 48f)
            val cut = ins?.displayCutout
            val cutTop = cut?.safeInsetTop ?: 0
            val cutLeft = cut?.safeInsetLeft ?: 0
            val cutRight = cut?.safeInsetRight ?: 0
            val sysIgn = ins?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
            val navLive = ins?.getInsets(WindowInsetsCompat.Type.navigationBars())
            val apiVisible = ins?.isVisible(WindowInsetsCompat.Type.navigationBars()) ?: false
            // Android 10 (API 29) can report isVisible=true even when immersive hides the 3 buttons; trust navVisFlag!
            val navOn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) apiVisible else navVisFlag
            // Portrait: nudge ~2-3mm tighter onto the Moto G7 Power notch bottom edge;
            // Landscape: start flush at y=0 and bottom=0 (no top/bottom notch).
            val rawSt = when {
                cutTop > 0 -> cutTop
                (sysIgn?.top ?: 0) > 0 -> sysIgn!!.top
                else -> dim(act, "status_bar_height", 24f)
            }
            val st = if (land) 0 else max(0, rawSt - dp(act, 10f))
            if (land) {
                val liveR = if (navOn) max(navLive?.right ?: 0, navFb) else 0
                onUpd(0, 0, max(cutLeft, 0), max(cutRight, liveR), navOn)
            } else {
                val liveB = if (navOn) max(navLive?.bottom ?: 0, max(sysIgn?.bottom ?: 0, navFb)) else 0
                onUpd(st, liveB, max(cutLeft, 0), max(cutRight, 0), navOn)
            }
        }
        navEmit = ::emit
        val fb = fallbackInsets(act); onUpd(fb[0], fb[1], fb[2], fb[3], false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            lastIns = ins
            emit()
            ins
        }
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            act.window.decorView.setOnSystemUiVisibilityChangeListener { vis ->
                navVisFlag = (vis and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0
                emit()
            }
        }
        ViewCompat.requestApplyInsets(root)
    }

    fun styleSeek(c: Context, bar: SeekBar, trDp: Float, thDp: Float) {
        val h = dp(c, trDp)
        val bg = GradientDrawable().apply { setColor(0x4DFFFFFF.toInt()); setSize(-1, h); cornerRadius = h / 2f }
        val fg = GradientDrawable().apply { setColor(Color.WHITE); setSize(-1, h); cornerRadius = h / 2f }
        bar.progressDrawable = LayerDrawable(arrayOf(bg, ClipDrawable(fg, Gravity.START, ClipDrawable.HORIZONTAL))).apply {
            setId(0, android.R.id.background); setId(1, android.R.id.progress)
            setLayerHeight(0, h); setLayerHeight(1, h)
            setLayerGravity(0, Gravity.CENTER_VERTICAL); setLayerGravity(1, Gravity.CENTER_VERTICAL)
        }
        bar.thumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(Color.WHITE); setSize(dp(c, thDp), dp(c, thDp))
        }
    }

    fun fmtTime(sec: Double): String {
        val t = max(0, abs(sec).toInt()); val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun fmtSpeed(s: Double) =
        if (s == s.toInt().toDouble()) "${s.toInt()}.0x" else String.format(Locale.US, "%.2fx", s).replace("0x", "x")

    private fun icon(c: Context, sz: Float, fn: (Canvas, Float, Float, Paint, Paint) -> Unit) = object : Drawable() {
        val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.STROKE
            strokeWidth = dp(c, 1.8f).toFloat(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        override fun getIntrinsicWidth() = dp(c, sz); override fun getIntrinsicHeight() = dp(c, sz)
        override fun draw(cv: Canvas) = fn(cv, bounds.exactCenterX(), bounds.exactCenterY(), sp, fp)
        override fun setAlpha(a: Int) { sp.alpha = a; fp.alpha = a }
        override fun setColorFilter(cf: ColorFilter?) { sp.colorFilter = cf; fp.colorFilter = cf }
        @Deprecated("Deprecated") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    fun backArrow(c: Context) = icon(c, 22f) { cv, x, y, s, _ ->
        s.strokeWidth = dp(c, 1.9f).toFloat()
        val r = dp(c, 6.2f).toFloat()
        val k = dp(c, 5.4f).toFloat()
        cv.drawLine(x - r, y, x + r, y, s)
        cv.drawLine(x - r, y, x - r + k, y - k, s)
        cv.drawLine(x - r, y, x - r + k, y + k, s)
    }
    fun menuDots(c: Context) = icon(c, 22f) { cv, x, y, _, f ->
        val g = dp(c, 6f).toFloat(); val r = dp(c, 1.8f).toFloat()
        cv.drawCircle(x, y - g, r, f); cv.drawCircle(x, y, r, f); cv.drawCircle(x, y + g, r, f)
    }
    fun slidersIcon(c: Context) = icon(c, 22f) { cv, x, y, s, _ ->
        s.strokeWidth = dp(c, 1.7f).toFloat()
        val sz = dp(c, 18f).toFloat()
        val u = sz / 24f
        val ox = x - sz / 2f
        val oy = y - sz / 2f
        fun px(v: Float) = ox + v * u
        fun py(v: Float) = oy + v * u
        cv.drawLine(px(21f), py(4f), px(14f), py(4f), s)
        cv.drawLine(px(10f), py(4f), px(3f), py(4f), s)
        cv.drawLine(px(21f), py(12f), px(12f), py(12f), s)
        cv.drawLine(px(8f), py(12f), px(3f), py(12f), s)
        cv.drawLine(px(21f), py(20f), px(16f), py(20f), s)
        cv.drawLine(px(12f), py(20f), px(3f), py(20f), s)
        cv.drawLine(px(14f), py(2f), px(14f), py(6f), s)
        cv.drawLine(px(8f), py(10f), px(8f), py(14f), s)
        cv.drawLine(px(16f), py(18f), px(16f), py(22f), s)
    }
    fun lock(c: Context) = icon(c, 20f) { cv, x, y, s, _ ->
        cv.drawRoundRect(RectF(x - dp(c, 6f), y - dp(c, 1f), x + dp(c, 6f), y + dp(c, 7.5f)), dp(c, 2f).toFloat(), dp(c, 2f).toFloat(), s)
        cv.drawArc(RectF(x - dp(c, 3.8f), y - dp(c, 7f), x + dp(c, 3.8f), y + dp(c, 1f)), 180f, 180f, false, s)
    }
    fun edge(c: Context, next: Boolean) = icon(c, 22f) { cv, x, y, s, f ->
        val h = dp(c, 6.5f).toFloat(); val d = if (next) 1f else -1f
        cv.drawLine(x + d * dp(c, 5.5f), y - h, x + d * dp(c, 5.5f), y + h, s)
        cv.drawPath(Path().apply { moveTo(x - d * dp(c, 5f), y - h); lineTo(x + d * dp(c, 2.5f), y); lineTo(x - d * dp(c, 5f), y + h); close() }, f)
    }
    fun skip(c: Context, sec: Int, fwd: Boolean) = icon(c, 26f) { cv, x, y, s, fl ->
        val cy = y + dp(c, 1.2f).toFloat()
        val r = dp(c, 7.6f).toFloat()
        val rc = RectF(x - r, cy - r, x + r, cy + r)
        s.strokeWidth = dp(c, 2.1f).toFloat()
        val sweep = if (fwd) -270f else 270f
        cv.drawArc(rc, -90f, sweep, false, s)
        val topY = cy - r
        val d = if (fwd) 1f else -1f
        val tipX = x + d * dp(c, 5.6f).toFloat()
        val baseX = x - d * dp(c, 0.2f).toFloat()
        val halfH = dp(c, 3.8f).toFloat()
        val path = Path().apply {
            moveTo(tipX, topY)
            lineTo(baseX, topY - halfH)
            lineTo(baseX, topY + halfH)
            close()
        }
        cv.drawPath(path, fl)
    }
    fun play(c: Context, paused: Boolean) = icon(c, 46f) { cv, x, y, s, f ->
        cv.drawCircle(x, y, dp(c, 20f).toFloat(), s)
        if (paused) cv.drawPath(Path().apply { moveTo(x - dp(c, 4.5f), y - dp(c, 7.5f)); lineTo(x + dp(c, 7.5f), y); lineTo(x - dp(c, 4.5f), y + dp(c, 7.5f)); close() }, f)
        else {
            val w = dp(c, 3.4f).toFloat(); val h = dp(c, 6.5f).toFloat(); val g = dp(c, 2.8f).toFloat()
            cv.drawRoundRect(RectF(x - g - w, y - h, x - g, y + h), dp(c, 1f).toFloat(), dp(c, 1f).toFloat(), f)
            cv.drawRoundRect(RectF(x + g, y - h, x + g + w, y + h), dp(c, 1f).toFloat(), dp(c, 1f).toFloat(), f)
        }
    }
    fun aspect(c: Context) = icon(c, 22f) { cv, x, y, s, _ ->
        cv.drawRoundRect(RectF(x - dp(c, 9.5f), y - dp(c, 6.5f), x + dp(c, 9.5f), y + dp(c, 6.5f)), dp(c, 2f).toFloat(), dp(c, 2f).toFloat(), s)
        listOf(-1f, 1f).forEach { d ->
            cv.drawLine(x + d * dp(c, 6f), y, x + d * dp(c, 2.5f), y, s)
            cv.drawLine(x + d * dp(c, 6f), y, x + d * dp(c, 4f), y - dp(c, 2f), s)
            cv.drawLine(x + d * dp(c, 6f), y, x + d * dp(c, 4f), y + dp(c, 2f), s)
        }
    }

    fun plusIcon(c: Context, color: Int = Color.WHITE) = icon(c, 16f) { cv, x, y, s, _ ->
        s.color = color
        val r = dp(c, 5.2f).toFloat()
        cv.drawLine(x - r, y, x + r, y, s)
        cv.drawLine(x, y - r, x, y + r, s)
    }

    fun chipRow(
        c: Context,
        p: LinearLayout,
        lbl: String,
        note: String? = null,
        items: List<String>,
        initIdx: Int,
        onSel: (Int) -> Unit
    ) {
        var cur = initIdx
        val w = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 10f) }
        }
        val hd = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 2f) }
        }
        hd.addView(TextView(c).apply {
            text = lbl; setTextColor(0xFFE0E0E0.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        if (!note.isNullOrBlank()) {
            hd.addView(TextView(c).apply {
                text = note; setTextColor(0xFF787878.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            })
        }
        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(c, 3f), dp(c, 3f), dp(c, 3f), dp(c, 3f))
            background = box(c, 0x3A000000, 0x24FFFFFF, 1, 7f)
        }
        val btns = mutableListOf<TextView>()
        fun paint() {
            btns.forEachIndexed { i, tv ->
                val act = i == cur
                tv.setTextColor(if (act) Color.BLACK else 0xFFA0A0A0.toInt())
                tv.background = if (act) box(c, Color.WHITE, 0, 0, 5f) else null
            }
        }
        items.forEachIndexed { i, title ->
            val tv = TextView(c).apply {
                text = title; gravity = Gravity.CENTER; maxLines = 1
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                layoutParams = LinearLayout.LayoutParams(0, dp(c, 26f), 1f)
                setOnClickListener { cur = i; paint(); onSel(i) }
            }
            btns.add(tv); row.addView(tv)
        }
        paint(); w.addView(hd); w.addView(row); p.addView(w)
    }

    fun toggleNote(c: Context, p: LinearLayout, lbl: String, note: String?, init: Boolean, onTg: (Boolean) -> Unit) {
        var on = init
        val r = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(c, 12f), dp(c, 9f), dp(c, 12f), dp(c, 9f))
            background = box(c, 0xFF0A0A0C.toInt(), 0x26FFFFFF, 1, 8f)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c, 2f); bottomMargin = dp(c, 8f) }
        }
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        col.addView(TextView(c).apply { text = lbl; setTextColor(0xFFE5E5E5.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f) })
        if (!note.isNullOrBlank()) col.addView(TextView(c).apply { text = note; setTextColor(0xFF808080.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f) })
        val st = TextView(c).apply {
            text = if (on) "Activo" else "Off"
            setTextColor(if (on) Color.WHITE else 0xFF888888.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(c, 8f), 0, 0, 0)
        }
        r.addView(col); r.addView(st)
        r.setOnClickListener {
            on = !on
            st.text = if (on) "Activo" else "Off"
            st.setTextColor(if (on) Color.WHITE else 0xFF888888.toInt())
            onTg(on)
        }
        p.addView(r)
    }

    fun presetRow(c: Context, p: LinearLayout, name: String, desc: String, onDel: (() -> Unit)?, onClick: () -> Unit) {
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(c, 12f), dp(c, 9f), dp(c, 8f), dp(c, 9f))
            background = box(c, 0x12FFFFFF, 0x22FFFFFF, 1, 8f)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 7f) }
        }
        val info = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        info.addView(TextView(c).apply { text = name; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f) })
        info.addView(TextView(c).apply { text = desc; setTextColor(0xFF9A9A9A.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f) })
        card.addView(info)
        if (onDel != null) {
            card.addView(TextView(c).apply {
                text = "×"; gravity = Gravity.CENTER; setTextColor(0xFF888888.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                layoutParams = LinearLayout.LayoutParams(dp(c, 32f), dp(c, 32f))
                setOnClickListener { onDel() }
            })
        }
        card.setOnClickListener { onClick() }; p.addView(card)
    }

        fun sliderF(
        c: Context,
        p: LinearLayout,
        lbl: String,
        init: Float,
        mn: Float,
        mx: Float,
        unit: String = "",
        onDrag: (Boolean) -> Unit = {},
        onCommit: () -> Unit = {},
        onCh: (Float) -> Unit
    ) {
        var cur = ((init * 10f).roundToInt() / 10f).coerceIn(mn, mx)
        val steps = ((mx - mn) * 10f).roundToInt()
        fun fmt(v: Float) = (if (v > 0f) "+" else "") + String.format(Locale.US, "%.1f", v) + unit
        val wrap = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 2f) }
        }
        val hd = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(c, 2f), 0, dp(c, 2f), 0)
        }
        val labelTv = TextView(c).apply {
            text = lbl; maxLines = 1; setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setShadowLayer(4f, 0f, 1f, 0xE6000000.toInt())
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val valTv = TextView(c).apply {
            text = fmt(cur); gravity = Gravity.END; maxLines = 1; setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setShadowLayer(4f, 0f, 1f, 0xE6000000.toInt())
        }
        var sb: SeekBar? = null
        fun applyVal(nv: Float) {
            cur = ((nv * 10f).roundToInt() / 10f).coerceIn(mn, mx)
            valTv.text = fmt(cur)
            sb?.progress = ((cur - mn) * 10f).roundToInt().coerceIn(0, steps)
            onCh(cur)
            onCommit()
        }
        fun stepBtn(sym: String, delta: Float) = TextView(c).apply {
            text = sym; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = box(c, 0x66000000, 0x4DFFFFFF, 1, 6f)
            layoutParams = LinearLayout.LayoutParams(dp(c, 26f), dp(c, 24f))
            val rH = Handler(Looper.getMainLooper())
            var ticks = 0
            val rep = object : Runnable {
                override fun run() {
                    if (ticks == 0) onDrag(true)
                    ticks++
                    val mult = if (ticks > 12) 5f else 1f
                    applyVal(cur + delta * mult)
                    rH.postDelayed(this, 55L)
                }
            }
            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        ticks = 0
                        cur = ((cur + delta) * 10f).roundToInt() / 10f
                        cur = cur.coerceIn(mn, mx)
                        valTv.text = fmt(cur)
                        sb?.progress = ((cur - mn) * 10f).roundToInt().coerceIn(0, steps)
                        onCh(cur)
                        rH.removeCallbacks(rep)
                        rH.postDelayed(rep, 300L)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        rH.removeCallbacks(rep)
                        if (ticks > 0) onDrag(false)
                        onCommit()
                        true
                    }
                    else -> false
                }
            }
        }
        valTv.setOnClickListener { applyVal(0f) }
        val barRow = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, dp(c, 26f))
        }
        sb = SeekBar(c).apply {
            max = steps; progress = ((cur - mn) * 10f).roundToInt().coerceIn(0, steps)
            splitTrack = false; setPadding(dp(c, 4f), 0, dp(c, 4f), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(c, 28f), 1f)
            styleSeek(c, this, 5f, 18f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) {
                    if (u) {
                        cur = ((mn * 10f).roundToInt() + v) / 10f
                        valTv.text = fmt(cur)
                        onCh(cur)
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) { onDrag(true) }
                override fun onStopTrackingTouch(s: SeekBar?) { onDrag(false); onCommit() }
            })
        }
        hd.addView(labelTv); hd.addView(valTv)
        barRow.addView(stepBtn("−", -0.1f)); barRow.addView(sb); barRow.addView(stepBtn("+", 0.1f))
        wrap.addView(hd); wrap.addView(barRow); p.addView(wrap)
    }

    fun slider(
        c: Context,
        p: LinearLayout,
        lbl: String,
        init: Int,
        mn: Int,
        mx: Int,
        fmt: (Int) -> String = { "$it" },
        onDrag: (Boolean) -> Unit = {},
        onCh: (Int) -> Unit
    ) {
        val wrap = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 6f) }
        }
        val hd = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(c, 2f), 0, dp(c, 2f), 0)
        }
        val labelTv = TextView(c).apply {
            text = lbl; maxLines = 1; setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setShadowLayer(4f, 0f, 1f, 0xE6000000.toInt())
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val tv = TextView(c).apply {
            text = fmt(init); gravity = Gravity.END
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setShadowLayer(4f, 0f, 1f, 0xE6000000.toInt())
        }
        val sb = SeekBar(c).apply {
            max = mx - mn; progress = init - mn; splitTrack = false
            setPadding(dp(c, 4f), 0, dp(c, 4f), 0)
            layoutParams = LinearLayout.LayoutParams(-1, dp(c, 28f))
            styleSeek(c, this, 5f, 18f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) { val r = v + mn; tv.text = fmt(r); if (u) onCh(r) }
                override fun onStartTrackingTouch(s: SeekBar?) { onDrag(true) }
                override fun onStopTrackingTouch(s: SeekBar?) { onDrag(false) }
            })
        }
        hd.addView(labelTv); hd.addView(tv); wrap.addView(hd); wrap.addView(sb); p.addView(wrap)
    }

    fun toggle(c: Context, p: LinearLayout, lbl: String, init: Boolean, onTg: (Boolean) -> Unit) {
        var on = init
        val r = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(c, 12f), dp(c, 10f), dp(c, 12f), dp(c, 10f))
            background = box(c, 0xFF0A0A0C.toInt(), 0x26FFFFFF, 1, 8f)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c, 4f); bottomMargin = dp(c, 10f) }
        }
        val st = TextView(c).apply { text = if (on) "Activado" else "Apagado"; setTextColor(if (on) Color.WHITE else 0xFF888888.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f) }
        r.addView(TextView(c).apply { text = lbl; setTextColor(0xFFE5E5E5.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        r.addView(st); r.setOnClickListener { on = !on; st.text = if (on) "Activado" else "Apagado"; st.setTextColor(if (on) Color.WHITE else 0xFF888888.toInt()); onTg(on) }; p.addView(r)
    }

    fun preset(c: Context, p: LinearLayout, name: String, desc: String, onClick: () -> Unit) {
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(c, 12f), dp(c, 10f), dp(c, 12f), dp(c, 10f))
            background = box(c, 0x12FFFFFF, 0x22FFFFFF, 1, 8f)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(c, 8f) }
        }
        card.addView(TextView(c).apply { text = name; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f) })
        card.addView(TextView(c).apply { text = desc; setTextColor(0xFF9A9A9A.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f) })
        card.setOnClickListener { onClick() }; p.addView(card)
    }

    fun compactToggle(
        c: Context,
        label: String,
        init: Boolean,
        onCh: (Boolean) -> Unit
    ): LinearLayout {
        var on = init
        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(c, 7f), dp(c, 5f), dp(c, 7f), dp(c, 5f))
            background = box(c, if (on) 0x52FFFFFF else 0x38000000, if (on) 0xAAFFFFFF.toInt() else 0x28FFFFFF, 1, 6f)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            isClickable = true
            isFocusable = true
        }
        val tv = TextView(c).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setShadowLayer(4f, 0f, 1f, 0xEE000000.toInt())
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val st = TextView(c).apply {
            text = if (on) "ON" else "OFF"
            setTextColor(if (on) Color.WHITE else 0xFFBBBBBB.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.8f)
            paint.isFakeBoldText = true
            setShadowLayer(3f, 0f, 1f, 0xEE000000.toInt())
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, 4f) }
        }
        row.addView(tv); row.addView(st)
        row.setOnClickListener {
            on = !on
            st.text = if (on) "ON" else "OFF"
            st.setTextColor(if (on) Color.WHITE else 0xFFBBBBBB.toInt())
            row.background = box(c, if (on) 0x52FFFFFF else 0x38000000, if (on) 0xAAFFFFFF.toInt() else 0x28FFFFFF, 1, 6f)
            onCh(on)
        }
        return row
    }

    fun compactBtn(
        c: Context,
        label: String,
        active: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(c).apply {
        text = label
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f)
        paint.isFakeBoldText = true
        setTextColor(if (active) Color.BLACK else Color.WHITE)
        setShadowLayer(if (active) 0f else 4f, 0f, 1f, 0xEE000000.toInt())
        background = box(c, if (active) Color.WHITE else 0x42000000, if (active) 0xFFFFFFFF.toInt() else 0x30FFFFFF, 1, 6f)
        setPadding(dp(c, 6f), dp(c, 5f), dp(c, 6f), dp(c, 5f))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    fun buildHistogramBitmap(src: Bitmap): Bitmap {
        val bins = IntArray(32)
        val binsR = IntArray(32)
        val binsG = IntArray(32)
        val binsB = IntArray(32)
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (p in px) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val l = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
            bins[l shr 3]++
            binsR[r shr 3]++
            binsG[g shr 3]++
            binsB[b shr 3]++
        }
        var maxV = 1
        for (i in 0 until 32) {
            if (bins[i] > maxV) maxV = bins[i]
            if (binsR[i] > maxV) maxV = binsR[i]
            if (binsG[i] > maxV) maxV = binsG[i]
            if (binsB[i] > maxV) maxV = binsB[i]
        }
        val out = Bitmap.createBitmap(160, 88, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        cv.drawColor(0xC8000000.toInt())
        val barW = 160f / 32f
        val baseH = 82f
        val paintL = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt() }
        val paintR = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAAFF4A4A.toInt(); style = Paint.Style.STROKE; strokeWidth = 2f }
        val paintG = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA4ADE80.toInt(); style = Paint.Style.STROKE; strokeWidth = 2f }
        val paintB = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA60A5FA.toInt(); style = Paint.Style.STROKE; strokeWidth = 2f }
        val pR = Path(); val pG = Path(); val pB = Path()
        for (i in 0 until 32) {
            val x = i * barW
            val hl = (bins[i].toFloat() / maxV) * (baseH - 8f)
            cv.drawRect(x + 0.5f, baseH - hl, x + barW - 0.5f, baseH, paintL)
            val cx = x + barW * 0.5f
            val yr = baseH - (binsR[i].toFloat() / maxV) * (baseH - 8f)
            val yg = baseH - (binsG[i].toFloat() / maxV) * (baseH - 8f)
            val yb = baseH - (binsB[i].toFloat() / maxV) * (baseH - 8f)
            if (i == 0) { pR.moveTo(cx, yr); pG.moveTo(cx, yg); pB.moveTo(cx, yb) }
            else { pR.lineTo(cx, yr); pG.lineTo(cx, yg); pB.lineTo(cx, yb) }
        }
        cv.drawPath(pR, paintR); cv.drawPath(pG, paintG); cv.drawPath(pB, paintB)
        return out
    }

}
