package com.fullcolors.player

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import dev.jdtech.mpv.MPVLib
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

class MpvCtl(private val ctx: Context, private val prefs: SharedPreferences) {
    enum class Aspect(val label: String, val ka: String, val ar: String, val ps: String, val ratio: Double) {
        ORIGINAL("Original", "yes", "-1", "0.0", 0.0),
        R16_9("16:9", "yes", "16:9", "0.0", 16.0 / 9.0),
        R4_3("4:3", "yes", "4:3", "0.0", 4.0 / 3.0),
        STRETCH("Expandir", "no", "-1", "0.0", -1.0),
        FILL("Rellenar", "yes", "-1", "1.0", -2.0),
        R18_9("18:9", "yes", "18:9", "0.0", 18.0 / 9.0),
        R21_9("21:9", "yes", "21:9", "0.0", 21.0 / 9.0)
    }
    enum class Dec(val label: String, val mpv: String) { HW("HW", "mediacodec"), HW_P("HW+", "mediacodec-copy"), SW("SW", "no") }

    data class CustomPreset(val id: String, val name: String, val json: JSONObject)
    data class VideoHint(val label: String, val tip: String, val apply: () -> Unit)
    data class VideoTrack(val id: String, val label: String, val height: Int, val fps: Int, val selected: Boolean)

    @Volatile private var pendingAudioUrl: String? = null

    private val shHandler = Handler(Looper.getMainLooper())
    private var shVer = 0
    private var lastShaderFile: File? = null
    private var shLoaded = false
    private var paramLoaded = false
    private var paramFile: File? = null
    private var lastShaderSrc: String? = null
    private var lastHdr = -1
    private var lastScl = -1
    private var lastHp: Boolean? = null
    private var lastDb: Boolean? = null
    private var lastAr: Boolean? = null
    private var lastInterp: Boolean? = null
    private var lastBr = Float.NaN
    private var lastCo = Float.NaN
    private var lastGa = Float.NaN
    private var lastSa = Float.NaN
    private var lastHu = Float.NaN
    private var lastSh = -1
    private var lastSpd = Double.NaN
    private var lastZoom = Float.NaN
    private var lastPanX = Float.NaN
    private var lastPanY = Float.NaN
    private val shRun = Runnable { pushShaderNow() }

