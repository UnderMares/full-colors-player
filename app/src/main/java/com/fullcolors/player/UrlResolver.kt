package com.fullcolors.player

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern

class UrlResolver(private val ctx: Context) {

    data class QualityOption(
        val label: String,
        val height: Int,
        val fps: Int,
        val videoUrl: String,
        val audioUrl: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val formatId: String = "",
        val isAuto: Boolean = false
    )

    data class ResolvedMedia(
        val title: String,
        val sourceUrl: String,
        val tier: String,
        val options: List<QualityOption>,
        val defaultIndex: Int = 0,
        val durationSec: Double = 0.0
    )

    companion object {
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 10; moto g(7) power) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        private const val GOFILE_WT = "4fd6sg89d7s6"
        private val URL_PATTERN = Pattern.compile("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+", Pattern.CASE_INSENSITIVE)
        private val DIRECT_EXT = listOf(".mp4", ".mkv", ".webm", ".mov", ".avi", ".flv", ".ts", ".m4v", ".m3u8", ".mpd")
        private val YTDLP_HOSTS = listOf(
            "youtube.com", "youtu.be", "music.youtube.com",
            "instagram.com", "instagr.am",
            "twitter.com", "x.com", "fxtwitter.com", "vxtwitter.com", "fixupx.com", "t.co",
            "tiktok.com", "vm.tiktok.com", "vt.tiktok.com",
            "reddit.com", "v.redd.it", "redd.it",
            "vimeo.com", "dailymotion.com", "dai.ly",
            "twitch.tv", "clips.twitch.tv",
            "facebook.com", "fb.watch", "fb.gg",
            "threads.net", "streamable.com", "rumble.com", "odysee.com", "bitchute.com",
            "bilibili.com", "b23.tv", "pinterest.com", "pin.it",
            "vk.com", "ok.ru", "kick.com", "soundcloud.com", "mixcloud.com",
            "pornhub.com", "xvideos.com", "xnxx.com", "spankbang.com", "eporner.com",
            "mediafire.com", "pixeldrain.com"
        )
        private val AD_SKIP = listOf(
            "doubleclick", "googlesyndication", "google-analytics", "adservice",
            "popads", "exoclick", "juicyads", "trafficjunky", "propellerads",
            "googletagmanager", "facebook.net", "analytics", "fonts.googleapis",
            "favicon", "sprite", "poster", "preview_thumb", "thumb.", "thumbnails"
        )
        private val MEDIA_HINT_SKIP = listOf(
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg", ".ico",
            ".css", ".js", ".woff", ".woff2", ".ttf", ".json", ".vtt", ".srt"
        )

        fun extractFirstUrl(text: String?): String? {
            if (text.isNullOrBlank()) return null
            val m = URL_PATTERN.matcher(text)
            if (m.find()) {
                return m.group()?.trimEnd('.', ',', ')', ']', '"', '\'')
            }
            return null
        }

        fun looksDirect(url: String): Boolean {
            val low = url.lowercase(Locale.US)
            if (low.startsWith("rtsp://") || low.startsWith("rtmp://") || low.startsWith("rtmps://")) return true
            val path = low.substringBefore('?').substringBefore('#')
            return DIRECT_EXT.any { path.endsWith(it) }
        }

        fun hostOf(url: String): String = try {
            URL(url).host.lowercase(Locale.US).removePrefix("www.").removePrefix("m.")
        } catch (_: Exception) {
            ""
        }

