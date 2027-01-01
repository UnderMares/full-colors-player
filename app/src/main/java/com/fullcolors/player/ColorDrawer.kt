package com.fullcolors.player

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

class ColorDrawer(
    private val act: Context,
    private val mpv: MpvCtl,
    private val panel: LinearLayout,
    private val header: LinearLayout,
    private val titleTv: TextView,
    private val tabsRow: LinearLayout,
    private val t1: TextView,
    private val t2: TextView,
    private val t3: TextView,
    private val t4: TextView,
    private val btnPin: TextView,
    private val btnCmp: TextView,
    private val btnRst: TextView,
    private val btnCls: TextView,
    private val body: LinearLayout,
    private val onToast: (String) -> Unit,
    private val onClose: () -> Unit,
    private val onEngineSwitch: () -> Unit = {}
) {
    enum class Mode { COLOR, ENHANCE, PRESETS, OTROS }
    var mode = Mode.COLOR
        private set
    private var sub = 0
    private var showCustomPresets = false
    private var lastST = 0
    private var lastSB = 0
    private var lastSL = 0
    private var lastSR = 0

    init {
        setPanelAlpha(false)
        titleTv.setShadowLayer(4f, 0f, 1f, 0xCC000000.toInt())
        btnCmp.background = PlayerUi.box(act, 0x55000000, 0x44FFFFFF, 1, 5f)
        btnRst.background = PlayerUi.box(act, 0x55000000, 0x33FFFFFF, 1, 5f)
        syncPinBtn()
        btnPin.setOnClickListener {
            val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (mpv.isPinned(land)) {
                mpv.clearPin(land)
                panel.animate().translationX(0f).translationY(0f).setDuration(140).start()
                onToast("Posición restablecida")
            } else {
                clampPanelNow()
                mpv.savePin(land, panel.translationX, panel.translationY)
                onToast("Posición fijada")
            }
            syncPinBtn()
        }
        var dX = 0f; var dY = 0f; var sTX = 0f; var sTY = 0f
        header.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dX = ev.rawX; dY = ev.rawY
                    sTX = panel.translationX; sTY = panel.translationY
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    setClampedTranslation(sTX + (ev.rawX - dX), sTY + (ev.rawY - dY))
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    clampPanelNow()
                    val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                    if (mpv.isPinned(land)) mpv.savePin(land, panel.translationX, panel.translationY)
                    true
                }
                else -> false
            }
        }
        btnCls.setOnClickListener { onClose() }
        btnCmp.setOnClickListener {
            mpv.cmpOrig = !mpv.cmpOrig
            syncCompareBtn()
            mpv.applyColor(true)
            onToast(if (mpv.cmpOrig) "Comparando original" else "Filtros activos")
        }
        btnRst.setOnClickListener {
            mpv.resetAll()
            syncCompareBtn()
            render()
            onToast("Ajustes restablecidos")
        }
        t1.setOnClickListener { sub = 0; render() }
        t2.setOnClickListener { sub = 1; render() }
        t3.setOnClickListener { sub = 2; render() }
        t4.setOnClickListener { sub = 3; render() }
        render()
    }

    /** True asymmetric safe-area bounds so the floating panel NEVER clips on the right/left/top/bottom. */
    private fun setClampedTranslation(tx: Float, ty: Float) {
        val parent = panel.parent as? View ?: return
        if (parent.width <= 0 || panel.width <= 0) {
            panel.translationX = tx; panel.translationY = ty
            return
        }
        val pad = PlayerUi.dp(act, 6f).toFloat()
        val minTx = (lastSL + pad - panel.left).coerceAtMost(0f)
        val maxTx = (parent.width - lastSR - pad - panel.right).coerceAtLeast(0f)
        val minTy = (lastST + pad - panel.top).coerceAtMost(0f)
        val maxTy = (parent.height - lastSB - pad - panel.bottom).coerceAtLeast(0f)
        panel.translationX = tx.coerceIn(minTx, maxTx)
        panel.translationY = ty.coerceIn(minTy, maxTy)
    }

    private fun clampPanelNow() = setClampedTranslation(panel.translationX, panel.translationY)

    private fun setPanelAlpha(dragging: Boolean) {
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val fill = if (dragging) 0x22000000 else 0x82000000.toInt()
        val stroke = if (dragging) 0x1AFFFFFF else 0x2EFFFFFF
        panel.background = PlayerUi.panelGlass(act, fill, stroke, land)
    }

    private fun commitColor() {
        mpv.flushShader()
        mpv.save()
    }

    private fun markManual() {
        mpv.activePresetId = ""
    }

    private fun syncPinBtn() {
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val pin = mpv.isPinned(land)
        btnPin.text = if (pin) "Fijado" else "Fijar"
        btnPin.setTextColor(if (pin) Color.BLACK else 0xFFEAEAEA.toInt())
        btnPin.background = PlayerUi.box(act, if (pin) Color.WHITE else 0x55000000, 0x44FFFFFF, 1, 5f)
    }

    private fun syncCompareBtn() {
        btnCmp.setTextColor(if (mpv.cmpOrig) Color.BLACK else 0xFFEAEAEA.toInt())
        btnCmp.background = PlayerUi.box(
            act,
            if (mpv.cmpOrig) Color.WHITE else 0x55000000,
            0x44FFFFFF, 1, 5f
        )
    }

    private fun syncTabs() {
        fun style(tv: TextView, label: String, active: Boolean) {
            tv.visibility = View.VISIBLE
            tv.text = label
            tv.setTextColor(if (active) Color.BLACK else 0xFFE5E5E5.toInt())
            tv.setShadowLayer(if (active) 0f else 3f, 0f, 1f, 0xCC000000.toInt())
            tv.background = if (active) PlayerUi.box(act, Color.WHITE, 0, 0, 5f) else null
        }
        when (mode) {
            Mode.COLOR -> {
                titleTv.text = "Color"
                tabsRow.visibility = View.VISIBLE
                style(t1, "Básico", sub == 0)
                style(t2, "Más", sub == 1)
                style(t3, "Tono", sub == 2)
                style(t4, "Luz", sub == 3)
            }
            Mode.ENHANCE -> {
                titleTv.text = "Mejoras"
                tabsRow.visibility = View.VISIBLE
                style(t1, "Nitidez", sub == 0)
                style(t2, "Filtros", sub == 1)
                style(t3, "Motor", sub == 2)
                t4.visibility = View.GONE
            }
            Mode.PRESETS -> {
                titleTv.text = "Presets"
                tabsRow.visibility = View.GONE
            }
            Mode.OTROS -> {
                titleTv.text = "Otros"
                tabsRow.visibility = View.VISIBLE
                style(t1, "Imagen", sub == 0)
                style(t2, "Auto", sub == 1)
                style(t3, "Motor", sub == 2)
                style(t4, "IA", sub == 3)
            }
        }
    }

    fun layout(sT: Int, sB: Int, sR: Int, sL: Int = 0) {
        lastST = sT; lastSB = sB; lastSL = sL; lastSR = sR
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        if (land) {
            lp.width = PlayerUi.dp(act, 356f)
            lp.height = PlayerUi.dp(act, if (mode == Mode.OTROS) 232f else 210f)
            lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            lp.setMargins(sL + PlayerUi.dp(act, 6f), 0, sR + PlayerUi.dp(act, 6f), sB + PlayerUi.dp(act, 6f))
            panel.setPadding(0, 0, 0, 0)
        } else {
            lp.width = -1
            lp.height = PlayerUi.dp(act, if (mode == Mode.OTROS) 268f else 224f)
            lp.gravity = Gravity.BOTTOM
            lp.setMargins(PlayerUi.dp(act, 6f), 0, PlayerUi.dp(act, 6f), sB + PlayerUi.dp(act, 4f))
            panel.setPadding(0, 0, 0, 0)
        }
        panel.layoutParams = lp
        if (mpv.isPinned(land)) {
            panel.translationX = mpv.pinX(land)
            panel.translationY = mpv.pinY(land)
            panel.post { clampPanelNow() }
        } else {
            panel.translationX = 0f
            panel.translationY = 0f
        }
        syncPinBtn()
        setPanelAlpha(false)
    }

    fun showMode(m: Mode, sT: Int, sB: Int, sR: Int, sL: Int = 0) {
        mode = m
        sub = 0
        showCustomPresets = false
        layout(sT, sB, sR, sL)
        render()
        panel.visibility = View.VISIBLE
        panel.post { clampPanelNow() }
    }

    fun hide() { setPanelAlpha(false); panel.visibility = View.GONE }
    fun isOpen() = panel.visibility == View.VISIBLE

    private data class PresetItem(val id: String, val name: String, val desc: String, val run: () -> Unit)

    private fun render() {
        syncTabs()
        body.removeAllViews()
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        when (mode) {
            Mode.COLOR -> when (sub) {
                0 -> {
                    PlayerUi.sliderF(act, body, "Brillo", mpv.br, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.br = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Contraste", mpv.co, -100f, 200f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.co = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Saturación", mpv.sa, -100f, 200f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.sa = it; mpv.applyColorOnly(false) }
                }
                1 -> {
                    PlayerUi.sliderF(act, body, "Gamma", mpv.ga, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.ga = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Tono (Hue)", mpv.hu, -180f, 180f, "°", ::setPanelAlpha, ::commitColor) { markManual(); mpv.hu = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Vibrancia", mpv.vib, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.vib = it; mpv.applyColorOnly(false) }
                }
                2 -> {
                    PlayerUi.sliderF(act, body, "Temperatura", mpv.tmp, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.tmp = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Tinte", mpv.tnt, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.tnt = it; mpv.applyColorOnly(false) }
                }
                else -> {
                    PlayerUi.sliderF(act, body, "Sombras", mpv.shd, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.shd = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Luces", mpv.hi, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.hi = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Negros", mpv.blk, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { markManual(); mpv.blk = it; mpv.applyColorOnly(false) }
                }
            }
            Mode.ENHANCE -> when (sub) {
                0 -> {
                    PlayerUi.toggleNote(act, body, "Ultra Fluido", "apaga filtros", mpv.ultra) {
                        mpv.ultra = it; mpv.applyColor(true); mpv.save()
                        onToast(if (it) "Ultra Fluido activo" else "Filtros restaurados")
                    }
                    PlayerUi.slider(act, body, "Nitidez clásica", mpv.sh, 0, 20, { String.format(Locale.US, "%.1f", it / 10.0) }, ::setPanelAlpha) { markManual(); mpv.sh = it; mpv.applyEngine(); mpv.save() }
                    PlayerUi.slider(act, body, "Nitidez adaptativa (CAS)", mpv.cas, 0, 100, { "$it%" }, ::setPanelAlpha) { markManual(); mpv.cas = it; mpv.applyColorOnly(false); mpv.save() }
                }
                1 -> {
                    PlayerUi.chipRow(act, body, "Líneas / Anime", "prueba", listOf("Off", "Suave", "Fuerte"), mpv.anm) { markManual(); mpv.anm = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.chipRow(act, body, "Reducir ruido (Denoise)", "pesado", listOf("Off", "Suave", "Fuerte"), mpv.dn) { markManual(); mpv.dn = it; mpv.applyColor(true); mpv.save() }
                }
                else -> {
                    PlayerUi.chipRow(act, body, "Mapeo HDR → SDR", null, listOf("Auto", "Off", "Brillo", "Cine"), mpv.hdr) { markManual(); mpv.hdr = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.chipRow(act, body, "Escalado GPU", "Lanczos pesado", listOf("Bilin.", "Mitch.", "Spline", "Lanczos"), mpv.scl) { markManual(); mpv.scl = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.toggleNote(act, body, "Alta precisión GPU (Dither)", null, mpv.hp) { markManual(); mpv.hp = it; mpv.applyColor(true); mpv.save() }
                }
            }
            Mode.PRESETS -> renderPresets(land)
            Mode.OTROS -> renderOtros(land)
        }
    }

    private fun renderOtros(compact: Boolean) {
        when (sub) {
            0 -> {
                PlayerUi.toggleNote(act, body, "Deband (Anti-franjas)", "nuevo", mpv.deband) {
                    mpv.applyDeband(it)
                    onToast(if (it) "Deband activo" else "Deband off")
                }
                PlayerUi.noteCard(
                    act, body, null,
                    "Suaviza las líneas o escalones de color en cielos, fondos oscuros y videos muy comprimidos (8-bit, redes o streaming). Aplica deband de 2 pasadas con grano sutil para que el degradado se vea limpio. En videos de muy baja nitidez puede ablandar apenas el detalle fino.",
                    compact
                )
                PlayerUi.toggleNote(act, body, "Anti-ringing (Bordes limpios)", "nuevo", mpv.antiRing) {
                    mpv.applyAntiRing(it)
                    onToast(if (it) "Anti-ringing activo" else "Anti-ringing off")
                }
                PlayerUi.noteCard(
                    act, body, null,
                    "Reduce los halos blancos o fantasmas alrededor de bordes, textos y siluetas cuando escalás un video 480p/720p a pantalla completa con Mitchell, Spline o Lanczos. Con Bilineal puro casi no se nota. Costo GPU muy bajo.",
                    compact
                )
                PlayerUi.toggleNote(act, body, "Pantalla dividida (Antes / Después)", "en vivo", mpv.splitCmp) {
                    mpv.applySplit(it)
                    onToast(if (it) "Antes (izq) | Después (der)" else "Pantalla completa")
                }
                PlayerUi.noteCard(
                    act, body, null,
                    "Divide la imagen al medio con una línea blanca vertical: la mitad izquierda muestra el video original sin ajustes y la derecha muestra exactamente cómo quedan todos tus filtros, color, CAS, anime y denoise en tiempo real. Solo dura durante esta sesión.",
                    compact
                )
            }
            1 -> {
                val hint = mpv.readHint()
                val hintRow = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(PlayerUi.dp(act, 8f), PlayerUi.dp(act, 6f), PlayerUi.dp(act, 8f), PlayerUi.dp(act, 6f))
                    background = PlayerUi.box(act, 0x22FFFFFF, 0x33FFFFFF, 1, 6f)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 5f) }
                }
                val txtWrap = LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                txtWrap.addView(TextView(act).apply {
                    text = hint.label; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); paint.isFakeBoldText = true
                })
                txtWrap.addView(TextView(act).apply {
                    text = hint.tip; setTextColor(0xFFCFCFCF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                })
                val applyBtn = TextView(act).apply {
                    text = "Aplicar"; gravity = Gravity.CENTER; setTextColor(Color.BLACK)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); paint.isFakeBoldText = true
                    background = PlayerUi.box(act, Color.WHITE, 0, 0, 5f)
                    setPadding(PlayerUi.dp(act, 10f), PlayerUi.dp(act, 5f), PlayerUi.dp(act, 10f), PlayerUi.dp(act, 5f))
                    setOnClickListener {
                        hint.apply()
                        syncCompareBtn()
                        onToast("Aplicado: ${hint.label}")
                    }
                }
                hintRow.addView(txtWrap); hintRow.addView(applyBtn)
                body.addView(hintRow)
                PlayerUi.noteCard(
                    act, body, null,
                    "Analiza el códec, resolución, FPS, bitrate y profundidad de bits del video actual (AV1, 4K, 10-bit HDR, antiguo ≤480p o comprimido) y sugiere una configuración rápida. Al tocar Aplicar ajusta los filtros de forma segura sin guardar basura entre videos.",
                    compact
                )
                PlayerUi.toggleNote(act, body, "Perfil automático (Res. / FPS)", "protege fluidez", mpv.autoProfile) {
                    mpv.applyAutoProfile(it)
                    onToast(if (it) "Perfil automático activo" else "Perfil automático off")
                }
                PlayerUi.noteCard(
                    act, body, null,
                    "Cuando detecta un video exigente (≥1440p, 4K o más de 50 FPS), apaga automáticamente filtros pesados como Denoise, Deband y escaladores costosos para evitar caídas de cuadros o tirones en tu Moto G7 Power.",
                    compact
                )
            }
            2 -> {
                PlayerUi.chipRow(
                    act, body, "Motor de video", "experimental",
                    listOf("Vulkan", "GL next", "GL clás."), mpv.engineMode
                ) {
                    if (it != mpv.engineMode) {
                        mpv.applyEngineMode(it)
                        val lbl = when (it) { 0 -> "Vulkan + gpu-next"; 1 -> "OpenGL + gpu-next"; else -> "OpenGL clásico" }
                        onToast("Motor: $lbl")
                        onEngineSwitch()
                    }
                }
                PlayerUi.noteCard(
                    act, body, "Cómo funciona Vulkan / //!PARAM",
                    "Vulkan y GL next usan vo=gpu-next con un shader permanente (fc_param.glsl). Todos los deslizadores de Color, CAS, Anime, Denoise y Pantalla Dividida se actualizan en 0 ms vía glsl-shader-opts sin recompilar shaders ni congelar el video. Si en tu Adreno 506 Vulkan muestra pantalla negra o fallos visuales, cambiá al instante a GL next (mantiene 0 ms sin recompilar) o GL clás. (motor anterior).",
                    compact
                )
            }
            else -> {
                PlayerUi.noteCard(
                    act, body, "IA en tiempo real (Vulkan / gpu-next)",
                    "Con el motor experimental vo=gpu-next ya queda preparada la base para cargar shaders neuronales livianos en tiempo real en el futuro: Anime4K v4 (para anime y dibujo), ArtCNN y FSRCNNX (escalado HD nítido desde 480p/720p). En celulares gama media los modelos livianos S/M corren mejor que los pesados.",
                    compact
                )
                PlayerUi.noteCard(
                    act, body, "IA pesada offline (en PC / nube)",
                    "Modelos de restauración total como Real-ESRGAN, SwinIR o Topaz Video AI no corren en tiempo real en un Snapdragon 632 (requieren GPU de escritorio). Sirven para re-procesar un archivo antes de pasarlo al celular si buscás reconstrucción extrema de caras y texturas.",
                    compact
                )
            }
        }
    }

    private fun renderPresets(land: Boolean) {
        val customs = mpv.loadCustomPresets()
        val builtins = listOf(
            PresetItem("original", "Original", "Fluidez máxima") { mpv.resetAll(); syncCompareBtn(); onToast("Preset: Original") },
            PresetItem("sharp", "Nítido Natural", "Sin halos") { mpv.applyFixedPreset(id = "sharp", c = 4f, vb = 10f, cs = 38, sc = 1); syncCompareBtn(); onToast("Preset: Nítido Natural") },
            PresetItem("old", "Rescate Viejo", "480p / viejos") { mpv.applyFixedPreset(id = "old", c = 8f, vb = 12f, bk = 6f, sr = 5, cs = 20, dnL = 1); syncCompareBtn(); onToast("Preset: Rescate Viejo") },
            PresetItem("anticomp", "Anti-Compresión", "TikTok / MP4") { mpv.applyFixedPreset(id = "anticomp", c = 6f, vb = 14f, cs = 35, hpOn = true); syncCompareBtn(); onToast("Preset: Anti-Compresión") },
            PresetItem("hdrcine", "HDR Cine", "10-bit fiel") { mpv.applyFixedPreset(id = "hdrcine", c = 6f, vb = 12f, sd = 6f, hl = -8f, hdrM = 3); syncCompareBtn(); onToast("Preset: HDR Cine") },
            PresetItem("hdrbright", "HDR Brillante", "Sube oscuros") { mpv.applyFixedPreset(id = "hdrbright", g = 5f, vb = 18f, cs = 20, hdrM = 2); syncCompareBtn(); onToast("Preset: HDR Brillante") },
            PresetItem("darkcine", "Cine Oscuro", "Negros cálidos") { mpv.applyFixedPreset(id = "darkcine", b = -3f, c = 14f, g = 3f, tm = 14f, sd = -10f, bk = 14f); syncCompareBtn(); onToast("Preset: Cine Oscuro") },
            PresetItem("hddetail", "Detalle HD+", "Claridad HD") { mpv.applyFixedPreset(id = "hddetail", c = 10f, s = 6f, vb = 20f, sr = 4, cs = 55, sc = 2); syncCompareBtn(); onToast("Preset: Detalle HD+") },
            PresetItem("anime", "Anime", "Líneas firmes") { mpv.applyFixedPreset(id = "anime", c = 10f, s = 10f, vb = 22f, cs = 25, an = 1); syncCompareBtn(); onToast("Preset: Anime / Dibujos") },
            PresetItem("vivid", "Vívido", "Más luz/color") { mpv.applyFixedPreset(id = "vivid", b = 8f, c = 14f, s = 10f, g = 10f, vb = 36f, cs = 25); syncCompareBtn(); onToast("Preset: Vívido / Exterior") },
            PresetItem("skin", "Piel Natural", "Rostros") { mpv.applyFixedPreset(id = "skin", c = 6f, tm = 8f, ti = 2f, vb = 18f, sd = 10f, hl = -6f, cs = 20); syncCompareBtn(); onToast("Preset: Piel Natural") },
            PresetItem("night", "Nocturno", "Suave cálido") { mpv.applyFixedPreset(id = "night", b = -8f, c = -6f, g = 10f, tm = 36f, hl = -18f); syncCompareBtn(); onToast("Preset: Nocturno") }
        )

        if (land) {
            // Landscape: zero vertical scroll! Top bar (+ Guardar | Míos (N)), then crisp 3x4 grid.
            val topRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, PlayerUi.dp(act, 24f)).apply { bottomMargin = PlayerUi.dp(act, 4f) }
            }
            val saveBtn = TextView(act).apply {
                text = "+ Guardar"; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); paint.isFakeBoldText = true
                background = PlayerUi.box(act, 0x55000000, 0x44FFFFFF, 1, 5f)
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = PlayerUi.dp(act, 3f) }
                setOnClickListener {
                    val name = mpv.addCustomPreset()
                    onToast("Guardado: $name")
                    render()
                }
            }
            val toggleBtn = TextView(act).apply {
                text = if (showCustomPresets) "Fijos (12)" else "Míos (${customs.size})"
                gravity = Gravity.CENTER
                setTextColor(if (showCustomPresets) Color.BLACK else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); paint.isFakeBoldText = true
                background = PlayerUi.box(act, if (showCustomPresets) Color.WHITE else 0x55000000, 0x44FFFFFF, 1, 5f)
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = PlayerUi.dp(act, 3f) }
                setOnClickListener { showCustomPresets = !showCustomPresets; render() }
            }
            topRow.addView(saveBtn); topRow.addView(toggleBtn)
            body.addView(topRow)

            if (showCustomPresets) {
                if (customs.isEmpty()) {
                    PlayerUi.noteCard(act, body, null, "Todavía no guardaste presets propios. Ajustá el color y tocá + Guardar.", true)
                } else {
                    val items = customs.map { cp -> Triple(cp, PresetItem(cp.id, cp.name, "Guardado") { mpv.applyCustomPreset(cp); syncCompareBtn(); onToast("Preset: ${cp.name}") }, { mpv.deleteCustomPreset(cp.id); onToast("Preset eliminado"); render() }) }
                    var i = 0
                    while (i < items.size) {
                        val row = LinearLayout(act).apply {
                            orientation = LinearLayout.HORIZONTAL
                            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 3f) }
                        }
                        for (col in 0..2) {
                            val idx = i + col
                            if (idx < items.size) {
                                val (_, item, delFn) = items[idx]
                                row.addView(makePresetCard(item, compact = true, col = col, cols = 3, onDel = delFn))
                            } else {
                                row.addView(View(act).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                            }
                        }
                        body.addView(row); i += 3
                    }
                }
            } else {
                var i = 0
                while (i < builtins.size) {
                    val row = LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 3f) }
                    }
                    for (col in 0..2) {
                        val idx = i + col
                        if (idx < builtins.size) {
                            row.addView(makePresetCard(builtins[idx], compact = true, col = col, cols = 3, onDel = null))
                        } else {
                            row.addView(View(act).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                        }
                    }
                    body.addView(row); i += 3
                }
            }
            return
        }

        // Portrait: roomy 2-column grid with + Guardar and custom presets on top
        val saveBtn = TextView(act).apply {
            text = "+ Guardar preset actual"; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            background = PlayerUi.box(act, 0x55000000, 0x44FFFFFF, 1, 7f)
            layoutParams = LinearLayout.LayoutParams(-1, PlayerUi.dp(act, 32f)).apply { bottomMargin = PlayerUi.dp(act, 6f) }
            setOnClickListener {
                val name = mpv.addCustomPreset()
                onToast("Guardado: $name")
                render()
            }
        }
        body.addView(saveBtn)
        val combined = mutableListOf<Pair<PresetItem, (() -> Unit)?>>()
        customs.forEach { cp ->
            combined.add(
                PresetItem(cp.id, cp.name, "Guardado") { mpv.applyCustomPreset(cp); syncCompareBtn(); onToast("Preset: ${cp.name}") }
                    to { mpv.deleteCustomPreset(cp.id); onToast("Preset eliminado"); render() }
            )
        }
        builtins.forEach { b ->
            combined.add(b to null)
        }
        var i = 0
        while (i < combined.size) {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 5f) }
            }
            for (col in 0..1) {
                val idx = i + col
                if (idx < combined.size) {
                    val (item, delFn) = combined[idx]
                    row.addView(makePresetCard(item, compact = false, col = col, cols = 2, onDel = delFn))
                } else {
                    row.addView(View(act).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = PlayerUi.dp(act, 3f) } })
                }
            }
            body.addView(row); i += 2
        }
    }

    private fun makePresetCard(
        item: PresetItem,
        compact: Boolean,
        col: Int,
        cols: Int,
        onDel: (() -> Unit)?
    ): LinearLayout {
        val active = mpv.activePresetId == item.id
        // Active preset gets thick 2dp white border + darker fill for instant visual confirmation!
        val bg = if (active) {
            PlayerUi.box(act, 0xE61F1F22.toInt(), Color.WHITE, 2, 6f)
        } else {
            PlayerUi.box(act, 0x26FFFFFF, 0x22FFFFFF, 1, 6f)
        }
        return LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val px = PlayerUi.dp(act, if (compact) 5f else 8f)
            val py = PlayerUi.dp(act, if (compact) 4f else 6f)
            setPadding(px, py, PlayerUi.dp(act, if (onDel != null) 2f else (if (compact) 4f else 6f)), py)
            background = bg
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (col > 0) marginStart = PlayerUi.dp(act, if (compact) 2f else 3f)
                if (col < cols - 1) marginEnd = PlayerUi.dp(act, if (compact) 2f else 3f)
            }
            val info = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            info.addView(TextView(act).apply {
                text = item.name; maxLines = 1; setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 9.5f else 11f)
                paint.isFakeBoldText = active
                setShadowLayer(3f, 0f, 1f, 0xCC000000.toInt())
            })
            info.addView(TextView(act).apply {
                text = item.desc; maxLines = 1
                setTextColor(if (active) 0xFFE5E5E5.toInt() else 0xFFC2C2C2.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 7.8f else 9f)
            })
            addView(info)
            if (onDel != null) {
                addView(TextView(act).apply {
                    text = "×"; gravity = Gravity.CENTER; setTextColor(0xFFCCCCCC.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 12f else 14f)
                    layoutParams = LinearLayout.LayoutParams(PlayerUi.dp(act, if (compact) 18f else 22f), PlayerUi.dp(act, if (compact) 18f else 22f))
                    setOnClickListener { onDel() }
                })
            }
            setOnClickListener {
                item.run()
                render()
            }
        }
    }
}
