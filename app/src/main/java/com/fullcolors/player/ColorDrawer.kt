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
    private val onEngineSwitch: () -> Unit = {},
    private val onPickLut: () -> Unit = {},
    private val onToggleHist: () -> Boolean = { false },
    private val onCaptureShot: () -> Unit = {},
    private val onQuickZoom: (Float) -> Unit = {},
    private val histActive: () -> Boolean = { false },
    private val onOpenUrl: () -> Unit = {},
    private val onUpdateYtDlp: () -> Unit = {},
    private val ytDlpStatus: () -> String = { "" }
) {
    enum class Mode { COLOR, ENHANCE, PRESETS, OTROS, OTROS2 }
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
        val fill = if (dragging) 0x1A000000 else 0x42000000
        val stroke = if (dragging) 0x16FFFFFF else 0x24FFFFFF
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
                t4.visibility = View.GONE
            }
            Mode.OTROS2 -> {
                titleTv.text = "Otros 2"
                tabsRow.visibility = View.VISIBLE
                style(t1, "Acción", sub == 0)
                style(t2, "Color+", sub == 1)
                style(t3, "LUT", sub == 2)
                style(t4, "Video", sub == 3)
            }
        }
    }

    fun layout(sT: Int, sB: Int, sR: Int, sL: Int = 0) {
        lastST = sT; lastSB = sB; lastSL = sL; lastSR = sR
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        if (land) {
            lp.width = PlayerUi.dp(act, 384f)
            lp.height = PlayerUi.dp(act, 196f)
            lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            lp.setMargins(sL + PlayerUi.dp(act, 6f), 0, sR + PlayerUi.dp(act, 6f), sB + PlayerUi.dp(act, 4f))
            panel.setPadding(0, 0, 0, 0)
        } else {
            lp.width = -1
            lp.height = PlayerUi.dp(act, if (mode == Mode.OTROS || mode == Mode.OTROS2) 238f else 216f)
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
            Mode.OTROS2 -> renderOtros2(land)
        }
    }

    private fun renderOtros(compact: Boolean) {
        when (sub) {
            0 -> {
                val row1 = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 5f) }
                }
                val bDb = PlayerUi.compactToggle(act, "Deband (franjas)", mpv.deband) {
                    mpv.applyDeband(it)
                    onToast(if (it) "Deband fuerte activo" else "Deband off")
                }
                (bDb.layoutParams as LinearLayout.LayoutParams).marginEnd = PlayerUi.dp(act, 5f)
                val bAr = PlayerUi.compactToggle(act, "Anti-ringing", mpv.antiRing) {
                    mpv.applyAntiRing(it)
                    onToast(if (it) "Anti-ringing 0.85 activo" else "Anti-ringing off")
                }
                row1.addView(bDb); row1.addView(bAr)
                body.addView(row1)

                val row2 = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 5f) }
                }
                val bSp = PlayerUi.compactToggle(act, "Antes / Después", mpv.splitCmp) {
                    mpv.applySplit(it)
                    onToast(if (it) "Izq: Original | Der: Ajustado" else "Pantalla completa")
                }
                row2.addView(bSp)
                body.addView(row2)

                PlayerUi.noteCard(
                    act, body, null,
                    "Deband usa 3 pasadas para limpiar franjas en cielos/oscuros. Anti-ringing funciona con Mitch/Spline/Lanczos. Antes/Después ahora funciona directo en GL clás. (la IA informativa pasó a Info).",
                    compact
                )
            }
            1 -> {
                val hint = mpv.readHint()
                val hintRow = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(PlayerUi.dp(act, 8f), PlayerUi.dp(act, 5f), PlayerUi.dp(act, 8f), PlayerUi.dp(act, 5f))
                    background = PlayerUi.box(act, 0x38000000, 0x2EFFFFFF, 1, 6f)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 5f) }
                }
                val txtWrap = LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                txtWrap.addView(TextView(act).apply {
                    text = hint.label; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); paint.isFakeBoldText = true
                })
                txtWrap.addView(TextView(act).apply {
                    text = hint.tip; setTextColor(0xFFDCDCDC.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f)
                })
                val applyBtn = PlayerUi.compactBtn(act, "Aplicar", true) {
                    hint.apply()
                    syncCompareBtn()
                    onToast("Aplicado: ${hint.label}")
                }
                hintRow.addView(txtWrap); hintRow.addView(applyBtn)
                body.addView(hintRow)
                PlayerUi.toggleNote(act, body, "Perfil automático (Res. / FPS)", "protege fluidez", mpv.autoProfile) {
                    mpv.applyAutoProfile(it)
                    onToast(if (it) "Perfil automático activo" else "Perfil automático off")
                }
                PlayerUi.noteCard(
                    act, body, null,
                    "Aplica tu regla guardada en Otros 2 o desactiva filtros pesados en ≥1440p / 50+ FPS.",
                    compact
                )
            }
            else -> {
                PlayerUi.chipRow(
                    act, body, "Motor de video", "default seguro: GL clás.",
                    listOf("Vulkan", "GL next", "GL clás."), mpv.engineMode
                ) {
                    if (it != mpv.engineMode) {
                        mpv.applyEngineMode(it)
                        val lbl = when (it) { 0 -> "Vulkan (exp.)"; 1 -> "GL next (exp.)"; else -> "GL clás. (0 ms)" }
                        onToast("Motor: $lbl")
                        onEngineSwitch()
                    }
                }
                PlayerUi.noteCard(
                    act, body, "GL clás. recomendado en Moto G7 Power",
                    "Actualiza Brillo/Contraste/Gamma/Sat/Tono en 0 ms mientras deslizás y compila el shader GLSL exacto solo al soltar. Vulkan/GL next quedan como prueba opcional.",
                    compact
                )
            }
        }
    }

    private fun renderOtros2(compact: Boolean) {
        when (sub) {
            0 -> {
                val r1 = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 6f) }
                }
                val bPrev = PlayerUi.compactBtn(act, "◀ Cuadro") {
                    mpv.cmd("frame-back-step")
                    onToast("Cuadro anterior")
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = PlayerUi.dp(act, 4f) }
                }
                val bNext = PlayerUi.compactBtn(act, "Cuadro ▶") {
                    mpv.cmd("frame-step")
                    onToast("Cuadro siguiente")
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = PlayerUi.dp(act, 4f) }
                }
                val bShot = PlayerUi.compactBtn(act, "Capturar foto") {
                    onCaptureShot()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1.25f)
                }
                r1.addView(bPrev); r1.addView(bNext); r1.addView(bShot)
                body.addView(r1)

                val r2 = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 6f) }
                }
                val bAuto = PlayerUi.compactToggle(act, "Perfil auto", mpv.autoProfile) {
                    mpv.applyAutoProfile(it)
                    onToast(if (it) "Perfil auto activo" else "Perfil auto off")
                }
                (bAuto.layoutParams as LinearLayout.LayoutParams).marginEnd = PlayerUi.dp(act, 5f)
                val bRule = PlayerUi.compactBtn(act, "Guardar regla (${mpv.videoCategory().uppercase(Locale.US)})") {
                    val cat = mpv.saveAutoRule()
                    onToast("Regla guardada para $cat")
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1.25f)
                }
                r2.addView(bAuto); r2.addView(bRule)
                body.addView(r2)

                PlayerUi.noteCard(
                    act, body, null,
                    "Foto guarda en Pictures/FullColors/. La regla recuerda tus ajustes actuales según tipo de video (HDR/HEAVY/LOW/HD).",
                    compact
                )
            }
            1 -> {
                PlayerUi.sliderF(act, body, "Balance Rojo (R)", mpv.balR, -50f, 50f, "", ::setPanelAlpha, ::commitColor) {
                    markManual(); mpv.balR = it; mpv.applyColorOnly(false)
                }
                PlayerUi.sliderF(act, body, "Balance Verde (G)", mpv.balG, -50f, 50f, "", ::setPanelAlpha, ::commitColor) {
                    markManual(); mpv.balG = it; mpv.applyColorOnly(false)
                }
                PlayerUi.sliderF(act, body, "Balance Azul (B)", mpv.balB, -50f, 50f, "", ::setPanelAlpha, ::commitColor) {
                    markManual(); mpv.balB = it; mpv.applyColorOnly(false)
                }
            }
            2 -> {
                val r1 = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 6f) }
                }
                val bLut = PlayerUi.compactBtn(act, "Cargar LUT .cube", !mpv.lutPath.isNullOrBlank()) {
                    onPickLut()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1.3f).apply { marginEnd = PlayerUi.dp(act, 5f) }
                }
                val bClrLut = PlayerUi.compactBtn(act, "Quitar LUT") {
                    mpv.applyLut(null)
                    render()
                    onToast("LUT quitada")
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 0.9f)
                }
                r1.addView(bLut); r1.addView(bClrLut)
                body.addView(r1)

                val r2 = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 5f) }
                }
                val bHist = PlayerUi.compactToggle(act, "Histograma", histActive()) {
                    val on = onToggleHist()
                    onToast(if (on) "Histograma en vivo" else "Histograma off")
                }
                (bHist.layoutParams as LinearLayout.LayoutParams).marginEnd = PlayerUi.dp(act, 5f)
                val bCurve = PlayerUi.compactToggle(act, "Curva cine S", mpv.sCurve) {
                    markManual(); mpv.applySCurve(it)
                    onToast(if (it) "Curva S activa" else "Curva S off")
                }
                r2.addView(bHist); r2.addView(bCurve)
                body.addView(r2)

                PlayerUi.noteCard(
                    act, body, null,
                    "Cargá tablas de color .cube de cine o activá el histograma RGB + luminancia (5 Hz) y Curva S de contraste suave.",
                    compact
                )
            }
            else -> {
                PlayerUi.chipRow(
                    act, body, "Macrobloques (Deblock)", "suaviza compresión",
                    listOf("Off", "Suave", "Fuerte"), mpv.deblock
                ) {
                    markManual(); mpv.applyDeblock(it)
                    onToast("Deblock: ${listOf("Off", "Suave", "Fuerte")[it]}")
                }
                val rInt = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = PlayerUi.dp(act, 4f); bottomMargin = PlayerUi.dp(act, 5f)
                    }
                }
                val bInterp = PlayerUi.compactToggle(act, "Interpolación (pesado)", mpv.interp) {
                    mpv.applyInterp(it)
                    onToast(if (it) "Interpolación activa (exigente)" else "Interpolación off")
                }
                rInt.addView(bInterp)
                body.addView(rInt)

                val lblZ = TextView(act).apply {
                    text = "Zoom rápido (pellizcá en el video para 1×..1448×)"
                    setTextColor(0xFFDCDCDC.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 3f) }
                }
                body.addView(lblZ)
                val rZ = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2)
                }
                val zOpts = listOf("1×" to 0f, "2×" to 1f, "5×" to 2.32f, "10×" to 3.32f, "100×" to 6.64f, "1200×" to 10.23f)
                zOpts.forEachIndexed { idx, (lbl, zv) ->
                    val b = PlayerUi.compactBtn(act, lbl, kotlin.math.abs(mpv.zoom - zv) < 0.25f) {
                        onQuickZoom(zv)
                        render()
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                            if (idx < zOpts.lastIndex) marginEnd = PlayerUi.dp(act, 3f)
                        }
                    }
                    rZ.addView(b)
                }
                body.addView(rZ)

                val rNet = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = PlayerUi.dp(act, 4f) }
                }
                val bUrl = PlayerUi.compactBtn(act, "Abrir URL") {
                    onOpenUrl()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 0.9f).apply { marginEnd = PlayerUi.dp(act, 5f) }
                }
                val st = ytDlpStatus()
                val updLbl = if (st.isNotBlank()) "yt-dlp ($st)" else "Actualizar yt-dlp"
                val bUpd = PlayerUi.compactBtn(act, updLbl) {
                    onUpdateYtDlp()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1.3f)
                }
                rNet.addView(bUrl); rNet.addView(bUpd)
                body.addView(rNet)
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
