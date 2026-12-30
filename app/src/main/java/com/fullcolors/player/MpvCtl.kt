package com.fullcolors.player

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import dev.jdtech.mpv.MPVLib
import java.util.Locale

class MpvCtl(private val ctx: Context, private val prefs: SharedPreferences) {
    enum class Aspect(val label: String, val ka: String, val ar: String, val ps: String) {
        ORIGINAL("Original", "yes", "-1", "0.0"), R16_9("16:9", "yes", "16:9", "0.0"),
        R4_3("4:3", "yes", "4:3", "0.0"), STRETCH("Expandir", "no", "-1", "0.0"), FILL("Rellenar", "yes", "-1", "1.0")
    }
    enum class Dec(val label: String, val mpv: String) { HW_P("HW+", "mediacodec-copy"), HW("HW", "mediacodec"), SW("SW", "no") }

    var ready = false
    var skip = if (prefs.getInt("skip", 5) == 10) 10 else 5
    var showRem = prefs.getBoolean("rem", false)
    var dec = Dec.entries.firstOrNull { it.mpv == prefs.getString("hwdec", Dec.HW_P.mpv) } ?: Dec.HW_P
    var asp = Aspect.ORIGINAL
    val speeds = doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)
    var spIdx = 2
    var cmpOrig = false
    var br = prefs.getInt("br", 0); var co = prefs.getInt("co", 0); var sa = prefs.getInt("sa", 0)
    var ga = prefs.getInt("ga", 0); var hu = prefs.getInt("hu", 0); var sh = prefs.getInt("sh", 0)
    var db = prefs.getBoolean("db", false)
    var fileSize = -1L

    fun save() = prefs.edit().putInt("skip", skip).putBoolean("rem", showRem).putString("hwdec", dec.mpv)
        .putInt("br", br).putInt("co", co).putInt("sa", sa).putInt("ga", ga).putInt("hu", hu).putInt("sh", sh).putBoolean("db", db).apply()

    fun init(obs: MPVLib.EventObserver) {
        try {
            MPVLib.create(ctx.applicationContext)
            mapOf("config" to "no", "vo" to "gpu", "gpu-context" to "android", "ao" to "audiotrack,opensles",
                "hwdec" to dec.mpv, "hwdec-codecs" to "all", "keep-open" to "yes", "sub-auto" to "fuzzy")
                .forEach { MPVLib.setOptionString(it.key, it.value) }
            MPVLib.init(); MPVLib.addObserver(obs)
            MPVLib.observeProperty("time-pos", 5); MPVLib.observeProperty("duration", 5); MPVLib.observeProperty("pause", 3)
            ready = true; applyColor(); applyAsp()
        } catch (_: Exception) { ready = false }
    }

    fun destroy(obs: MPVLib.EventObserver) {
        if (!ready) return
        try { MPVLib.removeObserver(obs); MPVLib.detachSurface(); MPVLib.destroy() } catch (_: Exception) {}
        ready = false
    }

    fun set(k: String, v: String) { if (ready) try { MPVLib.setPropertyString(k, v) } catch (_: Exception) {} }
    fun cmd(vararg a: String) { if (ready) try { MPVLib.command(arrayOf(*a)) } catch (_: Exception) {} }

    fun applyAsp() { set("keepaspect", asp.ka); set("video-aspect-override", asp.ar); set("panscan", asp.ps) }
    fun applyColor() {
        if (cmpOrig) {
            listOf("brightness", "contrast", "saturation", "gamma", "hue", "sharpen").forEach { set(it, "0") }
            set("deband", "no")
        } else {
            set("brightness", "$br"); set("contrast", "$co"); set("saturation", "$sa")
            set("gamma", "$ga"); set("hue", "$hu"); set("sharpen", String.format(Locale.US, "%.1f", sh / 10.0))
            set("deband", if (db) "yes" else "no")
        }
    }

    fun setPreset(b: Int, c: Int, s: Int, g: Int, u: Int, n: Int, d: Boolean) {
        br = b; co = c; sa = s; ga = g; hu = u; sh = n; db = d; cmpOrig = false; applyColor(); save()
    }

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
            cmd("loadfile", "fd://$fd"); set("pause", "no"); set("hwdec", dec.mpv); applyAsp(); applyColor()
            set("speed", String.format(Locale.US, "%.2f", speeds[spIdx])); true
        } catch (_: Exception) { false }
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