        fun preferYtDlp(url: String): Boolean {
            val h = hostOf(url)
            if (h.isBlank()) return false
            return YTDLP_HOSTS.any { h == it || h.endsWith(".$it") }
        }
    }

    private val mainH = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    private val gen = AtomicInteger(0)
    private val ytReady = AtomicBoolean(false)
    private val ytLock = Any()

    @Volatile
    private var activeWebView: WebView? = null
    private var sniffTimeout: Runnable? = null

    fun cancel() {
        gen.incrementAndGet()
        mainH.post { destroyWebView() }
    }

    fun destroy() {
        cancel()
        try { exec.shutdownNow() } catch (_: Exception) {}
    }

    private fun destroyWebView() {
        sniffTimeout?.let { mainH.removeCallbacks(it) }
        sniffTimeout = null
        val wv = activeWebView
        activeWebView = null
        if (wv != null) {
            try {
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.clearHistory()
                wv.removeAllViews()
                wv.destroy()
            } catch (_: Exception) {}
        }
    }

    private fun ensureYtDlpInit(): Boolean {
        if (ytReady.get()) return true
        synchronized(ytLock) {
            if (ytReady.get()) return true
            return try {
                YoutubeDL.getInstance().init(ctx.applicationContext)
                ytReady.set(true)
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    fun ytDlpVersion(): String = try {
        if (!ytReady.get() && !ensureYtDlpInit()) "sin inicializar"
        else YoutubeDL.getInstance().versionName(ctx.applicationContext) ?: "integrado"
    } catch (_: Throwable) {
        "integrado"
    }

    fun updateYtDlp(onDone: (Boolean, String) -> Unit) {
        exec.execute {
            try {
                if (!ensureYtDlpInit()) {
                    mainH.post { onDone(false, "No se pudo iniciar yt-dlp") }
                    return@execute
                }
                val status = YoutubeDL.getInstance()
                    .updateYoutubeDL(ctx.applicationContext, YoutubeDL.UpdateChannel.STABLE)
                val ver = try { YoutubeDL.getInstance().versionName(ctx.applicationContext) ?: "" } catch (_: Throwable) { "" }
                val stName = status?.name ?: ""
                val msg = when (stName) {
                    "ALREADY_UP_TO_DATE" -> if (ver.isNotBlank()) "yt-dlp al día ($ver)" else "yt-dlp ya está al día"
                    "DONE" -> if (ver.isNotBlank()) "yt-dlp actualizado ($ver)" else "yt-dlp actualizado"
                    else -> if (ver.isNotBlank()) "yt-dlp listo ($ver)" else "yt-dlp actualizado"
                }
                mainH.post { onDone(true, msg) }
            } catch (t: Throwable) {
                val err = (t.message ?: "error de red").take(64)
                mainH.post { onDone(false, "Falló actualización: $err") }
            }
        }
    }

    fun resolve(
        rawUrl: String,
        onStatus: (String) -> Unit,
        onResult: (ResolvedMedia) -> Unit,
        onError: (String) -> Unit
    ) {
        val url = extractFirstUrl(rawUrl) ?: rawUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://") &&
            !url.startsWith("rtsp://") && !url.startsWith("rtmp://") && !url.startsWith("rtmps://")
        ) {
            onError("URL inválida (usá http/https)")
            return
        }

        cancel()
        val myGen = gen.get()

        fun alive() = gen.get() == myGen
        fun emitStatus(s: String) { if (alive()) mainH.post { if (alive()) onStatus(s) } }
        fun emitOk(m: ResolvedMedia) { if (alive()) mainH.post { if (alive()) onResult(m) } }
        fun emitErr(e: String) { if (alive()) mainH.post { if (alive()) onError(e) } }

        // Tier 1: Direct video or HLS/DASH stream
        if (looksDirect(url)) {
            val cleanTitle = url.substringAfterLast('/').substringBefore('?').substringBefore('#')
                .ifBlank { hostOf(url).ifBlank { "Streaming" } }
            emitOk(
                ResolvedMedia(
                    title = cleanTitle,
                    sourceUrl = url,
                    tier = "Directo",
                    options = listOf(
                        QualityOption(
                            label = "Auto",
                            height = 0,
                            fps = 0,
                            videoUrl = url,
                            headers = mapOf("User-Agent" to MOBILE_UA),
                            isAuto = true
                        )
                    ),
                    defaultIndex = 0
                )
            )
            return
        }

        exec.execute {
            val host = hostOf(url)

            // Tier 2A: Pixeldrain direct API (/u/<id>, /d/<id>, /l/<listId>)
            if (host.contains("pixeldrain.")) {
                emitStatus("Resolviendo Pixeldrain...")
                resolvePixeldrain(url)?.let { emitOk(it); return@execute }
            }

            // Tier 2B: Gofile API
            if (host.contains("gofile.")) {
                emitStatus("Resolviendo Gofile...")
                resolveGofile(url)?.let { emitOk(it); return@execute }
            }

            // Tier 3 (priority for known social/video platforms): yt-dlp
            if (preferYtDlp(url)) {
                emitStatus("Extrayendo con yt-dlp...")
                val yd = resolveWithYtDlp(url, ::alive)
                if (!alive()) return@execute
                if (yd != null) { emitOk(yd); return@execute }
            }

            // Tier 2C: Hidden WebView network sniffer (Bunkr, Filester, generic HTML5 sites)
            emitStatus("Buscando video en la página...")
            mainH.post {
                if (!alive()) return@post
                sniffWithWebView(
                    pageUrl = url,
                    isAlive = ::alive,
                    onFound = { media -> emitOk(media) },
                    onMiss = {
                        if (!alive()) return@sniffWithWebView
                        // Fallback to yt-dlp for unknown sites if we didn't try it yet
                        if (!preferYtDlp(url)) {
                            exec.execute {
                                if (!alive()) return@execute
                                emitStatus("Probando con yt-dlp...")
                                val ydFallback = resolveWithYtDlp(url, ::alive)
                                if (!alive()) return@execute
                                if (ydFallback != null) emitOk(ydFallback)
                                else emitErr("No se encontró un video reproducible en ese enlace")
                            }
                        } else {
                            emitErr("No se pudo extraer video (probá Actualizar yt-dlp en Otros 2)")
                        }
                    }
                )
            }
        }
    }

    private fun httpGetText(urlStr: String, headers: Map<String, String> = emptyMap()): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", MOBILE_UA)
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
            else null
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun httpPostJson(urlStr: String, body: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("User-Agent", MOBILE_UA)
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
            else null
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun resolvePixeldrain(url: String): ResolvedMedia? {
        val mFile = Pattern.compile("pixeldrain\\.[^/]+/(?:u|d|api/file)/([A-Za-z0-9_-]+)").matcher(url)
        if (mFile.find()) {
            val id = mFile.group(1) ?: return null
            val direct = "https://pixeldrain.com/api/file/$id"
            val hdr = mapOf("User-Agent" to MOBILE_UA, "Referer" to "https://pixeldrain.com/")
            var title = "Pixeldrain $id"
            httpGetText("https://pixeldrain.com/api/file/$id/info", hdr)?.let { raw ->
                try {
                    val obj = JSONObject(raw)
                    title = obj.optString("name").ifBlank { title }
                } catch (_: Exception) {}
            }
            return ResolvedMedia(
                title = title,
                sourceUrl = url,
                tier = "Pixeldrain",
                options = listOf(QualityOption("Auto", 0, 0, direct, null, hdr, "pd_$id", isAuto = true))
            )
        }
        val mList = Pattern.compile("pixeldrain\\.[^/]+/l/([A-Za-z0-9_-]+)").matcher(url)
        if (mList.find()) {
            val lid = mList.group(1) ?: return null
            val hdr = mapOf("User-Agent" to MOBILE_UA, "Referer" to "https://pixeldrain.com/")
            val raw = httpGetText("https://pixeldrain.com/api/list/$lid", hdr) ?: return null
            try {
                val obj = JSONObject(raw)
                val files = obj.optJSONArray("files") ?: return null
                for (i in 0 until files.length()) {
                    val f = files.optJSONObject(i) ?: continue
                    val mime = f.optString("mime_type").lowercase(Locale.US)
                    val name = f.optString("name").lowercase(Locale.US)
                    val fid = f.optString("id")
                    if (fid.isNotBlank() && (mime.startsWith("video/") || DIRECT_EXT.any { name.endsWith(it) })) {
                        val direct = "https://pixeldrain.com/api/file/$fid"
                        return ResolvedMedia(
                            title = f.optString("name").ifBlank { "Pixeldrain $fid" },
                            sourceUrl = url,
                            tier = "Pixeldrain",
                            options = listOf(QualityOption("Auto", 0, 0, direct, null, hdr, "pd_$fid", isAuto = true))
                        )
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun resolveGofile(url: String): ResolvedMedia? {
        val m = Pattern.compile("gofile\\.io/d/([A-Za-z0-9_-]+)").matcher(url)
        if (!m.find()) return null
        val contentId = m.group(1) ?: return null
        val acctRaw = httpPostJson("https://api.gofile.io/accounts", "{}") ?: return null
        val token = try {
            val o = JSONObject(acctRaw)
            if (o.optString("status") != "ok") return null
            o.optJSONObject("data")?.optString("token").orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (token.isBlank()) return null

        val apiHeaders = mapOf(
            "Authorization" to "Bearer $token",
            "X-Website-Token" to GOFILE_WT,
            "Origin" to "https://gofile.io",
            "Referer" to "https://gofile.io/"
        )
        val contentRaw = httpGetText("https://api.gofile.io/contents/$contentId?wt=$GOFILE_WT", apiHeaders) ?: return null
        return try {
            val o = JSONObject(contentRaw)
            if (o.optString("status") != "ok") return null
            val children = o.optJSONObject("data")?.optJSONObject("children") ?: return null
            val keys = children.keys()
            val mediaHeaders = mapOf(
                "User-Agent" to MOBILE_UA,
                "Referer" to "https://gofile.io/",
                "Cookie" to "accountToken=$token"
            )
            while (keys.hasNext()) {
                val k = keys.next()
                val item = children.optJSONObject(k) ?: continue
                val type = item.optString("type").lowercase(Locale.US)
                val mime = item.optString("mimetype").lowercase(Locale.US)
                val name = item.optString("name")
                val link = item.optString("link")
                val isVid = type == "file" && (mime.startsWith("video/") || DIRECT_EXT.any { name.lowercase(Locale.US).endsWith(it) })
                if (isVid && link.startsWith("http")) {
                    return ResolvedMedia(
                        title = name.ifBlank { "Gofile $contentId" },
                        sourceUrl = url,
                        tier = "Gofile",
                        options = listOf(QualityOption("Auto", 0, 0, link, null, mediaHeaders, "gf_$k", isAuto = true))
                    )
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveWithYtDlp(url: String, isAlive: () -> Boolean): ResolvedMedia? {
        if (!ensureYtDlpInit() || !isAlive()) return null
        return try {
            val req = YoutubeDLRequest(url)
            req.addOption("--no-playlist")
            req.addOption("--dump-single-json")
            req.addOption("--no-warnings")
            req.addOption("--no-check-certificates")
            req.addOption("--socket-timeout", "15")
            req.addOption("--user-agent", MOBILE_UA)
            val resp = YoutubeDL.getInstance().execute(req)
            if (!isAlive()) return null
            val out = resp.out
            val start = out.indexOf('{')
            val end = out.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            var root = JSONObject(out.substring(start, end + 1))

            // If playlist/carousel wrapper, pick first valid entry
            val entries = root.optJSONArray("entries")
            if (entries != null && entries.length() > 0) {
                for (i in 0 until entries.length()) {
                    val e = entries.optJSONObject(i)
                    if (e != null && (e.has("formats") || e.has("url"))) {
                        root = e
                        break
                    }
                }
            }

            val title = root.optString("title").ifBlank { hostOf(url).ifBlank { "Video web" } }
            val duration = root.optDouble("duration", 0.0).let { if (it.isNaN()) 0.0 else it }
            val baseHeaders = parseHeaders(root.optJSONObject("http_headers"))
            val formats = root.optJSONArray("formats") ?: JSONArray()

            // Best audio-only stream (prefer mp4a/m4a for Moto G7 Power compat)
            var bestAudioUrl: String? = null
            var bestAudioScore = -1
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val fUrl = f.optString("url")
                if (!fUrl.startsWith("http")) continue
                val vcodec = f.optString("vcodec", "none").lowercase(Locale.US)
                val acodec = f.optString("acodec", "none").lowercase(Locale.US)
                val ext = f.optString("ext").lowercase(Locale.US)
                if (vcodec != "none" || acodec == "none") continue
                val abr = f.optDouble("abr", f.optDouble("tbr", 0.0)).toInt()
                val score = abr + (if (acodec.contains("mp4a") || acodec.contains("aac") || ext == "m4a") 200 else 0) +
                    (if (ext == "webm" || acodec.contains("opus")) 80 else 0)
                if (score > bestAudioScore) {
                    bestAudioScore = score
                    bestAudioUrl = fUrl
                }
            }

            // Pick best candidate format per vertical height
            data class Cand(val opt: QualityOption, val score: Int, val isMuxed: Boolean)
            val byHeight = LinkedHashMap<Int, Cand>()

            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val fUrl = f.optString("url")
                if (!fUrl.startsWith("http")) continue
                val ext = f.optString("ext").lowercase(Locale.US)
                if (ext == "mhtml" || ext == "jpg" || ext == "png" || ext == "webp") continue
                val vcodec = f.optString("vcodec", "").lowercase(Locale.US)
                val acodec = f.optString("acodec", "none").lowercase(Locale.US)
                if (vcodec == "none") continue
                val proto = f.optString("protocol").lowercase(Locale.US)
                if (proto.contains("mhtml") || fUrl.contains("storyboard")) continue

                val h = f.optInt("height", 0)
                val fps = f.optDouble("fps", 0.0).toInt()
                val tbr = f.optDouble("tbr", 0.0).toInt()
                val isMuxed = acodec != "none" && acodec.isNotBlank()
                val isHls = proto.contains("m3u8") || fUrl.substringBefore('?').endsWith(".m3u8")
                val needAudio = !isMuxed && !isHls && bestAudioUrl != null
                val mergedHeaders = LinkedHashMap<String, String>(baseHeaders)
                mergedHeaders.putAll(parseHeaders(f.optJSONObject("http_headers")))
                if (!mergedHeaders.containsKey("User-Agent")) mergedHeaders["User-Agent"] = MOBILE_UA

                // Score favors HW-decodable codecs on Snapdragon 632 (H.264 / VP9 / HEVC) over AV1
                var score = 0
                if (vcodec.contains("avc") || vcodec.contains("h264")) score += 320
                else if (vcodec.contains("vp9") || vcodec.contains("vp09")) score += 200
                else if (vcodec.contains("hev") || vcodec.contains("hvc") || vcodec.contains("h265")) score += 160
                else if (vcodec.contains("av01") || vcodec.contains("av1")) score -= 180
                if (isMuxed) score += 120
                if (ext == "mp4") score += 60
                if (isHls) score += 40
                score += fps.coerceIn(0, 60)
                score += (tbr / 100).coerceIn(0, 80)

                val label = when {
                    h > 0 && fps >= 50 -> "${h}p${fps}"
                    h > 0 -> "${h}p"
                    else -> f.optString("format_note").ifBlank { "Auto" }
                }

                val opt = QualityOption(
                    label = label,
                    height = h,
                    fps = fps,
                    videoUrl = fUrl,
                    audioUrl = if (needAudio) bestAudioUrl else null,
                    headers = mergedHeaders,
                    formatId = f.optString("format_id")
                )

                val prev = byHeight[h]
                if (prev == null || score > prev.score) {
                    byHeight[h] = Cand(opt, score, isMuxed)
                }
            }

            val options = mutableListOf<QualityOption>()
            val sortedHeights = byHeight.values.map { it.opt }.sortedByDescending { it.height }

            if (sortedHeights.isNotEmpty()) {
                // Default "Auto" prefers 720p (smooth on Moto G7 Power), else highest <= 1080p, else first
                val autoPick = sortedHeights.firstOrNull { it.height in 600..740 }
                    ?: sortedHeights.firstOrNull { it.height in 480..1080 }
                    ?: sortedHeights.first()
                options.add(
                    autoPick.copy(
                        label = "Auto (${autoPick.label})",
                        isAuto = true
                    )
                )
                options.addAll(sortedHeights)
            } else {
                val direct = root.optString("url")
                if (direct.startsWith("http")) {
                    val hdr = LinkedHashMap<String, String>(baseHeaders)
                    if (!hdr.containsKey("User-Agent")) hdr["User-Agent"] = MOBILE_UA
                    options.add(QualityOption("Auto", 0, 0, direct, null, hdr, "direct", isAuto = true))
                }
            }

            if (options.isEmpty()) return null
            ResolvedMedia(
                title = title,
                sourceUrl = url,
                tier = "yt-dlp",
                options = options,
                defaultIndex = 0,
                durationSec = duration
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseHeaders(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k)
            if (k.isNotBlank() && v.isNotBlank()) out[k] = v
        }
        return out
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun sniffWithWebView(
        pageUrl: String,
        isAlive: () -> Boolean,
        onFound: (ResolvedMedia) -> Unit,
        onMiss: () -> Unit
    ) {
        destroyWebView()
        val done = AtomicBoolean(false)

        fun finishFound(mediaUrl: String, reqHeaders: Map<String, String>, pageTitle: String) {
            if (!done.compareAndSet(false, true)) return
            mainH.post {
                val cookies = try { CookieManager.getInstance().getCookie(mediaUrl) ?: CookieManager.getInstance().getCookie(pageUrl) } catch (_: Exception) { null }
                val hdr = LinkedHashMap<String, String>()
                hdr["User-Agent"] = reqHeaders["User-Agent"] ?: reqHeaders["user-agent"] ?: MOBILE_UA
                val ref = reqHeaders["Referer"] ?: reqHeaders["referer"] ?: pageUrl
                if (ref.isNotBlank()) hdr["Referer"] = ref
                if (!cookies.isNullOrBlank()) hdr["Cookie"] = cookies
                destroyWebView()
                if (!isAlive()) return@post
                val cleanTitle = pageTitle.ifBlank {
                    mediaUrl.substringAfterLast('/').substringBefore('?').ifBlank { hostOf(pageUrl).ifBlank { "Video web" } }
                }
                onFound(
                    ResolvedMedia(
                        title = cleanTitle,
                        sourceUrl = pageUrl,
                        tier = "WebView",
                        options = listOf(QualityOption("Auto", 0, 0, mediaUrl, null, hdr, "wv", isAuto = true))
                    )
                )
            }
        }

        fun finishMiss() {
            if (!done.compareAndSet(false, true)) return
            mainH.post {
                destroyWebView()
                if (isAlive()) onMiss()
            }
        }

        try {
            val wv = WebView(ctx)
            activeWebView = wv
            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                loadsImagesAutomatically = false
                blockNetworkImage = true
                mediaPlaybackRequiresUserGesture = false
                userAgentString = MOBILE_UA
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
            try {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
            } catch (_: Exception) {}

            var capturedTitle = ""
            wv.webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank() && !title.startsWith("http")) capturedTitle = title.trim()
                }
            }

            wv.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    if (done.get() || !isAlive()) return null
                    val reqUrl = request?.url?.toString() ?: return null
                    val low = reqUrl.lowercase(Locale.US)
                    if (AD_SKIP.any { low.contains(it) }) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    val path = low.substringBefore('?').substringBefore('#')
                    if (MEDIA_HINT_SKIP.any { path.endsWith(it) }) return null

                    val isVideoStream =
                        path.endsWith(".m3u8") || path.endsWith(".mpd") ||
                        path.endsWith(".mp4") || path.endsWith(".mkv") ||
                        path.endsWith(".webm") || path.endsWith(".mov") ||
                        low.contains("mime=video") || low.contains(".m3u8?") || low.contains(".mp4?")
                    if (isVideoStream && !low.contains("blank.mp4") && !low.contains("1x1")) {
                        val hdrs = try { request.requestHeaders ?: emptyMap() } catch (_: Exception) { emptyMap() }
                        finishFound(reqUrl, hdrs, capturedTitle)
                    }
                    return null
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (done.get() || !isAlive()) return
                    // Probe DOM video/source elements and gently trigger lazy players
                    val js = """
                        (function() {
                            try {
                                var v = document.querySelector('video');
                                if (v) {
                                    var src = v.currentSrc || v.src || '';
                                    if (!src) {
                                        var s = v.querySelector('source');
                                        if (s && s.src) src = s.src;
                                    }
                                    if (src && src.indexOf('http') === 0) {
                                        fetch(src, { method: 'HEAD' }).catch(function(){});
                                    }
                                    try { v.muted = true; v.play(); } catch(e){}
                                }
                                var btns = document.querySelectorAll('button, .play, .plyr__control--overlaid, [aria-label*="play" i]');
                                for (var i = 0; i < Math.min(btns.length, 4); i++) {
                                    try { btns[i].click(); } catch(e){}
                                }
                            } catch(e){}
                        })();
                    """.trimIndent()
                    try { view?.evaluateJavascript(js, null) } catch (_: Exception) {}
                }
            }

            sniffTimeout = Runnable { finishMiss() }
            mainH.postDelayed(sniffTimeout!!, 16000L)
            wv.loadUrl(pageUrl)
        } catch (_: Throwable) {
            finishMiss()
        }
    }
}
