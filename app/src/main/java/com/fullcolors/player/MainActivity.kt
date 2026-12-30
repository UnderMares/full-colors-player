package com.fullcolors.player

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.TypedValue
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.jdtech.mpv.MPVLib
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), SurfaceHolder.Callback, MPVLib.EventObserver {

    companion object {
        private const val PREFS_NAME = "full_colors_prefs"
        private const val KEY_SKIP_SECONDS = "skip_seconds"
        private const val KEY_HWDEC = "hwdec_mode"
        private const val KEY_SHOW_REMAINING = "show_remaining"
        private const val KEY_BRIGHTNESS = "color_brightness"
        private const val KEY_CONTRAST = "color_contrast"
        private const val KEY_SATURATION = "color_saturation"
        private const val KEY_GAMMA = "color_gamma"
        private const val KEY_HUE = "color_hue"
        private const val KEY_SHARPEN = "color_sharpen"
        private const val KEY_DEBAND = "color_deband"

        private const val MPV_FORMAT_FLAG = 3
        private const val MPV_FORMAT_DOUBLE = 5

        private const val AUTO_HIDE_MS = 2500L
        private const val BADGE_HIDE_MS = 1200L
    }

    private enum class AspectMode(val label: String) {
        ORIGINAL("Original"),
        RATIO_16_9("16:9"),
        RATIO_4_3("4:3"),
        STRETCH("Expandir"),
        FILL("Rellenar")
    }

    private enum class DecoderMode(val label: String, val mpvValue: String) {
        HW_PLUS("HW+", "mediacodec-copy"),
        HW("HW", "mediacodec"),
        SW("SW", "no")
    }

    private enum class ColorTab { BASICO, MEJORA, PRESETS }

    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())

    // Vistas principales
    private lateinit var rootLayout: FrameLayout
    private lateinit var surfaceView: SurfaceView
    private lateinit var tapOverlay: View
    private lateinit var homeOverlay: FrameLayout
    private lateinit var btnSelectVideo: TextView
    private lateinit var controlsOverlay: FrameLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var tvInfo: TextView
    private lateinit var btnMenu: ImageButton
    private lateinit var tvElapsed: TextView
    private lateinit var tvEndTime: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var btnLock: ImageButton
    private lateinit var btnRestart: ImageButton
    private lateinit var btnBackSkip: ImageButton
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnForwardSkip: ImageButton
    private lateinit var btnNext: ImageButton
    private lateinit var btnAspect: ImageButton
    private lateinit var btnUnlock: TextView
    private lateinit var tvBadge: TextView

    // Menú ⋮
    private lateinit var menuScrim: FrameLayout
    private lateinit var menuPanel: LinearLayout
    private lateinit var menuColor: TextView
    private lateinit var menuSkip: TextView
    private lateinit var menuDecoder: TextView
    private lateinit var menuSpeed: TextView

    // Panel de color
    private lateinit var colorPanel: LinearLayout
    private lateinit var tabBasico: TextView
    private lateinit var tabMejora: TextView
    private lateinit var tabPresets: TextView
    private lateinit var btnCompare: TextView
    private lateinit var btnResetColor: TextView
    private lateinit var btnCloseColor: TextView
    private lateinit var colorContentInner: LinearLayout

    // Estado de reproducción
    private var mpvInitialized = false
    private var surfaceReady = false
    private var inPlayer = false
    private var controlsVisible = false
    private var isLocked = false
    private var isPaused = false
    private var isSeeking = false
    private var durationSec = 0.0
    private var positionSec = 0.0
    private var showRemaining = false
    private var skipSeconds = 5
    private var aspectMode = AspectMode.ORIGINAL
    private var decoderMode = DecoderMode.HW_PLUS
    private val speedOptions = doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)
    private var speedIndex = 2

    // Playlist (permite usar >| cuando se eligen varios videos)
    private val playlist = mutableListOf<Uri>()
    private var currentIndex = -1
    private var pendingUri: Uri? = null
    private var currentFileSizeBytes: Long = -1L

    // Estado de color y mejora
    private var activeColorTab = ColorTab.BASICO
    private var compareOriginal = false
    private var brightness = 0
    private var contrast = 0
    private var saturation = 0
    private var gamma = 0
    private var hue = 0
    private var sharpen = 0 // 0..20 (equivale a 0.0..2.0)
    private var deband = false

    // Áreas seguras (para que las barras de Android nunca tapen los controles)
    private var safeTop = 0
    private var safeBottom = 0
    private var safeLeft = 0
    private var safeRight = 0

    private val autoHideRunnable = Runnable {
        if (inPlayer && !isLocked && menuScrim.visibility != View.VISIBLE && colorPanel.visibility != View.VISIBLE) {
            setControlsVisible(false)
        }
    }

    private val hideBadgeRunnable = Runnable {
        tvBadge.animate().alpha(0f).setDuration(160).withEndAction {
            tvBadge.visibility = View.GONE
        }.start()
    }

    private val refreshMetadataRunnable = Runnable {
        updateVideoMetadata()
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK || result.data == null) return@registerForActivityResult
        val data = result.data!!
        val selected = mutableListOf<Uri>()

        val clip = data.clipData
        if (clip != null && clip.itemCount > 0) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { selected.add(it) }
            }
        } else {
            data.data?.let { selected.add(it) }
        }

        if (selected.isEmpty()) return@registerForActivityResult

        playlist.clear()
        playlist.addAll(selected)
        currentIndex = 0
        openPlayerWithUri(playlist[0])
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        loadPreferences()

        bindViews()
        styleStaticViews()
        setupSafeInsets()
        setupListeners()
        applyImmersiveMode()
        updateColorPanelPosition()
        renderColorTab()

        surfaceView.holder.addCallback(this)
        initMpv()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    menuScrim.visibility == View.VISIBLE -> closeMenu()
                    colorPanel.visibility == View.VISIBLE -> closeColorPanel()
                    isLocked -> showBadge("Pantalla bloqueada")
                    inPlayer -> exitToHome()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyImmersiveMode()
        updateSafeInsetsFallback()
        updateColorPanelPosition()
        handler.postDelayed({ applyImmersiveMode() }, 120)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (mpvInitialized) {
            try {
                MPVLib.removeObserver(this)
                MPVLib.detachSurface()
                MPVLib.destroy()
            } catch (_: Exception) {
            }
            mpvInitialized = false
        }
        super.onDestroy()
    }

    private fun loadPreferences() {
        skipSeconds = if (prefs.getInt(KEY_SKIP_SECONDS, 5) == 10) 10 else 5
        showRemaining = prefs.getBoolean(KEY_SHOW_REMAINING, false)
        val savedHwdec = prefs.getString(KEY_HWDEC, DecoderMode.HW_PLUS.mpvValue)
        decoderMode = DecoderMode.entries.firstOrNull { it.mpvValue == savedHwdec } ?: DecoderMode.HW_PLUS
        brightness = prefs.getInt(KEY_BRIGHTNESS, 0)
        contrast = prefs.getInt(KEY_CONTRAST, 0)
        saturation = prefs.getInt(KEY_SATURATION, 0)
        gamma = prefs.getInt(KEY_GAMMA, 0)
        hue = prefs.getInt(KEY_HUE, 0)
        sharpen = prefs.getInt(KEY_SHARPEN, 0)
        deband = prefs.getBoolean(KEY_DEBAND, false)
    }

    private fun savePreferences() {
        prefs.edit()
            .putInt(KEY_SKIP_SECONDS, skipSeconds)
            .putBoolean(KEY_SHOW_REMAINING, showRemaining)
            .putString(KEY_HWDEC, decoderMode.mpvValue)
            .putInt(KEY_BRIGHTNESS, brightness)
            .putInt(KEY_CONTRAST, contrast)
            .putInt(KEY_SATURATION, saturation)
            .putInt(KEY_GAMMA, gamma)
            .putInt(KEY_HUE, hue)
            .putInt(KEY_SHARPEN, sharpen)
            .putBoolean(KEY_DEBAND, deband)
            .apply()
    }

    private fun bindViews() {
        rootLayout = findViewById(R.id.rootLayout)
        surfaceView = findViewById(R.id.surfaceView)
        tapOverlay = findViewById(R.id.tapOverlay)
        homeOverlay = findViewById(R.id.homeOverlay)
        btnSelectVideo = findViewById(R.id.btnSelectVideo)
        controlsOverlay = findViewById(R.id.controlsOverlay)
        topBar = findViewById(R.id.topBar)
        bottomBar = findViewById(R.id.bottomBar)
        tvTitle = findViewById(R.id.tvTitle)
        tvInfo = findViewById(R.id.tvInfo)
        btnMenu = findViewById(R.id.btnMenu)
        tvElapsed = findViewById(R.id.tvElapsed)
        tvEndTime = findViewById(R.id.tvEndTime)
        seekBar = findViewById(R.id.seekBar)
        btnLock = findViewById(R.id.btnLock)
        btnRestart = findViewById(R.id.btnRestart)
        btnBackSkip = findViewById(R.id.btnBackSkip)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnForwardSkip = findViewById(R.id.btnForwardSkip)
        btnNext = findViewById(R.id.btnNext)
        btnAspect = findViewById(R.id.btnAspect)
        btnUnlock = findViewById(R.id.btnUnlock)
        tvBadge = findViewById(R.id.tvBadge)

        menuScrim = findViewById(R.id.menuScrim)
        menuPanel = findViewById(R.id.menuPanel)
        menuColor = findViewById(R.id.menuColor)
        menuSkip = findViewById(R.id.menuSkip)
        menuDecoder = findViewById(R.id.menuDecoder)
        menuSpeed = findViewById(R.id.menuSpeed)

        colorPanel = findViewById(R.id.colorPanel)
        tabBasico = findViewById(R.id.tabBasico)
        tabMejora = findViewById(R.id.tabMejora)
        tabPresets = findViewById(R.id.tabPresets)
        btnCompare = findViewById(R.id.btnCompare)
        btnResetColor = findViewById(R.id.btnResetColor)
        btnCloseColor = findViewById(R.id.btnCloseColor)
        colorContentInner = findViewById(R.id.colorContentInner)
    }

    private fun styleStaticViews() {
        // Botón principal de inicio (blanco puro sobre negro)
        btnSelectVideo.background = roundedBox(Color.WHITE, 0, 0, 8f)

        // Etiqueta temporal
        tvBadge.background = roundedBox(Color.parseColor("#CC111111"), Color.parseColor("#33FFFFFF"), 1, 8f)

        // Botón de desbloqueo
        btnUnlock.background = roundedBox(Color.parseColor("#D9111111"), Color.parseColor("#55FFFFFF"), 1, 20f)

        // Menú desplegable ⋮
        menuPanel.background = roundedBox(Color.parseColor("#F50B0B0B"), Color.parseColor("#2EFFFFFF"), 1, 10f)

        // Panel de color
        colorPanel.background = roundedBox(Color.parseColor("#F50A0A0A"), Color.parseColor("#28FFFFFF"), 1, 0f)
        btnCompare.background = roundedBox(Color.TRANSPARENT, Color.parseColor("#33FFFFFF"), 1, 6f)
        btnResetColor.background = roundedBox(Color.TRANSPARENT, Color.parseColor("#22FFFFFF"), 1, 6f)

        // Timeline minimalista monocromática (línea fina de 2dp + círculo pequeño blanco)
        styleSeekBar(seekBar, 2f, 10f)

        // Iconos vectoriales nítidos monocromáticos
        btnMenu.setImageDrawable(MenuDotsIcon())
        btnLock.setImageDrawable(LockIcon())
        btnRestart.setImageDrawable(SkipEdgeIcon(isNext = false))
        btnNext.setImageDrawable(SkipEdgeIcon(isNext = true))
        btnAspect.setImageDrawable(AspectWindowIcon())
        updateSkipIcons()
        updatePlayPauseIcon()
        updateMenuLabels()
    }

    private fun styleSeekBar(bar: SeekBar, trackDp: Float, thumbDp: Float) {
        val trackHeight = dp(trackDp)
        val bgTrack = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.parseColor("#4DFFFFFF"))
            setSize(-1, trackHeight)
            cornerRadius = trackHeight / 2f
        }
        val fgTrack = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            setSize(-1, trackHeight)
            cornerRadius = trackHeight / 2f
        }
        val progressClip = ClipDrawable(fgTrack, Gravity.START, ClipDrawable.HORIZONTAL)
        val layers = LayerDrawable(arrayOf(bgTrack, progressClip)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
            setLayerHeight(0, trackHeight)
            setLayerHeight(1, trackHeight)
            setLayerGravity(0, Gravity.CENTER_VERTICAL)
            setLayerGravity(1, Gravity.CENTER_VERTICAL)
        }
        bar.progressDrawable = layers
        bar.thumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
            setSize(dp(thumbDp), dp(thumbDp))
        }
    }

    private fun applyImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, rootLayout)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())

        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                )
        }
    }

    private fun setupSafeInsets() {
        updateSafeInsetsFallback()
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val sys = insets.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val statusDimen = getSystemDimen("status_bar_height", dp(24f))
            val navDimen = getSystemDimen("navigation_bar_height", dp(48f))

            safeTop = max(sys.top, statusDimen)
            if (isLandscape) {
                safeBottom = max(sys.bottom, 0)
                safeLeft = max(sys.left, 0)
                safeRight = max(sys.right, navDimen)
            } else {
                safeBottom = max(sys.bottom, navDimen)
                safeLeft = max(sys.left, 0)
                safeRight = max(sys.right, 0)
            }
            applySafePadding()
            insets
        }
    }

    private fun updateSafeInsetsFallback() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val statusDimen = getSystemDimen("status_bar_height", dp(24f))
        val navDimen = getSystemDimen("navigation_bar_height", dp(48f))
        safeTop = max(safeTop, statusDimen)
        if (isLandscape) {
            safeBottom = 0
            safeRight = max(safeRight, navDimen)
        } else {
            safeBottom = max(safeBottom, navDimen)
            safeLeft = 0
            safeRight = 0
        }
        applySafePadding()
    }

    private fun applySafePadding() {
        // El fondo oscuro de las barras llega hasta el borde,
        // pero el contenido queda siempre dentro del área segura.
        topBar.setPadding(safeLeft, safeTop, safeRight, 0)
        bottomBar.setPadding(safeLeft, 0, safeRight, safeBottom)

        val menuLp = menuPanel.layoutParams as FrameLayout.LayoutParams
        menuLp.topMargin = safeTop + dp(56f)
        menuLp.marginEnd = safeRight + dp(12f)
        menuPanel.layoutParams = menuLp

        val unlockLp = btnUnlock.layoutParams as FrameLayout.LayoutParams
        unlockLp.bottomMargin = max(safeBottom, dp(40f)) + dp(20f)
        btnUnlock.layoutParams = unlockLp
    }

    private fun getSystemDimen(name: String, fallbackPx: Int): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else fallbackPx
    }

    private fun setupListeners() {
        btnSelectVideo.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            pickVideoLauncher.launch(intent)
        }

        // Toque en pantalla: muestra u oculta los controles
        tapOverlay.setOnClickListener {
            if (!inPlayer) return@setOnClickListener
            if (isLocked) {
                toggleUnlockButton()
                return@setOnClickListener
            }
            if (menuScrim.visibility == View.VISIBLE) {
                closeMenu()
                return@setOnClickListener
            }
            if (colorPanel.visibility == View.VISIBLE) 
