package com.fullcolors.player

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import dev.jdtech.mpv.MPVLib
import java.util.Locale
import kotlin.math.*

class MainActivity : AppCompatActivity(), SurfaceHolder.Callback, MPVLib.EventObserver {
    private lateinit var mpv: MpvCtl
    private lateinit var drawer: ColorDrawer
    private val h = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout; private lateinit var sv: SurfaceView
    private lateinit var home: FrameLayout; private lateinit var ctrls: FrameLayout
    private lateinit var topBar: LinearLayout; private lateinit var botBar: LinearLayout
    private lateinit var tvTitle: TextView; private lateinit var tvInfo: TextView
    private lateinit var tvEl: TextView; private lateinit var tvEnd: TextView; private lateinit var bar: SeekBar
    private lateinit var btnBack: ImageButton; private lateinit var btnPlay: ImageButton; private lateinit var btnFwd: ImageButton
    private lateinit var btnUnlock: TextView; private lateinit var badge: TextView
    private lateinit var menuScrim: FrameLayout; private lateinit var menuPanel: LinearLayout
    private lateinit var mSkip: TextView; private lateinit var btnDec: TextView; private lateinit var mSpd: TextView

    private var svOk = false; private var inPl = false; private var cVis = false; private var locked = false
    private var paused = false; private var seeking = false; private var dur = 0.0; private var pos = 0.0; private var lastSec = -1; private var metaOk = false
    private val list = mutableListOf<Uri>(); private var idx = -1; private var pending: Uri? = null
    private var sT = 0; private var sB = 0; private var sL = 0; private var sR = 0

