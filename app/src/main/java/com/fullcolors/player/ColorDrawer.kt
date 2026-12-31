package com.fullcolors.player

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.util.TypedValue
import android.view.*
import android.widget.*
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
    private val onClose: () -> Unit
) {
    enum class Mode { COLOR, ENHANCE, PRESETS }
    var mode = Mode.COLOR
        private set
    private var sub = 0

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
                mpv.savePin(land, panel.translationX, panel.translationY)
                onToast("Posición fijada")
            }
            syncPinBtn()
        }
        var dX = 0f; var dY = 0f; var sTX = 0f; var sTY = 0f
        header.setOnTouchListener { v, ev ->
            val parent = panel.parent as? View ?: return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dX = ev.rawX; dY = ev.rawY
                    sTX = panel.translationX; sTY = panel.translationY
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxX = ((parent.width - panel.width) / 2f).coerceAtLeast(PlayerUi.dp(act, 24f).toFloat())
                    val minY = -(parent.height - panel.height - PlayerUi.dp(act, 12f)).coerceAtLeast(0).toFloat()
                    panel.translationX = (sTX + (ev.rawX - dX)).coerceIn(-maxX, maxX)
                    panel.translationY = (sTY + (ev.rawY - dY)).coerceIn(minY, 0f)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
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
        }
    }

    fun layout(sT: Int, sB: Int, sR: Int, sL: Int = 0) {
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        if (land) {
            // Compact floating draggable card in landscape (clean, zero overlap with hidden botBar)
            lp.width = PlayerUi.dp(act, 344f)
            lp.height = PlayerUi.dp(act, 210f)
            lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            lp.setMargins(sL + PlayerUi.dp(act, 6f), 0, sR + PlayerUi.dp(act, 6f), sB + PlayerUi.dp(act, 6f))
            panel.setPadding(0, 0, 0, 0)
        } else {
            lp.width = -1
            lp.height = PlayerUi.dp(act, 224f)
            lp.gravity = Gravity.BOTTOM
            lp.setMargins(PlayerUi.dp(act, 6f), 0, PlayerUi.dp(act, 6f), sB + PlayerUi.dp(act, 4f))
            panel.setPadding(0, 0, 0, 0)
        }
        if (mpv.isPinned(land)) {
            panel.translationX = mpv.pinX(land)
            panel.translationY = mpv.pinY(land)
        } else {
            panel.translationX = 0f
            panel.translationY = 0f
        }
        syncPinBtn()
        setPanelAlpha(false)
        panel.layoutParams = lp
    }

    fun showMode(m: Mode, sT: Int, sB: Int, sR: Int, sL: Int = 0) {
        mode = m
        sub = 0
        layout(sT, sB, sR, sL)
        render()
        panel.visibility = View.VISIBLE
    }

    fun hide() { setPanelAlpha(false); panel.visibility = View.GONE }
    fun isOpen() = panel.visibility == View.VISIBLE

    private fun render() {
        syncTabs()
        body.removeAllViews()
        when (mode) {
            Mode.COLOR -> when (sub) {
                0 -> {
                    PlayerUi.sliderF(act, body, "Brillo", mpv.br, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.br = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Contraste", mpv.co, -100f, 200f, "", ::setPanelAlpha, ::commitColor) { mpv.co = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Saturación", mpv.sa, -100f, 200f, "", ::setPanelAlpha, ::commitColor) { mpv.sa = it; mpv.applyColorOnly(false) }
                }
                1 -> {
                    PlayerUi.sliderF(act, body, "Gamma", mpv.ga, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.ga = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Tono (Hue)", mpv.hu, -180f, 180f, "°", ::setPanelAlpha, ::commitColor) { mpv.hu = it; mpv.applyColorOnly(false) }
                }
                2 -> {
                    PlayerUi.sliderF(act, body, "Temperatura", mpv.tmp, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.tmp = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Tinte", mpv.tnt, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.tnt = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Vibrancia", mpv.vib, -100f, 200f, "", ::setPanelAlpha, ::commitColor) { mpv.vib = it; mpv.applyColorOnly(false) }
                }
                else -> {
                    PlayerUi.sliderF(act, body, "Sombras", mpv.shd, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.shd = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Luces", mpv.hi, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.hi = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Nivel de negros", mpv.blk, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.blk = it; mpv.applyColorOnly(false) }
                }
            }
            Mode.ENHANCE -> {
                val hint = mpv.readHint()
                val strip = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(PlayerUi.dp(act, 6f), PlayerUi.dp(act, 4f), PlayerUi.dp(act, 5f), PlayerUi.dp(act, 4f))
                    background = PlayerUi.box(act, 0x24FFFFFF, 0x33FFFFFF, 1, 5f)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 6f) }
                }
                val hTv = TextView(act).apply {
                    text = "${hint.label}: ${hint.tip}"
                    setTextColor(0xFFEEEEEE.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    setShadowLayer(3f, 0f, 1f, 0xCC000000.toInt())
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                val applyBtn = TextView(act).apply {
                    text = "Aplicar"; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    background = PlayerUi.box(act, 0x66000000, 0x4DFFFFFF, 1, 4f)
                    setPadding(PlayerUi.dp(act, 8f), PlayerUi.dp(act, 3f), PlayerUi.dp(act, 8f), PlayerUi.dp(act, 3f))
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = PlayerUi.dp(act, 6f) }
                    setOnClickListener {
                        hint.apply()
                        onToast("Recomendado aplicado")
                        render()
                    }
                }
                strip.addView(hTv); strip.addView(applyBtn)
                body.addView(strip)
                when (sub) {
                0 -> {
                    PlayerUi.toggleNote(act, body, "Ultra Fluido (sin filtros)", "Desactiva shaders al instante", mpv.ultra) {
                        mpv.ultra = it; mpv.applyColor(true); mpv.save()
                        onToast(if (it) "Ultra Fluido activo" else "Filtros restaurados")
                    }
                    PlayerUi.slider(act, body, "Nitidez clásica", mpv.sh, 0, 20, { String.format(Locale.US, "%.1f", it / 10.0) }, ::setPanelAlpha) { mpv.sh = it; mpv.applyEngine(); mpv.save() }
                    PlayerUi.slider(act, body, "Nitidez adaptativa (CAS)", mpv.cas, 0, 100, { "$it%" }, ::setPanelAlpha) { mpv.cas = it; mpv.applyColorOnly(false); mpv.save() }
                }
                1 -> {
                    PlayerUi.chipRow(act, body, "Líneas / Anime", "prueba", listOf("Off", "Suave", "Fuerte"), mpv.anm) { mpv.anm = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.chipRow(act, body, "Reducir ruido (Denoise)", "pesado", listOf("Off", "Suave", "Fuerte"), mpv.dn) { mpv.dn = it; mpv.applyColor(true); mpv.save() }
                }
                else -> {
                    PlayerUi.chipRow(act, body, "Mapeo HDR → SDR", null, listOf("Auto", "Off", "Brillo", "Cine"), mpv.hdr) { mpv.hdr = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.chipRow(act, body, "Escalado GPU", "Lanczos pesado", listOf("Bilin.", "Mitch.", "Spline", "Lanczos"), mpv.scl) { mpv.scl = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.toggleNote(act, body, "Alta precisión GPU (Dither)", null, mpv.hp) { mpv.hp = it; mpv.applyColor(true); mpv.save() }
                }
                }
            }
            Mode.PRESETS -> {
                val saveBtn = TextView(act).apply {
                    text = "+ Guardar preset actual"; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    background = PlayerUi.box(act, 0x55000000, 0x44FFFFFF, 1, 7f)
                    layoutParams = LinearLayout.LayoutParams(-1, PlayerUi.dp(act, 34f)).apply { bottomMargin = PlayerUi.dp(act, 8f) }
                    setOnClickListener {
                        val name = mpv.addCustomPreset()
                        onToast("Guardado: $name")
                        render()
                    }
                }
                body.addView(saveBtn)
                val cards = mutableListOf<Triple<String, String, () -> Unit>>()
                val dels = mutableMapOf<Int, () -> Unit>()
                mpv.loadCustomPresets().forEach { cp ->
                    val idx = cards.size
                    dels[idx] = { mpv.deleteCustomPreset(cp.id); onToast("Preset eliminado"); render() }
                    cards.add(Triple(cp.name, "Guardado") { mpv.applyCustomPreset(cp); syncCompareBtn(); onToast("Preset: ${cp.name}") })
                }
                cards.add(Triple("Original", "Fluidez máxima") { mpv.resetAll(); syncCompareBtn(); onToast("Preset: Original") })
                cards.add(Triple("Nítido Natural", "Limpio sin halos") { mpv.applyFixedPreset(c = 4f, vb = 10f, cs = 38, sc = 1); syncCompareBtn(); onToast("Preset: Nítido Natural") })
                cards.add(Triple("Rescate Viejo", "480p y antiguos") { mpv.applyFixedPreset(c = 8f, vb = 12f, bk = 6f, sr = 5, cs = 20, dnL = 1); syncCompareBtn(); onToast("Preset: Rescate Viejo") })
                cards.add(Triple("Anti-Compresión", "TikTok / MP4") { mpv.applyFixedPreset(c = 6f, vb = 14f, cs = 35, hpOn = true); syncCompareBtn(); onToast("Preset: Anti-Compresión") })
                cards.add(Triple("HDR Cine", "10-bit HDR fiel") { mpv.applyFixedPreset(c = 6f, vb = 12f, sd = 6f, hl = -8f, hdrM = 3); syncCompareBtn(); onToast("Preset: HDR Cine") })
                cards.add(Triple("HDR Brillante", "Levanta oscuros") { mpv.applyFixedPreset(g = 5f, vb = 18f, cs = 20, hdrM = 2); syncCompareBtn(); onToast("Preset: HDR Brillante") })
                cards.add(Triple("Cine Oscuro", "Negros y cálido") { mpv.applyFixedPreset(b = -3f, c = 14f, g = 3f, tm = 14f, sd = -10f, bk = 14f); syncCompareBtn(); onToast("Preset: Cine Oscuro") })
                cards.add(Triple("Detalle HD+", "Claridad FullHD") { mpv.applyFixedPreset(c = 10f, s = 6f, vb = 20f, sr = 4, cs = 55, sc = 2); syncCompareBtn(); onToast("Preset: Detalle HD+") })
                cards.add(Triple("Anime / Dibujos", "Líneas firmes") { mpv.applyFixedPreset(c = 10f, s = 10f, vb = 22f, cs = 25, an = 1); syncCompareBtn(); onToast("Preset: Anime / Dibujos") })
                cards.add(Triple("Vívido / Exterior", "Más luz y color") { mpv.applyFixedPreset(b = 8f, c = 14f, s = 10f, g = 10f, vb = 36f, cs = 25); syncCompareBtn(); onToast("Preset: Vívido / Exterior") })
                cards.add(Triple("Piel Natural", "Rostros cálidos") { mpv.applyFixedPreset(c = 6f, tm = 8f, ti = 2f, vb = 18f, sd = 10f, hl = -6f, cs = 20); syncCompareBtn(); onToast("Preset: Piel Natural") })
                cards.add(Triple("Nocturno", "Suave a oscuras") { mpv.applyFixedPreset(b = -8f, c = -6f, g = 10f, tm = 36f, hl = -18f); syncCompareBtn(); onToast("Preset: Nocturno") })

                var i = 0
                while (i < cards.size) {
                    val row = LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 5f) }
                    }
                    for (col in 0..1) {
                        val idx = i + col
                        if (idx < cards.size) {
                            val (nm, ds, fn) = cards[idx]
                            val delFn = dels[idx]
                            val card = LinearLayout(act).apply {
                                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                                setPadding(PlayerUi.dp(act, 8f), PlayerUi.dp(act, 6f), PlayerUi.dp(act, 4f), PlayerUi.dp(act, 6f))
                                background = PlayerUi.box(act, 0x26FFFFFF, 0x22FFFFFF, 1, 6f)
                                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                                    if (col == 0) marginEnd = PlayerUi.dp(act, 3f) else marginStart = PlayerUi.dp(act, 3f)
                                }
                            }
                            val info = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
                            info.addView(TextView(act).apply { text = nm; maxLines = 1; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setShadowLayer(3f, 0f, 1f, 0xCC000000.toInt()) })
                            info.addView(TextView(act).apply { text = ds; maxLines = 1; setTextColor(0xFFC8C8C8.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f) })
                            card.addView(info)
                            if (delFn != null) {
                                card.addView(TextView(act).apply {
                                    text = "×"; gravity = Gravity.CENTER; setTextColor(0xFFCCCCCC.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                                    layoutParams = LinearLayout.LayoutParams(PlayerUi.dp(act, 22f), PlayerUi.dp(act, 22f))
                                    setOnClickListener { delFn() }
                                })
                            }
                            card.setOnClickListener { fn() }
                            row.addView(card)
                        } else {
                            row.addView(View(act).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = PlayerUi.dp(act, 3f) } })
                        }
                    }
                    body.addView(row)
                    i += 2
                }
            }
        }
    }
}
