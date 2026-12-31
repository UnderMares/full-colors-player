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
    enum class Aspect(val label: String, val ka: String, val ar: String, val ps: String) {
        ORIGINAL("Original", "yes", "-1", "0.0"), R16_9("16:9", "yes", "16:9", "0.0"),
        R4_3("4:3", "yes", "4:3", "0.0"), STRETCH("Expandir", "no", "-1", "0.0"), FILL("Rellenar", "yes", "-1", "1.0")
    }
    enum class Dec(val label: String, val mpv: String) { HW("HW", "mediacodec"), HW_P("HW+", "mediacodec-copy"), SW("SW", "no") }

    data class CustomPreset(val id: String, val name: String, val json: JSONObject)
    data class VideoHint(val label: String, val tip: String, val apply: () -> Unit)

    private val shHandler = Handler(Looper.getMainLooper())
    private var shFlip = false
    private var shLoaded = false
    private var lastShaderSrc: String? = null
    private var lastDb = -1
    private var lastHdr = -1
    private var lastScl = -1
    private var lastHp: Boolean? = null
    private val shRun = Runnable { pushShaderNow() }

    var ready = false
    var skip = if (prefs.getInt("skip", 5) == 10) 10 else 5
    var showRem = prefs.getBoolean("rem", false)
    var dec = Dec.entries.firstOrNull { it.mpv == prefs.getString("hwdec_v2", Dec.HW.mpv) } ?: Dec.HW
    var asp = Aspect.ORIGINAL
    val speeds = doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)
    var spIdx = 2
    var cmpOrig = false

    // Básico (0.1 precision, unclamped true extremes via MpvShaders)
    var br = prefs.getFloat("br_f", 0f); var co = prefs.getFloat("co_f", 0f); var sa = prefs.getFloat("sa_f", 0f)
    var ga = prefs.getFloat("ga_f", 0f); var hu = prefs.getFloat("hu_f", 0f)

    // Más (+ icon)
    var tmp = prefs.getFloat("tmp_f", 0f); var tnt = prefs.getFloat("tnt_f", 0f); var vib = prefs.getFloat("vib_f", 0f)
    var shd = prefs.getFloat("shd_f", 0f); var hi = prefs.getFloat("hi_f", 0f); var blk = prefs.getFloat("blk_f", 0f)

    // Mejora y pruebas
    var sh = prefs.getInt("sh", 0)
    var cas = prefs.getInt("cas", 0)
    var anm = prefs.getInt("anm", 0)
    var dbLvl = prefs.getInt("dbLvl", 0)
    var dn = prefs.getInt("dn", 0)
    var hdr = prefs.getInt("hdr", 0)
    var scl = prefs.getInt("scl", 0)
    var hp = prefs.getBoolean("hp", false)
    var ultra = prefs.getBoolean("ultra", false)

    var fileSize = -1L

    fun save() = prefs.edit()
        .putInt("skip", skip).putBoolean("rem", showRem).putString("hwdec_v2", dec.mpv)
        .putFloat("br_f", br).putFloat("co_f", co).putFloat("sa_f", sa).putFloat("ga_f", ga).putFloat("hu_f", hu)
        .putFloat("tmp_f", tmp).putFloat("tnt_f", tnt).putFloat("vib_f", vib).putFloat("shd_f", shd).putFloat("hi_f", hi).putFloat("blk_f", blk)
        .putInt("sh", sh).putInt("cas", cas).putInt("anm", anm).putInt("dbLvl", dbLvl).putInt("dn", dn)
        .putInt("hdr", hdr).putInt("scl", scl).putBoolean("hp", hp).putBoolean("ultra", ultra)
        .apply()

    fun init(obs: MPVLib.EventObserver) {
        try {
            MPVLib.create(ctx.applicationContext)
            mapOf(
                "config" to "no", "profile" to "fast",
                "vo" to "gpu", "gpu-context" to "android", "gpu-api" to "opengl", "opengl-es" to "yes",
                "ao" to "audiotrack,opensles", "hwdec" to dec.mpv,
                "hwdec-codecs" to "h264,hevc,vp9,vp8,mpeg4,mpeg2video,h263",
                "scale" to "bilinear", "cscale" to "bilinear", "dscale" to "bilinear",
                "correct-downscaling" to "no", "linear-downscaling" to "no", "sigmoid-upscaling" to "no",
                "dither-depth" to "no", "deband" to "no",
                "video-sync" to "audio", "framedrop" to "vo",
                "vd-lavc-fast" to "yes", "vd-lavc-threads" to "4",
                "demuxer-max-bytes" to "16MiB", "demuxer-max-back-bytes" to "8MiB",
                "keep-open" to "yes", "sub-auto" to "fuzzy"
            ).forEach { MPVLib.setOptionString(it.key, it.value) }
            MPVLib.init(); MPVLib.addObserver(obs)
            MPVLib.observeProperty("time-pos", 5); MPVLib.observeProperty("duration", 5); MPVLib.observeProperty("pause", 3)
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

    fun applyAsp() { set("keepaspect", asp.ka); set("video-aspect-override", asp.ar); set("panscan", asp.ps) }

    fun applyColor(immediate: Boolean = false) {
        applyEngine()
        applyColorOnly(immediate)
    }

    fun applyColorOnly(immediate: Boolean = false) {
        if (cmpOrig || ultra) {
            setNum("brightness", 0f); setNum("contrast", 0f); setNum("saturation", 0f)
            setNum("gamma", 0f); setNum("hue", 0f)
            shHandler.removeCallbacks(shRun)
            clearShader()
            return
        }
        // Instant zero-lag native GPU uniforms for base range (no shader recompile, zero flash)
        setNum("brightness", br.coerceIn(-100f, 100f))
        setNum("contrast", co.coerceIn(-100f, 100f))
        setNum("saturation", sa.coerceIn(-100f, 100f))
        setNum("gamma", ga.coerceIn(-100f, 100f))
        setNum("hue", (hu * (100f / 180f)).coerceIn(-100f, 100f))

        shHandler.removeCallbacks(shRun)
        if (immediate) pushShaderNow() else shHandler.postDelayed(shRun, 95L)
    }

    fun flushShader() {
        shHandler.removeCallbacks(shRun)
        pushShaderNow()
    }

    fun applyEngine() {
        val effSh = if (cmpOrig || ultra) 0 else sh
        set("sharpen", if (effSh == 0) "0" else String.format(Locale.US, "%.1f", effSh / 10.0))

        val effDb = if (cmpOrig || ultra) 0 else dbLvl
        if (effDb != lastDb) {
            lastDb = effDb
            when (effDb) {
                1 -> { set("deband", "yes"); set("deband-iterations", "1"); set("deband-threshold", "35"); set("deband-range", "12"); set("deband-grain", "8") }
                2 -> { set("deband", "yes"); set("deband-iterations", "2"); set("deband-threshold", "48"); set("deband-range", "16"); set("deband-grain", "18") }
                3 -> { set("deband", "yes"); set("deband-iterations", "4"); set("deband-threshold", "64"); set("deband-range", "20"); set("deband-grain", "32") }
                else -> set("deband", "no")
            }
        }

        val effHdr = if (cmpOrig || ultra) 0 else hdr
        if (effHdr != lastHdr) {
            lastHdr = effHdr
            when (effHdr) {
                1 -> { set("tone-mapping", "clip"); set("hdr-compute-peak", "no") }
                2 -> { set("tone-mapping", "hable"); set("hdr-compute-peak", "yes"); set("target-peak", "320") }
                3 -> { set("tone-mapping", "bt.2390"); set("hdr-compute-peak", "yes"); set("target-peak", "203") }
                else -> { set("tone-mapping", "auto"); set("hdr-compute-peak", "auto") }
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

    }

    private fun clearShader() {
        if (shLoaded || lastShaderSrc != null) {
            set("glsl-shaders", "")
            shLoaded = false
            lastShaderSrc = null
        }
    }

    private fun pushShaderNow() {
        if (!ready || cmpOrig || ultra) { clearShader(); return }
        val extraCo = (co - 100f).coerceAtLeast(0f)
        val extraSa = (sa - 100f).coerceAtLeast(0f)
        val src = MpvShaders.build(extraCo, extraSa, tmp, tnt, vib, shd, hi, blk, cas, anm, dn)
        if (src == null) { clearShader(); return }
        if (src == lastShaderSrc && shLoaded) return
        try {
            shFlip = !shFlip
            val f = File(ctx.cacheDir, if (shFlip) "fc_out_a.glsl" else "fc_out_b.glsl")
            f.writeText(src)
            set("glsl-shaders", f.absolutePath)
            shLoaded = true
            lastShaderSrc = src
        } catch (_: Exception) {}
    }

    fun resetAll() {
        br = 0f; co = 0f; sa = 0f; ga = 0f; hu = 0f
        tmp = 0f; tnt = 0f; vib = 0f; shd = 0f; hi = 0f; blk = 0f
        sh = 0; cas = 0; anm = 0; dbLvl = 0; dn = 0
        hdr = 0; scl = 0; hp = false; ultra = false; cmpOrig = false
        applyColor(true); save()
    }

    fun applyFixedPreset(
        b: Float = 0f, c: Float = 0f, s: Float = 0f, g: Float = 0f, u: Float = 0f,
        tm: Float = 0f, ti: Float = 0f, vb: Float = 0f, sd: Float = 0f, hl: Float = 0f, bk: Float = 0f,
        sr: Int = 0, cs: Int = 0, an: Int = 0, db: Int = 0, dnL: Int = 0,
        hdrM: Int = 0, sc: Int = 0, hpOn: Boolean = false
    ) {
        br = b; co = c; sa = s; ga = g; hu = u
        tmp = tm; tnt = ti; vib = vb; shd = sd; hi = hl; blk = bk
        sh = sr; cas = cs; anm = an; dbLvl = db; dn = dnL
        hdr = hdrM; scl = sc; hp = hpOn
        ultra = false; cmpOrig = false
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
            .put("sh", sh).put("cas", cas).put("anm", anm).put("dbLvl", dbLvl).put("dn", dn)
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
        dbLvl = o.optInt("dbLvl", 0); dn = o.optInt("dn", 0)
        hdr = o.optInt("hdr", 0); scl = o.optInt("scl", 0)
        hp = o.optBoolean("hp", false)
        ultra = false; cmpOrig = false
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

    fun loadFd(uri: Uri): Boolean {
        if (!ready) return false
        return try {
            val fd = ctx.contentResolver.openFileDescriptor(uri, "r")?.detachFd() ?: return false
            cmd("loadfile", "fd://$fd"); set("pause", "no"); set("hwdec", dec.mpv); applyAsp(); applyColor(true)
            set("speed", String.format(Locale.US, "%.2f", speeds[spIdx])); true
        } catch (_: Exception) { false }
    }

    fun readHint(): VideoHint {
        if (!ready) return VideoHint("Video estándar", "Probá Deband Suave + CAS 25%.") {
            ultra = false; dbLvl = 1; cas = 25; applyColor(true); save()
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
                VideoHint("Video HDR $bits-bit", "Probá Mapeo Cine + Deband Suave.") {
                    ultra = false; hdr = 3; dbLvl = 1; applyColor(true); save()
                }
            isOld ->
                VideoHint("Video antiguo / baja res.", "Probá Denoise Suave + Deband Suave + Nitidez 0.5.") {
                    ultra = false; dn = 1; dbLvl = 1; sh = 5; applyColor(true); save()
                }
            brMbps > 0.0 && ((minSide >= 1000 && brMbps < 4.0) || (minSide >= 680 && brMbps < 2.0)) ->
                VideoHint("Video comprimido", "Probá Deband Suave + CAS 35%.") {
                    ultra = false; dbLvl = 1; cas = 35; applyColor(true); save()
                }
            minSide >= 700 ->
                VideoHint("Video HD limpio", "Probá CAS 30% + escalado Mitchell.") {
                    ultra = false; cas = 30; scl = 1; applyColor(true); save()
                }
            else ->
                VideoHint("Video estándar", "Probá Deband Suave + CAS 25%.") {
                    ultra = false; dbLvl = 1; cas = 25; applyColor(true); save()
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