    private val autoHide = Runnable { if (inPl && !locked && menuScrim.visibility != View.VISIBLE && !drawer.isOpen()) setCtrls(false) }
    private val hideBadge = Runnable { badge.animate().alpha(0f).setDuration(150).withEndAction { badge.visibility = View.GONE }.start() }
    private val metaRun = Runnable { if (inPl) { tvInfo.text = mpv.readMeta(); metaOk = true } }

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode != RESULT_OK) return@registerForActivityResult
        val d = res.data ?: return@registerForActivityResult
        val u = mutableListOf<Uri>()
        d.clipData?.let { c -> for (i in 0 until c.itemCount) c.getItemAt(i)?.uri?.let(u::add) } ?: d.data?.let(u::add)
        if (u.isNotEmpty()) { list.clear(); list.addAll(u); idx = 0; openPlayer(list[0]) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        setContentView(R.layout.activity_main)
        mpv = MpvCtl(this, getSharedPreferences("full_colors_prefs", MODE_PRIVATE))
        initViews()
        PlayerUi.watchInsets(this, root) { t, b, l, r -> sT = t; sB = b; sL = l; sR = r; padBars() }
        PlayerUi.immersive(window, root); sv.holder.addCallback(this); mpv.init(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = when {
                menuScrim.visibility == View.VISIBLE -> closeMenu()
                drawer.isOpen() -> closeColor()
                locked -> toast("Pantalla bloqueada")
                inPl -> exitHome()
                else -> { isEnabled = false; onBackPressedDispatcher.onBackPressed() }
            }
        })
    }
    override fun onResume() { super.onResume(); PlayerUi.immersive(window, root) }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) PlayerUi.immersive(window, root) }
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c); PlayerUi.immersive(window, root)
        val fb = PlayerUi.fallbackInsets(this); sT = max(sT, fb[0]); sB = fb[1]; sL = fb[2]; sR = fb[3]; padBars()
        drawer.layout(sT, sB, sR); h.postDelayed({ PlayerUi.immersive(window, root) }, 120)
    }
    override fun onDestroy() { h.removeCallbacksAndMessages(null); mpv.destroy(this); super.onDestroy() }

    private fun <T : View> f(id: Int): T = findViewById(id)
    private fun initViews() {
        root = f(R.id.rootLayout); sv = f(R.id.surfaceView); home = f(R.id.homeOverlay); ctrls = f(R.id.controlsOverlay)
        topBar = f(R.id.topBar); botBar = f(R.id.bottomBar); tvTitle = f(R.id.tvTitle); tvInfo = f(R.id.tvInfo)
        tvEl = f(R.id.tvElapsed); tvEnd = f(R.id.tvEndTime); bar = f(R.id.seekBar)
        btnBack = f(R.id.btnBackSkip); btnPlay = f(R.id.btnPlayPause); btnFwd = f(R.id.btnForwardSkip)
        btnUnlock = f(R.id.btnUnlock); badge = f(R.id.tvBadge); menuScrim = f(R.id.menuScrim); menuPanel = f(R.id.menuPanel)
        mSkip = f(R.id.menuSkip); btnDec = f(R.id.btnDecoderQuick); mSpd = f(R.id.menuSpeed)
        val btnSel: TextView = f(R.id.btnSelectVideo); val btnMenu: ImageButton = f(R.id.btnMenu); val btnColorQuick: ImageButton = f(R.id.btnColorQuick)
        val btnLock: ImageButton = f(R.id.btnLock); val btnRst: ImageButton = f(R.id.btnRestart)
        val btnNext: ImageButton = f(R.id.btnNext); val btnAsp: ImageButton = f(R.id.btnAspect)
        drawer = ColorDrawer(this, mpv, f(R.id.colorPanel), f(R.id.colorPanelTitle), f(R.id.colorTabsRow), f(R.id.tabBasico), f(R.id.tabMejora), f(R.id.tabPresets),
            f(R.id.tabMas), f(R.id.btnCompare), f(R.id.btnResetColor), f(R.id.btnCloseColor), f(R.id.colorContentInner), ::toast, ::closeColor)

        btnSel.background = PlayerUi.box(this, Color.WHITE, 0, 0, 8f)
        badge.background = PlayerUi.box(this, 0xCC111111.toInt(), 0x33FFFFFF, 1, 8f)
        btnUnlock.background = PlayerUi.box(this, 0xD9111111.toInt(), 0x55FFFFFF, 1, 20f)
        menuPanel.background = PlayerUi.box(this, 0xF50B0B0B.toInt(), 0x2EFFFFFF, 1, 10f)
        btnDec.background = PlayerUi.box(this, 0x1AFFFFFF, 0x44FFFFFF, 1, 6f)
        PlayerUi.styleSeek(this, bar, 2f, 10f)
        btnColorQuick.setImageDrawable(PlayerUi.slidersIcon(this)); btnMenu.setImageDrawable(PlayerUi.menuDots(this)); btnLock.setImageDrawable(PlayerUi.lock(this))
        btnRst.setImageDrawable(PlayerUi.edge(this, false)); btnNext.setImageDrawable(PlayerUi.edge(this, true))
        btnAsp.setImageDrawable(PlayerUi.aspect(this)); updSkip(); updPlay(); updMenu()

        btnSel.setOnClickListener { picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "video/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }) }
        f<View>(R.id.tapOverlay).setOnClickListener {
            if (!inPl) return@setOnClickListener
            when { locked -> toggleUnlock(); menuScrim.visibility == View.VISIBLE -> closeMenu(); drawer.isOpen() -> closeColor(); else -> setCtrls(!cVis, !cVis) }
        }
        btnDec.setOnClickListener {
            closeMenu()
            mpv.dec = MpvCtl.Dec.entries[(mpv.dec.ordinal + 1) % MpvCtl.Dec.entries.size]
            mpv.save(); mpv.set("hwdec", mpv.dec.mpv); updMenu()
            toast("Decodificador: ${mpv.dec.label}"); resetHide()
        }
        btnColorQuick.setOnClickListener {
            closeMenu()
            if (drawer.isOpen() && drawer.mode == ColorDrawer.Mode.COLOR) closeColor()
            else openColor(ColorDrawer.Mode.COLOR)
        }
        btnMenu.setOnClickListener { resetHide(); if (menuScrim.visibility == View.VISIBLE) closeMenu() else { updMenu(); menuScrim.visibility = View.VISIBLE; h.removeCallbacks(autoHide) } }
        menuScrim.setOnClickListener { closeMenu() }
        f<TextView>(R.id.menuMejora).setOnClickListener { openColor(ColorDrawer.Mode.ENHANCE) }
        f<TextView>(R.id.menuPresets).setOnClickListener { openColor(ColorDrawer.Mode.PRESETS) }
        mSkip.setOnClickListener { mpv.skip = if (mpv.skip == 5) 10 else 5; mpv.save(); updSkip(); updMenu(); toast("Salto: ${mpv.skip}s"); closeMenu() }
        mSpd.setOnClickListener { mpv.spIdx = (mpv.spIdx + 1) % mpv.speeds.size; mpv.set("speed", String.format(Locale.US, "%.2f", mpv.speeds[mpv.spIdx])); updMenu(); toast("Velocidad: ${PlayerUi.fmtSpeed(mpv.speeds[mpv.spIdx])}"); closeMenu() }
        btnLock.setOnClickListener { locked = true; closeMenu(); closeColor(); setCtrls(false); btnUnlock.visibility = View.VISIBLE; btnUnlock.alpha = 1f; toast("Pantalla bloqueada") }
        btnUnlock.setOnClickListener { locked = false; btnUnlock.visibility = View.GONE; setCtrls(true, true); toast("Pantalla desbloqueada") }
        btnRst.setOnClickListener { mpv.cmd("seek", "0", "absolute"); pos = 0.0; updTimes(); toast("Inicio"); resetHide() }
        btnBack.setOnClickListener { mpv.cmd("seek", "-${mpv.skip}", "relative"); toast("-${mpv.skip}s"); resetHide() }
        btnPlay.setOnClickListener { mpv.cmd("cycle", "pause"); resetHide() }
        btnFwd.setOnClickListener { mpv.cmd("seek", "${mpv.skip}", "relative"); toast("+${mpv.skip}s"); resetHide() }
        btnNext.setOnClickListener { if (list.size <= 1) toast("Solo hay 1 video") else { idx = (idx + 1) % list.size; load(list[idx]); setCtrls(true, true) }; resetHide() }
        btnAsp.setOnClickListener { mpv.asp = MpvCtl.Aspect.entries[(mpv.asp.ordinal + 1) % MpvCtl.Aspect.entries.size]; mpv.applyAsp(); toast(mpv.asp.label); resetHide() }
        tvEnd.setOnClickListener { mpv.showRem = !mpv.showRem; mpv.save(); updTimes(); resetHide() }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar?, p: Int, u: Boolean) {
                if (u && dur > 0.0) { val t = (p / 1000.0) * dur; tvEl.text = PlayerUi.fmtTime(t); tvEnd.text = if (mpv.showRem) "-${PlayerUi.fmtTime(max(0.0, dur - t))}" else PlayerUi.fmtTime(dur) }
            }
            override fun onStartTrackingTouch(b: SeekBar?) { seeking = true; h.removeCallbacks(autoHide) }
            override fun onStopTrackingTouch(b: SeekBar?) { if (dur > 0.0 && b != null) { pos = (b.progress / 1000.0) * dur; mpv.cmd("seek", String.format(Locale.US, "%.2f", pos), "absolute") }; seeking = false; resetHide() }
        })
    }

    private fun padBars() {
        topBar.setPadding(sL, sT, sR, 0); botBar.setPadding(sL, 0, sR, sB)
        (menuPanel.layoutParams as FrameLayout.LayoutParams).apply { topMargin = sT + PlayerUi.dp(this@MainActivity, 56f); marginEnd = sR + PlayerUi.dp(this@MainActivity, 12f); menuPanel.layoutParams = this }
        (btnUnlock.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin = max(sB, PlayerUi.dp(this@MainActivity, 40f)) + PlayerUi.dp(this@MainActivity, 20f); btnUnlock.layoutParams = this }
    }
    private fun openPlayer(u: Uri) { inPl = true; locked = false; btnUnlock.visibility = View.GONE; home.visibility = View.GONE; ctrls.visibility = View.VISIBLE; PlayerUi.immersive(window, root); setCtrls(true, true); if (svOk) load(u) else pending = u }
    private fun load(u: Uri) {
        tvTitle.text = mpv.queryTitle(u); tvInfo.text = "Cargando..."; pos = 0.0; dur = 0.0; lastSec = -1; metaOk = false; bar.progress = 0; updTimes()
        if (!mpv.loadFd(u)) { toast("No se pudo abrir el video"); return }
        h.removeCallbacks(metaRun); h.postDelayed(metaRun, 500); h.postDelayed(metaRun, 1300)
    }
    private fun exitHome() { inPl = false; locked = false; btnUnlock.visibility = View.GONE; closeMenu(); closeColor(); h.removeCallbacks(autoHide); h.removeCallbacks(metaRun); mpv.cmd("stop"); ctrls.visibility = View.GONE; home.visibility = View.VISIBLE; PlayerUi.immersive(window, root) }
    private fun setCtrls(s: Boolean, sc: Boolean = false) { cVis = s; h.removeCallbacks(autoHide); if (s) { lastSec = -1; updTimes(); botBar.visibility = if (drawer.isOpen()) View.GONE else View.VISIBLE; ctrls.visibility = View.VISIBLE; ctrls.animate().alpha(1f).setDuration(180).start(); if (sc) resetHide() } else ctrls.animate().alpha(0f).setDuration(200).withEndAction { if (!cVis) ctrls.visibility = View.INVISIBLE }.start() }
    private fun openColor(m: ColorDrawer.Mode) { closeMenu(); drawer.showMode(m, sT, sB, sR); botBar.visibility = View.GONE; h.removeCallbacks(autoHide) }
    private fun resetHide() { h.removeCallbacks(autoHide); if (inPl && cVis && !locked && menuScrim.visibility != View.VISIBLE && !drawer.isOpen()) h.postDelayed(autoHide, 2500L) }
    private fun toggleUnlock() { if (btnUnlock.visibility == View.VISIBLE) btnUnlock.animate().alpha(0f).setDuration(150).withEndAction { btnUnlock.visibility = View.GONE }.start() else { btnUnlock.visibility = View.VISIBLE; btnUnlock.alpha = 0f; btnUnlock.animate().alpha(1f).setDuration(150).start() } }
    private fun closeMenu() { menuScrim.visibility = View.GONE; resetHide() }
    private fun closeColor() { drawer.hide(); if (inPl && !locked) botBar.visibility = View.VISIBLE; resetHide() }
    private fun updMenu() { mSkip.text = "Salto: ${mpv.skip}s"; btnDec.text = mpv.dec.label; mSpd.text = "Velocidad: ${PlayerUi.fmtSpeed(mpv.speeds[mpv.spIdx])}" }
    private fun updSkip() { btnBack.setImageDrawable(PlayerUi.skip(this, mpv.skip, false)); btnFwd.setImageDrawable(PlayerUi.skip(this, mpv.skip, true)) }
    private fun updPlay() { btnPlay.setImageDrawable(PlayerUi.play(this, paused)) }
    private fun updTimes() {
        if (seeking) return
        val p = max(0.0, pos); val d = max(0.0, dur)
        tvEl.text = PlayerUi.fmtTime(p); tvEnd.text = if (mpv.showRem && d > 0.0) "-${PlayerUi.fmtTime(max(0.0, d - p))}" else PlayerUi.fmtTime(d)
        if (d > 0.0) bar.progress = ((p / d) * 1000.0).roundToInt().coerceIn(0, 1000)
    }
    private fun toast(t: String) { h.removeCallbacks(hideBadge); badge.text = t; badge.visibility = View.VISIBLE; badge.alpha = 1f; h.postDelayed(hideBadge, 1200L) }

    override fun surfaceCreated(hd: SurfaceHolder) { svOk = true; if (mpv.ready) try { MPVLib.attachSurface(hd.surface); pending?.let { pending = null; load(it) } } catch (_: Exception) {} }
    override fun surfaceChanged(hd: SurfaceHolder, f: Int, w: Int, ht: Int) { mpv.set("android-surface-size", "${w}x${ht}") }
    override fun surfaceDestroyed(hd: SurfaceHolder) { svOk = false; if (mpv.ready) try { MPVLib.detachSurface() } catch (_: Exception) {} }
    override fun eventProperty(property: String) {}
    override fun eventProperty(property: String, value: Long) {}
    override fun eventProperty(property: String, value: String) {}
    override fun eventProperty(property: String, value: Boolean) { if (property == "pause") runOnUiThread { paused = value; updPlay() } }
    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> {
                pos = value
                val sec = value.toInt()
                if (cVis && !seeking && sec != lastSec) {
                    lastSec = sec
                    runOnUiThread { updTimes() }
                }
            }
            "duration" -> runOnUiThread {
                dur = value
                if (cVis) updTimes()
                if (inPl && !metaOk) { tvInfo.text = mpv.readMeta(); metaOk = true }
            }
        }
    }
    override fun event(eventId: Int) {}
}
