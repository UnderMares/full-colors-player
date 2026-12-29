package com.fullcolors.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MPVLib.MpvFormat
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), SurfaceHolder.Callback, MPVLib.EventObserver {

    private lateinit var videoSurface: SurfaceView
    private lateinit var emptyHint: TextView
    private lateinit var topBar: View
    private lateinit var bottomBar: View
    private lateinit var colorPanel: View
    private lateinit var seekBar: SeekBar
    private lateinit var txtTimePos: TextView
    private lateinit var txtTimeDur: TextView
    private lateinit var btnPlayPause: Button
    private lateinit var btnHwMode: Button

    private lateinit var seekBrightness: SeekBar
    private lateinit var seekContrast: SeekBar
    private lateinit var seekSaturation: SeekBar
    private lateinit var seekGamma: SeekBar
    private lateinit var seekHue: SeekBar
    private lateinit var seekSharpen: SeekBar
    private lateinit var chkDeband: CheckBox

    private lateinit var lblBrightness: TextView
    private lateinit var lblContrast: TextView
    private lateinit var lblSaturation: TextView
    private lateinit var lblGamma: TextView
    private lateinit var lblHue: TextView
    private lateinit var lblSharpen: TextView

    private var mpvInitialized = false
    private var surfaceReady = false
    private var pendingUri: Uri? = null
    private var isPaused = false
    private var durationSec = 0.0
    private var userSeeking = false
    private var controlsVisible = true
    private var hwModeIndex = 0

    private val hwModes = listOf(
        "HW+" to "mediacodec-copy",
        "HW" to "mediacodec",
        "SW" to "no"
    )

    private val prefs by lazy {
        getSharedPreferences("full_colors_prefs", Context.MODE_PRIVATE)
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            openVideoUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        enableImmersiveMode()

        bindViews()
        loadSavedColorSettings()
        initMpv()
        setupListeners()

        videoSurface.holder.addCallback(this)
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                if (surfaceReady) {
                    openVideoUri(uri)
                } else {
                    pendingUri = uri
                }
            }
        }
    }

    private fun bindViews() {
        videoSurface = findViewById(R.id.videoSurface)
        emptyHint = findViewById(R.id.emptyHint)
        topBar = findViewById(R.id.topBar)
        bottomBar = findViewById(R.id.bottomBar)
        colorPanel = findViewById(R.id.colorPanel)
        seekBar = findViewById(R.id.seekBar)
        txtTimePos = findViewById(R.id.txtTimePos)
        txtTimeDur = findViewById(R.id.txtTimeDur)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnHwMode = findViewById(R.id.btnHwMode)

        seekBrightness = findViewById(R.id.seekBrightness)
        seekContrast = findViewById(R.id.seekContrast)
        seekSaturation = findViewById(R.id.seekSaturation)
        seekGamma = findViewById(R.id.seekGamma)
        seekHue = findViewById(R.id.seekHue)
        seekSharpen = findViewById(R.id.seekSharpen)
        chkDeband = findViewById(R.id.chkDeband)

        lblBrightness = findViewById(R.id.lblBrightness)
        lblContrast = findViewById(R.id.lblContrast)
        lblSaturation = findViewById(R.id.lblSaturation)
        lblGamma = findViewById(R.id.lblGamma)
        lblHue = findViewById(R.id.lblHue)
        lblSharpen = findViewById(R.id.lblSharpen)
    }

    private fun initMpv() {
        if (mpvInitialized) return
        MPVLib.create(applicationContext)
        MPVLib.setOptionString("profile", "fast")
        MPVLib.setOptionString("vo", "gpu")
        MPVLib.setOptionString("gpu-context", "android")
        MPVLib.setOptionString("opengl-es", "yes")
        MPVLib.setOptionString("hwdec", hwModes[hwModeIndex].second)
        MPVLib.setOptionString("hwdec-codecs", "all")
        MPVLib.setOptionString("ao", "audiotrack,opensles")
        MPVLib.setOptionString("keep-open", "yes")
        MPVLib.setOptionString("deband-iterations", "1")
        MPVLib.setOptionString("deband-threshold", "35")
        MPVLib.setOptionString("deband-range", "16")
        MPVLib.init()

        MPVLib.addObserver(this)
        MPVLib.observeProperty("time-pos", MpvFormat.MPV_FORMAT_DOUBLE)
        MPVLib.observeProperty("duration", MpvFormat.MPV_FORMAT_DOUBLE)
        MPVLib.observeProperty("pause", MpvFormat.MPV_FORMAT_FLAG)

        mpvInitialized = true
        applyAllColorSettings()
    }

    private fun setupListeners() {
        videoSurface.setOnClickListener {
            if (colorPanel.visibility == View.VISIBLE) {
                colorPanel.visibility = View.GONE
            } else {
                controlsVisible = !controlsVisible
                val vis = if (controlsVisible) View.VISIBLE else View.GONE
                topBar.visibility = vis
                bottomBar.visibility = vis
            }
        }

        findViewById<Button>(R.id.btnOpen).setOnClickListener {
            pickVideoLauncher.launch(arrayOf("video/*"))
        }

        btnHwMode.setOnClickListener {
            hwModeIndex = (hwModeIndex + 1) % hwModes.size
            val (label, value) = hwModes[hwModeIndex]
            btnHwMode.text = label
            safeMpv { MPVLib.setPropertyString("hwdec", value) }
        }

        findViewById<Button>(R.id.btnColor).setOnClickListener {
            colorPanel.visibility =
                if (colorPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        btnPlayPause.setOnClickListener {
            safeMpv { MPVLib.setPropertyBoolean("pause", !isPaused) }
        }

        findViewById<Button>(R.id.btnBack10).setOnClickListener {
            safeMpv { MPVLib.command(arrayOf("seek", "-10", "relative")) }
        }

        findViewById<Button>(R.id.btnFwd10).setOnClickListener {
            safeMpv { MPVLib.command(arrayOf("seek", "10", "relative")) }
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && durationSec > 0) {
                    val target = durationSec * (progress / 1000.0)
                    txtTimePos.text = formatTime(target)
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar?) {
                userSeeking = true
            }

            override fun onStopTrackingTouch(bar: SeekBar?) {
                if (durationSec > 0 && bar != null) {
                    val target = durationSec * (bar.progress / 1000.0)
                    safeMpv { MPVLib.command(arrayOf("seek", target.toString(), "absolute")) }
                }
                userSeeking = false
            }
        })

        val colorListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    applyAllColorSettings()
                    saveColorSettings()
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        }

        seekBrightness.setOnSeekBarChangeListener(colorListener)
        seekContrast.setOnSeekBarChangeListener(colorListener)
        seekSaturation.setOnSeekBarChangeListener(colorListener)
        seekGamma.setOnSeekBarChangeListener(colorListener)
        seekHue.setOnSeekBarChangeListener(colorListener)
        seekSharpen.setOnSeekBarChangeListener(colorListener)

        chkDeband.setOnCheckedChangeListener { _, _ ->
            applyAllColorSettings()
            saveColorSettings()
        }

        findViewById<Button>(R.id.btnResetColor).setOnClickListener {
            seekBrightness.progress = 100
            seekContrast.progress = 100
            seekSaturation.progress = 100
            seekGamma.progress = 100
            seekHue.progress = 100
            seekSharpen.progress = 0
            chkDeband.isChecked = false
            applyAllColorSettings()
            saveColorSettings()
        }
    }

    private fun applyAllColorSettings() {
        val brightness = seekBrightness.progress - 100
        val contrast = seekContrast.progress - 100
        val saturation = seekSaturation.progress - 100
        val gamma = seekGamma.progress - 100
        val hue = seekHue.progress - 100
        val sharpen = seekSharpen.progress / 100.0
        val deband = chkDeband.isChecked

        lblBrightness.text = "Brillo: $brightness"
        lblContrast.text = "Contraste: $contrast"
        lblSaturation.text = "Saturación: $saturation"
        lblGamma.text = "Gamma: $gamma"
        lblHue.text = "Tono (Hue): $hue"
        lblSharpen.text = "Nitidez: ${seekSharpen.progress}%"

        safeMpv {
            MPVLib.setPropertyInt("brightness", brightness)
            MPVLib.setPropertyInt("contrast", contrast)
            MPVLib.setPropertyInt("saturation", saturation)
            MPVLib.setPropertyInt("gamma", gamma)
            MPVLib.setPropertyInt("hue", hue)
            MPVLib.setPropertyDouble("sharpen", sharpen)
            MPVLib.setPropertyBoolean("deband", deband)
        }
    }

    private fun saveColorSettings() {
        prefs.edit()
            .putInt("brightness", seekBrightness.progress)
            .putInt("contrast", seekContrast.progress)
            .putInt("saturation", seekSaturation.progress)
            .putInt("gamma", seekGamma.progress)
            .putInt("hue", seekHue.progress)
            .putInt("sharpen", seekSharpen.progress)
            .putBoolean("deband", chkDeband.isChecked)
            .apply()
    }

    private fun loadSavedColorSettings() {
        seekBrightness.progress = prefs.getInt("brightness", 100)
        seekContrast.progress = prefs.getInt("contrast", 100)
        seekSaturation.progress = prefs.getInt("saturation", 100)
        seekGamma.progress = prefs.getInt("gamma", 100)
        seekHue.progress = prefs.getInt("hue", 100)
        seekSharpen.progress = prefs.getInt("sharpen", 0)
        chkDeband.isChecked = prefs.getBoolean("deband", false)
    }

    private fun openVideoUri(uri: Uri) {
        if (!surfaceReady) {
            pendingUri = uri
            return
        }

        val targetPath = try {
            if (uri.scheme == "content") {
                val pfd = contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) "fd://${pfd.detachFd()}" else uri.toString()
            } else {
                uri.toString()
            }
        } catch (_: Exception) {
            uri.toString()
        }

        emptyHint.visibility = View.GONE
        safeMpv {
            MPVLib.command(arrayOf("loadfile", targetPath, "replace"))
            MPVLib.setPropertyBoolean("pause", false)
        }
        applyAllColorSettings()
    }

    private fun safeMpv(block: () -> Unit) {
        if (!mpvInitialized) return
        try {
            block()
        } catch (_: Exception) {
        }
    }

    private fun enableImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun formatTime(seconds: Double): String {
        val total = seconds.roundToInt().coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
        else String.format("%02d:%02d", m, s)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        safeMpv {
            MPVLib.attachSurface(holder.surface)
            MPVLib.setPropertyString("force-window", "yes")
            MPVLib.setPropertyString("vo", "gpu")
        }
        pendingUri?.let {
            pendingUri = null
            openVideoUri(it)
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        safeMpv {
            MPVLib.setPropertyString("android-surface-size", "${width}x$height")
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        safeMpv {
            MPVLib.setPropertyString("vo", "null")
            MPVLib.detachSurface()
        }
    }

    override fun onPause() {
        super.onPause()
        safeMpv { MPVLib.setPropertyBoolean("pause", true) }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (mpvInitialized) {
            safeMpv {
                MPVLib.removeObserver(this)
                MPVLib.destroy()
            }
            mpvInitialized = false
        }
    }

    override fun eventProperty(property: String) {}

    override fun eventProperty(property: String, value: Long) {}

    override fun eventProperty(property: String, value: Boolean) {
        if (property == "pause") {
            isPaused = value
            runOnUiThread {
                btnPlayPause.text = if (value) "Reproducir" else "Pausa"
            }
        }
    }

    override fun eventProperty(property: String, value: String) {}

    override fun eventProperty(property: String, value: Double) {
        runOnUiThread {
            when (property) {
                "duration" -> {
                    durationSec = value
                    txtTimeDur.text = formatTime(value)
                }
                "time-pos" -> {
                    if (!userSeeking && durationSec > 0) {
                        seekBar.progress = ((value / durationSec) * 1000.0).toInt().coerceIn(0, 1000)
                        txtTimePos.text = formatTime(value)
                    }
                }
            }
        }
    }

    override fun event(eventId: Int) {}
}