    var ready = false
    var skip = if (prefs.getInt("skip", 5) == 10) 10 else 5
    var showRem = prefs.getBoolean("rem", false)
    var dec = Dec.entries.firstOrNull { it.mpv == prefs.getString("hwdec_v2", Dec.HW.mpv) } ?: Dec.HW
    var directMode = prefs.getBoolean("direct_mode", false)
    // 0 = Vulkan + gpu-next (experimental), 1 = OpenGL + gpu-next, 2 = OpenGL + gpu (classic safe default)
    var engineMode = prefs.getInt("engine_mode_v2", 2).coerceIn(0, 2)
    var deband = prefs.getBoolean("deband", false)
    var antiRing = prefs.getBoolean("antiring", false)
    var autoProfile = prefs.getBoolean("auto_profile", false)
    var splitCmp = false
    var activePresetId = "original"
    private var _oldRescue = false
    val oldRescue: Boolean get() = _oldRescue
    var asp = Aspect.ORIGINAL
    val speeds = doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)
    var spIdx = 2
    var cmpOrig = false
    var balR = 0f; var balG = 0f; var balB = 0f
    var sCurve = false
    var deblock = 0
    var interp = false
    var lutPath: String? = null
    var zoom = 0f; var panX = 0f; var panY = 0f

    // Session-only color & enhancements: always start neutral (Original) on every video!
    var br = 0f; var co = 0f; var sa = 0f; var ga = 0f; var hu = 0f
    var tmp = 0f; var tnt = 0f; var vib = 0f; var shd = 0f; var hi = 0f; var blk = 0f
    var sh = 0; var cas = 0; var anm = 0; var dn = 0
    var hdr = 0; var scl = 0; var hp = false; var ultra = false

    var fileSize = -1L

    // Only persist general preferences (NOT per-video color adjustments)
    fun save() = prefs.edit()
        .putInt("skip", skip).putBoolean("rem", showRem)
        .putString("hwdec_v2", dec.mpv).putBoolean("direct_mode", directMode)
        .putInt("engine_mode_v2", engineMode)
        .putBoolean("deband", deband).putBoolean("antiring", antiRing)
        .putBoolean("auto_profile", autoProfile)
        .apply()

    fun init(obs: MPVLib.EventObserver) {
        try {
            MPVLib.create(ctx.applicationContext)
            val initVo = when {
                directMode -> "mediacodec_embed"
                engineMode == 2 -> "gpu"
                else -> "gpu-next"
            }
            val initApi = if (engineMode == 0) "vulkan" else "opengl"
            val initCtx = if (engineMode == 0) "androidvk" else "android"
            mapOf(
                "config" to "no", "profile" to "fast",
                "vo" to initVo,
                "gpu-context" to initCtx, "gpu-api" to initApi, "opengl-es" to "yes",
                "ao" to "audiotrack,opensles", "hwdec" to (if (directMode) "mediacodec" else dec.mpv),
                "hwdec-codecs" to "h264,hevc,vp9,vp8,mpeg4,mpeg2video,h263",
                "scale" to "bilinear", "cscale" to "bilinear", "dscale" to "bilinear",
                "correct-downscaling" to "no", "linear-downscaling" to "no", "sigmoid-upscaling" to "no",
                "dither-depth" to "no", "deband" to "no",
                "fbo-format" to "rgba8", "cache" to "yes",
                "video-sync" to "audio", "framedrop" to "vo",
                "hr-seek" to "no", "hr-seek-framedrop" to "yes",
                "scale-antiring" to "0", "cscale-antiring" to "0", "dscale-antiring" to "0",
                "swapchain-depth" to "3", "gpu-shader-cache" to "no", "opengl-early-flush" to "no",
                "af" to "scaletempo",
                "vd-lavc-fast" to "yes", "vd-lavc-dr" to "yes", "vd-lavc-threads" to "6",
                "vd-lavc-skiploopfilter" to "nonref", "audio-buffer" to "0.25",
                "demuxer-max-bytes" to "20MiB", "demuxer-max-back-bytes" to "6MiB",
                "demuxer-readahead-secs" to "2",
                "keep-open" to "yes", "sub-auto" to "fuzzy"
            ).forEach { MPVLib.setOptionString(it.key, it.value) }
            MPVLib.init(); MPVLib.addObserver(obs)
            MPVLib.observeProperty("time-pos", 5); MPVLib.observeProperty("duration", 5)
            MPVLib.observeProperty("pause", 3); MPVLib.observeProperty("eof-reached", 3)
            ready = true; applyColor(true); applyAsp()
        } catch (_: Exception) { ready = false }
    }

    fun destroy(obs: MPVLib.EventObserver) {
        shHandler.removeCallbacks(shRun)
        if (!ready) return
        try { MPVLib.removeObserver(obs); MPVLib.detachSurface(); MPVLib.destroy() } catch (_: Exception) {}
        ready = false
    }

    fun set(k: String, v: String) { if (ready) try { MPVLib.setPropertyString(k, v) } catch (_: Exception) {} }
    private fun setNum(k: String, v: Float) = set(k, String.format(Locale.US, "%.2f", v))
    fun cmd(vararg a: String) { if (ready) try { MPVLib.command(arrayOf(*a)) } catch (_: Exception) {} }

    private fun setEqCached(brV: Float, coV: Float, gaV: Float, saV: Float, huV: Float) {
        if (brV != lastBr) { lastBr = brV; setNum("brightness", brV) }
        if (coV != lastCo) { lastCo = coV; setNum("contrast", coV) }
        if (gaV != lastGa) { lastGa = gaV; setNum("gamma", gaV) }
        if (saV != lastSa) { lastSa = saV; setNum("saturation", saV) }
        if (huV != lastHu) { lastHu = huV; setNum("hue", huV) }
    }

    fun applyZoom(z: Float, px: Float = panX, py: Float = panY) {
        zoom = z.coerceIn(0f, 10.5f)
        val maxPan = if (zoom <= 0.02f) 0f else 0.49f
        panX = if (zoom <= 0.02f) 0f else px.coerceIn(-maxPan, maxPan)
        panY = if (zoom <= 0.02f) 0f else py.coerceIn(-maxPan, maxPan)
        if (zoom != lastZoom) { lastZoom = zoom; set("video-zoom", String.format(Locale.US, "%.3f", zoom)) }
        if (panX != lastPanX) { lastPanX = panX; set("video-pan-x", String.format(Locale.US, "%.4f", panX)) }
        if (panY != lastPanY) { lastPanY = panY; set("video-pan-y", String.format(Locale.US, "%.4f", panY)) }
    }

    fun resetZoom() = applyZoom(0f, 0f, 0f)
    fun zoomScale(): Double = Math.pow(2.0, zoom.toDouble())

    fun applyAsp() { set("keepaspect", asp.ka); set("video-aspect-override", asp.ar); set("panscan", asp.ps) }

    fun applyColor(immediate: Boolean = false) {
        applyEngine()
        applyColorOnly(immediate)
    }

    fun applyColorOnly(immediate: Boolean = false) {
        if (directMode || cmpOrig || ultra) {
            setEqCached(0f, 0f, 0f, 0f, 0f)
            shHandler.removeCallbacks(shRun)
            if (engineMode != 2 && paramLoaded) pushParamOptsZero() else clearShader()
            return
        }
        if (engineMode != 2) {
            ensureParamShader()
            if (paramLoaded) {
                setEqCached(0f, 0f, 0f, 0f, 0f)
                shHandler.removeCallbacks(shRun)
                pushParamOpts()
                return
            }
            setEqCached(
                br.coerceIn(-100f, 100f),
                co.coerceIn(-100f, 100f),
                ga.coerceIn(-100f, 100f),
                sa.coerceIn(-100f, 100f),
                hu.coerceIn(-180f, 180f)
            )
            return
        }
        // Classic OpenGL vo=gpu path: ZERO shader recompile while dragging!
        // Native equalizer responds in 0 ms during drag; exact GLSL compiles once on release.
        if (splitCmp && immediate) {
            setEqCached(0f, 0f, 0f, 0f, 0f)
        } else if (!splitCmp) {
            setEqCached(
                br.coerceIn(-100f, 100f),
                co.coerceIn(-100f, 100f),
                ga.coerceIn(-100f, 100f),
                if (immediate) 0f else sa.coerceIn(-100f, 100f),
                if (immediate) 0f else hu.coerceIn(-180f, 180f)
            )
        }
        shHandler.removeCallbacks(shRun)
        if (immediate) pushShaderNow()
    }

    fun flushShader() {
        shHandler.removeCallbacks(shRun)
        pushShaderNow()
    }

    fun applyEngine() {
        val effSh = if (cmpOrig || ultra) 0 else sh
        if (effSh != lastSh) {
            lastSh = effSh
            set("sharpen", if (effSh == 0) "0" else String.format(Locale.US, "%.1f", effSh / 10.0))
        }


        val effHdr = if (cmpOrig || ultra) 0 else hdr
        if (effHdr != lastHdr) {
            lastHdr = effHdr
            when (effHdr) {
                1 -> { set("tone-mapping", "clip"); set("hdr-compute-peak", "no") }
                2 -> { set("tone-mapping", "hable"); set("hdr-compute-peak", "yes"); set("target-peak", "320") }
                3 -> { set("tone-mapping", "bt.2390"); set("hdr-compute-peak", "yes"); set("target-peak", "203") }
                else -> { set("tone-mapping", "auto"); set("hdr-compute-peak", "no") }
            }
        }

        val effScl = if (cmpOrig || ultra) 0 else scl
        if (effScl != lastScl) {
            lastScl = effScl
            val scName = when (effScl) { 1 -> "mitchell"; 2 -> "spline36"; 3 -> "lanczos"; else -> "bilinear" }
            set("scale", scName); set("cscale", scName); set("dscale", scName)
        }

        val effHp = if (cmpOrig || ultra) false else hp
        if (effHp != lastHp) {
            lastHp = effHp
            if (effHp) {
                set("correct-downscaling", "yes"); set("linear-downscaling", "yes")
                set("sigmoid-upscaling", "yes"); set("dither-depth", "auto")
            } else {
                set("correct-downscaling", "no"); set("linear-downscaling", "no")
                set("sigmoid-upscaling", "no"); set("dither-depth", "no")
            }
        }

        val effDb = if (cmpOrig || ultra || directMode) false else deband
        if (effDb != lastDb) {
            lastDb = effDb
            if (effDb) {
                set("deband", "yes")
                set("deband-iterations", "3")
                set("deband-threshold", "64")
                set("deband-range", "20")
                set("deband-grain", "24")
            } else {
                set("deband", "no")
            }
        }

        val effAr = if (cmpOrig || ultra || directMode) false else antiRing
        if (effAr != lastAr) {
            lastAr = effAr
            val arVal = if (effAr) "0.85" else "0"
            set("scale-antiring", arVal); set("cscale-antiring", arVal); set("dscale-antiring", arVal)
        }

        val effInterp = if (cmpOrig || ultra || directMode) false else interp
        if (effInterp != lastInterp) {
            lastInterp = effInterp
            if (effInterp) {
                set("video-sync", "display-resample")
                set("interpolation", "yes")
                set("tscale", "oversample")
            } else {
                set("interpolation", "no")
                set("video-sync", "audio")
            }
        }
    }

    private fun ensureParamShader() {
        if (paramLoaded && paramFile?.exists() == true) return
        try {
            val f = File(ctx.cacheDir, MpvShaders.PARAM_FILE)
            f.writeText(MpvShaders.buildParam())
            f.setReadable(true, false)
            cmd("change-list", "glsl-shaders", "clr", "")
            cmd("change-list", "glsl-shaders", "set", f.absolutePath)
            paramFile = f
            paramLoaded = true
            shLoaded = false
            lastShaderSrc = null
        } catch (_: Exception) {}
    }

    private fun fmtOpt(name: String, v: Float) =
        "$name=${String.format(Locale.US, "%.2f", v)}"

    private fun pushParamOpts() {
        if (!ready || directMode || engineMode == 2) return
        val opts = listOf(
            fmtOpt("fc_br", br.coerceIn(-100f, 100f)),
            fmtOpt("fc_co", co.coerceIn(-100f, 200f)),
            fmtOpt("fc_ga", ga.coerceIn(-100f, 100f)),
            fmtOpt("fc_sa", sa.coerceIn(-100f, 200f)),
            fmtOpt("fc_hu", hu.coerceIn(-180f, 180f)),
            fmtOpt("fc_tm", tmp.coerceIn(-100f, 100f)),
            fmtOpt("fc_ti", tnt.coerceIn(-100f, 100f)),
            fmtOpt("fc_vb", vib.coerceIn(-100f, 100f)),
            fmtOpt("fc_sd", shd.coerceIn(-100f, 100f)),
            fmtOpt("fc_hi", hi.coerceIn(-100f, 100f)),
            fmtOpt("fc_bk", blk.coerceIn(-100f, 100f)),
            fmtOpt("fc_cs", cas.coerceIn(0, 100).toFloat()),
            fmtOpt("fc_an", anm.coerceIn(0, 2).toFloat()),
            fmtOpt("fc_dn", dn.coerceIn(0, 2).toFloat()),
            fmtOpt("fc_db", deblock.coerceIn(0, 2).toFloat()),
            fmtOpt("fc_rr", balR.coerceIn(-50f, 50f)),
            fmtOpt("fc_gg", balG.coerceIn(-50f, 50f)),
            fmtOpt("fc_bb", balB.coerceIn(-50f, 50f)),
            fmtOpt("fc_sc", if (sCurve) 1f else 0f),
            fmtOpt("fc_sp", if (splitCmp) 1f else 0f)
        ).joinToString(",")
        set("glsl-shader-opts", opts)
    }

    private fun pushParamOptsZero() {
        if (!ready || !paramLoaded) return
        val opts = listOf(
            fmtOpt("fc_br", 0f), fmtOpt("fc_co", 0f), fmtOpt("fc_ga", 0f),
            fmtOpt("fc_sa", 0f), fmtOpt("fc_hu", 0f), fmtOpt("fc_tm", 0f),
            fmtOpt("fc_ti", 0f), fmtOpt("fc_vb", 0f), fmtOpt("fc_sd", 0f),
            fmtOpt("fc_hi", 0f), fmtOpt("fc_bk", 0f), fmtOpt("fc_cs", 0f),
            fmtOpt("fc_an", 0f), fmtOpt("fc_dn", 0f), fmtOpt("fc_db", 0f),
            fmtOpt("fc_rr", 0f), fmtOpt("fc_gg", 0f), fmtOpt("fc_bb", 0f),
            fmtOpt("fc_sc", 0f), fmtOpt("fc_sp", 0f)
        ).joinToString(",")
        set("glsl-shader-opts", opts)
    }

    fun applyLut(path: String?) {
        lutPath = path
        if (path.isNullOrBlank()) set("lut-file", "")
        else set("lut-file", path)
    }

    fun applyDeblock(lvl: Int) { deblock = lvl.coerceIn(0, 2); applyColorOnly(true) }
    fun applyInterp(on: Boolean) { interp = on; applyEngine() }
    fun applySCurve(on: Boolean) { sCurve = on; applyColorOnly(true) }

    fun videoCategory(): String {
        if (!ready) return "hd"
        val w = MPVLib.getPropertyInt("width") ?: 0
        val ht = MPVLib.getPropertyInt("height") ?: 0
        val fps = MPVLib.getPropertyDouble("container-fps") ?: MPVLib.getPropertyDouble("estimated-vf-fps") ?: 0.0
        val pf = (MPVLib.getPropertyString("video-params/pixelformat") ?: "").lowercase(Locale.US)
        val pri = (MPVLib.getPropertyString("video-params/primaries") ?: "").lowercase(Locale.US)
        return when {
            pri.contains("2020") || pf.contains("10") || pf.contains("p010") || pf.contains("12") -> "hdr"
            w >= 2560 || ht >= 1440 || fps > 50.0 -> "heavy"
            minOf(w, ht) in 1..480 -> "low"
            else -> "hd"
        }
    }

    fun saveAutoRule(): String {
        val cat = videoCategory()
        val o = JSONObject()
            .put("cas", cas).put("scl", scl).put("dn", dn).put("hdr", hdr)
            .put("db", deblock).put("deband", deband).put("ar", antiRing)
            .put("sc", sCurve).put("br", br.toDouble()).put("co", co.toDouble())
        prefs.edit().putString("auto_rule_$cat", o.toString()).apply()
        return cat.uppercase(Locale.US)
    }

    fun applyDeband(on: Boolean) { deband = on; applyEngine(); save() }
    fun applyAntiRing(on: Boolean) { antiRing = on; applyEngine(); save() }
    fun applySplit(on: Boolean) { splitCmp = on; applyColorOnly(true) }
    fun applyAutoProfile(on: Boolean) { autoProfile = on; save(); if (on) applyAutoProfileForCurrent() }
    fun applyEngineMode(mode: Int) {
        engineMode = mode.coerceIn(0, 2)
        paramLoaded = false
        shLoaded = false
        lastShaderSrc = null
        lastHdr = -1; lastScl = -1; lastHp = null; lastDb = null; lastAr = null; lastInterp = null; lastSh = -1
        lastBr = Float.NaN; lastCo = Float.NaN; lastGa = Float.NaN; lastSa = Float.NaN; lastHu = Float.NaN
        save()
        if (!directMode) {
            val vo = if (engineMode == 2) "gpu" else "gpu-next"
            val api = if (engineMode == 0) "vulkan" else "opengl"
            val ctxName = if (engineMode == 0) "androidvk" else "android"
            set("gpu-context", ctxName)
            set("gpu-api", api)
            set("vo", vo)
            cmd("change-list", "glsl-shaders", "clr", "")
        }
        applyColor(true)
    }

    fun applyAutoProfileForCurrent(): Boolean {
        if (!ready || !autoProfile || directMode) return false
        val w = MPVLib.getPropertyInt("width") ?: 0
        val ht = MPVLib.getPropertyInt("height") ?: 0
        val fps = MPVLib.getPropertyDouble("container-fps") ?: MPVLib.getPropertyDouble("estimated-vf-fps") ?: 0.0
        val cat = videoCategory()
        val savedRule = prefs.getString("auto_rule_$cat", null)
        if (!savedRule.isNullOrBlank()) {
            return try {
                val o = JSONObject(savedRule)
                cas = o.optInt("cas", cas); scl = o.optInt("scl", scl); dn = o.optInt("dn", dn)
                hdr = o.optInt("hdr", hdr); deblock = o.optInt("db", deblock)
                deband = o.optBoolean("deband", deband); antiRing = o.optBoolean("ar", antiRing)
                sCurve = o.optBoolean("sc", sCurve)
                br = o.optDouble("br", br.toDouble()).toFloat()
                co = o.optDouble("co", co.toDouble()).toFloat()
                applyColor(true)
                true
            } catch (_: Exception) { false }
        }
        if (w >= 2560 || ht >= 1440 || fps > 50.0) {
            var changed = false
            if (dn > 0) { dn = 0; changed = true }
            if (scl > 1) { scl = 0; changed = true }
            if (deband) { deband = false; changed = true }
            if (changed) applyColor(true)
            return changed
        }
        return false
    }

    private fun clearShader() {
        if (shLoaded || paramLoaded || lastShaderSrc != null) {
            cmd("change-list", "glsl-shaders", "clr", "")
            lastShaderFile?.let { try { it.delete() } catch (_: Exception) {} }
            lastShaderFile = null
            shLoaded = false
            paramLoaded = false
            lastShaderSrc = null
        }
    }

    private fun pushShaderNow() {
        if (!ready || directMode || cmpOrig || ultra) {
            if (engineMode != 2) pushParamOptsZero() else clearShader()
            return
        }
        if (engineMode != 2) {
            ensureParamShader()
            pushParamOpts()
            return
        }
        val extraCo = (co - 100f).coerceAtLeast(0f)
        val srcKey = MpvShaders.build(extraCo, sa, hu, tmp, tnt, vib, shd, hi, blk, cas, anm, dn, 0, splitCmp, br, co, ga, balR, balG, balB, sCurve, deblock)
        if (srcKey == null) { clearShader(); return }
        if (srcKey == lastShaderSrc && shLoaded) return
        try {
            val nextVer = ++shVer
            val src = MpvShaders.build(extraCo, sa, hu, tmp, tnt, vib, shd, hi, blk, cas, anm, dn, nextVer, splitCmp, br, co, ga, balR, balG, balB, sCurve, deblock) ?: return
            val prev = lastShaderFile
            val f = File(ctx.cacheDir, "fc_out_${nextVer}.glsl")
            f.writeText(src)
            f.setReadable(true, false)
            cmd("change-list", "glsl-shaders", "clr", "")
            cmd("change-list", "glsl-shaders", "set", f.absolutePath)
            prev?.let { try { it.delete() } catch (_: Exception) {} }
            lastShaderFile = f
            shLoaded = true
            lastShaderSrc = srcKey
        } catch (_: Exception) {}
    }

    fun applySpeed(spd: Double) {
        if (spd == lastSpd) return
        lastSpd = spd
        set("framedrop", if (spd > 1.25) "decoder+vo" else "vo")
        set("speed", String.format(Locale.US, "%.2f", spd))
    }

    fun setOldRescue(on: Boolean) {
        _oldRescue = on
        if (on) {
            set("deinterlace", "auto")
            co = 8f; blk = 6f; vib = 12f; cas = 20; dn = 1; scl = 1
            ultra = false; cmpOrig = false; activePresetId = "old"
            applyColor(true)
        } else {
            set("deinterlace", "no")
            resetSessionColor()
        }
    }

    fun isPinned(land: Boolean) = prefs.getBoolean(if (land) "pin_land" else "pin_port", false)
    fun pinX(land: Boolean) = prefs.getFloat(if (land) "pin_land_x" else "pin_port_x", 0f)
    fun pinY(land: Boolean) = prefs.getFloat(if (land) "pin_land_y" else "pin_port_y", 0f)
    fun savePin(land: Boolean, x: Float, y: Float) = prefs.edit()
        .putBoolean(if (land) "pin_land" else "pin_port", true)
        .putFloat(if (land) "pin_land_x" else "pin_port_x", x)
        .putFloat(if (land) "pin_land_y" else "pin_port_y", y)
        .apply()
    fun clearPin(land: Boolean) = prefs.edit()
        .putBoolean(if (land) "pin_land" else "pin_port", false)
        .remove(if (land) "pin_land_x" else "pin_port_x")
        .remove(if (land) "pin_land_y" else "pin_port_y")
        .apply()

    fun resetSessionColor() {
        br = 0f; co = 0f; sa = 0f; ga = 0f; hu = 0f
        tmp = 0f; tnt = 0f; vib = 0f; shd = 0f; hi = 0f; blk = 0f
        sh = 0; cas = 0; anm = 0; dn = 0
        balR = 0f; balG = 0f; balB = 0f; sCurve = false; deblock = 0; interp = false
        hdr = 0; scl = 0; hp = false; ultra = false; cmpOrig = false; splitCmp = false; _oldRescue = false
        applyLut(null)
        resetZoom()
        activePresetId = "original"
        set("deinterlace", "no")
        applyColor(true)
    }

    fun resetAll() {
        resetSessionColor()
    }

    fun applyFixedPreset(
        id: String = "",
        b: Float = 0f, c: Float = 0f, s: Float = 0f, g: Float = 0f, u: Float = 0f,
        tm: Float = 0f, ti: Float = 0f, vb: Float = 0f, sd: Float = 0f, hl: Float = 0f, bk: Float = 0f,
        sr: Int = 0, cs: Int = 0, an: Int = 0, dnL: Int = 0,
        hdrM: Int = 0, sc: Int = 0, hpOn: Boolean = false
    ) {
        br = b; co = c; sa = s; ga = g; hu = u
        tmp = tm; tnt = ti; vib = vb; shd = sd; hi = hl; blk = bk
        sh = sr; cas = cs; anm = an; dn = dnL
        hdr = hdrM; scl = sc; hp = hpOn
        ultra = false; cmpOrig = false; activePresetId = id
        applyColor(true); save()
    }

    fun loadCustomPresets(): List<CustomPreset> {
        val raw = prefs.getString("custom_presets", "[]") ?: "[]"
        val out = mutableListOf<CustomPreset>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(CustomPreset(o.getString("id"), o.getString("name"), o.getJSONObject("vals")))
            }
        } catch (_: Exception) {}
        return out
    }

    private fun saveCustomPresets(list: List<CustomPreset>) {
        val arr = JSONArray()
        list.forEach { p -> arr.put(JSONObject().put("id", p.id).put("name", p.name).put("vals", p.json)) }
        prefs.edit().putString("custom_presets", arr.toString()).apply()
    }

    fun addCustomPreset(): String {
        val cur = loadCustomPresets().toMutableList()
        val name = "Mi preset ${cur.size + 1}"
        val vals = JSONObject()
            .put("br", br.toDouble()).put("co", co.toDouble()).put("sa", sa.toDouble()).put("ga", ga.toDouble()).put("hu", hu.toDouble())
            .put("tmp", tmp.toDouble()).put("tnt", tnt.toDouble()).put("vib", vib.toDouble())
            .put("shd", shd.toDouble()).put("hi", hi.toDouble()).put("blk", blk.toDouble())
            .put("sh", sh).put("cas", cas).put("anm", anm).put("dn", dn)
            .put("hdr", hdr).put("scl", scl).put("hp", hp)
        cur.add(0, CustomPreset("p_${System.currentTimeMillis()}", name, vals))
        saveCustomPresets(cur)
        return name
    }

    fun applyCustomPreset(p: CustomPreset) {
        val o = p.json
        br = o.optDouble("br", 0.0).toFloat(); co = o.optDouble("co", 0.0).toFloat()
        sa = o.optDouble("sa", 0.0).toFloat(); ga = o.optDouble("ga", 0.0).toFloat(); hu = o.optDouble("hu", 0.0).toFloat()
        tmp = o.optDouble("tmp", 0.0).toFloat(); tnt = o.optDouble("tnt", 0.0).toFloat(); vib = o.optDouble("vib", 0.0).toFloat()
        shd = o.optDouble("shd", 0.0).toFloat(); hi = o.optDouble("hi", 0.0).toFloat(); blk = o.optDouble("blk", 0.0).toFloat()
        sh = o.optInt("sh", 0); cas = o.optInt("cas", 0); anm = o.optInt("anm", 0)
        dn = o.optInt("dn", 0)
        hdr = o.optInt("hdr", 0); scl = o.optInt("scl", 0)
        hp = o.optBoolean("hp", false)
        ultra = false; cmpOrig = false; activePresetId = p.id
        applyColor(true); save()
    }

    fun deleteCustomPreset(id: String) = saveCustomPresets(loadCustomPresets().filter { it.id != id })

    fun queryTitle(uri: Uri): String {
        var name = uri.lastPathSegment ?: "Video"; fileSize = -1L
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { name = c.getString(it) }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { fileSize = c.getLong(it) }
                }
            }
        } catch (_: Exception) {}
        return name.substringBeforeLast('.')
    }

    fun loadFd(uri: Uri, startSec: Double = 0.0, keepColor: Boolean = false): Boolean {
        if (!ready) return false
        return try {
            val fd = ctx.contentResolver.openFileDescriptor(uri, "r")?.detachFd() ?: return false
            if (!keepColor) resetSessionColor()
            val targetVo = when {
                directMode -> "mediacodec_embed"
                engineMode == 2 -> "gpu"
                else -> "gpu-next"
            }
            val targetApi = if (engineMode == 0) "vulkan" else "opengl"
            val targetCtx = if (engineMode == 0) "androidvk" else "android"
            if (!directMode) { set("gpu-context", targetCtx); set("gpu-api", targetApi) }
            set("vo", targetVo)
            set("hwdec", if (directMode) "mediacodec" else dec.mpv)
            pendingAudioUrl = null
            set("referrer", "")
            set("http-header-fields", "")
            set("vid", "auto")
            paramLoaded = false; shLoaded = false; lastShaderSrc = null
            cmd("loadfile", "fd://$fd"); set("pause", "no")
            if (startSec > 0.5) cmd("seek", String.format(Locale.US, "%.2f", startSec), "absolute")
            applyAsp()
            if (keepColor) applyColor(true)
            applySpeed(speeds[spIdx]); true
        } catch (_: Exception) { false }
    }

    fun loadUrl(
        url: String,
        startSec: Double = 0.0,
        audioUrl: String? = null,
        headers: Map<String, String> = emptyMap(),
        keepColor: Boolean = false
    ): Boolean {
        if (!ready || url.isBlank()) return false
        return try {
            if (!keepColor) resetSessionColor()
            val targetVo = when {
                directMode -> "mediacodec_embed"
                engineMode == 2 -> "gpu"
                else -> "gpu-next"
            }
            val targetApi = if (engineMode == 0) "vulkan" else "opengl"
            val targetCtx = if (engineMode == 0) "androidvk" else "android"
            if (!directMode) { set("gpu-context", targetCtx); set("gpu-api", targetApi) }
            set("vo", targetVo)
            set("hwdec", if (directMode) "mediacodec" else dec.mpv)
            paramLoaded = false; shLoaded = false; lastShaderSrc = null
            set("tls-verify", "no")
            set("ytdl", "no")
            set("network-timeout", "15")
            set("vid", "auto")

            var ua = UrlResolver.MOBILE_UA
            var ref = ""
            val extra = mutableListOf<String>()
            headers.forEach { (k, v) ->
                val kl = k.lowercase(Locale.US)
                val cleanV = v.replace("\r", "").replace("\n", "").trim()
                if (cleanV.isNotEmpty()) {
                    when (kl) {
                        "user-agent" -> ua = cleanV
                        "referer", "referrer" -> ref = cleanV
                        "host", "content-length", "accept-encoding" -> {}
                        else -> if (!cleanV.contains(",")) extra.add("$k: $cleanV")
                    }
                }
            }
            set("user-agent", ua)
            set("referrer", ref)
            set("http-header-fields", extra.joinToString(","))

            pendingAudioUrl = audioUrl?.takeIf { it.startsWith("http") }
            cmd("loadfile", url.trim()); set("pause", "no")
            if (startSec > 0.5) cmd("seek", String.format(Locale.US, "%.2f", startSec), "absolute")
            applyAsp()
            if (keepColor) applyColor(true)
            applySpeed(speeds[spIdx]); true
        } catch (_: Exception) { false }
    }

    fun attachPendingAudioIfNeeded() {
        val a = pendingAudioUrl ?: return
        pendingAudioUrl = null
        if (ready) {
            try { MPVLib.command(arrayOf("audio-add", a, "select")) } catch (_: Exception) {}
        }
    }

    fun readVideoTracks(): List<VideoTrack> {
        if (!ready) return emptyList()
        val count = try { MPVLib.getPropertyInt("track-list/count") ?: 0 } catch (_: Exception) { 0 }
        val out = mutableListOf<VideoTrack>()
        for (i in 0 until count) {
            val type = MPVLib.getPropertyString("track-list/$i/type") ?: continue
            if (type != "video") continue
            val id = MPVLib.getPropertyInt("track-list/$i/id")?.toString() ?: continue
            val h = MPVLib.getPropertyInt("track-list/$i/demux-h") ?: 0
            val fps = (MPVLib.getPropertyDouble("track-list/$i/demux-fps") ?: 0.0).toInt()
            val sel = MPVLib.getPropertyBoolean("track-list/$i/selected") ?: false
            val lbl = when {
                h > 0 && fps >= 50 -> "${h}p${fps}"
                h > 0 -> "${h}p"
                else -> "Pista $id"
            }
            out.add(VideoTrack(id, lbl, h, fps, sel))
        }
        return out.sortedByDescending { it.height }
    }

    fun selectVideoTrack(vid: String) {
        if (!ready) return
        set("vid", vid)
    }

    fun readHint(): VideoHint {
        if (!ready) return VideoHint("Video estándar", "Probá CAS 25% + escalado Mitchell.") {
            ultra = false; cas = 25; scl = 1; applyColor(true); save()
        }
        val codec = (MPVLib.getPropertyString("video-codec") ?: "").lowercase(Locale.US)
        val w = MPVLib.getPropertyInt("width") ?: 0
        val ht = MPVLib.getPropertyInt("height") ?: 0
        val minSide = if (w > 0 && ht > 0) minOf(w, ht) else 0
        val maxSide = maxOf(w, ht)
        val fps = MPVLib.getPropertyDouble("container-fps") ?: MPVLib.getPropertyDouble("estimated-vf-fps") ?: 0.0
        val brMbps = (MPVLib.getPropertyDouble("video-bitrate") ?: 0.0) / 1e6
        val pf = (MPVLib.getPropertyString("video-params/pixelformat") ?: "").lowercase(Locale.US)
        val pri = (MPVLib.getPropertyString("video-params/primaries") ?: "").lowercase(Locale.US)
        val bits = when { pf.contains("12") -> 12; pf.contains("10") || pf.contains("p010") -> 10; else -> 8 }
        val isOld = listOf("mpeg1", "mpeg2", "mpeg4", "h263", "msmpeg", "wmv", "divx", "xvid", "flv", "vp6", "theora", "rv")
            .any { codec.contains(it) } || (minSide in 1..480)
        return when {
            codec.contains("av1") || maxSide >= 3840 || (w * ht >= 2_200_000 && fps >= 55.0) ->
                VideoHint("Video exigente / AV1", "Usá Ultra Fluido o Bilineal para evitar tirones.") {
                    ultra = true; applyColor(true); save()
                }
            pri.contains("2020") || bits >= 10 ->
                VideoHint("Video HDR $bits-bit", "Probá Mapeo Cine + CAS 25%.") {
                    ultra = false; hdr = 3; cas = 25; applyColor(true); save()
                }
            isOld ->
                VideoHint("Video antiguo / baja res.", "Probá Denoise Suave + Nitidez 0.5.") {
                    ultra = false; dn = 1; sh = 5; applyColor(true); save()
                }
            brMbps > 0.0 && ((minSide >= 1000 && brMbps < 4.0) || (minSide >= 680 && brMbps < 2.0)) ->
                VideoHint("Video comprimido", "Probá CAS 35% + Dither.") {
                    ultra = false; cas = 35; hp = true; applyColor(true); save()
                }
            minSide >= 700 ->
                VideoHint("Video HD limpio", "Probá CAS 30% + escalado Mitchell.") {
                    ultra = false; cas = 30; scl = 1; applyColor(true); save()
                }
            else ->
                VideoHint("Video estándar", "Probá CAS 25% + Mitchell.") {
                    ultra = false; cas = 25; scl = 1; applyColor(true); save()
                }
        }
    }

    fun readMeta(): String {
        if (!ready) return "Sin datos de video"
        val p = mutableListOf<String>()
        MPVLib.getPropertyString("video-codec")?.substringBefore(' ')?.substringBefore('(')?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }?.let(p::add)
        val w = MPVLib.getPropertyInt("width") ?: 0; val ht = MPVLib.getPropertyInt("height") ?: 0
        if (w > 0 && ht > 0) p.add("${w}x${ht}")
        val fps = MPVLib.getPropertyDouble("container-fps") ?: MPVLib.getPropertyDouble("estimated-vf-fps") ?: 0.0
        if (fps > 0.0) p.add(String.format(Locale.US, "%.2f fps", fps))
        val brt = MPVLib.getPropertyDouble("video-bitrate") ?: 0.0
        if (brt > 0.0) p.add(if (brt >= 1e6) String.format(Locale.US, "%.1f Mbps", brt / 1e6) else String.format(Locale.US, "%.0f kbps", brt / 1e3))
        val ac = MPVLib.getPropertyString("audio-codec-name")?.lowercase(Locale.US); val ch = MPVLib.getPropertyInt("audio-params/channel-count") ?: 0
        if (!ac.isNullOrBlank()) p.add(if (ch > 0) "$ac ${ch}ch" else ac)
        val pf = MPVLib.getPropertyString("video-params/pixelformat")?.lowercase(Locale.US) ?: ""
        if (pf.isNotEmpty()) p.add(when { pf.contains("12") -> "12-bit"; pf.contains("10") || pf.contains("p010") -> "10-bit"; else -> "8-bit" })
        val sz = if (fileSize > 0) fileSize.toDouble() else MPVLib.getPropertyDouble("file-size") ?: 0.0
        if (sz > 0.0) { val mb = sz / (1024.0 * 1024.0); p.add(if (mb >= 1024.0) String.format(Locale.US, "%.2f GB", mb / 1024.0) else String.format(Locale.US, "%.1f MB", mb)) }
        MPVLib.getPropertyString("file-format")?.substringBefore(',')?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }?.let(p::add)
        return if (p.isNotEmpty()) p.joinToString(" · ") else "Sin datos de video"
    }
}
