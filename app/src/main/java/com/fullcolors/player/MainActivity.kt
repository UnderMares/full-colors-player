package com.fullcolors.player

import android.animation.ValueAnimator
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.app.AlertDialog
import android.content.ContentValues
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import java.io.File
import java.util.concurrent.Executors
import android.provider.Settings
import android.content.res.Configuration
import android.graphics.Color
import android.util.TypedValue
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
    private lateinit var titleWrap: LinearLayout; private lateinit var btnBackTop: ImageButton
    private lateinit var audioMgr: AudioManager
    private lateinit var tvTitle: TextView; private lateinit var tvInfo: TextView
    private lateinit var timelineRow: LinearLayout; private lateinit var buttonsRow: LinearLayout
    private lateinit var tvEl: TextView; private lateinit var tvEnd: TextView; private lateinit var bar: SeekBar
    private lateinit var btnBack: ImageButton; private lateinit var btnPlay: ImageButton; private lateinit var btnFwd: ImageButton
    private lateinit var btnUnlock: TextView; private lateinit var badge: TextView
    private lateinit var menuScrim: FrameLayout; private lateinit var menuScroll: ScrollView; private lateinit var menuPanel: LinearLayout
    private lateinit var infoOverlay: LinearLayout; private lateinit var infoTopBar: LinearLayout; private lateinit var infoBody: LinearLayout; private lateinit var infoTabsRow: LinearLayout; private lateinit var infoScroll: ScrollView; private var infoTab = 0
    private lateinit var btnSkipQ: TextView; private lateinit var btnDec: TextView; private lateinit var btnColorQ: ImageButton; private lateinit var btnMenuRef: ImageButton
    private lateinit var mOldRescue: TextView; private lateinit var mSpd: TextView; private lateinit var mSkip: TextView; private lateinit var mDirect: TextView

    private var svOk = false; private var inPl = false; private var cVis = false; private var locked = false
    private var paused = false; private var seeking = false; private var dur = 0.0; private var pos = 0.0; private var lastSec = -1; private var metaOk = false
    private val list = mutableListOf<Uri>(); private var idx = -1; private var pending: Uri? = null; private var pendingUrlAction: (() -> Unit)? = null
    private var sT = 0; private var sB = 0; private var sL = 0; private var sR = 0; private var navVis = false
    private var curBotPad = -1; private var botAnim: ValueAnimator? = null
    private var holdSpeedOn = false; private var wasPlayingInfo = false; private var curBright = -1f
    private var sysVolStart = -1; private var volChanged = false
    private lateinit var btnResetZoom: TextView
    private lateinit var btnOpenUrlHome: TextView
    private lateinit var btnQuality: TextView
    private lateinit var urlResolver: UrlResolver
    private var curMedia: UrlResolver.ResolvedMedia? = null
    private var curQualityIdx = 0
    private var ytDlpVerLabel = ""
    private var ytDlpUpdating = false
    private lateinit var scrubCard: LinearLayout
    private lateinit var scrubThumb: ImageView
    private lateinit var scrubTime: TextView
    private lateinit var histOverlay: ImageView
    private lateinit var scaleDetector: ScaleGestureDetector
    private var curUri: Uri? = null
    private var curIsUrl = false
    private var histOn = false
    private val scrubExec = Executors.newSingleThreadExecutor()
    private val thumbCache = LruCache<Long, Bitmap>(24)
    private var lastThumbSec = -1L
    private var retriever: MediaMetadataRetriever? = null
    private var retrieverUri: Uri? = null
    private val histRun: Runnable = object : Runnable {
        override fun run() {
            if (!histOn || !inPl || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
            try {
                val bmp = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)
                PixelCopy.request(sv, bmp, { res ->
                    if (res == PixelCopy.SUCCESS && histOn) {
                        val chart = PlayerUi.buildHistogramBitmap(bmp)
                        runOnUiThread {
                            if (histOn) { histOverlay.setImageBitmap(chart); histOverlay.visibility = View.VISIBLE }
                        }
                    }
                    try { bmp.recycle() } catch (_: Exception) {}
                }, h)
            } catch (_: Exception) {}
            if (histOn) h.postDelayed(this, 220L)
        }
    }
    private val lutPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val u = res.data?.data ?: return@registerForActivityResult
        try {
            val out = File(cacheDir, "active_lut.cube")
            contentResolver.openInputStream(u)?.use { ins -> out.outputStream().use { outs -> ins.copyTo(outs) } }
            out.setReadable(true, false)
            mpv.applyLut(out.absolutePath)
            toast("LUT cargada")
            if (drawer.isOpen() && drawer.mode == ColorDrawer.Mode.OTROS2) drawer.showMode(ColorDrawer.Mode.OTROS2, sT, sB, sR, sL)
        } catch (_: Exception) {
            toast("No se pudo cargar LUT")
        }
    }

    private val autoHide = Runnable { if (inPl && !locked && menuScrim.visibility != View.VISIBLE && !drawer.isOpen()) setCtrls(false) }
    private val reImmersive = Runnable { if (inPl && infoOverlay.visibility != View.VISIBLE) PlayerUi.immersive(window, root) }
    private val hideBadge = Runnable { badge.animate().alpha(0f).setDuration(150).withEndAction { badge.visibility = View.GONE }.start() }
    private val metaRun = Runnable { if (inPl) { tvInfo.text = mpv.readMeta(); metaOk = true } }
    private val loopRun = Runnable {
        if (inPl && !seeking) {
            mpv.cmd("seek", "0", "absolute")
            mpv.set("pause", "no")
            pos = 0.0; lastSec = -1; updTimes()
        }
    }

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
        PlayerUi.watchInsets(this, root) { t, b, l, r, nv ->
            sT = t; sB = b; sL = l; sR = r; navVis = nv; padBars(true)
            h.removeCallbacks(reImmersive)
            if (nv && inPl && infoOverlay.visibility != View.VISIBLE) h.postDelayed(reImmersive, 3200L)
        }
        urlResolver = UrlResolver(this)
        PlayerUi.immersive(window, root); sv.holder.addCallback(this); mpv.init(this)
        root.post { handleIncomingIntent(intent) }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = when {
                infoOverlay.visibility == View.VISIBLE -> closeInfo()
                menuScrim.visibility == View.VISIBLE -> closeMenu()
                drawer.isOpen() -> closeColor()
                locked -> toast("Pantalla bloqueada")
                inPl -> exitHome()
                else -> { isEnabled = false; onBackPressedDispatcher.onBackPressed() }
            }
        })
    }
    override fun onStart() {
        super.onStart()
        if (::audioMgr.isInitialized) {
            if (sysVolStart < 0) sysVolStart = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
            setZeroVolume()
        }
    }
    override fun onPause() { h.removeCallbacks(loopRun); endHoldSpeed(); super.onPause() }
    override fun onStop() { restoreSystemLevels(); super.onStop() }
    override fun onResume() { super.onResume(); PlayerUi.immersive(window, root) }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) PlayerUi.immersive(window, root) }
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c); PlayerUi.immersive(window, root)
        val fb = PlayerUi.fallbackInsets(this); sT = fb[0]; sB = fb[1]; sL = fb[2]; sR = fb[3]; curBotPad = -1; padBars(false)
        drawer.layout(sT, sB, sR, sL); h.postDelayed({ PlayerUi.immersive(window, root); applySurfaceAspect() }, 120)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }
    private fun handleIncomingIntent(i: Intent?) {
        if (i == null) return
        when (i.action) {
            Intent.ACTION_SEND -> {
                val txt = i.getStringExtra(Intent.EXTRA_TEXT)
                val url = UrlResolver.extractFirstUrl(txt)
                if (!url.isNullOrBlank()) startUrlPlayback(url)
            }
            Intent.ACTION_VIEW -> {
                val u = i.data ?: return
                val sc = u.scheme?.lowercase(Locale.US)
                if (sc == "http" || sc == "https" || sc == "rtsp" || sc == "rtmp" || sc == "rtmps") {
                    startUrlPlayback(u.toString())
                } else {
                    list.clear(); list.add(u); idx = 0; openPlayer(u)
                }
            }
        }
    }
    override fun onDestroy() {
        try { urlResolver.destroy() } catch (_: Exception) {}
        histOn = false; h.removeCallbacks(histRun)
        try { retriever?.release() } catch (_: Exception) {}; retriever = null
        try { scrubExec.shutdownNow() } catch (_: Exception) {}
        thumbCache.evictAll()
        restoreSystemLevels(); h.removeCallbacksAndMessages(null); mpv.destroy(this); super.onDestroy()
    }

    private fun <T : View> f(id: Int): T = findViewById(id)
    private fun initViews() {
        root = f(R.id.rootLayout); sv = f(R.id.surfaceView); home = f(R.id.homeOverlay); ctrls = f(R.id.controlsOverlay)
        topBar = f(R.id.topBar); botBar = f(R.id.bottomBar); titleWrap = f(R.id.titleWrap); btnBackTop = f(R.id.btnBackTop)
        topBar.background = PlayerUi.barFadeTop()
        tvTitle = f(R.id.tvTitle); tvInfo = f(R.id.tvInfo)
        audioMgr = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        timelineRow = f(R.id.timelineRow); buttonsRow = f(R.id.buttonsRow)
        tvEl = f(R.id.tvElapsed); tvEnd = f(R.id.tvEndTime); bar = f(R.id.seekBar)
        btnBack = f(R.id.btnBackSkip); btnPlay = f(R.id.btnPlayPause); btnFwd = f(R.id.btnForwardSkip)
        btnUnlock = f(R.id.btnUnlock); badge = f(R.id.tvBadge); menuScrim = f(R.id.menuScrim); menuScroll = f(R.id.menuScroll); menuPanel = f(R.id.menuPanel)
        infoOverlay = f(R.id.infoOverlay); infoTopBar = f(R.id.infoTopBar); infoBody = f(R.id.infoBody); infoTabsRow = f(R.id.infoTabsRow); infoScroll = f(R.id.infoScroll)
        btnResetZoom = f(R.id.btnResetZoom); btnOpenUrlHome = f(R.id.btnOpenUrlHome); btnQuality = f(R.id.btnQuality)
        scrubCard = f(R.id.scrubCard); scrubThumb = f(R.id.scrubThumb); scrubTime = f(R.id.scrubTime)
        histOverlay = f(R.id.histOverlay)
        btnResetZoom.background = PlayerUi.box(this, 0xCC000000.toInt(), 0x66FFFFFF, 1, 99f)
        btnOpenUrlHome.background = PlayerUi.box(this, 0xFF0A0A0C.toInt(), 0x33FFFFFF, 1, 99f)
        btnSkipQ = f(R.id.btnSkipQuick); btnDec = f(R.id.btnDecoderQuick); mOldRescue = f(R.id.menuOldRescue); mSpd = f(R.id.menuSpeed); mSkip = f(R.id.menuSkip); mDirect = f(R.id.menuDirect)
        val btnSel: TextView = f(R.id.btnSelectVideo); val btnMenu: ImageButton = f(R.id.btnMenu); val btnColorQuick: ImageButton = f(R.id.btnColorQuick)
        btnColorQ = btnColorQuick; btnMenuRef = btnMenu
        val btnLock: ImageButton = f(R.id.btnLock); val btnRst: ImageButton = f(R.id.btnRestart)
        val btnNext: ImageButton = f(R.id.btnNext); val btnAsp: ImageButton = f(R.id.btnAspect)
        drawer = ColorDrawer(
            this, mpv, f(R.id.colorPanel), f(R.id.colorPanelHeader), f(R.id.colorPanelTitle), f(R.id.colorTabsRow),
            f(R.id.tabBasico), f(R.id.tabMejora), f(R.id.tabPresets), f(R.id.tabMas),
            f(R.id.btnPinPanel), f(R.id.btnCompare), f(R.id.btnResetColor), f(R.id.btnCloseColor),
            f(R.id.colorContentInner), ::toast, ::closeColor,
            onEngineSwitch = {
                if (curIsUrl && curMedia != null) {
                    playQualityOption(curQualityIdx, pos, keepColor = true)
                    h.postDelayed({ applySurfaceAspect() }, 350)
                } else if (!curIsUrl && idx in list.indices) {
                    mpv.loadFd(list[idx], pos, keepColor = true)
                    h.postDelayed({ applySurfaceAspect() }, 300)
                }
            },
            onPickLut = {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                lutPicker.launch(i)
            },
            onToggleHist = {
                histOn = !histOn
                if (histOn) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                        histOn = false; toast("Requiere Android 7+")
                    } else {
                        h.removeCallbacks(histRun); h.post(histRun)
                    }
                } else {
                    h.removeCallbacks(histRun); histOverlay.visibility = View.GONE
                }
                histOn
            },
            onCaptureShot = { captureScreenshot() },
            onQuickZoom = { z ->
                mpv.applyZoom(z, 0f, 0f)
                syncZoomChip()
                toast("Zoom ${formatZoom(mpv.zoomScale())}")
            },
            histActive = { histOn },
            onOpenUrl = { closeColor(); promptOpenUrl() },
            onUpdateYtDlp = { triggerYtDlpUpdate() },
            ytDlpStatus = { ytDlpVerLabel }
        )

        btnSel.background = PlayerUi.box(this, Color.WHITE, 0, 0, 8f)
        badge.background = PlayerUi.box(this, 0xCC111111.toInt(), 0x33FFFFFF, 1, 8f)
        btnUnlock.background = PlayerUi.box(this, 0xD9111111.toInt(), 0x55FFFFFF, 1, 20f)
        menuPanel.background = PlayerUi.box(this, 0xF8000000.toInt(), 0x26FFFFFF, 1, 10f)
        btnDec.background = PlayerUi.box(this, 0x1AFFFFFF, 0x44FFFFFF, 1, 6f)
        btnQuality.background = PlayerUi.box(this, 0x1AFFFFFF, 0x44FFFFFF, 1, 6f)
        btnQuality.setOnClickListener { showQualityPicker(); resetHide() }
        btnSkipQ.background = PlayerUi.box(this, 0x1AFFFFFF, 0x44FFFFFF, 1, 6f)
        PlayerUi.styleSeek(this, bar, 2f, 10f)
        val btnInfoBack: ImageButton = f(R.id.btnInfoBack)
        btnInfoBack.setImageDrawable(PlayerUi.backArrow(this))
        btnInfoBack.setOnClickListener { closeInfo() }
        buildInfoGuide()
        btnBackTop.setImageDrawable(PlayerUi.backArrow(this)); btnColorQuick.setImageDrawable(PlayerUi.slidersIcon(this)); btnMenu.setImageDrawable(PlayerUi.menuDots(this)); btnLock.setImageDrawable(PlayerUi.lock(this))
        btnRst.setImageDrawable(PlayerUi.edge(this, false)); btnNext.setImageDrawable(PlayerUi.edge(this, true))
        btnAsp.setImageDrawable(PlayerUi.aspect(this)); updSkip(); updPlay(); updMenu()

        btnSel.setOnClickListener { openPicker() }
        btnOpenUrlHome.setOnClickListener { promptOpenUrl() }
        btnResetZoom.setOnClickListener { mpv.resetZoom(); syncZoomChip(); toast("Zoom 1×") }
        btnBackTop.setOnClickListener { openPicker() }
        val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        var gStartX = 0f; var gStartY = 0f; var gMode = 0 // 0=none, 1=bright, 2=vol, 3=speed
        var gStartBright = 0.5f; var gStartVol = 0; var gMaxVol = 15
        var lastTapMs = 0L; var lastTapLeft = false
        val singleTapRun = Runnable {
            if (!inPl) return@Runnable
            when {
                locked -> toggleUnlock()
                menuScrim.visibility == View.VISIBLE -> closeMenu()
                drawer.isOpen() -> closeColor()
                else -> setCtrls(!cVis, !cVis)
            }
        }
        val hold2x = Runnable {
            if (inPl && !locked && menuScrim.visibility != View.VISIBLE && !drawer.isOpen() && gMode == 0) {
                h.removeCallbacks(singleTapRun); lastTapMs = 0L
                gMode = 3; holdSpeedOn = true
                mpv.applySpeed(2.0)
                h.removeCallbacks(hideBadge)
                badge.text = "2.0x »"; badge.visibility = View.VISIBLE; badge.alpha = 1f
            }
        }
        var lastPanX = 0f; var lastPanY = 0f; var wasScaling = false
        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                wasScaling = true; h.removeCallbacks(hold2x); h.removeCallbacks(singleTapRun)
                return true
            }
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (locked || menuScrim.visibility == View.VISIBLE || drawer.isOpen()) return false
                val delta = (ln(detector.scaleFactor.toDouble()) / ln(2.0)).toFloat()
                mpv.applyZoom(mpv.zoom + delta, mpv.panX, mpv.panY)
                syncZoomChip()
                h.removeCallbacks(hideBadge)
                badge.text = "Zoom ${formatZoom(mpv.zoomScale())}"
                badge.visibility = View.VISIBLE; badge.alpha = 1f
                return true
            }
            override fun onScaleEnd(detector: ScaleGestureDetector) {
                h.postDelayed(hideBadge, 700L)
            }
        })
        f<View>(R.id.tapOverlay).setOnTouchListener { v, ev ->
            if (!inPl) return@setOnTouchListener false
            if (!locked && menuScrim.visibility != View.VISIBLE && !drawer.isOpen()) {
                scaleDetector.onTouchEvent(ev)
                if (ev.pointerCount >= 2 || scaleDetector.isInProgress) {
                    h.removeCallbacks(hold2x); h.removeCallbacks(singleTapRun)
                    gMode = -1
                    return@setOnTouchListener true
                }
            }
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    gStartX = ev.x; gStartY = ev.y; lastPanX = ev.x; lastPanY = ev.y; gMode = 0; wasScaling = false
                    if (!locked && menuScrim.visibility != View.VISIBLE && !drawer.isOpen()) {
                        gMaxVol = max(1, audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
                        gStartVol = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
                        gStartBright = if (curBright >= 0f) curBright else try {
                            (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f).coerceIn(0.01f, 1f)
                        } catch (_: Exception) { 0.5f }
                        h.removeCallbacks(hold2x)
                        h.postDelayed(hold2x, 320L)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (locked || menuScrim.visibility == View.VISIBLE || drawer.isOpen() || gMode == 3 || wasScaling) return@setOnTouchListener true
                    if (mpv.zoom > 0.05f && v.width > 0 && v.height > 0) {
                        val moveDx = ev.x - lastPanX; val moveDy = ev.y - lastPanY
                        lastPanX = ev.x; lastPanY = ev.y
                        if (abs(ev.x - gStartX) > slop || abs(ev.y - gStartY) > slop) {
                            h.removeCallbacks(hold2x); h.removeCallbacks(singleTapRun); gMode = -1
                            val scale = mpv.zoomScale().toFloat().coerceAtLeast(1f)
                            mpv.applyZoom(
                                mpv.zoom,
                                mpv.panX + (moveDx / v.width) / (scale * 0.5f),
                                mpv.panY + (moveDy / v.height) / (scale * 0.5f)
                            )
                            return@setOnTouchListener true
                        }
                    }
                    val dx = ev.x - gStartX; val dy = gStartY - ev.y
                    if (gMode == 0 && abs(dy) > slop && abs(dy) > abs(dx)) {
                        h.removeCallbacks(hold2x); h.removeCallbacks(singleTapRun); lastTapMs = 0L
                        gMode = if (gStartX < v.width / 2f) 1 else 2
                    } else if (gMode == 0 && abs(dx) > slop) {
                        h.removeCallbacks(hold2x); h.removeCallbacks(singleTapRun); lastTapMs = 0L
                        gMode = -1
                    }
                    if (gMode == 1) {
                        val delta = dy / max(220f, v.height * 0.72f)
                        curBright = (gStartBright + delta).coerceIn(0.01f, 1f)
                        window.attributes = window.attributes.apply { screenBrightness = curBright }
                        h.removeCallbacks(hideBadge)
                        badge.text = "Brillo ${(curBright * 100f).roundToInt()}%"
                        badge.visibility = View.VISIBLE; badge.alpha = 1f
                    } else if (gMode == 2) {
                        val delta = (dy / max(180f, v.height * 0.65f)) * gMaxVol
                        val nv = (gStartVol + delta).roundToInt().coerceIn(0, gMaxVol)
                        if (sysVolStart < 0) sysVolStart = gStartVol
                        volChanged = true
                        audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0)
                        h.removeCallbacks(hideBadge)
                        badge.text = "Volumen ${((nv.toFloat() / gMaxVol) * 100f).roundToInt()}%"
                        badge.visibility = View.VISIBLE; badge.alpha = 1f
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    h.removeCallbacks(hold2x)
                    when (gMode) {
                        3 -> { endHoldSpeed() }
                        1, 2 -> { h.postDelayed(hideBadge, 700L) }
                        0 -> {
                            if (locked || menuScrim.visibility == View.VISIBLE || drawer.isOpen()) {
                                lastTapMs = 0L; h.removeCallbacks(singleTapRun)
                                singleTapRun.run()
                            } else {
                                val now = android.os.SystemClock.uptimeMillis()
                                val isLeft = gStartX < v.width / 2f
                                if (now - lastTapMs < 260L && isLeft == lastTapLeft) {
                                    h.removeCallbacks(singleTapRun)
                                    lastTapMs = 0L
                                    h.removeCallbacks(loopRun)
                                    if (isLeft) {
                                        mpv.cmd("seek", "-${mpv.skip}", "relative")
                                        toast("-${mpv.skip}s «")
                                    } else {
                                        mpv.cmd("seek", "${mpv.skip}", "relative")
                                        toast("+${mpv.skip}s »")
                                    }
                                } else {
                                    lastTapMs = now; lastTapLeft = isLeft
                                    h.removeCallbacks(singleTapRun)
                                    h.postDelayed(singleTapRun, 250L)
                                }
                            }
                        }
                    }
                    gMode = 0
                    true
                }
                else -> false
            }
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
        btnMenu.setOnClickListener { resetHide(); if (menuScrim.visibility == View.VISIBLE) closeMenu() else { updMenu(); placeMenu(); menuScrim.visibility = View.VISIBLE; h.removeCallbacks(autoHide) } }
        menuScrim.setOnClickListener { closeMenu() }
        f<TextView>(R.id.menuMejora).setOnClickListener { openColor(ColorDrawer.Mode.ENHANCE) }
        f<TextView>(R.id.menuPresets).setOnClickListener { openColor(ColorDrawer.Mode.PRESETS) }
        btnSkipQ.setOnClickListener { mpv.skip = if (mpv.skip == 5) 10 else 5; mpv.save(); updSkip(); updMenu(); toast("Salto: ${mpv.skip}s"); resetHide() }
        mOldRescue.setOnClickListener {
            if (mpv.directMode) { toast("Desactivá Directo para usar Rescate viejo"); closeMenu(); return@setOnClickListener }
            val next = !mpv.oldRescue
            mpv.setOldRescue(next)
            updMenu()
            toast(if (next) "Rescate viejo: On" else "Rescate viejo: Off")
            closeMenu()
        }
        f<TextView>(R.id.menuOtros).setOnClickListener { openColor(ColorDrawer.Mode.OTROS) }
        f<TextView>(R.id.menuOtros2).setOnClickListener { openColor(ColorDrawer.Mode.OTROS2) }
        f<TextView>(R.id.menuUrl).setOnClickListener { closeMenu(); promptOpenUrl() }
        f<TextView>(R.id.menuInfo).setOnClickListener { openInfo() }
        mSpd.setOnClickListener { mpv.spIdx = (mpv.spIdx + 1) % mpv.speeds.size; mpv.applySpeed(mpv.speeds[mpv.spIdx]); updMenu(); toast("Velocidad: ${PlayerUi.fmtSpeed(mpv.speeds[mpv.spIdx])}"); closeMenu() }
        mSkip.setOnClickListener { mpv.skip = if (mpv.skip == 5) 10 else 5; mpv.save(); updSkip(); updMenu(); toast("Salto: ${mpv.skip}s"); closeMenu() }
        mDirect.setOnClickListener {
            mpv.directMode = !mpv.directMode
            if (mpv.directMode) closeColor()
            mpv.save(); updMenu()
            if (curIsUrl && curMedia != null) { playQualityOption(curQualityIdx, pos, keepColor = !mpv.directMode); h.postDelayed({ applySurfaceAspect() }, 350) }
            else if (idx in list.indices) { mpv.loadFd(list[idx], pos, keepColor = !mpv.directMode); h.postDelayed({ applySurfaceAspect() }, 300) }
            toast(if (mpv.directMode) "Modo Directo (sin filtros)" else "Modo GPU (con filtros)")
            closeMenu()
        }
        btnLock.setOnClickListener { locked = true; closeMenu(); closeColor(); setCtrls(false); btnUnlock.visibility = View.VISIBLE; btnUnlock.alpha = 1f; toast("Pantalla bloqueada") }
        btnUnlock.setOnClickListener { locked = false; btnUnlock.visibility = View.GONE; setCtrls(true, true); toast("Pantalla desbloqueada") }
        btnRst.setOnClickListener { h.removeCallbacks(loopRun); mpv.cmd("seek", "0", "absolute"); mpv.set("pause", "no"); pos = 0.0; updTimes(); toast("Inicio"); resetHide() }
        btnBack.setOnClickListener { mpv.cmd("seek", "-${mpv.skip}", "relative"); toast("-${mpv.skip}s"); resetHide() }
        btnPlay.setOnClickListener { h.removeCallbacks(loopRun); mpv.cmd("cycle", "pause"); resetHide() }
        btnFwd.setOnClickListener { mpv.cmd("seek", "${mpv.skip}", "relative"); toast("+${mpv.skip}s"); resetHide() }
        btnNext.setOnClickListener { if (curIsUrl) toast("Usá Abrir URL para cambiar") else if (list.size <= 1) toast("Solo hay 1 video") else { idx = (idx + 1) % list.size; load(list[idx]); setCtrls(true, true) }; resetHide() }
        btnAsp.setOnClickListener { mpv.asp = MpvCtl.Aspect.entries[(mpv.asp.ordinal + 1) % MpvCtl.Aspect.entries.size]; mpv.applyAsp(); applySurfaceAspect(); toast(mpv.asp.label); resetHide() }
        tvEnd.setOnClickListener { mpv.showRem = !mpv.showRem; mpv.save(); updTimes(); resetHide() }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar?, p: Int, u: Boolean) {
                if (u && dur > 0.0) {
                    val t = (p / 1000.0) * dur
                    tvEl.text = PlayerUi.fmtTime(t)
                    tvEnd.text = if (mpv.showRem) "-${PlayerUi.fmtTime(max(0.0, dur - t))}" else PlayerUi.fmtTime(dur)
                    showScrubPreview(t)
                }
            }
            override fun onStartTrackingTouch(b: SeekBar?) { seeking = true; h.removeCallbacks(loopRun); h.removeCallbacks(autoHide) }
            override fun onStopTrackingTouch(b: SeekBar?) {
                scrubCard.visibility = View.GONE
                if (dur > 0.0 && b != null) { pos = (b.progress / 1000.0) * dur; mpv.cmd("seek", String.format(Locale.US, "%.2f", pos), "absolute") }
                seeking = false; resetHide()
            }
        })
    }

    private fun placeMenu() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val barH = max(topBar.height, sT + PlayerUi.dp(this, if (land) 44f else 52f))
        val rowH = PlayerUi.dp(this, if (land) 34f else 38f)
        for (i in 0 until menuPanel.childCount) {
            val ch = menuPanel.getChildAt(i)
            ch.layoutParams = ch.layoutParams.apply { height = rowH }
        }
        (menuScroll.layoutParams as FrameLayout.LayoutParams).apply {
            width = PlayerUi.dp(this@MainActivity, if (land) 196f else 210f)
            topMargin = barH + PlayerUi.dp(this@MainActivity, 2f)
            marginEnd = sR + PlayerUi.dp(this@MainActivity, 8f)
            bottomMargin = sB + PlayerUi.dp(this@MainActivity, 8f)
            menuScroll.layoutParams = this
        }
    }
    private fun padBars(animate: Boolean = false) {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // Portrait aligns ← and the 3 right icons along the TOP (title line); landscape centers vertically!
        topBar.gravity = if (land) Gravity.CENTER_VERTICAL else Gravity.TOP
        btnBackTop.visibility = View.VISIBLE
        // Pixel-exact alignment: in portrait ALL 5 top items share the exact same 32dp top horizontal line as tvTitle!
        btnBackTop.layoutParams = (btnBackTop.layoutParams as LinearLayout.LayoutParams).apply {
            width = PlayerUi.dp(this@MainActivity, if (land) 38f else 32f)
            height = PlayerUi.dp(this@MainActivity, if (land) 40f else 32f)
            marginStart = PlayerUi.dp(this@MainActivity, if (land) 4f else 2f)
            topMargin = 0
        }
        btnColorQ.layoutParams = (btnColorQ.layoutParams as LinearLayout.LayoutParams).apply {
            height = PlayerUi.dp(this@MainActivity, if (land) 40f else 32f)
            topMargin = 0
        }
        btnDec.layoutParams = (btnDec.layoutParams as LinearLayout.LayoutParams).apply {
            height = PlayerUi.dp(this@MainActivity, 24f)
            topMargin = if (land) 0 else PlayerUi.dp(this@MainActivity, 4f)
        }
        btnMenuRef.layoutParams = (btnMenuRef.layoutParams as LinearLayout.LayoutParams).apply {
            height = PlayerUi.dp(this@MainActivity, if (land) 40f else 32f)
            topMargin = 0
        }
        titleWrap.setPadding(PlayerUi.dp(this, if (land) 4f else 2f), PlayerUi.dp(this, if (land) 2f else 0f), PlayerUi.dp(this, 4f), PlayerUi.dp(this, if (land) 3f else 6f))
        topBar.background = PlayerUi.barFadeTop()
        botBar.background = PlayerUi.barFadeBot()
        timelineRow.setPadding(PlayerUi.dp(this, 12f), PlayerUi.dp(this, if (land) 2f else 4f), PlayerUi.dp(this, 12f), 0)
        buttonsRow.layoutParams = (buttonsRow.layoutParams as LinearLayout.LayoutParams).apply {
            height = PlayerUi.dp(this@MainActivity, if (land) 42f else 46f)
        }
        buttonsRow.setPadding(PlayerUi.dp(this, 10f), 0, PlayerUi.dp(this, 10f), 0)
        topBar.setPadding(sL, sT, sR, 0)
        // 2-position bottom bar: flush near bottom edge when 3 Android buttons are hidden, lifted above them when visible
        botAnim?.cancel()
        if (!animate || curBotPad < 0 || curBotPad == sB) {
            curBotPad = sB
            botBar.setPadding(sL, 0, sR, sB)
        } else {
            botAnim = ValueAnimator.ofInt(curBotPad, sB).apply {
                duration = 140L
                addUpdateListener { va ->
                    val v = va.animatedValue as Int
                    curBotPad = v
                    botBar.setPadding(sL, 0, sR, v)
                }
                start()
            }
        }
        placeMenu()
        if (drawer.isOpen()) drawer.layout(sT, sB, sR, sL)
        (btnUnlock.layoutParams as FrameLayout.LayoutParams).apply {
            bottomMargin = max(sB, PlayerUi.dp(this@MainActivity, 18f)) + PlayerUi.dp(this@MainActivity, 18f)
            btnUnlock.layoutParams = this
        }
    }
    private fun openPicker() { picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "video/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }) }
    private fun openPlayer(u: Uri) { inPl = true; locked = false; btnUnlock.visibility = View.GONE; home.visibility = View.GONE; ctrls.visibility = View.VISIBLE; PlayerUi.immersive(window, root); setCtrls(true, true); if (svOk) load(u) else pending = u }
    private fun setZeroVolume() {
        if (!::audioMgr.isInitialized) return
        try {
            if (sysVolStart < 0) sysVolStart = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
            audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            volChanged = true
        } catch (_: Exception) {}
    }
    private fun load(u: Uri) {
        urlResolver.cancel(); curMedia = null; curQualityIdx = 0; btnQuality.visibility = View.GONE
        curUri = u; curIsUrl = false; lastThumbSec = -1L; thumbCache.evictAll()
        scrubCard.visibility = View.GONE; btnResetZoom.visibility = View.GONE
        h.removeCallbacks(loopRun); tvTitle.text = mpv.queryTitle(u); tvInfo.text = "Cargando..."; pos = 0.0; dur = 0.0; lastSec = -1; metaOk = false; bar.progress = 0; updTimes()
        setZeroVolume()
        if (!mpv.loadFd(u)) { toast("No se pudo abrir el video"); return }
        h.removeCallbacks(metaRun); h.postDelayed(metaRun, 500); h.postDelayed(metaRun, 1300)
    }
    private fun restoreSystemLevels() {
        curBright = -1f
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        if (volChanged && sysVolStart >= 0 && ::audioMgr.isInitialized) {
            try { audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, sysVolStart, 0) } catch (_: Exception) {}
            volChanged = false
            sysVolStart = -1
        }
    }
    private fun endHoldSpeed() { if (holdSpeedOn) { holdSpeedOn = false; mpv.applySpeed(mpv.speeds[mpv.spIdx]); h.removeCallbacks(hideBadge); badge.visibility = View.GONE } }
    private fun exitHome() { pendingUrlAction = null; urlResolver.cancel(); curMedia = null; curQualityIdx = 0; btnQuality.visibility = View.GONE; histOn = false; h.removeCallbacks(histRun); histOverlay.visibility = View.GONE; scrubCard.visibility = View.GONE; btnResetZoom.visibility = View.GONE; endHoldSpeed(); restoreSystemLevels(); mpv.resetSessionColor(); inPl = false; locked = false; btnUnlock.visibility = View.GONE; closeMenu(); closeColor(); h.removeCallbacks(loopRun); h.removeCallbacks(reImmersive); h.removeCallbacks(autoHide); h.removeCallbacks(metaRun); mpv.cmd("stop"); ctrls.visibility = View.GONE; home.visibility = View.VISIBLE; PlayerUi.immersive(window, root) }
    private fun setCtrls(s: Boolean, sc: Boolean = false) { cVis = s; h.removeCallbacks(autoHide); if (s) { lastSec = -1; updTimes(); botBar.visibility = if (drawer.isOpen()) View.GONE else View.VISIBLE; ctrls.visibility = View.VISIBLE; ctrls.animate().alpha(1f).setDuration(180).start(); if (sc) resetHide() } else ctrls.animate().alpha(0f).setDuration(200).withEndAction { if (!cVis) ctrls.visibility = View.INVISIBLE }.start() }
    private fun openColor(m: ColorDrawer.Mode) { if (mpv.directMode) { closeMenu(); toast("Desactivá Directo en ⋮ para usar filtros"); return }; closeMenu(); drawer.showMode(m, sT, sB, sR, sL); botBar.visibility = View.GONE; h.removeCallbacks(autoHide) }
    private fun resetHide() { h.removeCallbacks(autoHide); if (inPl && cVis && !locked && menuScrim.visibility != View.VISIBLE && !drawer.isOpen()) h.postDelayed(autoHide, 2500L) }
    private fun toggleUnlock() { if (btnUnlock.visibility == View.VISIBLE) btnUnlock.animate().alpha(0f).setDuration(150).withEndAction { btnUnlock.visibility = View.GONE }.start() else { btnUnlock.visibility = View.VISIBLE; btnUnlock.alpha = 0f; btnUnlock.animate().alpha(1f).setDuration(150).start() } }
    private fun closeMenu() { menuScrim.visibility = View.GONE; resetHide() }
    private fun closeColor() { drawer.hide(); if (inPl && !locked) botBar.visibility = View.VISIBLE; resetHide() }
    private fun updMenu() {
        btnSkipQ.text = "${mpv.skip}s"; btnDec.text = mpv.dec.label
        mOldRescue.text = if (mpv.oldRescue) "Rescate viejo: On" else "Rescate viejo: Off"
        mSpd.text = "Velocidad: ${PlayerUi.fmtSpeed(mpv.speeds[mpv.spIdx])}"
        mSkip.text = "Salto: ${mpv.skip}s"
        mDirect.text = if (mpv.directMode) "Directo: On" else "Directo: Off"
    }
    private fun applySurfaceAspect() {
        val lp = sv.layoutParams as FrameLayout.LayoutParams
        val rw = root.width; val rh = root.height
        if (!mpv.directMode || rw <= 0 || rh <= 0) {
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT
            lp.gravity = Gravity.CENTER
            sv.layoutParams = lp
            return
        }
        val vw = (MPVLib.getPropertyInt("video-params/w") ?: MPVLib.getPropertyInt("width") ?: 0).toDouble()
        val vh = (MPVLib.getPropertyInt("video-params/h") ?: MPVLib.getPropertyInt("height") ?: 0).toDouble()
        val srcRatio = if (vw > 0 && vh > 0) vw / vh else rw.toDouble() / rh.toDouble()
        when (mpv.asp) {
            MpvCtl.Aspect.STRETCH -> { lp.width = rw; lp.height = rh }
            MpvCtl.Aspect.FILL -> {
                val scr = rw.toDouble() / rh.toDouble()
                if (srcRatio > scr) { lp.height = rh; lp.width = (rh * srcRatio).roundToInt() }
                else { lp.width = rw; lp.height = (rw / srcRatio).roundToInt() }
            }
            else -> {
                val ar = if (mpv.asp.ratio > 0.0) mpv.asp.ratio else srcRatio
                val scr = rw.toDouble() / rh.toDouble()
                if (ar > scr) { lp.width = rw; lp.height = (rw / ar).roundToInt() }
                else { lp.height = rh; lp.width = (rh * ar).roundToInt() }
            }
        }
        lp.gravity = Gravity.CENTER
        sv.layoutParams = lp
    }
    private fun openInfo() {
        closeMenu(); closeColor()
        wasPlayingInfo = !paused
        if (wasPlayingInfo) mpv.set("pause", "yes")
        infoTopBar.setPadding(sL + PlayerUi.dp(this, 6f), sT + PlayerUi.dp(this, 8f), sR + PlayerUi.dp(this, 14f), PlayerUi.dp(this, 10f))
        infoOverlay.visibility = View.VISIBLE
    }
    private fun closeInfo() {
        infoOverlay.visibility = View.GONE
        if (wasPlayingInfo && inPl) mpv.set("pause", "no")
        PlayerUi.immersive(window, root)
    }
    private fun buildInfoGuide() {
        val tabs = listOf("Inicio", "Color", "Mejoras", "Presets", "Otros", "Motor", "Gestos")
        infoTabsRow.removeAllViews()
        tabs.forEachIndexed { idx, label ->
            val active = infoTab == idx
            val chip = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(if (active) Color.BLACK else 0xFFDADADA.toInt())
                paint.isFakeBoldText = active
                setPadding(PlayerUi.dp(this@MainActivity, 12f), PlayerUi.dp(this@MainActivity, 6f), PlayerUi.dp(this@MainActivity, 12f), PlayerUi.dp(this@MainActivity, 6f))
                background = PlayerUi.box(this@MainActivity, if (active) Color.WHITE else 0x1AFFFFFF, if (active) Color.WHITE else 0x2FFFFFFF, 1, 14f)
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = PlayerUi.dp(this@MainActivity, 6f) }
                setOnClickListener {
                    infoTab = idx
                    buildInfoGuide()
                    infoScroll.scrollTo(0, 0)
                }
            }
            infoTabsRow.addView(chip)
        }
        infoBody.removeAllViews()
        when (infoTab) {
            0 -> {
                PlayerUi.infoCard(this, infoBody, "Barra superior · ← · Color · HW · ⋮",
                    "La flecha ← abre el selector de videos. El icono de barras abre Color flotante. HW / HW+ / SW cambia el decodificador al instante. ⋮ abre el menú completo con scroll.",
                    "Siempre visible al tocar la pantalla o al iniciar un video.",
                    "En modo bloqueado (candado) se oculta hasta desbloquear.",
                    "Nulo (controles nativos livianos).")
                PlayerUi.infoCard(this, infoBody, "Aspectos (nuevo orden)",
                    "Cicla en orden: Original → 16:9 → 4:3 → Expandir → Rellenar → 18:9 → 21:9.",
                    "Al ajustar videos verticales, panorámicos o antiguos a tu pantalla.",
                    "Si el video ya coincide exactamente con tu proporción.",
                    "Nulo (solo cambia escala de vista).")
                PlayerUi.infoCard(this, infoBody, "Volumen y Brillo al abrir",
                    "Arranca con volumen en 0% al abrir la app, abrir un video o cambiar de video. Si repetís el video (EOF), MANTIENE el volumen que elegiste. Al salir restaura el volumen original del sistema. El brillo respeta el del sistema hasta que deslizás la izquierda.",
                    "Al cambiar de video en espacios públicos o al reproducir en bucle.",
                    "Durante el reinicio automático por final de video (respeta tu volumen).",
                    "Nulo.")
                PlayerUi.infoCard(this, infoBody, "Botón Fijar y Panel flotante",
                    "Arrastrá el panel de Color/Mejoras/Presets/Otros desde el título. Tocá Fijar para guardar su posición exacta (independiente en vertical y horizontal). Los límites respetan notch y barras para que nunca se corte.",
                    "Al posicionar el panel lejos de rostros o subtítulos.",
                    "No guarda color entre videos: siempre vuelve a Original.",
                    "Nulo.")
            }
            1 -> {
                PlayerUi.infoCard(this, infoBody, "Brillo",
                    "Sube o baja la exposición general de la imagen (-100 a +100). Tocá el valor numérico para volver a 0.0.",
                    "Videos oscuros, grabados de noche o con baja luz.",
                    "En Modo Directo (sin filtros GPU).",
                    "Muy bajo (0 ms en gpu-next //!PARAM).")
                PlayerUi.infoCard(this, infoBody, "Contraste",
                    "Separa luces y sombras (-100 a +200). Los valores arriba de +100 dan un empuje extra estilo cine.",
                    "Videos planos, lavados o grabaciones antiguas.",
                    "Si los negros ya se empastan o en Modo Directo.",
                    "Muy bajo (0 ms en gpu-next //!PARAM).")
                PlayerUi.infoCard(this, infoBody, "Saturación",
                    "Aumenta o reduce la intensidad de todos los colores (-100 = blanco y negro, +200 = máximo).",
                    "Clips apagados o de cámaras económicas.",
                    "En pieles muy saturadas conviene usar Vibrancia.",
                    "Muy bajo (0 ms en gpu-next //!PARAM).")
                PlayerUi.infoCard(this, infoBody, "Gamma · Tono (Hue) · Vibrancia",
                    "Gamma ilumina o profundiza medios tonos sin quemar blancos. Tono gira la rueda de color (-180° a +180°). Vibrancia potencia colores apagados protegiendo tonos piel.",
                    "Para rescatar detalle medio o corregir tintes verdosos.",
                    "En Modo Directo o Ultra Fluido.",
                    "Muy bajo en gpu-next //!PARAM.")
                PlayerUi.infoCard(this, infoBody, "Temperatura · Tinte · Sombras · Luces · Negros",
                    "Temperatura vuelve cálida o fría la imagen. Tinte corrige verde/magenta. Sombras levanta zonas oscuras. Luces recupera cielos quemados. Negros ajusta el punto negro real.",
                    "Corrección fina de rostros, exteriores y escenas HDR/SDR.",
                    "Videos ya calibrados en Modo Directo.",
                    "Muy bajo (una sola pasada GLSL).")
            }
            2 -> {
                PlayerUi.infoCard(this, infoBody, "Ultra Fluido",
                    "Apaga todos los filtros, shaders y mejoras al instante para recuperar máxima fluidez sin borrar tus ajustes.",
                    "Videos 4K, 60fps o archivos pesados.",
                    "Si querés ver cambios de Color.",
                    "Máximo ahorro de GPU.")
                PlayerUi.infoCard(this, infoBody, "Nitidez clásica · CAS",
                    "Nitidez clásica usa un filtro de enfoque estándar. CAS (Contrast Adaptive Sharpening) realza detalle fino evitando halos en bordes.",
                    "Videos 720p/1080p un poco blandos o escalados.",
                    "En videos con mucho ruido digital puede resaltarlo.",
                    "Bajo (CAS usa 4 lecturas de vecinos).")
                PlayerUi.infoCard(this, infoBody, "Líneas / Anime · Denoise",
                    "Líneas/Anime afila trazos y oscurece contornos para dibujos. Denoise reduce grano y ruido de compresión con filtro bilateral.",
                    "Anime, caricaturas o clips viejos con lluvia.",
                    "En videos 4K limpios no hace falta.",
                    "Medio (Anime) / Alto (Denoise en 1440p+).")
                PlayerUi.infoCard(this, infoBody, "Mapeo HDR · Escalado GPU · Dither",
                    "Convierte 10-bit HDR a SDR (Auto / Off / Brillo / Cine). Escalado elige Bilineal, Mitchell, Spline o Lanczos. Dither agrega alta precisión contra banding.",
                    "Películas HDR 10-bit o videos 480p ampliados.",
                    "En 1080p nativo o con Bilineal puro.",
                    "Bilineal mínimo; Lanczos alto.")
            }
            3 -> {
                PlayerUi.infoCard(this, infoBody, "12 Presets fijos",
                    "Original, Nítido Natural, Rescate Viejo, Anti-Compresión, HDR Cine, HDR Brillante, Cine Oscuro, Detalle HD+, Anime, Vívido, Piel Natural y Nocturno. El preset activo muestra un borde blanco grueso y fondo más oscuro.",
                    "Para cambiar todo el aspecto en un toque.",
                    "Al mover cualquier barra manualmente se desmarca el borde activo.",
                    "Según el preset (Original = máximo rendimiento).")
                PlayerUi.infoCard(this, infoBody, "Presets propios (+ Guardar / Míos)",
                    "Guarda tus ajustes actuales en el dispositivo. En horizontal los 12 presets fijos se muestran en cuadrícula 3×4 sin scroll vertical, y podés alternar a Míos (N) con un toque.",
                    "Cuando encontrás un look favorito para una serie o tipo de video.",
                    "Se guardan solo de forma local en tu celular.",
                    "Nulo.")
                PlayerUi.infoCard(this, infoBody, "Rescate viejo (menú ⋮)",
                    "Activa desentrelazado automático, escalado Mitchell, denoise suave, CAS 20% y empuje de contraste/negros/vibrancia para videos ≤480p o antiguos.",
                    "Videos viejos MPEG/WMV/480p con rayas horizontales.",
                    "No usar en Modo Directo ni en 4K.",
                    "Bajo en resoluciones chicas.")
            }
            4 -> {
                PlayerUi.infoCard(this, infoBody, "Deband (Anti-franjas)",
                    "Aplica suavizado de degradados de 3 pasadas (threshold 64, range 20, grain 24) para limpiar franjas en cielos y sombras.",
                    "Videos 8-bit muy comprimidos, oscuros o de redes.",
                    "Videos con mucho grano cinematográfico o Modo Directo.",
                    "Bajo a medio.")
                PlayerUi.infoCard(this, infoBody, "Anti-ringing (Bordes limpios)",
                    "Limita el sobre-disparo de Mitchell/Spline/Lanczos (0.85) para evitar halos fantasmas alrededor de bordes y subtítulos.",
                    "Videos 480p/720p ampliados con escaladores avanzados.",
                    "Con Bilineal puro no produce cambio visible.",
                    "Muy bajo.")
                PlayerUi.infoCard(this, infoBody, "Pantalla dividida (Antes / Después)",
                    "Divide la imagen en dos con una línea blanca vertical: izquierda = video original sin filtros, derecha = todos tus ajustes aplicados en vivo.",
                    "Al calibrar color, CAS, Denoise o presets.",
                    "En Modo Directo o Ultra Fluido no se nota diferencia.",
                    "Funciona directo en GL clás. y gpu-next.")
                PlayerUi.infoCard(this, infoBody, "Sugerencia automática · Perfil automático",
                    "Sugerencia analiza códec, resolución, FPS y bitrate y propone un ajuste en 1 toque. Perfil automático protege la fluidez apagando filtros pesados si el video es ≥1440p o >50 FPS.",
                    "Al abrir distintos videos sin configurar a mano.",
                    "En Modo Directo los filtros ya están desactivados.",
                    "Mejora la fluidez en videos pesados.")
                PlayerUi.infoCard(this, infoBody, "IA (Tiempo real vs Offline)",
                    "En tiempo real con Vulkan / gpu-next se pueden explorar shaders ligeros como Anime4K v4, ArtCNN y FSRCNNX. IAs pesadas como Real-ESRGAN o Topaz solo corren offline en PC.",
                    "Para saber qué tecnología es viable hoy en Android.",
                    "El Moto G7 Power no corre difusión ni ESRGAN pesado en vivo.",
                    "Solo informativo por ahora.")
            }
            5 -> {
                PlayerUi.infoCard(this, infoBody, "Motor Vulkan + gpu-next (experimental)",
                    "Usa vo=gpu-next, gpu-api=vulkan y gpu-context=androidvk con un shader permanente //!PARAM (fc_param.glsl). Actualiza todos los deslizadores en 0 ms vía glsl-shader-opts sin recompilar.",
                    "Al mover barras de Color, Saturación, Tono o CAS sin tirones.",
                    "Si en Adreno 506 aparece pantalla negra, cambiá a GL next o GL clás.",
                    "Muy fluido y sin pausas al deslizar.")
                PlayerUi.infoCard(this, infoBody, "GL next (OpenGL + gpu-next)",
                    "Mismo motor moderno gpu-next y mismo shader //!PARAM sin recompilar, pero corriendo sobre OpenGL ES en vez de Vulkan.",
                    "Si Vulkan falla o da pantalla negra en tu GPU.",
                    "En videos 4K sin filtros puede rendir parecido a GL clás.",
                    "Rápido y más compatible que Vulkan.")
                PlayerUi.infoCard(this, infoBody, "GL clás. (OpenGL + gpu) y Modo Directo",
                    "GL clás. es el motor por defecto seguro: mueve brillo/contraste/gamma/sat/tono en 0 ms al deslizar y compila el shader GLSL al soltar. Directo omite OpenGL para máxima fluidez.",
                    "GL clás. como respaldo seguro. Directo para máxima fluidez en 4K.",
                    "Directo desactiva Color, Mejoras y Otros mientras está activo.",
                    "Directo es el modo más veloz posible.")
                PlayerUi.infoCard(this, infoBody, "Decodificador HW · HW+ · SW",
                    "HW usa el chip directo del celular. HW+ copia cuadros a RAM (más compatible pero más pesado). SW usa CPU como último recurso.",
                    "HW para casi todo (h264/hevc/vp9/vp8/mpeg4).",
                    "SW si el video no abre o muestra glitches en HW.",
                    "HW óptimo; SW muy exigente.")
            }
            else -> {
                PlayerUi.infoCard(this, infoBody, "Brillo y Volumen",
                    "Deslizá arriba/abajo en la mitad izquierda para brillo (1%–100%). En la mitad derecha para volumen (0%–100%).",
                    "Ajustes rápidos sin abrir menús.",
                    "No actúa mientras el candado o un panel están abiertos.",
                    "Nulo.")
                PlayerUi.infoCard(this, infoBody, "Doble toque · Mantener 2.0x · Salto",
                    "Doble toque izquierda/derecha salta 5s o 10s. Mantener pulsado reproduce a 2.0x temporalmente hasta soltar. Velocidad 0.5x–2.0x en ⋮ activa descarte inteligente arriba de 1.25x.",
                    "Para avanzar escenas rápido o ver clases/podcasts.",
                    "Desactivado mientras el panel flotante está abierto.",
                    "Descarte automático mantiene fluidez en 2.0x.")
                PlayerUi.infoCard(this, infoBody, "Candado e Inmersivo Android 10",
                    "El candado bloquea toques accidentales. El modo inmersivo oculta las barras del sistema automáticamente a los 3.2 segundos.",
                    "Al mirar videos acostado o sosteniendo el celular.",
                    "En pantalla Info el video se pausa hasta volver.",
                    "Nulo.")
            }
        }
    }
    private fun updSkip() { btnBack.setImageDrawable(PlayerUi.skip(this, mpv.skip, false)); btnFwd.setImageDrawable(PlayerUi.skip(this, mpv.skip, true)) }
    private fun updPlay() { btnPlay.setImageDrawable(PlayerUi.play(this, paused)) }
    private fun updTimes() {
        if (seeking) return
        val p = max(0.0, pos); val d = max(0.0, dur)
        tvEl.text = PlayerUi.fmtTime(p); tvEnd.text = if (mpv.showRem && d > 0.0) "-${PlayerUi.fmtTime(max(0.0, d - p))}" else PlayerUi.fmtTime(d)
        if (d > 0.0) bar.progress = ((p / d) * 1000.0).roundToInt().coerceIn(0, 1000)
    }
    private fun toast(t: String) { h.removeCallbacks(hideBadge); badge.text = t; badge.visibility = View.VISIBLE; badge.alpha = 1f; h.postDelayed(hideBadge, 1200L) }

    private fun formatZoom(scale: Double): String = when {
        scale >= 100.0 -> "${scale.roundToInt()}×"
        scale >= 10.0 -> String.format(Locale.US, "%.0f×", scale)
        else -> String.format(Locale.US, "%.1f×", scale)
    }

    private fun syncZoomChip() {
        if (mpv.zoom > 0.05f) {
            btnResetZoom.text = "${formatZoom(mpv.zoomScale())} · Rest."
            btnResetZoom.visibility = View.VISIBLE
        } else {
            btnResetZoom.visibility = View.GONE
        }
    }

    private fun showScrubPreview(sec: Double) {
        scrubTime.text = PlayerUi.fmtTime(sec)
        scrubCard.visibility = View.VISIBLE
        val u = curUri
        if (curIsUrl || u == null) return
        val bucket = (sec.toLong() / 2L) * 2L
        if (bucket == lastThumbSec) return
        lastThumbSec = bucket
        val cached = thumbCache.get(bucket)
        if (cached != null) {
            scrubThumb.setImageBitmap(cached)
            return
        }
        val targetUs = bucket * 1_000_000L
        scrubExec.execute {
            try {
                if (retriever == null || retrieverUri != u) {
                    try { retriever?.release() } catch (_: Exception) {}
                    val r = MediaMetadataRetriever()
                    r.setDataSource(this, u)
                    retriever = r; retrieverUri = u
                }
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever?.getScaledFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 90)
                } else {
                    retriever?.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                if (bmp != null) {
                    thumbCache.put(bucket, bmp)
                    runOnUiThread {
                        if (seeking && lastThumbSec == bucket) scrubThumb.setImageBitmap(bmp)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun promptOpenUrl() {
        val input = EditText(this).apply {
            hint = "YouTube, IG, X, TikTok, Gofile, Bunkr, Pixeldrain o .mp4/.m3u8"
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF888888.toInt())
        }
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Abrir URL / Streaming")
            .setView(input)
            .setPositiveButton("Reproducir") { _, _ ->
                val url = input.text?.toString()?.trim().orEmpty()
                if (url.isNotBlank()) startUrlPlayback(url) else toast("Pegá un enlace primero")
            }
            .setNeutralButton("Pegar", null)
            .setNegativeButton("Cancelar", null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                try {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clipTxt = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                    val found = UrlResolver.extractFirstUrl(clipTxt) ?: clipTxt.trim()
                    if (found.isNotBlank()) {
                        input.setText(found)
                        input.setSelection(found.length)
                    } else {
                        toast("Portapapeles vacío")
                    }
                } catch (_: Exception) {
                    toast("No se pudo leer portapapeles")
                }
            }
        }
        dlg.show()
    }

    private fun startUrlPlayback(rawUrl: String) {
        val url = UrlResolver.extractFirstUrl(rawUrl) ?: rawUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://") &&
            !url.startsWith("rtsp://") && !url.startsWith("rtmp://") && !url.startsWith("rtmps://")
        ) {
            toast("URL inválida (usá http/https)")
            return
        }
        curUri = null; curIsUrl = true; curMedia = null; curQualityIdx = 0
        lastThumbSec = -1L; thumbCache.evictAll()
        scrubCard.visibility = View.GONE; btnResetZoom.visibility = View.GONE
        btnQuality.visibility = View.GONE
        inPl = true; locked = false; btnUnlock.visibility = View.GONE
        home.visibility = View.GONE; ctrls.visibility = View.VISIBLE
        tvTitle.text = UrlResolver.hostOf(url).ifBlank { "Streaming" }
        tvInfo.text = "Analizando enlace..."
        pos = 0.0; dur = 0.0; lastSec = -1; metaOk = false; bar.progress = 0; updTimes()
        setZeroVolume()
        PlayerUi.immersive(window, root); setCtrls(true, true)

        urlResolver.resolve(
            rawUrl = url,
            onStatus = { st ->
                if (inPl && curIsUrl) tvInfo.text = st
            },
            onResult = { media ->
                if (!inPl || !curIsUrl) return@resolve
                curMedia = media
                curQualityIdx = media.defaultIndex.coerceIn(0, max(0, media.options.lastIndex))
                tvTitle.text = media.title
                tvInfo.text = "Conectando (${media.tier})..."
                if (media.durationSec > 0.0) dur = media.durationSec
                playQualityOption(curQualityIdx, 0.0, keepColor = false)
                h.removeCallbacks(metaRun)
                h.postDelayed(metaRun, 1100)
                h.postDelayed(metaRun, 2500)
                h.postDelayed({ if (inPl && curIsUrl) syncQualityChip() }, 2800)
            },
            onError = { err ->
                if (!inPl || !curIsUrl) return@resolve
                tvInfo.text = err
                toast(err)
            }
        )
    }

    private fun playQualityOption(qIdx: Int, startSec: Double, keepColor: Boolean) {
        val media = curMedia ?: return
        val safeIdx = qIdx.coerceIn(0, max(0, media.options.lastIndex))
        curQualityIdx = safeIdx
        val opt = media.options[safeIdx]
        if (!svOk) {
            pendingUrlAction = { playQualityOption(safeIdx, startSec, keepColor) }
            syncQualityChip()
            return
        }
        val ok = mpv.loadUrl(
            url = opt.videoUrl,
            startSec = startSec,
            audioUrl = opt.audioUrl,
            headers = opt.headers,
            keepColor = keepColor
        )
        if (!ok) {
            toast("No se pudo reproducir la calidad")
        }
        syncQualityChip()
    }

    private fun syncQualityChip() {
        if (!curIsUrl) { btnQuality.visibility = View.GONE; return }
        val media = curMedia
        val hlsTracks = if ((media?.options?.size ?: 0) <= 1) mpv.readVideoTracks() else emptyList()
        when {
            media != null && media.options.size > 1 -> {
                val opt = media.options.getOrNull(curQualityIdx)
                val shortLbl = when {
                    opt == null || opt.isAuto -> "Auto"
                    opt.height > 0 -> "${opt.height}p"
                    else -> opt.label.take(6)
                }
                btnQuality.text = shortLbl
                btnQuality.visibility = View.VISIBLE
            }
            hlsTracks.size > 1 -> {
                val sel = hlsTracks.firstOrNull { it.selected }
                btnQuality.text = if (sel != null && sel.height > 0) "${sel.height}p" else "Auto"
                btnQuality.visibility = View.VISIBLE
            }
            else -> btnQuality.visibility = View.GONE
        }
    }

    private fun showQualityPicker() {
        val media = curMedia
        if (media != null && media.options.size > 1) {
            val labels = media.options.mapIndexed { i, o ->
                if (i == curQualityIdx) "● ${o.label}" else o.label
            }.toTypedArray()
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Calidad de video (${media.tier})")
                .setItems(labels) { _, which ->
                    if (which != curQualityIdx) {
                        val resumeAt = pos
                        toast("Cambiando a ${media.options[which].label}...")
                        playQualityOption(which, resumeAt, keepColor = true)
                    }
                }
                .setNegativeButton("Cerrar", null)
                .show()
            return
        }
        val tracks = mpv.readVideoTracks()
        if (tracks.size > 1) {
            val labels = mutableListOf("Auto (adaptativo)")
            labels.addAll(tracks.map { if (it.selected) "● ${it.label}" else it.label })
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Calidad del stream")
                .setItems(labels.toTypedArray()) { _, which ->
                    if (which == 0) {
                        mpv.selectVideoTrack("auto")
                        btnQuality.text = "Auto"
                        toast("Calidad: Auto")
                    } else {
                        val tr = tracks[which - 1]
                        mpv.selectVideoTrack(tr.id)
                        btnQuality.text = if (tr.height > 0) "${tr.height}p" else tr.label
                        toast("Calidad: ${tr.label}")
                    }
                }
                .setNegativeButton("Cerrar", null)
                .show()
        } else {
            toast("Este video tiene una sola calidad")
        }
    }

    private fun triggerYtDlpUpdate() {
        if (ytDlpUpdating) { toast("Actualización en curso..."); return }
        ytDlpUpdating = true
        toast("Actualizando yt-dlp...")
        urlResolver.updateYtDlp { ok, msg ->
            ytDlpUpdating = false
            if (ok) ytDlpVerLabel = "OK"
            toast(msg)
            if (drawer.isOpen() && drawer.mode == ColorDrawer.Mode.OTROS2) {
                drawer.showMode(ColorDrawer.Mode.OTROS2, sT, sB, sR, sL)
            }
        }
    }

    private fun captureScreenshot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || sv.width <= 0 || sv.height <= 0) {
            toast("Captura no disponible"); return
        }
        val bmp = Bitmap.createBitmap(sv.width, sv.height, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(sv, bmp, { res ->
                if (res != PixelCopy.SUCCESS) {
                    try { bmp.recycle() } catch (_: Exception) {}
                    runOnUiThread { toast("No se pudo capturar") }
                    return@request
                }
                scrubExec.execute {
                    var ok = false
                    try {
                        val name = "FullColors_${System.currentTimeMillis()}.jpg"
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val cv = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/FullColors")
                            }
                            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                            if (uri != null) {
                                contentResolver.openOutputStream(uri)?.use { out ->
                                    ok = bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                                }
                            }
                        }
                    } catch (_: Exception) {}
                    try { bmp.recycle() } catch (_: Exception) {}
                    runOnUiThread { toast(if (ok) "Foto guardada en Pictures/FullColors" else "Error al guardar foto") }
                }
            }, h)
        } catch (_: Exception) {
            try { bmp.recycle() } catch (_: Exception) {}
            toast("Error al capturar")
        }
    }

    override fun surfaceCreated(hd: SurfaceHolder) { svOk = true; if (mpv.ready) try { MPVLib.attachSurface(hd.surface); pending?.let { pending = null; load(it) }; pendingUrlAction?.let { pendingUrlAction = null; it() } } catch (_: Exception) {} }
    override fun surfaceChanged(hd: SurfaceHolder, f: Int, w: Int, ht: Int) { mpv.set("android-surface-size", "${w}x${ht}") }
    override fun surfaceDestroyed(hd: SurfaceHolder) { svOk = false; if (mpv.ready) try { MPVLib.detachSurface() } catch (_: Exception) {} }
    override fun eventProperty(property: String) {}
    override fun eventProperty(property: String, value: Long) {}
    override fun eventProperty(property: String, value: String) {}
    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> runOnUiThread { paused = value; updPlay() }
            "eof-reached" -> if (value) runOnUiThread {
                if (inPl && !seeking) {
                    val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                    h.removeCallbacks(loopRun)
                    // Short delay before restarting continuously: subtle in portrait, brief breath in landscape
                    h.postDelayed(loopRun, if (land) 350L else 180L)
                }
            }
        }
    }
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
                mpv.attachPendingAudioIfNeeded()
                if (inPl && !metaOk) { tvInfo.text = mpv.readMeta(); applySurfaceAspect(); syncQualityChip(); if (mpv.applyAutoProfileForCurrent()) toast("Perfil automático ajustó filtros"); metaOk = true }
            }
        }
    }
    override fun event(eventId: Int) {
        if (eventId == 8) {
            mpv.attachPendingAudioIfNeeded()
        }
    }
}
